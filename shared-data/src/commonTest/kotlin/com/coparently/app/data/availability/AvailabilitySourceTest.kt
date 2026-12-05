package com.coparently.app.data.availability

import com.coparently.app.data.remote.firebase.DocumentPath
import com.coparently.app.data.remote.firebase.FirestoreErrorCode
import com.coparently.app.data.remote.firebase.FirestoreTimestamp
import com.coparently.app.data.remote.firebase.PushQueue
import com.coparently.app.data.remote.firebase.RecordingFirestoreClient
import com.coparently.app.data.remote.firebase.SignedInAccount
import com.coparently.app.data.remote.firebase.SignedInUser
import com.coparently.app.data.remote.firebase.StoredDocument
import com.coparently.app.domain.availability.BusyInterval
import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.domain.availability.ShareMode
import com.coparently.app.domain.availability.ShareStatus
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * [AvailabilitySource]: the viewer reads the owner's layer defensively — wrong types are
 * unreadable, an inconsistent layer is empty, a bad interval is dropped and a long title is cut —
 * and a refused listener answers at once, reconnects a bounded number of times, then is attached
 * again after [AvailabilitySource.RESTART_DELAY_MILLIS] (the CQ-8 shape `ChatMirror` has).
 */
class AvailabilitySourceTest {

    private val firestore = RecordingFirestoreClient()
    private val source = AvailabilitySource(firestore, CalendarShareStore(firestore, SignedInAs(VIEWER), NoPushes))

    // ---- what a layer reads as ----------------------------------------------------------------

    @Test
    fun aMissingLayerReadsAsNothingYet() = runTest {
        assertEquals(AvailabilityLayer.Read(emptyList(), null, null), source.observeLayer(share()).first())
    }

    @Test
    fun aLayerReadsItsIntervalsAndTimes() = runTest {
        firestore.put(
            LAYER,
            layer(busy = listOf(10L, 20L, 30L, 40L), titles = listOf("Dentist", ""), mode = "titles")
        )

        val read = source.observeLayer(share(ShareMode.TITLES)).first()

        assertEquals(
            AvailabilityLayer.Read(
                intervals = listOf(BusyInterval(10, 20, "Dentist"), BusyInterval(30, 40, null)),
                updatedAtMillis = 1_764_000_000_000,
                windowToMillis = WINDOW_TO
            ),
            read
        )
    }

    @Test
    fun aBusyShareNeverReadsTitles() = runTest {
        // The rules refuse this read; the phone does not rely on them.
        firestore.put(LAYER, layer(busy = listOf(10L, 20L), titles = listOf("Dentist"), mode = "titles"))

        val read = source.observeLayer(share(ShareMode.BUSY)).first() as AvailabilityLayer.Read

        assertEquals(listOf(BusyInterval(10, 20, null)), read.intervals)
    }

    @Test
    fun aLayerThatSaysBusyNeverReadsTitles() = runTest {
        firestore.put(LAYER, layer(busy = listOf(10L, 20L), titles = listOf("Dentist"), mode = "busy"))

        val read = source.observeLayer(share(ShareMode.TITLES)).first() as AvailabilityLayer.Read

        assertEquals(listOf(BusyInterval(10, 20, null)), read.intervals)
    }

    @Test
    fun wrongTypesReadAsUnreadable() = runTest {
        val malformed = listOf(
            layer(busy = listOf("10", "20")),
            layer(busy = "10,20"),
            layer(busy = null),
            layer(busy = listOf(10L, null)),
            layer(busy = listOf(10L, 20L), titles = listOf(7), mode = "titles"),
            layer(busy = listOf(10L, 20L), titles = "Dentist", mode = "titles")
        )
        for (data in malformed) {
            firestore.put(LAYER, data)
            assertEquals(AvailabilityLayer.Unreadable, source.observeLayer(share(ShareMode.TITLES)).first(), "$data")
        }
    }

