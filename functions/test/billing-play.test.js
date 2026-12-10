'use strict';

const assert = require('assert');
const {fakeDb} = require('./support/account-fake-db');
const billing = require('../billing');

/*
 * Google Play purchases: verified by the phone's call, followed by the store's notifications, and
 * re-read by the sweep when a notification was missed.
 */

const ALICE = 'alice';
const BOB = 'bob';
const CAROL = 'carol';
const AB = [ALICE, BOB].sort().join('__');
const AC = [ALICE, CAROL].sort().join('__');
const NOW = Date.parse('2026-12-10T10:00:00Z');
const DAY = 24 * 60 * 60 * 1000;

/**
 * A Play `subscriptionsv2` resource.
 *
 * @param {!Object} o Overrides: `uid`, `state`, `expires`, `product`, `linked`, `acknowledged`.
 * @return {!Object} The resource.
 */
function v2(o) {
  const opts = Object.assign({uid: ALICE, state: 'SUBSCRIPTION_STATE_ACTIVE', expires: NOW + 30 * DAY,
    product: 'family', acknowledged: false, started: NOW}, o || {});
  const out = {
    subscriptionState: opts.state,
    startTime: new Date(opts.started).toISOString(),
    acknowledgementState: opts.acknowledged ?
      'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED' : 'ACKNOWLEDGEMENT_STATE_PENDING',
    latestOrderId: 'GPA.1',
    externalAccountIdentifiers: {obfuscatedExternalAccountId: billing.sha256hex(opts.uid)},
    lineItems: [{
      productId: opts.product,
      expiryTime: new Date(opts.expires).toISOString(),
      autoRenewingPlan: {autoRenewEnabled: true},
      offerDetails: {basePlanId: 'monthly'},
    }],
  };
  if (opts.linked) out.linkedPurchaseToken = opts.linked;
  return out;
}

/**
 * A fake Play API answering from a table of tokens.
 *
 * @param {!Object<string, !Object>} tokens Resources by token.
 * @return {!Object} `{getSubscription, acknowledge, acknowledged, failing}`.
 */
function fakePlay(tokens) {
  const api = {
    tokens,
    acknowledged: [],
    failing: false,
    async getSubscription(token) {
      if (api.failing) throw Object.assign(new Error('unavailable'), {status: 503});
      if (!api.tokens[token]) throw Object.assign(new Error('not found'), {status: 404});
      return JSON.parse(JSON.stringify(api.tokens[token]));
    },
    async acknowledge(productId, token) {
      api.acknowledged.push(token);
    },
    revoked: [],
    revokeFailing: false,
    async revokeWithProratedRefund(token) {
      if (api.revokeFailing) throw Object.assign(new Error('unavailable'), {status: 503});
      api.revoked.push(token);
      api.tokens[token] = Object.assign({}, api.tokens[token],
          {subscriptionState: 'SUBSCRIPTION_STATE_EXPIRED'});
    },
  };
  return api;
}

/**
 * The deps the functions take.
 *
 * @param {!Object} play The fake Play API.
 * @param {number=} nowMillis The clock.
 * @return {!Object} The deps.
 */
function depsWith(play, nowMillis) {
  return {
    nowMillis: nowMillis === undefined ? NOW : nowMillis,
    getUser: async () => null,
    getUserByEmail: async () => null,
    play,
  };
}

/**
 * A paired world: Alice with Bob, and optionally Carol, each family with its billing document.
 *
 * @param {boolean} withCarol Whether Alice also co-parents with Carol.
 * @return {!Object} The fake db.
 */
function world(withCarol) {
  const users = [
    {id: ALICE, partnerIds: withCarol ? [BOB, CAROL] : [BOB]},
    {id: BOB, partnerIds: [ALICE]},
  ];
  const families = [{id: AB}];
  if (withCarol) {
    users.push({id: CAROL, partnerIds: [ALICE]});
    families.push({id: AC});
  }
  return fakeDb({users, families});
}

/**
 * A stored document, or undefined.
 *
 * @param {!Object} db The fake.
 * @param {string} collection The collection.
 * @param {string} id The id.
 * @return {?Object} The document.
 */
function docOf(db, collection, id) {
  return (db._store[collection] || []).find((d) => d.id === id);
}

