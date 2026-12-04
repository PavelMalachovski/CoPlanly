package com.coparently.app.domain.availability

/**
 * One event occurrence on the owner's phone, as the publisher sees it.
 *
 * @property visible False for an event waiting for an answer or declined.
 * @property googleFree True for a Google import the owner marked as free time.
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
    val deleted: Boolean
)

/** Decides which of the owner's events make them busy for a viewer (design, "O's phone"). */
object AvailabilitySources {
    private const val SCHOOL = "school"
    private const val GOOGLE = "google"

    /**
     * The busy intervals the viewer of [shareFamilyId] may be shown, sorted and clipped to
     * `[windowFrom, windowTo)`.
     *
     * Kept: the owner's own private events with their titles (a Google import only when
     * [includeGoogle] and not marked free), and shared events of the owner's other families, which
     * the owner created or which are important, untitled. This family's shared events are already
     * on the viewer's calendar and are dropped, as are school hours, waiting, declined and deleted
     * events.
     */
    fun select(
        candidates: List<AvailabilityCandidate>,
        ownerUid: String,
        shareFamilyId: String,
        includeGoogle: Boolean,
        windowFrom: Long,
        windowTo: Long
    ): List<BusyInterval> {
        val out = ArrayList<BusyInterval>()
        for (c in candidates) {
            if (c.deleted || !c.visible || c.eventType == SCHOOL) continue
            val title: String? = if (c.isPrivate) {
                if (c.createdByUid != ownerUid) continue
                if (c.eventType == GOOGLE && (!includeGoogle || c.googleFree)) continue
                c.title
            } else {
                val family = c.familyId
                if (family == null || family == shareFamilyId) continue
                if (c.createdByUid != ownerUid && !c.isImportant) continue
                null
            }
            val start = maxOf(c.startMillis, windowFrom)
            val end = minOf(c.endMillis, windowTo)
            if (end <= start) continue
            out.add(BusyInterval(start, end, title))
        }
        return out.sortedWith(compareBy({ it.startMillis }, { it.endMillis }))
    }
}
