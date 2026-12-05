package com.coparently.app.data.availability

import com.coparently.app.data.remote.firebase.DocumentPath
import com.coparently.app.data.remote.firebase.FirestoreTimestamp
import com.coparently.app.data.remote.firebase.PushPayload
import com.coparently.app.data.remote.firebase.PushQueue
import com.coparently.app.data.remote.firebase.ReadSource
import com.coparently.app.data.remote.firebase.RecordingFirestoreClient
import com.coparently.app.data.remote.firebase.RecordingFirestoreClient.Operation
import com.coparently.app.data.remote.firebase.ServerValue
import com.coparently.app.data.remote.firebase.SetMerge
import com.coparently.app.data.remote.firebase.SignedInAccount
import com.coparently.app.data.remote.firebase.SignedInUser
import com.coparently.app.domain.availability.ShareMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * [CalendarShareStore] over the recording Firestore client: each move writes the document shape
 * `firestore.rules`' `calendar_shares` block admits for it, inside one transaction, and pushes to
 * the right parent.
 */
class CalendarShareStoreTest {

    private val firestore = RecordingFirestoreClient()
    private val signedIn = SignedInAs(ALICE)
    private val pushes = RecordingPushQueue()
    private val store = CalendarShareStore(firestore, signedIn, pushes)

    // ---- the viewer asks ------------------------------------------------------------------

    @Test
    fun requestWritesARequestedShareAndPushes() = runTest {
        firestore.put(DocumentPath("users", ALICE), mapOf("name" to "Alice"))

        assertTrue(store.request(FAMILY, BOB).isSuccess)

        val written = firestore.operations.filterIsInstance<Operation.Set>().single()
        assertTrue(written.inTransaction)
        assertEquals(BOBS_SHARE, written.path)
        assertEquals(
            mapOf(
                "familyId" to FAMILY,
                "ownerUid" to BOB,
                "viewerUid" to ALICE,
                "familyParents" to listOf(ALICE, BOB),
                "status" to "requested",
                "requestedAt" to ServerValue.ServerTimestamp
            ),
            written.data
        )
        assertEquals(
            listOf(
                BOB to mapOf(
                    PushPayload.TYPE to PushPayload.CALENDAR_SHARE_REQUESTED,
                    PushPayload.ACTOR to "Alice",
                    PushPayload.FAMILY_ID to FAMILY
                )
            ),
            pushes.queued
        )
    }

    @Test
    fun askingAgainMovesOnlyTheStatusAndTheRequestTime() = runTest {
        val declined = share(BOB, ALICE, status = "declined") + ("decidedAt" to DECIDED)
        firestore.put(BOBS_SHARE, declined)

        assertTrue(store.request(FAMILY, BOB).isSuccess)

        assertEquals(
            declined + mapOf("status" to "requested", "requestedAt" to ServerValue.ServerTimestamp),
            firestore.lastSet(BOBS_SHARE)
        )
        assertEquals(1, pushes.queued.size)
    }

    @Test
    fun aRequestAlreadyWaitingWritesAndPushesNothing() = runTest {
        firestore.put(BOBS_SHARE, share(BOB, ALICE, status = "requested"))

        assertTrue(store.request(FAMILY, BOB).isSuccess)

        assertTrue(firestore.writes.isEmpty())
        assertTrue(pushes.queued.isEmpty())
    }

    // ---- the owner answers ----------------------------------------------------------------

    @Test
    fun answerGrantsWithTheModeAndPushes() = runTest {
        signedIn.uid = BOB
        firestore.put(DocumentPath("users", BOB), mapOf("name" to "Bob"))
        val requested = share(BOB, ALICE, status = "requested")
        firestore.put(BOBS_SHARE, requested)

        assertTrue(store.answer(FAMILY, ALICE, ShareMode.BUSY).isSuccess)

        val written = firestore.operations.filterIsInstance<Operation.Set>().single()
        assertTrue(written.inTransaction)
        assertEquals(
            requested + mapOf("status" to "granted", "mode" to "busy", "decidedAt" to ServerValue.ServerTimestamp),
            written.data
        )
        assertEquals(
            listOf(
                ALICE to mapOf(
                    PushPayload.TYPE to PushPayload.CALENDAR_SHARE_ANSWERED,
                    PushPayload.ACTOR to "Bob",
                    PushPayload.FAMILY_ID to FAMILY,
                    PushPayload.SHARE_MODE to "busy"
                )
            ),
            pushes.queued
        )
    }

