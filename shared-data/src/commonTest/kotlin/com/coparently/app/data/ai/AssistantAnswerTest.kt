package com.coparently.app.data.ai

import com.coparently.app.domain.ai.AiAssistResult
import com.coparently.app.domain.ai.AssistantAction
import com.coparently.app.domain.ai.AssistantAnswer
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals

/** What the app reads of the `aiAgent` callable's answer: unreadable actions are dropped, never guessed. */
class AssistantAnswerTest {

    @Test
    fun `reads the text and both kinds of action`() {
        val answer = assistantAnswerOf(
            mapOf(
                "text" to " Here you are. ",
                "actions" to listOf(
                    mapOf("type" to "daySwap", "dates" to listOf("2026-12-28", "2026-12-27", "2026-12-28")),
                    mapOf("type" to "event", "title" to "Swimming", "date" to "2026-12-12", "startTime" to "15:00")
                )
            )
        )

        assertEquals(
            AssistantAnswer.Reply(
                "Here you are.",
                listOf(
                    AssistantAction.DaySwap(listOf(LocalDate(2026, 12, 27), LocalDate(2026, 12, 28))),
                    AssistantAction.NewEvent("Swimming", LocalDate(2026, 12, 12), LocalTime(15, 0), null, null)
                )
            ),
            answer
        )
    }

    @Test
    fun `drops an action it cannot read`() {
        val answer = assistantAnswerOf(
            mapOf(
                "text" to "Hi",
                "actions" to listOf(
                    mapOf("type" to "daySwap", "dates" to listOf("not a date")),
                    mapOf("type" to "event", "title" to "", "date" to "2026-12-12"),
                    mapOf("type" to "somethingNew")
                )
            )
        )

        assertEquals(AssistantAnswer.Reply("Hi", emptyList()), answer)
    }

    @Test
    fun `an empty answer is a failure`() {
        assertEquals(AssistantAnswer.Refused(AiAssistResult.Failed), assistantAnswerOf(mapOf("text" to " ")))
        assertEquals(AssistantAnswer.Refused(AiAssistResult.Failed), assistantAnswerOf(null))
    }
}
