package com.coparently.app.presentation.common

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.coparently.app.data.availability.AvailabilityFlags
import com.coparently.app.data.availability.AvailabilitySource
import com.coparently.app.data.availability.CalendarShareStore
import com.coparently.app.data.family.familyRow
import com.coparently.app.data.family.testFamilyViewSource
import com.coparently.app.data.local.entity.UserEntity
import com.coparently.app.data.platform.SealedSecurePreferences
import com.coparently.app.data.platform.SealedTextStore
import com.coparently.app.data.platform.StoredText
import com.coparently.app.data.remote.firebase.DocumentPath
import com.coparently.app.data.remote.firebase.FirestoreClient
import com.coparently.app.data.remote.firebase.FirestoreTimestamp
import com.coparently.app.data.remote.firebase.ReadSource
import com.coparently.app.data.remote.firebase.StoredDocument
import com.coparently.app.domain.availability.BusyInterval
import com.coparently.app.domain.availability.ShareMode
import com.coparently.app.domain.availability.ShareStatus
import com.coparently.app.domain.model.PairingState
import com.coparently.app.domain.model.PartnerSummary
import com.coparently.app.domain.model.User
import com.coparently.app.domain.repository.PairingRepository
import com.coparently.app.domain.repository.UserRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * [CoParentCalendarSource] over the real [AvailabilitySource] and [FamilyViewSource], a Firestore
 * whose documents a test sets, and a real sealed preference store: Bob views Alice's calendar in
 * their family, and has a second family with Carol.
 */
class CoParentCalendarSourceTest {

    private val row = MutableStateFlow<UserEntity?>(familyRow(BOB, onScreen = ALICE, partners = listOf(ALICE, CAROL)))
    private val users = MutableStateFlow(listOf(bob(partnerId = ALICE)))
    private val pairing = MutableStateFlow<PairingState>(PairingState.Paired(partner(ALICE)))

    private val documents = mutableMapOf<DocumentPath, MutableStateFlow<Map<String, Any?>?>>()
    private val refused = mutableSetOf<DocumentPath>()

    /** How many more times each path's listener fails before it reads. */
    private val failuresLeft = mutableMapOf<DocumentPath, Int>()

    /** What a read from the server answers for each path (the listener's documents may be the cache's). */
    private val serverDocuments = mutableMapOf<DocumentPath, Map<String, Any?>?>()
    private val deleted = mutableListOf<DocumentPath>()
    private var deleteFailure: Throwable? = null
    private val firestore = mockk<FirestoreClient> {
        every { observe(any<DocumentPath>()) } answers { listen(firstArg()) }
        coEvery { get(any<DocumentPath>(), ReadSource.SERVER) } answers {
            val path = firstArg<DocumentPath>()
            StoredDocument(path.id, serverDocuments[path])
        }
        coEvery { delete(any<DocumentPath>()) } answers {
            deleted += firstArg<DocumentPath>()
            deleteFailure?.let { throw it }
        }
    }
    private val prefs = SealedSecurePreferences(MemoryStore())

    private fun store() = CalendarShareStore(firestore, mockk(), mockk())

    private fun source(sharing: Boolean = true) = CoParentCalendarSource(
        flags = AvailabilityFlags(sharing = sharing, google = false),
        availability = AvailabilitySource(firestore, store()),
        familyView = testFamilyViewSource(signedInUid = BOB, row = row),
        userRepository = mockk<UserRepository> {
            every { observeCurrentUserId() } returns flowOf(BOB)
            every { getAllUsers() } returns users
        },
        pairingRepository = mockk<PairingRepository> {
            every { observePairingState() } returns pairing
        },
        prefs = prefs
    )

