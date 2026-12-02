package com.coparently.app.domain.events

import com.coparently.app.domain.model.Event

/**
 * Which events a calendar view may draw.
 *
 * One rule, in one place, applied at the one query every view reads from. `CalendarScreen`'s
 * month grid, the week view and the day view all draw from
 * `EventRepository.getEventsByDateRange`, so filtering there — and only there — is what makes a
 * single rule cover every view rather than three that can disagree. CLAUDE.md already requires
 * range queries to go through that function for exactly this reason.
 *
 * An event waiting on the other parent, or turned down by them, is not drawn. A grid that shows
 * unagreed events is the problem this package exists to remove.
 */
object CalendarVisibility {

    /**
     * [events] minus the ones no calendar view may show.
     *
     * **Apply this to recurring masters *before* expansion, not to the occurrences after it.**
     * Occurrences share their master's id and are generated at query time by `RecurrenceExpander`;
     * there is no per-occurrence row to carry a status, and accepting "football every Tuesday"
     * means accepting the series. Filtering afterwards would work by accident today — the
     * expander copies the master's fields — and would stop working the moment an occurrence
     * carried anything of its own.
     */
    fun visible(events: List<Event>): List<Event> =
        events.filterNot { it.acceptance.hidesFromCalendar }

    /**
     * [events] as the two parents' own calendar draws them: an event waiting for an answer stays,
     * and the grid hatches it (tester notes, 2 December 2026: "when I add an event I want to see it
     * in the calendar, hatched"); a declined one is still left out, so a no is never drawn.
     *
     * Only the parents' Month, Week and Day views read this (`EventRepository.
     * getCalendarEventsByDateRange`). Everything else — Home, the widget, reminders, the month
     * review, a family friend's and a professional's calendar — keeps [visible], so a waiting event
     * is nowhere treated as agreed. The same rule about recurring masters applies.
     */
    fun drawnForParents(events: List<Event>): List<Event> =
        events.filterNot { it.acceptance == EventAcceptance.DECLINED }
}
