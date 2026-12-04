package com.coparently.app.presentation.availability

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.domain.availability.ShareMode
import com.coparently.app.presentation.changerequests.CalendarShareRequestRow
import com.coparently.app.presentation.common.AdaptiveSheet
import com.coparently.app.presentation.common.AppIcon
import com.coparently.app.presentation.common.LocalAppMessages
import com.coparently.app.presentation.common.SheetHeight
import com.coparently.app.presentation.theme.IconSizes
import com.coparently.app.presentation.theme.Spacing
import com.coparently.app.presentation.theme.titleMediumEmphasized
import com.coparently.app.resources.Res
import com.coparently.app.resources.calendar_sharing_answer_no
import com.coparently.app.resources.calendar_sharing_close
import com.coparently.app.resources.calendar_sharing_current
import com.coparently.app.resources.calendar_sharing_mode_busy
import com.coparently.app.resources.calendar_sharing_mode_titles
import com.coparently.app.resources.calendar_sharing_owner_title
import com.coparently.app.resources.calendar_sharing_sheet_busy
import com.coparently.app.resources.calendar_sharing_sheet_everything
import com.coparently.app.resources.calendar_sharing_sheet_google
import com.coparently.app.resources.calendar_sharing_sheet_request_title
import com.coparently.app.resources.calendar_sharing_sheet_settings
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** The owner's three answers: titles, busy times, or no (a decline, or a closing of a granted share). */
enum class CalendarShareChoice {
    /** Times with the events' names. */
    EVERYTHING,

    /** Times alone. */
    BUSY,

    /** No: declines a request, or closes a granted share. */
    NO
}

/**
 * The owner's sheet (design 2026-12-04, § Asking and answering): what the co-parent would see in
 * each mode, in a sentence each, then **Everything**, **Busy times only** and **No** — or, for a
 * share already granted, the same two modes (the current one marked) and **Close access**.
 *
 * @param coParentName The co-parent's name, as the family on screen names them.
 * @param current The mode a granted share is in, or null while answering a request.
 * @param googleCounts Whether Google Calendar imports are part of what is shared (the Google flag);
 *   the sheet mentions Google only then.
 * @param onChoose The owner's choice; the caller closes the sheet and acts on it.
 * @param onDismiss The sheet was closed without a choice.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarShareAnswerSheet(
    coParentName: String,
    current: ShareMode?,
    googleCounts: Boolean,
    onChoose: (CalendarShareChoice) -> Unit,
    onDismiss: () -> Unit
) {
    val body: @Composable () -> Unit = {
        CalendarShareAnswerContent(coParentName, current, googleCounts, onChoose)
    }
    AdaptiveSheet(
        onDismiss = onDismiss,
        height = SheetHeight.Medium,
        material = {
            ModalBottomSheet(onDismissRequest = onDismiss) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) { body() }
            }
        },
        content = body,
        scrollable = true
    )
}

/** The sheet's body, apart from the sheet so a screenshot can draw it. */
@Composable
fun CalendarShareAnswerContent(
    coParentName: String,
    current: ShareMode?,
    googleCounts: Boolean,
    onChoose: (CalendarShareChoice) -> Unit,
    modifier: Modifier = Modifier
) {
    val noLabel = if (current == null) Res.string.calendar_sharing_answer_no else Res.string.calendar_sharing_close
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = Spacing.L, vertical = Spacing.M),
        verticalArrangement = Arrangement.spacedBy(Spacing.M)
    ) {
        Text(
            text = if (current == null) {
                stringResource(Res.string.calendar_sharing_sheet_request_title, coParentName)
            } else {
                stringResource(Res.string.calendar_sharing_owner_title, coParentName)
            },
            style = MaterialTheme.typography.titleMediumEmphasized,
            modifier = Modifier.semantics { heading() }
        )
        Explanation(googleCounts)
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.S)) {
            // The spec's order; busy times filled, the answer that shares the least the easiest to give.
            ChoiceButton(Res.string.calendar_sharing_mode_titles, current == ShareMode.TITLES, filled = false) {
                onChoose(CalendarShareChoice.EVERYTHING)
            }
            ChoiceButton(Res.string.calendar_sharing_mode_busy, current == ShareMode.BUSY, filled = true) {
                onChoose(CalendarShareChoice.BUSY)
            }
            OutlinedButton(
                onClick = { onChoose(CalendarShareChoice.NO) },
                modifier = Modifier.fillMaxWidth(),
                colors = if (current == null) {
                    ButtonDefaults.outlinedButtonColors()
                } else {
                    ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                }
            ) {
                Text(stringResource(noLabel))
            }
        }
    }
}

/** What each mode shows the co-parent, whether Google's events count, and that it can be changed. */
@Composable
private fun Explanation(googleCounts: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.XS)) {
        SheetLine(Res.string.calendar_sharing_sheet_everything)
        SheetLine(Res.string.calendar_sharing_sheet_busy)
        if (googleCounts) SheetLine(Res.string.calendar_sharing_sheet_google)
        SheetLine(Res.string.calendar_sharing_sheet_settings)
    }
}

@Composable
private fun SheetLine(text: StringResource) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** A mode's button, marked with a check (and "Current choice" for TalkBack) when it is the current one. */
@Composable
private fun ChoiceButton(label: StringResource, isCurrent: Boolean, filled: Boolean, onClick: () -> Unit) {
    val content: @Composable () -> Unit = {
        if (isCurrent) {
            AppIcon(
                imageVector = Icons.Default.Check,
                contentDescription = stringResource(Res.string.calendar_sharing_current),
                modifier = Modifier.padding(end = Spacing.XS).size(IconSizes.Small)
            )
        }
        Text(stringResource(label))
    }
    if (filled) {
        Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) { content() }
    } else {
        FilledTonalButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) { content() }
    }
}

/**
 * The Requests row of the co-parent's request to see this parent's calendar (on Home and in the
 * inbox), answered in place: the row opens [CalendarShareAnswerSheet], "Everything" asks for the
 * titles consent first, and a move that did not land says so in the app's snackbar.
 *
 * @param share The waiting request, this parent its owner; the answer acts in its own family.
 * @param coParentName The co-parent's name.
 */
@Composable
fun CalendarShareRequestEntry(
    share: CalendarShare,
    coParentName: String,
    viewModel: CalendarSharingViewModel = koinViewModel()
) {
    var answering by rememberSaveable(share.familyId) { mutableStateOf(false) }
    val scope = SharingScope(familyId = share.familyId, myUid = share.ownerUid, coParentUid = share.viewerUid)
    CalendarShareRequestRow(coParentName = coParentName, onOpen = { answering = true })
    if (answering) {
        CalendarShareAnswerSheet(
            coParentName = coParentName,
            current = null,
            googleCounts = viewModel.googleCounts,
            onChoose = { choice ->
                answering = false
                viewModel.answer(scope, choice.toMode())
            },
            onDismiss = { answering = false }
        )
    }
    val appMessages = LocalAppMessages.current
    CalendarSharingPrompts(viewModel) { message -> appMessages?.show(message) }
}

/** The mode [this] grants, or null for no. */
internal fun CalendarShareChoice.toMode(): ShareMode? = when (this) {
    CalendarShareChoice.EVERYTHING -> ShareMode.TITLES
    CalendarShareChoice.BUSY -> ShareMode.BUSY
    CalendarShareChoice.NO -> null
}
