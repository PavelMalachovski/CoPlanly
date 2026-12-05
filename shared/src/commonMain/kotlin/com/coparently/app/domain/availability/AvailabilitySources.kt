package com.coparently.app.domain.availability

/**
 * One event occurrence on the owner's phone, as the publisher sees it.
 *
 * @property visible False for an event waiting for an answer or declined.
 * @property googleFree True for a Google import the owner marked as free time.
 * @property fromGoogle True for a Google import: the phone-only `events.availability` mark the
 *   import writes (`busy` or `free`), never the event type, which the parent may edit in the form.
 * @property deleted True for a tombstone.
 */
data class AvailabilityCandidate(
    val startMillis: Long,
    val endMillis: Long,
    val title: String,
    val isPrivate: Boolean,
    val createdByUid: String?,
    val familyId: String?,
    val eventType: String,
    val isImportant: Boolean,
    val visible: Boolean,
    val googleFree: Boolean,
    val fromGoogle: Boolean,
    val deleted: Boolean
)

/**
 * What a layer is built for.
 *
 * @property ownerUid Whose calendar it is.
 * @property shareFamilyId The family the viewer shares with the owner.
 * @property includeGoogle Whether Google imports count.
 * @property windowFrom Start of the published window, epoch millis.
 * @property windowTo End of the published window, epoch millis, exclusive.
 */
data class AvailabilityScope(
    val ownerUid: String,
    val shareFamilyId: String,
    val includeGoogle: Boolean,
    val windowFrom: Long,
    val windowTo: Long
)

/** Decides which of the owner's events make them busy for a viewer (design, "O's phone"). */
object AvailabilitySources {
    private const val SCHOOL = "school"

    /**
     * The busy intervals the viewer of [AvailabilityScope.shareFamilyId] may be shown, sorted and
     * clipped to the scope's window.
     *
     * Kept: the owner's own private events with their titles (only those stamped with her uid: a
     * legacy private row with no creator stamp never counts, CLAUDE.md item 16, since on a phone
     * older than the account-switch guard it may be another account's), and shared events of the owner's
     * other families, which the owner created or which are important, untitled. A Google import
     * counts on either path only when [AvailabilityScope.includeGoogle] is on and it is not marked
     * free. This family's shared events are already on the viewer's calendar and are dropped, as
     * are school hours, waiting, declined and deleted events. A Google import the owner marked free (or declined) is
     * never busy, on any path: not even once it has been made a shared event of another family.
     */
    fun select(candidates: List<AvailabilityCandidate>, scope: AvailabilityScope): List<BusyInterval> =
        candidates
            .filter { it.counts(scope) }
            .mapNotNull { clip(it, scope) }
            .sortedWith(compareBy({ it.startMillis }, { it.endMillis }))

    private fun AvailabilityCandidate.counts(scope: AvailabilityScope): Boolean {
        if (isGone || isNeverBusy || isGoogleLeftOut(scope)) return false
        return if (isPrivate) isOwnPrivate(scope) else isOtherFamilyCommitment(scope)
    }

    /**
     * A Google import while [AvailabilityScope.includeGoogle] is off: left out on every path, the
     * owner's private events and another family's shared ones alike, so no path can forget the flag.
     * Known by [AvailabilityCandidate.fromGoogle], so an import whose type the parent edited stays out.
     */
    private fun AvailabilityCandidate.isGoogleLeftOut(scope: AvailabilityScope): Boolean =
        fromGoogle && !scope.includeGoogle

    /** A tombstone, or an event waiting for an answer or declined. */
    private val AvailabilityCandidate.isGone: Boolean get() = deleted || !visible

    /** A Google import marked free, or school hours: never busy, on any path. */
    private val AvailabilityCandidate.isNeverBusy: Boolean get() = googleFree || eventType == SCHOOL

    private fun AvailabilityCandidate.isOwnPrivate(scope: AvailabilityScope): Boolean =
        createdByUid == scope.ownerUid

    private fun AvailabilityCandidate.isOtherFamilyCommitment(scope: AvailabilityScope): Boolean {
        val family = familyId ?: return false
        return family != scope.shareFamilyId && (createdByUid == scope.ownerUid || isImportant)
    }

    private fun clip(c: AvailabilityCandidate, scope: AvailabilityScope): BusyInterval? {
        val start = maxOf(c.startMillis, scope.windowFrom)
        val end = minOf(c.endMillis, scope.windowTo)
        if (end <= start) return null
        return BusyInterval(start, end, if (c.isPrivate) c.title else null)
    }
}
