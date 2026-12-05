package com.coparently.app.presentation.consent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.coparently.app.presentation.common.HeroIcon
import com.coparently.app.presentation.platform.LocalAppBuildValues
import com.coparently.app.presentation.platform.LocalOpenUrl
import com.coparently.app.presentation.theme.Spacing
import com.coparently.app.resources.Res
import com.coparently.app.resources.consent_accept
import com.coparently.app.resources.consent_body
import com.coparently.app.resources.consent_changeable
import com.coparently.app.resources.consent_data_control
import com.coparently.app.resources.consent_data_health
import com.coparently.app.resources.consent_data_shared
import com.coparently.app.resources.consent_data_title
import com.coparently.app.resources.consent_data_where
import com.coparently.app.resources.consent_decline
import com.coparently.app.resources.consent_never
import com.coparently.app.resources.consent_privacy_policy_link
import com.coparently.app.resources.consent_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * The first-run question about analytics and crash reporting (REL-5).
 *
 * **It is a question, not a notice.** There is no dismiss, no "continue" that quietly means yes,
 * and the two buttons are the two answers — which is what makes it a consent rather than a
 * disclosure. Declining is the *first* of the two and carries no penalty anywhere in the app;
 * everything works identically either way, and the copy says so rather than leaving a parent to
 * wonder what they are giving up.
 *
 * **It runs before sign-in**, because both SDKs would otherwise have collected a session before
 * anyone had been asked. That is also why it is a route of its own rather than a step inside the
 * onboarding wizard: the wizard belongs to an account, and this question is older than the account.
 *
 * The answer is changeable afterwards from Settings → App, which is the other half of what makes
 * this a consent — a decision you cannot revisit is not one.
 *
 * **It opens with what happens to the parent's data** (GDPR Art. 13, December 2026, owner
 * decision): four facts — what the co-parent sees, that a child's health details wait for their
 * own consent, where records are kept, and that everything can be exported or deleted — above the
 * question. They are a notice, not a consent: nothing is ticked, and the core service rests on the
 * contract (Art. 6(1)(b)), never on a bundled "I agree to everything", which Art. 7(4) would make
 * invalid. Each fact must stay true of the code; change the string with the rule under it.
 *
 * @param onAnswered Called once the answer is stored, to leave this screen.
 * @param viewModel Stores the answer.
 */
@Composable
fun TelemetryConsentScreen(
    onAnswered: () -> Unit,
    viewModel: TelemetryConsentViewModel = koinViewModel()
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.XL, vertical = Spacing.XXL),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.L)
    ) {
        HeroIcon(Icons.Default.Lock)
        DataNotice()
        HorizontalDivider()
        Text(
            text = stringResource(Res.string.consent_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            // Centred on every line, as on one: a wrapped title was drawn start-aligned.
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            text = stringResource(Res.string.consent_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        // What is *not* covered by the answer, said plainly. A parent who reads "we collect
        // usage data" in an app holding their child's medical profile will assume the worst
        // unless the boundary is stated, and the boundary is real: nothing a family types
        // has ever been part of this.
        Text(
            text = stringResource(Res.string.consent_never),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = stringResource(Res.string.consent_changeable),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ConsentPrivacyPolicyLink()

        Spacer(modifier = Modifier.size(8.dp))

        // Decline first and as the visually quieter control. The order is deliberate: a consent
        // whose refusal is harder to find than its acceptance is a dark pattern, and this one
        // costs the user nothing.
        OutlinedButton(
            onClick = {
                viewModel.answer(granted = false)
                onAnswered()
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(Res.string.consent_decline))
        }
        Button(
            onClick = {
                viewModel.answer(granted = true)
                onAnswered()
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(Res.string.consent_accept))
        }
    }
}

/**
 * What happens to a parent's data, in four sentences (GDPR Art. 13), before the question: what the
 * co-parent sees, the health details' own consent, where records are kept, and that everything can
 * be exported or deleted. A heading for TalkBack, then the facts in reading order.
 */
@Composable
private fun DataNotice() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.S)
    ) {
        Text(
            text = stringResource(Res.string.consent_data_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { heading() }
        )
        for (fact in DATA_FACTS) {
            Text(
                text = stringResource(fact),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** The notice's facts, in the order a parent asks them: who sees it, health, where, and leaving. */
private val DATA_FACTS = listOf(
    Res.string.consent_data_shared,
    Res.string.consent_data_health,
    Res.string.consent_data_where,
    Res.string.consent_data_control
)

/**
 * The full account of what is processed, for whoever wants more than three sentences before
 * answering (REL-4). Renders nothing until the policy is hosted (`AppBuildValues.privacyPolicyUrl`,
 * blank in the build until then), nor where the phone opens no link.
 */
@Composable
private fun ConsentPrivacyPolicyLink() {
    val openUrl = LocalOpenUrl.current
    val url = LocalAppBuildValues.current.privacyPolicyUrl
    if (url == null || !openUrl.available) return
    TextButton(onClick = { openUrl.open(url) }) {
        Text(stringResource(Res.string.consent_privacy_policy_link))
    }
}
