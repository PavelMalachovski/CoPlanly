package com.coparently.app.data.availability

import com.coparently.app.data.remote.firebase.FirestoreTimestamp
import com.coparently.app.data.remote.firebase.ServerValue
import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.domain.availability.ShareMode
import com.coparently.app.domain.availability.ShareStatus
import com.coparently.app.domain.family.FamilyKey

/**
 * `calendar_shares/{familyId}__{ownerUid}` as a map, in both directions (design
 * `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`, § Data).
 *
 * Every write here is shaped as `firestore.rules`' `calendar_shares` block admits it: a create
 * with exactly six keys, and every later move as the whole stored document with only the keys
 * that move changed — [CalendarShareStore] writes it back with a transaction's `set()`, so a key
 * left out of the map is a key deleted, which is how a decline and a closing drop `mode`.
 */
object CalendarShareDocument {

    /** The collection. */
    const val COLLECTION = "calendar_shares"

    const val FAMILY_ID = "familyId"
    const val OWNER_UID = "ownerUid"
    const val VIEWER_UID = "viewerUid"
    const val FAMILY_PARENTS = "familyParents"
    const val STATUS = "status"
    const val MODE = "mode"
    const val TITLES_CONSENT_VERSION = "titlesConsentVersion"
    const val REQUESTED_AT = "requestedAt"
    const val DECIDED_AT = "decidedAt"

    /** The three keys a share cannot be read without, in [readOrNull]'s order. */
    private val PARTIES = listOf(FAMILY_ID, OWNER_UID, VIEWER_UID)

    /**
     * The share [data] holds, or null when there is none, or it lacks a party or holds a status
     * this build does not know. A timestamp reads as epoch millis; one still pending reads as null.
     */
    fun from(data: Map<String, Any?>?): CalendarShare? = data?.let(::readOrNull)

    private fun readOrNull(data: Map<String, Any?>): CalendarShare? {
        val status = ShareStatus.of(data[STATUS] as? String) ?: return null
        val parties = PARTIES.mapNotNull { data[it] as? String }
        if (parties.size != PARTIES.size) return null
        val (familyId, ownerUid, viewerUid) = parties
        return CalendarShare(
            familyId = familyId,
            ownerUid = ownerUid,
            viewerUid = viewerUid,
            status = status,
            mode = ShareMode.of(data[MODE] as? String),
            titlesConsentVersion = (data[TITLES_CONSENT_VERSION] as? Number)?.toInt(),
            requestedAtMillis = millisOf(data[REQUESTED_AT]),
            decidedAtMillis = millisOf(data[DECIDED_AT])
        )
    }

    /**
     * The viewer's first request: the create rule's six keys, `familyParents` the family id's own
     * two uids in its (sorted) order, and the request time the server's.
     */
    fun request(familyId: String, ownerUid: String, viewerUid: String): Map<String, Any?> = mapOf(
        FAMILY_ID to familyId,
        OWNER_UID to ownerUid,
        VIEWER_UID to viewerUid,
        FAMILY_PARENTS to familyId.split(FamilyKey.SEPARATOR),
        STATUS to ShareStatus.REQUESTED.wire,
        REQUESTED_AT to ServerValue.ServerTimestamp
    )

    /** The viewer asking again after a "No" or a closing: [stored] with its status and request time alone moved. */
    fun askedAgain(stored: Map<String, Any?>): Map<String, Any?> =
        stored + mapOf(STATUS to ShareStatus.REQUESTED.wire, REQUESTED_AT to ServerValue.ServerTimestamp)

    /**
     * The owner granting, or changing a granted share's mode: [stored] with the status `granted`,
     * [mode], the titles consent [consentVersion] beside `titles` (removed beside `busy`), and the
     * decision time the server's.
     */
    fun granted(stored: Map<String, Any?>, mode: ShareMode, consentVersion: Int?): Map<String, Any?> {
        val moved = decided(stored, ShareStatus.GRANTED) + (MODE to mode.wire)
        return when (mode) {
            ShareMode.TITLES -> moved + (TITLES_CONSENT_VERSION to requireNotNull(consentVersion))
            ShareMode.BUSY -> moved - TITLES_CONSENT_VERSION
        }
    }

    /** The owner's "No": [stored] declined, with no mode and no consent version. */
    fun declined(stored: Map<String, Any?>): Map<String, Any?> = decided(stored, ShareStatus.DECLINED)

    /** The owner closing a granted share: [stored] closed, with no mode and no consent version. */
    fun closed(stored: Map<String, Any?>): Map<String, Any?> = decided(stored, ShareStatus.CLOSED)

    private fun decided(stored: Map<String, Any?>, status: ShareStatus): Map<String, Any?> =
        stored - MODE - TITLES_CONSENT_VERSION +
            mapOf(STATUS to status.wire, DECIDED_AT to ServerValue.ServerTimestamp)

    private fun millisOf(value: Any?): Long? = when (value) {
        is FirestoreTimestamp -> value.toEpochMillis()
        is Number -> value.toLong()
        else -> null
    }
}

/**
 * `users/{uid}.calendarTitlesConsent = {version, grantedAt}`: the owner's consent to showing her
 * events' titles (Goal 3), shaped as `firestore.rules`' `calendarTitlesConsentShapeValid` admits
 * it. `UserRepository.setCalendarTitlesConsent` is its only writer; [CalendarShareStore] reads it
 * before every grant in titles mode.
 */
object CalendarTitlesConsentField {

    /** The profile key. */
    const val KEY = "calendarTitlesConsent"

    /** The version of the wording agreed to, an integer. */
    const val VERSION = "version"

    /** When, the server's timestamp. */
    const val GRANTED_AT = "grantedAt"

    /** The version stored in [profile], or null when there is none or it carries no version. */
    fun versionIn(profile: Map<String, Any?>?): Int? {
        val stored = profile?.get(KEY) as? Map<*, *> ?: return null
        return (stored[VERSION] as? Number)?.toInt()
    }
}
