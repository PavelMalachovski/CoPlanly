package com.coparently.app.presentation.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.coparently.app.domain.feed.CalendarFeedLink
import com.coparently.app.presentation.billing.LocalPaidActionGate
import com.coparently.app.presentation.billing.PaidFeature
import com.coparently.app.presentation.common.AppIcon
import com.coparently.app.presentation.common.AppSnackbarHost
import com.coparently.app.presentation.common.EmptyState
import com.coparently.app.presentation.common.ExpandableDetails
import com.coparently.app.presentation.common.GroupLabel
import com.coparently.app.presentation.common.PushedTopBar
import com.coparently.app.presentation.common.SectionGroup
import com.coparently.app.presentation.common.SectionRow
import com.coparently.app.presentation.common.asString
import com.coparently.app.presentation.common.nativeControls
import com.coparently.app.presentation.common.readerLanguage
import com.coparently.app.presentation.common.rememberUiTextResolver
import com.coparently.app.presentation.platform.LocalSensitiveClipboard
import com.coparently.app.presentation.platform.LocalShareSheet
import com.coparently.app.presentation.theme.ScreenContainerColor
import com.coparently.app.presentation.theme.Spacing
import com.coparently.app.resources.Res
import com.coparently.app.resources.calendar_feed_copy
import com.coparently.app.resources.calendar_feed_create
import com.coparently.app.resources.calendar_feed_created_supporting
import com.coparently.app.resources.calendar_feed_created_title
import com.coparently.app.resources.calendar_feed_details
import com.coparently.app.resources.calendar_feed_done
import com.coparently.app.resources.calendar_feed_empty
import com.coparently.app.resources.calendar_feed_excluded
import com.coparently.app.resources.calendar_feed_included
import com.coparently.app.resources.calendar_feed_intro
import com.coparently.app.resources.calendar_feed_link_title
import com.coparently.app.resources.calendar_feed_link_unused
import com.coparently.app.resources.calendar_feed_link_used
import com.coparently.app.resources.calendar_feed_links_label
import com.coparently.app.resources.calendar_feed_no_family
import com.coparently.app.resources.calendar_feed_revoke
import com.coparently.app.resources.calendar_feed_revoke_confirm
import com.coparently.app.resources.calendar_feed_revoke_confirm_text
import com.coparently.app.resources.calendar_feed_revoke_confirm_title
import com.coparently.app.resources.calendar_feed_share
import com.coparently.app.resources.calendar_feed_share_chooser
import com.coparently.app.resources.calendar_feed_share_message
import com.coparently.app.resources.calendar_feed_title
import com.coparently.app.resources.calendar_feed_warning
import com.coparently.app.resources.common_back
import com.coparently.app.resources.common_dialog_cancel
import com.coparently.app.utils.readerMediumDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Instant

