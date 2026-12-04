package com.coparently.app.data.family

import com.coparently.app.data.availability.AvailabilityFlags
import com.coparently.app.data.availability.CalendarShareStore
import com.coparently.app.data.remote.firebase.FirestoreParentingPlanDataSource
import com.coparently.app.data.support.SupportAgreementStore
import com.coparently.app.domain.repository.ProfessionalRepository

/**
 * The listeners [OtherFamiliesSignals] adds per other family for board SW-7 — child support,
 * professional grants and the parenting plan — and for a calendar request (design 2026-12-04), each
 * read for one family by its id.
 *
 * @property supportStore `support_agreements/{familyId}`, by id.
 * @property professionalRepository The family's grants naming this parent, keyed by family.
 * @property planDataSource `parenting_plans/{familyId}`, by id.
 * @property calendarShareStore `calendar_shares/{familyId}__{me}`, by id (the rule grants `get`).
 * @property availabilityFlags Whether calendar sharing is in this build; off, it is not listened to.
 */
class AgreementSignalSources(
    val supportStore: SupportAgreementStore,
    val professionalRepository: ProfessionalRepository,
    val planDataSource: FirestoreParentingPlanDataSource,
    val calendarShareStore: CalendarShareStore,
    val availabilityFlags: AvailabilityFlags
)
