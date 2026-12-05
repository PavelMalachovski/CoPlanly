package com.coparently.app.presentation.common

import com.coparently.app.data.availability.AvailabilityFlags
import com.coparently.app.data.availability.AvailabilityLayer
import com.coparently.app.data.availability.AvailabilitySource
import com.coparently.app.data.availability.CalendarShareStore
import com.coparently.app.data.family.FamilyViewSource
import com.coparently.app.data.platform.SecurePreferences
import com.coparently.app.data.platform.logger
import com.coparently.app.domain.availability.BusyInterval
import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.domain.availability.CalendarShareId
import com.coparently.app.domain.availability.ShareStatus
import com.coparently.app.domain.family.FamilyKey
import com.coparently.app.domain.repository.PairingRepository
import com.coparently.app.domain.repository.UserRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Where the co-parent's calendar stands for this parent, the viewer, in the family on screen (design
 * `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`, § V's phone). Every
 * screen that draws or offers the co-parent's calendar reads this one state.
 */
sealed interface CoParentCalendarState {

    /** No co-parent on screen, the feature is off in this build, or there is no share. */
    data object None : CoParentCalendarState

    /** This parent asked and the co-parent has not answered. */
    data class Asked(val share: CalendarShare) : CoParentCalendarState

    /** The co-parent declined, or closed a share they had granted. */
    data class Refused(val share: CalendarShare) : CoParentCalendarState

    /**
     * The co-parent shares their calendar, and its layer reads.
     *
     * @property intervals Their busy time, sorted; titles only in titles mode. Empty until their
     *   phone first publishes.
     * @property updatedAtMillis When their phone last wrote the layer, or null when it has not yet.
     * @property windowToMillis Where the published window ends: nothing is known past it.
     * @property layerOn Whether this parent shows the layer on the calendar.
     * @property inHeader Whether the co-parent's avatar is in this parent's header.
     */
    data class Granted(
        val share: CalendarShare,
        val intervals: List<BusyInterval>,
        val updatedAtMillis: Long?,
        val windowToMillis: Long?,
        val layerOn: Boolean,
        val inHeader: Boolean
    ) : CoParentCalendarState

    /**
     * The share is granted, but its layer's read was refused or failed.
     *
     * @property layerOn Whether this parent shows the layer, as stored: Settings still offers the switch.
     * @property inHeader Whether the co-parent's avatar is in the header, as stored, so a parent who
     *   removed it can bring it back while the layer does not read.
     */
    data class Unavailable(
        val share: CalendarShare,
        val layerOn: Boolean,
        val inHeader: Boolean
    ) : CoParentCalendarState
}

