package com.coparently.app.presentation.availability

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.coparently.app.data.availability.AvailabilityFlags
import com.coparently.app.data.availability.AvailabilityRefresh
import com.coparently.app.data.availability.AvailabilitySource
import com.coparently.app.data.availability.CalendarShareStore
import com.coparently.app.data.family.FamilyViewSource
import com.coparently.app.domain.availability.CALENDAR_TITLES_CONSENT_VERSION
import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.domain.availability.CalendarSharePolicy
import com.coparently.app.domain.availability.ShareMode
import com.coparently.app.domain.family.FamilyKey
import com.coparently.app.domain.repository.PairingRepository
import com.coparently.app.domain.repository.UserRepository
import com.coparently.app.presentation.common.CoParentCalendarSource
import com.coparently.app.presentation.common.CoParentCalendarState
import com.coparently.app.presentation.common.CoParentOnScreen
import com.coparently.app.presentation.common.coParentOnScreen
import com.coparently.app.presentation.common.observeSignedInUser
import com.coparently.app.presentation.common.projectedCoParentUid
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Clock

/**
 * The family a calendar share is asked, answered or managed in, and its two parents.
 *
 * @property familyId The family on screen when the row was drawn; every move acts in it.
 * @property myUid The signed-in parent.
 * @property coParentUid The family's other parent.
 */
data class SharingScope(val familyId: String, val myUid: String, val coParentUid: String)

/** What Settings' Calendars group shows. */
sealed interface CalendarSharingState {

    /** Nothing: calendar sharing is off in this build, or the family on screen has no co-parent. */
    data object Hidden : CalendarSharingState

    /**
     * The two rows of the family on screen.
     *
     * @property scope The family and its two parents.
     * @property viewer This parent's view of the co-parent's calendar; [CoParentCalendarState.None]
     *   while there is no share, and for the moment of a switch.
     * @property myShare The share of this parent's own calendar with the co-parent, or null.
     * @property googleCounts Whether Google Calendar imports are part of what is shared.
     */
    data class Shown(
        val scope: SharingScope,
        val viewer: CoParentCalendarState,
        val myShare: CalendarShare?,
        val googleCounts: Boolean
    ) : CalendarSharingState
}

/** A move that did not land, each told in its own sentence (never the exception's message). */
enum class CalendarSharingFailure {
    /** Asking for access. */
    REQUEST,

    /** Asking again before the seven-day hold has passed. */
    TOO_SOON,

    /** Answering the co-parent's request. */
    ANSWER,

    /** Withdrawing, stopping, narrowing, widening or closing. */
    CHANGE,

    /** Recording the titles consent. */
    CONSENT
}

/**
 * A move to "Everything" held until this parent agrees to the titles consent (Goal 3).
 *
 * @property scope Where the move acts.
 * @property answering Whether it answers a request; otherwise it widens a granted share.
 */
data class TitlesPending(val scope: SharingScope, val answering: Boolean)

/**
 * Where [CalendarSharingViewModel] learns which family is on screen and who its co-parent is, and
 * how it asks for this parent's layer to be published, bundled so the constructor stays within
 * detekt's limit (as `HomeIdentityDependencies` does).
 *
 * @property familyView The family on screen.
 * @property pairingRepository Whether there is a co-parent at all ([coParentOnScreen]'s rule).
 * @property availabilityRefresh Asks for a publish of this parent's layer, after a grant or a
 *   change of mode, so the co-parent does not wait for the next sync to see it.
 */
data class CalendarSharingDependencies(
    val familyView: FamilyViewSource,
    val pairingRepository: PairingRepository,
    val availabilityRefresh: AvailabilityRefresh
)

