package com.coparently.app.data.availability

import com.coparently.app.data.remote.firebase.ServerValue
import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.domain.availability.EncodedAvailability
import com.coparently.app.domain.availability.ShareMode
import com.coparently.app.domain.family.FamilyKey

/**
 * `availability/{familyId}__{ownerUid}`, the owner's layer, as `firestore.rules`'
 * `availabilityShape` admits it (design
 * `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`, § Data).
 *
 * Written whole by the owner's phone ([AvailabilityPublisher]) with a `set()`: exactly the keys
 * below, `titles` only in titles mode, `mode`, `viewerUid` and `familyParents` the share's own, and
 * `updatedAt` the server's clock. The owner may not read it back; only the viewer reads it.
 */
object AvailabilityDocument {

    /** The collection. */
    const val COLLECTION = "availability"

    const val FAMILY_ID = "familyId"
    const val OWNER_UID = "ownerUid"
    const val VIEWER_UID = "viewerUid"
    const val FAMILY_PARENTS = "familyParents"
    const val MODE = "mode"
    const val BUSY = "busy"
    const val TITLES = "titles"
    const val WINDOW_FROM = "windowFrom"
    const val WINDOW_TO = "windowTo"
    const val UPDATED_AT = "updatedAt"

    /**
     * The layer for [share] in [mode] (the share's own), holding [encoded] for the window
     * [windowFrom]–[windowTo] (epoch millis). `familyParents` is the family id's two uids in its
     * (sorted) order, which is how the share's own list was written.
     */
    fun write(
        share: CalendarShare,
        mode: ShareMode,
        encoded: EncodedAvailability,
        windowFrom: Long,
        windowTo: Long
    ): Map<String, Any?> = buildMap {
        put(FAMILY_ID, share.familyId)
        put(OWNER_UID, share.ownerUid)
        put(VIEWER_UID, share.viewerUid)
        put(FAMILY_PARENTS, share.familyId.split(FamilyKey.SEPARATOR))
        put(MODE, mode.wire)
        put(BUSY, encoded.busy)
        // Busy mode carries no titles key at all: the rules refuse one, even empty.
        if (mode == ShareMode.TITLES) put(TITLES, encoded.titles.orEmpty())
        put(WINDOW_FROM, windowFrom)
        put(WINDOW_TO, windowTo)
        put(UPDATED_AT, ServerValue.ServerTimestamp)
    }
}
