package com.coparently.app.domain.usecase

import com.coparently.app.domain.model.Event
import com.coparently.app.domain.usecase.RecurrenceRule.Frequency
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The custom recurrence (owner, 9 December 2026): its stored text and its occurrences. */
class RecurrenceRuleTest {

    private fun event(pattern: String, start: LocalDateTime, endDate: LocalDate? = null) = Event(
        id = "e1",
        title = "Skating",
        startDateTime = start,
        endDateTime = LocalDateTime(start.year, start.month, start.day, start.hour + 1, start.minute),
        eventType = "sports",
        parentOwner = "mom",
        isRecurring = true,
        recurrencePattern = pattern,
        recurrenceEndDate = endDate,
        createdAt = start,
        updatedAt = start
    )

    private fun days(
        pattern: String,
        start: LocalDateTime,
        from: LocalDate,
        to: LocalDate,
        endDate: LocalDate? = null
    ) =
        RecurrenceExpander.expand(
            event(pattern, start, endDate),
            LocalDateTime(from.year, from.month, from.day, 0, 0),
            LocalDateTime(to.year, to.month, to.day, 23, 59)
        ).map { it.startDateTime.date }

    @Test
    fun `a rule writes canonical text and reads it back`() {
        val rule = RecurrenceRule(Frequency.WEEKLY, 2, setOf(DayOfWeek.THURSDAY, DayOfWeek.TUESDAY), count = 10)
        assertEquals("RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=TU,TH;COUNT=10", rule.encode())
        assertEquals(rule, RecurrenceRule.parse(rule.encode()))
        val monthly = RecurrenceRule(Frequency.MONTHLY, weekdays = setOf(DayOfWeek.SATURDAY), ordinal = 2)
        assertEquals("RRULE:FREQ=MONTHLY;BYDAY=2SA", monthly.encode())
        assertEquals(monthly, RecurrenceRule.parse("rrule:freq=monthly;byday=2sa"))
    }

    @Test
    fun `a preset or a blank or anything outside the grammar is not a rule`() {
        for (text in listOf(
            null, "", "weekly", "RRULE:", "RRULE:FREQ=YEARLY", "RRULE:FREQ=WEEKLY;UNTIL=20270101T000000",
            "RRULE:FREQ=WEEKLY;INTERVAL=0", "RRULE:FREQ=WEEKLY;INTERVAL=100", "RRULE:FREQ=WEEKLY;COUNT=0",
            "RRULE:FREQ=WEEKLY;BYDAY=XX", "RRULE:FREQ=WEEKLY;BYDAY=MO,MO", "RRULE:FREQ=MONTHLY;BYDAY=5SA",
            "RRULE:FREQ=MONTHLY;BYDAY=SA", "RRULE:FREQ=DAILY;BYDAY=MO", "RRULE:FREQ=WEEKLY;FREQ=DAILY"
        )) {
            assertNull(RecurrenceRule.parse(text), "$text")
        }
    }

    @Test
    fun `every two weeks on Tuesday and Thursday`() {
        // Tuesday 1 December 2026.
        val start = LocalDateTime(2026, 12, 1, 16, 0)
        assertEquals(
            listOf(
                LocalDate(2026, 12, 1),
                LocalDate(2026, 12, 3),
                LocalDate(2026, 12, 15),
                LocalDate(2026, 12, 17),
                LocalDate(2026, 12, 29),
                LocalDate(2026, 12, 31)
            ),
            days("RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=TU,TH", start, LocalDate(2026, 12, 1), LocalDate(2026, 12, 31))
        )
    }

    @Test
    fun `a distant window lands on the same days as a walk from the start`() {
        val start = LocalDateTime(2026, 12, 1, 16, 0)
        val pattern = "RRULE:FREQ=WEEKLY;INTERVAL=3;BYDAY=MO,FR"
        val all = days(pattern, start, LocalDate(2026, 12, 1), LocalDate(2028, 12, 31))
        val late = days(pattern, start, LocalDate(2028, 6, 1), LocalDate(2028, 6, 30))
        assertEquals(all.filter { it >= LocalDate(2028, 6, 1) && it <= LocalDate(2028, 6, 30) }, late)
    }

