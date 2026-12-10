package com.coparently.app.presentation.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.unit.dp
import com.coparently.app.domain.ai.AssistantAction
import com.coparently.app.presentation.ai.AiAssistState
import com.coparently.app.presentation.ai.AiConsentDialog
import com.coparently.app.presentation.chat.DictationFailureNotice
import com.coparently.app.presentation.chat.DictationMicButton
import com.coparently.app.presentation.chat.DictationViewModel
import com.coparently.app.presentation.chat.MessageInput
import com.coparently.app.presentation.common.AppIcon
import com.coparently.app.presentation.common.AppTopBar
import com.coparently.app.presentation.common.BarAction
import com.coparently.app.presentation.common.GroupLabel
import com.coparently.app.presentation.common.HeroIcon
import com.coparently.app.presentation.common.ScreenBar
import com.coparently.app.presentation.common.asString
import com.coparently.app.presentation.common.rememberMicrophonePermissionRequester
import com.coparently.app.presentation.platform.LocalDictation
import com.coparently.app.presentation.theme.IconSizes
import com.coparently.app.presentation.theme.ScreenContainerColor
import com.coparently.app.presentation.theme.Spacing
import com.coparently.app.resources.Res
import com.coparently.app.resources.assistant_action_event
import com.coparently.app.resources.assistant_action_swap
import com.coparently.app.resources.assistant_clear
import com.coparently.app.resources.assistant_disclaimer
import com.coparently.app.resources.assistant_empty_title
import com.coparently.app.resources.assistant_input_hint
import com.coparently.app.resources.assistant_prepared
import com.coparently.app.resources.assistant_private
import com.coparently.app.resources.assistant_starter_1
import com.coparently.app.resources.assistant_starter_2
import com.coparently.app.resources.assistant_starter_3
import com.coparently.app.resources.assistant_starter_4
import com.coparently.app.resources.assistant_starter_5
import com.coparently.app.resources.assistant_starters
import com.coparently.app.resources.assistant_thinking
import com.coparently.app.resources.assistant_title
import com.coparently.app.resources.nav_settings
import com.coparently.app.resources.voice_listening
import com.coparently.app.utils.ReaderDateText
import com.coparently.app.utils.readerMediumDate
import com.coparently.app.utils.swapDateList
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * The CoPlanly assistant: a conversation about the family's calendar (`AssistantViewModel`).
 *
 * The question is typed or dictated (on the phone only, as in the chat's composer); the answer
 * arrives with any day swap or event the assistant prepared, each a button that opens the swap
 * selection or the event form for the parent to check — the assistant sends nothing itself, and
 * the line under the conversation says so.
 *
 * A tab since 9 December 2026 (owner decision), between the Calendar and the Chat, and drawn so it
 * cannot be taken for the chat with the co-parent: its own title and sparkles, a line that says
 * only this parent sees it, and questions to start from.
 *
 * @param onOpenSettings Opens Settings, from the gear every tab carries
 * @param onReviewSwap Opens the calendar with [AssistantAction.DaySwap]'s days chosen
 * @param onReviewEvent Opens the event form filled with [AssistantAction.NewEvent]
 */
@Composable
fun AssistantScreen(
    onOpenSettings: () -> Unit,
    onReviewSwap: (AssistantAction.DaySwap) -> Unit,
    onReviewEvent: (AssistantAction.NewEvent) -> Unit,
    viewModel: AssistantViewModel = koinViewModel()
) {
    val messages by viewModel.messages.collectAsState()
    val state by viewModel.state.collectAsState()
    val locale = Locale.current.toLanguageTag()

    Scaffold(
        containerColor = ScreenContainerColor,
        topBar = {
            AppTopBar(
                ScreenBar(
                    title = stringResource(Res.string.assistant_title),
                    largeTitle = true,
                    actions = barActions(
                        canClear = messages.isNotEmpty(),
                        onClear = viewModel::clear,
                        onOpenSettings = onOpenSettings
                    )
                )
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            AssistantConversation(
                messages = messages,
                working = state == AiAssistState.Working,
                onAsk = { text -> viewModel.ask(text, locale) },
                reviews = ReviewActions(onReviewSwap, onReviewEvent),
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
            (state as? AiAssistState.Failed)?.let { failed ->
                Text(
                    text = failed.message.asString(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = Spacing.L, vertical = Spacing.XS)
                )
            }
            Text(
                text = stringResource(Res.string.assistant_private) + " " +
                    stringResource(Res.string.assistant_disclaimer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.L)
            )
            AssistantComposer(
                onEdit = viewModel::dismissFailure,
                onAsk = { text -> viewModel.ask(text, locale) }
            )
        }
    }

    if (state == AiAssistState.AskingConsent) {
        AiConsentDialog(onAgree = viewModel::agree, onCancel = viewModel::decline)
    }
}

/** "New conversation" once something has been said, and the gear every tab carries. */
@Composable
private fun barActions(canClear: Boolean, onClear: () -> Unit, onOpenSettings: () -> Unit): List<BarAction> =
    listOfNotNull(
        BarAction(
            label = stringResource(Res.string.assistant_clear),
            icon = Icons.Filled.Refresh,
            sfSymbol = "arrow.clockwise",
            onClick = onClear
        ).takeIf { canClear },
        BarAction(
            label = stringResource(Res.string.nav_settings),
            icon = Icons.Filled.Settings,
            sfSymbol = "gearshape",
            onClick = onOpenSettings
        )
    )

/** Where a prepared action goes for the parent to review: the calendar's swap or the event form. */
private class ReviewActions(
    val onSwap: (AssistantAction.DaySwap) -> Unit,
    val onEvent: (AssistantAction.NewEvent) -> Unit
)

/** The conversation, or what to ask before there is one; it follows the newest line. */
@Composable
private fun AssistantConversation(
    messages: List<AssistantMessage>,
    working: Boolean,
    onAsk: (String) -> Boolean,
    reviews: ReviewActions,
    modifier: Modifier
) {
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size, working) {
        val count = messages.size + if (working) 1 else 0
        if (count > 0) listState.animateScrollToItem(count - 1)
    }
    Box(modifier = modifier) {
        if (messages.isEmpty() && !working) {
            AssistantStarters(onAsk = onAsk, modifier = Modifier.fillMaxSize())
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(Spacing.L),
                verticalArrangement = Arrangement.spacedBy(Spacing.M)
            ) {
                items(messages) { message -> AssistantBubble(message, reviews.onSwap, reviews.onEvent) }
                if (working) item { Thinking() }
            }
        }
    }
}

/**
 * What the assistant is for, before anything has been asked: questions from the parents' own week,
 * each sent with one tap — the clearest way to show what it can do.
 */
@Composable
private fun AssistantStarters(onAsk: (String) -> Boolean, modifier: Modifier) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(Spacing.L),
        verticalArrangement = Arrangement.spacedBy(Spacing.M)
    ) {
        HeroIcon(Icons.Filled.AutoAwesome)
        Text(
            text = stringResource(Res.string.assistant_empty_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            text = stringResource(Res.string.assistant_private),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        GroupLabel(stringResource(Res.string.assistant_starters))
        STARTERS.forEach { starter ->
            val question = stringResource(starter)
            SuggestionChip(
                onClick = { onAsk(question) },
                label = { Text(question, modifier = Modifier.padding(vertical = Spacing.XS)) },
                shape = MaterialTheme.shapes.large
            )
        }
    }
}

/** The questions [AssistantStarters] offers, in the order a parent's week asks them. */
private val STARTERS = listOf(
    Res.string.assistant_starter_1,
    Res.string.assistant_starter_2,
    Res.string.assistant_starter_3,
    Res.string.assistant_starter_4,
    Res.string.assistant_starter_5
)

/**
 * The question field: typed, or dictated on the phone only, as in the chat's composer. The words
 * stay in the field until the question is sent.
 *
 * @param onEdit The field changed, so a shown failure can go
 * @param onAsk Sends the question; true when it went, so the field is cleared
 */
@Composable
private fun AssistantComposer(
    onEdit: () -> Unit,
    onAsk: (String) -> Boolean,
    dictationViewModel: DictationViewModel = koinViewModel()
) {
    var question by rememberSaveable { mutableStateOf("") }
    val dictation by dictationViewModel.state.collectAsState()
    val dictationPlatform = LocalDictation.current
    val dictationLanguage = dictationPlatform.rememberLanguageTag()
    val canDictate = remember(dictationPlatform) { dictationPlatform.available }
    val microphone = rememberMicrophonePermissionRequester(onDenied = dictationViewModel::onPermissionDenied)
    LaunchedEffect(dictationViewModel) {
        dictationViewModel.text.collect { question = it.text }
    }
    // The microphone never outlives the screen.
    DisposableEffect(dictationViewModel) { onDispose { dictationViewModel.cancel() } }

    dictation.failure?.let { DictationFailureNotice(it) }
    val mic: (@Composable () -> Unit)? = if (dictation.available && canDictate) {
        {
            DictationMicButton(
                listening = dictation.listening,
                onClick = {
                    if (dictation.listening) {
                        dictationViewModel.stop()
                    } else {
                        microphone.request { dictationViewModel.start(question, dictationLanguage) }
                    }
                }
            )
        }
    } else {
        null
    }
    MessageInput(
        value = question,
        onValueChange = {
            question = it
            onEdit()
        },
        onSendMessage = { text ->
            dictationViewModel.cancel()
            if (onAsk(text)) question = ""
        },
        placeholder = stringResource(
            if (dictation.listening) Res.string.voice_listening else Res.string.assistant_input_hint
        ),
        trailingIcon = mic
    )
}

/** One line of the conversation: the parent's on the end side, the assistant's with its actions. */
@Composable
private fun AssistantBubble(
    message: AssistantMessage,
    onReviewSwap: (AssistantAction.DaySwap) -> Unit,
    onReviewEvent: (AssistantAction.NewEvent) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.fromParent) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = if (message.fromParent) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
            modifier = Modifier.widthIn(max = BUBBLE_MAX_WIDTH)
        ) {
            Column(
                modifier = Modifier.padding(Spacing.M),
                verticalArrangement = Arrangement.spacedBy(Spacing.S)
            ) {
                val text = message.text.ifBlank {
                    if (message.fromParent) "" else stringResource(Res.string.assistant_prepared)
                }
                if (text.isNotEmpty()) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (message.fromParent) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                }
                message.actions.forEach { action -> ActionButton(action, onReviewSwap, onReviewEvent) }
            }
        }
    }
}

