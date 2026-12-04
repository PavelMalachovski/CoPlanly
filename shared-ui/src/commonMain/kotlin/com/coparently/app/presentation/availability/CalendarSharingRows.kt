package com.coparently.app.presentation.availability

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.domain.availability.CalendarSharePolicy
import com.coparently.app.domain.availability.ShareMode
import com.coparently.app.domain.availability.ShareStatus
import com.coparently.app.presentation.common.AdaptiveSwitch
import com.coparently.app.presentation.common.AppIcon
import com.coparently.app.presentation.common.CoParentCalendarState
import com.coparently.app.presentation.common.ConfirmationDialog
import com.coparently.app.presentation.common.GroupLabel
import com.coparently.app.presentation.common.ParentNames
import com.coparently.app.presentation.common.SectionGroup
import com.coparently.app.presentation.common.SectionGroupScope
import com.coparently.app.presentation.common.SectionRow
import com.coparently.app.presentation.common.nativeControls
import com.coparently.app.presentation.theme.IconSizes
import com.coparently.app.resources.Res
import com.coparently.app.resources.calendar_sharing_ask
import com.coparently.app.resources.calendar_sharing_ask_again
import com.coparently.app.resources.calendar_sharing_ask_again_from
import com.coparently.app.resources.calendar_sharing_group
import com.coparently.app.resources.calendar_sharing_layer
import com.coparently.app.resources.calendar_sharing_mode_busy
import com.coparently.app.resources.calendar_sharing_mode_titles
import com.coparently.app.resources.calendar_sharing_owner_none
import com.coparently.app.resources.calendar_sharing_owner_requested
import com.coparently.app.resources.calendar_sharing_owner_title
import com.coparently.app.resources.calendar_sharing_stop
import com.coparently.app.resources.calendar_sharing_stop_body
import com.coparently.app.resources.calendar_sharing_stop_confirm
import com.coparently.app.resources.calendar_sharing_stop_title
import com.coparently.app.resources.calendar_sharing_top_bar
import com.coparently.app.resources.calendar_sharing_viewer_asked
import com.coparently.app.resources.calendar_sharing_viewer_closed
import com.coparently.app.resources.calendar_sharing_viewer_declined
import com.coparently.app.resources.calendar_sharing_viewer_none
import com.coparently.app.resources.calendar_sharing_viewer_title
import com.coparently.app.resources.calendar_sharing_viewer_unreadable
import com.coparently.app.resources.calendar_sharing_withdraw
import com.coparently.app.utils.readerMediumDateAt
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Clock

/** The co-parent's calendar as this parent, its viewer, sees it in Settings (§ Asking and answering). */
sealed interface ViewerRow {

    /** No share: "Ask for access". */
    data object NotShared : ViewerRow

    /** This parent asked: "Waiting for {co-parent}", with Withdraw. */
    data object Asked : ViewerRow

    /**
     * The co-parent declined, or closed the share.
     *
     * @property closed Whether it was closed after being granted, rather than declined.
     * @property askAgainFromMillis When the seven-day hold ends, or null once this parent may ask again.
     */
    data class Refused(val closed: Boolean, val askAgainFromMillis: Long?) : ViewerRow

    /**
     * The co-parent shares their calendar.
     *
     * @property mode What they share.
     * @property readable Whether their layer reads; while it does not, the row says so and the switches stay.
     * @property layerOn Whether this parent shows it on their calendar.
     * @property inHeader Whether the co-parent's avatar is in this parent's header.
     */
    data class Granted(val mode: ShareMode, val readable: Boolean, val layerOn: Boolean, val inHeader: Boolean) :
        ViewerRow
}

/** This parent's own calendar as Settings says it is shared with the co-parent. */
sealed interface OwnerRow {

    /** Not shared and not asked for: nothing to do here. */
    data object NotShared : OwnerRow

    /** The co-parent asked: the row opens the answer sheet. */
    data object Requested : OwnerRow

    /** Shared in [mode]: the row opens the sheet to narrow, widen or close it. */
    data class Shared(val mode: ShareMode) : OwnerRow
}

