package com.coparently.app.data.availability

import com.coparently.app.data.platform.MemoryTextStore
import com.coparently.app.data.platform.SealedSecurePreferences
import com.coparently.app.data.remote.firebase.DocumentPath
import com.coparently.app.data.remote.firebase.FirestoreTimestamp
import com.coparently.app.data.remote.firebase.PushQueue
import com.coparently.app.data.remote.firebase.ReadSource
import com.coparently.app.data.remote.firebase.RecordingFirestoreClient
import com.coparently.app.data.remote.firebase.RecordingFirestoreClient.Operation
import com.coparently.app.data.remote.firebase.ServerValue
import com.coparently.app.data.remote.firebase.SignedInAccount
import com.coparently.app.data.remote.firebase.SignedInUser
import com.coparently.app.domain.ai.AiConsent
import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.domain.availability.EncodedAvailability
import com.coparently.app.domain.availability.ShareMode
import com.coparently.app.domain.availability.ShareStatus
import com.coparently.app.domain.consent.HealthConsent
import com.coparently.app.domain.model.Event
import com.coparently.app.domain.model.User
import com.coparently.app.domain.repository.EventRepository
import com.coparently.app.domain.repository.UserRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * [AvailabilityPublisher] over the recording Firestore client, a fake Room and an in-memory
 * preference store: it writes the layer `firestore.rules`' `availabilityShape` admits, only for a
 * granted share, only when something changed or a day passed, and never reads the layer back.
 */
class AvailabilityPublisherTest {

    private val firestore = RecordingFirestoreClient()
    private val events = FakeEvents()
    private val users = FakeUsers(OWNER, listOf(VIEWER))
    private val prefs = SealedSecurePreferences(MemoryTextStore())
    private val clock = MovableClock(LocalDateTime(2026, 3, 20, 9, 0).toInstant(PRAGUE))
    private var flags = AvailabilityFlags(sharing = true, google = true)

    private fun publisher() = AvailabilityPublisher(
        events = events,
        store = CalendarShareStore(firestore, SignedInAs(OWNER), NoPushes),
        firestore = firestore,
        users = users,
        prefs = prefs,
        flags = flags,
        clock = clock,
        zone = { PRAGUE }
    )

    private val layers: List<Operation.Set>
        get() = firestore.operations.filterIsInstance<Operation.Set>().filter { it.path.collection == "availability" }

    // ---- what is published, and when ------------------------------------------------------

    @Test
    fun publishesNothingWithoutAGrantedShare() = runTest {
        events.all = listOf(dentist())
        publisher().publishAll()
        firestore.put(SHARE, share(status = "requested"))
        publisher().publishAll()
        firestore.put(SHARE, share(status = "closed"))
        publisher().publishAll()

        assertTrue(layers.isEmpty())
        assertTrue(firestore.writes.isEmpty())
    }

    @Test
    fun busyModeWritesNoTitles() = runTest {
        firestore.put(SHARE, share(mode = "busy"))
        events.all = listOf(dentist())

        publisher().publishAll()

        val written = layers.single()
        assertEquals(LAYER, written.path)
        assertEquals(
            mapOf(
                "familyId" to FAMILY,
                "ownerUid" to OWNER,
                "viewerUid" to VIEWER,
                "familyParents" to listOf(OWNER, VIEWER),
                "mode" to "busy",
                "busy" to listOf(millis(2026, 3, 21, 10), millis(2026, 3, 21, 11)),
                "windowFrom" to LocalDate(2026, 3, 20).atStartOfDayIn(PRAGUE).toEpochMilliseconds(),
                "windowTo" to LocalDate(2026, 5, 19).atStartOfDayIn(PRAGUE).toEpochMilliseconds(),
                "updatedAt" to ServerValue.ServerTimestamp
            ),
            written.data
        )
        assertFalse("titles" in written.data)
    }

