package com.coparently.app.e2e

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.coparently.app.data.availability.AvailabilityDocument
import com.coparently.app.data.availability.AvailabilityLayer
import com.coparently.app.data.availability.CalendarShareDocument
import com.coparently.app.data.remote.firebase.PushPayload
import com.coparently.app.domain.availability.AvailabilityCodec
import com.coparently.app.domain.availability.BusyInterval
import com.coparently.app.domain.availability.CALENDAR_TITLES_CONSENT_VERSION
import com.coparently.app.domain.availability.CalendarShareId
import com.coparently.app.domain.availability.ShareMode
import com.coparently.app.domain.family.FamilyKey
import com.coparently.app.domain.model.Event
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.toKotlinLocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

/**
 * A co-parent's calendar, shared by consent (design
 * `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`, § Tests), between two
 * phones through the production `CalendarShareStore`, `AvailabilityPublisher` (reading Alice's Room
 * through her `EventRepositoryImpl`) and `AvailabilitySource`, against the real `firestore.rules`
 * and the real `unpairCoParent`.
 *
 * What it proves:
 * - **Bob asks and Alice answers**, each with its push read back from `notification_queue`
 *   addressed to the other parent: `calendar_share_requested` with no mode, then
 *   `calendar_share_answered` naming the mode (`busy`, `titles`).
 * - **Busy times carry no title.** Alice's private event reaches Bob as an interval, and the layer
 *   Bob reads has no `titles` key at all; this family's shared event, which Bob already sees, is
 *   not in it.
 * - **Titles need Alice's consent, and then reach Bob.**
 * - **A narrowing is refused to Bob at once**: with the share moved to busy times and the layer
 *   with titles still on the server (the moment before Alice's phone rewrites it), Bob's read is
 *   `PERMISSION_DENIED`; Alice's next publish makes it readable, busy times only. A narrowing
 *   through the store deletes the layer in the same transaction.
 * - **Alice's other family is busy time only when it is her own commitment**: an event she created
 *   in her family with Carol, and Carol's important event, are untitled busy time in the layer for
 *   Bob; Carol's ordinary event is not in it, though Alice's phone holds it.
 * - **Unpair ends both documents.**
 *
 * What it cannot: the layer as drawn on Bob's calendar, the header avatar, the event form's
 * warning, Google Calendar imports (no emulator writes one), and FCM's delivery of the pushes —
 * `docs/DEVICE-CHECKLIST.md` §3.51.
 */
@RunWith(AndroidJUnit4::class)
class TwoParentAvailabilityTest : TwoParentTest() {

    private val familyId get() = FamilyKey.of(alice.uid, bob.uid)
    private val shareId get() = CalendarShareId.of(familyId, alice.uid)

    @Test
    fun bobAsksAliceGrantsBusyThenTitlesAndANarrowingIsRefusedUntilRepublished() = runBlocking<Unit> {
        val physio = insertEvent(alice, "Physio", start = at(days = 2, hour = 10), isPrivate = true)
        insertEvent(alice, "Parents' evening", start = at(days = 3, hour = 18))

        EmulatorEnvironment.step("availability: Bob asks to see Alice's calendar")
        bob.calendarShareStore.request(familyId, alice.uid).getOrThrow()
        val asked = EmulatorEnvironment.awaitQueuedPush(alice.uid, PushPayload.CALENDAR_SHARE_REQUESTED)
        assertEquals(familyId, asked[PushPayload.FAMILY_ID])
        assertNull("a request names no mode", asked[PushPayload.SHARE_MODE])

        EmulatorEnvironment.step("availability: Alice grants busy times only")
        alice.calendarShareStore.answer(familyId, bob.uid, ShareMode.BUSY).getOrThrow()
        val answered = EmulatorEnvironment.awaitQueuedPush(bob.uid, PushPayload.CALENDAR_SHARE_ANSWERED)
        assertEquals(ShareMode.BUSY.wire, answered[PushPayload.SHARE_MODE])
        assertEquals(familyId, answered[PushPayload.FAMILY_ID])
        publish(ShareMode.BUSY)
        assertBobReads(listOf(physio.busy(null)), titlesKey = false)

        EmulatorEnvironment.step("availability: Alice consents to titles and widens")
        assertTrue(alice.userRepository.setCalendarTitlesConsent(CALENDAR_TITLES_CONSENT_VERSION))
        alice.calendarShareStore.changeMode(familyId, bob.uid, ShareMode.TITLES).getOrThrow()
        publish(ShareMode.TITLES)
        assertBobReads(listOf(physio.busy("Physio")), titlesKey = true)

        EmulatorEnvironment.step("availability: the share narrows before Alice's phone rewrites the layer")
        narrowShareAlone()
        assertRefused("Bob reading a layer with titles under a busy-times share") { layerAsBob() }

        EmulatorEnvironment.step("availability: Alice's phone republishes; Bob reads busy times again")
        publish(ShareMode.BUSY)
        assertBobReads(listOf(physio.busy(null)), titlesKey = false)
    }

