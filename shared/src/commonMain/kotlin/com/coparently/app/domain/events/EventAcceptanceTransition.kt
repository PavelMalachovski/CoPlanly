package com.coparently.app.domain.events

import com.coparently.app.domain.model.Event
import kotlinx.datetime.LocalDateTime

/**
 * Who may say yes to an event created for them, and when the question is asked at all.
 *
 * Pure functions over an [Event], returning a new one — the same shape
 * `CustodyProposalTransition` and `DayOverrideTransition` use, and for the same reason: the rule
 * that makes this an agreement rather than an imposition is testable without Firestore, Room or a
 * coroutine.
 *
 * Every function returns a [Result] rather than throwing or silently no-oping. A refused
 * transition is a real outcome the UI has to show, and a silent no-op is the invisible change this
 * whole family of features exists to remove.
 */
object EventAcceptanceTransition {

    /**
     * Whether [event] should be created [EventAcceptance.PENDING] rather than
     * [EventAcceptance.NOT_REQUIRED].
     *
     * True whenever the account is paired and the event is not private: **every shared event a
     * parent adds waits for the other parent's yes or no, on any day** (owner decision, 9 December
     * 2026, after the meeting with Zuzana, reversing two earlier rules: only an event on the other
     * parent's day used to wait, and an event marked important never did). The important mark
     * itself left the form the same day; [Event.isImportant] is only carried for older builds.
     *
     * The two exceptions are safety, not policy:
     *
     * - **A private event never reaches Firestore** — `EventRepositoryImpl` and `SyncService` both
     *   filter it — so the co-parent could not answer it even in principle.
     * - **An unpaired account has nobody to ask.**
     *
     * An import (the school's, written quietly) is not asked about either; that is the
     * repository's decision, which calls this only for a parent's own save.
     *
     * @param event The event about to be created.
     * @param partnerUid The co-parent's uid, or null/blank when unpaired.
     */
    fun required(event: Event, partnerUid: String?): Boolean =
        !partnerUid.isNullOrBlank() && !event.isPrivate

    /**
     * Takes up an event created for this parent. From here it behaves like any other event.
     *
     * The creator may not accept on the recipient's behalf — that is precisely the unilateral
     * addition this feature replaces, arriving through the new door instead of the old one.
     */
    fun accept(event: Event, byUid: String?, at: LocalDateTime): Result<Event> =
        event.decidableBy(byUid).map {
            it.copy(
                acceptance = EventAcceptance.ACCEPTED,
                acceptedBy = byUid,
                acceptedAt = at,
                updatedAt = at,
                lastModifiedBy = byUid,
                syncedToFirestore = false
            )
        }

    /**
     * Turns an event down. It stays [EventAcceptance.DECLINED] rather than being deleted: the
     * creator needs to know the answer was no, and an event that silently vanished would read as
     * a bug.
     */
    fun decline(event: Event, byUid: String?, at: LocalDateTime): Result<Event> =
        event.decidableBy(byUid).map {
            it.copy(
                acceptance = EventAcceptance.DECLINED,
                acceptedBy = byUid,
                acceptedAt = at,
                updatedAt = at,
                lastModifiedBy = byUid,
                syncedToFirestore = false
            )
        }

    /**
     * Authorises the creator to withdraw an event still waiting for an answer.
     *
     * **Withdrawing deletes the row**, and the returned [Event] is the row to delete — this
     * function exists to answer "may they?", and to carry the refusal reason when they may not.
     * There is no `WITHDRAWN` status because there is nothing for one to mean: the recipient never
     * agreed to the event, so nothing about it is worth keeping, and a fifth enum member would
     * have to be filtered out of every view that already filters the other two.
     *
     * An already-answered event cannot be withdrawn. Deleting it would erase the co-parent's
     * answer from under them, which is the silent change this package exists to prevent.
     */
    fun cancel(event: Event, byUid: String?): Result<Event> {
        if (!event.acceptance.isPending) {
            return Result.failure(
                IllegalStateException("This event is not waiting for an answer")
            )
        }
        return if (event.createdByFirebaseUid != null && event.createdByFirebaseUid == byUid) {
            Result.success(event)
        } else {
            Result.failure(
                IllegalStateException("Only the parent who created it may withdraw it")
            )
        }
    }

    /**
     * This event, if [uid] is entitled to answer it — which its creator never is, and which
     * nobody is once it has been answered or was never in question.
     */
    private fun Event.decidableBy(uid: String?): Result<Event> {
        if (!acceptance.isPending) {
            return Result.failure(
                IllegalStateException("This event is not waiting for an answer")
            )
        }
        if (uid.isNullOrBlank()) {
            return Result.failure(IllegalStateException("No signed-in parent to answer with"))
        }
        return if (createdByFirebaseUid == uid) {
            Result.failure(
                IllegalStateException("A parent may not accept their own event for the other")
            )
        } else {
            Result.success(this)
        }
    }
}