describe('Play purchases', () => {
  let fn;

  before(() => {
    fn = require('../index');
  });

  /**
   * Creates the billing documents of the world's families.
   *
   * @param {!Object} db The fake.
   * @param {!Object} deps The deps.
   */
  async function ensureFamilies(db, deps) {
    for (const doc of db._store.families) {
      await billing.ensureFamilyBillingImpl(db, doc.id, doc.id.split('__'), deps);
    }
  }

  it('records and acknowledges a valid purchase', async () => {
    const db = world(false);
    const play = fakePlay({t1: v2()});
    const deps = depsWith(play);
    await ensureFamilies(db, deps);
    const out = await fn.verifyPlaySubscriptionImpl(db, ALICE, {purchaseToken: 't1'}, deps);
    assert.deepStrictEqual(out, {state: 'active'});
    const doc = docOf(db, 'billing_purchases', billing.sha256hex('t1'));
    assert.strictEqual(doc.purchaserUid, ALICE);
    assert.strictEqual(doc.accountHash, billing.sha256hex(ALICE));
    assert.strictEqual(doc.productId, 'family');
    assert.strictEqual(doc.basePlanId, 'monthly');
    assert.strictEqual(doc.state, 'active');
    assert.strictEqual(billing.millisOf(doc.expiresAt), NOW + 30 * DAY);
    assert.strictEqual(doc.acknowledged, true);
    assert.deepStrictEqual(play.acknowledged, ['t1']);
    assert.strictEqual(docOf(db, 'family_billing', AB).subscription.purchaserUid, ALICE);
  });

  /**
   * Asserts that a promise rejects with an HttpsError carrying [reason].
   *
   * @param {!Promise} promise The call.
   * @param {string} reason The expected `details.reason`.
   */
  async function rejectsWith(promise, reason) {
    await assert.rejects(promise, (err) => {
      assert.strictEqual(err.details && err.details.reason, reason);
      return true;
    });
  }

  it('refuses another account\'s token', async () => {
    const db = world(false);
    const deps = depsWith(fakePlay({t1: v2({uid: BOB})}));
    await rejectsWith(fn.verifyPlaySubscriptionImpl(db, ALICE, {purchaseToken: 't1'}, deps), 'wrong-account');
    assert.strictEqual(docOf(db, 'billing_purchases', billing.sha256hex('t1')), undefined);
  });

  it('refuses another product', async () => {
    const db = world(false);
    const deps = depsWith(fakePlay({t1: v2({product: 'other'})}));
    await rejectsWith(fn.verifyPlaySubscriptionImpl(db, ALICE, {purchaseToken: 't1'}, deps),
        'invalid-argument');
  });

  it('refuses a token recorded for another payer', async () => {
    const db = world(false);
    db._store.billing_purchases = [{id: billing.sha256hex('t1'), purchaserUid: BOB, purchaseToken: 't1'}];
    const deps = depsWith(fakePlay({t1: v2()}));
    await rejectsWith(fn.verifyPlaySubscriptionImpl(db, ALICE, {purchaseToken: 't1'}, deps), 'already-bound');
  });

  it('verifying twice is harmless', async () => {
    const db = world(false);
    const play = fakePlay({t1: v2()});
    const deps = depsWith(play);
    await ensureFamilies(db, deps);
    await fn.verifyPlaySubscriptionImpl(db, ALICE, {purchaseToken: 't1'}, deps);
    play.tokens.t1 = v2({acknowledged: true});
    await fn.verifyPlaySubscriptionImpl(db, ALICE, {purchaseToken: 't1'}, deps);
    assert.strictEqual(db._store.billing_purchases.length, 1);
    assert.deepStrictEqual(play.acknowledged, ['t1']);
  });

  it('an upgrade supersedes the linked purchase', async () => {
    const db = world(false);
    const play = fakePlay({t1: v2(), t2: v2({linked: 't1', expires: NOW + 365 * DAY})});
    const deps = depsWith(play);
    await ensureFamilies(db, deps);
    await fn.verifyPlaySubscriptionImpl(db, ALICE, {purchaseToken: 't1'}, deps);
    await fn.verifyPlaySubscriptionImpl(db, ALICE, {purchaseToken: 't2'}, deps);
    assert.strictEqual(docOf(db, 'billing_purchases', billing.sha256hex('t1')).supersededBy,
        billing.sha256hex('t2'));
    const family = docOf(db, 'family_billing', AB);
    assert.strictEqual(billing.millisOf(family.subscription.expiresAt), NOW + 365 * DAY);
    assert.strictEqual(family.otherActiveSubscriptions, 0);
  });

  it('a payer\'s subscription reaches both of their families', async () => {
    const db = world(true);
    const deps = depsWith(fakePlay({t1: v2()}));
    await ensureFamilies(db, deps);
    await fn.verifyPlaySubscriptionImpl(db, ALICE, {purchaseToken: 't1'}, deps);
    assert.strictEqual(docOf(db, 'family_billing', AB).subscription.state, 'active');
    assert.strictEqual(docOf(db, 'family_billing', AC).subscription.state, 'active');
  });

  it('a family the payer pairs into later is subscribed at creation', async () => {
    const db = world(false);
    const deps = depsWith(fakePlay({t1: v2()}));
    await ensureFamilies(db, deps);
    await fn.verifyPlaySubscriptionImpl(db, ALICE, {purchaseToken: 't1'}, deps);
    await billing.ensureFamilyBillingImpl(db, AC, [ALICE, CAROL], deps);
    assert.strictEqual(docOf(db, 'family_billing', AC).subscription.purchaserUid, ALICE);
  });

  it('an RTDN re-reads the purchase whatever its type says', async () => {
    const db = world(false);
    const play = fakePlay({t1: v2()});
    const deps = depsWith(play);
    await ensureFamilies(db, deps);
    await fn.verifyPlaySubscriptionImpl(db, ALICE, {purchaseToken: 't1'}, deps);
    play.tokens.t1 = v2({state: 'SUBSCRIPTION_STATE_ON_HOLD', acknowledged: true});
    await fn.onPlayBillingNotificationImpl(db,
        {subscriptionNotification: {notificationType: 4, purchaseToken: 't1'}}, deps);
    assert.strictEqual(docOf(db, 'billing_purchases', billing.sha256hex('t1')).state, 'on_hold');
    assert.strictEqual(docOf(db, 'family_billing', AB).subscription.state, 'on_hold');
  });

  it('an unknown token is bound by its account hash', async () => {
    const db = world(false);
    const deps = depsWith(fakePlay({t9: v2({uid: BOB})}));
    await ensureFamilies(db, deps);
    await fn.onPlayBillingNotificationImpl(db, {subscriptionNotification: {purchaseToken: 't9'}}, deps);
    assert.strictEqual(docOf(db, 'billing_purchases', billing.sha256hex('t9')).purchaserUid, BOB);
    assert.strictEqual(docOf(db, 'family_billing', AB).subscription.purchaserUid, BOB);
  });

  it('a token nobody can be found for is stored unbound', async () => {
    const db = world(false);
    const deps = depsWith(fakePlay({t9: v2({uid: 'stranger'})}));
    await ensureFamilies(db, deps);
    await fn.onPlayBillingNotificationImpl(db, {subscriptionNotification: {purchaseToken: 't9'}}, deps);
    assert.strictEqual(docOf(db, 'billing_purchases', billing.sha256hex('t9')).purchaserUid, '');
    assert.strictEqual(docOf(db, 'family_billing', AB).subscription, null);
  });

  it('a test notification changes nothing', async () => {
    const db = world(false);
    const out = await fn.onPlayBillingNotificationImpl(db, {testNotification: {version: '1.0'}},
        depsWith(fakePlay({})));
    assert.strictEqual(out, 'test');
    assert.strictEqual(db._store.billing_purchases, undefined);
  });

  it('a Play outage is store-unavailable and records nothing', async () => {
    const db = world(false);
    const play = fakePlay({t1: v2()});
    play.failing = true;
    await rejectsWith(fn.verifyPlaySubscriptionImpl(db, ALICE, {purchaseToken: 't1'}, depsWith(play)),
        'store-unavailable');
    assert.strictEqual(docOf(db, 'billing_purchases', billing.sha256hex('t1')), undefined);
  });

  it('the sweep re-reads a purchase whose expiry passed without a notification', async () => {
    const db = world(false);
    const play = fakePlay({t1: v2({expires: NOW + DAY})});
    const deps = depsWith(play);
    await ensureFamilies(db, deps);
    await fn.verifyPlaySubscriptionImpl(db, ALICE, {purchaseToken: 't1'}, deps);
    play.tokens.t1 = v2({state: 'SUBSCRIPTION_STATE_EXPIRED', expires: NOW + DAY, acknowledged: true});
    const later = depsWith(play, NOW + 2 * DAY);
    const out = await fn.refreshLapsedPurchasesImpl(db, later);
    assert.strictEqual(out.refreshed, 1);
    assert.strictEqual(docOf(db, 'billing_purchases', billing.sha256hex('t1')).state, 'expired');
    assert.strictEqual(docOf(db, 'family_billing', AB).subscription.state, 'expired');
  });

  it('records when the purchase started and the consent to start at once', async () => {
    const db = world(false);
    const deps = depsWith(fakePlay({t1: v2()}));
    await ensureFamilies(db, deps);
    await fn.verifyPlaySubscriptionImpl(db, ALICE, {purchaseToken: 't1', immediateStartConsent: true}, deps);
    const doc = docOf(db, 'billing_purchases', billing.sha256hex('t1'));
    assert.strictEqual(billing.millisOf(doc.startedAt), NOW);
    assert.strictEqual(billing.millisOf(doc.immediateStartConsentAt), NOW);
    // A later restore, which carries no consent, keeps the recorded one.
    await fn.verifyPlaySubscriptionImpl(db, ALICE, {purchaseToken: 't1'}, depsWith(deps.play, NOW + DAY));
    assert.strictEqual(billing.millisOf(docOf(db, 'billing_purchases', billing.sha256hex('t1'))
        .immediateStartConsentAt), NOW);
  });

  it('a restore records no consent the buyer never gave', async () => {
    const db = world(false);
    const deps = depsWith(fakePlay({t1: v2()}));
    await fn.verifyPlaySubscriptionImpl(db, ALICE, {purchaseToken: 't1'}, deps);
    assert.strictEqual(docOf(db, 'billing_purchases', billing.sha256hex('t1')).immediateStartConsentAt, null);
  });

  it('the buyer withdraws within 14 days and Play refunds the rest', async () => {
    const db = world(false);
    const play = fakePlay({t1: v2()});
    const deps = depsWith(play);
    await ensureFamilies(db, deps);
    await fn.verifyPlaySubscriptionImpl(db, ALICE, {purchaseToken: 't1', immediateStartConsent: true}, deps);
    const out = await fn.withdrawPlaySubscriptionImpl(db, ALICE, depsWith(play, NOW + 13 * DAY));
    assert.deepStrictEqual(play.revoked, ['t1']);
    assert.deepStrictEqual(out, {state: 'expired'});
    const doc = docOf(db, 'billing_purchases', billing.sha256hex('t1'));
    assert.strictEqual(billing.millisOf(doc.withdrawnAt), NOW + 13 * DAY);
    assert.strictEqual(docOf(db, 'family_billing', AB).subscription.state, 'expired');
  });

  it('a withdrawal after 14 days is refused and revokes nothing', async () => {
    const db = world(false);
    const play = fakePlay({t1: v2()});
    const deps = depsWith(play);
    await fn.verifyPlaySubscriptionImpl(db, ALICE, {purchaseToken: 't1'}, deps);
    await rejectsWith(fn.withdrawPlaySubscriptionImpl(db, ALICE, depsWith(play, NOW + 15 * DAY)),
        'withdrawal-period-over');
    assert.deepStrictEqual(play.revoked, []);
  });

  it('only the purchaser can withdraw, and only once', async () => {
    const db = world(false);
    const play = fakePlay({t1: v2()});
    const deps = depsWith(play);
    await fn.verifyPlaySubscriptionImpl(db, ALICE, {purchaseToken: 't1'}, deps);
    await rejectsWith(fn.withdrawPlaySubscriptionImpl(db, BOB, deps), 'nothing-to-withdraw');
    await fn.withdrawPlaySubscriptionImpl(db, ALICE, deps);
    await rejectsWith(fn.withdrawPlaySubscriptionImpl(db, ALICE, deps), 'nothing-to-withdraw');
    assert.deepStrictEqual(play.revoked, ['t1']);
  });

  it('a store outage during a withdrawal records nothing', async () => {
    const db = world(false);
    const play = fakePlay({t1: v2()});
    const deps = depsWith(play);
    await fn.verifyPlaySubscriptionImpl(db, ALICE, {purchaseToken: 't1'}, deps);
    play.revokeFailing = true;
    await rejectsWith(fn.withdrawPlaySubscriptionImpl(db, ALICE, deps), 'store-unavailable');
    assert.strictEqual(docOf(db, 'billing_purchases', billing.sha256hex('t1')).withdrawnAt, null);
  });
});
