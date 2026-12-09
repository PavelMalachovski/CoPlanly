package com.coparently.app.presentation.common

import com.coparently.app.domain.availability.BusyInterval
import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.domain.availability.ShareMode
import com.coparently.app.domain.availability.ShareStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * [coParentHeaderOf]: the header draws the co-parent while their calendar is shared (readable or,
 * for a while, not), this parent keeps them there, and the family on screen's co-parent is the
 * share's owner. [coParentLayerOf] and [coParentFormOf] carry an unreadable layer as one that says
 * so, never as one with nothing in it.
 */
class CoParentHeaderTest {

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

    private val parents = Parents(
        me = NamedParent(uid = "me", slot = "mom", name = "Olya"),
        coParent = NamedParent(uid = "co", slot = "dad", name = "Pavel", photoUrl = "https://example.test/p.png"),
        isPaired = true,
        loaded = true
    )

    private val busy = listOf(BusyInterval(startMillis = 10L, endMillis = 20L, title = null))

    private fun granted(
        layerOn: Boolean = true,
        inHeader: Boolean = true,
        intervals: List<BusyInterval> = busy,
        windowTo: Long? = null
    ) = CoParentCalendarState.Granted(
        share = share,
        intervals = intervals,
        updatedAtMillis = 5L,
        windowToMillis = windowTo,
        layerOn = layerOn,
        inHeader = inHeader
    )

    private fun unavailable(layerOn: Boolean = true, inHeader: Boolean = true) =
        CoParentCalendarState.Unavailable(share, layerOn = layerOn, inHeader = inHeader)

    @Test
    fun aGrantedShareInTheHeaderNamesTheCoParent() {
        assertEquals(
            CoParentHeader(name = "Pavel", photoUrl = "https://example.test/p.png", layerOn = true),
            coParentHeaderOf(granted(), parents)
        )
    }

    @Test
    fun aHiddenLayerKeepsTheAvatarUnringed() {
        assertEquals(false, coParentHeaderOf(granted(layerOn = false), parents)?.layerOn)
    }

    @Test
    fun anAvatarTakenOutOfTheHeaderIsNotDrawn() {
        assertNull(coParentHeaderOf(granted(inHeader = false), parents))
    }

    @Test
    fun noShareDrawsNothing() {
        assertNull(coParentHeaderOf(CoParentCalendarState.None, parents))
        assertNull(coParentHeaderOf(CoParentCalendarState.Asked(share), parents))
        assertNull(coParentHeaderOf(CoParentCalendarState.Refused(share), parents))
    }

    @Test
    fun anUnreadableLayerKeepsTheAvatar() {
        // Access is still granted: a blip in the read must not take the co-parent out of the header.
        assertEquals(
            CoParentHeader(name = "Pavel", photoUrl = "https://example.test/p.png", layerOn = true),
            coParentHeaderOf(unavailable(), parents)
        )
        assertEquals(false, coParentHeaderOf(unavailable(layerOn = false), parents)?.layerOn)
        assertNull(coParentHeaderOf(unavailable(inHeader = false), parents))
    }

    @Test
    fun anotherCoParentOnScreenDrawsNothing() {
        val switched = parents.copy(coParent = NamedParent(uid = "other", slot = "dad", name = "Igor"))
        assertNull(coParentHeaderOf(granted(), switched))
        assertNull(coParentHeaderOf(granted(), parents.copy(coParent = null)))
    }

    @Test
    fun aShownLayerCarriesTheBusyTimeAndItsAge() {
        assertEquals(
            CoParentLayer(
                name = "Pavel",
                intervals = busy,
                updatedAtMillis = 5L,
                readable = true,
                windowToMillis = null
            ),
            coParentLayerOf(granted(), parents)
        )
    }

    @Test
    fun aHiddenLayerDrawsNoBusyTime() {
        assertNull(coParentLayerOf(granted(layerOn = false), parents))
    }

    @Test
    fun aLayerShownFromSettingsDrawsWithoutTheAvatar() {
        assertEquals(busy, coParentLayerOf(granted(inHeader = false), parents)?.intervals)
    }

    @Test
    fun noShareOrAnotherCoParentDrawsNoBusyTime() {
        assertNull(coParentLayerOf(CoParentCalendarState.None, parents))
        assertNull(coParentLayerOf(CoParentCalendarState.Asked(share), parents))
        val switched = parents.copy(coParent = NamedParent(uid = "other", slot = "dad", name = "Igor"))
        assertNull(coParentLayerOf(granted(), switched))
        assertNull(coParentLayerOf(unavailable(), switched))
    }

    @Test
    fun anUnreadableLayerIsALayerThatSaysSoWithNoBusyTime() {
        assertEquals(
            CoParentLayer(
                name = "Pavel",
                intervals = emptyList(),
                updatedAtMillis = null,
                readable = false,
                windowToMillis = null
            ),
            coParentLayerOf(unavailable(), parents)
        )
        assertNull(coParentLayerOf(unavailable(layerOn = false), parents))
    }

    @Test
    fun aShownLayerCarriesItsWindowAndDrawsNoBusyTimePastIt() {
        val inside = BusyInterval(startMillis = 10L, endMillis = 20L, title = null)
        val acrossTheEnd = BusyInterval(startMillis = 90L, endMillis = 130L, title = "Trip")
        val past = BusyInterval(startMillis = 100L, endMillis = 120L, title = null)

        val layer = coParentLayerOf(granted(intervals = listOf(inside, acrossTheEnd, past), windowTo = 100L), parents)

        assertEquals(100L, layer?.windowToMillis)
        assertEquals(listOf(inside, acrossTheEnd.copy(endMillis = 100L)), layer?.intervals)
    }

    @Test
    fun theEventFormReadsAGrantedShareWhicheverSwitchIsOff() {
        val hidden = granted(layerOn = false, inHeader = false)
        assertEquals(CoParentFormCalendar(name = "Pavel", state = hidden), coParentFormOf(hidden, parents))
    }

    @Test
    fun theEventFormReadsAnUnreadableLayerSoItCanSaySo() {
        val down = unavailable(layerOn = false, inHeader = false)
        assertEquals(CoParentFormCalendar(name = "Pavel", state = down), coParentFormOf(down, parents))
    }

    @Test
    fun theEventFormReadsNothingWithoutAGrantedShareOfTheCoParentOnScreen() {
        assertNull(coParentFormOf(CoParentCalendarState.Asked(share), parents))
        assertNull(coParentFormOf(CoParentCalendarState.Refused(share), parents))
        val switched = parents.copy(coParent = NamedParent(uid = "other", slot = "dad", name = "Igor"))
        assertNull(coParentFormOf(granted(), switched))
        assertNull(coParentFormOf(unavailable(), switched))
    }
}
