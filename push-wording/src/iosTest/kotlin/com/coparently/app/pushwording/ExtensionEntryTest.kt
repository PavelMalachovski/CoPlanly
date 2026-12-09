package com.coparently.app.pushwording

import platform.Foundation.NSBundle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The notification extension's entry ([wordPush], here over the generated strings' bundle,
 * `PushStringsLocation`): it words a push for the account the app shared, in the language the app
 * shared, and nothing else — a null the extension answers by delivering the server's neutral
 * fallback (design §2 decision 4).
 */
class ExtensionEntryTest {

    private val bundle: NSBundle =
        requireNotNull(NSBundle.bundleWithPath(PushStringsLocation.DIR)) {
            "no strings at ${PushStringsLocation.DIR}"
        }

    private val expense = mapOf(
        "type" to "expense_added",
        "targetUserId" to READER,
        "familyId" to "a__b",
        "actorName" to "Bob",
        "subject" to "Lebensmittel",
        "amount" to "12.50",
        "currency" to "EUR",
    )

    @Test
    fun anExpenseIsWordedInTheSharedLanguage() {
        val text = assertNotNull(wordPushFrom(bundle, expense, READER, "de"))
        assertEquals("Neue Ausgabe", text.title)
        assertTrue(text.body.startsWith("Bob hat Lebensmittel hinzugefügt: "), text.body)
        assertTrue("12,50" in text.body, text.body)
    }

    @Test
    fun aPushForAnotherUidIsNotWorded() {
        assertNull(wordPushFrom(bundle, expense, "someone-else", "de"))
    }

    @Test
    fun aPushAddressedToNobodyIsNotWorded() {
        assertNull(wordPushFrom(bundle, expense - "targetUserId", READER, "de"))
    }

    @Test
    fun anUnknownTypeIsNotWorded() {
        assertNull(wordPushFrom(bundle, expense + ("type" to "a_type_from_a_newer_build"), READER, "de"))
        assertNull(wordPushFrom(bundle, expense - "type", READER, "de"))
    }

    @Test
    fun aBlankSharedUidIsNotWorded() {
        assertNull(wordPushFrom(bundle, expense + ("targetUserId" to ""), "", "de"))
        assertNull(wordPushFrom(bundle, expense, " ", "de"))
        assertNull(wordPushFrom(bundle, expense, null, "de"))
    }

    @Test
    fun noSharedLanguageReadsEnglish() {
        val text = assertNotNull(wordPushFrom(bundle, expense + ("subject" to "Groceries"), READER, null))
        assertEquals("New expense", text.title)
        assertTrue(text.body.startsWith("Bob added Groceries: "), text.body)
    }

    @Test
    fun aChatMessageIsRelayedForTheSharedUid() {
        val message = mapOf(
            "type" to "chat_message",
            "targetUserId" to READER,
            "actorName" to "Bob",
            "preview" to "See you at five",
        )
        assertEquals(PushText("Bob", "See you at five"), wordPushFrom(bundle, message, READER, "en"))
    }

    @Test
    fun aCalendarSharePushIsNotWordedWhenTheBuildHasNoCalendarSharing() {
        for (push in calendarSharePushes) {
            assertNull(wordPushFrom(bundle, push, READER, "en", calendarSharing = false), push["type"])
        }
    }

    @Test
    fun aCalendarSharePushIsWordedWhenTheBuildHasCalendarSharing() {
        val (request, answer) = calendarSharePushes
        assertEquals(
            PushText("Calendar request", "Bob asks to see your calendar"),
            wordPushFrom(bundle, request, READER, "en", calendarSharing = true)
        )
        assertNotNull(wordPushFrom(bundle, answer, READER, "en", calendarSharing = true))
    }

    @Test
    fun aBuildWithoutCalendarSharingStillWordsEveryOtherPush() {
        assertNotNull(wordPushFrom(bundle, expense, READER, "de", calendarSharing = false))
    }

    @Test
    fun theBundleFlagReadsAPlistBooleanOrASubstitutedYes() {
        assertTrue(flagFrom(true))
        assertTrue(flagFrom("YES"))
        assertTrue(flagFrom(" true "))
        assertFalse(flagFrom("NO"))
        assertFalse(flagFrom(""))
        assertFalse(flagFrom("$(COPLANLY_CALENDAR_SHARING)"))
        assertFalse(flagFrom(null))
    }

    private val calendarSharePushes = listOf(
        mapOf(
            "type" to "calendar_share_requested",
            "targetUserId" to READER,
            "familyId" to "a__b",
            "actorName" to "Bob",
        ),
        mapOf(
            "type" to "calendar_share_answered",
            "targetUserId" to READER,
            "familyId" to "a__b",
            "actorName" to "Bob",
            "shareMode" to "busy",
        ),
    )

    private companion object {
        const val READER = "uid-alice"
    }
}
