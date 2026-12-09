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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import com.coparently.app.presentation.common.BarAction
import com.coparently.app.presentation.common.EmptyState
import com.coparently.app.presentation.common.PushedTopBar
import com.coparently.app.presentation.common.SectionGroup
import com.coparently.app.presentation.common.SectionRow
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
import com.coparently.app.resources.assistant_empty_description
import com.coparently.app.resources.assistant_empty_title
import com.coparently.app.resources.assistant_entry_supporting
import com.coparently.app.resources.assistant_entry_title
import com.coparently.app.resources.assistant_input_hint
import com.coparently.app.resources.assistant_prepared
import com.coparently.app.resources.assistant_thinking
import com.coparently.app.resources.assistant_title
import com.coparently.app.resources.common_back
import com.coparently.app.resources.voice_listening
import com.coparently.app.utils.ReaderDateText
import com.coparently.app.utils.readerMediumDate
import com.coparently.app.utils.swapDateList
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Home's way into the assistant: one row under the heading, drawn only where AI is offered.
 *
 * @param onOpen Opens [AssistantScreen]
 */
@Composable
fun AssistantEntry(onOpen: () -> Unit) {
    SectionGroup(modifier = Modifier.padding(top = Spacing.M)) {
        SectionRow(
            title = stringResource(Res.string.assistant_entry_title),
            supporting = stringResource(Res.string.assistant_entry_supporting),
            icon = Icons.Filled.AutoAwesome,
            onClick = onOpen
        )
    }
}

/**
 * The CoPlanly assistant: a conversation about the family's calendar (`AssistantViewModel`).
 *
 * The question is typed or dictated (on the phone only, as in the chat's composer); the answer
 * arrives with any day swap or event the assistant prepared, each a button that opens the swap
 * selection or the event form for the parent to check — the assistant sends nothing itself, and
 * the line under the conversation says so.
 *
 * @param onNavigateUp Leaves the screen
 * @param onReviewSwap Opens the calendar with [AssistantAction.DaySwap]'s days chosen
 * @param onReviewEvent Opens the event form filled with [AssistantAction.NewEvent]
 */
@Composable
fun AssistantScreen(
    onNavigateUp: () -> Unit,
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
            PushedTopBar(
                title = stringResource(Res.string.assistant_title),
                backLabel = stringResource(Res.string.common_back),
                onBack = onNavigateUp,
                actions = clearAction(visible = messages.isNotEmpty(), onClear = viewModel::clear)
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            AssistantConversation(
                messages = messages,
                working = state == AiAssistState.Working,
                onReviewSwap = onReviewSwap,
                onReviewEvent = onReviewEvent,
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
                text = stringResource(Res.string.assistant_disclaimer),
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

/** "New conversation" in the bar, once something has been said. */
@Composable
private fun clearAction(visible: Boolean, onClear: () -> Unit): List<BarAction> =
    if (visible) {
        listOf(
            BarAction(
                label = stringResource(Res.string.assistant_clear),
                icon = Icons.Filled.Refresh,
                sfSymbol = "arrow.clockwise",
                onClick = onClear
            )
        )
    } else {
        emptyList()
    }

/** The conversation, or what to ask before there is one; it follows the newest line. */
@Composable
private fun AssistantConversation(
    messages: List<AssistantMessage>,
    working: Boolean,
    onReviewSwap: (AssistantAction.DaySwap) -> Unit,
    onReviewEvent: (AssistantAction.NewEvent) -> Unit,
    modifier: Modifier
) {
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size, working) {
        val count = messages.size + if (working) 1 else 0
        if (count > 0) listState.animateScrollToItem(count - 1)
    }
    Box(modifier = modifier) {
        if (messages.isEmpty() && !working) {
            EmptyState(
                icon = Icons.Filled.AutoAwesome,
                title = stringResource(Res.string.assistant_empty_title),
                description = stringResource(Res.string.assistant_empty_description),
                modifier = Modifier.fillMaxSize()
            )
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(Spacing.L),
                verticalArrangement = Arrangement.spacedBy(Spacing.M)
            ) {
                items(messages) { message -> AssistantBubble(message, onReviewSwap, onReviewEvent) }
                if (working) item { Thinking() }
            }
        }
    }
}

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