    @Test
    fun noneWithoutACoParent() = runTest {
        row.value = familyRow(BOB, onScreen = null, partners = emptyList())
        users.value = listOf(bob(partnerId = null))
        pairing.value = PairingState.NotPaired()
        document(ALICES_SHARE).value = share(ALICE_FAMILY, ALICE, status = "granted", mode = "busy")

        source().observe().test {
            assertEquals(CoParentCalendarState.None, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        verify(exactly = 0) { firestore.observe(any<DocumentPath>()) }
    }

    @Test
    fun noneWithTheFeatureOff() = runTest {
        document(ALICES_SHARE).value = share(ALICE_FAMILY, ALICE, status = "granted", mode = "busy")
        document(ALICES_LAYER).value = layer(ALICE_FAMILY, ALICE)

        source(sharing = false).observe().test {
            assertEquals(CoParentCalendarState.None, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        verify(exactly = 0) { firestore.observe(any<DocumentPath>()) }
    }

    @Test
    fun grantedCarriesTheIntervals() = runTest {
        document(ALICES_SHARE).value = share(ALICE_FAMILY, ALICE, status = "granted", mode = "titles")
        document(ALICES_LAYER).value = layer(ALICE_FAMILY, ALICE, titles = listOf("Dentist"))

        source().observe().test {
            val granted = awaitState<CoParentCalendarState.Granted>()
            assertEquals(ShareStatus.GRANTED, granted.share.status)
            assertEquals(ShareMode.TITLES, granted.share.mode)
            assertEquals(listOf(BusyInterval(START, END, "Dentist")), granted.intervals)
            assertEquals(UPDATED.toEpochMillis(), granted.updatedAtMillis)
            assertEquals(WINDOW_TO, granted.windowToMillis)
            assertTrue(granted.layerOn)
            assertTrue(granted.inHeader)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun grantedBeforeTheOwnerHasPublished() = runTest {
        document(ALICES_SHARE).value = share(ALICE_FAMILY, ALICE, status = "granted", mode = "busy")

        source().observe().test {
            val granted = awaitState<CoParentCalendarState.Granted>()
            assertTrue(granted.intervals.isEmpty())
            assertEquals(null, granted.updatedAtMillis)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun unavailableWhenTheReadIsRefused() = runTest {
        document(ALICES_SHARE).value = share(ALICE_FAMILY, ALICE, status = "granted", mode = "busy")
        refused += ALICES_LAYER

        source().observe().test {
            val unavailable = awaitState<CoParentCalendarState.Unavailable>()
            assertEquals(ALICE, unavailable.share.ownerUid)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun aLayerThatReadsAgainIsGrantedAgainWithoutTheShareChanging() = runTest {
        document(ALICES_SHARE).value = share(ALICE_FAMILY, ALICE, status = "granted", mode = "busy")
        document(ALICES_LAYER).value = layer(ALICE_FAMILY, ALICE)
        failuresLeft[ALICES_LAYER] = 1

        // The listener reconnects after a one-second backoff on the source's own (real) dispatcher.
        source().observe().test(timeout = 10.seconds) {
            awaitState<CoParentCalendarState.Unavailable>()
            val granted = awaitItem()
            assertIs<CoParentCalendarState.Granted>(granted)
            assertEquals(listOf(BusyInterval(START, END, null)), granted.intervals)
            cancelAndIgnoreRemainingEvents()
        }
        // One share listener throughout: the layer came back by itself.
        verify(exactly = 1) { firestore.observe(ALICES_SHARE) }
    }

    @Test
    fun anUnreadableLayerKeepsTheStoredSwitchesAndShowAgainBringsThemBack() = runTest {
        document(ALICES_SHARE).value = share(ALICE_FAMILY, ALICE, status = "granted", mode = "busy")
        refused += ALICES_LAYER
        prefs.putBoolean("coparent_calendar_layer_$ALICE_FAMILY", false)
        prefs.putBoolean("coparent_calendar_header_$ALICE_FAMILY", false)
        val source = source()

        source.observe().test {
            val removed = awaitState<CoParentCalendarState.Unavailable>()
            assertFalse(removed.layerOn)
            assertFalse(removed.inHeader)

            source.showAgain()
            val shown = awaitItem()
            assertIs<CoParentCalendarState.Unavailable>(shown)
            assertTrue(shown.layerOn)
            assertTrue(shown.inHeader)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun askedAndRefusedFollowTheShare() = runTest {
        val shareDoc = document(ALICES_SHARE)
        shareDoc.value = share(ALICE_FAMILY, ALICE, status = "requested", mode = null)

        source().observe().test {
            awaitState<CoParentCalendarState.Asked>()
            shareDoc.value = share(ALICE_FAMILY, ALICE, status = "declined", mode = null)
            assertIs<CoParentCalendarState.Refused>(awaitItem())
            shareDoc.value = share(ALICE_FAMILY, ALICE, status = "closed", mode = null)
            assertIs<CoParentCalendarState.Refused>(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun followsTheFamilyOnScreen() = runTest {
        document(ALICES_SHARE).value = share(ALICE_FAMILY, ALICE, status = "granted", mode = "busy")
        document(ALICES_LAYER).value = layer(ALICE_FAMILY, ALICE)
        document(CAROLS_SHARE).value = share(CAROL_FAMILY, CAROL, status = "requested", mode = null)

        source().observe().test {
            assertEquals(ALICE, awaitState<CoParentCalendarState.Granted>().share.ownerUid)

            // The switch: the Room row and the co-parent move one after the other, as on a phone.
            row.value = familyRow(BOB, onScreen = CAROL, partners = listOf(ALICE, CAROL))
            users.value = listOf(bob(partnerId = CAROL))

            // Nothing of Alice's is drawn under Carol's family, not even for a frame.
            assertEquals(CoParentCalendarState.None, awaitItem())
            val asked = awaitItem()
            assertIs<CoParentCalendarState.Asked>(asked)
            assertEquals(CAROL, asked.share.ownerUid)
            assertEquals(CAROL_FAMILY, asked.share.familyId)

            // And back: None first again, then Alice's share as it is.
            row.value = familyRow(BOB, onScreen = ALICE, partners = listOf(ALICE, CAROL))
            users.value = listOf(bob(partnerId = ALICE))
            assertEquals(CoParentCalendarState.None, awaitItem())
            assertEquals(ALICE, awaitState<CoParentCalendarState.Granted>().share.ownerUid)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun removeFromHeaderTurnsTheLayerOff() = runTest {
        document(ALICES_SHARE).value = share(ALICE_FAMILY, ALICE, status = "granted", mode = "busy")
        document(ALICES_LAYER).value = layer(ALICE_FAMILY, ALICE)
        val source = source()

        source.observe().test {
            awaitState<CoParentCalendarState.Granted>()

            source.removeFromHeader()
            val removed = awaitItem()
            assertIs<CoParentCalendarState.Granted>(removed)
            assertFalse(removed.layerOn)
            assertFalse(removed.inHeader)
            assertFalse(prefs.getBoolean("coparent_calendar_layer_$ALICE_FAMILY", true))
            assertFalse(prefs.getBoolean("coparent_calendar_header_$ALICE_FAMILY", true))

            source.showAgain()
            val shown = awaitItem()
            assertIs<CoParentCalendarState.Granted>(shown)
            assertTrue(shown.layerOn)
            assertTrue(shown.inHeader)

            source.setLayerOn(false)
            val hidden = awaitItem()
            assertIs<CoParentCalendarState.Granted>(hidden)
            assertFalse(hidden.layerOn)
            assertTrue(hidden.inHeader)

            // Per family: Carol's family keeps its own switches.
            assertTrue(prefs.getBoolean("coparent_calendar_layer_$CAROL_FAMILY", true))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun noneAfterTheShareIsDeleted() = runTest {
        val shareDoc = document(ALICES_SHARE)
        shareDoc.value = share(ALICE_FAMILY, ALICE, status = "granted", mode = "busy")
        document(ALICES_LAYER).value = layer(ALICE_FAMILY, ALICE)

        source().observe().test {
            awaitState<CoParentCalendarState.Granted>()
            shareDoc.value = null
            assertEquals(CoParentCalendarState.None, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun aClosedShareConfirmedByTheServerPurgesTheLayerCopyOncePerDecision() = runTest {
        val shareDoc = document(ALICES_SHARE)
        shareDoc.value = share(ALICE_FAMILY, ALICE, status = "closed", mode = null) + ("decidedAt" to 5_000L)
        serverDocuments[ALICES_SHARE] = shareDoc.value

        source().observe().test {
            assertIs<CoParentCalendarState.Refused>(awaitState<CoParentCalendarState.Refused>())
            awaitCalls(reads = 1)
            assertEquals(listOf(ALICES_LAYER), deleted)

            // The same decision seen again, the share document differing in a field that is not the decision.
            shareDoc.value = shareDoc.value!! + ("requestedAt" to 1_000L)
            serverDocuments[ALICES_SHARE] = shareDoc.value
            assertIs<CoParentCalendarState.Refused>(awaitItem())
            awaitCalls(reads = 2)
            assertEquals(listOf(ALICES_LAYER), deleted)

            // A later closing is another decision.
            shareDoc.value = shareDoc.value!! + ("decidedAt" to 9_000L)
            serverDocuments[ALICES_SHARE] = shareDoc.value
            assertIs<CoParentCalendarState.Refused>(awaitItem())
            awaitCalls(reads = 3)
            assertEquals(listOf(ALICES_LAYER, ALICES_LAYER), deleted)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun aClosedShareTheServerDoesNotConfirmPurgesNothing() = runTest {
        // The cache says closed; the server holds the share granted again.
        document(ALICES_SHARE).value = share(ALICE_FAMILY, ALICE, status = "closed", mode = null)
        serverDocuments[ALICES_SHARE] = share(ALICE_FAMILY, ALICE, status = "granted", mode = "busy")

        source().observe().test {
            awaitState<CoParentCalendarState.Refused>()
            awaitCalls(reads = 1)
            assertTrue(deleted.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun aDeclinedShareIsNotPurged() = runTest {
        document(ALICES_SHARE).value = share(ALICE_FAMILY, ALICE, status = "declined", mode = null)

        source().observe().test {
            awaitState<CoParentCalendarState.Refused>()
            cancelAndIgnoreRemainingEvents()
        }
        coVerify(exactly = 0) { firestore.get(any<DocumentPath>(), ReadSource.SERVER) }
        assertTrue(deleted.isEmpty())
    }

    @Test
    fun aFailedPurgeIsSwallowedAndNotMarked() = runTest {
        val shareDoc = document(ALICES_SHARE)
        shareDoc.value = share(ALICE_FAMILY, ALICE, status = "closed", mode = null) + ("decidedAt" to 5_000L)
        serverDocuments[ALICES_SHARE] = shareDoc.value
        deleteFailure = IllegalStateException("PERMISSION_DENIED")

        source().observe().test {
            assertIs<CoParentCalendarState.Refused>(awaitState<CoParentCalendarState.Refused>())
            awaitCalls(reads = 1)
            assertEquals(1, deleted.size)
            assertEquals(null, prefs.getString("availability_purged_alice__bob__alice"))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun anUnreachableServerPurgesNothing() = runTest {
        document(ALICES_SHARE).value = share(ALICE_FAMILY, ALICE, status = "closed", mode = null)
        coEvery { firestore.get(any<DocumentPath>(), ReadSource.SERVER) } throws IllegalStateException("UNAVAILABLE")

        source().observe().test {
            assertIs<CoParentCalendarState.Refused>(awaitState<CoParentCalendarState.Refused>())
            awaitCalls(reads = 1)
            assertTrue(deleted.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    /** Waits on real time (the purge runs on the source's dispatcher) for [reads] server reads and the purge. */
    private suspend fun awaitCalls(reads: Int) {
        withContext(Dispatchers.Default) {
            withTimeout(5.seconds) {
                while (true) {
                    val done = runCatching {
                        coVerify(atLeast = reads) { firestore.get(any<DocumentPath>(), ReadSource.SERVER) }
                    }
                    if (done.isSuccess) break
                    delay(20)
                }
                delay(200)
            }
        }
    }

    /** Skips the None every family starts from, up to the first [T]. */
    private suspend inline fun <reified T> ReceiveTurbine<CoParentCalendarState>.awaitState(): T {
        while (true) {
            val item = awaitItem()
            if (item is T) return item
            assertEquals(CoParentCalendarState.None, item, "only None may come before the state")
        }
    }

    private fun document(path: DocumentPath) = documents.getOrPut(path) { MutableStateFlow(null) }

    private fun listen(path: DocumentPath): Flow<StoredDocument> =
        if (path in refused) {
            flow { throw IllegalStateException("PERMISSION_DENIED") }
        } else {
            flow {
                val left = failuresLeft[path] ?: 0
                if (left > 0) {
                    failuresLeft[path] = left - 1
                    throw IllegalStateException("UNAVAILABLE")
                }
                emitAll(document(path).map { StoredDocument(path.id, it) })
            }
        }

    private fun share(family: String, owner: String, status: String, mode: String?): Map<String, Any?> = buildMap {
        put("familyId", family)
        put("ownerUid", owner)
        put("viewerUid", BOB)
        put("familyParents", family.split("__"))
        put("status", status)
        mode?.let { put("mode", it) }
        if (mode == "titles") put("titlesConsentVersion", 1L)
    }

    private fun layer(family: String, owner: String, titles: List<String>? = null): Map<String, Any?> = buildMap {
        put("familyId", family)
        put("ownerUid", owner)
        put("viewerUid", BOB)
        put("familyParents", family.split("__"))
        put("mode", if (titles == null) "busy" else "titles")
        put("busy", listOf(START, END))
        titles?.let { put("titles", it) }
        put("windowFrom", START - 1)
        put("windowTo", WINDOW_TO)
        put("updatedAt", UPDATED)
    }

    private fun bob(partnerId: String?) = User(
        id = BOB,
        email = "bob@example.test",
        name = "Bob",
        role = "dad",
        colorCode = "#2196F3",
        partnerId = partnerId,
        partnerIds = listOf(ALICE, CAROL)
    )

    private fun partner(uid: String) =
        PartnerSummary(id = uid, name = uid, email = "$uid@example.test", pairedSinceMillis = 1L)

    private class MemoryStore : SealedTextStore {
        private var text: String? = null
        override fun read(): StoredText = text?.let { StoredText.Present(it) } ?: StoredText.Absent
        override fun write(text: String) {
            this.text = text
        }
        override fun delete() {
            text = null
        }
    }

    private companion object {
        const val ALICE = "alice"
        const val BOB = "bob"
        const val CAROL = "carol"
        const val ALICE_FAMILY = "alice__bob"
        const val CAROL_FAMILY = "bob__carol"
        val ALICES_SHARE = DocumentPath("calendar_shares", "alice__bob__alice")
        val ALICES_LAYER = DocumentPath("availability", "alice__bob__alice")
        val CAROLS_SHARE = DocumentPath("calendar_shares", "bob__carol__carol")
        const val START = 1_764_000_000_000L
        const val END = 1_764_003_600_000L
        const val WINDOW_TO = 1_769_000_000_000L
        val UPDATED = FirestoreTimestamp(seconds = 1_763_990_000, nanoseconds = 0)
    }
}
