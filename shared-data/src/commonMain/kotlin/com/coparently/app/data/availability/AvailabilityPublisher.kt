package com.coparently.app.data.availability

import com.coparently.app.data.platform.SecurePreferences
import com.coparently.app.data.platform.logger
import com.coparently.app.data.remote.firebase.DocumentPath
import com.coparently.app.data.remote.firebase.FirestoreClient
import com.coparently.app.data.repository.SignedInFamiliesReader
import com.coparently.app.data.sync.CalendarSyncRepository
import com.coparently.app.domain.availability.AvailabilityCandidate
import com.coparently.app.domain.availability.AvailabilityCodec
import com.coparently.app.domain.availability.AvailabilityScope
import com.coparently.app.domain.availability.AvailabilitySources
import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.domain.availability.CalendarShareId
import com.coparently.app.domain.availability.EncodedAvailability
import com.coparently.app.domain.availability.ShareStatus
import com.coparently.app.domain.events.AllDayEvent
import com.coparently.app.domain.family.FamilyKey
import com.coparently.app.domain.model.Event
import com.coparently.app.domain.platform.Sha256
import com.coparently.app.domain.repository.EventRepository
import com.coparently.app.domain.repository.UserRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * Publishes the owner's busy time for every co-parent she has granted it to (design
 * `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`, "O's phone: what is
 * published"). Runs after every sync, after a Google Calendar import and, debounced, after an
 * event is saved or deleted ([AvailabilityRefresh]).
 *
 * For each of the signed-in parent's live families — every co-parent she has now, never only the
 * family on screen (CLAUDE.md item 46) — it reads her share from the **server**
 * ([CalendarShareStore.readFromServer]); a read that fails writes nothing for that family, so an
 * outage is never taken for "no share". Only a share that is `granted`, hers, and names that
 * co-parent as its viewer gets a layer:
 * 1. her events in Room for `[start of today, +60 days)` in every family, recurring ones expanded
 *    ([EventRepository.getEventsByDateRangeInEveryFamily]);
 * 2. each turned into instants in [zone] — an all-day event from its first day's midnight to the
 *    midnight after its last day ([AllDayEvent]), so a day that loses an hour to daylight saving is
 *    23 hours;
 * 3. [AvailabilitySources.select] decides what counts (Google imports only with [AvailabilityFlags.google])
 *    and [AvailabilityCodec.encode] writes it in the share's mode, the layer's `windowTo` being where
 *    its coverage really ends (the window's end, or the first interval the cap dropped);
 * 4. the layer is written whole ([AvailabilityDocument]) only when its hash differs from the one kept
 *    in [prefs] under `availability_hash_<shareId>`, or the last write is a day old, so a quiet
 *    calendar is still confirmed daily and its window moves on.
 *
 * Three things not to undo:
 * - **The layer is never read.** The owner may not read her own layer (only the viewer may); the
 *   kept hash is how an unchanged layer is told apart.
 * - **The hash covers the share's mode and decision time, not only the content**: a narrowing or a
 *   closing deletes the layer in the share's own transaction ([CalendarShareStore]), and a share
 *   granted again after that can carry the very same content — without its new decision time in
 *   the hash, the layer that no longer exists would not be written again for a day.
 * - **Nothing fails its caller.** Every failure is logged and the next family, and the next run,
 *   go on; with [AvailabilityFlags.sharing] off it reads and writes nothing at all.
 */
// LongParameterList: the brief's eight seams, each a different source (events, the share, the
// layer's writer, the families, the kept hash, the build's flags and the clock and zone a test
// pins); grouping them would invent a holder that serves only this class.
@Suppress("LongParameterList")
class AvailabilityPublisher(
    private val events: EventRepository,
    private val store: CalendarShareStore,
    private val firestore: FirestoreClient,
    private val users: UserRepository,
    private val prefs: SecurePreferences,
    private val flags: AvailabilityFlags,
    private val clock: Clock = Clock.System,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() }
) {

    /** One publish at a time: a sync's and a save's publish would otherwise write twice. */
    private val running = Mutex()

    /**
     * Publishes every granted share's layer, as the class says. Never throws but for a
     * cancellation; does nothing while [AvailabilityFlags.sharing] is off.
     */
    suspend fun publishAll() {
        if (!flags.sharing) return
        running.withLock { attempt("Publishing the availability layers failed") { publishGranted() } }
    }

    private suspend fun publishGranted() {
        val families = SignedInFamiliesReader(users).current()
        val me = families.myUid ?: return
        val granted = families.coParents.mapNotNull { grantedShare(me, it) }
        if (granted.isEmpty()) return
        val window = PublishWindow.at(clock.now(), zone())
        val candidates = events.getEventsByDateRangeInEveryFamily(window.fromWallClock, window.toWallClock)
            .first()
            .map { candidateOf(it, window.zone) }
        granted.forEach { share ->
            attempt("Publishing a family's availability layer failed") { publish(share, candidates, window) }
        }
    }

    /**
     * [me]'s share with [coParent] as the server holds it, when it is granted to that co-parent;
     * null for no share, any other state, or a read that failed (logged).
     */
    private suspend fun grantedShare(me: String, coParent: String): CalendarShare? = try {
        val familyId = FamilyKey.orNull(me, coParent)
        val share = familyId?.let { store.readFromServer(it, me) }
        share?.takeIf {
            it.status == ShareStatus.GRANTED && it.ownerUid == me && it.viewerUid == coParent && it.mode != null
        }
    } catch (e: CancellationException) {
        throw e
    } catch (
        @Suppress("TooGenericExceptionCaught") e: Exception
    ) {
        logger.w(TAG, "A calendar share could not be read from the server; nothing is published for it", e)
        null
    }

    private suspend fun publish(share: CalendarShare, candidates: List<AvailabilityCandidate>, window: PublishWindow) {
        val mode = share.mode ?: return
        val scope = AvailabilityScope(share.ownerUid, share.familyId, flags.google, window.fromMillis, window.toMillis)
        val encoded = AvailabilityCodec.encode(mode, AvailabilitySources.select(candidates, scope), window.toMillis)
        val shareId = CalendarShareId.of(share.familyId, share.ownerUid)
        val key = HASH_PREFIX + shareId
        val hash = LayerHash.of(share, encoded, window.toMillis)
        val nowMillis = window.now.toEpochMilliseconds()
        if (!LayerHash.isDue(prefs.getString(key), hash, nowMillis)) return
        firestore.set(
            DocumentPath(AvailabilityDocument.COLLECTION, shareId),
            // windowTo is what the layer covers: the 60-day end, or earlier where the cap cut it.
            AvailabilityDocument.write(share, mode, encoded, window.fromMillis, encoded.coveredToMillis)
        )
        // Kept only once the write landed, so a refused or offline write is tried again next run.
        prefs.putString(key, LayerHash.stored(hash, nowMillis))
    }

    private suspend fun attempt(failure: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception
        ) {
            logger.w(TAG, failure, e)
        }
    }

    companion object {
        private const val TAG = "AvailabilityPublisher"

        /** The preference key's prefix; the share's id follows. */
        const val HASH_PREFIX = "availability_hash_"

        /**
         * [event] as the publisher's rule reads it, its wall clocks turned into instants in [zone]:
         * an all-day event midnight to the midnight after its last day, a timed one without an end
         * an hour long (as Day view draws it). Room's range query already leaves tombstones out.
         */
        internal fun candidateOf(event: Event, zone: TimeZone): AvailabilityCandidate {
            val (start, end) = spanOf(event, zone)
            return AvailabilityCandidate(
                startMillis = start.toEpochMilliseconds(),
                endMillis = end.toEpochMilliseconds(),
                title = event.title,
                isPrivate = event.isPrivate,
                createdByUid = event.createdByFirebaseUid,
                familyId = event.familyId,
                eventType = event.eventType,
                isImportant = event.isImportant,
                visible = !event.acceptance.hidesFromCalendar,
                googleFree = event.availability == CalendarSyncRepository.GOOGLE_FREE,
                fromGoogle = isGoogleImport(event),
                deleted = false
            )
        }

        /**
         * Whether [event] came from Google: the import's `availability` mark (`busy` or `free`),
         * which nothing else writes; or, for a row imported before the mark existed, the import's
         * event type, until the next import marks it.
         */
        private fun isGoogleImport(event: Event): Boolean =
            event.availability != null || event.eventType == GOOGLE_EVENT_TYPE

        private const val GOOGLE_EVENT_TYPE = "google"

        private fun spanOf(event: Event, zone: TimeZone): Pair<Instant, Instant> {
            if (AllDayEvent.isAllDay(event)) {
                val firstDay = event.startDateTime.date
                val dayAfter = AllDayEvent.lastDay(event).plus(1, DateTimeUnit.DAY)
                return firstDay.atStartOfDayIn(zone) to dayAfter.atStartOfDayIn(zone)
            }
            val start = event.startDateTime.toInstant(zone)
            val end = event.endDateTime?.toInstant(zone) ?: (start + 1.hours)
            return start to end
        }
    }
}

