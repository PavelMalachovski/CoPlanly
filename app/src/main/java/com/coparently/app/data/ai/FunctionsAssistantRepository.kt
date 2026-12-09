package com.coparently.app.data.ai

import com.coparently.app.data.platform.logger
import com.coparently.app.domain.ai.AiAssistResult
import com.coparently.app.domain.ai.AssistantAction
import com.coparently.app.domain.ai.AssistantAnswer
import com.coparently.app.domain.ai.AssistantRepository
import com.coparently.app.domain.ai.AssistantTurn
import com.coparently.app.domain.time.IsoText
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/**
 * [AssistantRepository] over the `aiAgent` callable (`functions/ai-agent.js`), through the app's
 * one [FirebaseFunctions] instance in `europe-west3`.
 *
 * As [FunctionsAiAssistRepository]: every failure is an answer, never an exception, and nothing
 * here logs a question's or an answer's text. An action the app cannot read is dropped, never
 * guessed at.
 */
class FunctionsAssistantRepository(private val functions: FirebaseFunctions) : AssistantRepository {

    override suspend fun ask(
        familyId: String,
        locale: String,
        today: LocalDate,
        turns: List<AssistantTurn>
    ): AssistantAnswer {
        val payload = mapOf(
            "familyId" to familyId,
            "locale" to locale,
            "today" to IsoText.date(today),
            "messages" to turns.map { mapOf("role" to if (it.fromParent) "user" else "assistant", "text" to it.text) }
        )
        return try {
            val data = withTimeoutOrNull(CALL_TIMEOUT_MS) {
                Box(functions.getHttpsCallable(CALLABLE).call(payload).await().getData())
            } ?: return AssistantAnswer.Refused(AiAssistResult.Unavailable)
            answerOf(data.value)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFunctionsException) {
            logger.w(TAG, "aiAgent refused: ${e.code}")
            AssistantAnswer.Refused(AiAssistErrors.classify(e.code.name, e.details, e.message))
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception
        ) {
            logger.w(TAG, "aiAgent could not be reached", e)
            AssistantAnswer.Refused(AiAssistResult.Unavailable)
        }
    }

    /** One answer, wrapped so a timeout (null) is not mistaken for an empty one. */
    private class Box(val value: Any?)

    private companion object {
        const val TAG = "AiAgent"
        const val CALLABLE = "aiAgent"

        /** Tool rounds take longer than a single draft. */
        const val CALL_TIMEOUT_MS = 100_000L
    }
}

/** Reads the callable's `{text, actions}`; an unreadable answer with no actions is a failure. */
internal fun answerOf(data: Any?): AssistantAnswer {
    val map = data as? Map<*, *> ?: return AssistantAnswer.Refused(AiAssistResult.Failed)
    val text = (map["text"] as? String)?.trim().orEmpty()
    val actions = (map["actions"] as? List<*>).orEmpty().mapNotNull { actionOf(it as? Map<*, *>) }
    return if (text.isEmpty() && actions.isEmpty()) {
        AssistantAnswer.Refused(AiAssistResult.Failed)
    } else {
        AssistantAnswer.Reply(text, actions)
    }
}

private fun actionOf(map: Map<*, *>?): AssistantAction? = when (map?.get("type")) {
    "daySwap" -> (map["dates"] as? List<*>).orEmpty()
        .mapNotNull { (it as? String)?.let(::dateOrNull) }
        .takeIf { it.isNotEmpty() }
        ?.let { AssistantAction.DaySwap(it.distinct().sorted()) }
    "event" -> {
        val title = (map["title"] as? String)?.trim().orEmpty()
        val date = (map["date"] as? String)?.let(::dateOrNull)
        if (title.isEmpty() || date == null) {
            null
        } else {
            AssistantAction.NewEvent(
                title = title,
                date = date,
                startTime = (map["startTime"] as? String)?.let(::timeOrNull),
                endTime = (map["endTime"] as? String)?.let(::timeOrNull),
                description = (map["description"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            )
        }
    }
    else -> null
}

private fun dateOrNull(text: String): LocalDate? = runCatching { LocalDate.parse(text) }.getOrNull()

private fun timeOrNull(text: String): LocalTime? = runCatching { LocalTime.parse(text) }.getOrNull()
