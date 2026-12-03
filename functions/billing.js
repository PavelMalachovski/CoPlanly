'use strict';

/**
 * The family subscription's one entitlement rule, shared with the phone.
 *
 * `shared/.../domain/billing/EntitlementRule.kt` is the Kotlin twin; both are held to
 * `test/fixtures/entitlement-cases.json`, so change the two and the fixture together.
 * See docs/superpowers/specs/2026-12-03-family-subscription-design.md.
 */

const crypto = require('crypto');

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

/** Every state but 'locked' lets a parent create and change. */
function isOpen(state) {
  return state !== 'locked';
}

/** Google Play's subscriptionsv2 state, in this module's words; anything unknown is 'expired'. */
function stateFromPlay(v2State) {
  return PLAY_STATES[v2State] || 'expired';
}

/** SHA-256 of a UTF-8 text, in lower-case hex. */
function sha256hex(text) {
  return crypto.createHash('sha256').update(String(text), 'utf8').digest('hex');
}

module.exports = {
  TRIAL_MILLIS,
  subscriptionEntitles,
  evaluate,
  isOpen,
  stateFromPlay,
  sha256hex,
};
