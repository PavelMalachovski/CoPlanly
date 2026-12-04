package com.coparently.app.data.availability

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * [DebouncedAvailabilityRefresh]: a burst of saves is one publish, a request during a publish
 * leaves one more, and a publish that throws stops nothing.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DebouncedAvailabilityRefreshTest {

    @Test
    fun aBurstOfRequestsPublishesOnce() = runTest {
        var publishes = 0
        val refresh = DebouncedAvailabilityRefresh(backgroundScope, debounceMillis = DEBOUNCE) { publishes++ }

        repeat(5) { refresh.requestRefresh() }
        advanceTimeBy(DEBOUNCE - 1)
        assertEquals(0, publishes)
        advanceTimeBy(2)
        assertEquals(1, publishes)
        advanceTimeBy(DEBOUNCE * 3)
        assertEquals(1, publishes)
    }

    @Test
    fun aRequestDuringAPublishLeavesOneMore() = runTest {
        var publishes = 0
        lateinit var refresh: DebouncedAvailabilityRefresh
        refresh = DebouncedAvailabilityRefresh(backgroundScope, debounceMillis = DEBOUNCE) {
            publishes++
            if (publishes == 1) {
                refresh.requestRefresh()
                refresh.requestRefresh()
            }
            delay(DEBOUNCE / 2)
        }

        refresh.requestRefresh()
        advanceTimeBy(DEBOUNCE * 10)

        assertEquals(2, publishes)
    }

    @Test
    fun aPublishThatThrowsStopsNothing() = runTest {
        var publishes = 0
        val refresh = DebouncedAvailabilityRefresh(backgroundScope, debounceMillis = DEBOUNCE) {
            publishes++
            if (publishes == 1) error("Firestore refused")
        }

        refresh.requestRefresh()
        advanceTimeBy(DEBOUNCE + 1)
        refresh.requestRefresh()
        advanceTimeBy(DEBOUNCE + 1)

        assertEquals(2, publishes)
    }

    private companion object {
        const val DEBOUNCE = 1_000L
    }
}
