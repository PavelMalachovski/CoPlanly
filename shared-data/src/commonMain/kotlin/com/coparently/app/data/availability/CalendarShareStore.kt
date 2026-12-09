package com.coparently.app.data.availability

import com.coparently.app.data.platform.logger
import com.coparently.app.data.remote.firebase.DocumentPath
import com.coparently.app.data.remote.firebase.FirestoreClient
import com.coparently.app.data.remote.firebase.FirestoreTransaction
import com.coparently.app.data.remote.firebase.PushPayload
import com.coparently.app.data.remote.firebase.PushQueue
import com.coparently.app.data.remote.firebase.ReadSource
import com.coparently.app.data.remote.firebase.SignedInUser
import com.coparently.app.domain.availability.CALENDAR_TITLES_CONSENT_VERSION
import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.domain.availability.CalendarShareId
import com.coparently.app.domain.availability.ShareMode
import com.coparently.app.domain.availability.ShareStatus
import com.coparently.app.domain.family.FamilyKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * A co-parent's calendar share, asked for, answered, narrowed and closed (design
 * `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`, § Data and § Asking
 * and answering).
 *
 * One `calendar_shares/{familyId}__{ownerUid}` document per direction per family. The viewer asks
 * ([request]) and withdraws or stops ([withdrawOrStop]); the owner answers ([answer]), narrows or
 * widens ([changeMode]) and closes ([close]). Every move is a transaction that reads the share
 * from the server and writes it back whole ([CalendarShareDocument]), so a move is decided on the
 * state it moves from, and each write is one `firestore.rules` admits for that state.
 *
 * Two things not to undo:
 * - **A narrowing or a closing deletes the owner's `availability` layer in the same transaction**,
 *   so a layer with titles never outlives the share that allowed it (anti-goal 1); the owner's
 *   next publish writes it afresh in the new mode. The layer is deleted unread: its owner may not
 *   read it (only the viewer may).
 * - **Titles need the owner's current consent**, read from her own profile inside the same
 *   transaction; without it [answer] and [changeMode] fail with "titles consent" and write nothing.
 *
 * Every call answers a [Result]; a failure is the rule's refusal, a network failure or a move the
 * share's state does not allow ([IllegalStateException]). Pushes are best-effort, as every push is.
 */
