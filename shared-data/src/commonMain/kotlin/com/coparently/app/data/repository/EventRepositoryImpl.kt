@file:OptIn(InternalSharedApi::class)

package com.coparently.app.data.repository

import com.coparently.app.data.availability.AvailabilityRefresh
import com.coparently.app.data.family.inFamilyOnScreen
import com.coparently.app.data.family.placementFamilyId
import com.coparently.app.data.local.dao.EventDao
import com.coparently.app.data.local.dao.UserDao
import com.coparently.app.data.local.entity.EventEntity
import com.coparently.app.data.platform.logger
import com.coparently.app.data.remote.firebase.FirestoreEventDataSource
import com.coparently.app.data.remote.firebase.PushPayload
import com.coparently.app.data.remote.firebase.PushQueue
import com.coparently.app.data.remote.firebase.SignedInUser
import com.coparently.app.data.sync.EventDocument
import com.coparently.app.data.sync.Tombstone
import com.coparently.app.data.versions.EventVersionDocument
import com.coparently.app.data.versions.EventVersionRecorder
import com.coparently.app.domain.InternalSharedApi
import com.coparently.app.domain.activity.ActivityAnnouncement
import com.coparently.app.domain.activity.ActivityAnnouncer
import com.coparently.app.domain.activity.ActivityEntityType
import com.coparently.app.domain.activity.ActivityKind
import com.coparently.app.domain.events.CalendarVisibility
import com.coparently.app.domain.events.EventAcceptance
import com.coparently.app.domain.events.EventAcceptanceTransition
import com.coparently.app.domain.events.EventTimestamp
import com.coparently.app.domain.family.FamilyAudience
import com.coparently.app.domain.family.FamilyKey
import com.coparently.app.domain.family.FamilyMemberRef
import com.coparently.app.domain.family.FamilySlotsSource
import com.coparently.app.domain.model.Event
import com.coparently.app.domain.repository.EventRepository
import com.coparently.app.domain.serialization.StoredJson
import com.coparently.app.domain.time.IsoText
import com.coparently.app.domain.versions.EventVersionKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDateTime
import kotlin.time.Clock

/**
 * Implementation of EventRepository.
 * Maps between domain models (Event) and data layer entities (EventEntity).
 * Integrates Firebase Firestore for multi-user sync.
 *
 * Private events (isPrivate = true) are never pushed to Firestore, so they
 * stay visible only on the creator's device.
 */
