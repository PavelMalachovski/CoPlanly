package com.coparently.app.presentation.calendar

import com.coparently.app.domain.model.Event
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.minus

/**
 * An event that lasts several days is one bar across the month grid (tester notes, 2 December
 * 2026: "stretch an event over X days so it looks like one continuous event"), not a separate pill
 * in each cell.
 *
 * The grid is a row of tiles per week, so the bar is drawn a segment per cell: each segment reaches
 * the tile's edge on the side the event continues, square there and rounded only at the event's own
 * ends, and the title is written once per week row — on the event's first day, and again on the
 * first day of each later week it reaches. Pure, so the rule is tested without a composition.
 *
 * @property event The event the segment belongs to.
 * @property continuesBefore Whether the event was already on the day before, in the same week row.
 * @property continuesAfter Whether it goes on to the day after, in the same week row.
 * @property showsTitle Whether this segment writes the title (and the type's icon).
 */
internal data class PillSegment(
    val event: Event,
    val continuesBefore: Boolean,
    val continuesAfter: Boolean,
    val showsTitle: Boolean
) {
    /** Whether the event lasts more than one day, so this segment is part of a bar. */
    val spans: Boolean get() = continuesBefore || continuesAfter || event.isMultiDay()
}

/** The first day of the grid's week rows (`MonthView`'s own). */
internal val GRID_FIRST_DAY_OF_WEEK = DayOfWeek.MONDAY

/** The day an event starts on. */
internal fun Event.firstDay(): LocalDate = startDateTime.date

/**
 * The last day an event is on: its end's date, the day before when it ends at midnight exactly (an
 * event that ends at 00:00 on Saturday is not on Saturday), and its start's date when it has no end.
 */
internal fun Event.lastDay(): LocalDate {
    val end = endDateTime ?: return firstDay()
    val endsAtMidnight = end.time == LocalTime(0, 0) && end.date > firstDay()
    val day = if (endsAtMidnight) end.date.minus(1, DateTimeUnit.DAY) else end.date
    return if (day < firstDay()) firstDay() else day
}

/** Whether the event is on more than one day. */
internal fun Event.isMultiDay(): Boolean = lastDay() > firstDay()

/**
 * A day's events in the order a month cell draws them: those that last several days first, by
 * their first day and then their id, so a bar keeps its place from one day to the next as far as
 * the other bars allow; then the day's own events in the order they came.
 */
internal fun orderedForCell(events: List<Event>): List<Event> {
    val (bars, rest) = events.partition { it.isMultiDay() }
    return bars.sortedWith(compareBy({ it.firstDay() }, { it.id })) + rest
}

/** [event]'s segment on [date], where the week rows start on [firstDayOfWeek]. */
internal fun segmentOn(
    event: Event,
    date: LocalDate,
    firstDayOfWeek: DayOfWeek = GRID_FIRST_DAY_OF_WEEK
): PillSegment {
    val lastDayOfWeek = DayOfWeek((firstDayOfWeek.ordinal + DAYS_IN_WEEK - 1) % DAYS_IN_WEEK + 1)
    val startsRow = date.dayOfWeek == firstDayOfWeek
    val endsRow = date.dayOfWeek == lastDayOfWeek
    val before = date > event.firstDay() && !startsRow
    val after = date < event.lastDay() && !endsRow
    return PillSegment(
        event = event,
        continuesBefore = before,
        continuesAfter = after,
        showsTitle = !before
    )
}

private const val DAYS_IN_WEEK = 7