/** [state] as the viewer's row draws it, the hold measured at [nowMillis]. */
fun viewerRowOf(state: CoParentCalendarState, nowMillis: Long): ViewerRow = when (state) {
    CoParentCalendarState.None -> ViewerRow.NotShared
    is CoParentCalendarState.Asked -> ViewerRow.Asked
    is CoParentCalendarState.Refused -> ViewerRow.Refused(
        closed = state.share.status == ShareStatus.CLOSED,
        askAgainFromMillis = holdEnd(state.share, nowMillis)
    )
    is CoParentCalendarState.Granted -> ViewerRow.Granted(
        mode = state.share.mode ?: ShareMode.BUSY,
        readable = true,
        layerOn = state.layerOn,
        inHeader = state.inHeader
    )
    is CoParentCalendarState.Unavailable -> ViewerRow.Granted(
        mode = state.share.mode ?: ShareMode.BUSY,
        readable = false,
        layerOn = state.layerOn,
        inHeader = state.inHeader
    )
}

/** [share] (this parent's own) as the owner's row draws it. */
fun ownerRowOf(share: CalendarShare?): OwnerRow = when (share?.status) {
    ShareStatus.REQUESTED -> OwnerRow.Requested
    ShareStatus.GRANTED -> OwnerRow.Shared(share?.mode ?: ShareMode.BUSY)
    null, ShareStatus.DECLINED, ShareStatus.CLOSED -> OwnerRow.NotShared
}

/** When [share]'s hold ends, or null once the viewer may ask again at [nowMillis]. */
private fun holdEnd(share: CalendarShare, nowMillis: Long): Long? =
    if (CalendarSharePolicy.canAskAgain(share, nowMillis)) {
        null
    } else {
        share.decidedAtMillis?.plus(CalendarSharePolicy.HOLD_MILLIS)
    }

/**
 * What the Calendars group draws.
 *
 * @property coParentName The co-parent's name, as the family on screen names them.
 * @property viewer Their calendar, as this parent views it.
 * @property owner This parent's calendar, as shared with them.
 */
data class CalendarSharingRows(val coParentName: String, val viewer: ViewerRow, val owner: OwnerRow)

/**
 * What the Calendars group's controls do.
 *
 * @property onAsk Asks for access, or asks again.
 * @property onWithdraw Withdraws this parent's waiting request.
 * @property onStop Stops viewing a granted share (the caller asks first).
 * @property onLayerOn Shows or hides the co-parent's calendar on this parent's calendar.
 * @property onInHeader Puts the co-parent's avatar in the header, or takes it out.
 * @property onOpenMine Opens the answer sheet for this parent's own calendar.
 */
data class CalendarSharingRowActions(
    val onAsk: () -> Unit,
    val onWithdraw: () -> Unit,
    val onStop: () -> Unit,
    val onLayerOn: (Boolean) -> Unit,
    val onInHeader: (Boolean) -> Unit,
    val onOpenMine: () -> Unit
)

/**
 * Settings → Sync → **Calendars** (design 2026-12-04, § Asking and answering): a labelled group of
 * two subjects, the co-parent's calendar and this parent's own, in the one row anatomy (at most one
 * trailing control each). Stateless; the caller decides whether it is drawn at all.
 */
@Composable
fun CalendarSharingGroup(
    rows: CalendarSharingRows,
    actions: CalendarSharingRowActions,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        GroupLabel(stringResource(Res.string.calendar_sharing_group))
        SectionGroup {
            ViewerRows(rows.coParentName, rows.viewer, actions)
            Divider()
            OwnerRowView(rows.coParentName, rows.owner, actions.onOpenMine)
        }
    }
}