/**
 * The published window: from the start of today to the start of the day [DAYS] days on, in [zone],
 * as the wall clocks Room's range query takes and as the instants the layer states.
 */
internal data class PublishWindow(val now: Instant, val zone: TimeZone, val fromDay: LocalDate) {
    private val toDay: LocalDate = fromDay.plus(DAYS, DateTimeUnit.DAY)

    val fromWallClock: LocalDateTime = LocalDateTime(fromDay, MIDNIGHT)
    val toWallClock: LocalDateTime = LocalDateTime(toDay, MIDNIGHT)
    val fromMillis: Long = fromDay.atStartOfDayIn(zone).toEpochMilliseconds()
    val toMillis: Long = toDay.atStartOfDayIn(zone).toEpochMilliseconds()

    companion object {
        /** How far ahead the layer reaches. */
        const val DAYS = 60

        private val MIDNIGHT = LocalTime(0, 0)

        /** The window of the day [now] falls on in [zone]. */
        fun at(now: Instant, zone: TimeZone): PublishWindow = PublishWindow(now, zone, now.toLocalDateTime(zone).date)
    }
}

/**
 * The kept fingerprint of the last layer written for a share: `<sha-256 hex>|<written at, epoch
 * millis>`. Local only; it never leaves the phone.
 */
