package com.coparently.app.data.billing

import com.coparently.app.data.family.FamilyViewSource
import com.coparently.app.data.platform.logger
import com.coparently.app.data.remote.firebase.DocumentPath
import com.coparently.app.data.remote.firebase.FirestoreClient
import com.coparently.app.data.remote.firebase.StoredDocument
import com.coparently.app.domain.billing.Entitlement
import com.coparently.app.domain.billing.EntitlementRule
import com.coparently.app.domain.billing.FamilyBilling
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Whether the family on screen may create and change (the family subscription; spec §8). One
 * listener on that family's `family_billing` document, re-evaluated every [tick] so a trial ends on
 * screen when it ends, not at the next write.
 *
 * Fails open: a document that has not arrived, or a listener that failed, reads
 * [Entitlement.Unknown], which is open — the server's gates (`assertFamilyEntitledImpl`) and the
 * next read settle it. With billing off ([BillingSwitch]) or no family on screen, everything reads
 * [Entitlement.Solo].
 */
class FamilyEntitlementSource internal constructor(
    private val firestore: FirestoreClient,
    private val familyView: FamilyViewSource,
    private val switch: BillingSwitch,
    private val clock: Clock,
    private val tick: Duration
) {

    /** The one Koin builds: the system clock, re-evaluated every minute. */
    constructor(firestore: FirestoreClient, familyView: FamilyViewSource, switch: BillingSwitch) :
        this(firestore, familyView, switch, Clock.System, 1.minutes)

    /** The family on screen's entitlement, following every switch. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun onScreen(): Flow<Entitlement> {
        if (!switch.enabled()) return flowOf(Entitlement.Solo)
        return familyView.observe()
            .map { it.onScreen }
            .distinctUntilChanged()
            .flatMapLatest { familyId -> if (familyId == null) flowOf(Entitlement.Solo) else watch(familyId) }
            .distinctUntilChanged()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun watch(familyId: String): Flow<Entitlement> =
        firestore.observe(DocumentPath(FamilyBillingDocument.COLLECTION, familyId))
            .map<StoredDocument, Reading> { Reading.Read(FamilyBillingDocument.read(it)) }
            .catch { failure ->
                logger.w(TAG, "family billing listener failed", failure)
                emit(Reading.Failed)
            }
            .flatMapLatest { reading -> ticking(reading) }

    private fun ticking(reading: Reading): Flow<Entitlement> = flow {
        while (true) {
            emit(evaluate(reading))
            delay(tick)
        }
    }

    private fun evaluate(reading: Reading): Entitlement = when (reading) {
        Reading.Failed -> Entitlement.Unknown
        is Reading.Read -> EntitlementRule.evaluate(reading.billing, paired = true, nowMillis = nowMillis())
    }

    /** One family's entitlement, read once; [Entitlement.Solo] for none or with billing off. */
    suspend fun of(familyId: String?): Entitlement {
        if (!switch.enabled() || familyId.isNullOrBlank()) return Entitlement.Solo
        val billing: FamilyBilling? = try {
            FamilyBillingDocument.read(firestore.get(DocumentPath(FamilyBillingDocument.COLLECTION, familyId)))
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception
        ) {
            logger.w(TAG, "family billing read failed", e)
            return Entitlement.Unknown
        }
        return EntitlementRule.evaluate(billing, paired = true, nowMillis = nowMillis())
    }

    /**
     * Whether every family of the parent is locked, for work that runs on its own in the
     * background (a school or calendar import): false with no family at all, or while one of them
     * may still create.
     */
    suspend fun everyFamilyLocked(): Boolean {
        if (!switch.enabled()) return false
        val view = familyView.observe().first()
        val families = setOfNotNull(view.onScreen) + view.others
        if (families.isEmpty()) return false
        return families.all { of(it) is Entitlement.Locked }
    }

    private fun nowMillis(): Long = clock.now().toEpochMilliseconds()

    private sealed interface Reading {
        data class Read(val billing: FamilyBilling?) : Reading
        data object Failed : Reading
    }

    private companion object {
        const val TAG = "FamilyEntitlement"
    }
}
