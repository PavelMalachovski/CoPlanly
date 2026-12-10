package com.coparently.app.data.ai

import com.coparently.app.data.family.FamilyViewSource
import com.coparently.app.data.platform.logger
import com.coparently.app.data.remote.firebase.CallableException
import com.coparently.app.data.remote.firebase.CallableFunctions
import com.coparently.app.domain.ai.AiAssistRepository
import com.coparently.app.domain.ai.AiAssistResult
import com.coparently.app.domain.time.IsoText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.YearMonth

/**
 * [AiAssistRepository] over the `aiAssist` callable (`functions/ai-assist.js`, `europe-west3`),
 * through [CallableFunctions], so the iPhone and Android make the same call. It was the app's
 * `FunctionsAiAssistRepository` on the Android SDK until the assistant came to the iPhone
 * (December 2026); the payload, the timeout and the answers are unchanged.
 *
 * **Every failure is an answer, never an exception**: a refusal is classified by [AiAssistErrors],
 * and offline, a timeout or a network error is [AiAssistResult.Unavailable]. Nothing here logs a
 * request's or an answer's text.
 */
class CallableAiAssistRepository(
    private val callable: CallableFunctions,
    private val familyViewSource: FamilyViewSource
) : AiAssistRepository {

    override suspend fun suggestReply(
        conversationId: String,
        locale: String,
        draftHint: String?
    ): AiAssistResult = call(
        buildMap {
            put(KEY_TASK, TASK_REPLY)
            put(KEY_LOCALE, locale)
            put(KEY_CONVERSATION, conversationId)
            draftHint?.trim()?.takeIf { it.isNotEmpty() }?.let { put(KEY_DRAFT_HINT, it) }
        }
    )

    override suspend fun summarizeMonth(month: YearMonth, locale: String, stats: Map<String, Any>): AiAssistResult {
        // The family the summary is about (the family on screen): the server checks its
        // subscription and that this parent is one of its two; a parent with no family sends none.
        val familyId = familyViewSource.observe().first().onScreen
        return call(
            buildMap {
                put(KEY_TASK, TASK_MONTH_SUMMARY)
                put(KEY_LOCALE, locale)
                put(KEY_MONTH, IsoText.yearMonth(month))
                put(KEY_STATS, stats)
                familyId?.let { put(KEY_FAMILY, it) }
            }
        )
    }

    /** One answer from the callable, wrapped so a timeout (null) is not mistaken for an empty one. */
    private class Answer(val data: Any?)

    private suspend fun call(payload: Map<String, Any>): AiAssistResult = try {
        val answer = withTimeoutOrNull(CALL_TIMEOUT_MS) { Answer(callable.call(CALLABLE, payload)) }
        when (answer) {
            null -> AiAssistResult.Unavailable
            else -> textOf(answer.data)?.let { AiAssistResult.Text(it) } ?: AiAssistResult.Failed
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: CallableException) {
        logger.w(TAG, "aiAssist refused: ${e.code}")
        AiAssistErrors.classify(e.code.name, e.details, e.message)
    } catch (
        // Offline, a TLS or socket failure, a backend not yet deployed: none of them is the
        // parent's to fix beyond "try again", which is what Unavailable says.
        @Suppress("TooGenericExceptionCaught") e: Exception
    ) {
        logger.w(TAG, "aiAssist could not be reached", e)
        AiAssistResult.Unavailable
    }

    private fun textOf(data: Any?): String? =
        ((data as? Map<*, *>)?.get(KEY_TEXT) as? String)?.trim()?.takeIf { it.isNotEmpty() }

    private companion object {
        const val TAG = "AiAssist"
        const val CALLABLE = "aiAssist"

        const val KEY_TASK = "task"
        const val KEY_LOCALE = "locale"
        const val KEY_CONVERSATION = "conversationId"
        const val KEY_DRAFT_HINT = "draftHint"
        const val KEY_MONTH = "month"
        const val KEY_STATS = "stats"
        const val KEY_FAMILY = "familyId"
        const val KEY_TEXT = "text"

        const val TASK_REPLY = "reply"
        const val TASK_MONTH_SUMMARY = "monthSummary"

        /** A model answer takes seconds; past this the parent is told to try again. */
        const val CALL_TIMEOUT_MS = 45_000L
    }
}
