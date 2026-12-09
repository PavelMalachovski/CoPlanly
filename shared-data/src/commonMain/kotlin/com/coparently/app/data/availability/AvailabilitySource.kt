package com.coparently.app.data.availability

import com.coparently.app.data.platform.SecurePreferences
import com.coparently.app.data.platform.logger
import com.coparently.app.data.remote.firebase.DocumentPath
import com.coparently.app.data.remote.firebase.FirestoreClient
import com.coparently.app.data.remote.firebase.FirestoreTimestamp
import com.coparently.app.data.remote.firebase.StoredDocument
import com.coparently.app.domain.availability.AvailabilityCodec
import com.coparently.app.domain.availability.BusyInterval
import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.domain.availability.CalendarShareId
import com.coparently.app.domain.availability.ShareMode
import com.coparently.app.domain.availability.ShareStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * What the viewer's phone reads of the owner's layer ([AvailabilitySource.observeLayer]).
 */
sealed interface AvailabilityLayer {

    /**
     * The layer as stored, or nothing yet: a granted share whose owner has not published reads as
     * no intervals and no times (`firestore.rules` lets the viewer read a missing layer while the
     * share is granted).
     *
     * @property intervals The owner's busy time, sorted by start, each with `start < end`, a title
     *   at most [AvailabilityCodec.MAX_TITLE] characters and only in titles mode.
     * @property updatedAtMillis When the owner's phone last wrote the layer (the server's clock), or
     *   null when there is no layer yet or its time is still pending.
     * @property windowToMillis Where the published window ends, epoch millis, or null when unknown.
     */
    data class Read(
        val intervals: List<BusyInterval>,
        val updatedAtMillis: Long?,
        val windowToMillis: Long?
    ) : AvailabilityLayer

    /** The read was refused or failed, or the stored layer is not one this build can trust. */
    data object Unreadable : AvailabilityLayer
}

/**
 * The viewer's side of a co-parent's calendar share (design
 * `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`, § V's phone): the share
 * of the owner's calendar ([observeShare]) and the owner's layer, `availability/{familyId}__{ownerUid}`
 * ([observeLayer]), both live Firestore listeners. There is no Room table: nothing of the owner's
 * survives the share, a sign-out or a switch of family.
 *
 * Three things not to undo:
 * - **The layer is read defensively.** `firestore.rules` bounds the layer's keys, sizes and
 *   `titles.size() * 2 == busy.size()`, but not its element types, the order of its window or the
 *   length of each title. A layer with the wrong types reads as [AvailabilityLayer.Unreadable]; an
 *   odd `busy` or a titles count that does not match reads as no intervals
 *   ([AvailabilityCodec.decode]); an interval whose end is not after its start is dropped, a title
 *   over [AvailabilityCodec.MAX_TITLE] characters is cut, and the rest is sorted. Nothing here
 *   throws on what is stored.
 * - **Titles only in titles mode**: a layer is read without its titles when the share or the
 *   document itself says busy times, whatever the document holds (anti-goal 1; the rules refuse
 *   such a read too).
 * - **A failed listener reconnects fast and bounded, then slowly for ever** — the CQ-8 shape
 *   `ChatMirror` has. Each failure answers at once ([AvailabilityLayer.Unreadable], or no share),
 *   so nothing stale is drawn while it waits; the listener is attached again after a backoff, at
 *   most [MAX_RECONNECT_ATTEMPTS] times (`MessageRepositoryImpl.reconnecting()`'s bound), and then
 *   it gives up with that same answer. A flow that gave up is attached afresh after
 *   [RESTART_DELAY_MILLIS], for as long as it is collected, so a layer that failed for a while
 *   reads again without the share changing. Don't make the inner retry unbounded, and don't
 *   shorten the restart: its rate is the only thing keeping a permanently refused read from
 *   becoming a permanently retried one.
 */