/** The co-parent's calendar: its state and its one action, then, while granted, the two switches and Stop. */
@Composable
private fun SectionGroupScope.ViewerRows(name: String, viewer: ViewerRow, actions: CalendarSharingRowActions) {
    val title = stringResource(Res.string.calendar_sharing_viewer_title, name)
    when (viewer) {
        ViewerRow.NotShared -> SectionRow(
            title = title,
            icon = Icons.Default.EventBusy,
            supporting = stringResource(Res.string.calendar_sharing_viewer_none),
            trailing = { RowButton(Res.string.calendar_sharing_ask, actions.onAsk) },
            stackTrailingAtLargeFont = true
        )
        ViewerRow.Asked -> SectionRow(
            title = title,
            icon = Icons.Default.EventBusy,
            supporting = stringResource(Res.string.calendar_sharing_viewer_asked, name),
            trailing = { RowButton(Res.string.calendar_sharing_withdraw, actions.onWithdraw) },
            stackTrailingAtLargeFont = true
        )
        is ViewerRow.Refused -> {
            // "Ask again" only once the hold has passed; until then the line says from when.
            val askAgain: (@Composable () -> Unit)? = if (viewer.askAgainFromMillis == null) {
                { RowButton(Res.string.calendar_sharing_ask_again, actions.onAsk) }
            } else {
                null
            }
            SectionRow(
                title = title,
                icon = Icons.Default.EventBusy,
                supporting = refusedText(viewer, name),
                trailing = askAgain,
                stackTrailingAtLargeFont = true
            )
        }
        is ViewerRow.Granted -> GrantedRows(title, viewer, actions)
    }
}

/** A granted share: what it shows (and whether it reads), the layer and header switches, then Stop. */
@Composable
private fun SectionGroupScope.GrantedRows(
    title: String,
    viewer: ViewerRow.Granted,
    actions: CalendarSharingRowActions
) {
    val mode = stringResource(modeLabel(viewer.mode))
    SectionRow(
        title = title,
        icon = Icons.Default.EventBusy,
        supporting = if (viewer.readable) {
            mode
        } else {
            mode + "\n" + stringResource(Res.string.calendar_sharing_viewer_unreadable)
        }
    )
    // Shown while the layer does not read too: a parent who removed the avatar can bring it back.
    Divider()
    SwitchRow(Icons.Default.Visibility, Res.string.calendar_sharing_layer, viewer.layerOn, actions.onLayerOn)
    Divider()
    SwitchRow(Icons.Default.Person, Res.string.calendar_sharing_top_bar, viewer.inHeader, actions.onInHeader)
    Divider()
    SectionRow(
        title = stringResource(Res.string.calendar_sharing_stop),
        icon = Icons.Default.Close,
        iconTint = MaterialTheme.colorScheme.error,
        titleColor = MaterialTheme.colorScheme.error,
        onClick = actions.onStop,
        nativeChevron = false
    )
}

/** "Declined" or "Closed by {co-parent}", and while the hold lasts, when asking again becomes possible. */
@Composable
private fun refusedText(viewer: ViewerRow.Refused, name: String): String {
    val status = if (viewer.closed) {
        stringResource(Res.string.calendar_sharing_viewer_closed, name)
    } else {
        stringResource(Res.string.calendar_sharing_viewer_declined)
    }
    val from = viewer.askAgainFromMillis ?: return status
    return status + "\n" + stringResource(Res.string.calendar_sharing_ask_again_from, readerMediumDateAt(from))
}

/** This parent's own calendar: not shared (a hint, nothing to do), asked for, or shared in a mode. */
@Composable
private fun OwnerRowView(name: String, owner: OwnerRow, onOpen: () -> Unit) {
    val title = stringResource(Res.string.calendar_sharing_owner_title, name)
    when (owner) {
        OwnerRow.NotShared -> SectionRow(
            title = title,
            icon = Icons.Default.Share,
            supporting = stringResource(Res.string.calendar_sharing_owner_none)
        )
        OwnerRow.Requested -> SectionRow(
            title = title,
            icon = Icons.Default.Share,
            supporting = stringResource(Res.string.calendar_sharing_owner_requested, name),
            supportingColor = MaterialTheme.colorScheme.primary,
            onClick = onOpen,
            trailing = { Chevron() }
        )
        is OwnerRow.Shared -> SectionRow(
            title = title,
            icon = Icons.Default.Share,
            supporting = stringResource(modeLabel(owner.mode)),
            onClick = onOpen,
            trailing = { Chevron() }
        )
    }
}