// LongParameterList: one more sender, the important-event push (21 October 2026), and the calendar
// share's refresh (December 2026). TooManyFunctions:
// one override per repository question plus their private steps (the grid's range, December 2026);
// splitting the class would split the one place the events wire form is written.
@Suppress("LongParameterList", "TooManyFunctions")
class EventRepositoryImpl(
    private val eventDao: EventDao,
    private val userDao: UserDao,
    private val firebaseAuthService: SignedInUser,
    private val firestoreEventDataSource: FirestoreEventDataSource,
    private val activityAnnouncer: ActivityAnnouncer,
    private val eventVersionRecorder: EventVersionRecorder,
    private val fcmService: PushQueue,
    private val familySlots: FamilySlotsSource = FamilySlotsSource.None,
    // After every write, so the owner's calendar share is published again (debounced by the
    // graph's binding). A default, because the e2e parents and the R8 probe build this by hand.
    private val availabilityRefresh: AvailabilityRefresh = AvailabilityRefresh { }
) : EventRepository {

    /**
     * Every event this phone holds for the family on screen. A parent in two families sees one at
     * a time; the records of the other live family stay out ([inFamilyOnScreen]), and so does
     * every list read below.
     */
    override fun getAllEvents(): Flow<List<Event>> {
        return getAllEventsInEveryFamily().inFamilyOnScreen(
            firebaseAuthService,
            userDao,
            creatorOf = { it.createdByFirebaseUid }
        ) { it.placementFamilyId }
    }

    override fun getAllEventsInEveryFamily(): Flow<List<Event>> =
        eventDao.getAllEvents().map { entities -> entities.map { it.toDomain() } }

    /**
     * Every event in the range, recurring ones expanded into their occurrences — minus the ones
     * no calendar view may draw.
     *
     * The filter lives here because this is the query the month grid, the week view and the day
     * view all read from, so one rule covers every view rather than three that can disagree.
     * CLAUDE.md already requires range queries to go through this function; [CalendarVisibility]
     * is what it now enforces.
     *
     * Recurring masters are filtered **before** expansion. Occurrences share their master's id
     * and carry nothing of their own, so a series waiting on the co-parent produces no
     * occurrences at all rather than a set that has to be filtered again afterwards.
     */
    override fun getEventsByDateRange(start: LocalDateTime, end: LocalDateTime): Flow<List<Event>> =
        eventsInRange(start, end, CalendarVisibility::visible)

    /** The grid's range: waiting events included, which it hatches (`CalendarVisibility.drawnForParents`). */
    override fun getCalendarEventsByDateRange(start: LocalDateTime, end: LocalDateTime): Flow<List<Event>> =
        eventsInRange(start, end, CalendarVisibility::drawnForParents)

    /**
     * The calendar share's range: every family's events, waiting and declined ones included —
     * `AvailabilitySources` reads the acceptance itself. Tombstones stay out, as in every range
     * query (the DAO's own `deletedAtMillis IS NULL`).
     */
    override fun getEventsByDateRangeInEveryFamily(start: LocalDateTime, end: LocalDateTime): Flow<List<Event>> =
        eventsInRangeInEveryFamily(start, end) { it }

    private fun eventsInRange(
        start: LocalDateTime,
        end: LocalDateTime,
        drawn: (List<Event>) -> List<Event>
    ): Flow<List<Event>> =
        eventsInRangeInEveryFamily(start, end, drawn).inFamilyOnScreen(
            firebaseAuthService,
            userDao,
            creatorOf = { it.createdByFirebaseUid }
        ) { it.placementFamilyId }

    private fun eventsInRangeInEveryFamily(
        start: LocalDateTime,
        end: LocalDateTime,
        drawn: (List<Event>) -> List<Event>
    ): Flow<List<Event>> {
        // Non-recurring events matched by the query + recurring events expanded
        // into their occurrences within the range.
        return kotlinx.coroutines.flow.combine(
            eventDao.getSingleEventsByDateRange(start, end),
            eventDao.getRecurringEventsStartedBefore(end)
        ) { single, recurring ->
            val singleEvents = drawn(single.map { it.toDomain() })
            val occurrences = com.coparently.app.domain.usecase.RecurrenceExpander.expandAll(
                drawn(recurring.map { it.toDomain() }),
                start,
                end
            )
            (singleEvents + occurrences).sortedBy { it.startDateTime }
        }
    }

    /** One day's events, filtered by the same rule as the range query. */
    override fun getEventsByDate(date: LocalDateTime): Flow<List<Event>> {
        return eventDao.getEventsByDate(date).map { entities ->
            CalendarVisibility.visible(entities.map { it.toDomain() })
        }.inFamilyOnScreen(
            firebaseAuthService,
            userDao,
            creatorOf = { it.createdByFirebaseUid }
        ) { it.placementFamilyId }
    }

    override suspend fun getEventById(id: String): Event? {
        // `EventDao.getEventById` deliberately returns pending tombstones — the sync and delete
        // paths need to tell "deleted here" apart from "never existed". A caller asking on a
        // user's behalf wants neither: to them the event is gone.
        return eventDao.getEventById(id)?.takeIf { it.deletedAtMillis == null }?.toDomain()
    }

    override suspend fun fetchRemoteEvent(id: String): Event? {
        val data = try {
            firestoreEventDataSource.getEventById(id)
        } catch (e: CancellationException) {
            throw e
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            logger.w(TAG, "Fetching event $id from Firestore failed", e)
            return null
        } ?: return null

        // A tombstone is answered from the raw document, before parsing, exactly as the sync
        // path does: the co-parent deleted this event, so materialising it here would put a
        // cancelled event back on the calendar.
        if (Tombstone.isDeleted(data)) return null

        val entity = runCatching { EventDocument.toEntity(data) }.getOrElse { cause ->
            logger.w(TAG, "Event $id could not be read from its document", cause)
            return null
        }

        // Never over a pending local deletion — that is this device's own delete, still queued.
        if (eventDao.getEventById(id)?.deletedAtMillis != null) return null

        eventDao.insertEvent(entity)
        return entity.toDomain()
    }

    override suspend fun insertEvent(event: Event, announce: Boolean) {
        val signedInUid = firebaseAuthService.getCurrentUid()
        // `createdByFirebaseUid` records who created the event, not whether it ever synced —
        // it must be stamped here, unconditionally, rather than only inside the sync branch
        // below. A private event is never synced by design, and an offline device or a failed
        // sync leaves `syncedToFirestore` false indefinitely; either way the old code left the
        // field null forever. That field is also what scopes `ParentSlotMigrator`'s re-stamp
        // (`WHERE createdByFirebaseUid = :myUid`), so a null row could never be found once
        // pairing moved this device to a different slot — private events were the worst case,
        // since they get no second chance from a later sync to pick up the stamp.
        val stamped = if (signedInUid != null) {
            event.copy(
                createdByFirebaseUid = event.createdByFirebaseUid ?: signedInUid,
                // Which relationship this event belongs to, and therefore who may see it.
                // Stamped here for the same reason `createdByFirebaseUid` is: a private event
                // is never synced, and an offline device leaves `syncedToFirestore` false
                // indefinitely, so a field only written on the sync path is a field that stays
                // null forever on exactly the rows that most need it. Null while unpaired —
                // the event is this parent's alone until there is somebody to share it with.
                familyId = event.familyId
                    ?: FamilyKey.orNull(
                        signedInUid,
                        userDao.getUserById(signedInUid)?.partnerId
                    )
            )
        } else {
            event
        }.let { withAcceptance(it, signedInUid) }
        eventDao.insertEvent(stamped.toEntity())
        refreshAvailability()

        if (signedInUid != null && !stamped.isPrivate) {
            val audience = shareTargets(stamped, signedInUid, signedInUid)
            val document = stamped.toFirestoreMap(signedInUid, audience)
            // Queued before the upload, so the revision survives an upload that never lands.
            recordVersion(stamped, EventVersionKind.CREATED, signedInUid, audience, document)

            if (!stamped.syncedToFirestore) {
                val uploaded = firestoreEventDataSource.insertEvent(stamped.id, document)

                // Synced only once the write has landed. Marking it regardless took a refused or
                // offline create out of `getUnsyncedEvents()` for good, so the co-parent never
                // received the event and nothing on this phone said so.
                if (uploaded.isSuccess) {
                    val syncedEvent = stamped.copy(
                        syncedToFirestore = true,
                        createdByFirebaseUid = signedInUid,
                        sharedWith = audience
                    )
                    eventDao.updateEvent(syncedEvent.toEntity())
                } else {
                    logger.w(TAG, "Event ${stamped.id} not uploaded; it stays queued", uploaded.exceptionOrNull())
                }
            }
        }

        if (announce) {
            val told = announceToCoParent(stamped, ActivityKind.EVENT_CREATED)
            if (told != null && stamped.isImportant) pushImportant(stamped, told)
        }
    }

    override suspend fun updateEvent(event: Event, announce: Boolean) =
        // An edit that marks a waiting event important lands it (`landedIfImportant`).
        writeUpdate(EventAcceptanceTransition.landedIfImportant(event), announce)

    private suspend fun writeUpdate(event: Event, announce: Boolean) {
        // A shared edit is not on the server until the write below lands, so it goes into Room
        // queued (`syncedToFirestore = false`) and is marked synced only on success; a refused or
        // offline update is then retried by `SyncService` instead of being lost. A private event
        // keeps its flag, which here means "a remote copy may still exist" — see below.
        eventDao.updateEvent(
            (if (event.isPrivate) event else event.copy(syncedToFirestore = false)).toEntity()
        )
        refreshAvailability()

        val signedInUid = firebaseAuthService.getCurrentUid() ?: return
        if (event.isPrivate) {
            // Event turned private after being shared: remove the remote copy, and only call it
            // gone once the removal landed. Until then the flag stays set, and `SyncService`
            // retries the removal when it meets the surviving document.
            if (event.syncedToFirestore) {
                val removed = firestoreEventDataSource.deleteEvent(event.id)
                if (removed.isSuccess) {
                    eventDao.updateEvent(event.copy(syncedToFirestore = false).toEntity())
                } else {
                    logger.w(TAG, "Private event ${event.id} still has a remote copy", removed.exceptionOrNull())
                }
            }
        } else {
            val uid = event.createdByFirebaseUid ?: signedInUid
            val audience = shareTargets(event, uid, signedInUid)
            val document = event.toFirestoreMap(uid, audience)
            recordVersion(event, EventVersionKind.UPDATED, signedInUid, audience, document)
            val uploaded = firestoreEventDataSource.updateEvent(event.id, document)
            if (uploaded.isFailure) {
                logger.w(TAG, "Event ${event.id} update not written; it stays queued", uploaded.exceptionOrNull())
            }
            // Converge the Room copy on what was uploaded. Without this the stale audience
            // survives locally until the next down-sync, which is exactly the window the
            // unpair sweep cannot reach.
            val converged = event.copy(sharedWith = audience, syncedToFirestore = uploaded.isSuccess)
            if (uploaded.isSuccess || event.sharedWith != audience) {
                eventDao.updateEvent(converged.toEntity())
            }
        }

        if (announce) announceToCoParent(event, event.acceptanceKind() ?: ActivityKind.EVENT_UPDATED)
    }

    /**
     * Deletes an event, in a way the co-parent can actually find out about (CQ-3).
     *
     * The row is **tombstoned** rather than removed: every query hides it immediately, so the
     * parent sees the event go at once, but it survives in Room as an outbox entry until the
     * deletion has been written to Firestore. That is the whole difference. Before this, the row
     * was removed and the remote document deleted on a best-effort call whose failure was logged
     * and dropped — so an offline or rejected delete left the document standing and the next
     * sync pulled the event back onto the phone that had just deleted it, while a *successful*
     * delete made the document vanish with nothing left for the co-parent's downstream pass to
     * act on. One case undid the delete locally; the other never delivered it. A tombstone fixes
     * both, because it is a fact that can be retried and a fact that can be read.
     *
     * A private event is the one thing dropped outright: it is never uploaded (see
     * [updateEvent] and `SyncService`), so there is no remote copy to mark and no co-parent
     * holding one. Everything else keeps its tombstone until a remote write confirms it —
     * including while signed out, where the deletion simply waits for the next sync.
     */
    override suspend fun deleteEvent(event: Event, announce: Boolean) {
        val deletedAtMillis = Clock.System.now().toEpochMilliseconds()
        eventDao.markDeleted(event.id, deletedAtMillis)
        refreshAvailability()
        if (announce) announceToCoParent(event, ActivityKind.EVENT_DELETED)

        if (event.isPrivate) {
            eventDao.deleteEventById(event.id)
            return
        }

        val signedInUid = firebaseAuthService.getCurrentUid() ?: return
        // The deletion is a revision too — the one a dispute is most likely to be about. It
        // carries the event as it stood plus the tombstone fields, so the history shows what was
        // deleted and not merely that something was.
        val creatorUid = event.createdByFirebaseUid ?: signedInUid
        val audience = shareTargets(event, creatorUid, signedInUid)
        recordVersion(
            event = event,
            kind = EventVersionKind.DELETED,
            editorUid = signedInUid,
            audience = audience,
            document = event.toFirestoreMap(creatorUid, audience) +
                Tombstone.fields(deletedAtMillis, signedInUid)
        )
        val tombstoned = firestoreEventDataSource.tombstoneEvent(
            id = event.id,
            deletedAtMillis = deletedAtMillis,
            deletedBy = signedInUid
        )
        if (tombstoned.isSuccess) {
            // Delivered. Nothing is served by keeping the row: the co-parent learns from the
            // document, and this device already hides it.
            eventDao.deleteEventById(event.id)
        } else {
            logger.w(
                "EventRepo",
                "Event tombstone not written; the deletion stays queued for the next sync",
                tombstoned.exceptionOrNull()
            )
        }
    }

    override suspend fun deleteEventById(id: String) {
        val event = eventDao.getEventById(id)
        when {
            event == null -> eventDao.deleteEventById(id)
            // Already tombstoned: the deletion is queued and dated. Running it again would
            // stamp a second, later time on the remote document than the one Room is holding,
            // which is not wrong so much as two answers to one question.
            event.deletedAtMillis != null -> Unit
            else -> deleteEvent(event.toDomain())
        }
    }

    /**
     * Asks for the owner's calendar share to be published again once Room holds this write.
     *
     * After every write, not only a private event's: an event turned shared leaves the layer, and
     * another family's shared event counts too. The graph's [AvailabilityRefresh] is debounced
     * and does nothing while the feature is off; a refresh never fails a save.
     */
    private fun refreshAvailability() {
        try {
            availabilityRefresh.requestRefresh()
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception
        ) {
            logger.w(TAG, "The calendar share's refresh could not be asked for", e)
        }
    }

    /**
     * Resolves the `sharedWith` audience for a remote event write.
     *
     * The audience is the *entitled* set derived from live state: the signed-in user, the
     * document's creator, and the signed-in user's current co-parent. All three matter —
     * `sharedWith` is what both the `events` read rule and
     * [FirestoreEventDataSource.observeEventsSharedWith] are keyed on, so a parent missing
     * from the list simply cannot see the event, and a co-parent editing an event must
     * never drop the creator. Only the *current* user's pairing row is consulted, never the
     * creator's, because that is the only one guaranteed to be mirrored locally.
     *
     * The event's stored list is **intersected** with that set rather than unioned into it.
     * Unioning is what made `unpairCoParent`'s server-side revocation sweep undoable: the
     * sweep narrows the remote document but never touches the local Room copy, so the very
     * next edit re-uploaded the ex-partner and handed back read and `read_write` access for
     * good. Intersecting means the audience can only ever contain people the *current*
     * pairing state entitles, so it is correct on whichever device edits next — including
     * the device that never called unpair and whose Room copy is still stale. Widening for
     * a *new* co-parent still works, because the new partner is in the entitled set.
     *
     * @param event The event about to be written.
     * @param creatorUid The document's `createdByFirebaseUid`.
     * @param currentUid The signed-in user's Firebase UID.
     */
    /**
     * Marks [event] as needing the co-parent's word, when it does.
     *
     * The creator's own slot comes from their `users` row — the **same** source
     * `AddEditEventScreen` reads to pick the event's default `parentOwner` (`User.role`, through
     * `asNamedParent`). That matters more than its accuracy: CLAUDE.md records that `User.role` is
     * a mirror the pairing accept path does not write, so it can lag a slot reassignment. Reading
     * the same lagging value the form read keeps "I made this for myself" true relative to what
     * the parent was actually shown; reading a fresher one from somewhere else would let the two
     * disagree and hide a parent's own event from their own calendar.
     *
     * Only ever *adds* the requirement, and only to an event that arrived at the default. An
     * event already carrying a decision — a re-inserted row, an undo restoring a captured event —
     * keeps it, so nothing re-asks a question that has been answered.
     */
    /**
     * Tells the co-parent about [event], unless there is a reason not to.
     *
     * Suppressed for a **private** event, which never reaches Firestore at all — announcing one
     * would leak it through a channel the sync path is careful to close, which is a worse
     * disclosure than the calendar entry itself would have been.
     *
     * Suppressed for an event this device did not create: a change arriving from sync must not be
     * echoed back to the parent who made it. The repository's write paths run for both, so the
     * check belongs here rather than in each caller.
     *
     * Never throws — see [ActivityAnnouncer]. An announcement that fails is logged and dropped,
     * because a parent's event must not fail to save because chat is down.
     */
    private suspend fun announceToCoParent(event: Event, kind: ActivityKind): String? {
        val myUid = firebaseAuthService.getCurrentUid() ?: return null
        val mine = event.lastModifiedBy?.takeIf { it.isNotBlank() }
            ?: event.createdByFirebaseUid
        val me = userDao.getUserById(myUid)
        // The thread of the event's own family, never the family on screen: an event of an ended
        // family, or of no family while there are two, has nobody to tell, and a push tap that
        // switched families during the upload must not send this event's card to the other one.
        val coParent = FamilyAudience.partnerFor(
            familyId = event.familyId,
            myUid = myUid,
            livePartners = EventVersionDocument.decodeAudience(me?.partnerIdsJson ?: "[]"),
            selectedPartner = me?.partnerId
        )
        val suppressed = event.isPrivate || (mine != null && mine != myUid) || coParent == null
        activityAnnouncer.announce(
            announcement = ActivityAnnouncement(
                kind = kind,
                entityType = ActivityEntityType.EVENT,
                entityId = event.id,
                title = event.title,
                whenIso = IsoText.dateTime(event.startDateTime)
            ),
            senderName = me?.name.orEmpty(),
            suppress = suppressed,
            partnerUid = coParent
        )
        return coParent.takeUnless { suppressed }
    }

    /**
     * Tells the co-parent that an event they are expected at is on their calendar (21 October
     * 2026, Zuzana's test). An important event is not asked about (`EventAcceptanceTransition.
     * required`), so this push is how they learn their presence is required; the chat card says
     * what was added, as for any event. Best-effort, like the card: a save never fails on a push.
     */
    private suspend fun pushImportant(event: Event, coParent: String) {
        val me = firebaseAuthService.getCurrentUid()?.let { userDao.getUserById(it) }
        fcmService.queueNotificationForUser(
            coParent,
            mapOf(
                PushPayload.TYPE to PushPayload.EVENT_IMPORTANT,
                PushPayload.EVENT_ID to event.id,
                PushPayload.SUBJECT to event.title.take(PushPayload.SUBJECT_MAX),
                PushPayload.ACTOR to me?.name.orEmpty().take(ACTOR_MAX)
            )
        )
    }

    /**
     * Queues a revision of [event] for `event_versions` and starts its upload (MON-4).
     *
     * Called with the very map this save uploads, so a revision is the event document as it was
     * written and never a second mapping of it. Private events are refused inside the recorder
     * as well as by every caller (CLAUDE.md item 3).
     */
    private suspend fun recordVersion(
        event: Event,
        kind: EventVersionKind,
        editorUid: String,
        audience: List<String>,
        document: Map<String, Any?>
    ) {
        eventVersionRecorder.record(
            eventId = event.id,
            kind = kind,
            editorUid = editorUid,
            isPrivate = event.isPrivate,
            audience = audience,
            familyId = event.familyId,
            snapshot = document
        )
        eventVersionRecorder.flushInBackground(editorUid)
    }

    /** The announcement an acceptance decision deserves, or null when this was an ordinary edit. */
    private fun Event.acceptanceKind(): ActivityKind? = when (acceptance) {
        EventAcceptance.ACCEPTED -> ActivityKind.EVENT_ACCEPTED
        EventAcceptance.DECLINED -> ActivityKind.EVENT_DECLINED
        EventAcceptance.NOT_REQUIRED, EventAcceptance.PENDING -> null
    }

    private suspend fun withAcceptance(event: Event, currentUid: String?): Event {
        if (currentUid == null || event.acceptance != EventAcceptance.NOT_REQUIRED) return event
        val me = userDao.getUserById(currentUid)
        // The creator's slot in the event's own family, which may differ from the profile's
        // (per-family slots, 25 October 2026).
        val family = event.familyId?.takeIf { it.isNotBlank() } ?: FamilyKey.orNull(currentUid, me?.partnerId)
        val slot = family?.let { familySlots.get(it)?.of(currentUid) } ?: me?.role
        val required = EventAcceptanceTransition.required(
            event = event,
            creatorSlot = slot,
            partnerUid = me?.partnerId
        )
        return if (required) event.copy(acceptance = EventAcceptance.PENDING) else event
    }

    private suspend fun shareTargets(event: Event, creatorUid: String, currentUid: String): List<String> {
        // The co-parent of the event's own family, not only of the family on screen: a school
        // import (MON-8) writes into the family its connection names, whichever one is shown.
        val me = userDao.getUserById(currentUid)
        val partnerId = FamilyAudience.partnerFor(
            familyId = event.familyId,
            myUid = currentUid,
            livePartners = EventVersionDocument.decodeAudience(me?.partnerIdsJson ?: "[]"),
            selectedPartner = me?.partnerId
        )
        val entitled = (listOf(currentUid, creatorUid) + listOfNotNull(partnerId))
            .filter { it.isNotBlank() }
            .distinct()
        // Stored order first, so an unchanged audience keeps a stable field value.
        return (event.sharedWith.filter { it in entitled } + entitled).distinct()
    }

    /**
     * Builds the Firestore document map for this event — see [EventDocument.fromEvent], the single
     * source of truth for the remote schema, where the wire-format contract tests can reach it.
     */
    private fun Event.toFirestoreMap(creatorUid: String, audience: List<String>): Map<String, Any?> =
        EventDocument.fromEvent(this, creatorUid, audience)

    /**
     * Maps EventEntity to Event domain model.
     */
    private fun EventEntity.toDomain(): Event {
        return Event(
            id = id,
            title = title,
            description = description,
            startDateTime = startDateTime,
            endDateTime = endDateTime,
            eventType = eventType,
            parentOwner = parentOwner,
            isRecurring = isRecurring,
            recurrencePattern = recurrencePattern,
            createdAt = createdAt,
            updatedAt = updatedAt,
            syncedToFirestore = syncedToFirestore,
            createdByFirebaseUid = createdByFirebaseUid,
            sharedWith = runCatching {
                StoredJson.decodeOrNull(StoredJson.strings, sharedWithJson)
            }.getOrNull() ?: emptyList(),
            lastModifiedBy = lastModifiedBy,
            permissions = permissions,
            isPrivate = isPrivate,
            recurrenceEndDate = recurrenceEndDate,
            pickupConfirmedBy = pickupConfirmedBy,
            pickupConfirmedAt = pickupConfirmedAt,
            reminderMinutes = reminderMinutes,
            imageUrl = imageUrl,
            // An unrecognised status from a newer build reads as NOT_REQUIRED rather than
            // throwing. That is the safe direction: the worst case is an event that shows when a
            // newer build would have hidden it, against a crash on the path that draws the grid.
            acceptance = runCatching { EventAcceptance.valueOf(acceptance) }
                .getOrDefault(EventAcceptance.NOT_REQUIRED),
            acceptedBy = acceptedBy,
            acceptedAt = acceptedAt,
            isImportant = isImportant,
            friendParticipates = friendParticipates,
            familyId = familyId,
            availability = availability,
            forMembers = FamilyMemberRef.parse(
                runCatching {
                    StoredJson.decodeOrNull(StoredJson.strings, forMembersJson)
                }.getOrNull()
            )
        )
    }

    /**
     * Maps Event domain model to EventEntity.
     */
    private fun Event.toEntity(): EventEntity {
        return EventEntity(
            id = id,
            title = title,
            description = description,
            startDateTime = startDateTime,
            endDateTime = endDateTime,
            eventType = eventType,
            parentOwner = parentOwner,
            isRecurring = isRecurring,
            recurrencePattern = recurrencePattern,
            createdAt = createdAt,
            updatedAt = updatedAt,
            // Derived here, at the one boundary every save crosses, from the wall clock each save
            // path already stamps — so no path can forget it (see `EventTimestamp.ofWallClock`).
            updatedAtMillis = EventTimestamp.ofWallClock(updatedAt),
            syncedToFirestore = syncedToFirestore,
            createdByFirebaseUid = createdByFirebaseUid,
            sharedWithJson = StoredJson.encode(StoredJson.strings, sharedWith),
            lastModifiedBy = lastModifiedBy,
            permissions = permissions,
            isPrivate = isPrivate,
            recurrenceEndDate = recurrenceEndDate,
            pickupConfirmedBy = pickupConfirmedBy,
            pickupConfirmedAt = pickupConfirmedAt,
            reminderMinutes = reminderMinutes,
            imageUrl = imageUrl,
            acceptance = acceptance.name,
            acceptedBy = acceptedBy,
            acceptedAt = acceptedAt,
            isImportant = isImportant,
            friendParticipates = friendParticipates,
            familyId = familyId,
            availability = availability,
            forMembersJson = StoredJson.encode(StoredJson.strings, FamilyMemberRef.store(forMembers))
        )
    }

    private companion object {
        const val TAG = "EventRepository"

        /** The longest actor name a push carries, as the expense push bounds it. */
        const val ACTOR_MAX = 100
    }
}
