package com.coparently.app.presentation.calendar

import com.coparently.app.domain.model.Event
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** An event of several days is one bar across the month grid, drawn a segment per cell. */
class PillSegmentTest {

    private fun event(id: String, start: LocalDateTime, end: LocalDateTime?) = Event(
        id = id,
        title = id,
        startDateTime = start,
        endDateTime = end,
        eventType = "general",
        parentOwner = "mom",
        createdAt = start,
        updatedAt = start
    )

    // Thursday 3 to Tuesday 8 December 2026, all day.
    private val trip = event("trip", LocalDateTime(2026, 12, 3, 0, 0), LocalDateTime(2026, 12, 8, 23, 59))

    @Test
    fun `an event ending at midnight is not on the day it ends`() {
        val night = event("night", LocalDateTime(2026, 12, 4, 20, 0), LocalDateTime(2026, 12, 5, 0, 0))

        assertEquals(LocalDate(2026, 12, 4), night.lastDay())
        assertFalse(night.isMultiDay())
        assertTrue(trip.isMultiDay())
    }

    @Test
    fun `the first day writes the title and opens to the next day only`() {
        val first = segmentOn(trip, LocalDate(2026, 12, 3))

        assertTrue(first.showsTitle)
        assertFalse(first.continuesBefore)
        assertTrue(first.continuesAfter)
    }

    @Test
    fun `a middle day is open on both sides and writes no title`() {
        val middle = segmentOn(trip, LocalDate(2026, 12, 4))

        assertFalse(middle.showsTitle)
        assertTrue(middle.continuesBefore && middle.continuesAfter)
    }

    @Test
    fun `the week row's ends close the bar and Monday writes the title again`() {
        val sunday = segmentOn(trip, LocalDate(2026, 12, 6))
        val monday = segmentOn(trip, LocalDate(2026, 12, 7))
        val last = segmentOn(trip, LocalDate(2026, 12, 8))

        assertFalse(sunday.continuesAfter)
        assertFalse(monday.continuesBefore)
        assertTrue(monday.showsTitle)
        assertFalse(last.continuesAfter)
        assertTrue(last.spans)
    }

    @Test
    fun `bars come first in a cell - by their first day - then the day's own events`() {
        val lesson = event("lesson", LocalDateTime(2026, 12, 4, 9, 0), LocalDateTime(2026, 12, 4, 10, 0))
        val camp = event("camp", LocalDateTime(2026, 12, 4, 0, 0), LocalDateTime(2026, 12, 6, 23, 59))

        assertEquals(listOf("trip", "camp", "lesson"), orderedForCell(listOf(lesson, camp, trip)).map { it.id })
    }
}
