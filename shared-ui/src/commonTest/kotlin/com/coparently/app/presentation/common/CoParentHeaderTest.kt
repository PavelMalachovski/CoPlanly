package com.coparently.app.presentation.common

import com.coparently.app.domain.availability.BusyInterval
import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.domain.availability.ShareMode
import com.coparently.app.domain.availability.ShareStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * [coParentHeaderOf]: the header draws the co-parent only while their calendar is shared and read,
 * this parent keeps them there, and the family on screen's co-parent is the share's owner.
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

    private fun granted(layerOn: Boolean = true, inHeader: Boolean = true) = CoParentCalendarState.Granted(
        share = share,
        intervals = busy,
        updatedAtMillis = 5L,
        windowToMillis = null,
        layerOn = layerOn,
        inHeader = inHeader
    )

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
    fun noShareOrAnUnreadableOneDrawsNothing() {
        assertNull(coParentHeaderOf(CoParentCalendarState.None, parents))
        assertNull(coParentHeaderOf(CoParentCalendarState.Asked(share), parents))
        assertNull(coParentHeaderOf(CoParentCalendarState.Refused(share), parents))
        assertNull(coParentHeaderOf(CoParentCalendarState.Unavailable(share, layerOn = true, inHeader = true), parents))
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
            CoParentLayer(name = "Pavel", intervals = busy, updatedAtMillis = 5L),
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
    fun noReadableShareOrAnotherCoParentDrawsNoBusyTime() {
        assertNull(coParentLayerOf(CoParentCalendarState.None, parents))
        assertNull(coParentLayerOf(CoParentCalendarState.Unavailable(share, layerOn = true, inHeader = true), parents))
        val switched = parents.copy(coParent = NamedParent(uid = "other", slot = "dad", name = "Igor"))
        assertNull(coParentLayerOf(granted(), switched))
    }

    @Test
    fun theEventFormReadsAGrantedShareWhicheverSwitchIsOff() {
        val hidden = granted(layerOn = false, inHeader = false)
        assertEquals(CoParentFormCalendar(name = "Pavel", state = hidden), coParentFormOf(hidden, parents))
    }

    @Test
    fun theEventFormReadsNothingWithoutAReadableShareOfTheCoParentOnScreen() {
        assertNull(coParentFormOf(CoParentCalendarState.Asked(share), parents))
        assertNull(coParentFormOf(CoParentCalendarState.Unavailable(share, layerOn = true, inHeader = true), parents))
        val switched = parents.copy(coParent = NamedParent(uid = "other", slot = "dad", name = "Igor"))
        assertNull(coParentFormOf(granted(), switched))
    }
}