class AvailabilitySource(
    private val firestore: FirestoreClient,
    private val store: CalendarShareStore
) {

    /**
     * The share of [ownerUid]'s calendar in [familyId], live, as [CalendarShareStore.observe] reads
     * it; null while there is none and while the listener has failed (a share that cannot be read is
     * none to show). Never fails.
     */
    fun observeShare(familyId: String, ownerUid: String): Flow<CalendarShare?> =
        supervised(SHARE) {
            store.observe(familyId, ownerUid)
                .distinctUntilChanged()
                .reconnecting(SHARE, failed = null)
        }.distinctUntilChanged()

    /**
     * The layer [share] allows its viewer to read, live; see the class KDoc for how it is read.
     * Never fails: a refused or failed read is [AvailabilityLayer.Unreadable].
     */
    fun observeLayer(share: CalendarShare): Flow<AvailabilityLayer> =
        supervised(LAYER) {
            firestore.observe(layerPath(share))
                .map { read(it, share.mode) }
                .distinctUntilChanged()
                .reconnecting(LAYER, failed = AvailabilityLayer.Unreadable)
        }.distinctUntilChanged()

    /** Keeps two sightings of one closed share from purging twice before the marker is written. */
    private val purgeLock = Mutex()

    /**
     * Once a server read confirms [share] is closed, deletes the viewer's cached copy of the layer
     * (M9), once per decision: the marker `availability_purged_<shareId>` in [markers] holds the
     * `decidedAt` it was done for. The snapshot that said `closed` may be the cache's, so the
     * server is asked first and only its `closed` counts. A failed read or delete is logged and
     * left unmarked; nothing retries it but the next time the share is seen closed. Never throws.
     */
    suspend fun forgetClosedLayer(share: CalendarShare, markers: SecurePreferences) = purgeLock.withLock {
        val key = PURGED_KEY_PREFIX + CalendarShareId.of(share.familyId, share.ownerUid)
        try {
            val confirmed = store.readFromServer(share.familyId, share.ownerUid)
                ?.takeIf { it.status == ShareStatus.CLOSED && it.viewerUid == share.viewerUid }
                ?: return@withLock
            val decision = (confirmed.decidedAtMillis ?: 0L).toString()
            if (markers.getString(key) == decision) return@withLock
            if (store.purgeLayerCopy(share.familyId, share.ownerUid).isSuccess) markers.putString(key, decision)
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception
        ) {
            logger.w(TAG, "The closed share could not be confirmed on the server", e)
        }
    }

    /**
     * [attach]'s flow, attached again [RESTART_DELAY_MILLIS] after each time it ends, for as long as
     * it is collected. A snapshot listener never ends by itself, so [attach]'s flow ends only when
     * [reconnecting] gave up; its own last answer (unreadable, or no share) stands while this waits.
     * A cancellation ends the loop: it is the collector going away.
     */
    private fun <T> supervised(what: String, attach: () -> Flow<T>): Flow<T> = flow {
        while (currentCoroutineContext().isActive) {
            emitAll(attach())
            logger.w(TAG, "The $what listener ended; attaching it again in ${RESTART_DELAY_MILLIS}ms")
            delay(RESTART_DELAY_MILLIS)
        }
    }

    private fun layerPath(share: CalendarShare) =
        DocumentPath(AvailabilityDocument.COLLECTION, CalendarShareId.of(share.familyId, share.ownerUid))

    /**
     * Each failure answers [failed] at once, then the flow is collected again after a backoff, at
     * most [MAX_RECONNECT_ATTEMPTS] times; past that it answers [failed] and completes. A
     * cancellation is never retried: it is the collector going away, not a failure.
     */
    private fun <T> Flow<T>.reconnecting(what: String, failed: T): Flow<T> =
        retryWhen { cause, attempt ->
            if (cause is CancellationException || attempt >= MAX_RECONNECT_ATTEMPTS) return@retryWhen false
            emit(failed)
            val backoffMs = (RECONNECT_BASE_DELAY_MS shl attempt.toInt()).coerceAtMost(RECONNECT_MAX_DELAY_MS)
            logger.w(
                TAG,
                "The $what listener failed; reconnecting in ${backoffMs}ms " +
                    "(attempt ${attempt + 1} of $MAX_RECONNECT_ATTEMPTS).",
                cause
            )
            delay(backoffMs)
            true
        }.catch { cause -> giveUp(what, cause, failed) }

    private suspend fun <T> FlowCollector<T>.giveUp(what: String, cause: Throwable, failed: T) {
        if (cause is CancellationException) throw cause
        logger.w(TAG, "The $what listener gave up after $MAX_RECONNECT_ATTEMPTS attempts", cause)
        emit(failed)
    }

    companion object {
        private const val TAG = "AvailabilitySource"
        private const val SHARE = "calendar share"

        /** `availability_purged_<shareId>` holds the `decidedAt` whose closing the layer copy was purged for. */
        private const val PURGED_KEY_PREFIX = "availability_purged_"
        private const val LAYER = "availability"

        /** Same bound as `MessageRepositoryImpl.reconnecting()`. */
        const val MAX_RECONNECT_ATTEMPTS = 8L
        private const val RECONNECT_BASE_DELAY_MS = 1_000L
        private const val RECONNECT_MAX_DELAY_MS = 60_000L

        /**
         * How long a listener that gave up waits before it is attached again: five minutes, as
         * `ChatMirror.RESTART_DELAY_MILLIS`. The inner retry has already spent about three minutes
         * on [MAX_RECONNECT_ATTEMPTS] attempts, so whatever is wrong is not momentary, and this loop
         * has no bound.
         */
        const val RESTART_DELAY_MILLIS: Long = 5L * 60 * 1000

        /**
         * [document] read for a share in [shareMode]; see the class KDoc. A missing document is a
         * layer with nothing in it yet.
         */
        internal fun read(document: StoredDocument, shareMode: ShareMode?): AvailabilityLayer =
            document.data?.let { readStored(it, shareMode) } ?: AvailabilityLayer.Read(emptyList(), null, null)

        private fun readStored(data: Map<String, Any?>, shareMode: ShareMode?): AvailabilityLayer {
            val busy = longsOrNull(data[AvailabilityDocument.BUSY])
            val storedTitles = data[AvailabilityDocument.TITLES]
            val titles = storedTitles?.let(::stringsOrNull)
            if (busy == null || (storedTitles != null && titles == null)) return AvailabilityLayer.Unreadable
            val titlesAllowed = shareMode == ShareMode.TITLES &&
                data[AvailabilityDocument.MODE] == ShareMode.TITLES.wire
            val intervals = AvailabilityCodec.decode(busy, titles?.takeIf { titlesAllowed })
                .filter { it.endMillis > it.startMillis }
                .map { it.copy(title = it.title?.take(AvailabilityCodec.MAX_TITLE)) }
                .sortedWith(compareBy({ it.startMillis }, { it.endMillis }))
            val windowFrom = millisOrNull(data[AvailabilityDocument.WINDOW_FROM])
            val windowTo = millisOrNull(data[AvailabilityDocument.WINDOW_TO])
                ?.takeIf { windowFrom == null || it >= windowFrom }
            return AvailabilityLayer.Read(intervals, millisOrNull(data[AvailabilityDocument.UPDATED_AT]), windowTo)
        }

        /** [value] as a list of whole numbers, or null when it is not a list or holds anything else. */
        private fun longsOrNull(value: Any?): List<Long>? {
            val list = value as? List<*> ?: return null
            val numbers = list.mapNotNull { (it as? Number)?.toLong() }
            return numbers.takeIf { it.size == list.size }
        }

        /** [value] as a list of texts, or null when it is not a list or holds anything else. */
        private fun stringsOrNull(value: Any?): List<String>? {
            val list = value as? List<*> ?: return null
            val texts = list.filterIsInstance<String>()
            return texts.takeIf { it.size == list.size }
        }

        /** A timestamp or a number as epoch millis, else null. */
        private fun millisOrNull(value: Any?): Long? = when (value) {
            is FirestoreTimestamp -> value.toEpochMillis()
            is Number -> value.toLong()
            else -> null
        }
    }
}
