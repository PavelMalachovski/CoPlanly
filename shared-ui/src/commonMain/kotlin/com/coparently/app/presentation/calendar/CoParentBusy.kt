package com.coparently.app.presentation.calendar

import com.coparently.app.domain.availability.BusyInterval
import com.coparently.app.presentation.event.lastSharedDay
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * The co-parent's busy time as the calendar draws it (design
 * `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`, § V's phone): a narrow
 * column at the trailing edge of each day in Day and Week view, a dashed mark along the top of a
 * month tile. Neutral by design — never a parent's hue, which names a person.
 *
 * Present only while the co-parent shares their calendar, its layer reads and this parent shows it
 * (`CoParentCalendarState.Granted.layerOn`); a view given none lays out exactly as it did before.
 *
 * @property name The co-parent's name, for what TalkBack hears ("Lana: busy 14:00–16:00")
 * @property intervals Their busy time, sorted; titles only in titles mode
 * @property zone The viewer's zone: each day is cut at its own midnights there
 */
data class CoParentBusyLayer(
    val name: String,
    val intervals: List<BusyInterval>,
    val zone: TimeZone
)

/**
 * The parts of [intervals] that fall on [day] in [zone], each clipped to the day: an interval that
 * crosses midnight is drawn on both days, up to and from midnight. An interval that only touches
 * the day's start (ends at its midnight) is not on it, since an end is exclusive.
 */
internal fun busyOnDay(intervals: List<BusyInterval>, day: LocalDate, zone: TimeZone): List<BusyInterval> {
    val (from, to) = dayBounds(day, zone)
    return intervals.mapNotNull { interval ->
        val start = maxOf(interval.startMillis, from)
        val end = minOf(interval.endMillis, to)
        if (start < end) interval.copy(startMillis = start, endMillis = end) else null
    }
}

/** Whether any of [intervals] falls on [day] in [zone]; see [busyOnDay]. */
internal fun dayHasBusy(intervals: List<BusyInterval>, day: LocalDate, zone: TimeZone): Boolean {
    val (from, to) = dayBounds(day, zone)
    return intervals.any { it.startMillis < to && it.endMillis > from }
}

/**
 * Every day in [zone] some interval of [intervals] falls on: the set [dayHasBusy] answers for, built
 * once for a month grid rather than asked per cell. An interval longer than [MAX_BUSY_SPAN_DAYS] is
 * marked on its first days only, which a 60-day layer never reaches.
 */
internal fun busyDays(intervals: List<BusyInterval>, zone: TimeZone): Set<LocalDate> {
    val days = HashSet<LocalDate>()
    intervals.filter { it.endMillis > it.startMillis }.forEach { interval ->
        val first = Instant.fromEpochMilliseconds(interval.startMillis).toLocalDateTime(zone).date
        val last = Instant.fromEpochMilliseconds(interval.endMillis - 1).toLocalDateTime(zone).date
        var day = first
        var count = 0
        while (day <= last && count < MAX_BUSY_SPAN_DAYS) {
            days.add(day)
            day = day.plus(1, DateTimeUnit.DAY)
            count++
        }
    }
    return days
}

/**
 * Where [millis] sits on [day]'s hour grid in [zone], in minutes from its midnight on the wall
 * clock: 0 for a time before the day, [MINUTES_PER_DAY] for its closing midnight or later, so an
 * interval [busyOnDay] clipped at midnight reaches the grid's bottom.
 */
internal fun minutesIntoDay(millis: Long, day: LocalDate, zone: TimeZone): Int {
    val time = Instant.fromEpochMilliseconds(millis).toLocalDateTime(zone)
    return when {
        time.date < day -> 0
        time.date > day -> MINUTES_PER_DAY
        else -> time.hour * MINUTES_PER_HOUR + time.minute
    }
}

/**
 * How old the co-parent's layer is, as the freshness line under the grid card's bar says it ("Lana's
 * calendar · updated 3 h ago"). A [Days] layer is stale: the line says it in days and steps back
 * to `onSurfaceVariant`.
 */
internal sealed interface CoParentCalendarAge {
    /** Their phone has not written the layer yet. */
    data object NotYet : CoParentCalendarAge