    @Test
    fun titlesModeWritesOneTitlePerInterval() = runTest {
        firestore.put(SHARE, share(mode = "titles"))
        events.all = listOf(dentist())

        publisher().publishAll()

        assertEquals(listOf("Dentist"), layers.single().data["titles"])
    }

    @Test
    fun theShareIsReadFromTheServerAndTheLayerIsNeverRead() = runTest {
        firestore.put(SHARE, share())
        events.all = listOf(dentist())

        publisher().publishAll()

        val reads = firestore.operations.filterIsInstance<Operation.Get>()
        assertEquals(listOf(Operation.Get(SHARE, ReadSource.SERVER)), reads)
        assertTrue(firestore.operations.none { it is Operation.ObserveDocument })
    }

    @Test
    fun aShareThatCannotBeReadWritesNothing() = runTest {
        firestore.put(SHARE, share())
        events.all = listOf(dentist())
        firestore.failNext(IllegalStateException("offline"))

        publisher().publishAll()

        assertTrue(layers.isEmpty())
        assertTrue(prefs.keysWithPrefix(AvailabilityPublisher.HASH_PREFIX).isEmpty())
    }

    @Test
    fun skipsAnUnchangedLayer() = runTest {
        firestore.put(SHARE, share())
        events.all = listOf(dentist())

        publisher().publishAll()
        clock.now = clock.now + 3.hours
        publisher().publishAll()

        assertEquals(1, layers.size)
    }

    @Test
    fun rewritesAChangedLayer() = runTest {
        firestore.put(SHARE, share())
        events.all = listOf(dentist())

        publisher().publishAll()
        events.all = listOf(dentist(), private("Gym", LocalDateTime(2026, 3, 22, 18, 0)))
        publisher().publishAll()

        assertEquals(2, layers.size)
    }

    @Test
    fun rewritesAfterADay() = runTest {
        firestore.put(SHARE, share())
        events.all = listOf(private("Dentist", LocalDateTime(2026, 3, 25, 10, 0)))

        publisher().publishAll()
        clock.now = clock.now + 23.hours
        publisher().publishAll()
        clock.now = clock.now + 1.hours
        publisher().publishAll()

        assertEquals(2, layers.size)
        assertEquals(layers[0].data["busy"], layers[1].data["busy"])
    }

    @Test
    fun rewritesAfterTheShareChanges() = runTest {
        // Granted, narrowed (the store deletes the layer) and widened again, or closed and granted
        // again: the content can be the same while the layer is gone, so the decision time counts.
        firestore.put(SHARE, share(decidedAt = DECIDED))
        events.all = listOf(dentist())
        publisher().publishAll()

        firestore.put(SHARE, share(decidedAt = FirestoreTimestamp(DECIDED.seconds + 600, 0)))
        publisher().publishAll()

        assertEquals(2, layers.size)
    }

    @Test
    fun everyLiveFamilyGetsItsOwnLayer() = runTest {
        users.partners = listOf(VIEWER, CAROL)
        firestore.put(SHARE, share())
        firestore.put(CAROLS_SHARE, share(family = CAROLS_FAMILY, viewer = CAROL))
        events.all = listOf(dentist())

        publisher().publishAll()

        assertEquals(setOf(LAYER, CAROLS_LAYER), layers.map { it.path }.toSet())
    }

    @Test
    fun leavesGoogleOutWithTheGoogleFlagOff() = runTest {
        firestore.put(SHARE, share())
        val google = private("Work meeting", LocalDateTime(2026, 3, 21, 14, 0)).copy(eventType = "google")
        val free = private("Lunch", LocalDateTime(2026, 3, 21, 12, 0)).copy(eventType = "google", availability = "free")
        events.all = listOf(google, free)

        flags = AvailabilityFlags(sharing = true, google = false)
        publisher().publishAll()
        assertEquals(emptyList<Long>(), layers.single().data["busy"])

        flags = AvailabilityFlags(sharing = true, google = true)
        publisher().publishAll()
        assertEquals(listOf(millis(2026, 3, 21, 14), millis(2026, 3, 21, 15)), layers.last().data["busy"])
    }