    @Test
    fun declineRecordsDeclined() = runTest {
        signedIn.uid = BOB
        val requested = share(BOB, ALICE, status = "requested")
        firestore.put(BOBS_SHARE, requested)

        assertTrue(store.answer(FAMILY, ALICE, mode = null).isSuccess)

        val written = firestore.lastSet(BOBS_SHARE)
        assertEquals(requested + mapOf("status" to "declined", "decidedAt" to ServerValue.ServerTimestamp), written)
        assertTrue("mode" !in written && "titlesConsentVersion" !in written)
        assertEquals("declined", pushes.queued.single().second[PushPayload.SHARE_MODE])
        assertEquals(ALICE, pushes.queued.single().first)
    }

    @Test
    fun titlesNeedsTheCurrentConsent() = runTest {
        signedIn.uid = BOB
        firestore.put(BOBS_SHARE, share(BOB, ALICE, status = "requested"))

        val refused = store.answer(FAMILY, ALICE, ShareMode.TITLES)
        val outdated = consentThen(version = 0) { store.answer(FAMILY, ALICE, ShareMode.TITLES) }

        listOf(refused, outdated).forEach { result ->
            val failure = result.exceptionOrNull()
            assertIs<IllegalStateException>(failure)
            assertEquals("titles consent", failure.message)
        }
        assertTrue(firestore.writes.isEmpty())
        assertTrue(pushes.queued.isEmpty())

        firestore.put(BOBS_SHARE, share(BOB, ALICE, status = "granted") + ("mode" to "busy"))
        val widened = store.changeMode(FAMILY, ALICE, ShareMode.TITLES)
        assertEquals("titles consent", widened.exceptionOrNull()?.message)
        assertTrue(firestore.writes.isEmpty())

        val granted = consentThen(version = 1) { store.changeMode(FAMILY, ALICE, ShareMode.TITLES) }
        assertTrue(granted.isSuccess)
        assertEquals("titles", firestore.lastSet(BOBS_SHARE)["mode"])
        assertEquals(1, firestore.lastSet(BOBS_SHARE)["titlesConsentVersion"])
    }

    // ---- the viewer forgets a closed share's layer ----------------------------------------

    @Test
    fun purgeLayerCopyDeletesTheLayerPathAlone() = runTest {
        firestore.put(BOBS_LAYER, mapOf("mode" to "titles"))

        assertTrue(store.purgeLayerCopy(FAMILY, BOB).isSuccess)

        assertEquals(listOf(Operation.Delete(BOBS_LAYER)), firestore.writes)
    }

    @Test
    fun aRefusedPurgeIsAFailureNotAThrow() = runTest {
        firestore.failNext(IllegalStateException("PERMISSION_DENIED"))

        assertTrue(store.purgeLayerCopy(FAMILY, BOB).isFailure)
    }

    // ---- the owner narrows and closes -----------------------------------------------------

    @Test
    fun narrowingDeletesTheLayerInTheSameTransaction() = runTest {
        signedIn.uid = BOB
        val titles = share(BOB, ALICE, status = "granted") + mapOf("mode" to "titles", "titlesConsentVersion" to 1L)
        firestore.put(BOBS_SHARE, titles)
        firestore.put(BOBS_LAYER, mapOf("mode" to "titles"))

        assertTrue(store.changeMode(FAMILY, ALICE, ShareMode.BUSY).isSuccess)

        assertEquals(listOf(Operation.Transaction), firestore.operations.filterIsInstance<Operation.Transaction>())
        assertEquals(
            listOf(
                Operation.Set(
                    BOBS_SHARE,
                    titles - "titlesConsentVersion" +
                        mapOf("mode" to "busy", "decidedAt" to ServerValue.ServerTimestamp),
                    SetMerge.Overwrite,
                    inTransaction = true
                ),
                Operation.Delete(BOBS_LAYER, inTransaction = true)
            ),
            firestore.writes
        )
        assertTrue(firestore.operations.none { it is Operation.Get && it.path == BOBS_LAYER })
        assertNull(firestore.documents[BOBS_LAYER])
        assertTrue(pushes.queued.isEmpty())
    }

