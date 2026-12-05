package com.coparently.app.domain.availability

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AvailabilityCodecTest {
    @Test
    fun busyModeMergesOverlapsAndHasNoTitles() {
        val e = AvailabilityCodec.encode(
            ShareMode.BUSY,
            listOf(BusyInterval(0, 10, "a"), BusyInterval(5, 20, "b"), BusyInterval(30, 40, null)),
            WINDOW_TO
        )
        assertEquals(listOf(0L, 20L, 30L, 40L), e.busy)
        assertNull(e.titles)
    }

    @Test
    fun titlesModeKeepsOnePerEventAndCutsAt100() {
        val long = "x".repeat(150)
        val e = AvailabilityCodec.encode(
            ShareMode.TITLES,
            listOf(BusyInterval(5, 20, long), BusyInterval(0, 10, null)),
            WINDOW_TO
        )
        assertEquals(listOf(0L, 10L, 5L, 20L), e.busy)
        assertEquals(listOf("", "x".repeat(100)), e.titles)
    }

    @Test
    fun capsAt2000Numbers() {
        val many = List(1_500) { BusyInterval(it * 10L, it * 10L + 5, "t") }
        val titles = AvailabilityCodec.encode(ShareMode.TITLES, many, WINDOW_TO)
        assertEquals(2_000, titles.busy.size)
        assertEquals(1_000, titles.titles?.size)
        assertEquals(0L, titles.busy.first())
        val busy = AvailabilityCodec.encode(ShareMode.BUSY, many, WINDOW_TO)
        assertEquals(2_000, busy.busy.size)
    }

    @Test
    fun decodeRoundTripsEncode() {
        val input = listOf(BusyInterval(0, 10, "a"), BusyInterval(20, 30, null))
        val e = AvailabilityCodec.encode(ShareMode.TITLES, input, WINDOW_TO)
        assertEquals(input, AvailabilityCodec.decode(e.busy, e.titles))
        val b = AvailabilityCodec.encode(ShareMode.BUSY, input, WINDOW_TO)
        assertEquals(
            listOf(BusyInterval(0, 10, null), BusyInterval(20, 30, null)),
            AvailabilityCodec.decode(b.busy, b.titles)
        )
    }

    @Test
    fun decodeRejectsOddLength() {
        assertTrue(AvailabilityCodec.decode(listOf(1L, 2L, 3L), null).isEmpty())
        assertTrue(AvailabilityCodec.decode(listOf(1L, 2L), listOf("a", "b")).isEmpty())
    }

    // ---- what the layer covers (M4) ------------------------------------------------------

    @Test
    fun aBusyLayerOverTheCapCoversOnlyToTheFirstDroppedInterval() {
        val many = List(1_001) { BusyInterval(it * 10L, it * 10L + 5, null) }
        val e = AvailabilityCodec.encode(ShareMode.BUSY, many, WINDOW_TO)
        assertEquals(2_000, e.busy.size)
        assertEquals(10_000L, e.coveredToMillis)
    }

    @Test
    fun aTitlesLayerOverTheCapCoversOnlyToTheFirstDroppedInterval() {
        val many = List(1_001) { BusyInterval(it * 10L, it * 10L + 5, "t") }.reversed()
        val e = AvailabilityCodec.encode(ShareMode.TITLES, many, WINDOW_TO)
        assertEquals(1_000, e.titles?.size)
        assertEquals(10_000L, e.coveredToMillis)
    }

    @Test
    fun intervalsThatMergeUnderTheCapCoverTheWholeWindow() {
        // 2,000 raw intervals, each pair overlapping, merge to 1,000 busy ones: nothing is dropped.
        val many = List(1_000) { n ->
            listOf(BusyInterval(n * 10L, n * 10L + 5, null), BusyInterval(n * 10L + 2, n * 10L + 6, null))
        }.flatten()
        val e = AvailabilityCodec.encode(ShareMode.BUSY, many, WINDOW_TO)
        assertEquals(2_000, e.busy.size)
        assertEquals(WINDOW_TO, e.coveredToMillis)
    }

    @Test
    fun exactlyTheCapCoversTheWholeWindow() {
        val many = List(1_000) { BusyInterval(it * 10L, it * 10L + 5, "t") }
        assertEquals(WINDOW_TO, AvailabilityCodec.encode(ShareMode.TITLES, many, WINDOW_TO).coveredToMillis)
        assertEquals(WINDOW_TO, AvailabilityCodec.encode(ShareMode.BUSY, many, WINDOW_TO).coveredToMillis)
    }

    @Test
    fun anEmptyLayerCoversTheWholeWindow() {
        assertEquals(WINDOW_TO, AvailabilityCodec.encode(ShareMode.BUSY, emptyList(), WINDOW_TO).coveredToMillis)
    }

    private companion object {
        const val WINDOW_TO = 1_000_000_000L
    }
}
