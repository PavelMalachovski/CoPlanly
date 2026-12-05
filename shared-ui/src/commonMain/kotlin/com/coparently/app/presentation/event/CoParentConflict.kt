package com.coparently.app.presentation.event

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.coparently.app.domain.availability.BusyInterval
import com.coparently.app.presentation.common.BannerTone
import com.coparently.app.presentation.common.CoParentCalendarState
import com.coparently.app.presentation.common.CoParentFormCalendar
import com.coparently.app.presentation.common.InlineBanner
import com.coparently.app.resources.Res
import com.coparently.app.resources.coparent_calendar_unavailable
import com.coparently.app.resources.coparent_conflict_busy
import com.coparently.app.resources.coparent_conflict_busy_titled
import com.coparently.app.resources.coparent_conflict_more
import com.coparently.app.resources.coparent_conflict_not_published
import com.coparently.app.resources.coparent_conflict_not_shared
import com.coparently.app.resources.parent_label_coparent
import com.coparently.app.utils.ReaderDateText
import com.coparently.app.utils.SWAP_DAY_SKELETON
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

/**
 * What the event form says about the co-parent's calendar while an event is marked important, the
 * presence of both parents required (design `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`,
 * § Event form). It only warns: Save is never blocked.
 */
sealed interface CoParentConflict {

    /** The event overlaps these intervals of the co-parent's busy time, in order. */
    data class Busy(val intervals: List<BusyInterval>) : CoParentConflict

    /**
     * Nothing overlaps inside the published window, but the event ends after it, where nothing is
     * known. [windowToMillis] is the window's exclusive end.
     */
    data class NotSharedAfter(val windowToMillis: Long) : CoParentConflict

    /**
     * The share is granted but the co-parent's phone has not published their calendar yet, so
     * nothing is known about it — never to be read as free.
     */
    data object NotPublishedYet : CoParentConflict

    /**
     * The share is granted but the co-parent's layer cannot be read right now
     * ([CoParentCalendarState.Unavailable]): nothing is known about it, which the form says rather
     * than reading as free.
     */
    data object Unavailable : CoParentConflict

    /** Nothing overlaps, and the whole event is inside the published window. The form draws nothing. */
    data object Free : CoParentConflict
}

/**
 * The co-parent's busy time against an event from [start] to [end], or null unless the share is
 * granted — a share that is not granted says nothing either way. A granted share whose layer cannot
 * be read ([CoParentCalendarState.Unavailable]) is [CoParentConflict.Unavailable], whatever the
 * event's times.
 *
 * Overlap is half-open: an interval overlaps when it starts before the event ends and ends after the
 * event starts, so one that ends as the event starts, or starts as it ends, is free. An event with no
 * length ([end] not after [start]) overlaps the intervals its start falls in.
 *
 * Any overlap is reported first ([CoParentConflict.Busy]); only without one does an event reaching
 * past the published window say [CoParentConflict.NotSharedAfter]. A layer never published (no
 * window and no update time, which is how a missing layer document reads) is
 * [CoParentConflict.NotPublishedYet], so the form does not read as free. A published layer without a
 * window (a malformed document) claims nothing: null unless something overlaps.
 */
internal fun conflictFor(start: Instant, end: Instant, state: CoParentCalendarState): CoParentConflict? {
    if (state is CoParentCalendarState.Unavailable) return CoParentConflict.Unavailable
    val granted = state as? CoParentCalendarState.Granted ?: return null
    val startMillis = start.toEpochMilliseconds()
    val endMillis = end.toEpochMilliseconds()
    val hasLength = endMillis > startMillis
    val overlapping = granted.intervals.filter { interval ->
        if (hasLength) {
            interval.startMillis < endMillis && interval.endMillis > startMillis
        } else {
            interval.startMillis <= startMillis && interval.endMillis > startMillis
        }
    }
    val window = granted.windowToMillis
    // The event's last instant, exclusive: a moment without length still needs its own millisecond.
    val reach = if (hasLength) endMillis else startMillis + 1
    return when {
        overlapping.isNotEmpty() -> CoParentConflict.Busy(overlapping)
        window == null && granted.updatedAtMillis == null -> CoParentConflict.NotPublishedYet
        window == null -> null
        reach > window -> CoParentConflict.NotSharedAfter(window)
        else -> CoParentConflict.Free
    }
}

/**
 * The event form's warning: null unless [isImportant], otherwise [conflictFor] over the form's own
 * start and end ([formStartDateTime], [formEndDateTime]: an all-day event runs from its start date's
 * midnight to its end date's last minute) in the viewer's [zone]. An event without an end is a moment.
 */
internal fun importantEventConflict(
    isImportant: Boolean,
    start: LocalDateTime,
    end: LocalDateTime?,
    state: CoParentCalendarState,
    zone: TimeZone
): CoParentConflict? {
    if (!isImportant) return null
    return conflictFor(start.toInstant(zone), (end ?: start).toInstant(zone), state)
}

/** How many overlapping intervals the banner lists before "and N more", so the form fits one screen. */
internal const val CONFLICT_LISTED_MAX = 3

