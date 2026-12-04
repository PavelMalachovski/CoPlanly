package com.coparently.app.presentation.event

import com.coparently.app.domain.availability.BusyInterval
import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.domain.availability.ShareMode
import com.coparently.app.domain.availability.ShareStatus
import com.coparently.app.domain.events.EventAcceptanceTransition
import com.coparently.app.domain.model.Event
import com.coparently.app.presentation.common.CoParentCalendarState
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

/**
 * [showParentOwnerSelector] decides whether AddEditEventScreen's parent-owner picker renders —
 * since 21 October 2026 only as the escape for an account whose own slot never resolves.
 *
 * These four cases are the ones a code-review round pinned after the first fix only closed the
 * gap `Parents.loaded` can see: `parentOwner` starts null and is filled in by a `LaunchedEffect`
 * that runs one composition *after* `parents` resolves, so gating on `parentOwner == null` alone
 * still let the picker flash open for a frame for an unpaired account whose slot had already
 * resolved. Falling back to `currentUserSlot` — the value that effect is about to assign —
 * closes it by construction instead of by narrowing the window.
 */
class AddEditEventScreenTest {

    /**
     * When the family's schedule answers nothing for the start date, a new event keeps the
     * parent's own slot (21 October 2026). Was the second half of `EventOwnerViewModelTest`'s
     * no-schedule case until that test moved to `:shared-ui` (MON-24 phase 2), out of reach of
     * this file's internal function.
     */
    @Test
    fun `without a schedule the form keeps the parent's own slot`() {
        assertEquals("dad", autoEventOwner(custodyParent = null, mySlot = "dad"))
        assertEquals("mom", autoEventOwner(custodyParent = "mom", mySlot = "dad"))
    }

    @Test
    fun `hidden before the upstream has emitted once - regardless of the rest`() {
        assertFalse(
            showParentOwnerSelector(
                parentsLoaded = false,
                parentOwner = null,
                currentUserSlot = null
            )
        )
        assertFalse(
            showParentOwnerSelector(
                parentsLoaded = false,
                parentOwner = null,
                currentUserSlot = "mom"
            )
        )
    }

    @Test
    fun `a family of one whose own slot already resolved is hidden immediately - not after a frame`() {
        // The case the first fix round left open: parentOwner has not caught up to
        // currentUserSlot yet (the LaunchedEffect that copies it hasn't run this composition),
        // but there is nobody to choose between either way.
        assertFalse(
            showParentOwnerSelector(
                parentsLoaded = true,
                parentOwner = null,
                currentUserSlot = "mom"
            )
        )
    }

    @Test
    fun `an account with no Room profile row is shown so it has an escape from a disabled Save`() {
        assertTrue(
            showParentOwnerSelector(
                parentsLoaded = true,
                parentOwner = null,
                currentUserSlot = null
            )
        )
    }

    @Test
    fun `a paired account whose own slot resolved is not asked whose event it is`() {
        // 21 October 2026: the owner is the day's parent, chosen for the parent (autoEventOwner).
        assertFalse(
            showParentOwnerSelector(
                parentsLoaded = true,
                parentOwner = null,
                currentUserSlot = "mom"
            )
        )
    }

    @Test
    fun `once an owner is assigned - a loaded event - say - an unpaired account no longer sees it`() {
        assertFalse(
            showParentOwnerSelector(
                parentsLoaded = true,
                parentOwner = "dad",
                currentUserSlot = null
            )
        )
    }

    /** One state of the form when the hint is decided. */
    private data class HintCase(
        val isPaired: Boolean,
        val isPrivate: Boolean,
        val isImportant: Boolean,
        val owner: String?,
        val mySlot: String?
    )

    /** Every combination of the five, so nothing is left to the rule's own reading. */
    private val hintCases: List<HintCase> =
        listOf(true, false).flatMap { isPaired ->
            listOf(true, false).flatMap { isPrivate ->
                listOf(true, false).flatMap { isImportant ->
                    listOf("mom", "dad", null).flatMap { owner ->
                        listOf("mom", null).map { mySlot -> HintCase(isPaired, isPrivate, isImportant, owner, mySlot) }
                    }
                }
            }
        }

