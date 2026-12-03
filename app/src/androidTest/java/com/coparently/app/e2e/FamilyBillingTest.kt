package com.coparently.app.e2e

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.coparently.app.domain.billing.EntitlementRule
import com.coparently.app.domain.family.FamilyKey
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The family subscription's trial on two phones (docs/superpowers/specs/2026-12-03-family-
 * subscription-design.md), with `BILLING_ENABLED=true` from `functions/.env.demo-coplanly`.
 *
 * What it proves:
 * - **The trial starts when the pair forms**: `onFamilyCreated` writes `family_billing/{familyId}`
 *   with both parents as members and a trial of exactly fourteen days, not comped and unpaid.
 * - **Both parents read it, by id**, as the rules allow a member.
 * - **A third account reads nothing.**
 *
 * What it cannot: a Play purchase (no emulator for the Play Developer API; billing-play.test.js
 * covers it against a fake) and the paywall as drawn.
 */
@RunWith(AndroidJUnit4::class)
class FamilyBillingTest : TwoParentTest() {

    private val familyId get() = FamilyKey.of(alice.uid, bob.uid)

    @Test
    fun bothParentsReadAFourteenDayTrialFromThePairing() = runBlocking<Unit> {
        EmulatorEnvironment.step("billing: the server writes the family's trial when the pair forms")
        val onAlice = awaitBilling(alice)
        val started = (onAlice.get("trialStartedAt") as Timestamp).toDate().time
        val ends = (onAlice.get("trialEndsAt") as Timestamp).toDate().time
        assertEquals(EntitlementRule.TRIAL_MILLIS, ends - started)
        assertEquals(listOf(alice.uid, bob.uid).sorted(), onAlice.get("members"))
        assertEquals(false, onAlice.getBoolean("comped"))
        assertEquals(null, onAlice.get("subscription"))

        EmulatorEnvironment.step("billing: Bob reads the same trial")
        val onBob = awaitBilling(bob)
        assertEquals(ends, (onBob.get("trialEndsAt") as Timestamp).toDate().time)
    }

    @Test
    fun aStrangerCannotReadTheFamilysBilling() = runBlocking<Unit> {
        awaitBilling(alice)
        val carol = newParent("Carol")

        EmulatorEnvironment.step("billing: Carol tries to read the family's billing document")
        val failure = runCatching {
            carol.firestore.document("family_billing/$familyId").get().await()
        }.exceptionOrNull()
        assertTrue(
            "a stranger's read of family_billing was not refused (got $failure)",
            failure is FirebaseFirestoreException &&
                failure.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
        )
    }

    @Test
    fun noParentCanWriteTheFamilysBilling() = runBlocking<Unit> {
        awaitBilling(alice)

        EmulatorEnvironment.step("billing: Alice tries to mark her own family comped")
        assertFalse(
            "a parent's write to family_billing must be refused",
            runCatching {
                alice.firestore.document("family_billing/$familyId").update("comped", true).await()
            }.isSuccess
        )
    }

    /**
     * The billing document as [reader] reads it from the server, once the trigger has written it.
     * Until then the read is refused (the rule reads `members` from a document that is not there
     * yet), so a refusal is waited out like a missing document.
     */
    private suspend fun awaitBilling(reader: EmulatorParent): DocumentSnapshot =
        withTimeout(EmulatorParent.WAIT_MS) {
            var snapshot: DocumentSnapshot? = null
            while (snapshot == null) {
                snapshot = runCatching {
                    reader.firestore.document("family_billing/$familyId").get(Source.SERVER).await()
                }.getOrNull()?.takeIf { it.exists() }
                if (snapshot == null) delay(POLL_MS)
            }
            snapshot
        }

    private companion object {
        const val POLL_MS = 500L
    }
}