/**
 * The event form's warning under the Important card: [CoParentConflictBanner] over
 * [importantEventConflict] for the form's own [start] and [end], in the viewer's zone. Nothing while
 * [calendar] is null (no granted share of the co-parent on screen) or the event is not important.
 * It never touches Save.
 *
 * @param calendar The co-parent's calendar as the form reads it
 * @param isImportant Whether the Important switch is on
 * @param start What [formStartDateTime] answers for the form
 * @param end What [formEndDateTime] answers for the form, or null for no end
 * @param eventDay The event's start date
 */
@Composable
internal fun ImportantEventCoParentWarning(
    calendar: CoParentFormCalendar?,
    isImportant: Boolean,
    start: LocalDateTime,
    end: LocalDateTime?,
    eventDay: LocalDate
) {
    val shared = calendar ?: return
    val zone = remember { TimeZone.currentSystemDefault() }
    CoParentConflictBanner(
        conflict = importantEventConflict(isImportant, start, end, shared.state, zone),
        name = shared.name,
        eventDay = eventDay,
        zone = zone
    )
}

/**
 * The event form's warning about the co-parent's calendar: an [InlineBanner] in the INFO tone, one
 * line per overlapping interval ("Lana is busy 14:00–16:00", with its title in titles mode), or the
 * line saying where their shared calendar ends, that it has not been shared yet, or that it cannot be
 * loaded right now. Nothing for [CoParentConflict.Free] or null.
 *
 * @param conflict What [importantEventConflict] answered
 * @param name The co-parent's name; blank words them generically
 * @param eventDay The event's start date: an interval on that day shows its times alone, one on
 *   another day its date too
 * @param zone The viewer's time zone, in which the times are written
 * @param modifier Modifier for the banner
 */
@Composable
internal fun CoParentConflictBanner(
    conflict: CoParentConflict?,
    name: String,
    eventDay: LocalDate,
    zone: TimeZone,
    modifier: Modifier = Modifier
) {
    val shownName = name.ifBlank { stringResource(Res.string.parent_label_coparent) }
    val text = when (conflict) {
        is CoParentConflict.Busy -> busyLines(conflict.intervals, shownName, eventDay, zone)
        is CoParentConflict.NotSharedAfter -> stringResource(
            Res.string.coparent_conflict_not_shared,
            shownName,
            ReaderDateText.date(lastSharedDay(conflict.windowToMillis, zone), SHARED_UNTIL_SKELETON)
        )
        CoParentConflict.NotPublishedYet -> stringResource(Res.string.coparent_conflict_not_published, shownName)
        CoParentConflict.Unavailable -> stringResource(Res.string.coparent_calendar_unavailable, shownName)
        CoParentConflict.Free, null -> null
    } ?: return
    InlineBanner(text = text, modifier = modifier, tone = BannerTone.INFO)
}

/** One line per listed interval, then "and N more" for the rest. */
@Composable
private fun busyLines(intervals: List<BusyInterval>, name: String, eventDay: LocalDate, zone: TimeZone): String {
    val lines = intervals.take(CONFLICT_LISTED_MAX).map { interval ->
        val from = busyMoment(interval.startMillis, eventDay, zone)
        val to = busyMoment(interval.endMillis, eventDay, zone)
        val title = interval.title
        if (title.isNullOrBlank()) {
            stringResource(Res.string.coparent_conflict_busy, name, from, to)
        } else {
            stringResource(Res.string.coparent_conflict_busy_titled, name, from, to, title)
        }
    }
    val rest = intervals.size - CONFLICT_LISTED_MAX
    val more = if (rest > 0) pluralStringResource(Res.plurals.coparent_conflict_more, rest, rest) else null
    return (lines + listOfNotNull(more)).joinToString("\n")
}

/** A busy moment on the reader's clock: its time alone on [eventDay], its date and time otherwise. */
private fun busyMoment(millis: Long, eventDay: LocalDate, zone: TimeZone): String {
    val moment = Instant.fromEpochMilliseconds(millis).toLocalDateTime(zone)
    return if (moment.date == eventDay) {
        ReaderDateText.time(moment)
    } else {
        ReaderDateText.dateWithTime(moment, SWAP_DAY_SKELETON, separator = " ")
    }
}

/**
 * The last day the published window covers whole, in the viewer's [zone]: always the day before the
 * one [windowToMillis] falls on. Its end is exclusive, so a window to midnight ends the day before;
 * and a window cut during a day (the 1,000-interval cap, or the owner's midnight read in another
 * zone) does not cover that day whole, so it is not named as shared and its free hours never read
 * as free.
 */
internal fun lastSharedDay(windowToMillis: Long, zone: TimeZone): LocalDate =
    Instant.fromEpochMilliseconds(windowToMillis).toLocalDateTime(zone).date.minus(1, DateTimeUnit.DAY)

/** "3 Feb": the day the co-parent's shared calendar ends, as the design writes it (the calendar's line too). */
internal const val SHARED_UNTIL_SKELETON = "dMMM"