/**
 * [CoParentCalendarState] for the family on screen, kept live and shared by every screen.
 *
 * The family is [FamilyViewSource]'s family on screen and the co-parent is [CoParentOnScreen]'s —
 * never `PairingState.Paired.partner`, which names the server's *first* co-parent (design refresh
 * item 12). The two must name one family; while they disagree (the moment of a switch) the state
 * is [CoParentCalendarState.None]. The share is the co-parent's share with this parent
 * ([AvailabilitySource.observeShare]) and, while it is granted, the layer it allows
 * ([AvailabilitySource.observeLayer]).
 *
 * Four things not to undo:
 * - **A switch answers None at once**, before the next family's share has been read: one family's
 *   share or busy time is never drawn under another family, even for a frame.
 * - **Off is off**: with [AvailabilityFlags.sharing] off nothing is listened to and the state is
 *   None.
 * - **A layer that cannot be read is [CoParentCalendarState.Unavailable]**, never the last
 *   intervals read: the rules refuse an old layer with titles the moment the owner narrows to busy
 *   times. Every change of the share attaches a fresh listener to the layer, and a listener that
 *   gave up is attached again by [AvailabilitySource] itself, so the state returns to Granted
 *   without the share changing.
 * - **The two switches are per family** in [SecurePreferences], `coparent_calendar_layer_<familyId>`
 *   and `coparent_calendar_header_<familyId>`, both on until this parent turns them off.
 *
 * Shared like [ParentsSource]: `WhileSubscribed`, `replay = 1`, the replay dropped as soon as the
 * last screen is gone, so a later account never reads this one's state.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CoParentCalendarSource(
    private val flags: AvailabilityFlags,
    private val availability: AvailabilitySource,
    private val store: CalendarShareStore,
    private val familyView: FamilyViewSource,
    private val userRepository: UserRepository,
    private val pairingRepository: PairingRepository,
    private val prefs: SecurePreferences
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Keeps two sightings of one closed share from purging twice before the marker is written. */
    private val purgeLock = Mutex()

    /** Bumped on each change of a switch, so the state reads the switches again. */
    private val switchChanges = MutableStateFlow(0)

    private val shared: Flow<CoParentCalendarState> by lazy {
        val state: Flow<CoParentCalendarState> = if (!flags.sharing) {
            flowOf(CoParentCalendarState.None)
        } else {
            viewed().flatMapLatest<ViewedShare?, CoParentCalendarState> { key ->
                if (key == null) {
                    flowOf(CoParentCalendarState.None)
                } else {
                    stateOf(key).onStart { emit(CoParentCalendarState.None) }
                }
            }
        }
        state
            .distinctUntilChanged()
            .shareIn(
                scope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS, replayExpirationMillis = 0),
                replay = 1
            )
    }

    /** The state, re-emitted on every change of the family on screen, the share, its layer or a switch. */
    fun observe(): Flow<CoParentCalendarState> = shared

    /** Shows or hides the co-parent's layer on the calendar, for the family on screen. */
    suspend fun setLayerOn(on: Boolean) {
        val family = familyOnScreen() ?: return
        prefs.putBoolean(layerKey(family), on)
        switchChanges.update { it + 1 }
    }

    /** Takes the co-parent's avatar out of the header, which also hides the layer. */
    suspend fun removeFromHeader() {
        setBoth(false)
    }

    /** Puts the co-parent's avatar back in the header and shows the layer. */
    suspend fun showAgain() {
        setBoth(true)
    }

    private suspend fun setBoth(on: Boolean) {
        val family = familyOnScreen() ?: return
        prefs.putBoolean(layerKey(family), on)
        prefs.putBoolean(headerKey(family), on)
        switchChanges.update { it + 1 }
    }

    private suspend fun familyOnScreen(): String? = familyView.observe().first().onScreen

    /** The share this parent would view in the family on screen, or null when there is none to view. */
    private fun viewed(): Flow<ViewedShare?> =
        combine(familyView.observe(), coParentUid()) { view, coParent -> viewedShare(view.me, view.onScreen, coParent) }
            .distinctUntilChanged()

    /**
     * The share of [coParent]'s calendar with [me] in [family], or null when any is missing or the
     * family on screen is not the one the two of them make — the moment of a switch, when the Room
     * row and the pairing state have not both moved yet.
     */
    private fun viewedShare(me: String?, family: String?, coParent: String?): ViewedShare? {
        if (me == null || family == null || coParent == null) return null
        return ViewedShare(familyId = family, viewerUid = me, ownerUid = coParent)
            .takeIf { FamilyKey.orNull(me, coParent) == family }
    }

    /**
     * The co-parent of the family on screen, by uid alone: their profile is not needed here, so
     * none is listened to for it.
     */
    private fun coParentUid(): Flow<String?> =
        coParentOnScreen(
            pairing = pairingRepository.observePairingState(),
            projectedPartnerUid = userRepository.observeSignedInUser().map { it?.projectedCoParentUid() },
            profileOf = { emptyFlow() }
        ).map { (it as? CoParentOnScreen.Linked)?.uid }.distinctUntilChanged()

    private fun stateOf(viewed: ViewedShare): Flow<CoParentCalendarState> =
        availability.observeShare(viewed.familyId, viewed.ownerUid)
            .flatMapLatest<CalendarShare?, CoParentCalendarState> { share ->
                val ours = share?.takeIf { it.isFor(viewed) }
                    ?: return@flatMapLatest flowOf(CoParentCalendarState.None)
                when (ours.status) {
                    ShareStatus.REQUESTED -> flowOf(CoParentCalendarState.Asked(ours))
                    ShareStatus.DECLINED -> flowOf(CoParentCalendarState.Refused(ours))
                    ShareStatus.CLOSED -> {
                        scope.launch { forgetClosedLayer(ours) }
                        flowOf(CoParentCalendarState.Refused(ours))
                    }
                    ShareStatus.GRANTED ->
                        combine(availability.observeLayer(ours), switches(viewed.familyId)) { layer, on ->
                            granted(ours, layer, on)
                        }
                }
            }

    /**
     * Once a server read confirms [share] is closed, deletes the viewer's cached copy of the layer
     * (M9), once per decision: the marker `availability_purged_<shareId>` holds the `decidedAt` it
     * was done for. The snapshot that said `closed` may be the cache's, so the server is asked
     * first and only its `closed` counts. A failed read or delete is logged by the store or here
     * and left unmarked; nothing retries it but the next time the share is seen closed.
     */
    private suspend fun forgetClosedLayer(share: CalendarShare) = purgeLock.withLock {
        val key = PURGED_KEY_PREFIX + CalendarShareId.of(share.familyId, share.ownerUid)
        try {
            val confirmed = store.readFromServer(share.familyId, share.ownerUid)
                ?.takeIf { it.status == ShareStatus.CLOSED && it.isForSameShare(share) }
                ?: return@withLock
            val decision = (confirmed.decidedAtMillis ?: 0L).toString()
            if (prefs.getString(key) == decision) return@withLock
            if (store.purgeLayerCopy(share.familyId, share.ownerUid).isSuccess) prefs.putString(key, decision)
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception
        ) {
            logger.w(TAG, "The closed share could not be confirmed on the server", e)
        }
    }

    private fun CalendarShare.isForSameShare(other: CalendarShare): Boolean =
        familyId == other.familyId && ownerUid == other.ownerUid && viewerUid == other.viewerUid

    private fun CalendarShare.isFor(viewed: ViewedShare): Boolean =
        familyId == viewed.familyId && ownerUid == viewed.ownerUid && viewerUid == viewed.viewerUid

    private fun switches(familyId: String): Flow<Switches> =
        switchChanges.map {
            Switches(
                layerOn = prefs.getBoolean(layerKey(familyId), true),
                inHeader = prefs.getBoolean(headerKey(familyId), true)
            )
        }.distinctUntilChanged()

    private fun granted(share: CalendarShare, layer: AvailabilityLayer, switches: Switches): CoParentCalendarState =
        when (layer) {
            AvailabilityLayer.Unreadable -> CoParentCalendarState.Unavailable(
                share = share,
                layerOn = switches.layerOn,
                inHeader = switches.inHeader
            )
            is AvailabilityLayer.Read -> CoParentCalendarState.Granted(
                share = share,
                intervals = layer.intervals,
                updatedAtMillis = layer.updatedAtMillis,
                windowToMillis = layer.windowToMillis,
                layerOn = switches.layerOn,
                inHeader = switches.inHeader
            )
        }

    /** The share of [ownerUid]'s calendar with [viewerUid] in [familyId]. */
    private data class ViewedShare(val familyId: String, val viewerUid: String, val ownerUid: String)

    /** This parent's two switches for one family. */
    private data class Switches(val layerOn: Boolean, val inHeader: Boolean)

    private companion object {
        /** Keeps the listeners across a tab change or a configuration change, as [ParentsSource]. */
        const val STOP_TIMEOUT_MS = 5_000L

        const val TAG = "CoParentCalendarSource"

        /** `availability_purged_<shareId>` holds the `decidedAt` whose closing the layer copy was purged for. */
        const val PURGED_KEY_PREFIX = "availability_purged_"

        fun layerKey(familyId: String) = "coparent_calendar_layer_$familyId"

        fun headerKey(familyId: String) = "coparent_calendar_header_$familyId"
    }
}