    @Test
    fun aNarrowingFromSettingsDeletesTheLayerAndUnpairEndsBothDocuments() = runBlocking<Unit> {
        val physio = insertEvent(alice, "Physio", start = at(days = 2, hour = 10), isPrivate = true)
        grant(ShareMode.TITLES)
        val answered = EmulatorEnvironment.awaitQueuedPush(bob.uid, PushPayload.CALENDAR_SHARE_ANSWERED)
        assertEquals(ShareMode.TITLES.wire, answered[PushPayload.SHARE_MODE])
        publish(ShareMode.TITLES)
        assertBobReads(listOf(physio.busy("Physio")), titlesKey = true)

        EmulatorEnvironment.step("availability: Alice narrows; the layer goes with the share's move")
        alice.calendarShareStore.changeMode(familyId, bob.uid, ShareMode.BUSY).getOrThrow()
        assertFalse(EmulatorEnvironment.documentExists("$LAYERS/$shareId"))
        assertFalse("a missing layer read as one", layerAsBob().exists())
        publish(ShareMode.BUSY)
        assertBobReads(listOf(physio.busy(null)), titlesKey = false)

        EmulatorEnvironment.step("availability: Alice unpairs; the share and the layer end")
        alice.pairingRepository.unpair().getOrThrow()
        eventually<Boolean>("the share and the layer to be deleted") {
            val gone = !EmulatorEnvironment.documentExists("$SHARES/$shareId") &&
                !EmulatorEnvironment.documentExists("$LAYERS/$shareId")
            gone.takeIf { it }
        }
    }

    @Test
    fun alicesOtherFamilyIsUntitledBusyTimeOnlyWhenItIsHerCommitment() = runBlocking<Unit> {
        val carol = newParent("Carol")
        val invite = alice.pairingRepository.createOrReuseInviteCode().getOrThrow()
        carol.pairingRepository.redeem(invite.code).getOrThrow()
        carol.awaitPairedWith(alice.uid)
        alice.awaitFamilyWith(carol.uid)

        val physio = insertEvent(alice, "Physio", start = at(days = 2, hour = 10), isPrivate = true)
        EmulatorEnvironment.step("availability: Alice and Carol's family fills its calendar")
        assertNotNull(alice.selectedFamilySource.select(FamilyKey.of(alice.uid, carol.uid)))
        val concert = insertEvent(alice, "School concert", start = at(days = 3, hour = 14))
        val yoga = insertEvent(carol, "Carol's yoga", start = at(days = 4, hour = 16))
        val mediation = insertEvent(carol, "Mediation", start = at(days = 5, hour = 9), isImportant = true)
        alice.syncService.performFullSync()
        assertNotNull("Alice's phone never got Carol's event", alice.database.eventDao().getEventById(yoga.id))
        assertNotNull(alice.database.eventDao().getEventById(mediation.id))

        EmulatorEnvironment.step("availability: Alice shares everything with Bob")
        grant(ShareMode.TITLES)
        publish(ShareMode.TITLES)
        assertBobReads(
            listOf(physio.busy("Physio"), concert.busy(null), mediation.busy(null)),
            titlesKey = true
        )
    }

    /** Bob asks and Alice grants [mode], consenting to titles first when it needs them. */
    private suspend fun grant(mode: ShareMode) {
        bob.calendarShareStore.request(familyId, alice.uid).getOrThrow()
        if (mode == ShareMode.TITLES) {
            assertTrue(alice.userRepository.setCalendarTitlesConsent(CALENDAR_TITLES_CONSENT_VERSION))
        }
        alice.calendarShareStore.answer(familyId, bob.uid, mode).getOrThrow()
    }

    /**
     * One publish on Alice's phone, as a sync ends; the publisher logs rather than throws, so what it
     * wrote is read back around the rules (the owner may not read her own layer).
     */
    private suspend fun publish(mode: ShareMode) {
        alice.availabilityPublisher.publishAll()
        val stored = EmulatorEnvironment.documentAsAdmin("$LAYERS/$shareId")
        assertEquals("Alice's layer after publishing", mode.wire, stored?.get(AvailabilityDocument.MODE))
    }

