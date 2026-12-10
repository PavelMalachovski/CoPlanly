package com.coparently.app.data.remote.firebase

import com.coparently.app.domain.activity.ActivityKind
import com.coparently.app.pushwording.PushWording
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Where each push lands and which channel it posts to (docs/AUDIT-2026-10-design.md D-13).
 *
 * The table is a `when` over strings, which the compiler cannot hold complete, so this does:
 * every type the app words opens a screen of its own, and every kind of news has its channel.
 */
class PushRoutingTest {

    private val serverTypes = setOf(
        PushPayload.CHAT_MESSAGE,
        PushPayload.PAIRING_ACCEPTED,
        PushPayload.PAIRING_REMOVED,
        PushPayload.PROFESSIONAL_ACCESS_REQUESTED,
        PushPayload.CALENDAR_FRIEND_ACCEPTED,
        PushPayload.COPARENT_ACCOUNT_DELETED
    )

    @Test
    fun `every worded type opens a screen, except the ones with links of their own`() {
        for (type in PushWording.PUSH_TEXT.keys) {
            if (type == PushPayload.PAIRING_ACCEPTED || type == PushPayload.PAIRING_REMOVED) {
                assertNull(PushRouting.destinationOf(type), "$type keeps its pairing link")
            } else if (type == PushPayload.COPARENT_ACCOUNT_DELETED) {
                assertNull(PushRouting.destinationOf(type), "$type opens its thread through the chat link")
            } else {
                assertNotNull(PushRouting.destinationOf(type), "$type opens a screen, not the launcher")
            }
        }
        assertNull(PushRouting.destinationOf(PushPayload.CHAT_MESSAGE), "a chat message keeps its thread link")
    }

    @Test
    fun `an ask opens where it is answered, and its outcome where it shows`() {
        assertEquals(PushDestination.HOME, PushRouting.destinationOf(PushPayload.DAY_SWAP_OFFERED))
        assertEquals(PushDestination.HOME, PushRouting.destinationOf(PushPayload.CUSTODY_PROPOSAL_PROPOSED))
        assertEquals(PushDestination.CALENDAR, PushRouting.destinationOf(PushPayload.DAY_SWAP_ACCEPTED))
        assertEquals(PushDestination.CHANGE_REQUESTS, PushRouting.destinationOf(PushPayload.CHANGE_REQUEST_CREATED))
        assertEquals(PushDestination.EXPENSES, PushRouting.destinationOf(PushPayload.SPLIT_RATIO_PROPOSED))
        assertEquals(PushDestination.CALENDAR, PushRouting.destinationOf(PushPayload.EVENT_CREATED))
        assertEquals(PushDestination.CALENDAR, PushRouting.destinationOf(PushPayload.EVENT_IMPORTANT))
        assertEquals(PushDestination.EXPENSES, PushRouting.destinationOf(PushPayload.EXPENSE_ADDED))
        assertEquals(
            PushDestination.PROFESSIONALS,
            PushRouting.destinationOf(PushPayload.PROFESSIONAL_ACCESS_REQUESTED)
        )
        assertEquals(PushDestination.FRIENDS, PushRouting.destinationOf(PushPayload.CALENDAR_FRIEND_ACCEPTED))
    }

    @Test
    fun `a chat card opens Home, a message and a sticker their thread`() {
        // November 2026: the thread draws the parents' messages and stickers only.
        for (kind in ActivityKind.entries) {
            val expected = if (kind == ActivityKind.STICKER_SENT) null else PushDestination.HOME
            assertEquals(expected, PushDestination.forChatCard(kind.name), "$kind")
        }
        assertEquals(PushDestination.HOME, PushDestination.forChatCard("FROM_THE_FUTURE"), "an unknown card")
        assertNull(PushDestination.forChatCard(null), "a plain message")
        assertNull(PushDestination.forChatCard(""), "a plain message")
    }

    @Test
    fun `a sticker opens Home, on the family channel`() {
        assertEquals(PushDestination.HOME, PushRouting.destinationOf(PushPayload.STICKER_RECEIVED))
        assertEquals(PushChannel.FAMILY, PushRouting.channelOf(PushPayload.STICKER_RECEIVED))
    }

    @Test
    fun `a last chance opens the inbox, on the schedule channel`() {
        assertEquals(PushDestination.CHANGE_REQUESTS, PushRouting.destinationOf(PushPayload.REQUEST_LAST_CHANCE))
        assertEquals(PushChannel.SCHEDULE, PushRouting.channelOf(PushPayload.REQUEST_LAST_CHANCE))
    }

