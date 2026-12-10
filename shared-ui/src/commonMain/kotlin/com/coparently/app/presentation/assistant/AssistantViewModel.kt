package com.coparently.app.presentation.assistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.coparently.app.data.ai.AiConsentManager
import com.coparently.app.data.family.FamilyViewSource
import com.coparently.app.domain.ai.AiAssistAvailability
import com.coparently.app.domain.ai.AiAssistResult
import com.coparently.app.domain.ai.AssistantAction
import com.coparently.app.domain.ai.AssistantAnswer
import com.coparently.app.domain.ai.AssistantRepository
import com.coparently.app.domain.ai.AssistantTurn
import com.coparently.app.presentation.ai.AiAssistSession
import com.coparently.app.presentation.ai.AiAssistState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock

/**
 * One line of the conversation on screen.
 *
 * @property fromParent True for the parent's question
 * @property text What was said; blank for an answer that only prepared [actions]
 * @property actions What the assistant prepared for the parent to check
 */
data class AssistantMessage(
    val fromParent: Boolean,
    val text: String,
    val actions: List<AssistantAction> = emptyList()
)

/**
 * The CoPlanly assistant's conversation (`aiAgent`, `functions/ai-agent.js`).
 *
 * The conversation lives here and nowhere else: not in Room, not on the server, which reads it
 * with each question and keeps nothing. Consent is asked as for the other AI requests
 * ([AiAssistSession]), and nothing is sent before the parent agrees. What the assistant prepares
 * is an [AssistantAction] the screen opens in the swap sheet or the event form — it never sends.
 *
 * @param availability Whether this build offers AI at all
 * @param consentManager The AI consent
 * @param repository The `aiAgent` callable
 * @param familyViewSource The family on screen, which the questions are about
 */
class AssistantViewModel(
    availability: AiAssistAvailability,
    consentManager: AiConsentManager,
    private val repository: AssistantRepository,
    private val familyViewSource: FamilyViewSource
) : ViewModel() {

    /** Whether the assistant is offered at all. */
    val available: Boolean = availability.enabled

    private val _messages = MutableStateFlow<List<AssistantMessage>>(emptyList())

    /** The conversation, oldest first. */
    val messages: StateFlow<List<AssistantMessage>> = _messages.asStateFlow()

    /** The actions of the answer being received, handed over with its text. */
    private var pendingActions: List<AssistantAction> = emptyList()

    private val session = AiAssistSession(viewModelScope, consentManager) { text ->
        _messages.update { it + AssistantMessage(fromParent = false, text = text, actions = pendingActions) }
        pendingActions = emptyList()
    }

    /** Where the question stands: idle, asking for consent, working, or failed. */
    val state: StateFlow<AiAssistState> = session.state

    /**
     * Asks [question], written in [locale]. Ignored while blank or while one is in flight.
     *
     * @return Whether it was sent, so the screen clears its field only then
     */
    fun ask(question: String, locale: String): Boolean {
        val text = question.trim().take(MAX_QUESTION_CHARS)
        if (!available || text.isEmpty() || state.value == AiAssistState.Working) return false
        _messages.update { it + AssistantMessage(fromParent = true, text = text) }
        val turns = _messages.value.takeLast(MAX_TURNS).let { recent ->
            // The server reads a conversation that starts with the parent's turn.
            if (recent.first().fromParent) recent else recent.drop(1)
        }.map { AssistantTurn(it.fromParent, it.text.ifBlank { PREPARED_PLACEHOLDER }) }
        session.request { send(turns, locale) }
        return true
    }

    private suspend fun send(turns: List<AssistantTurn>, locale: String): AiAssistResult {
        val familyId = familyViewSource.observe().first().onScreen ?: return AiAssistResult.PairingNotLive
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        return when (val answer = repository.ask(familyId, locale, today, turns)) {
            is AssistantAnswer.Reply -> {
                pendingActions = answer.actions
                AiAssistResult.Text(answer.text)
            }
            is AssistantAnswer.Refused -> answer.reason
        }
    }

    /** "I agree" on the consent dialog. */
    fun agree() = session.agree()

    /** "Cancel" on the consent dialog: the question stays on screen, unanswered. */
    fun decline() = session.decline()

    /** The failure was read. */
    fun dismissFailure() = session.dismissFailure()

    /** "New conversation": forgets everything said, here as on the server, which kept nothing. */
    fun clear() {
        session.cancel()
        pendingActions = emptyList()
        _messages.value = emptyList()
    }

    internal companion object {
        /** The server's own cap on a turn. */
        const val MAX_QUESTION_CHARS = 2000

        /** The server's cap on the turns one question carries. */
        const val MAX_TURNS = 16

        /** What stands in, for the model, for an answer that only prepared actions. */
        const val PREPARED_PLACEHOLDER = "(prepared a suggestion for the parent to review)"
    }
}
