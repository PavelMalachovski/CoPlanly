package com.coparently.app.domain.model

/**
 * The paired co-parent, as shown on the pairing screen.
 *
 * @property photoUrl The co-parent's avatar, read from their profile document. Null
 *   whenever their phone has not yet run a build that stores one, so the initial-letter
 *   fallback stays load-bearing rather than decorative.
 * @property role The co-parent's slot, `"mom"` or `"dad"`, read from their profile document.
 *   This is the only thing on this device that knows which slot the *other* parent holds —
 *   Room stores a `users` row for the signed-in user alone — so every screen that names a
 *   parent resolves the second name through here. Null when their document carries no slot
 *   yet, which is true of every pair created before slot assignment shipped and stays true
 *   until the backfill runs. Null must not be replaced by "whichever slot is left": with both
 *   parents still on the same slot, that would attribute one parent's days to the other by
 *   name. It is a slot identifier and is never displayed.
 */
data class PartnerSummary(
    val id: String,
    val name: String,
    val email: String,
    val pairedSinceMillis: Long?,
    val photoUrl: String? = null,
    val role: String? = null,
    /**
     * What the co-parent's device says the family co-parents, or empty when their build has
     * never written it. Unioned with this parent's answer so one side saying "children" is
     * enough for the child records to appear on both.
     */
    val caresFor: Set<FamilyKind> = emptySet(),
    /**
     * The colour the co-parent chose for themselves, or null when their build has never
     * written one. Null draws the default for their slot, which is what the app looked like
     * before anyone could choose.
     */
    val colorCode: String? = null
)

/**
 * Whether this account is linked to a co-parent, and what the pairing screen
 * should offer if it is not.
 */
sealed interface PairingState {

    /** The initial state, before the first Firestore snapshot arrives. */
    data object Loading : PairingState

    /**
     * No co-parent linked.
     *
     * @property activeInvite This user's own outstanding invite, if any
     * @property incoming Invitations addressed to this user's email. Always empty since the security
     *   audit of December 2026: nothing lists them any more, and a code is redeemed through the
     *   preview that names its inviter.
     */
    data class NotPaired(
        val activeInvite: PairingInvite? = null,
        val incoming: List<PairingInvite> = emptyList()
    ) : PairingState

    /**
     * Linked to [partner] — the co-parent the server's link names (`users/{uid}.partnerId`).
     *
     * **Not necessarily the family on screen.** `acceptPairingInvitation` keeps that field on the
     * *first* co-parent, so for a parent in two families this is the first one whatever the family
     * switcher says. A screen that names the co-parent of the family it shows reads
     * `presentation/common/CoParentOnScreen.kt` (names, colours) or `data/chat/ChatPartnerSource`
     * (the thread), which take *which* co-parent from the switcher's projection and only *whether*
     * there is one from here (tester report #11).
     *
     * **Being paired is no longer the end of the pairing screen's job.** A person may
     * co-parent with more than one other adult (docs/DESIGN-multi-family.md, M-4), so the
     * outstanding invite and the incoming ones are carried here too, exactly as they are on
     * [NotPaired]: without them the screen has nothing to render for "invite somebody else",
     * and the feature is unreachable however willing the server is.
     *
     * @property partner The co-parent the server's link names; see above for why that is not
     *   always the family on screen.
     * @property activeInvite This user's own outstanding invite, if any.
     * @property incoming Invitations addressed to this user's email. Always empty since the security
     *   audit of December 2026 (see [NotPaired]).
     */
    data class Paired(
        val partner: PartnerSummary,
        val activeInvite: PairingInvite? = null,
        val incoming: List<PairingInvite> = emptyList()
    ) : PairingState
}

/**
 * This user's own outstanding invite, whichever state carries it, or null while [PairingState.Loading].
 *
 * Paired and unpaired accounts show the same code card, so whatever draws that card (the QR above
 * all) reads the invite through here rather than from [PairingState.NotPaired] alone — which is how
 * a paired parent inviting a second co-parent was shown a card with no QR to scan.
 */
val PairingState.activeInviteOrNull: PairingInvite?
    get() = when (this) {
        PairingState.Loading -> null
        is PairingState.NotPaired -> activeInvite
        is PairingState.Paired -> activeInvite
    }