/** A row whose one trailing control is a switch, flipped by the whole row under native controls. */
@Composable
private fun SwitchRow(icon: ImageVector, title: StringResource, checked: Boolean, onChange: (Boolean) -> Unit) {
    val label = stringResource(title)
    SectionRow(
        title = label,
        icon = icon,
        trailing = {
            AdaptiveSwitch(
                checked = checked,
                modifier = Modifier.semantics { contentDescription = label },
                onCheckedChange = onChange,
                accessibilityLabel = label
            )
        },
        onToggle = { onChange(!checked) },
        toggled = checked
    )
}

/** A row's one action, as text. */
@Composable
private fun RowButton(label: StringResource, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(stringResource(label)) }
}

/** The trailing chevron on a row that opens something; the grouped row draws its own under native controls. */
@Composable
private fun Chevron() {
    if (nativeControls() != null) return
    AppIcon(
        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(IconSizes.Standard)
    )
}

/** What a mode is called on the rows and the sheet. */
internal fun modeLabel(mode: ShareMode): StringResource = when (mode) {
    ShareMode.BUSY -> Res.string.calendar_sharing_mode_busy
    ShareMode.TITLES -> Res.string.calendar_sharing_mode_titles
}

/**
 * Settings' Calendars group with its sheet and dialogs, for the family on screen: nothing at all
 * while calendar sharing is off or the family has no co-parent. Stop asks first; the owner's row
 * opens [CalendarShareAnswerSheet] to answer a request, or to narrow, widen or close a share; a
 * move that did not land is said in [snackbarHostState], the screen's own.
 *
 * @param parentNames The family on screen's parents, to name the co-parent.
 */
@Composable
fun CalendarSharingSettings(
    parentNames: ParentNames,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    viewModel: CalendarSharingViewModel = koinViewModel()
) {
    val state by viewModel.state.collectAsState()
    val shown = state as? CalendarSharingState.Shown ?: return
    val name = parentNames.labelForUid(shown.scope.coParentUid)
    var ownerSheet by rememberSaveable { mutableStateOf(false) }
    var confirmStop by rememberSaveable { mutableStateOf(false) }
    // The hold is measured when the state arrives; a week-long hold needs no clock that ticks.
    val now = remember(shown) { Clock.System.now().toEpochMilliseconds() }
    CalendarSharingGroup(
        rows = CalendarSharingRows(name, viewerRowOf(shown.viewer, now), ownerRowOf(shown.myShare)),
        actions = CalendarSharingRowActions(
            onAsk = { viewModel.ask(shown.scope, shown.viewer.shareOrNull()) },
            onWithdraw = { viewModel.withdrawOrStop(shown.scope) },
            onStop = { confirmStop = true },
            onLayerOn = viewModel::setLayerOn,
            onInHeader = viewModel::setInHeader,
            onOpenMine = { ownerSheet = true }
        ),
        modifier = modifier
    )
    if (ownerSheet) {
        val granted = shown.myShare?.takeIf { it.status == ShareStatus.GRANTED }
        CalendarShareAnswerSheet(
            coParentName = name,
            current = granted?.let { it.mode ?: ShareMode.BUSY },
            googleCounts = shown.googleCounts,
            onChoose = { choice ->
                ownerSheet = false
                ownerMove(viewModel, shown.scope, answering = granted == null, choice = choice)
            },
            onDismiss = { ownerSheet = false }
        )
    }
    if (confirmStop) {
        ConfirmationDialog(
            title = stringResource(Res.string.calendar_sharing_stop_title),
            message = stringResource(Res.string.calendar_sharing_stop_body),
            confirmText = stringResource(Res.string.calendar_sharing_stop_confirm),
            onConfirm = {
                confirmStop = false
                viewModel.withdrawOrStop(shown.scope)
            },
            onDismiss = { confirmStop = false },
            isDestructive = true
        )
    }
    CalendarSharingPrompts(viewModel) { message -> snackbarHostState.showSnackbar(message) }
}

/** The owner's [choice] from the sheet: an answer to a waiting request, or a change of a granted share. */
private fun ownerMove(
    viewModel: CalendarSharingViewModel,
    scope: SharingScope,
    answering: Boolean,
    choice: CalendarShareChoice
) {
    val mode = choice.toMode()
    when {
        answering -> viewModel.answer(scope, mode)
        mode == null -> viewModel.close(scope)
        else -> viewModel.changeMode(scope, mode)
    }
}