    @Test
    fun `the server's two request clock pushes open the inbox, on the schedule channel`() {
        for (type in listOf(PushPayload.REQUEST_DEADLINE_PASSED, PushPayload.REQUEST_NO_ANSWER)) {
            assertEquals(PushDestination.CHANGE_REQUESTS, PushRouting.destinationOf(type), type)
            assertEquals(PushChannel.SCHEDULE, PushRouting.channelOf(type), type)
        }
    }

    @Test
    fun `the server's request reminder opens the inbox, on the schedule channel`() {
        assertEquals(PushDestination.CHANGE_REQUESTS, PushRouting.destinationOf(PushPayload.REQUEST_REMINDER))
        assertEquals(PushChannel.SCHEDULE, PushRouting.channelOf(PushPayload.REQUEST_REMINDER))
        assertTrue(PushPayload.REQUEST_REMINDER in PushWording.PUSH_TEXT, "the reminder is worded")
        assertTrue(PushPayload.REQUEST_REMINDER !in PushPayload.CLIENT_TYPES, "no client may queue it")
    }

    @Test
    fun `the trial notices open the subscription screen, on the money channel`() {
        for (type in listOf(PushPayload.TRIAL_ENDING_SOON, PushPayload.TRIAL_ENDS_TODAY)) {
            assertEquals(PushDestination.SUBSCRIPTION, PushRouting.destinationOf(type), type)
            assertEquals(PushChannel.MONEY, PushRouting.channelOf(type), type)
            assertTrue(type in PushWording.PUSH_TEXT, "$type is worded")
            assertTrue(type !in PushPayload.CLIENT_TYPES, "no client may queue $type")
        }
        assertEquals(PushDestination.SUBSCRIPTION, PushDestination.fromKey("subscription"))
    }

    @Test
    fun `the inactivity warning opens Home, on the family channel`() {
        val type = PushPayload.ACCOUNT_INACTIVE_WARNING
        assertEquals(PushDestination.HOME, PushRouting.destinationOf(type))
        assertEquals(PushChannel.FAMILY, PushRouting.channelOf(type))
        assertTrue(type in PushWording.PUSH_TEXT, "the warning is worded")
        assertTrue(type !in PushPayload.CLIENT_TYPES, "no client may queue it")
    }

    @Test
    fun `a calendar share's ask opens Home and its answer Settings, on the schedule channel`() {
        assertEquals(PushDestination.HOME, PushRouting.destinationOf(PushPayload.CALENDAR_SHARE_REQUESTED))
        assertEquals(
            PushDestination.CALENDAR_SHARING,
            PushRouting.destinationOf(PushPayload.CALENDAR_SHARE_ANSWERED)
        )
        for (type in listOf(PushPayload.CALENDAR_SHARE_REQUESTED, PushPayload.CALENDAR_SHARE_ANSWERED)) {
            assertEquals(PushChannel.SCHEDULE, PushRouting.channelOf(type), type)
            assertTrue(type in PushWording.PUSH_TEXT, "$type is worded")
            assertTrue(type in PushPayload.CLIENT_TYPES, "the asking and the answering phone queue $type")
        }
        assertEquals(PushDestination.CALENDAR_SHARING, PushDestination.fromKey("calendar_sharing"))
    }

    @Test
    fun `money, schedule and chat each have their own channel, so one can be muted alone`() {
        assertEquals(PushChannel.CHAT, PushRouting.channelOf(PushPayload.CHAT_MESSAGE))
        val familyTypes = setOf(
            PushPayload.CHILD_INFO_UPDATED,
            PushPayload.RECORDS_SHARED,
            PushPayload.STICKER_RECEIVED
        )
        for (type in PushPayload.CLIENT_TYPES) {
            val expected = when {
                type.startsWith("split_ratio_") || type == PushPayload.EXPENSE_ADDED -> PushChannel.MONEY
                type in familyTypes -> PushChannel.FAMILY
                else -> PushChannel.SCHEDULE
            }
            assertEquals(expected, PushRouting.channelOf(type), type)
        }
        for (type in serverTypes - PushPayload.CHAT_MESSAGE) {
            assertEquals(PushChannel.FAMILY, PushRouting.channelOf(type), type)
        }
    }

    @Test
    fun `a destination survives the intent, and an unknown key opens nothing`() {
        for (destination in PushDestination.entries) {
            assertEquals(destination, PushDestination.fromKey(destination.key))
        }
        assertNull(PushDestination.fromKey("settings"))
        assertNull(PushDestination.fromKey(null))
        assertTrue(PushChannel.entries.map { it.id }.none { it == PushChannel.LEGACY_ID })
    }
}
