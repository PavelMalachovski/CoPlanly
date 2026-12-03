package com.coparently.app.presentation.calendar

import com.coparently.app.domain.model.Event
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/**
 * An event that lasts several days is one bar across the month grid (tester notes, 2 December
 * 2026: "stretch an event over X days so it looks like one continuous event"), not a separate pill
 * in each cell.
 *
 * The grid is a row of tiles per week, so the bar is drawn a segment per cell: each segment reaches
 * the tile's edge on the side the event continues, square there and rounded only at the event's own
 * ends. The title runs along the bar (tester notes, 3 December 2026: "let the name be written
 * across the days, as far as it fits"): it starts on the event's first day, and again on the first
 * day of each later week, and each segment draws its own slice of it ([barTitleSlice]). Pure, so
 * the rule is tested without a composition.
 *
 * @property event The event the segment belongs to.
 * @property continuesBefore Whether the event was already on the day before, in the same week row.
 * @property continuesAfter Whether it goes on to the day after, in the same week row.
 * @property dayInRow Which of the bar's days in this week row this is, from 0.
 * @property daysInRow How many days the bar has in this week row.
 */
internal data class PillSegment(
    val event: Event,
    val continuesBefore: Boolean,
    val continuesAfter: Boolean,
    val dayInRow: Int = 0,
    val daysInRow: Int = 1
) {
    /** Whether the event lasts more than one day, so this segment is part of a bar. */
    val spans: Boolean get() = continuesBefore || continuesAfter || event.isMultiDay()

    /** Whether the title starts in this segment (and with it the type's icon and the mark). */
    val showsTitle: Boolean get() = dayInRow == 0
}

/**
 * Where a bar segment draws its slice of the title, which runs along all of the bar's days in the
 * week row as one line, passing under the tiles' gaps as the bar does: a letter over a gap loses a
 * sliver rather than the word coming apart ("Summe r camp", the first screenshot of it).
 *
 * Every cell of a week row has the same width, so the n-th segment's width is known in each cell
 * without measuring another ([BarRowGeometry]).
 *
 * @return The title's x in this segment (zero or negative) and the width the whole title has.
 */
internal fun barTitleSlice(segment: PillSegment, row: BarRowGeometry): BarTitleSlice {
    fun widthOf(index: Int): Float =
        row.slot + (if (index > 0) row.edge else 0f) + (if (index < segment.daysInRow - 1) row.edge else 0f)
    val before = (0 until segment.dayInRow).sumOf { widthOf(it).toDouble() }.toFloat() + row.gap * segment.dayInRow
    val all = (0 until segment.daysInRow).sumOf { widthOf(it).toDouble() }.toFloat() +
        row.gap * (segment.daysInRow - 1)
    return BarTitleSlice(
        x = row.startPadding - before,
        width = (all - row.startPadding - row.endPadding).coerceAtLeast(0f)
    )
}

/**
 * A week row's measures for [barTitleSlice], in pixels.
 *
 * @property slot The width a cell's content takes
 * @property edge How much further a segment reaches on each side its event goes on (the cell's padding)
 * @property gap The gap between two tiles, which the title passes under
 * @property startPadding Where the title starts in the first segment (the mark and its space)
 * @property endPadding How far before the last segment's end the title stops
 */
internal data class BarRowGeometry(
    val slot: Float,
    val edge: Float,
    val gap: Float,
    val startPadding: Float,
    val endPadding: Float
)

/** A segment's slice of a bar's title: where it is drawn ([x]) and how wide the whole title is. */
internal data class BarTitleSlice(val x: Float, val width: Float)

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
    // The bar's days in this week row: from the row's start or the event's, to its end or the row's.
    val daysFromRowStart = (date.dayOfWeek.ordinal - firstDayOfWeek.ordinal + DAYS_IN_WEEK) % DAYS_IN_WEEK
    val rowStart = date.minus(daysFromRowStart, DateTimeUnit.DAY)
    val rowEnd = rowStart.plus(DAYS_IN_WEEK - 1, DateTimeUnit.DAY)
    val first = maxOf(event.firstDay(), rowStart)
    val last = minOf(event.lastDay(), rowEnd)
    return PillSegment(
        event = event,
        continuesBefore = before,
        continuesAfter = after,
        dayInRow = first.daysUntil(date).coerceAtLeast(0),
        daysInRow = (first.daysUntil(last) + 1).coerceAtLeast(1)
    )
}

private const val DAYS_IN_WEEK = 7