/**
 * Read-only calendar links for a parent whose phone cannot run the app (MON-17).
 *
 * The explanation comes first and says exactly what the link is and is not — design item 8: a
 * subscribed calendar is not the app, it shows no chat and changes nothing, and a parent who
 * expects either would be misled by a screen that let them assume it. Then the one action, the
 * link just made (the only time its URL can be seen), and the list with a revoke per link.
 *
 * @param onNavigateUp Returns to Settings.
 * @param viewModel Screen state.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarFeedScreen(
    onNavigateUp: () -> Unit,
    viewModel: CalendarFeedViewModel = koinViewModel()
) {
    val paidGate = LocalPaidActionGate.current
    val state by viewModel.state.collectAsState()
    val textResolver = rememberUiTextResolver()
    // The feed's language: the one the app speaks. On Android `Locale.getDefault()`'s language, which
    // `AppLocale.follow` keeps on the app's language (the configuration's first locale before 11f).
    val language = readerLanguage()
    val snackbarHostState = remember { SnackbarHostState() }
    var revoking by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(state.message) {
        state.message?.let { message ->
            snackbarHostState.showSnackbar(message.asString(textResolver))
            viewModel.messageShown()
        }
    }

    Scaffold(
        containerColor = ScreenContainerColor,
        snackbarHost = { AppSnackbarHost(hostState = snackbarHostState) },
        topBar = {
            PushedTopBar(
                title = stringResource(Res.string.calendar_feed_title),
                backLabel = stringResource(Res.string.common_back),
                onBack = onNavigateUp
            )
        }
    ) { padding ->
        FeedBody(
            state = state,
            // Revoking stays free (spec §5); making a new link is paid.
            onCreate = { paidGate.guard(PaidFeature.CALENDAR_LINK) { viewModel.create(language) } },
            onDone = viewModel::dismissCreated,
            onRevoke = { feedId -> revoking = feedId },
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        )
    }

    revoking?.let { feedId ->
        RevokeDialog(
            onConfirm = {
                viewModel.revoke(feedId)
                revoking = null
            },
            onDismiss = { revoking = null }
        )
    }
}

/**
 * The screen below its top bar: the explanation, the one action, the link just made, the list.
 *
 * @param state What to show
 * @param onCreate Makes a new link
 * @param onDone Forgets the link just made
 * @param onRevoke Asks to revoke the link with this id
 * @param modifier Carries the Scaffold padding
 */