    @Test
    fun anImportWhoseTypeWasEditedIsStillLeftOutWithTheGoogleFlagOff() = runTest {
        // The parent changed an imported event's type in the form; its mark says it came from
        // Google, so the flag still gates it, and a free one stays free with the flag on.
        firestore.put(SHARE, share(mode = "titles"))
        val edited = private("Work meeting", LocalDateTime(2026, 3, 21, 14, 0))
            .copy(eventType = "medical", availability = "busy")
        val freeEdited = private("Lunch", LocalDateTime(2026, 3, 21, 12, 0))
            .copy(eventType = "medical", availability = "free")
        events.all = listOf(edited, freeEdited)

        flags = AvailabilityFlags(sharing = true, google = false)
        publisher().publishAll()
        assertEquals(emptyList<Long>(), layers.single().data["busy"])

        flags = AvailabilityFlags(sharing = true, google = true)
        publisher().publishAll()
        assertEquals(listOf(millis(2026, 3, 21, 14), millis(2026, 3, 21, 15)), layers.last().data["busy"])
        assertEquals(listOf("Work meeting"), layers.last().data["titles"])
    }

    @Test
    fun aCandidateIsAGoogleImportByItsMarkOrAnOldRowsType() {
        val event = private("Gym", LocalDateTime(2026, 3, 21, 18, 0))
        fun fromGoogle(e: Event) = AvailabilityPublisher.candidateOf(e, PRAGUE).fromGoogle

        assertTrue(fromGoogle(event.copy(eventType = "medical", availability = "busy")))
        assertTrue(fromGoogle(event.copy(eventType = "medical", availability = "free")))
        // A row imported before the mark existed still carries the import's type.
        assertTrue(fromGoogle(event.copy(eventType = "google", availability = null)))
        assertFalse(fromGoogle(event))
    }

    @Test
    fun aLayerOverTheCapClaimsOnlyWhatItKept() = runTest {
        // 1,001 half-hour events an hour apart, in titles mode (nothing merges): the 1,001st is
        // dropped, and the layer says it covers time only up to where it starts.
        firestore.put(SHARE, share(mode = "titles"))
        val first = LocalDateTime(2026, 3, 20, 10, 0).toInstant(PRAGUE)
        events.all = List(1_001) { n ->
            val start = (first + n.hours).toLocalDateTime(PRAGUE)
            val end = (first + n.hours + 30.minutes).toLocalDateTime(PRAGUE)
            private("Busy $n", start, end)
        }

        publisher().publishAll()

        val written = layers.single().data
        assertEquals(2_000, (written["busy"] as List<*>).size)
        assertEquals((first + 1_000.hours).toEpochMilliseconds(), written["windowTo"])
    }

    @Test
    fun aLayerUnderTheCapKeepsTheSixtyDayEnd() = runTest {
        firestore.put(SHARE, share())
        events.all = listOf(dentist())

        publisher().publishAll()

        assertEquals(
            LocalDate(2026, 5, 19).atStartOfDayIn(PRAGUE).toEpochMilliseconds(),
            layers.single().data["windowTo"]
        )
    }

    @Test
    fun theHashCountsWhereTheLayerEnds() {
        // The same kept intervals with a different cut must be written again at once, not a day on.
        val share = CalendarShare(
            familyId = FAMILY,
            ownerUid = OWNER,
            viewerUid = VIEWER,
            status = ShareStatus.GRANTED,
            mode = ShareMode.BUSY,
            titlesConsentVersion = null,
            requestedAtMillis = null,
            decidedAtMillis = null
        )
        val cut = EncodedAvailability(listOf(1L, 2L), null, coveredToMillis = 10L)
        val windowTo = 100L
        val moved = cut.copy(coveredToMillis = 20L)
        assertFalse(LayerHash.of(share, cut, windowTo) == LayerHash.of(share, moved, windowTo))
        // An uncut layer hashes alike whatever day's window it is for, so midnight alone writes nothing.
        val whole = cut.copy(coveredToMillis = windowTo)
        val tomorrow = whole.copy(coveredToMillis = 200L)
        assertEquals(LayerHash.of(share, whole, windowTo), LayerHash.of(share, tomorrow, 200L))
    }

