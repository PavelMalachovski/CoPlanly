package com.coparently.app.presentation.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.coparently.app.domain.availability.BusyInterval
import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.resources.Res
import com.coparently.app.resources.parent_label_coparent
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * The co-parent's avatar in the header of Home and of the Calendar, while they share their calendar
 * with this parent (design `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`,
 * § Header), on the Calendar their busy time ([layer]), and on the event form the calendar an
 * important event is checked against ([form]). While the layer cannot be read for a while, the
 * avatar stays and the other two say so.
 *
 * It reads the one [CoParentCalendarSource] every screen shares, and names the co-parent through
 * [ParentsSource], whose co-parent is the family on screen's (design refresh item 12) — never
 * `PairingState.Paired.partner`. The two must name the same person: while they do not (the moment of
 * a switch) there is no avatar.
 */
class CoParentHeaderViewModel(
    private val calendar: CoParentCalendarSource,
    parentsSource: ParentsSource
) : ViewModel() {

    private val joined = combine(calendar.observe(), parentsSource.observe()) { state, parents -> state to parents }

    /** The co-parent to draw in the header, or null to draw none. */
    val header: StateFlow<CoParentHeader?> =
        joined.map { (state, parents) -> coParentHeaderOf(state, parents) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /** The co-parent's busy time to draw on the calendar, or null to draw none. */
    val layer: StateFlow<CoParentLayer?> =
        joined.map { (state, parents) -> coParentLayerOf(state, parents) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /**
     * The co-parent's calendar as the event form reads it, to warn when an important event overlaps
     * their busy time, or null when there is none to read.
     */
    val form: StateFlow<CoParentFormCalendar?> =
        joined.map { (state, parents) -> coParentFormOf(state, parents) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /** Shows the co-parent's calendar on this parent's calendar, or hides it. */
    fun setLayerOn(on: Boolean) {
        viewModelScope.launch { calendar.setLayerOn(on) }
    }

    /** Takes the co-parent out of the header, which hides their calendar too; Settings brings both back. */
    fun removeFromHeader() {
        viewModelScope.launch { calendar.removeFromHeader() }
    }

    private companion object {
        /** Keeps the upstream warm across a configuration change. */
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/**
 * What the header draws of the co-parent: their name and picture, and whether their calendar shows.
 *
 * @property name Their name; blank when their profile has none, which the screen words
 * @property photoUrl Their account picture, or null for their initial
 * @property layerOn Whether their calendar is drawn on this parent's calendar
 */
data class CoParentHeader(
    val name: String,
    val photoUrl: String?,
    val layerOn: Boolean
)

/**
 * The header's co-parent: only while their calendar is shared ([CoParentCalendarState.Granted], or
 * [CoParentCalendarState.Unavailable] while its layer cannot be read for a while — access is still
 * granted, so a blip in the read does not take them out of the header; the calendar's line says
 * why nothing is drawn), this parent keeps them in the header, and [parents]' co-parent is the
 * share's owner.
 */
internal fun coParentHeaderOf(state: CoParentCalendarState, parents: Parents): CoParentHeader? {
    val shared = SharedCalendar.of(state)?.takeIf { it.inHeader } ?: return null
    return parents.coParent
        ?.takeIf { it.uid == shared.share.ownerUid }
        ?.let { CoParentHeader(name = it.name, photoUrl = it.photoUrl, layerOn = shared.layerOn) }
}

/**
 * The co-parent's busy time as the Calendar draws it, with its line under the bar.
 *
 * @property name Their name; blank when their profile has none, which the screen words
 * @property intervals Their busy time, sorted, none past [windowToMillis]; titles only in titles
 *   mode; empty while the layer cannot be read
 * @property updatedAtMillis When their phone last wrote it, or null when it has not yet (or the
 *   layer cannot be read)
 * @property readable False while the layer cannot be read: the grid draws nothing and the line says
 *   their calendar cannot be loaded right now (never the last intervals read)
 * @property windowToMillis Where the published window ends, exclusive, or null when unknown: nothing
 *   is known past it, which the line says when the view reaches further
 */
data class CoParentLayer(
    val name: String,
    val intervals: List<BusyInterval>,
    val updatedAtMillis: Long?,
    val readable: Boolean = true,
    val windowToMillis: Long? = null
)

/**
 * The calendar's co-parent layer: only while their calendar is shared, this parent shows it
 * (`layerOn`), and [parents]' co-parent is the share's owner. Whether the avatar is in the header
 * does not decide it: Settings' switch can show the layer on its own. A layer that cannot be read
 * ([CoParentCalendarState.Unavailable]) is a layer with no busy time that says so (`readable` false),
 * so the line stays and explains. Nothing past the published window is drawn: an interval reaching
 * past it is cut at its end.
 */
internal fun coParentLayerOf(state: CoParentCalendarState, parents: Parents): CoParentLayer? {
    val shared = SharedCalendar.of(state)?.takeIf { it.layerOn } ?: return null
    val coParent = parents.coParent?.takeIf { it.uid == shared.share.ownerUid } ?: return null
    return when (state) {
        is CoParentCalendarState.Granted -> CoParentLayer(
            name = coParent.name,
            intervals = withinWindow(state.intervals, state.windowToMillis),
            updatedAtMillis = state.updatedAtMillis,
            readable = true,
            windowToMillis = state.windowToMillis
        )
        else -> CoParentLayer(
            name = coParent.name,
            intervals = emptyList(),
            updatedAtMillis = null,
            readable = false,
            windowToMillis = null
        )
    }
}

/** [intervals] as far as the window ending at [windowToMillis] (exclusive) reaches; all without one. */
private fun withinWindow(intervals: List<BusyInterval>, windowToMillis: Long?): List<BusyInterval> {
    val end = windowToMillis ?: return intervals
    return intervals.mapNotNull { interval ->
        when {
            interval.startMillis >= end -> null
            interval.endMillis > end -> interval.copy(endMillis = end)
            else -> interval
        }
    }
}

/**
 * The co-parent's calendar as the event form reads it (design, § Event form).
 *
 * @property name Their name; blank when their profile has none, which the screen words
 * @property state Their shared calendar, as it reads: [CoParentCalendarState.Granted], or
 *   [CoParentCalendarState.Unavailable] while its layer cannot be read, which the form says rather
 *   than reading as free
 */
data class CoParentFormCalendar(
    val name: String,
    val state: CoParentCalendarState
)

/**
 * The event form's co-parent calendar: only while it is shared ([CoParentCalendarState.Granted] or
 * [CoParentCalendarState.Unavailable]) and [parents]' co-parent is the share's owner. Neither switch
 * decides it: hiding the layer from the calendar's grid or the avatar from the header does not stop
 * the form from warning that both parents cannot be there (design, § Event form), or from saying
 * that their calendar cannot be loaded right now.
 */
internal fun coParentFormOf(state: CoParentCalendarState, parents: Parents): CoParentFormCalendar? {
    val shared = SharedCalendar.of(state) ?: return null
    return parents.coParent
        ?.takeIf { it.uid == shared.share.ownerUid }
        ?.let { CoParentFormCalendar(name = it.name, state = state) }
}

/** What a granted share carries whether or not its layer reads: the share and this parent's two switches. */
private data class SharedCalendar(val share: CalendarShare, val layerOn: Boolean, val inHeader: Boolean) {
    companion object {
        fun of(state: CoParentCalendarState): SharedCalendar? = when (state) {
            is CoParentCalendarState.Granted -> SharedCalendar(state.share, state.layerOn, state.inHeader)
            is CoParentCalendarState.Unavailable -> SharedCalendar(state.share, state.layerOn, state.inHeader)
            else -> null
        }
    }
}

/**
 * The co-parent's avatar for a header, or null while there is none to draw.
 *
 * @param toggles Whether a tap shows or hides their calendar (the Calendar), or not (Home)
 * @param viewModel The header's state
 */
@Composable
fun rememberCoParentAvatar(toggles: Boolean, viewModel: CoParentHeaderViewModel): CoParentAvatar? {
    val header by viewModel.header.collectAsStateWithLifecycle()
    val fallback = stringResource(Res.string.parent_label_coparent)
    val shown = header ?: return null
    return remember(shown, toggles, fallback, viewModel) {
        CoParentAvatar(
            name = shown.name.ifBlank { fallback },
            photoUrl = shown.photoUrl,
            layerOn = shown.layerOn,
            onToggle = if (toggles) {
                { viewModel.setLayerOn(!shown.layerOn) }
            } else {
                null
            },
            onRemove = viewModel::removeFromHeader
        )
    }
}