internal object LayerHash {
    /** A layer older than this is written again, unchanged or not. */
    const val MAX_AGE_MILLIS = 86_400_000L

    private const val SEPARATOR = '|'

    /**
     * The SHA-256 of what the layer says and of the share it is written under: its viewer, its
     * mode, its decision time (see [AvailabilityPublisher]), where the cap cut the layer, the
     * intervals and the titles, each title prefixed with its length so no two lists hash alike.
     *
     * The cut counts on its own, so one that moves while the kept intervals stay is written at once
     * rather than a day on. A layer the cap did not cut ([EncodedAvailability.coveredToMillis] equal
     * to [windowTo]) hashes as it always did, so the window's daily move alone writes nothing: the
     * daily rewrite moves it on.
     */
    fun of(share: CalendarShare, encoded: EncodedAvailability, windowTo: Long): String {
        val titles = encoded.titles?.joinToString("") { "${it.length}:$it" } ?: "-"
        val text = listOf(
            share.viewerUid,
            share.mode?.wire.orEmpty(),
            share.decidedAtMillis?.toString().orEmpty(),
            if (encoded.coveredToMillis == windowTo) "-" else encoded.coveredToMillis.toString(),
            encoded.busy.joinToString(","),
            titles
        ).joinToString("\n")
        return Sha256.digest(text.encodeToByteArray()).joinToString("") { byte ->
            (byte.toInt() and BYTE_MASK).toString(HEX).padStart(2, '0')
        }
    }

    /** What is kept for [hash] written at [nowMillis]. */
    fun stored(hash: String, nowMillis: Long): String = "$hash$SEPARATOR$nowMillis"

    /**
     * Whether a layer with [hash] must be written, given what [stored] says of the last one: when
     * nothing is kept, the hash differs, or the last write is [MAX_AGE_MILLIS] old (or dated
     * ahead of [nowMillis], a clock moved back).
     */
    fun isDue(stored: String?, hash: String, nowMillis: Long): Boolean {
        val keptHash = stored?.substringBefore(SEPARATOR)
        val writtenAt = stored?.substringAfter(SEPARATOR, "")?.toLongOrNull()
        if (keptHash != hash || writtenAt == null) return true
        return nowMillis - writtenAt >= MAX_AGE_MILLIS || writtenAt > nowMillis
    }

    private const val BYTE_MASK = 0xff
    private const val HEX = 16
}