    @Test
    fun `the description hint follows the rule that makes an event wait for an answer`() {
        // Phase 2, spec §5.2: the hint promises the co-parent will read the description when they
        // answer, so it may appear exactly when the event will wait for their answer.
        val at = LocalDateTime(2026, 10, 21, 16, 0)
        val event = Event(
            id = "e1",
            title = "Dentist",
            startDateTime = at,
            eventType = "medical",
            parentOwner = "mom",
            createdAt = at,
            updatedAt = at
        )
        for (case in hintCases) {
            val waits = EventAcceptanceTransition.required(
                event.copy(
                    isPrivate = case.isPrivate,
                    isImportant = case.isImportant,
                    parentOwner = case.owner ?: "mom"
                ),
                case.mySlot,
                if (case.isPaired) "u2" else null
            )
            val newEvent = descriptionReachesCoParent(
                isNewEvent = true,
                isPaired = case.isPaired,
                isPrivate = case.isPrivate,
                isImportant = case.isImportant,
                parentOwner = case.owner,
                mySlot = case.mySlot
            )

            assertEquals(waits, newEvent, "$case")
            if (case.owner == null) assertFalse(newEvent, "$case")
            // An edit never asks again, so its description reaches nobody new.
            val edit = descriptionReachesCoParent(
                isNewEvent = false,
                isPaired = case.isPaired,
                isPrivate = case.isPrivate,
                isImportant = case.isImportant,
                parentOwner = case.owner,
                mySlot = case.mySlot
            )
            assertFalse(edit, "$case")
        }
    }

    /**
     * While the Important switch is on, the form checks the event's own start and end — an all-day
     * event from its start date's midnight to its end date's last minute, in the viewer's zone —
     * against the co-parent's shared busy time (design 2026-12-04, § Event form). Off, it says
     * nothing; Save never reads it.
     */
    @Test
    fun importantEventShowsTheCoParentsBusyTime() {
        val prague = TimeZone.of("Europe/Prague")
        fun utc(text: String) = LocalDateTime.parse(text).toInstant(TimeZone.UTC).toEpochMilliseconds()
        // 00:30 on 2 February in Prague, inside the all-day event; 23:00–23:30 the evening before is not.
        val pastMidnight = BusyInterval(utc("2027-02-01T23:30:00"), utc("2027-02-02T00:30:00"), title = null)
        val eveningBefore = BusyInterval(utc("2027-02-01T22:00:00"), utc("2027-02-01T22:30:00"), title = null)
        // 16:00–17:00 in Prague: it touches a 14:00–16:00 event and is free.
        val afternoon = BusyInterval(utc("2027-02-02T15:00:00"), utc("2027-02-02T16:00:00"), title = "Dentist")
        val state = CoParentCalendarState.Granted(
            share = CalendarShare(
                familyId = "me_co",
                ownerUid = "co",
                viewerUid = "me",
                status = ShareStatus.GRANTED,
                mode = ShareMode.TITLES,
                titlesConsentVersion = 1,
                requestedAtMillis = 1L,
                decidedAtMillis = 2L
            ),
            intervals = listOf(eveningBefore, pastMidnight, afternoon),
            updatedAtMillis = 5L,
            windowToMillis = utc("2027-03-01T00:00:00"),
            layerOn = false,
            inHeader = false
        )
        val day = LocalDate(2027, 2, 2)
        val allDayStart = formStartDateTime(day, LocalTime(14, 0), allDay = true)
        val allDayEnd = formEndDateTime(day, LocalTime(16, 0), endDaySpan = 0, keepNoEnd = false, allDay = true)

        assertEquals(
            CoParentConflict.Busy(listOf(pastMidnight, afternoon)),
            importantEventConflict(true, allDayStart, allDayEnd, state, prague)
        )
        assertNull(importantEventConflict(false, allDayStart, allDayEnd, state, prague))

        val timedStart = formStartDateTime(day, LocalTime(14, 0), allDay = false)
        val timedEnd = formEndDateTime(day, LocalTime(16, 0), endDaySpan = 0, keepNoEnd = false)
        assertEquals(
            CoParentConflict.Free,
            importantEventConflict(true, timedStart, timedEnd, state, prague)
        )
    }
}