class CalendarShareStore(
    private val firestore: FirestoreClient,
    private val signedInUser: SignedInUser,
    private val pushQueue: PushQueue
) {

    /**
     * The share of [ownerUid]'s calendar in [familyId], live; null while there is none (or it is
     * unreadable to this build). The flow fails with the listener's error.
     */
    fun observe(familyId: String, ownerUid: String): Flow<CalendarShare?> =
        firestore.observe(sharePath(familyId, ownerUid)).map { CalendarShareDocument.from(it.data) }

    /**
     * The share of [ownerUid]'s calendar in [familyId] as the server holds it now, never the
     * cache: null only when the server says there is none (or this build cannot read it). A read
     * that cannot reach the server throws, so "no answer" is never taken for "no share"
     * (`AvailabilityPublisher` writes nothing then).
     */
    suspend fun readFromServer(familyId: String, ownerUid: String): CalendarShare? =
        CalendarShareDocument.from(firestore.get(sharePath(familyId, ownerUid), ReadSource.SERVER).data)

    /**
     * The signed-in parent asks [coParentUid] to see their calendar in [familyId]: a new share, or
     * the declined or closed one asked again (the rule refuses that before its seven-day hold has
     * passed; check `CalendarSharePolicy.canAskAgain` first). A request already waiting is left as
     * it is and pushed nothing; a granted share fails. A new request pushes
     * `calendar_share_requested` to the owner.
     */
    suspend fun request(familyId: String, coParentUid: String): Result<Unit> = attempt {
        val me = parentOf(familyId, other = coParentUid)
        val path = sharePath(familyId, coParentUid)
        val asked = firestore.transaction {
            val stored = get(path).data
            val written = when (CalendarShareDocument.from(stored)?.status) {
                null -> CalendarShareDocument.request(familyId, coParentUid, me)
                ShareStatus.DECLINED, ShareStatus.CLOSED -> CalendarShareDocument.askedAgain(requireNotNull(stored))
                ShareStatus.REQUESTED -> null
                ShareStatus.GRANTED -> error("already granted")
            }
            if (written != null) set(path, written)
            written != null
        }
        if (asked) push(coParentUid, familyId, PushPayload.CALENDAR_SHARE_REQUESTED, shareMode = null)
    }

    /**
     * The signed-in viewer withdraws a waiting request for [coParentUid]'s calendar, or stops
     * viewing a granted one: the share and its layer are deleted together.
     *
     * **A share already gone is done**: the delete rule reads the stored document and refuses one
     * that is missing, so the share is read first (the viewer may read a missing one) and nothing
     * is written when there is none. A declined or closed share is not the viewer's to delete (that
     * would skip its seven-day hold) and fails.
     */
    suspend fun withdrawOrStop(familyId: String, coParentUid: String): Result<Unit> = attempt {
        parentOf(familyId, other = coParentUid)
        val path = sharePath(familyId, coParentUid)
        firestore.transaction {
            when (CalendarShareDocument.from(get(path).data)?.status) {
                null -> Unit
                ShareStatus.REQUESTED, ShareStatus.GRANTED -> {
                    delete(path)
                    delete(layerPath(familyId, coParentUid))
                }
                ShareStatus.DECLINED, ShareStatus.CLOSED -> error("not withdrawable")
            }
        }
    }

    /**
     * The signed-in owner answers [viewerUid]'s waiting request in [familyId]: granted in [mode],
     * or declined when [mode] is null. Titles need the owner's current consent. Pushes
     * `calendar_share_answered` to the viewer with the answer as `shareMode` (`declined` for a "No").
     */
    suspend fun answer(familyId: String, viewerUid: String, mode: ShareMode?): Result<Unit> = attempt {
        val me = parentOf(familyId, other = viewerUid)
        val path = sharePath(familyId, me)
        firestore.transaction {
            val stored = storedShare(path, viewerUid, ShareStatus.REQUESTED)
            val written = if (mode == null) {
                CalendarShareDocument.declined(stored)
            } else {
                CalendarShareDocument.granted(stored, mode, consentFor(mode, me))
            }
            set(path, written)
        }
        push(viewerUid, familyId, PushPayload.CALENDAR_SHARE_ANSWERED, shareMode = mode?.wire ?: DECLINED_WIRE)
    }

    /**
     * The signed-in owner narrows or widens [viewerUid]'s granted share in [familyId] to [mode].
     * A narrowing to busy times deletes the layer in the same transaction; a widening keeps it (a
     * busy-only layer is readable under either mode) until the next publish rewrites it. Titles
     * need the owner's current consent. The same mode again writes nothing. No push.
     */
    suspend fun changeMode(familyId: String, viewerUid: String, mode: ShareMode): Result<Unit> = attempt {
        val me = parentOf(familyId, other = viewerUid)
        val path = sharePath(familyId, me)
        firestore.transaction {
            val stored = storedShare(path, viewerUid, ShareStatus.GRANTED)
            if (CalendarShareDocument.from(stored)?.mode != mode) {
                set(path, CalendarShareDocument.granted(stored, mode, consentFor(mode, me)))
                if (mode == ShareMode.BUSY) delete(layerPath(familyId, me))
            }
        }
    }

    /**
     * The signed-in owner closes [viewerUid]'s granted share in [familyId]: the share becomes
     * `closed` (a state, so the viewer's seven-day hold survives it) and the layer is deleted, in
     * one transaction. A share already declined, closed or gone is left as it is; a waiting request
     * fails (it is answered, not closed). No push.
     */
    suspend fun close(familyId: String, viewerUid: String): Result<Unit> = attempt {
        val me = parentOf(familyId, other = viewerUid)
        val path = sharePath(familyId, me)
        firestore.transaction {
            val stored = get(path).data
            when (CalendarShareDocument.from(stored)?.status) {
                ShareStatus.GRANTED -> {
                    set(path, CalendarShareDocument.closed(requireNotNull(stored)))
                    delete(layerPath(familyId, me))
                }
                ShareStatus.REQUESTED -> error("not granted")
                null, ShareStatus.DECLINED, ShareStatus.CLOSED -> Unit
            }
        }
    }

    /**
     * The signed-in viewer's phone forgets [ownerUid]'s layer in [familyId]: a plain delete of
     * `availability/{familyId}__{ownerUid}`, which writes "no document" over the copy Firebase's
     * offline cache may hold of a layer with titles (the rule lets either parent delete a layer,
     * and a layer already gone deletes as nothing). Call it only once a **server** read has
     * confirmed the share is closed: a stale cached `closed` must never delete a layer the owner
     * has granted again. Best effort: a refused or failed delete is logged and answered as a
     * failure, never thrown and never retried here.
     */
    suspend fun purgeLayerCopy(familyId: String, ownerUid: String): Result<Unit> = try {
        firestore.delete(layerPath(familyId, ownerUid))
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (
        @Suppress("TooGenericExceptionCaught") e: Exception
    ) {
        logger.w(TAG, "The cached calendar layer could not be forgotten", e)
        Result.failure(e)
    }

    /** The stored share at [path], which must be [viewerUid]'s and in [status]. */
    private suspend fun FirestoreTransaction.storedShare(
        path: DocumentPath,
        viewerUid: String,
        status: ShareStatus
    ): Map<String, Any?> {
        val stored = get(path).data
        val share = CalendarShareDocument.from(stored)
        check(share != null && share.viewerUid == viewerUid && share.status == status) { "not ${status.wire}" }
        return requireNotNull(stored)
    }

    /**
     * The consent version a grant in [mode] carries: null for busy times; for titles, the version
     * on [ownerUid]'s profile, which must be the current one or later.
     */
    private suspend fun FirestoreTransaction.consentFor(mode: ShareMode, ownerUid: String): Int? {
        if (mode == ShareMode.BUSY) return null
        val version = CalendarTitlesConsentField.versionIn(get(DocumentPath(USERS, ownerUid)).data)
        check(version != null && version >= CALENDAR_TITLES_CONSENT_VERSION) { "titles consent" }
        return version
    }

    /** The signed-in uid, which must be one of [familyId]'s two parents and not [other]. */
    private fun parentOf(familyId: String, other: String): String {
        val me = checkNotNull(signedInUser.getCurrentUid()) { "signed out" }
        val parents = checkNotNull(FamilyKey.membersOf(familyId)) { "not a family" }.toList()
        check(me != other && me in parents && other in parents) { "not this family's parents" }
        return me
    }

    /** Queues [type] for [to], naming this parent and [familyId]; a failure is logged, never thrown. */
    private suspend fun push(to: String, familyId: String, type: String, shareMode: String?) {
        val data = buildMap {
            put(PushPayload.TYPE, type)
            put(PushPayload.ACTOR, actorName())
            put(PushPayload.FAMILY_ID, familyId)
            shareMode?.let { put(PushPayload.SHARE_MODE, it) }
        }
        pushQueue.queueNotificationForUser(to, data)
            .onFailure { logger.w(TAG, "The calendar share's push could not be queued", it) }
    }

    /**
     * This parent's name as their profile holds it (what the other client pushes send), else the
     * account's display name, else nothing; bounded as `firestore.rules` bounds `actorName`.
     */
    private suspend fun actorName(): String {
        val uid = signedInUser.getCurrentUid() ?: return ""
        val profileName = try {
            firestore.get(DocumentPath(USERS, uid)).data?.get(NAME) as? String
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception
        ) {
            logger.w(TAG, "The profile's name could not be read for the push", e)
            null
        }
        val name = profileName?.takeIf { it.isNotBlank() } ?: signedInUser.getCurrentDisplayName()
        return name.orEmpty().take(ACTOR_MAX)
    }

    /** Runs [block] as a [Result], letting a cancellation through. */
    private suspend fun attempt(block: suspend () -> Unit): Result<Unit> = try {
        block()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (
        @Suppress("TooGenericExceptionCaught") e: Exception
    ) {
        logger.w(TAG, "A calendar share's move failed", e)
        Result.failure(e)
    }

    private fun sharePath(familyId: String, ownerUid: String) =
        DocumentPath(CalendarShareDocument.COLLECTION, CalendarShareId.of(familyId, ownerUid))

    private fun layerPath(familyId: String, ownerUid: String) =
        DocumentPath(AVAILABILITY, CalendarShareId.of(familyId, ownerUid))

    private companion object {
        const val TAG = "CalendarShareStore"
        const val USERS = "users"
        const val NAME = "name"
        const val AVAILABILITY = "availability"

        /** The answer a "No" pushes as `shareMode`. */
        const val DECLINED_WIRE = "declined"

        /** `firestore.rules` bounds `actorName` to 100 characters. */
        const val ACTOR_MAX = 100
    }
}
