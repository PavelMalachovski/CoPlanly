package com.coparently.app.presentation.availability

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.coparently.app.presentation.common.ConfirmationDialog
import com.coparently.app.presentation.common.UiText
import com.coparently.app.presentation.common.asString
import com.coparently.app.presentation.common.rememberUiTextResolver
import com.coparently.app.resources.Res
import com.coparently.app.resources.calendar_sharing_failed_answer
import com.coparently.app.resources.calendar_sharing_failed_change
import com.coparently.app.resources.calendar_sharing_failed_consent
import com.coparently.app.resources.calendar_sharing_failed_request
import com.coparently.app.resources.calendar_sharing_too_soon
import com.coparently.app.resources.calendar_titles_consent_agree
import com.coparently.app.resources.calendar_titles_consent_body
import com.coparently.app.resources.calendar_titles_consent_title
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The titles consent (design 2026-12-04, Goal 3), asked before this parent first shares
 * "Everything": event names can reveal health, relationships and other people, and the co-parent
 * reads them. [onAgree] records the consent (version `CALENDAR_TITLES_CONSENT_VERSION`) and then
 * makes the move it held; [onDismiss] writes nothing. Change the wording and bump that version
 * together, so a parent who agreed to the old text is asked again.
 *
 * The phone's own alert on the iPhone ([ConfirmationDialog]), Material's dialog on Android.
 */
@Composable
fun CalendarTitlesConsentDialog(onAgree: () -> Unit, onDismiss: () -> Unit) {
    ConfirmationDialog(
        title = stringResource(Res.string.calendar_titles_consent_title),
        message = stringResource(Res.string.calendar_titles_consent_body),
        confirmText = stringResource(Res.string.calendar_titles_consent_agree),
        onConfirm = onAgree,
        onDismiss = onDismiss
    )
}

/**
 * What every surface that moves a calendar share shows besides its rows: the titles consent while a
 * move to "Everything" waits on it, and each move that did not land, worded and handed to
 * [onFailure] (the screen's snackbar).
 */
@Composable
fun CalendarSharingPrompts(viewModel: CalendarSharingViewModel, onFailure: suspend (String) -> Unit) {
    val pending by viewModel.titlesPending.collectAsState()
    if (pending != null) {
        CalendarTitlesConsentDialog(onAgree = viewModel::agreeToTitles, onDismiss = viewModel::cancelTitles)
    }
    val resolver = rememberUiTextResolver()
    val show by rememberUpdatedState(onFailure)
    LaunchedEffect(viewModel) {
        viewModel.failures.collect { failure -> show(UiText.Res(failure.message).asString(resolver)) }
    }
}

/** The sentence a failed move is told in. */
internal val CalendarSharingFailure.message: StringResource
    get() = when (this) {
        CalendarSharingFailure.REQUEST -> Res.string.calendar_sharing_failed_request
        CalendarSharingFailure.TOO_SOON -> Res.string.calendar_sharing_too_soon
        CalendarSharingFailure.ANSWER -> Res.string.calendar_sharing_failed_answer
        CalendarSharingFailure.CHANGE -> Res.string.calendar_sharing_failed_change
        CalendarSharingFailure.CONSENT -> Res.string.calendar_sharing_failed_consent
    }
