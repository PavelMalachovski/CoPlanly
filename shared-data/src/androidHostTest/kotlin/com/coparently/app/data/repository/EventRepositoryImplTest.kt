package com.coparently.app.data.repository

import com.coparently.app.data.availability.AvailabilityRefresh
import com.coparently.app.data.local.dao.EventDao
import com.coparently.app.data.local.dao.UserDao
import com.coparently.app.data.local.entity.EventEntity
import com.coparently.app.data.local.entity.UserEntity
import com.coparently.app.data.remote.firebase.FirestoreEventDataSource
import com.coparently.app.data.remote.firebase.PushPayload
import com.coparently.app.data.remote.firebase.PushQueue
import com.coparently.app.data.remote.firebase.SignedInUser
import com.coparently.app.data.versions.EventVersionRecorder
import com.coparently.app.domain.activity.ActivityAnnouncer
import com.coparently.app.domain.events.EventAcceptance
import com.coparently.app.domain.events.EventTimestamp
import com.coparently.app.domain.family.FamilyKey
import com.coparently.app.domain.model.Event
import com.coparently.app.domain.versions.EventVersionKind
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.toKotlinLocalDateTime
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.util.TimeZone
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit tests for [EventRepositoryImpl], focused on the entity<->domain mappers.
 *
 * Guards the 2026-07 review §2.1 data-loss regression: the mappers must round-trip
 * [Event.sharedWith], [Event.permissions] and [Event.lastModifiedBy] through Room,
 * otherwise editing an event silently drops its sharing.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EventRepositoryImplTest {

    private lateinit var eventDao: EventDao
    private lateinit var userDao: UserDao
    private lateinit var firebaseAuthService: SignedInUser
    private lateinit var firestoreEventDataSource: FirestoreEventDataSource
    private lateinit var activityAnnouncer: ActivityAnnouncer
    private lateinit var eventVersionRecorder: EventVersionRecorder
    private lateinit var fcmService: PushQueue
    private lateinit var repository: EventRepositoryImpl

    private val now = LocalDateTime.of(2026, 7, 23, 10, 0)

    @Before
    fun setup() {
        eventDao = mockk(relaxed = true)
        userDao = mockk(relaxed = true)
        firestoreEventDataSource = mockk(relaxed = true)
        firebaseAuthService = mockk()
        // No signed-in user -> insert/update stay local, so the Firestore path doesn't
        // interfere with what we assert about the persisted entity.
        every { firebaseAuthService.getCurrentUid() } returns null
        // Every remote write lands unless a test says otherwise: the repository now reads each
        // `Result`, and a relaxed mock's answer for one is not something to depend on.
        coEvery { firestoreEventDataSource.insertEvent(any(), any()) } returns Result.success(Unit)
        coEvery { firestoreEventDataSource.updateEvent(any(), any()) } returns Result.success(Unit)
        coEvery { firestoreEventDataSource.deleteEvent(any()) } returns Result.success(Unit)
        coEvery { firestoreEventDataSource.tombstoneEvent(any(), any(), any()) } returns Result.success(Unit)
        activityAnnouncer = mockk(relaxed = true)
        eventVersionRecorder = mockk(relaxed = true)
        fcmService = mockk(relaxed = true)
        repository = EventRepositoryImpl(
            eventDao,
            userDao,
            firebaseAuthService,
            firestoreEventDataSource,
            activityAnnouncer,
            eventVersionRecorder,
            fcmService
        )
    }

    @Test
    fun `getEventById maps sharedWith, permissions and lastModifiedBy back to domain`() = runTest {
        val entity = baseEntity().copy(
            sharedWithJson = jsonOf(listOf("uidA", "uidB")),
            permissions = "read_only",
            lastModifiedBy = "uidX"
        )
        coEvery { eventDao.getEventById("e1") } returns entity

        val event = repository.getEventById("e1")

        assertEquals(listOf("uidA", "uidB"), event?.sharedWith)
        assertEquals("read_only", event?.permissions)
        assertEquals("uidX", event?.lastModifiedBy)
    }

    @Test
    fun `insertEvent persists sharedWith, permissions and lastModifiedBy`() = runTest {
        val event = baseDomain().copy(
            sharedWith = listOf("uidA", "uidB"),
            permissions = "read_only",
            lastModifiedBy = "uidX"
        )
        val captured = slot<EventEntity>()
        coEvery { eventDao.insertEvent(capture(captured)) } returns Unit

        repository.insertEvent(event)

        coVerify { eventDao.insertEvent(any()) }
        val stored = captured.captured
        assertEquals(listOf("uidA", "uidB"), stringsIn(stored.sharedWithJson))
        assertEquals("read_only", stored.permissions)
        assertEquals("uidX", stored.lastModifiedBy)
    }

    @Test
    fun `insertEvent shares the remote document with both parents`() = runTest {
        signIn(uid = "uidA", partnerId = "uidB")
        val captured = slot<Map<String, Any?>>()
        coEvery { firestoreEventDataSource.insertEvent(any(), capture(captured)) } returns Result.success(Unit)

        repository.insertEvent(baseDomain())

        assertEquals(listOf("uidA", "uidB"), captured.captured["sharedWith"])
    }

    @Test
    fun `insertEvent shares only with the creator when unpaired`() = runTest {
        signIn(uid = "uidA", partnerId = null)
        val captured = slot<Map<String, Any?>>()
        coEvery { firestoreEventDataSource.insertEvent(any(), capture(captured)) } returns Result.success(Unit)

        repository.insertEvent(baseDomain())

        assertEquals(listOf("uidA"), captured.captured["sharedWith"])
    }

    @Test
    fun `updateEvent by the co-parent keeps the creator in sharedWith`() = runTest {
        // uidB (the co-parent) edits an event uidA created: the audience must be widened,
        // never recomputed from the editor alone, or the creator loses sight of their own event.
        signIn(uid = "uidB", partnerId = "uidA")
        val captured = slot<Map<String, Any?>>()
        coEvery { firestoreEventDataSource.updateEvent(any(), capture(captured)) } returns Result.success(Unit)

        repository.updateEvent(
            baseDomain().copy(createdByFirebaseUid = "uidA", sharedWith = listOf("uidA"), syncedToFirestore = true)
        )

        assertEquals(listOf("uidA", "uidB"), captured.captured["sharedWith"])
        assertEquals("uidA", captured.captured["createdByFirebaseUid"])
    }

    @Test
    fun `updateEvent drops an ex-partner the unpair sweep already revoked`() = runTest {
        // `unpairCoParent` narrowed the remote document, but the sweep never touches Room,
        // so the local copy still lists uidB. Under the old widen-only rule this edit
        // uploaded uidB straight back — the creator's own write is allowed by the events
        // update rule, and the ex-partner's array-contains down-sync then picked the event
        // back up, indefinitely. The audience must come from live pairing state instead.
        signIn(uid = "uidA", partnerId = null)
        val captured = slot<Map<String, Any?>>()
        coEvery { firestoreEventDataSource.updateEvent(any(), capture(captured)) } returns Result.success(Unit)

        repository.updateEvent(
            baseDomain().copy(
                createdByFirebaseUid = "uidA",
                sharedWith = listOf("uidA", "uidB"),
                syncedToFirestore = true
            )
        )

        assertEquals(listOf("uidA"), captured.captured["sharedWith"])
    }

    @Test
    fun `updateEvent of the current family drops a stale uid and names the current co-parent`() = runTest {
        // A stored audience still naming somebody else is intersected away, and the event's own
        // family's co-parent is let in. An event of the uidB family itself would go to nobody new:
        // it is that family's history (see the ended-family test below).
        signIn(uid = "uidA", partnerId = "uidC")
        val captured = slot<Map<String, Any?>>()
        coEvery { firestoreEventDataSource.updateEvent(any(), capture(captured)) } returns Result.success(Unit)

        repository.updateEvent(
            baseDomain().copy(
                createdByFirebaseUid = "uidA",
                sharedWith = listOf("uidA", "uidB"),
                familyId = FamilyKey.of("uidA", "uidC"),
                syncedToFirestore = true
            )
        )

        assertEquals(listOf("uidA", "uidC"), captured.captured["sharedWith"])
    }

    @Test
    fun `updateEvent converges the Room copy on the uploaded audience`() = runTest {
        // Otherwise the stale audience survives locally until the next down-sync, which is
        // exactly the window the server-side sweep cannot reach.
        signIn(uid = "uidA", partnerId = null)
        coEvery { firestoreEventDataSource.updateEvent(any(), any()) } returns Result.success(Unit)
        val stored = mutableListOf<EventEntity>()
        coEvery { eventDao.updateEvent(capture(stored)) } returns Unit

        repository.updateEvent(
            baseDomain().copy(
                createdByFirebaseUid = "uidA",
                sharedWith = listOf("uidA", "uidB"),
                syncedToFirestore = true
            )
        )

        val persisted = stringsIn(stored.last().sharedWithJson)
        assertEquals(listOf("uidA"), persisted)
        assertTrue(stored.last().syncedToFirestore, "a landed update is marked synced")
    }

    @Test
    fun `a create whose upload fails stays queued for the sync`() = runTest {
        // Marking it synced regardless took the event out of `getUnsyncedEvents()` for good: the
        // co-parent never received it and nothing retried it.
        signIn(uid = "uidA", partnerId = "uidB")
        coEvery { firestoreEventDataSource.insertEvent(any(), any()) } returns
            Result.failure(IllegalStateException("offline"))
        val stored = mutableListOf<EventEntity>()
        coEvery { eventDao.updateEvent(capture(stored)) } returns Unit

        repository.insertEvent(baseDomain())

        assertTrue(stored.none { it.syncedToFirestore }, "nothing may claim the create landed")
    }

    @Test
    fun `a create whose upload lands is marked synced`() = runTest {
        signIn(uid = "uidA", partnerId = "uidB")
        val stored = mutableListOf<EventEntity>()
        coEvery { eventDao.updateEvent(capture(stored)) } returns Unit

        repository.insertEvent(baseDomain())

        assertTrue(stored.last().syncedToFirestore)
    }

    @Test
    fun `an edit whose upload fails is left queued, not marked synced`() = runTest {
        signIn(uid = "uidA", partnerId = "uidB")
        coEvery { firestoreEventDataSource.updateEvent(any(), any()) } returns
            Result.failure(IllegalStateException("denied"))
        val stored = mutableListOf<EventEntity>()
        coEvery { eventDao.updateEvent(capture(stored)) } returns Unit

        repository.updateEvent(
            baseDomain().copy(
                createdByFirebaseUid = "uidA",
                sharedWith = listOf("uidA", "uidB"),
                syncedToFirestore = true
            )
        )

        assertTrue(stored.isNotEmpty())
        assertTrue(stored.none { it.syncedToFirestore }, "the edit stays in the outbox")
    }

    @Test
    fun `an event turned private is only called unshared once its remote copy is removed`() = runTest {
        signIn(uid = "uidA", partnerId = "uidB")
        coEvery { firestoreEventDataSource.deleteEvent(any()) } returns
            Result.failure(IllegalStateException("offline"))
        val stored = mutableListOf<EventEntity>()
        coEvery { eventDao.updateEvent(capture(stored)) } returns Unit

        repository.updateEvent(
            baseDomain().copy(createdByFirebaseUid = "uidA", isPrivate = true, syncedToFirestore = true)
        )

        coVerify(exactly = 1) { firestoreEventDataSource.deleteEvent("e1") }
        // Still flagged: the document survives, and `SyncService` retries the removal when it
        // meets it rather than taking the row for a local-only one.
        assertTrue(stored.all { it.syncedToFirestore })
        coVerify(exactly = 0) { firestoreEventDataSource.updateEvent(any(), any()) }
    }

    @Test
    fun `an event turned private whose remote copy is removed is marked local-only`() = runTest {
        signIn(uid = "uidA", partnerId = "uidB")
        val stored = mutableListOf<EventEntity>()
        coEvery { eventDao.updateEvent(capture(stored)) } returns Unit

        repository.updateEvent(
            baseDomain().copy(createdByFirebaseUid = "uidA", isPrivate = true, syncedToFirestore = true)
        )

        assertEquals(false, stored.last().syncedToFirestore)
    }

    @Test
    fun `private events are never pushed to Firestore`() = runTest {
        signIn(uid = "uidA", partnerId = "uidB")

        repository.insertEvent(baseDomain().copy(isPrivate = true))

        coVerify(exactly = 0) { firestoreEventDataSource.insertEvent(any(), any()) }
    }

    @Test
    fun `a create records its revision as the very document it uploads`() = runTest {
        signIn(uid = "uidA", partnerId = "uidB")
        val uploaded = slot<Map<String, Any?>>()
        coEvery { firestoreEventDataSource.insertEvent(any(), capture(uploaded)) } returns Result.success(Unit)
        val recorded = slot<Map<String, Any?>>()

        repository.insertEvent(baseDomain())

        coVerify {
            eventVersionRecorder.record(
                eventId = "e1",
                kind = EventVersionKind.CREATED,
                editorUid = "uidA",
                isPrivate = false,
                audience = listOf("uidA", "uidB"),
                familyId = any(),
                snapshot = capture(recorded),
                deviceTimeMillis = any()
            )
        }
        // Not a second mapping of the event: the revision is what was written.
        assertEquals(uploaded.captured, recorded.captured)
    }

    @Test
    fun `an edit by the co-parent records a revision under the editor's uid`() = runTest {
        signIn(uid = "uidB", partnerId = "uidA")
        coEvery { firestoreEventDataSource.updateEvent(any(), any()) } returns Result.success(Unit)

        repository.updateEvent(
            baseDomain().copy(createdByFirebaseUid = "uidA", sharedWith = listOf("uidA"), syncedToFirestore = true)
        )

        coVerify {
            eventVersionRecorder.record(
                eventId = "e1",
                kind = EventVersionKind.UPDATED,
                editorUid = "uidB",
                isPrivate = false,
                audience = listOf("uidA", "uidB"),
                familyId = any(),
                snapshot = any(),
                deviceTimeMillis = any()
            )
        }
    }

    @Test
    fun `a delete records a revision carrying the event and its tombstone`() = runTest {
        signIn(uid = "uidA", partnerId = "uidB")
        coEvery { firestoreEventDataSource.tombstoneEvent(any(), any(), any()) } returns Result.success(Unit)
        val recorded = slot<Map<String, Any?>>()

        repository.deleteEvent(baseDomain().copy(createdByFirebaseUid = "uidA", title = "Dentist"))

        coVerify {
            eventVersionRecorder.record(
                eventId = "e1",
                kind = EventVersionKind.DELETED,
                editorUid = "uidA",
                isPrivate = false,
                audience = any(),
                familyId = any(),
                snapshot = capture(recorded),
                deviceTimeMillis = any()
            )
        }
        // What was deleted, not merely that something was.
        assertEquals("Dentist", recorded.captured["title"])
        assertEquals("uidA", recorded.captured["deletedBy"])
        assertTrue((recorded.captured["deletedAtMillis"] as Long) > 0L)
    }

    @Test
    fun `a private event never records a revision, on any path`() = runTest {
        signIn(uid = "uidA", partnerId = "uidB")
        val private = baseDomain().copy(isPrivate = true, createdByFirebaseUid = "uidA")

        repository.insertEvent(private)
        repository.updateEvent(private)
        repository.deleteEvent(private)

        coVerify(exactly = 0) {
            eventVersionRecorder.record(any(), any(), any(), any(), any(), any(), any(), any())
        }
    }

    @Test
    fun `a private event created while unpaired is still stamped with its creator's uid`() = runTest {
        // Private events are never synced (see the test above), so the Firestore-sync branch
        // that used to be the only place `createdByFirebaseUid` was set never runs for them.
        // Without a stamp at insert time this field stays null forever, and
        // ParentSlotMigrator's `WHERE createdByFirebaseUid = :myUid` scoping clause can never
        // find the row to re-stamp once pairing moves this device to a different slot.
        signIn(uid = "uidA", partnerId = null)
        val captured = slot<EventEntity>()
        coEvery { eventDao.insertEvent(capture(captured)) } returns Unit

        repository.insertEvent(baseDomain().copy(isPrivate = true))

        assertEquals("uidA", captured.captured.createdByFirebaseUid)
    }

    @Test
    fun `insertEvent stamps createdByFirebaseUid even when the Firestore write is skipped for other reasons`() =
        runTest {
            // Same hazard as the private-event case above, but for an event that is eligible
            // to sync and simply has not yet (offline, or a prior sync attempt failed): the
            // Firestore branch is what used to do the stamping, and it does not run here either.
            signIn(uid = "uidA", partnerId = null)
            val captured = slot<EventEntity>()
            coEvery { eventDao.insertEvent(capture(captured)) } returns Unit

            repository.insertEvent(baseDomain().copy(syncedToFirestore = true))

            assertEquals("uidA", captured.captured.createdByFirebaseUid)
        }

    @Test
    fun `insertEvent never overwrites an already-stamped creator uid`() = runTest {
        signIn(uid = "uidA", partnerId = null)
        val captured = slot<EventEntity>()
        coEvery { eventDao.insertEvent(capture(captured)) } returns Unit

        repository.insertEvent(baseDomain().copy(createdByFirebaseUid = "someone-else"))

        assertEquals("someone-else", captured.captured.createdByFirebaseUid)
    }

    @Test
    fun `getEventById tolerates blank sharedWith json`() = runTest {
        coEvery { eventDao.getEventById("e1") } returns baseEntity().copy(sharedWithJson = "")

        val event = repository.getEventById("e1")

        assertEquals(emptyList(), event?.sharedWith)
    }

    /** Puts [uid] in the auth service and gives their Room row [partnerId]. */
    @Test
    fun `a bulk import creates, edits and deletes without a card in the chat`() = runTest {
        signIn(uid = "uidA", partnerId = "uidB")
        coEvery { firestoreEventDataSource.insertEvent(any(), any()) } returns Result.success(Unit)
        coEvery { firestoreEventDataSource.updateEvent(any(), any()) } returns Result.success(Unit)
        coEvery { firestoreEventDataSource.tombstoneEvent(any(), any(), any()) } returns Result.success(Unit)
        val event = baseDomain().copy(createdByFirebaseUid = "uidA")

        repository.insertEvent(event, announce = false)
        repository.updateEvent(event, announce = false)
        repository.deleteEvent(event, announce = false)

        coVerify(exactly = 0) { activityAnnouncer.announce(any(), any(), any(), any()) }
        // The revisions are still recorded: silence is about the chat, not the record.
        coVerify(exactly = 3) {
            eventVersionRecorder.record(any(), any(), any(), any(), any(), any(), any(), any())
        }

        repository.insertEvent(event)
        coVerify(exactly = 1) { activityAnnouncer.announce(any(), any(), any(), any()) }
    }

    @Test
    fun `an event of a family not on screen is shared with that family's co-parent`() = runTest {
        // The device shows the family with B; the event belongs to the family with C (MON-8).
        signIn(uid = "uidA", partnerId = "uidB")
        coEvery { userDao.getUserById("uidA") } returns UserEntity(
            id = "uidA",
            email = "uidA@example.com",
            name = "uidA",
            role = "mom",
            colorCode = "#FF4081",
            partnerId = "uidB",
            partnerIdsJson = jsonOf(listOf("uidB", "uidC"))
        )
        val uploaded = slot<Map<String, Any?>>()
        coEvery { firestoreEventDataSource.insertEvent(any(), capture(uploaded)) } returns Result.success(Unit)

        repository.insertEvent(baseDomain().copy(familyId = FamilyKey.of("uidA", "uidC")), announce = false)

        assertEquals(listOf("uidA", "uidC"), uploaded.captured["sharedWith"])
        assertEquals(FamilyKey.of("uidA", "uidC"), uploaded.captured["familyId"])
    }

    @Test
    fun `an event's card and audience follow its own family, and an ended family's reach nobody`() = runTest {
        // Alice shows the family with Bob and is also in the family with Carol; the family with
        // Dan has ended. The October 2026 audit found both following the family on screen.
        signIn(uid = "uidA", partnerId = "uidB")
        coEvery { userDao.getUserById("uidA") } returns UserEntity(
            id = "uidA",
            email = "uidA@example.com",
            name = "uidA",
            role = "mom",
            colorCode = "#FF4081",
            partnerId = "uidB",
            partnerIdsJson = jsonOf(listOf("uidB", "uidC"))
        )
        val uploads = mutableMapOf<String, Map<String, Any?>>()
        coEvery { firestoreEventDataSource.insertEvent(any(), any()) } answers {
            uploads[firstArg<String>()] = secondArg<Map<String, Any?>>()
            Result.success(Unit)
        }

        repository.insertEvent(
            baseDomain().copy(
                id = "carol-event",
                createdByFirebaseUid = "uidA",
                familyId = FamilyKey.of("uidA", "uidC")
            )
        )
        repository.insertEvent(
            baseDomain().copy(
                id = "dan-event",
                createdByFirebaseUid = "uidA",
                familyId = FamilyKey.of("uidA", "uidD")
            )
        )

        assertEquals(listOf("uidA", "uidC"), uploads.getValue("carol-event")["sharedWith"])
        assertEquals(listOf("uidA"), uploads.getValue("dan-event")["sharedWith"])
        coVerify { activityAnnouncer.announce(match { it.entityId == "carol-event" }, any(), false, "uidC") }
        coVerify { activityAnnouncer.announce(match { it.entityId == "dan-event" }, any(), true, null) }
    }

    @Test
    fun `an important event on the co-parent's day lands at once and tells them they are expected`() = runTest {
        // 21 October 2026, Zuzana's test: "important" is not a question for the co-parent.
        signIn(uid = "uidA", partnerId = "uidB")
        val stored = slot<EventEntity>()
        coEvery { eventDao.insertEvent(capture(stored)) } returns Unit
        val push = slot<Map<String, String>>()
        coEvery { fcmService.queueNotificationForUser("uidB", capture(push)) } returns Result.success(Unit)

        repository.insertEvent(baseDomain().copy(parentOwner = "dad", isImportant = true, title = "Parents' evening"))

        assertEquals(EventAcceptance.NOT_REQUIRED.name, stored.captured.acceptance)
        assertEquals(PushPayload.EVENT_IMPORTANT, push.captured[PushPayload.TYPE])
        assertEquals("Parents' evening", push.captured[PushPayload.SUBJECT])
        assertEquals("e1", push.captured[PushPayload.EVENT_ID])
        assertEquals("uidA", push.captured[PushPayload.ACTOR])
    }

    @Test
    fun `an ordinary event on the co-parent's day still waits, and pushes nothing of its own`() = runTest {
        signIn(uid = "uidA", partnerId = "uidB")
        val stored = slot<EventEntity>()
        coEvery { eventDao.insertEvent(capture(stored)) } returns Unit

        repository.insertEvent(baseDomain().copy(parentOwner = "dad"))

        assertEquals(EventAcceptance.PENDING.name, stored.captured.acceptance)
        coVerify(exactly = 0) { fcmService.queueNotificationForUser(any(), any()) }
    }

    @Test
    fun `an important event nobody else can see pushes nobody`() = runTest {
        signIn(uid = "uidA", partnerId = null)

        repository.insertEvent(baseDomain().copy(isImportant = true))
        repository.insertEvent(baseDomain().copy(id = "e2", isImportant = true, isPrivate = true))

        coVerify(exactly = 0) { fcmService.queueNotificationForUser(any(), any()) }
    }

    /** [values] as the JSON array Room's list columns hold; kotlinx's, not the production codec. */
    private fun jsonOf(values: List<String>): String = Json.encodeToString(ListSerializer(String.serializer()), values)

    /** The strings of a stored JSON array, read by kotlinx rather than the production codec. */
    private fun stringsIn(json: String?): List<String> =
        Json.decodeFromString(ListSerializer(String.serializer()), checkNotNull(json))

    private fun signIn(uid: String, partnerId: String?) {
        every { firebaseAuthService.getCurrentUid() } returns uid
        coEvery { userDao.getUserById(uid) } returns UserEntity(
            id = uid,
            email = "$uid@example.com",
            name = uid,
            role = "mom",
            colorCode = "#FF4081",
            partnerId = partnerId
        )
    }

    @Test
    fun `a range query hides an event still waiting on the co-parent`() = runTest {
        every { eventDao.getSingleEventsByDateRange(any(), any()) } returns flowOf(
            listOf(
                baseEntity().copy(id = "ordinary"),
                baseEntity().copy(id = "pending", acceptance = "PENDING"),
                baseEntity().copy(id = "declined", acceptance = "DECLINED"),
                baseEntity().copy(id = "accepted", acceptance = "ACCEPTED")
            )
        )
        every { eventDao.getRecurringEventsStartedBefore(any()) } returns flowOf(emptyList())

        val events = repository.getEventsByDateRange(
            now.minusDays(1).toKotlinLocalDateTime(),
            now.plusDays(1).toKotlinLocalDateTime()
        ).first()

        // This is the one query the month grid, the week view and the day view all read from, so
        // one filter here is what keeps three views from disagreeing about the same event.
        assertEquals(listOf("ordinary", "accepted"), events.map { it.id })
    }

    @Test
    fun `a recurring series waiting on the co-parent produces no occurrences at all`() = runTest {
        // Filtered before expansion, not after: occurrences share their master's id and carry
        // nothing of their own, so there is no per-occurrence status to filter on later.
        every { eventDao.getSingleEventsByDateRange(any(), any()) } returns flowOf(emptyList())
        every { eventDao.getRecurringEventsStartedBefore(any()) } returns flowOf(
            listOf(
                baseEntity().copy(
                    id = "weekly",
                    isRecurring = true,
                    recurrencePattern = "weekly",
                    acceptance = "PENDING"
                )
            )
        )

        val events = repository.getEventsByDateRange(
            now.minusDays(1).toKotlinLocalDateTime(),
            now.plusDays(30).toKotlinLocalDateTime()
        ).first()

        assertEquals(emptyList(), events)
    }

    @Test
    fun `a single day query applies the same rule as the range query`() = runTest {
        every { eventDao.getEventsByDate(any()) } returns flowOf(
            listOf(
                baseEntity().copy(id = "ordinary"),
                baseEntity().copy(id = "pending", acceptance = "PENDING")
            )
        )

        val events = repository.getEventsByDate(now.toKotlinLocalDateTime()).first()

        assertEquals(listOf("ordinary"), events.map { it.id })
    }

    @Test
    fun `the calendar share's range keeps every event Room holds and expands a waiting series`() = runTest {
        // AvailabilitySources decides what counts, so this range filters nothing: not the family on
        // screen, not a waiting or declined answer. Room's own query already leaves tombstones out.
        every { eventDao.getSingleEventsByDateRange(any(), any()) } returns flowOf(
            listOf(
                baseEntity().copy(id = "ordinary", familyId = "uidA__uidB"),
                baseEntity().copy(id = "otherFamily", familyId = "uidA__uidC"),
                baseEntity().copy(id = "pending", acceptance = "PENDING"),
                baseEntity().copy(id = "declined", acceptance = "DECLINED")
            )
        )
        every { eventDao.getRecurringEventsStartedBefore(any()) } returns flowOf(
            listOf(
                baseEntity().copy(
                    id = "weekly",
                    isRecurring = true,
                    recurrencePattern = "weekly",
                    acceptance = "PENDING"
                )
            )
        )

        val events = repository.getEventsByDateRangeInEveryFamily(
            now.minusDays(1).toKotlinLocalDateTime(),
            now.plusDays(15).toKotlinLocalDateTime()
        ).first()

        assertEquals(
            setOf("ordinary", "otherFamily", "pending", "declined", "weekly"),
            events.map { it.id }.toSet()
        )
        assertTrue(events.count { it.id == "weekly" } >= 2)
    }

    @Test
    fun `every write asks for the calendar share to be published again`() = runTest {
        var refreshes = 0
        val repository = EventRepositoryImpl(
            eventDao,
            userDao,
            firebaseAuthService,
            firestoreEventDataSource,
            activityAnnouncer,
            eventVersionRecorder,
            fcmService,
            availabilityRefresh = AvailabilityRefresh { refreshes++ }
        )
        val private = baseDomain().copy(isPrivate = true)

        repository.insertEvent(private)
        repository.updateEvent(private.copy(title = "Dentist"))
        repository.deleteEvent(private)

        assertEquals(3, refreshes)
    }

    @Test
    fun `a refresh that throws never fails the save`() = runTest {
        val repository = EventRepositoryImpl(
            eventDao,
            userDao,
            firebaseAuthService,
            firestoreEventDataSource,
            activityAnnouncer,
            eventVersionRecorder,
            fcmService,
            availabilityRefresh = AvailabilityRefresh { error("no scope") }
        )

        repository.insertEvent(baseDomain().copy(isPrivate = true))

        coVerify { eventDao.insertEvent(any()) }
    }

    @Test
    fun `the mappers round-trip acceptance through Room`() = runTest {
        val entity = baseEntity().copy(
            acceptance = "ACCEPTED",
            acceptedBy = "uid-dad",
            acceptedAt = now.toKotlinLocalDateTime()
        )
        coEvery { eventDao.getEventById("e1") } returns entity

        val event = repository.getEventById("e1")

        assertEquals(EventAcceptance.ACCEPTED, event?.acceptance)
        assertEquals("uid-dad", event?.acceptedBy)
        assertEquals(now.toKotlinLocalDateTime(), event?.acceptedAt)
    }

    @Test
    fun `an unrecognised status from a newer build reads as not required, rather than throwing`() =
        runTest {
            // The safe direction: the worst case is an event that shows when a newer build would
            // have hidden it, against a crash on the path that draws the grid.
            coEvery { eventDao.getEventById("e1") } returns baseEntity().copy(acceptance = "SOMEDAY")

            assertEquals(EventAcceptance.NOT_REQUIRED, repository.getEventById("e1")?.acceptance)
        }

    @Test
    fun `the mappers round-trip the important flag through Room`() = runTest {
        coEvery { eventDao.getEventById("e1") } returns baseEntity().copy(isImportant = true)

        assertEquals(true, repository.getEventById("e1")?.isImportant)
    }

    @Test
    fun `the important flag reaches the Firestore document`() = runTest {
        // The flag lives at four map sites and missing one is silent — a field written by
        // `toFirestoreMap` but absent from `SyncService`'s own maps is deleted on the next
        // sync, which is exactly the defect package B1 shipped.
        signIn(uid = "uidA", partnerId = "uidB")
        val captured = slot<Map<String, Any?>>()
        coEvery { firestoreEventDataSource.insertEvent(any(), capture(captured)) } returns Result.success(Unit)

        repository.insertEvent(baseDomain().copy(isImportant = true))

        assertEquals(true, captured.captured["isImportant"])
    }

    @Test
    fun `an ordinary event is written unmarked, not omitted`() = runTest {
        // Written as `false` rather than left out: a reader that treats an absent key as false
        // and one that treats it as unknown would disagree, and only one of them is this app.
        signIn(uid = "uidA", partnerId = "uidB")
        val captured = slot<Map<String, Any?>>()
        coEvery { firestoreEventDataSource.insertEvent(any(), capture(captured)) } returns Result.success(Unit)

        repository.insertEvent(baseDomain())

        assertEquals(false, captured.captured["isImportant"])
    }

    @Test
    fun `a save stamps the instant its wall clock names in this phone's zone`() = runTest {
        // MON-4: the instant is derived at the mapping boundary every save crosses, so a save
        // path that sets `updatedAt = LocalDateTime.now()` cannot forget it. 10:00 at UTC+2 is
        // 08:00Z — on the row, and as offset-free UTC text in the document.
        withDefaultZone("GMT+02:00") {
            signIn(uid = "uidA", partnerId = "uidB")
            val row = slot<EventEntity>()
            coEvery { eventDao.insertEvent(capture(row)) } returns Unit
            val document = slot<Map<String, Any?>>()
            coEvery { firestoreEventDataSource.insertEvent(any(), capture(document)) } returns
                Result.success(Unit)

            repository.insertEvent(baseDomain())

            assertEquals(Instant.parse("2026-07-23T08:00:00Z").toEpochMilli(), row.captured.updatedAtMillis)
            assertEquals("2026-07-23T08:00:00", document.captured["updatedAt"])
        }
    }

    @Test
    fun `the same wall clock in another zone is a different instant`() = runTest {
        // The defect in one line: two phones stamping "10:00" were compared as equal. They are
        // not, and the row now says so.
        val atPlusTwo = withDefaultZone("GMT+02:00") { saveAndReadMillis() }
        val atMinusFive = withDefaultZone("GMT-05:00") { saveAndReadMillis() }
        assertEquals(7L * 60 * 60 * 1000, atMinusFive - atPlusTwo)
    }

    private suspend fun saveAndReadMillis(): Long {
        val row = slot<EventEntity>()
        coEvery { eventDao.updateEvent(capture(row)) } returns Unit
        repository.updateEvent(baseDomain())
        return row.captured.updatedAtMillis
    }

    private inline fun <T> withDefaultZone(id: String, block: () -> T): T {
        val original = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(id))
        return try {
            block()
        } finally {
            TimeZone.setDefault(original)
        }
    }

    private fun baseEntity() = EventEntity(
        id = "e1",
        title = "Soccer",
        startDateTime = now.toKotlinLocalDateTime(),
        endDateTime = now.plusHours(1).toKotlinLocalDateTime(),
        eventType = "sports",
        parentOwner = "mom",
        createdAt = now.toKotlinLocalDateTime(),
        updatedAt = now.toKotlinLocalDateTime(),
        updatedAtMillis = EventTimestamp.ofWallClock(now.toKotlinLocalDateTime())
    )

    private fun baseDomain() = Event(
        id = "e1",
        title = "Soccer",
        startDateTime = now.toKotlinLocalDateTime(),
        endDateTime = now.plusHours(1).toKotlinLocalDateTime(),
        eventType = "sports",
        parentOwner = "mom",
        createdAt = now.toKotlinLocalDateTime(),
        updatedAt = now.toKotlinLocalDateTime()
    )
}
