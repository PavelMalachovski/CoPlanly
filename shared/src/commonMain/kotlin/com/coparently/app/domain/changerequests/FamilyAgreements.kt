package com.coparently.app.domain.changerequests

import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.domain.availability.ShareStatus
import com.coparently.app.domain.parentingplan.ParentingPlanComparison
import com.coparently.app.domain.parentingplan.ParentingPlanPair
import com.coparently.app.domain.professionals.ProfessionalGrant
import com.coparently.app.domain.professionals.ProfessionalGrantPolicy
import com.coparently.app.domain.professionals.ProfessionalGrantStatus
import com.coparently.app.domain.support.SupportAgreement

/**
 * The three things beside the requests that need both parents' word (board SW-7), as one family's
 * documents hold them: its child support, its professional grants and both halves of its parenting
 * plan. Nulls and empties while a document has not arrived, or cannot be read.
 *
 * @property support `support_agreements/{familyId}`, item 49 of CLAUDE.md.
 * @property professionals The family's `professional_grants`, item 29.
 * @property plan Both halves of `parenting_plans/{familyId}`, item 21.
 * @property calendarShareRequest `calendar_shares/{familyId}__{me}`: the share of this parent's
 *   own calendar (design 2026-12-04), whatever its state; only a waiting request is placed.
 */
data class FamilyAgreements(
    val support: SupportAgreement? = null,
    val professionals: List<ProfessionalGrant> = emptyList(),
    val plan: ParentingPlanPair? = null,
    val calendarShareRequest: CalendarShare? = null
)

/**
 * This inbox with [agreements] placed in its two waiting sections (board SW-7). Nothing enters the
 * history: an answered proposal or consent is that screen's own record.
 *
 * - **Child support** waits on whoever did not propose it.
 * - **A professional's access** waits on the parent whose consent is missing
 *   ([ProfessionalGrantStatus.WAITING_FOR_YOU]), and on the co-parent while only theirs is
 *   ([ProfessionalGrantStatus.WAITING_FOR_CO_PARENT] with this parent's consent given). An active
 *   or expired grant waits on nobody.
 * - **The parenting plan** waits on this parent alone
 *   ([ParentingPlanComparison.questionsAwaitingYou]).
 * - **A calendar request** (design 2026-12-04) waits on this parent alone: the co-parent asked to
 *   see this parent's calendar ([ShareStatus.REQUESTED], this parent its owner and the family's
 *   other parent its viewer). The viewer's own request is not placed: it is answered elsewhere.
 *
 * Only [scope]'s family counts: a document of another family is ignored, never placed.
 *
 * @param nowMillis The moment a grant's expiry is compared with.
 */
fun RequestInbox.withAgreements(scope: RequestScope, agreements: FamilyAgreements, nowMillis: Long): RequestInbox {
    val me = scope.myUid
    val support = agreements.support?.takeIf { it.familyId == scope.familyId }?.proposal
    val grants = agreements.professionals.filter { it.familyId == scope.familyId }
    val grantsOnMe = grants.filter {
        ProfessionalGrantPolicy.statusFor(it, me, nowMillis) == ProfessionalGrantStatus.WAITING_FOR_YOU
    }
    val grantsOnThem = grants.filter {
        me in it.consents &&
            ProfessionalGrantPolicy.statusFor(it, me, nowMillis) == ProfessionalGrantStatus.WAITING_FOR_CO_PARENT
    }
    val plan = agreements.plan
        ?.let { ParentingPlanComparison.questionsAwaitingYou(it.yours, it.theirs) }
        .orEmpty()
    val calendarShare = agreements.calendarShareRequest?.takeIf { it.asksMeIn(scope) }
    return copy(
        waitingOnMe = waitingOnMe.copy(
            support = support?.takeIf { it.proposedBy != me },
            professionals = grantsOnMe,
            planQuestions = plan,
            calendarShare = calendarShare
        ),
        waitingOnThem = waitingOnThem.copy(
            support = support?.takeIf { it.proposedBy == me },
            professionals = grantsOnThem
        )
    )
}

/** Whether this share is [scope]'s co-parent asking to see this parent's calendar, unanswered. */
private fun CalendarShare.asksMeIn(scope: RequestScope): Boolean {
    val ofThisFamily = familyId == scope.familyId && ownerUid == scope.myUid
    return ofThisFamily && viewerUid == scope.coParentUid && status == ShareStatus.REQUESTED
}