    @Test
    fun `the second Saturday of every month`() {
        val start = LocalDateTime(2026, 12, 12, 10, 0)
        assertEquals(
            listOf(LocalDate(2026, 12, 12), LocalDate(2027, 1, 9), LocalDate(2027, 2, 13), LocalDate(2027, 3, 13)),
            days("RRULE:FREQ=MONTHLY;BYDAY=2SA", start, LocalDate(2026, 12, 1), LocalDate(2027, 3, 31))
        )
    }

    @Test
    fun `the last Friday of every second month`() {
        val start = LocalDateTime(2026, 12, 25, 10, 0)
        assertEquals(
            listOf(LocalDate(2026, 12, 25), LocalDate(2027, 2, 26), LocalDate(2027, 4, 30)),
            days("RRULE:FREQ=MONTHLY;INTERVAL=2;BYDAY=-1FR", start, LocalDate(2026, 12, 1), LocalDate(2027, 5, 31))
        )
    }

    @Test
    fun `every three days and every two months`() {
        val start = LocalDateTime(2026, 12, 30, 9, 0)
        assertEquals(
            listOf(LocalDate(2026, 12, 30), LocalDate(2027, 1, 2), LocalDate(2027, 1, 5)),
            days("RRULE:FREQ=DAILY;INTERVAL=3", start, LocalDate(2026, 12, 1), LocalDate(2027, 1, 6))
        )
        assertEquals(
            listOf(LocalDate(2027, 1, 31), LocalDate(2027, 3, 31), LocalDate(2027, 5, 31)),
            days(
                "RRULE:FREQ=MONTHLY;INTERVAL=2",
                LocalDateTime(2027, 1, 31, 9, 0),
                LocalDate(2027, 1, 1),
                LocalDate(2027, 6, 30)
            )
        )
    }

    @Test
    fun `a count includes the start and stops the series`() {
        val start = LocalDateTime(2026, 12, 1, 16, 0)
        assertEquals(
            listOf(LocalDate(2026, 12, 1), LocalDate(2026, 12, 3), LocalDate(2026, 12, 8)),
            days("RRULE:FREQ=WEEKLY;BYDAY=TU,TH;COUNT=3", start, LocalDate(2026, 12, 1), LocalDate(2027, 12, 31))
        )
    }

    @Test
    fun `a start the rule would not produce is still the first occurrence`() {
        // Monday 30 November, repeating on Wednesdays: the Monday, then the Wednesdays.
        val start = LocalDateTime(2026, 11, 30, 16, 0)
        assertEquals(
            listOf(LocalDate(2026, 11, 30), LocalDate(2026, 12, 2), LocalDate(2026, 12, 9)),
            days("RRULE:FREQ=WEEKLY;BYDAY=WE", start, LocalDate(2026, 11, 1), LocalDate(2026, 12, 10))
        )
    }

    @Test
    fun `the event's end date ends the series`() {
        val start = LocalDateTime(2026, 12, 1, 16, 0)
        assertEquals(
            listOf(LocalDate(2026, 12, 1), LocalDate(2026, 12, 3)),
            days(
                "RRULE:FREQ=WEEKLY;BYDAY=TU,TH",
                start,
                LocalDate(2026, 12, 1),
                LocalDate(2026, 12, 31),
                endDate = LocalDate(2026, 12, 7)
            )
        )
    }

    @Test
    fun `the ordinal a day of the month is offered with`() {
        assertEquals(2, RecurrenceRule.ordinalOf(LocalDate(2026, 12, 12)))
        assertEquals(-1, RecurrenceRule.ordinalOf(LocalDate(2026, 12, 29)))
        assertEquals(4, RecurrenceRule.ordinalOf(LocalDate(2026, 12, 26)))
        assertEquals(true, RecurrenceRule.isLastOfMonth(LocalDate(2026, 12, 26)))
    }
}