/**
 * Settings' Calendars group, the Requests row's answer sheet and the titles consent (design
 * `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`, § Asking and
 * answering).
 *
 * [state] is the family on screen's two shares: the co-parent's calendar as this parent views it
 * ([CoParentCalendarSource], the one state the header and the grid read too) and this parent's own
 * ([AvailabilitySource.observeShare]). The family is [FamilyViewSource]'s family on screen and the
 * co-parent [coParentOnScreen]'s, as [CoParentCalendarSource] resolves them; while the two disagree
 * (a switch) the group is hidden, and with [AvailabilityFlags.sharing] off it always is.
 *
 * Every move takes the [SharingScope] the row was drawn for, so a switch meanwhile never moves the
 * other family's share. Three rules:
 * - **"Everything" asks for the titles consent first** when this parent has not agreed to its
 *   current version: the move waits in [titlesPending], [agreeToTitles] records the consent and
 *   then makes it, [cancelTitles] writes nothing.
 * - **Asking again waits out the seven-day hold** ([CalendarSharePolicy.canAskAgain]); the rule
 *   refuses it anyway, so the request is not even sent.
 * - **A failure is a [CalendarSharingFailure]** on [failures], worded by the screen.
 * - **A grant or a change of mode that landed asks for a publish at once**
 *   ([CalendarSharingDependencies.availabilityRefresh]): the co-parent is pushed "granted", and a
 *   narrowing deletes the layer, so without it they would see nothing until this phone's next sync.
 *   A decline, a close or a withdrawal leaves no layer to write and asks for none.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CalendarSharingViewModel(
    private val store: CalendarShareStore,
    private val availability: AvailabilitySource,
    private val coParentCalendar: CoParentCalendarSource,
    private val family: CalendarSharingDependencies,
    private val userRepository: UserRepository,
    private val flags: AvailabilityFlags
) : ViewModel() {

    /** The Calendars group of the family on screen. */
    val state: StateFlow<CalendarSharingState> = scopes()
        .flatMapLatest<SharingScope?, CalendarSharingState> { scope ->
            if (scope == null) flowOf(CalendarSharingState.Hidden) else shownFor(scope)
        }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), CalendarSharingState.Hidden)

    private val pending = MutableStateFlow<TitlesPending?>(null)

    /** A move to "Everything" waiting on the titles consent; the screen shows the consent while set. */
    val titlesPending: StateFlow<TitlesPending?> = pending.asStateFlow()

    private val failed = MutableSharedFlow<CalendarSharingFailure>(extraBufferCapacity = FAILURE_BUFFER)

    /** Each move that did not land, once. */
    val failures: SharedFlow<CalendarSharingFailure> = failed.asSharedFlow()

    /** Whether Google Calendar imports count in what is shared: the answer sheet says so when they do. */
    val googleCounts: Boolean get() = flags.google

    /**
     * Asks the co-parent to see their calendar. [current] is the share as the row drew it: a
     * declined or closed one is asked again only once its hold has passed.
     */
    fun ask(scope: SharingScope, current: CalendarShare?) {
        viewModelScope.launch {
            if (CalendarSharePolicy.canAskAgain(current, Clock.System.now().toEpochMilliseconds())) {
                store.request(scope.familyId, scope.coParentUid).onFailure { fail(CalendarSharingFailure.REQUEST) }
            } else {
                fail(CalendarSharingFailure.TOO_SOON)
            }
        }
    }

    /** Withdraws this parent's waiting request, or stops viewing a granted share. */
    fun withdrawOrStop(scope: SharingScope) {
        viewModelScope.launch {
            store.withdrawOrStop(scope.familyId, scope.coParentUid).onFailure { fail(CalendarSharingFailure.CHANGE) }
        }
    }

    /** Shows or hides the co-parent's calendar on this parent's calendar. */
    fun setLayerOn(on: Boolean) {
        viewModelScope.launch { coParentCalendar.setLayerOn(on) }
    }

    /** Puts the co-parent's avatar back in the header (with their calendar), or takes it out. */
    fun setInHeader(on: Boolean) {
        viewModelScope.launch { if (on) coParentCalendar.showAgain() else coParentCalendar.removeFromHeader() }
    }

    /** Answers the co-parent's request: granted in [mode], or declined when [mode] is null. */
    fun answer(scope: SharingScope, mode: ShareMode?) {
        viewModelScope.launch {
            if (mode == ShareMode.TITLES && !titlesConsented()) {
                pending.value = TitlesPending(scope, answering = true)
            } else {
                store.answer(scope.familyId, scope.coParentUid, mode)
                    .onSuccess { if (mode != null) publishSoon() }
                    .onFailure { fail(CalendarSharingFailure.ANSWER) }
            }
        }
    }

    /** Narrows or widens the share of this parent's calendar to [mode]. */
    fun changeMode(scope: SharingScope, mode: ShareMode) {
        viewModelScope.launch {
            if (mode == ShareMode.TITLES && !titlesConsented()) {
                pending.value = TitlesPending(scope, answering = false)
            } else {
                store.changeMode(scope.familyId, scope.coParentUid, mode)
                    .onSuccess { publishSoon() }
                    .onFailure { fail(CalendarSharingFailure.CHANGE) }
            }
        }
    }

    /** Closes the share of this parent's calendar. */
    fun close(scope: SharingScope) {
        viewModelScope.launch {
            store.close(scope.familyId, scope.coParentUid).onFailure { fail(CalendarSharingFailure.CHANGE) }
        }
    }

    /** Records the titles consent, then makes the move it held. */
    fun agreeToTitles() {
        val held = pending.value ?: return
        pending.value = null
        viewModelScope.launch {
            if (!userRepository.setCalendarTitlesConsent(CALENDAR_TITLES_CONSENT_VERSION)) {
                fail(CalendarSharingFailure.CONSENT)
            } else if (held.answering) {
                store.answer(held.scope.familyId, held.scope.coParentUid, ShareMode.TITLES)
                    .onSuccess { publishSoon() }
                    .onFailure { fail(CalendarSharingFailure.ANSWER) }
            } else {
                store.changeMode(held.scope.familyId, held.scope.coParentUid, ShareMode.TITLES)
                    .onSuccess { publishSoon() }
                    .onFailure { fail(CalendarSharingFailure.CHANGE) }
            }
        }
    }

    /** Drops the held move: nothing is written. */
    fun cancelTitles() {
        pending.value = null
    }

    /**
     * Whether this parent agreed to the titles consent's current version, read from their profile
     * now. Unknown (no answer in time, signed out) is not agreed: the consent is asked again.
     */
    private suspend fun titlesConsented(): Boolean {
        val version = withTimeoutOrNull(CONSENT_WAIT_MS) { userRepository.observeCalendarTitlesConsent().first() }
        return version != null && version >= CALENDAR_TITLES_CONSENT_VERSION
    }

    /** Asks for this parent's layer to be published now; debounced and off this scope. */
    private fun publishSoon() {
        family.availabilityRefresh.requestRefresh()
    }

    private fun fail(failure: CalendarSharingFailure) {
        failed.tryEmit(failure)
    }

    /** The family on screen and its co-parent, or null with none, while they disagree, or with sharing off. */
    private fun scopes(): Flow<SharingScope?> {
        if (!flags.sharing) return flowOf(null)
        val coParent = coParentOnScreen(
            pairing = family.pairingRepository.observePairingState(),
            projectedPartnerUid = userRepository.observeSignedInUser().map { it?.projectedCoParentUid() },
            profileOf = { emptyFlow() }
        ).map { (it as? CoParentOnScreen.Linked)?.uid }.distinctUntilChanged()
        return combine(family.familyView.observe(), coParent) { view, coParentUid ->
            scopeOf(view.me, view.onScreen, coParentUid)
        }.distinctUntilChanged()
    }

    private fun shownFor(scope: SharingScope): Flow<CalendarSharingState> = combine(
        coParentCalendar.observe(),
        availability.observeShare(scope.familyId, scope.myUid)
    ) { viewer, mine ->
        CalendarSharingState.Shown(
            scope = scope,
            // The viewer's state may still be the previous family's for the moment of a switch.
            viewer = viewer.takeIf { (it.shareOrNull()?.familyId ?: scope.familyId) == scope.familyId }
                ?: CoParentCalendarState.None,
            myShare = mine?.takeIf { it.ownerUid == scope.myUid && it.viewerUid == scope.coParentUid },
            googleCounts = flags.google
        )
    }

    private companion object {
        /** Keeps the listeners across a configuration change. */
        const val STOP_TIMEOUT_MS = 5_000L

        /** How long a move waits for the profile's consent before asking for it again. */
        const val CONSENT_WAIT_MS = 5_000L

        /** Failures not yet shown are kept, so a quick second one is not lost. */
        const val FAILURE_BUFFER = 4

        /** [me]'s family with [coParent], when it is the one on screen. */
        fun scopeOf(me: String?, family: String?, coParent: String?): SharingScope? {
            if (me == null || family == null || coParent == null) return null
            return SharingScope(family, me, coParent).takeIf { FamilyKey.orNull(me, coParent) == family }
        }
    }
}

/** The share a viewer's state carries, or null for none. */
internal fun CoParentCalendarState.shareOrNull(): CalendarShare? = when (this) {
    CoParentCalendarState.None -> null
    is CoParentCalendarState.Asked -> share
    is CoParentCalendarState.Refused -> share
    is CoParentCalendarState.Granted -> share
    is CoParentCalendarState.Unavailable -> share
}
