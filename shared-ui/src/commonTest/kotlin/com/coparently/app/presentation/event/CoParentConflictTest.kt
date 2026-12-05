package com.coparently.app.presentation.event

import com.coparently.app.domain.availability.BusyInterval
import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.domain.availability.ShareMode
import com.coparently.app.domain.availability.ShareStatus
import com.coparently.app.presentation.common.CoParentCalendarState
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

/**
 * [conflictFor]: what the event form says about the co-parent's shared busy time against an
 * important event (design 2026-12-04, § Event form). Overlap is half-open, an overlap wins over the
 * window's end, an unreadable layer says so, and nothing is said without a granted share.
 */
class CoParentConflictTest {

    private val share = CalendarShare(
        familyId = "me_co",
        ownerUid = "co",
        viewerUid = "me",
        status = ShareStatus.GRANTED,
        mode = ShareMode.BUSY,
        titlesConsentVersion = null,
        requestedAtMillis = 1L,
        decidedAtMillis = 2L
    )

    private val busy = BusyInterval(startMillis = 1_000L, endMillis = 2_000L, title = null)

    private fun granted(
        intervals: List<BusyInterval> = listOf(busy),
        windowTo: Long? = 10_000L,
        updatedAt: Long? = 5L
    ) =
        CoParentCalendarState.Granted(
            share = share,
            intervals = intervals,
            updatedAtMillis = updatedAt,
            windowToMillis = windowTo,
            layerOn = true,
            inHeader = true
        )

    private fun at(millis: Long) = Instant.fromEpochMilliseconds(millis)

    @Test
    fun overlapIsBusy() {
        assertEquals(CoParentConflict.Busy(listOf(busy)), conflictFor(at(1_500L), at(2_500L), granted()))
        assertEquals(CoParentConflict.Busy(listOf(busy)), conflictFor(at(500L), at(1_001L), granted()))
        assertEquals(CoParentConflict.Busy(listOf(busy)), conflictFor(at(1_200L), at(1_800L), granted()))
    }

    @Test
    fun touchingEndsIsFree() {
        assertEquals(CoParentConflict.Free, conflictFor(at(2_000L), at(3_000L), granted()))
        assertEquals(CoParentConflict.Free, conflictFor(at(0L), at(1_000L), granted()))
    }

    @Test
    fun aMomentInsideTheBusyTimeIsBusyAndOneAtItsEndIsFree() {
        assertEquals(CoParentConflict.Busy(listOf(busy)), conflictFor(at(1_000L), at(1_000L), granted()))
        assertEquals(CoParentConflict.Free, conflictFor(at(2_000L), at(2_000L), granted()))
    }

    @Test
    fun pastTheWindowIsNotShared() {
        assertEquals(CoParentConflict.NotSharedAfter(10_000L), conflictFor(at(9_000L), at(10_001L), granted()))
        assertEquals(CoParentConflict.NotSharedAfter(10_000L), conflictFor(at(12_000L), at(13_000L), granted()))
        assertEquals(CoParentConflict.Free, conflictFor(at(9_000L), at(10_000L), granted()))
    }

    @Test
    fun anOverlapWinsOverTheWindowsEnd() {
        assertEquals(CoParentConflict.Busy(listOf(busy)), conflictFor(at(1_500L), at(20_000L), granted()))
    }

    @Test
    fun notPublishedYetIsNotFree() {
        // A missing layer document reads as no intervals, no update time and no window.
        val unpublished = granted(intervals = emptyList(), windowTo = null, updatedAt = null)
        assertEquals(CoParentConflict.NotPublishedYet, conflictFor(at(3_000L), at(4_000L), unpublished))
    }

    @Test
    fun aPublishedLayerWithoutAWindowClaimsNothingButAnOverlap() {
        assertNull(conflictFor(at(3_000L), at(4_000L), granted(windowTo = null)))
        assertEquals(
            CoParentConflict.Busy(listOf(busy)),
            conflictFor(at(1_500L), at(2_500L), granted(windowTo = null))
        )
    }

    @Test
    fun everyOverlappingIntervalIsListedInOrder() {
        val later = BusyInterval(startMillis = 3_000L, endMillis = 4_000L, title = "Dentist")
        val outside = BusyInterval(startMillis = 6_000L, endMillis = 7_000L, title = null)
        assertEquals(
            CoParentConflict.Busy(listOf(busy, later)),
            conflictFor(at(1_500L), at(3_500L), granted(listOf(busy, later, outside)))
        )
    }

    @Test
    fun nullWithoutAGrant() {
        assertNull(conflictFor(at(1_500L), at(2_500L), CoParentCalendarState.None))
        assertNull(conflictFor(at(1_500L), at(2_500L), CoParentCalendarState.Asked(share)))
        assertNull(conflictFor(at(1_500L), at(2_500L), CoParentCalendarState.Refused(share)))
    }

    @Test
    fun anUnreadableLayerSaysItCannotBeLoadedNeverFree() {
        val unavailable = CoParentCalendarState.Unavailable(share, layerOn = false, inHeader = false)
        assertEquals(CoParentConflict.Unavailable, conflictFor(at(1_500L), at(2_500L), unavailable))
        assertEquals(CoParentConflict.Unavailable, conflictFor(at(20_000L), at(20_000L), unavailable))
    }

    @Test
    fun theLastSharedDayIsTheOneBeforeAWindowEndingAtMidnight() {
        // 2027-02-03T00:00Z: the window covers up to and including 2 February.
        val midnight = 1_801_612_800_000L
        assertEquals(LocalDate(2027, 2, 2), lastSharedDay(midnight, TimeZone.UTC))
    }

    @Test
    fun aWindowCutDuringADayDoesNotNameThatDayAsShared() {
        // Cut by the interval cap at 14:00 on 3 February: 3 February is covered only in part.
        val midnight = 1_801_612_800_000L
        val cutAtTwo = midnight + 14 * 3_600_000L
        assertEquals(LocalDate(2027, 2, 2), lastSharedDay(cutAtTwo, TimeZone.UTC))
        // One millisecond into 3 February is still not the whole day.
        assertEquals(LocalDate(2027, 2, 2), lastSharedDay(midnight + 1, TimeZone.UTC))
        // A cut exactly at the next midnight covers 3 February whole.
        assertEquals(LocalDate(2027, 2, 3), lastSharedDay(midnight + 24 * 3_600_000L, TimeZone.UTC))
    }
}
