package com.coparently.app.data.requests

import com.coparently.app.data.availability.AvailabilityFlags
import com.coparently.app.data.availability.CalendarShareStore
import com.coparently.app.data.platform.logger
import com.coparently.app.data.repository.ParentingPlanRepository
import com.coparently.app.data.support.SupportAgreementStore
import com.coparently.app.data.support.SupportRead
import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.domain.changerequests.FamilyAgreements
import com.coparently.app.domain.changerequests.RequestScope
import com.coparently.app.domain.parentingplan.ParentingPlanPair
import com.coparently.app.domain.professionals.ProfessionalGrant
import com.coparently.app.domain.repository.ProfessionalRepository
import com.coparently.app.domain.support.SupportAgreement
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/**
 * One family's child support, professional grants and parenting plan (board SW-7), and the share of
 * this parent's own calendar (design 2026-12-04): what the Requests inbox places beside the requests
 * ([com.coparently.app.domain.changerequests.withAgreements]).
 *
 * Each is read for [RequestScope.familyId] alone — the support, plan and calendar share documents by
 * that id, the grants kept to it — so another family's can never be placed. Each starts empty and
 * turns empty when its listener fails: the requests are never held back by these four. With
 * [AvailabilityFlags.sharing] off the calendar share is not listened to at all.
 */
class FamilyAgreementsSource(
    private val supportStore: SupportAgreementStore,
    private val professionalRepository: ProfessionalRepository,
    private val planRepository: ParentingPlanRepository,
    private val calendarShareStore: CalendarShareStore,
    private val availabilityFlags: AvailabilityFlags
) {

    /** [scope]'s family's four documents, live; an empty [FamilyAgreements] at once. */
    fun observe(scope: RequestScope): Flow<FamilyAgreements> = combine(
        supportStore.observe(scope.familyId)
            .map { (it as? SupportRead.Known)?.agreement }
            .orEmptyOnFailure<SupportAgreement?>(null, "child support"),
        professionalRepository.observeFamilyGrants()
            .map { grants -> grants.filter { it.familyId == scope.familyId } }
            .orEmptyOnFailure<List<ProfessionalGrant>>(emptyList(), "professional grants"),
        planRepository.observe(scope.familyId, scope.myUid)
            .orEmptyOnFailure<ParentingPlanPair?>(null, "parenting plan"),
        myCalendarShare(scope)
    ) { support, grants, plan, calendarShare -> FamilyAgreements(support, grants, plan, calendarShare) }
        .distinctUntilChanged()

    /** `calendar_shares/{familyId}__{me}`, the share of this parent's calendar, by id. */
    private fun myCalendarShare(scope: RequestScope): Flow<CalendarShare?> =
        if (!availabilityFlags.sharing) {
            flowOf(null)
        } else {
            calendarShareStore.observe(scope.familyId, scope.myUid)
                .orEmptyOnFailure<CalendarShare?>(null, "calendar share")
        }

    private fun <T> Flow<T>.orEmptyOnFailure(empty: T, what: String): Flow<T> =
        catch { e ->
            if (e is CancellationException) throw e
            logger.w(TAG, "The family's $what could not be read for the requests", e)
            emit(empty)
        }.onStart { emit(empty) }

    private companion object {
        const val TAG = "FamilyAgreementsSource"
    }
}
