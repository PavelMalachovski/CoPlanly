package com.coparently.app.domain.availability

/**
 * Where a co-parent's calendar share stands (design
 * `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`).
 *
 * @property wire The stored value; never renamed.
 */
enum class ShareStatus(val wire: String) {
    /** The viewer asked and the owner has not answered. */
    REQUESTED("requested"),

    /** The owner agreed; the viewer reads the owner's availability. */
    GRANTED("granted"),

    /** The owner said no. */
    DECLINED("declined"),

    /** The share was ended by either parent. */
    CLOSED("closed");

    companion object {
        /** The status stored as [wire], or null for null or anything this build does not know. */
        fun of(wire: String?): ShareStatus? = entries.firstOrNull { it.wire == wire }
    }
}

/**
 * What the owner lets the viewer see.
 *
 * @property wire The stored value; never renamed.
 */
enum class ShareMode(val wire: String) {
    /** Only that the owner is busy. */
    BUSY("busy"),

    /** The titles of the owner's private events too. */
    TITLES("titles");

    companion object {
        /** The mode stored as [wire], or null for null or anything this build does not know. */
        fun of(wire: String?): ShareMode? = entries.firstOrNull { it.wire == wire }
    }
}

/** The version of the wording the owner consents to when choosing [ShareMode.TITLES]. */
const val CALENDAR_TITLES_CONSENT_VERSION = 1

/**
 * One owner's share of their calendar with one viewer, within one family.
 *
 * @property familyId The family the share belongs to.
 * @property ownerUid Whose calendar it is.
 * @property viewerUid Who reads it.
 * @property status Where it stands.
 * @property mode What is shared, null until granted.
 * @property titlesConsentVersion The consent wording version when [mode] is titles, else null.
 * @property requestedAtMillis When the viewer asked, epoch millis, if known.
 * @property decidedAtMillis When the owner answered or the share closed, epoch millis, if known.
 */
data class CalendarShare(
    val familyId: String,
    val ownerUid: String,
    val viewerUid: String,
    val status: ShareStatus,
    val mode: ShareMode?,
    val titlesConsentVersion: Int?,
    val requestedAtMillis: Long?,
    val decidedAtMillis: Long?
)

/** The share's document id. */
object CalendarShareId {
    /** `{familyId}__{ownerUid}`, as `firestore.rules` rebuilds it. */
    fun of(familyId: String, ownerUid: String): String = "${familyId}__$ownerUid"
}

/** When a viewer may ask again. */
object CalendarSharePolicy {
    /** Seven days after a decline or a closing. */
    const val HOLD_MILLIS: Long = 604_800_000

    /**
     * Whether the viewer may send a new request: always with no share, after [HOLD_MILLIS] when
     * the last one was declined or closed, never while one is requested or granted.
     */
    fun canAskAgain(share: CalendarShare?, nowMillis: Long): Boolean {
        if (share == null) return true
        return when (share.status) {
            ShareStatus.DECLINED, ShareStatus.CLOSED -> {
                val decided = share.decidedAtMillis ?: return true
                nowMillis >= decided + HOLD_MILLIS
            }
            ShareStatus.REQUESTED, ShareStatus.GRANTED -> false
        }
    }
}
