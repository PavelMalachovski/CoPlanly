package com.coparently.app.presentation.calendar

import com.coparently.app.domain.availability.BusyInterval
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The co-parent's busy time cut into the viewer's days (design, § V's phone). */
class CoParentBusyTest {

    private val prague = TimeZone.of("Europe/Prague")
    private val monday = LocalDate(2026, 5, 18)
    private val tuesday = LocalDate(2026, 5, 19)
    private val wednesday = LocalDate(2026, 5, 20)

    private fun at(day: LocalDate, hour: Int, minute: Int = 0): Long =
        LocalDateTime(day, LocalTime(hour, minute)).toInstant(prague).toEpochMilliseconds()

    private fun midnight(day: LocalDate): Long = at(day, 0)

    @Test
    fun clipsAnOvernightIntervalToEachDay() {
        val night = BusyInterval(at(monday, 22), at(tuesday, 2), "Night shift")

        assertEquals(
            listOf(BusyInterval(at(monday, 22), midnight(tuesday), "Night shift")),
            busyOnDay(listOf(night), monday, prague)
        )
        assertEquals(
            listOf(BusyInterval(midnight(tuesday), at(tuesday, 2), "Night shift")),
            busyOnDay(listOf(night), tuesday, prague)
        )
        assertTrue(busyOnDay(listOf(night), wednesday, prague).isEmpty())
    }

    @Test
    fun dayWithoutIntervalsHasNoBusy() {
        assertFalse(dayHasBusy(emptyList(), monday, prague))
        assertTrue(busyOnDay(emptyList(), monday, prague).isEmpty())

        val tuesdayOnly = BusyInterval(at(tuesday, 9), at(tuesday, 10), null)
        assertFalse(dayHasBusy(listOf(tuesdayOnly), monday, prague))
        assertTrue(dayHasBusy(listOf(tuesdayOnly), tuesday, prague))
    }

    @Test
    fun allDayFillsTheDay() {
        val allDay = BusyInterval(midnight(tuesday), midnight(wednesday), null)

        val clipped = busyOnDay(listOf(allDay), tuesday, prague).single()
        assertEquals(0, minutesIntoDay(clipped.startMillis, tuesday, prague))
        assertEquals(MINUTES_PER_DAY, minutesIntoDay(clipped.endMillis, tuesday, prague))
        // An end is exclusive: a day that only touches it is not busy.
        assertFalse(dayHasBusy(listOf(allDay), monday, prague))
        assertFalse(dayHasBusy(listOf(allDay), wednesday, prague))
    }

    @Test
    fun monthMarksTheSameDaysTheDayQuestionAnswers() {
        val intervals = listOf(
            BusyInterval(at(monday, 22), at(tuesday, 2), null),
            BusyInterval(midnight(wednesday), midnight(LocalDate(2026, 5, 22)), null)
        )
        val marked = busyDays(intervals, prague)

        (18..23).map { LocalDate(2026, 5, it) }.forEach { day ->
            assertEquals(dayHasBusy(intervals, day, prague), day in marked, "day $day")
        }
    }

    @Test
    fun theDayOfTheClockChangeKeepsItsWallClock() {
        // 29 March 2026: Prague's clocks go from 02:00 to 03:00, so the day has 23 hours.
        val change = LocalDate(2026, 3, 29)
        val afternoon = BusyInterval(at(change, 14), at(change, 16, 30), null)

        val clipped = busyOnDay(listOf(afternoon), change, prague).single()
        assertEquals(14 * MINUTES_PER_HOUR, minutesIntoDay(clipped.startMillis, change, prague))
        assertEquals(16 * MINUTES_PER_HOUR + 30, minutesIntoDay(clipped.endMillis, change, prague))
    }

    @Test
    fun theFreshnessLineCountsHoursThenDays() {
        val hour = 3_600_000L
        val now = 100 * 24 * hour
        assertEquals(CoParentCalendarAge.NotYet, coParentCalendarAge(null, now))
        assertEquals(CoParentCalendarAge.Recent, coParentCalendarAge(now - hour / 2, now))
        assertEquals(CoParentCalendarAge.Recent, coParentCalendarAge(now + hour, now))
        assertEquals(CoParentCalendarAge.Hours(3), coParentCalendarAge(now - 3 * hour, now))
        assertEquals(CoParentCalendarAge.Hours(23), coParentCalendarAge(now - 24 * hour + 1, now))
        assertEquals(CoParentCalendarAge.Days(1), coParentCalendarAge(now - 24 * hour, now))
        assertEquals(CoParentCalendarAge.Days(2), coParentCalendarAge(now - 50 * hour, now))
    }

    @Test
    fun noWindowCueWhileTheViewEndsInsideTheWindow() {
        // The window ends at Prague's midnight starting 21 May: 20 May is its last day.
        val windowTo = midnight(LocalDate(2026, 5, 21))
        assertNull(notSharedAfter(windowTo, shownUntil = LocalDate(2026, 5, 20), zone = prague))
        assertNull(notSharedAfter(null, shownUntil = LocalDate(2026, 7, 1), zone = prague))
    }

    @Test
    fun aViewPastTheWindowNamesItsLastSharedDay() {
        val windowTo = midnight(LocalDate(2026, 5, 21))
        val lastDay = LocalDate(2026, 5, 20)
        assertEquals(lastDay, notSharedAfter(windowTo, shownUntil = LocalDate(2026, 5, 21), zone = prague))
        assertEquals(lastDay, notSharedAfter(windowTo, shownUntil = LocalDate(2026, 6, 7), zone = prague))
    }

    @Test
    fun theLastSharedDayIsReadOnTheViewersClockAcrossTheDateLine() {
        // 2027-02-03T00:00Z is 14:00 on 3 February at UTC+14 and 13:00 on 2 February at UTC-11:
        // that day is covered only in part, so the last whole day is the one before.
        val windowTo = 1_801_612_800_000L
        val kiritimati = TimeZone.of("Pacific/Kiritimati")
        val niue = TimeZone.of("Pacific/Niue")
        assertEquals(LocalDate(2027, 2, 2), notSharedAfter(windowTo, LocalDate(2027, 2, 28), kiritimati))
        assertEquals(LocalDate(2027, 2, 1), notSharedAfter(windowTo, LocalDate(2027, 2, 28), niue))
        assertNull(notSharedAfter(windowTo, LocalDate(2027, 2, 2), kiritimati))
    }

    @Test
    fun aLayerCutByTheCapDuringADayNamesTheDayBeforeAsTheLast() {
        // Cut at 14:00 on 3 June: the line must not call 3 June shared, its afternoon would read free.
        val cut = at(LocalDate(2026, 6, 3), 14)
        assertEquals(LocalDate(2026, 6, 2), notSharedAfter(cut, shownUntil = LocalDate(2026, 6, 7), zone = prague))
        // A view ending on the cut day still shows the cue.
        assertEquals(LocalDate(2026, 6, 2), notSharedAfter(cut, shownUntil = LocalDate(2026, 6, 3), zone = prague))
    }

    @Test
    fun aLayerCutExactlyAtMidnightNamesTheDayBeforeItAsTheLast() {
        val cut = midnight(LocalDate(2026, 6, 4))
        assertEquals(LocalDate(2026, 6, 3), notSharedAfter(cut, shownUntil = LocalDate(2026, 6, 7), zone = prague))
        assertNull(notSharedAfter(cut, shownUntil = LocalDate(2026, 6, 3), zone = prague))
    }

    @Test
    fun theLineSaysOneSentenceAtATime() {
        val hour = 3_600_000L
        val now = 100 * 24 * hour
        val day = LocalDate(2026, 5, 20)
        // Unreadable has no window: it wins over everything else.
        assertEquals(CoParentLineSentence.Unreadable, coParentLineSentence(false, day, now - hour * 3, now))
        assertEquals(CoParentLineSentence.NotSharedAfter(day), coParentLineSentence(true, day, now - hour * 3, now))
        assertEquals(
            CoParentLineSentence.Updated(CoParentCalendarAge.Hours(3)),
            coParentLineSentence(true, null, now - hour * 3, now)
        )
        assertEquals(
            CoParentLineSentence.Updated(CoParentCalendarAge.NotYet),
            coParentLineSentence(true, null, null, now)
        )
    }
}
