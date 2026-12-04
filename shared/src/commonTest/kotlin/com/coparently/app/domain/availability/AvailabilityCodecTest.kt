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
            listOf(BusyInterval(0, 10, "a"), BusyInterval(5, 20, "b"), BusyInterval(30, 40, null))
        )
        assertEquals(listOf(0L, 20L, 30L, 40L), e.busy)
        assertNull(e.titles)
    }

    @Test
    fun titlesModeKeepsOnePerEventAndCutsAt100() {
        val long = "x".repeat(150)
        val e = AvailabilityCodec.encode(
            ShareMode.TITLES,
            listOf(BusyInterval(5, 20, long), BusyInterval(0, 10, null))
        )
        assertEquals(listOf(0L, 10L, 5L, 20L), e.busy)
        assertEquals(listOf("", "x".repeat(100)), e.titles)
    }

    @Test
    fun capsAt2000Numbers() {
        val many = List(1_500) { BusyInterval(it * 10L, it * 10L + 5, "t") }
        val titles = AvailabilityCodec.encode(ShareMode.TITLES, many)
        assertEquals(2_000, titles.busy.size)
        assertEquals(1_000, titles.titles?.size)
        assertEquals(0L, titles.busy.first())
        val busy = AvailabilityCodec.encode(ShareMode.BUSY, many)
        assertEquals(2_000, busy.busy.size)
    }

    @Test
    fun decodeRoundTripsEncode() {
        val input = listOf(BusyInterval(0, 10, "a"), BusyInterval(20, 30, null))
        val e = AvailabilityCodec.encode(ShareMode.TITLES, input)
        assertEquals(input, AvailabilityCodec.decode(e.busy, e.titles))
        val b = AvailabilityCodec.encode(ShareMode.BUSY, input)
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
}
