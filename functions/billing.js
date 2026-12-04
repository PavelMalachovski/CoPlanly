'use strict';

/**
 * The family subscription's one entitlement rule, shared with the phone.
 *
 * `shared/.../domain/billing/EntitlementRule.kt` is the Kotlin twin; both are held to
 * `test/fixtures/entitlement-cases.json`, so change the two and the fixture together.
 * See docs/superpowers/specs/2026-12-03-family-subscription-design.md.
 */

const crypto = require('crypto');
const {Timestamp} = require('firebase-admin/firestore');

/** Fourteen days, counted from the moment the pair formed. */
const TRIAL_MILLIS = 14 * 24 * 60 * 60 * 1000;

const ENTITLING_STATES = new Set(['active', 'grace', 'canceled']);

const PLAY_STATES = {
  SUBSCRIPTION_STATE_ACTIVE: 'active',
  SUBSCRIPTION_STATE_IN_GRACE_PERIOD: 'grace',
  SUBSCRIPTION_STATE_CANCELED: 'canceled',
  SUBSCRIPTION_STATE_ON_HOLD: 'on_hold',
  SUBSCRIPTION_STATE_PAUSED: 'paused',
  SUBSCRIPTION_STATE_PENDING: 'pending',
  SUBSCRIPTION_STATE_EXPIRED: 'expired',
  SUBSCRIPTION_STATE_PENDING_PURCHASE_CANCELED: 'expired',
};

/**
 * Whether a subscription opens the family's paid actions now: an active, grace-period or
 * canceled (not yet expired) subscription whose paid period has not ended.
 *
 * @param {?Object} sub `{state, expiresAtMillis}`, or null.
 * @param {number} nowMillis The clock.
 * @return {boolean} The answer.
 */
function subscriptionEntitles(sub, nowMillis) {
  if (!sub) return false;
  return ENTITLING_STATES.has(sub.state) &&
      typeof sub.expiresAtMillis === 'number' &&
      sub.expiresAtMillis > nowMillis;
}

/**
 * The family's entitlement: 'solo' | 'unknown' | 'comped' | 'subscribed' | 'trial' | 'locked'.
 * The first that applies wins, in that order.
 *
 * @param {?Object} billing `{trialEndsAtMillis, comped, subscription}`, or null before it arrives.
 * @param {boolean} paired Whether the family has two parents.
 * @param {number} nowMillis The clock.
 * @return {string} The answer.
 */
function evaluate(billing, paired, nowMillis) {
  if (!paired) return 'solo';
  if (!billing) return 'unknown';
  if (billing.comped === true) return 'comped';
  if (subscriptionEntitles(billing.subscription, nowMillis)) return 'subscribed';
  if (typeof billing.trialEndsAtMillis === 'number' && nowMillis < billing.trialEndsAtMillis) {
    return 'trial';
  }
  return 'locked';
}

/** Every state but 'locked' lets a parent create and change.
 *
 * @param {string} state An entitlement state.
 * @return {boolean} The answer.
 */
function isOpen(state) {
  return state !== 'locked';
}

/** Google Play's subscriptionsv2 state, in this module's words; anything unknown is 'expired'.
 *
 * @param {string} v2State `subscriptionsv2`'s `subscriptionState`.
 * @return {string} The answer.
 */
function stateFromPlay(v2State) {
  return PLAY_STATES[v2State] || 'expired';
}

/** SHA-256 of a UTF-8 text, in lower-case hex.
 *
 * @param {string} text Any text.
 * @return {string} The answer.
 */
function sha256hex(text) {
  return crypto.createHash('sha256').update(String(text), 'utf8').digest('hex');
}


/**
 * Milliseconds since the epoch from what Firestore hands back for a time: a `Timestamp`, a
 * serialised one (`{_seconds, _nanoseconds}`), or a number. Anything else is `null`.
 *
 * @param {*} value A Firestore time.
 * @return {?number} The answer.
 */
function millisOf(value) {
  if (typeof value === 'number' && Number.isFinite(value)) return value;
  if (!value || typeof value !== 'object') return null;
  if (typeof value.toMillis === 'function') return value.toMillis();
  if (typeof value._seconds === 'number') {
    return value._seconds * 1000 + Math.floor((value._nanoseconds || 0) / 1e6);
  }
  if (typeof value.seconds === 'number') {
    return value.seconds * 1000 + Math.floor((value.nanoseconds || 0) / 1e6);
  }
  return null;
}

