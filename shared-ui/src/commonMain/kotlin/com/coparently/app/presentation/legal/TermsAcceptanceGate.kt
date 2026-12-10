package com.coparently.app.presentation.legal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.coparently.app.presentation.common.nativeControls
import com.coparently.app.presentation.platform.LocalAppBuildValues
import com.coparently.app.presentation.platform.LocalOpenUrl
import com.coparently.app.presentation.theme.Spacing
import com.coparently.app.resources.Res
import com.coparently.app.resources.terms_accept_confirm
import com.coparently.app.resources.terms_accept_failed
import com.coparently.app.resources.terms_accept_message
import com.coparently.app.resources.terms_accept_read
import com.coparently.app.resources.terms_of_service_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Asks the signed-in parent to accept the terms of service when their profile records no
 * acceptance of the current version (legal review, December 2026: the accounts made before the
 * terms were published accepted nothing). It cannot be dismissed: "Read the terms" opens them and
 * the question stays until "I accept". Nothing is asked while the build hosts no terms
 * (`AppBuildValues.termsUrl` blank) or the phone cannot open them, so nobody accepts a text they
 * cannot read.
 *
 * Composed by [com.coparently.app.presentation.AppProviders], which the iPhone's shell composes
 * once per hosted screen: the first host claims the question, so it is asked once. Under the
 * iPhone's native controls it is the system's alert, a window of its own over every tab.
 */
@Composable
fun TermsAcceptanceGate(viewModel: TermsAcceptanceViewModel = koinViewModel()) {
    val termsUrl = LocalAppBuildValues.current.termsUrl?.takeIf { it.isNotBlank() }
    val openUrl = LocalOpenUrl.current
    val claim = remember { Any() }
    DisposableEffect(claim) {
        if (GateClaim.owner == null) GateClaim.owner = claim
        onDispose { if (GateClaim.owner === claim) GateClaim.owner = null }
    }
    val mustAccept by viewModel.mustAccept.collectAsStateWithLifecycle()
    val readable = termsUrl != null && openUrl.available
    if (readable && mustAccept && GateClaim.owner === claim) {
        TermsQuestion(viewModel = viewModel, onRead = { termsUrl?.let(openUrl::open) })
    }
}

/** The question itself: the iPhone's alert under its native controls, else Material's dialog. */
@Composable
private fun TermsQuestion(viewModel: TermsAcceptanceViewModel, onRead: () -> Unit) {
    val failed by viewModel.failed.collectAsStateWithLifecycle()
    val title = stringResource(Res.string.terms_of_service_title)
    val body = stringResource(Res.string.terms_accept_message)
    val failure = stringResource(Res.string.terms_accept_failed)
    val accept = stringResource(Res.string.terms_accept_confirm)
    val read = stringResource(Res.string.terms_accept_read)
    val native = nativeControls()
    var round by remember { mutableIntStateOf(0) }
    if (native != null) {
        // The alert's cancel reads the terms; the alert comes back (a new round), as nothing was
        // accepted, and so does it after an acceptance that could not be saved.
        key(round, failed) {
            native.Confirm(
                title = title,
                message = if (failed) "$body\n\n$failure" else body,
                confirmText = accept,
                dismissText = read,
                destructive = false,
                asActionSheet = false,
                onConfirm = viewModel::accept,
                onDismiss = {
                    onRead()
                    round += 1
                }
            )
        }
    } else {
        AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.S)) {
                    Text(body, style = MaterialTheme.typography.bodyMedium)
                    if (failed) {
                        Text(
                            text = failure,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = viewModel::accept) { Text(accept) } },
            dismissButton = { TextButton(onClick = onRead) { Text(read) } }
        )
    }
}

/** Which host draws the question, so the iPhone's per-screen hosts ask it once. Main thread only. */
private object GateClaim {
    var owner: Any? by mutableStateOf(null)
}
