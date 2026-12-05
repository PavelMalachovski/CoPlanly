package com.coparently.app.domain.availability

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AvailabilitySourcesTest {
    private val owner = "o"
    private val share = "fam-share"

    private val base = AvailabilityCandidate(
        startMillis = 100,
        endMillis = 200,
        title = "T",
        isPrivate = false,
        createdByUid = owner,
        familyId = "fam-other",
        eventType = "general",
        isImportant = false,
        visible = true,
        googleFree = false,
        fromGoogle = false,
        deleted = false
    )

    private fun select(
        vararg cs: AvailabilityCandidate,
        google: Boolean = true,
        from: Long = 0,
        to: Long = 1_000
    ) = AvailabilitySources.select(cs.toList(), AvailabilityScope(owner, share, google, from, to))

    @Test
    fun keepsThePrivateEventsTitle() {
        assertEquals(listOf(BusyInterval(100, 200, "T")), select(base.copy(isPrivate = true, familyId = null)))
    }

    @Test
    fun keepsAPrivateEventStampedWithAnotherFamilyTitled() {
        assertEquals(listOf(BusyInterval(100, 200, "T")), select(base.copy(isPrivate = true)))
    }

    @Test
    fun keepsAnotherFamilysSharedEventTheOwnerCreatedUntitled() {
        assertEquals(listOf(BusyInterval(100, 200, null)), select(base))
    }

    @Test
    fun keepsAnotherFamilysImportantEventUntitled() {
        assertEquals(listOf(BusyInterval(100, 200, null)), select(base.copy(createdByUid = "x", isImportant = true)))
    }

    @Test
    fun dropsAnotherFamilysEventTheOwnerNeitherCreatedNorMustAttend() {
        assertTrue(select(base.copy(createdByUid = "x")).isEmpty())
    }

    @Test
    fun dropsThisFamilysSharedEvents() {
        assertTrue(select(base.copy(familyId = share), base.copy(familyId = null)).isEmpty())
    }

    @Test
    fun dropsSchoolHours() {
        assertTrue(select(base.copy(eventType = "school"), base.copy(eventType = "school", isPrivate = true)).isEmpty())
    }

    @Test
    fun dropsWaitingAndDeclined() {
        assertTrue(select(base.copy(visible = false)).isEmpty())
    }

    @Test
    fun dropsTombstoned() {
        assertTrue(select(base.copy(deleted = true)).isEmpty())
    }

    @Test
    fun dropsGoogleFree() {
        val free = base.copy(isPrivate = true, eventType = "google", fromGoogle = true, googleFree = true)
        assertTrue(select(free).isEmpty())
    }

    @Test
    fun aFreeGoogleImportNeverCountsEvenWhenShared() {
        // An import the owner marked free, later made a shared event of another family that she
        // created or that is important: still not busy.
        val shared = base.copy(isPrivate = false, eventType = "google", fromGoogle = true, googleFree = true)
        assertTrue(select(shared, shared.copy(createdByUid = "x", isImportant = true)).isEmpty())
    }

    @Test
    fun dropsGoogleImportsWhenGoogleIsOff() {
        val imported = base.copy(isPrivate = true, eventType = "google", fromGoogle = true)
        assertTrue(select(imported, google = false).isEmpty())
        assertEquals(1, select(imported, google = true).size)
    }

    @Test
    fun aSharedGoogleImportInAnotherFamilyStaysOutWhenGoogleIsOff() {
        // An import the owner made a shared event of another family: the Google flag gates it on
        // every path, not only while it is private.
        val shared = base.copy(isPrivate = false, eventType = "google", fromGoogle = true)
        assertTrue(select(shared, shared.copy(createdByUid = "x", isImportant = true), google = false).isEmpty())
    }

    @Test
    fun aSharedGoogleImportInAnotherFamilyIsBusyAndUntitledWhenGoogleIsOn() {
        val shared = base.copy(isPrivate = false, eventType = "google", fromGoogle = true)
        assertEquals(listOf(BusyInterval(100, 200, null)), select(shared, google = true))
    }

    @Test
    fun clipsOccurrencesToTheWindow() {
        val r = select(
            base.copy(startMillis = 50, endMillis = 150, isPrivate = true),
            base.copy(startMillis = 900, endMillis = 1_500, isPrivate = true),
            base.copy(startMillis = 1_000, endMillis = 1_200, isPrivate = true),
            base.copy(startMillis = -10, endMillis = 0, isPrivate = true),
            base.copy(startMillis = 10, endMillis = 20, isPrivate = true),
            from = 100,
            to = 1_000
        )
        assertEquals(listOf(BusyInterval(100, 150, "T"), BusyInterval(900, 1_000, "T")), r)
    }

    // ---- a Google import is known by its mark, not its type (M5) ---------------------------

    @Test
    fun anImportWhoseTypeWasEditedStaysOutWhenGoogleIsOff() {
        val edited = base.copy(isPrivate = true, eventType = "doctor", fromGoogle = true)
        assertTrue(select(edited, google = false).isEmpty())
    }

    @Test
    fun anImportWhoseTypeWasEditedCountsWhenGoogleIsOnAndNotFree() {
        val edited = base.copy(isPrivate = true, eventType = "doctor", fromGoogle = true)
        assertEquals(listOf(BusyInterval(100, 200, "T")), select(edited, google = true))
        assertTrue(select(edited.copy(googleFree = true), google = true).isEmpty())
    }

    @Test
    fun aSharedImportWhoseTypeWasEditedStaysOutOfAnotherFamilyWhenGoogleIsOff() {
        val shared = base.copy(isPrivate = false, eventType = "doctor", fromGoogle = true)
        assertTrue(select(shared, shared.copy(createdByUid = "x", isImportant = true), google = false).isEmpty())
        assertEquals(listOf(BusyInterval(100, 200, null)), select(shared, google = true))
    }

    @Test
    fun anEventTypedGoogleButNotMarkedIsNotTakenForAnImportHere() {
        // The type fallback for rows imported before the mark is the publisher's (candidateOf);
        // the rule reads the mark alone.
        val typed = base.copy(isPrivate = true, eventType = "google", fromGoogle = false)
        assertEquals(1, select(typed, google = false).size)
    }
}
