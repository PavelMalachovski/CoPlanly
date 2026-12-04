package com.coparently.app.presentation.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.coparently.app.resources.Res
import com.coparently.app.resources.parent_label_coparent
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * The co-parent's avatar in the header of Home and of the Calendar, while they share their calendar
 * with this parent (design `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`,
 * § Header).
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

    /** The co-parent to draw in the header, or null to draw none. */
    val header: StateFlow<CoParentHeader?> =
        combine(calendar.observe(), parentsSource.observe()) { state, parents -> coParentHeaderOf(state, parents) }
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
 * The header's co-parent: only while their calendar is shared and readable
 * ([CoParentCalendarState.Granted]), this parent keeps them in the header, and [parents]' co-parent
 * is the share's owner.
 */
internal fun coParentHeaderOf(state: CoParentCalendarState, parents: Parents): CoParentHeader? {
    val granted = state as? CoParentCalendarState.Granted ?: return null
    if (!granted.inHeader) return null
    val coParent = parents.coParent?.takeIf { it.uid == granted.share.ownerUid } ?: return null
    return CoParentHeader(name = coParent.name, photoUrl = coParent.photoUrl, layerOn = granted.layerOn)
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