    @Test
    fun allDayAcrossDstIsTheLocalDay() = runTest {
        // Europe/Prague moves to summer time on 29 March 2026: that day has 23 hours.
        firestore.put(SHARE, share())
        events.all = listOf(
            private("Trip", LocalDateTime(2026, 3, 29, 0, 0), end = LocalDateTime(2026, 3, 29, 23, 59))
        )

        publisher().publishAll()

        val busy = layers.single().data["busy"] as List<*>
        val start = LocalDate(2026, 3, 29).atStartOfDayIn(PRAGUE).toEpochMilliseconds()
        val end = LocalDate(2026, 3, 30).atStartOfDayIn(PRAGUE).toEpochMilliseconds()
        assertEquals(listOf(start, end), busy)
        assertEquals(23.hours.inWholeMilliseconds, end - start)
        assertEquals(Instant.parse("2026-03-28T23:00:00Z").toEpochMilliseconds(), start)
    }

    @Test
    fun doesNothingWithTheFeatureOff() = runTest {
        flags = AvailabilityFlags(sharing = false, google = true)
        firestore.put(SHARE, share())
        events.all = listOf(dentist())

        publisher().publishAll()

        assertTrue(firestore.operations.isEmpty())
        assertEquals(0, events.reads)
    }

    @Test
    fun aRangeOfEveryFamilyIsAskedForTheSixtyDayWindow() = runTest {
        firestore.put(SHARE, share())

        publisher().publishAll()

        assertEquals(LocalDateTime(2026, 3, 20, 0, 0) to LocalDateTime(2026, 5, 19, 0, 0), events.lastRange)
    }

    // ---- fixtures -------------------------------------------------------------------------

    private fun dentist() = private("Dentist", LocalDateTime(2026, 3, 21, 10, 0))

    private fun private(
        title: String,
        start: LocalDateTime,
        end: LocalDateTime = LocalDateTime(start.date, LocalTime(start.hour + 1, start.minute))
    ) = Event(
        id = "event-$title",
        title = title,
        startDateTime = start,
        endDateTime = end,
        eventType = "general",
        parentOwner = "mom",
        createdAt = start,
        updatedAt = start,
        createdByFirebaseUid = OWNER,
        isPrivate = true,
        familyId = FAMILY
    )

    private fun millis(year: Int, month: Int, day: Int, hour: Int) =
        LocalDateTime(year, month, day, hour, 0).toInstant(PRAGUE).toEpochMilliseconds()

    private fun share(
        status: String = "granted",
        mode: String = "busy",
        decidedAt: FirestoreTimestamp = DECIDED,
        family: String = FAMILY,
        viewer: String = VIEWER
    ): Map<String, Any?> = buildMap {
        put("familyId", family)
        put("ownerUid", OWNER)
        put("viewerUid", viewer)
        put("familyParents", family.split("__"))
        put("status", status)
        if (status == "granted") put("mode", mode)
        put("requestedAt", REQUESTED)
        put("decidedAt", decidedAt)
    }

    private class FakeEvents : EventRepository {
        var all: List<Event> = emptyList()
        var reads = 0
        var lastRange: Pair<LocalDateTime, LocalDateTime>? = null

        override fun getEventsByDateRangeInEveryFamily(start: LocalDateTime, end: LocalDateTime): Flow<List<Event>> {
            reads++
            lastRange = start to end
            return flowOf(all)
        }

