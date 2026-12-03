package com.coparently.app.data.billing

import app.cash.turbine.test
import com.coparently.app.data.family.FamilyView
import com.coparently.app.data.family.FamilyViewSource
import com.coparently.app.data.remote.firebase.DocumentPath
import com.coparently.app.data.remote.firebase.FirestoreClient
import com.coparently.app.data.remote.firebase.FirestoreTimestamp
import com.coparently.app.data.remote.firebase.StoredDocument
import com.coparently.app.domain.billing.Entitlement
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class FamilyEntitlementSourceTest {

    private val start = 1_800_000_000_000L
    private val ab = "a__b"
    private val ac = "a__c"

    private fun view(onScreen: String?, others: Set<String> = emptySet()) =
        FamilyView(me = "a", onScreen = onScreen, others = others)

    private fun doc(id: String, trialEndsAt: Long?, comped: Boolean = false): StoredDocument =
        StoredDocument(
            id,
            trialEndsAt?.let {
                mapOf(
                    "members" to id.split("__"),
                    "trialEndsAt" to FirestoreTimestamp.fromEpochMillis(it),
                    "comped" to comped,
                    "subscription" to null
                )
            }
        )

    private fun TestScope.clock(): Clock = object : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(start + testScheduler.currentTime)
    }

    private fun TestScope.source(
        views: kotlinx.coroutines.flow.Flow<FamilyView>,
        docs: Map<String, StoredDocument>,
        enabled: Boolean = true
    ): FamilyEntitlementSource {
        val firestore = mockk<FirestoreClient>()
        every { firestore.observe(any<DocumentPath>()) } answers {
            val path = firstArg<DocumentPath>()
            flowOf(docs[path.id] ?: StoredDocument(path.id, null))
        }
        coEvery { firestore.get(any<DocumentPath>(), any()) } answers {
            val path = firstArg<DocumentPath>()
            docs[path.id] ?: StoredDocument(path.id, null)
        }
        val familyView = mockk<FamilyViewSource>()
        every { familyView.observe() } returns views
        return FamilyEntitlementSource(firestore, familyView, BillingSwitch { enabled }, clock(), 1.minutes)
    }

    @Test
    fun switchOffIsSolo() = runTest {
        source(flowOf(view(ab)), mapOf(ab to doc(ab, start - 1)), enabled = false).onScreen().test {
            assertEquals(Entitlement.Solo, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun noFamilyOnScreenIsSolo() = runTest {
        source(flowOf(view(null)), emptyMap()).onScreen().test {
            assertEquals(Entitlement.Solo, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun aMissingDocumentIsUnknown() = runTest {
        source(flowOf(view(ab)), emptyMap()).onScreen().test {
            assertEquals(Entitlement.Unknown, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun aFailingListenerIsUnknown() = runTest {
        val firestore = mockk<FirestoreClient>()
        every { firestore.observe(any<DocumentPath>()) } returns flow { throw IllegalStateException("denied") }
        val familyView = mockk<FamilyViewSource>()
        every { familyView.observe() } returns flowOf(view(ab))
        FamilyEntitlementSource(firestore, familyView, BillingSwitch { true }, clock(), 1.minutes).onScreen().test {
            assertEquals(Entitlement.Unknown, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun stateFollowsTheFamilyOnScreen() = runTest {
        val views = MutableStateFlow(view(ab, setOf(ac)))
        val docs = mapOf(ab to doc(ab, start - 1), ac to doc(ac, start + 1_000_000))
        source(views, docs).onScreen().test {
            assertTrue(awaitItem() is Entitlement.Locked)
            views.value = view(ac, setOf(ab))
            assertTrue(awaitItem() is Entitlement.Trial)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun aTrialTurnsLockedWhenTheMinutePassesTheEnd() = runTest {
        source(flowOf(view(ab)), mapOf(ab to doc(ab, start + 90_000))).onScreen().test {
            assertTrue(awaitItem() is Entitlement.Trial)
            assertTrue(awaitItem() is Entitlement.Locked)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun everyFamilyLockedIsFalseWhileOneFamilyIsInTrial() = runTest {
        val docs = mapOf(ab to doc(ab, start - 1), ac to doc(ac, start + 1_000_000))
        assertFalse(source(flowOf(view(ab, setOf(ac))), docs).everyFamilyLocked())
        val locked = mapOf(ab to doc(ab, start - 1), ac to doc(ac, start - 1))
        assertTrue(source(flowOf(view(ab, setOf(ac))), locked).everyFamilyLocked())
        assertFalse(source(flowOf(view(null)), emptyMap()).everyFamilyLocked())
    }

    @Test
    fun ofReadsOneFamily() = runTest {
        val docs = mapOf(ab to doc(ab, start - 1, comped = true))
        assertEquals(Entitlement.Comped, source(flowOf(view(ab)), docs).of(ab))
        assertEquals(Entitlement.Solo, source(flowOf(view(ab)), docs).of(null))
    }
}