@Composable
private fun FeedBody(
    state: CalendarFeedUiState,
    onCreate: () -> Unit,
    onDone: () -> Unit,
    onRevoke: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!state.isLoading && state.familyId == null) {
        EmptyState(
            icon = Icons.Default.Link,
            title = stringResource(Res.string.calendar_feed_no_family),
            modifier = modifier
        )
        return
    }
    // The phone's share sheet and clipboard (MON-24 phase 2, slice 11f); each action is offered only
    // where the phone has it (the iPhone has neither yet: the link is read off the screen there).
    val shareSheet = LocalShareSheet.current
    val clipboard = LocalSensitiveClipboard.current
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(Spacing.L),
        verticalArrangement = Arrangement.spacedBy(Spacing.L)
    ) {
        Text(
            text = stringResource(Res.string.calendar_feed_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val canCreate = !state.isBusy && state.familyId != null
        SectionGroup {
            SectionRow(
                icon = Icons.Default.AddLink,
                title = stringResource(Res.string.calendar_feed_create),
                onClick = if (canCreate) onCreate else null
            )
        }
        // Under the action, because it is what a parent must know before sharing a link.
        Text(
            text = stringResource(Res.string.calendar_feed_warning),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        state.created?.let { created ->
            // The share sheet for a new link: the `webcal://` form to tap on an iPhone, and the
            // https one.
            val shareText = stringResource(Res.string.calendar_feed_share_message, created.webcalUrl, created.url)
            val chooserTitle = stringResource(Res.string.calendar_feed_share_chooser)
            val clipLabel = stringResource(Res.string.calendar_feed_title)
            CreatedLink(
                onShare = { shareSheet.shareText(shareText, chooserTitle) }.takeIf { shareSheet.available },
                onCopy = { clipboard.copySensitive(clipLabel, created.url) }.takeIf { clipboard.available },
                onDone = onDone
            )
        }
        FeedLinks(
            links = state.links,
            isLoading = state.isLoading,
            busy = state.isBusy,
            onRevoke = onRevoke
        )
        FeedExplanation()
    }
}

/**
 * What a link carries and what it never carries, folded under the links (UX audit M10): the screen
 * used to open on four paragraphs before its one action.
 */
@Composable
private fun FeedExplanation() {
    ExpandableDetails(label = stringResource(Res.string.calendar_feed_details)) {
        listOf(Res.string.calendar_feed_included, Res.string.calendar_feed_excluded).forEach { res ->
            Text(
                text = stringResource(res),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * The link just made: the one moment its address exists outside the calendar it goes to.
 *
 * @param onShare Shares the link, or null where the phone has no share sheet
 * @param onCopy Copies the link, or null where the phone has no clipboard for it
 */
@Composable
private fun CreatedLink(
    onShare: (() -> Unit)?,
    onCopy: (() -> Unit)?,
    onDone: () -> Unit
) {
    Column {
        SectionGroup {
            SectionRow(
                icon = Icons.Default.Link,
                title = stringResource(Res.string.calendar_feed_created_title),
                supporting = stringResource(Res.string.calendar_feed_created_supporting)
            )
            onShare?.let { share ->
                Divider()
                SectionRow(
                    icon = Icons.Default.Share,
                    title = stringResource(Res.string.calendar_feed_share),
                    onClick = share
                )
            }
            onCopy?.let { copy ->
                Divider()
                SectionRow(
                    icon = Icons.Default.ContentCopy,
                    title = stringResource(Res.string.calendar_feed_copy),
                    onClick = copy
                )
            }
        }
        TextButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.calendar_feed_done))
        }
    }
}

/** The parent's live links to this family, each with its one control: revoke. */
@Composable
private fun FeedLinks(
    links: List<CalendarFeedLink>,
    isLoading: Boolean,
    busy: Boolean,
    onRevoke: (String) -> Unit
) {
    Column {
        GroupLabel(stringResource(Res.string.calendar_feed_links_label))
        if (links.isEmpty()) {
            if (!isLoading) {
                EmptyState(
                    icon = Icons.Default.Link,
                    title = stringResource(Res.string.calendar_feed_empty),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            return@Column
        }
        SectionGroup {
            links.forEachIndexed { index, link ->
                FeedLinkRow(link = link, enabled = !busy, onRevoke = { onRevoke(link.feedId) })
                if (index != links.lastIndex) Divider()
            }
        }
    }
}

/** One link: when it was made, whether a calendar has fetched it, and the revoke control. */
@Composable
private fun FeedLinkRow(link: CalendarFeedLink, enabled: Boolean, onRevoke: () -> Unit) {
    val made = remember(link.createdAtMillis) { formatDay(link.createdAtMillis) }
    val used = remember(link.lastUsedAtMillis) { formatDay(link.lastUsedAtMillis) }
    SectionRow(
        icon = Icons.Default.Link,
        title = stringResource(Res.string.calendar_feed_link_title, made),
        // Creating a link stamps it as used at that moment; only a later fetch is a calendar.
        supporting = if (link.lastUsedAtMillis > link.createdAtMillis) {
            stringResource(Res.string.calendar_feed_link_used, used)
        } else {
            stringResource(Res.string.calendar_feed_link_unused)
        },
        trailing = {
            IconButton(onClick = onRevoke, enabled = enabled) {
                AppIcon(
                    imageVector = Icons.Default.LinkOff,
                    contentDescription = stringResource(Res.string.calendar_feed_revoke),
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    )
}

/**
 * Revoking asks once, and says what it does and does not do: under the iPhone's native controls as
 * its own action sheet, with Revoke in red.
 */
@Composable
private fun RevokeDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val native = nativeControls()
    if (native != null) {
        native.Confirm(
            title = stringResource(Res.string.calendar_feed_revoke_confirm_title),
            message = stringResource(Res.string.calendar_feed_revoke_confirm_text),
            confirmText = stringResource(Res.string.calendar_feed_revoke_confirm),
            dismissText = stringResource(Res.string.common_dialog_cancel),
            destructive = true,
            asActionSheet = true,
            onConfirm = onConfirm,
            onDismiss = onDismiss
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.calendar_feed_revoke_confirm_title)) },
        text = { Text(stringResource(Res.string.calendar_feed_revoke_confirm_text)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(Res.string.calendar_feed_revoke_confirm),
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.common_dialog_cancel))
            }
        }
    )
}

/** An epoch-millis instant as a medium date in the reader's locale, on the phone's own day. */
private fun formatDay(millis: Long): String =
    readerMediumDate(Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.currentSystemDefault()).date)