        override fun getAllEvents(): Flow<List<Event>> = error("not used")
        override fun getEventsByDateRange(start: LocalDateTime, end: LocalDateTime): Flow<List<Event>> =
            error("not used")
        override fun getEventsByDate(date: LocalDateTime): Flow<List<Event>> = error("not used")
        override suspend fun getEventById(id: String): Event? = error("not used")
        override suspend fun fetchRemoteEvent(id: String): Event? = error("not used")
        override suspend fun insertEvent(event: Event, announce: Boolean) { error("not used") }
        override suspend fun updateEvent(event: Event, announce: Boolean) { error("not used") }
        override suspend fun deleteEvent(event: Event, announce: Boolean) { error("not used") }
        override suspend fun deleteEventById(id: String) { error("not used") }
    }

    private class FakeUsers(private val uid: String, var partners: List<String>) : UserRepository {
        private fun me() = User(
            id = uid,
            email = "$uid@example.com",
            name = uid,
            role = "mom",
            colorCode = "#FF4081",
            partnerId = partners.firstOrNull(),
            partnerIds = partners
        )

        override suspend fun getCurrentUserId(): String = uid
        override suspend fun getUserById(id: String): User? = me().takeIf { id == uid }

        override fun getAllUsers(): Flow<List<User>> = error("not used")
        override fun observeUserById(id: String): Flow<User?> = error("not used")
        override suspend fun getUserByEmail(email: String): User? = error("not used")
        override suspend fun getCurrentUser(): User? = error("not used")
        override fun observeCurrentUserId(): Flow<String?> = error("not used")
        override suspend fun ensureProfile() { error("not used") }
        override suspend fun updateUser(user: User) { error("not used") }
        override suspend fun setHealthConsent(consent: HealthConsent?) { error("not used") }
        override suspend fun getAiConsent(): AiConsent? = error("not used")
        override suspend fun setAiConsent(version: Int?): Boolean = error("not used")
        override suspend fun setCalendarTitlesConsent(version: Int?): Boolean = error("not used")
        override fun observeCalendarTitlesConsent(): Flow<Int?> = error("not used")
        override suspend fun deleteUser(id: String) { error("not used") }
        override suspend fun updateFcmToken(token: String) { error("not used") }
        override suspend fun recordTimeZone(zone: String) { error("not used") }
        override suspend fun getRemoteUserProfile(uid: String): User? = error("not used")
    }

    private class SignedInAs(private val uid: String) : SignedInUser {
        override fun getCurrentUid(): String = uid
        override fun getCurrentDisplayName(): String? = null
        override fun getCurrentEmail(): String? = null
        override fun getCurrentPhotoUrl(): String? = null
        override fun observeCurrentUid(): Flow<String?> = flowOf(uid)
        override fun getCurrentAccount(): SignedInAccount? = null
    }

    private object NoPushes : PushQueue {
        override suspend fun queueNotificationForUser(
            targetUserId: String,
            notificationData: Map<String, String>
        ): Result<Unit> = Result.success(Unit)
    }

    private class MovableClock(var now: Instant) : Clock {
        override fun now(): Instant = now
    }

    private companion object {
        val PRAGUE = TimeZone.of("Europe/Prague")
        const val OWNER = "alice"
        const val VIEWER = "bob"
        const val CAROL = "carol"
        const val FAMILY = "alice__bob"
        const val CAROLS_FAMILY = "alice__carol"
        val SHARE = DocumentPath("calendar_shares", "alice__bob__alice")
        val LAYER = DocumentPath("availability", "alice__bob__alice")
        val CAROLS_SHARE = DocumentPath("calendar_shares", "alice__carol__alice")
        val CAROLS_LAYER = DocumentPath("availability", "alice__carol__alice")
        val REQUESTED = FirestoreTimestamp(seconds = 1_773_900_000, nanoseconds = 0)
        val DECIDED = FirestoreTimestamp(seconds = 1_773_950_000, nanoseconds = 0)
    }
}