    /** Written less than an hour ago, or a moment "from the future" on a clock that runs ahead. */
    data object Recent : CoParentCalendarAge

    /** Written [hours] whole hours ago, 1 to 23. */
    data class Hours(val hours: Int) : CoParentCalendarAge

    /** Written [days] whole days ago, at least one: past 24 hours. */
    data class Days(val days: Int) : CoParentCalendarAge
}

/** The age of a layer written at [updatedAtMillis] (null: not yet), read at [nowMillis]. */
internal fun coParentCalendarAge(updatedAtMillis: Long?, nowMillis: Long): CoParentCalendarAge {
    if (updatedAtMillis == null) return CoParentCalendarAge.NotYet
    val hours = (nowMillis - updatedAtMillis) / MILLIS_PER_HOUR
    return when {
        hours < 1 -> CoParentCalendarAge.Recent
        hours < HOURS_PER_DAY -> CoParentCalendarAge.Hours(hours.toInt())
        else -> CoParentCalendarAge.Days((hours / HOURS_PER_DAY).toInt())
    }
}

/**
 * What the line under the grid card's bar says about the co-parent's calendar: one sentence at a
 * time. A layer that cannot be read has no window, so [Unreadable] comes first; then, while the view
 * reaches past the published window, where it ends ([NotSharedAfter]); otherwise how old it is.
 */
internal sealed interface CoParentLineSentence {
    /** "Lana's calendar can't be loaded right now": the layer's read was refused or failed. */
    data object Unreadable : CoParentLineSentence

    /** "Lana's calendar is not shared after 3 Feb": the view shows days past [lastSharedDay]. */
    data class NotSharedAfter(val lastSharedDay: LocalDate) : CoParentLineSentence

    /** "Lana's calendar · updated 3 h ago". */
    data class Updated(val age: CoParentCalendarAge) : CoParentLineSentence
}

/**
 * The line's sentence: [CoParentLineSentence.Unreadable] unless [readable], else
 * [CoParentLineSentence.NotSharedAfter] for a [notSharedAfter] day ([notSharedAfter]'s answer),
 * else the layer's age at [nowMillis].
 */
internal fun coParentLineSentence(
    readable: Boolean,
    notSharedAfter: LocalDate?,
    updatedAtMillis: Long?,
    nowMillis: Long
): CoParentLineSentence = when {
    !readable -> CoParentLineSentence.Unreadable
    notSharedAfter != null -> CoParentLineSentence.NotSharedAfter(notSharedAfter)
    else -> CoParentLineSentence.Updated(coParentCalendarAge(updatedAtMillis, nowMillis))
}

/**
 * The last day the co-parent's published window covers, in the viewer's [zone], when the view shows
 * a later one ([shownUntil], the last day on screen); null while the view ends inside the window or
 * the window's end is unknown. The window's end, [windowToMillis], is exclusive, so a window to
 * midnight ends the day before ([lastSharedDay], which the event form reads too).
 */
internal fun notSharedAfter(windowToMillis: Long?, shownUntil: LocalDate, zone: TimeZone): LocalDate? {
    val window = windowToMillis ?: return null
    return lastSharedDay(window, zone).takeIf { it < shownUntil }
}

/** A day's start and its closing midnight in [zone], epoch millis; 23 or 25 hours on a DST change. */
private fun dayBounds(day: LocalDate, zone: TimeZone): Pair<Long, Long> =
    day.atStartOfDayIn(zone).toEpochMilliseconds() to
        day.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone).toEpochMilliseconds()

/** Minutes in an hour, for the hour grid. */
internal const val MINUTES_PER_HOUR = 60

/** Hours in a day on the hour grid, and in a layer's age. */
private const val HOURS_PER_DAY = 24

/** The hour grid's height in minutes: 24 rows of an hour. */
internal const val MINUTES_PER_DAY = HOURS_PER_DAY * MINUTES_PER_HOUR

/** An hour in epoch millis. */
private const val MILLIS_PER_HOUR = 3_600_000L

/** The most days one interval is marked on; see [busyDays]. */
private const val MAX_BUSY_SPAN_DAYS = 400