/** A prepared swap or event, which opens the screen where the parent checks and sends it. */
@Composable
private fun ActionButton(
    action: AssistantAction,
    onReviewSwap: (AssistantAction.DaySwap) -> Unit,
    onReviewEvent: (AssistantAction.NewEvent) -> Unit
) {
    when (action) {
        is AssistantAction.DaySwap -> FilledTonalButton(onClick = { onReviewSwap(action) }) {
            AppIcon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(IconSizes.Small))
            Text(
                stringResource(Res.string.assistant_action_swap, swapDateList(action.dates)),
                modifier = Modifier.padding(start = Spacing.S)
            )
        }
        is AssistantAction.NewEvent -> FilledTonalButton(onClick = { onReviewEvent(action) }) {
            AppIcon(Icons.Filled.Event, contentDescription = null, modifier = Modifier.size(IconSizes.Small))
            val time = action.startTime?.let { ", " + ReaderDateText.time(it) }.orEmpty()
            Text(
                stringResource(
                    Res.string.assistant_action_event,
                    "${action.title} · ${readerMediumDate(action.date)}$time"
                ),
                modifier = Modifier.padding(start = Spacing.S)
            )
        }
    }
}

/** The assistant at work: a small spinner and the line that says so. */
@Composable
private fun Thinking() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(modifier = Modifier.size(IconSizes.Small), strokeWidth = 2.dp)
        Text(
            text = stringResource(Res.string.assistant_thinking),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = Spacing.S)
        )
    }
}

/** The widest a bubble grows, so a long answer still reads as one side of a conversation. */
private val BUBBLE_MAX_WIDTH = 520.dp