    @Test
    fun closeIsAStateAndDeletesTheLayer() = runTest {
        signedIn.uid = BOB
        val busy = share(BOB, ALICE, status = "granted") + mapOf("mode" to "busy", "decidedAt" to DECIDED)
        firestore.put(BOBS_SHARE, busy)
        firestore.put(BOBS_LAYER, mapOf("mode" to "busy"))

        assertTrue(store.close(FAMILY, ALICE).isSuccess)

        val stored = store.observe(FAMILY, BOB).first()
        assertEquals("closed", stored?.status?.wire)
        assertNull(stored?.mode)
        assertEquals(
            listOf(
                Operation.Set(
                    BOBS_SHARE,
                    busy - "mode" + mapOf("status" to "closed", "decidedAt" to ServerValue.ServerTimestamp),
                    SetMerge.Overwrite,
                    inTransaction = true
                ),
                Operation.Delete(BOBS_LAYER, inTransaction = true)
            ),
            firestore.writes
        )
        assertTrue(firestore.operations.none { it is Operation.Get && it.path == BOBS_LAYER })
        assertTrue(pushes.queued.isEmpty())
    }

    // ---- the viewer withdraws or stops ----------------------------------------------------

    @Test
    fun withdrawOrStopDeletes() = runTest {
        firestore.put(BOBS_SHARE, share(BOB, ALICE, status = "granted") + ("mode" to "busy"))

        assertTrue(store.withdrawOrStop(FAMILY, BOB).isSuccess)

        assertEquals(
            listOf(
                Operation.Delete(BOBS_SHARE, inTransaction = true),
                Operation.Delete(BOBS_LAYER, inTransaction = true)
            ),
            firestore.writes
        )
        assertTrue(firestore.operations.contains(Operation.Get(BOBS_SHARE, ReadSource.SERVER)))
    }

    @Test
    fun withdrawingAShareAlreadyGoneIsDone() = runTest {
        assertTrue(store.withdrawOrStop(FAMILY, BOB).isSuccess)

        assertTrue(firestore.writes.isEmpty())
    }

    @Test
    fun aDeclinedShareIsNotTheViewersToDelete() = runTest {
        firestore.put(BOBS_SHARE, share(BOB, ALICE, status = "declined") + ("decidedAt" to DECIDED))

        assertIs<IllegalStateException>(store.withdrawOrStop(FAMILY, BOB).exceptionOrNull())
        assertTrue(firestore.writes.isEmpty())
    }

    @Test
    fun aParentOutsideTheFamilyMovesNothing() = runTest {
        signedIn.uid = "carol"

        assertTrue(store.request(FAMILY, BOB).isFailure)
        assertTrue(firestore.operations.isEmpty())
    }

    // ---- helpers ----------------------------------------------------------------------------

    /** Runs [block] with Bob's profile holding a titles consent at [version]. */
    private suspend fun <T> consentThen(version: Int, block: suspend () -> T): T {
        firestore.put(
            DocumentPath("users", BOB),
            mapOf(
                "name" to "Bob",
                "calendarTitlesConsent" to mapOf("version" to version.toLong(), "grantedAt" to DECIDED)
            )
        )
        return block()
    }

    private fun share(owner: String, viewer: String, status: String): Map<String, Any?> = mapOf(
        "familyId" to FAMILY,
        "ownerUid" to owner,
        "viewerUid" to viewer,
        "familyParents" to listOf(ALICE, BOB),
        "status" to status,
        "requestedAt" to REQUESTED
    )

    private class SignedInAs(var uid: String?) : SignedInUser {
        override fun getCurrentUid(): String? = uid
        override fun getCurrentDisplayName(): String? = null
        override fun getCurrentEmail(): String? = null
        override fun getCurrentPhotoUrl(): String? = null
        override fun observeCurrentUid(): Flow<String?> = flowOf(uid)
        override fun getCurrentAccount(): SignedInAccount? = null
    }

    private class RecordingPushQueue : PushQueue {
        val queued = mutableListOf<Pair<String, Map<String, String>>>()

        override suspend fun queueNotificationForUser(
            targetUserId: String,
            notificationData: Map<String, String>
        ): Result<Unit> {
            queued += targetUserId to notificationData
            return Result.success(Unit)
        }
    }

    private companion object {
        const val ALICE = "alice"
        const val BOB = "bob"
        const val FAMILY = "alice__bob"
        val BOBS_SHARE = DocumentPath("calendar_shares", "alice__bob__bob")
        val BOBS_LAYER = DocumentPath("availability", "alice__bob__bob")
        val REQUESTED = FirestoreTimestamp(seconds = 1_764_000_000, nanoseconds = 0)
        val DECIDED = FirestoreTimestamp(seconds = 1_764_100_000, nanoseconds = 0)
    }
}
