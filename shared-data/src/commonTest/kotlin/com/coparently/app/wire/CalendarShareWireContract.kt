package com.coparently.app.wire

import com.coparently.app.data.availability.CalendarShareDocument
import com.coparently.app.data.remote.firebase.FirestoreTimestamp
import com.coparently.app.data.remote.firebase.ServerValue
import com.coparently.app.domain.availability.CALENDAR_TITLES_CONSENT_VERSION
import com.coparently.app.domain.availability.ShareMode
import com.coparently.app.domain.availability.ShareStatus

/**
 * `calendar_shares`: read by `CalendarShareStore` and `AvailabilitySource` through
 * `CalendarShareDocument.from`, written by `CalendarShareStore` through `CalendarShareDocument`'s
 * `request`, `askedAgain`, `granted`, `declined` and `closed` (design
 * `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`, § Data).
 *
 * **The round trip is the next move this build makes from the stored state**, because every move
 * is a transaction that reads the share and writes it back whole with a `set()`: a waiting request
 * declined, a granted share closed, a declined or closed one asked again. The keys a move rewrites
 * are [ownedByWriter]; everything else — the parties, `familyParents`, and a key a newer build adds
 * — must come back as it was, which is what keeps `firestore.rules`' `affectedKeys().hasOnly(...)`
 * from refusing the move.
 *
 * **A current write leaves out the server's timestamps** (`requestedAt`, `decidedAt`), as the
 * revisions' and the request clocks' current writes leave out theirs: the writer hands Firestore
 * `ServerValue.ServerTimestamp`, which is the server's to fill, not a value a fixture can hold.
 */
internal object CalendarShareWireContract : WireContract {

    override val collection = CalendarShareDocument.COLLECTION

    override val ownedByWriter = mapOf(
        CalendarShareDocument.STATUS to "every move writes the status it moves to",
        CalendarShareDocument.MODE to "a grant writes the mode; a decline or a closing removes it",
        CalendarShareDocument.TITLES_CONSENT_VERSION to
            "written beside a titles grant from the owner's profile, removed with any other move",
        CalendarShareDocument.DECIDED_AT to "the owner's move stamps the server's time",
        CalendarShareDocument.REQUESTED_AT to "asking again stamps the server's time"
    )

    override val alwaysWrites = setOf(
        CalendarShareDocument.FAMILY_ID,
        CalendarShareDocument.OWNER_UID,
        CalendarShareDocument.VIEWER_UID,
        CalendarShareDocument.FAMILY_PARENTS,
        CalendarShareDocument.STATUS
    )

    override fun read(document: Map<String, Any?>): Map<String, Any?>? {
        val share = CalendarShareDocument.from(withServerTimes(document)) ?: return null
        return mapOf(
            "familyId" to share.familyId,
            "ownerUid" to share.ownerUid,
            "viewerUid" to share.viewerUid,
            "status" to share.status.wire,
            "mode" to share.mode?.wire,
            "titlesConsentVersion" to share.titlesConsentVersion,
            "requestedAtMillis" to share.requestedAtMillis,
            "decidedAtMillis" to share.decidedAtMillis
        )
    }

    override fun roundTrip(document: Map<String, Any?>): Map<String, Any?>? =
        when (CalendarShareDocument.from(withServerTimes(document))?.status) {
            ShareStatus.REQUESTED -> CalendarShareDocument.declined(document)
            ShareStatus.GRANTED -> CalendarShareDocument.closed(document)
            ShareStatus.DECLINED, ShareStatus.CLOSED -> CalendarShareDocument.askedAgain(document)
            null -> null
        }

    override fun currentWrites(): List<CurrentWrite> {
        val requested = CalendarShareDocument.request(FAMILY, ownerUid = OWNER, viewerUid = VIEWER)
        val busy = CalendarShareDocument.granted(requested, ShareMode.BUSY, consentVersion = null)
        return listOf(
            CurrentWrite(
                case = "request",
                about = "The viewer's first request as CalendarShareStore.request writes it, without the " +
                    "server's requestedAt.",
                document = requested.withoutServerValues()
            ),
            CurrentWrite(
                case = "granted-busy",
                about = "The owner's answer \"Busy times only\" as CalendarShareStore.answer writes it, " +
                    "without the server's timestamps.",
                document = busy.withoutServerValues()
            ),
            CurrentWrite(
                case = "granted-titles",
                about = "The owner's answer \"Everything\" with her titles consent, as CalendarShareStore.answer " +
                    "writes it, without the server's timestamps.",
                document = CalendarShareDocument.granted(requested, ShareMode.TITLES, CALENDAR_TITLES_CONSENT_VERSION)
                    .withoutServerValues()
            ),
            CurrentWrite(
                case = "closed",
                about = "The owner closing a granted share as CalendarShareStore.close writes it, without the " +
                    "server's timestamps.",
                document = CalendarShareDocument.closed(busy).withoutServerValues()
            )
        )
    }

    private const val FAMILY = "uidA__uidB"
    private const val OWNER = "uidA"
    private const val VIEWER = "uidB"
}

/**
 * [document] with each top-level server timestamp as the data source hands it to a mapper: a
 * fixture's [WireTimestamp] as a [FirestoreTimestamp].
 */
internal fun withServerTimes(document: Map<String, Any?>): Map<String, Any?> =
    document.mapValues { (_, value) ->
        (value as? WireTimestamp)?.let { FirestoreTimestamp.fromEpochMillis(it.millis) } ?: value
    }

/** This map without the values the server fills in (`ServerValue`), as a current fixture holds a write. */
internal fun Map<String, Any?>.withoutServerValues(): Map<String, Any?> = filterValues { it !is ServerValue }
