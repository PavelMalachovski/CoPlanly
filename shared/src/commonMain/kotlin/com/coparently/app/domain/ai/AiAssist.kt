package com.coparently.app.domain.ai

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.YearMonth

/**
 * Whether this build offers the AI assist at all — `BuildConfig.AI_ASSIST_ENABLED`, on in debug and
 * off in release until billing (MON-11) exists.
 *
 * A value rather than a static read so a ViewModel test can hold either answer. While [enabled] is
 * false **no AI affordance renders**: not a disabled button, not a teaser (design item 8).
 *
 * @property enabled Whether reply suggestions, the month summary and the consent row are offered
 */
data class AiAssistAvailability(val enabled: Boolean)

/**
 * How an AI request ended. Every failure is an answer, never an exception: the screens word each
 * one, and nothing but [Text] ever reaches the parent's composer or screen as content.
 */
sealed interface AiAssistResult {

    /** The draft or summary, trimmed and never blank. */
    data class Text(val text: String) : AiAssistResult

    /** The server has the assist switched off (`ai-disabled`), or the callable is not deployed. */
    data object Disabled : AiAssistResult

    /** The server holds no current consent for this parent (`ai-consent-required`): ask again. */
    data object ConsentRequired : AiAssistResult

    /** Too many requests in a short time (`ai-rate-limited`). */
    data object RateLimited : AiAssistResult

    /** The model or the network could not be reached (`ai-unavailable`, offline, timed out). */
    data object Unavailable : AiAssistResult

    /** The server refused the request's shape (`ai-invalid-request`) — a client out of step with it. */
    data object InvalidRequest : AiAssistResult

    /** The thread holds no messages to reply to (`ai-empty-thread`); nothing was counted. */
    data object EmptyThread : AiAssistResult

    /** The caller is not in the conversation (`ai-not-participant`). */
    data object NotParticipant : AiAssistResult

    /** The pairing behind the conversation has ended (`ai-pairing-not-live`). */
    data object PairingNotLive : AiAssistResult

    /** Anything else, including an answer with no text in it. */
    data object Failed : AiAssistResult
}

/**
 * The client half of the `aiAssist` callable (region `europe-west3`). The model runs server-side;
 * the client holds no key and sends only what each task names.
 */
interface AiAssistRepository {

    /**
     * A draft reply for [conversationId]. The server reads the thread's last messages itself — the
     * client sends **no message text**, only the thread id and, when the parent has started typing,
     * [draftHint].
     *
     * @param locale The reader's language tag, e.g. `cs` or `de-AT`; the draft is written in it
     * @param draftHint What the parent has typed so far, or null
     */
    suspend fun suggestReply(conversationId: String, locale: String, draftHint: String?): AiAssistResult

    /**
     * A short narrative over a month's figures, which the client computed
     * ([com.coparently.app.domain.review.MonthStatsWire]).
     *
     * @param stats The figures, as plain maps, numbers and strings
     */
    suspend fun summarizeMonth(month: YearMonth, locale: String, stats: Map<String, Any>): AiAssistResult
}

/**
 * One turn of a conversation with the CoPlanly assistant (`aiAgent`), kept in the screen's memory
 * only and sent back with each question.
 *
 * @property fromParent True for the parent's question, false for the assistant's answer
 * @property text What was said
 */
data class AssistantTurn(val fromParent: Boolean, val text: String)

/**
 * Something the assistant prepared for the parent to check: never sent by itself (`ai-agent.js`).
 */
sealed interface AssistantAction {

    /** A day swap over [dates], opened in the calendar's swap selection. */
    data class DaySwap(val dates: List<LocalDate>) : AssistantAction

    /** A new shared event, opened in the event form. */
    data class NewEvent(
        val title: String,
        val date: LocalDate,
        val startTime: LocalTime?,
        val endTime: LocalTime?,
        val description: String?
    ) : AssistantAction
}

/** How one question to the assistant ended. */
sealed interface AssistantAnswer {

    /** The answer, possibly blank when it only prepared [actions]. */
    data class Reply(val text: String, val actions: List<AssistantAction>) : AssistantAnswer

    /** No answer; [reason] says why, as for the other AI requests. */
    data class Refused(val reason: AiAssistResult) : AssistantAnswer
}

/**
 * The client half of the `aiAgent` callable: the assistant over the family's calendar.
 */
interface AssistantRepository {

    /**
     * Asks the assistant [turns]' last question about [familyId], with the conversation so far.
     *
     * @param locale The reader's language tag; the answer is written in it
     * @param today The parent's today, so "last Christmas" and "next month" are the parent's
     */
    suspend fun ask(familyId: String, locale: String, today: LocalDate, turns: List<AssistantTurn>): AssistantAnswer
}
