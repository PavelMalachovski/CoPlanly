package com.coparently.app.domain.availability

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AvailabilitySourcesTest {
    private val owner = "o"
    private val share = "fam-share"

    private fun c(
        start: Long = 100,
        end: Long = 200,
        title: String = "T",
        isPrivate: Boolean = false,
        by: String? = owner,
        family: String? = "fam-other",
        type: String = "general",
        important: Boolean = false,
        visible: Boolean = true,
        googleFree: Boolean = false,
        deleted: Boolean = false
    ) = AvailabilityCandidate(start, end, title, isPrivate, by, family, type, important, visible, googleFree, deleted)

    private fun select(vararg cs: AvailabilityCandidate, google: Boolean = true, from: Long = 0, to: Long = 1_000) =
        AvailabilitySources.select(cs.toList(), owner, share, google, from, to)

    @Test
    fun keepsThePrivateEventsTitle() {
        assertEquals(listOf(BusyInterval(100, 200, "T")), select(c(isPrivate = true, family = null)))
    }

    @Test
    fun keepsAPrivateEventStampedWithAnotherFamilyTitled() {
        assertEquals(listOf(BusyInterval(100, 200, "T")), select(c(isPrivate = true, family = "fam-other")))
    }

    @Test
    fun keepsAnotherFamilysSharedEventTheOwnerCreatedUntitled() {
        assertEquals(listOf(BusyInterval(100, 200, null)), select(c()))
    }

    @Test
    fun keepsAnotherFamilysImportantEventUntitled() {
        assertEquals(listOf(BusyInterval(100, 200, null)), select(c(by = "x", important = true)))
    }

    @Test
    fun dropsAnotherFamilysEventTheOwnerNeitherCreatedNorMustAttend() {
        assertTrue(select(c(by = "x")).isEmpty())
    }

    @Test
    fun dropsThisFamilysSharedEvents() {
        assertTrue(select(c(family = share), c(family = null)).isEmpty())
    }

    @Test
    fun dropsSchoolHours() {
        assertTrue(select(c(type = "school"), c(type = "school", isPrivate = true)).isEmpty())
    }

    @Test
    fun dropsWaitingAndDeclined() {
        assertTrue(select(c(visible = false)).isEmpty())
    }

    @Test
    fun dropsTombstoned() {
        assertTrue(select(c(deleted = true)).isEmpty())
    }

    @Test
    fun dropsGoogleFree() {
        assertTrue(select(c(isPrivate = true, type = "google", googleFree = true)).isEmpty())
    }

    @Test
    fun dropsGoogleImportsWhenGoogleIsOff() {
        assertTrue(select(c(isPrivate = true, type = "google"), google = false).isEmpty())
        assertEquals(1, select(c(isPrivate = true, type = "google"), google = true).size)
    }

    @Test
    fun clipsOccurrencesToTheWindow() {
        val r = select(
            c(start = 50, end = 150, isPrivate = true),
            c(start = 900, end = 1_500, isPrivate = true),
            c(start = 1_000, end = 1_200, isPrivate = true),
            c(start = -10, end = 0, isPrivate = true),
            c(start = 10, end = 20, isPrivate = true),
            from = 100, to = 1_000
        )
        assertEquals(listOf(BusyInterval(100, 150, "T"), BusyInterval(900, 1_000, "T")), r)
    }
}