    @Test
    fun anOddBusyOrAMismatchedTitlesCountReadsAsNoIntervals() = runTest {
        firestore.put(LAYER, layer(busy = listOf(10L, 20L, 30L)))
        val odd = source.observeLayer(share()).first() as AvailabilityLayer.Read
        assertEquals(emptyList<BusyInterval>(), odd.intervals)

        firestore.put(LAYER, layer(busy = listOf(10L, 20L), titles = listOf("a", "b"), mode = "titles"))
        assertEquals(
            emptyList<BusyInterval>(),
            (source.observeLayer(share(ShareMode.TITLES)).first() as AvailabilityLayer.Read).intervals
        )
    }

    @Test
    fun anIntervalThatDoesNotEndAfterItStartsIsDroppedAndTheRestSorted() = runTest {
        firestore.put(LAYER, layer(busy = listOf(50L, 60L, 40L, 30L, 20L, 20L, 10L, 15L)))

        val read = source.observeLayer(share()).first() as AvailabilityLayer.Read

        assertEquals(listOf(BusyInterval(10, 15, null), BusyInterval(50, 60, null)), read.intervals)
    }

    @Test
    fun aTitleOverAHundredCharactersIsCut() = runTest {
        firestore.put(LAYER, layer(busy = listOf(10L, 20L), titles = listOf("x".repeat(250)), mode = "titles"))

        val read = source.observeLayer(share(ShareMode.TITLES)).first() as AvailabilityLayer.Read

        assertEquals("x".repeat(100), read.intervals.single().title)
    }

    @Test
    fun aWindowThatEndsBeforeItStartsHasNoKnownEnd() = runTest {
        firestore.put(LAYER, layer(busy = listOf(10L, 20L), windowFrom = WINDOW_TO + 1))

        assertNull((source.observeLayer(share()).first() as AvailabilityLayer.Read).windowToMillis)

        firestore.put(LAYER, layer(busy = listOf(10L, 20L), windowFrom = "soon", windowTo = "later"))
        assertNull((source.observeLayer(share()).first() as AvailabilityLayer.Read).windowToMillis)
    }

    // ---- a refused or failed listener --------------------------------------------------------

    @Test
    fun aRefusedReadIsUnreadableAtOnceThenReconnects() = runTest {
        var attempts = 0
        firestore.documentFlow = { path ->
            flow {
                attempts++
                if (attempts == 1) throw RecordingFirestoreClient.Failure(FirestoreErrorCode.PERMISSION_DENIED)
                emit(StoredDocument(path.id, layer(busy = listOf(10L, 20L))))
            }
        }

        val reads = source.observeLayer(share()).take(2).toList()

        assertEquals(AvailabilityLayer.Unreadable, reads[0])
        assertEquals(listOf(BusyInterval(10, 20, null)), (reads[1] as AvailabilityLayer.Read).intervals)
    }

    @Test
    fun aListenerThatKeepsFailingGivesUpAfterABoundedNumberOfAttemptsAndRestartsLater() = runTest {
        var listeners = 0
        firestore.documentFlow = {
            flow<StoredDocument> {
                listeners++
                throw RecordingFirestoreClient.Failure(FirestoreErrorCode.PERMISSION_DENIED)
            }
        }
        val reads = mutableListOf<AvailabilityLayer>()
        backgroundScope.launch { source.observeLayer(share()).toList(reads) }

        // The bounded inner retry spends about three minutes (1 + 2 + ... + 60 + 60 s of backoff),
        // then gives up; the outer restart waits RESTART_DELAY_MILLIS before attaching again.
        advanceTimeBy(AvailabilitySource.RESTART_DELAY_MILLIS)
        runCurrent()
        assertEquals(1 + AvailabilitySource.MAX_RECONNECT_ATTEMPTS.toInt(), listeners)
        // Unreadable, said once and never anything else: never a crash, never stale intervals.
        assertEquals(listOf<AvailabilityLayer>(AvailabilityLayer.Unreadable), reads)

        advanceTimeBy(AvailabilitySource.RESTART_DELAY_MILLIS)
        runCurrent()
        assertTrue(listeners > 1 + AvailabilitySource.MAX_RECONNECT_ATTEMPTS.toInt(), "listeners: $listeners")
    }