/**
 * Creates `family_billing/{familyId}` when it is absent: a fourteen-day trial from now, not comped,
 * no subscription. A family that already has one keeps its trial, so unpairing and pairing again
 * with the same co-parent never starts a second trial; a new co-parent is a new family id and a new
 * trial. Then works out what pays for the family ([recomputeFamilyBillingImpl]).
 *
 * @param {!Object} db Firestore.
 * @param {string} familyId the family, `custodyModelKey` of its two parents.
 * @param {!Array<string>} members the two parents.
 * @param {!Object} deps `{nowMillis, getUser, getUserByEmail}`.
 * @return {!Promise<string>} 'created' or 'existed'.
 */
async function ensureFamilyBillingImpl(db, familyId, members, deps) {
  const ref = db.collection('family_billing').doc(familyId);
  const sorted = members.slice().sort();
  const now = deps.nowMillis;
  const outcome = await db.runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    if (snap.exists) return 'existed';
    tx.set(ref, {
      members: sorted,
      memberHashes: sorted.map(sha256hex),
      trialStartedAt: Timestamp.fromMillis(now),
      trialEndsAt: Timestamp.fromMillis(now + TRIAL_MILLIS),
      comped: false,
      subscription: null,
      otherActiveSubscriptions: 0,
      updatedAt: Timestamp.fromMillis(now),
    });
    return 'created';
  });
  await recomputeFamilyBillingImpl(db, familyId, deps);
  return outcome;
}

/**
 * Whether one of [members] is on the comp list: a verified address of theirs names a
 * `billing_comps/{lowercased address}` document. An unverified address never comps a family.
 *
 * @param {!Object} db Firestore.
 * @param {!Array<string>} members The two parents.
 * @param {!Object} deps `{nowMillis, getUser, getUserByEmail}`.
 */
async function compedMembers(db, members, deps) {
  for (const uid of members) {
    const user = await deps.getUser(uid);
    if (!user || user.emailVerified !== true || typeof user.email !== 'string' || !user.email) continue;
    const comp = await db.collection('billing_comps').doc(user.email.trim().toLowerCase()).get();
    if (comp.exists) return true;
  }
  return false;
}

/**
 * Re-derives what pays for a family: whether a member is comped, and the members' store purchases.
 * The family's subscription is the entitled purchase that runs longest, else the latest purchase
 * (shown, not entitling), else none; `otherActiveSubscriptions` counts the entitled ones beyond it.
 *
 * @param {!Object} db Firestore.
 * @param {string} familyId The family, its two parents' uids sorted and joined.
 * @param {!Object} deps `{nowMillis, getUser, getUserByEmail}`.
 * @return {!Promise<string>} 'missing' when the family has no billing document, else 'updated'.
 */
async function recomputeFamilyBillingImpl(db, familyId, deps) {
  const ref = db.collection('family_billing').doc(familyId);
  const snap = await ref.get();
  if (!snap.exists) return 'missing';
  const members = Array.isArray((snap.data() || {}).members) ? snap.data().members : [];
  const now = deps.nowMillis;

  const comped = await compedMembers(db, members, deps);

  // One equality query per member rather than `in`: a family has two members, and the purchase's
  // owner is what the query reads.
  const purchases = [];
  for (const uid of members) {
    const found = await db.collection('billing_purchases').where('purchaserUid', '==', uid).get();
    for (const doc of found.docs) {
      const data = doc.data() || {};
      if (data.supersededBy) continue;
      purchases.push(data);
    }
  }
  const asSub = (p) => ({state: p.state, expiresAtMillis: millisOf(p.expiresAt)});
  const byExpiry = (a, b) => (millisOf(b.expiresAt) || 0) - (millisOf(a.expiresAt) || 0);
  const entitled = purchases.filter((p) => subscriptionEntitles(asSub(p), now)).sort(byExpiry);
  const best = entitled[0] || purchases.slice().sort(byExpiry)[0] || null;
  const expiresMillis = best ? millisOf(best.expiresAt) : null;

  await ref.update({
    comped,
    subscription: best ? {
      store: best.store || 'play',
      plan: best.basePlanId || '',
      state: typeof best.state === 'string' ? best.state : 'expired',
      expiresAt: expiresMillis === null ? null : Timestamp.fromMillis(expiresMillis),
      autoRenewing: best.autoRenewing === true,
      purchaserUid: best.purchaserUid || '',
    } : null,
    otherActiveSubscriptions: Math.max(entitled.length - 1, 0),
    updatedAt: Timestamp.fromMillis(now),
  });
  return 'updated';
}

module.exports = {
  TRIAL_MILLIS,
  subscriptionEntitles,
  evaluate,
  isOpen,
  stateFromPlay,
  sha256hex,
  millisOf,
  ensureFamilyBillingImpl,
  recomputeFamilyBillingImpl,
};