    /**
     * Bob's read of the layer: the stored document has a `titles` key exactly when [titlesKey], it
     * decodes to [expected], and the viewer's own reader, as the calendar collects it, agrees.
     */
    private suspend fun assertBobReads(expected: List<BusyInterval>, titlesKey: Boolean) {
        val layer = layerAsBob()
        assertTrue("Bob reads no layer", layer.exists())
        assertEquals("the layer's titles key", titlesKey, layer.contains(AvailabilityDocument.TITLES))
        val busy = (layer.get(AvailabilityDocument.BUSY) as List<*>).map { (it as Number).toLong() }
        val titles = (layer.get(AvailabilityDocument.TITLES) as? List<*>)?.map { it as String }
        assertEquals(expected, AvailabilityCodec.decode(busy, titles))

        val share = checkNotNull(bob.calendarShareStore.readFromServer(familyId, alice.uid))
        val drawn = withTimeoutOrNull(EmulatorParent.WAIT_MS) {
            bob.availabilitySource.observeLayer(share)
                .filterIsInstance<AvailabilityLayer.Read>()
                .first { it.intervals == expected }
        }
        assertNotNull("Bob's AvailabilitySource never read $expected", drawn)
    }

    /** The layer as Bob's phone reads it from the server, through the rules. */
    private suspend fun layerAsBob(): DocumentSnapshot =
        bob.firestore.collection(LAYERS).document(shareId).get(Source.SERVER).await()

    /**
     * Alice's share moved from titles to busy times by the share's own write alone, as the rules
     * admit it: the state the read rule covers while her phone has not rewritten the layer yet.
     */
    private suspend fun narrowShareAlone() {
        alice.firestore.collection(SHARES).document(shareId).update(
            mapOf(
                CalendarShareDocument.MODE to ShareMode.BUSY.wire,
                CalendarShareDocument.TITLES_CONSENT_VERSION to FieldValue.delete(),
                CalendarShareDocument.DECIDED_AT to FieldValue.serverTimestamp()
            )
        ).await()
    }

    /**
     * An hour-long event on [parent]'s phone from [start], in the family on its screen, and its span
     * as the publisher states it (this phone's zone); a shared one is waited for on the server.
     */
    private suspend fun insertEvent(
        parent: EmulatorParent,
        title: String,
        start: LocalDateTime,
        isPrivate: Boolean = false,
        isImportant: Boolean = false
    ): Span {
        val end = start.plusHours(1)
        val now = LocalDateTime.now().toKotlinLocalDateTime()
        val event = Event(
            id = UUID.randomUUID().toString(),
            title = title,
            startDateTime = start.toKotlinLocalDateTime(),
            endDateTime = end.toKotlinLocalDateTime(),
            eventType = "general",
            parentOwner = parent.database.userDao().getUserById(parent.uid)?.role ?: "mom",
            createdAt = now,
            updatedAt = now,
            isPrivate = isPrivate,
            isImportant = isImportant
        )
        // An agreed event, written quietly as the school import writes one: since 9 December 2026
        // every announced shared event waits for the co-parent's answer (CLAUDE.md item 2), and a
        // waiting event reaches neither a friend, a professional, the feed nor the busy layer.
        parent.eventRepository.insertEvent(event, announce = false)
        if (!isPrivate) {
            eventually<Boolean>("event ${event.id} to reach the server") {
                EmulatorEnvironment.documentExists("events/${event.id}").takeIf { it }
            }
        }
        return Span(event.id, millisOf(start), millisOf(end))
    }

    /** [days] from today at [hour] o'clock, inside the publisher's sixty-day window. */
    private fun at(days: Long, hour: Int): LocalDateTime = LocalDate.now().plusDays(days).atTime(hour, 0)

    private fun millisOf(time: LocalDateTime): Long = time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** Polls [probe] until it answers non-null, failing after [EmulatorParent.WAIT_MS]. */
    private suspend fun <T : Any> eventually(what: String, probe: suspend () -> T?): T {
        val deadline = System.currentTimeMillis() + EmulatorParent.WAIT_MS
        while (true) {
            probe()?.let { return it }
            check(System.currentTimeMillis() < deadline) { "Timed out waiting for $what" }
            delay(POLL_MS)
        }
    }

    /** Fails unless [block] is refused by the security rules. */
    private suspend fun assertRefused(what: String, block: suspend () -> Unit) {
        val failure = runCatching { block() }.exceptionOrNull()
        assertTrue(
            "$what was not refused (got $failure)",
            failure is FirebaseFirestoreException &&
                failure.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
        )
    }

    /** An event's id and its span in epoch millis. */
    private data class Span(val id: String, val startMillis: Long, val endMillis: Long) {
        fun busy(title: String?) = BusyInterval(startMillis, endMillis, title)
    }

    private companion object {
        const val SHARES = CalendarShareDocument.COLLECTION
        const val LAYERS = AvailabilityDocument.COLLECTION
        const val POLL_MS = 250L
    }
}