    @Test
    fun aLayerThatHealsAfterTheRestartReadsAgain() = runTest {
        val givenUpAfter = 1 + AvailabilitySource.MAX_RECONNECT_ATTEMPTS.toInt()
        var listeners = 0
        firestore.documentFlow = { path ->
            flow {
                listeners++
                if (listeners <= givenUpAfter) throw RecordingFirestoreClient.Failure(FirestoreErrorCode.UNAVAILABLE)
                emit(StoredDocument(path.id, layer(busy = listOf(10L, 20L))))
                awaitCancellation()
            }
        }

        val reads = source.observeLayer(share()).take(2).toList()

        assertEquals(AvailabilityLayer.Unreadable, reads[0])
        assertEquals(listOf(BusyInterval(10, 20, null)), (reads[1] as AvailabilityLayer.Read).intervals)
        assertEquals(givenUpAfter + 1, listeners)
    }

    @Test
    fun aShareListenerThatFailsReadsAsNoShareAndComesBackAfterTheRestart() = runTest {
        val givenUpAfter = 1 + AvailabilitySource.MAX_RECONNECT_ATTEMPTS.toInt()
        var listeners = 0
        firestore.documentFlow = { path ->
            flow {
                listeners++
                if (listeners <= givenUpAfter) {
                    throw RecordingFirestoreClient.Failure(FirestoreErrorCode.PERMISSION_DENIED)
                }
                emit(StoredDocument(path.id, grantedShare()))
                awaitCancellation()
            }
        }

        val reads = source.observeShare(FAMILY, OWNER).take(2).toList()

        assertNull(reads[0])
        assertEquals(ShareStatus.GRANTED, reads[1]?.status)
        assertEquals(givenUpAfter + 1, listeners)
    }

    @Test
    fun theShareReadsAsTheStoreReadsIt() = runTest {
        firestore.put(
            DocumentPath("calendar_shares", "alice__bob__alice"),
            grantedShare()
        )

        val read = source.observeShare(FAMILY, OWNER).first()

        assertEquals(ShareStatus.GRANTED, read?.status)
        assertEquals(ShareMode.BUSY, read?.mode)
    }

    private fun grantedShare(): Map<String, Any?> = mapOf(
        "familyId" to FAMILY,
        "ownerUid" to OWNER,
        "viewerUid" to VIEWER,
        "familyParents" to listOf(OWNER, VIEWER),
        "status" to "granted",
        "mode" to "busy"
    )

    private fun share(mode: ShareMode = ShareMode.BUSY) = CalendarShare(
        familyId = FAMILY,
        ownerUid = OWNER,
        viewerUid = VIEWER,
        status = ShareStatus.GRANTED,
        mode = mode,
        titlesConsentVersion = if (mode == ShareMode.TITLES) 1 else null,
        requestedAtMillis = null,
        decidedAtMillis = null
    )

    private fun layer(
        busy: Any?,
        titles: Any? = null,
        mode: String = "busy",
        windowFrom: Any? = WINDOW_FROM,
        windowTo: Any? = WINDOW_TO
    ): Map<String, Any?> = buildMap {
        put("familyId", FAMILY)
        put("ownerUid", OWNER)
        put("viewerUid", VIEWER)
        put("familyParents", listOf(OWNER, VIEWER))
        put("mode", mode)
        put("busy", busy)
        if (titles != null) put("titles", titles)
        put("windowFrom", windowFrom)
        put("windowTo", windowTo)
        put("updatedAt", FirestoreTimestamp(seconds = 1_764_000_000, nanoseconds = 0))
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

    private companion object {
        const val OWNER = "alice"
        const val VIEWER = "bob"
        const val FAMILY = "alice__bob"
        val LAYER = DocumentPath("availability", "alice__bob__alice")
        const val WINDOW_FROM = 1_000L
        const val WINDOW_TO = 5_000_000L
    }
}
