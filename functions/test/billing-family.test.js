'use strict';

const assert = require('assert');
const {fakeDb} = require('./support/account-fake-db');
const billing = require('../billing');

/*
 * A family's billing document on the server: the trial that starts when the pair forms, the comp
 * list (testers, by verified address) and the subscription that pays for the family.
 */

const ALICE = 'alice';
const BOB = 'bob';
const CAROL = 'carol';
const AB = [ALICE, BOB].sort().join('__');
const AC = [ALICE, CAROL].sort().join('__');
const NOW = Date.parse('2026-12-10T10:00:00Z');
const DAY = 24 * 60 * 60 * 1000;

/**
 * Auth and the clock, from a table of users.
 *
 * @param {?Object} users `{uid: {email, emailVerified}}`.
 * @param {number=} nowMillis The clock.
 * @return {!Object} The deps.
 */
function depsWith(users, nowMillis) {
  const byUid = users || {};
  return {
    nowMillis: nowMillis === undefined ? NOW : nowMillis,
    getUser: async (uid) => byUid[uid] || null,
    getUserByEmail: async (email) => {
      const uid = Object.keys(byUid).find((u) => (byUid[u].email || '').toLowerCase() === email);
      return uid ? {uid, emailVerified: byUid[uid].emailVerified === true} : null;
    },
  };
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

/**
 * A stored Play purchase.
 *
 * @param {string} id The id.
 * @param {string} uid The purchaser.
 * @param {string} state The state.
 * @param {number} expiresAtMillis The end of the paid period.
 * @return {!Object} The purchase.
 */
function purchase(id, uid, state, expiresAtMillis) {
  return {
    id, store: 'play', purchaserUid: uid, basePlanId: 'monthly', state,
    expiresAt: expiresAtMillis, autoRenewing: true,
  };
}

describe('family billing on the server', () => {
  let myFunctions;
  const savedFlag = process.env.BILLING_ENABLED;

  before(() => {
    myFunctions = require('../index');
  });

  afterEach(() => {
    if (savedFlag === undefined) delete process.env.BILLING_ENABLED;
    else process.env.BILLING_ENABLED = savedFlag;
  });

  it('creates a 14-day trial', async () => {
    const db = fakeDb({});
    const out = await billing.ensureFamilyBillingImpl(db, AB, [BOB, ALICE], depsWith());
    assert.strictEqual(out, 'created');
    const doc = docOf(db, 'family_billing', AB);
    assert.deepStrictEqual(doc.members, [ALICE, BOB]);
    assert.deepStrictEqual(doc.memberHashes, [billing.sha256hex(ALICE), billing.sha256hex(BOB)]);
    assert.strictEqual(billing.millisOf(doc.trialStartedAt), NOW);
    assert.strictEqual(billing.millisOf(doc.trialEndsAt) - billing.millisOf(doc.trialStartedAt),
        1209600000);
    assert.strictEqual(doc.comped, false);
    assert.strictEqual(doc.subscription, null);
    assert.strictEqual(doc.otherActiveSubscriptions, 0);
  });

  it('re-pairing keeps the old trial', async () => {
    const db = fakeDb({});
    await billing.ensureFamilyBillingImpl(db, AB, [ALICE, BOB], depsWith());
    const before = docOf(db, 'family_billing', AB);
    const startedAt = billing.millisOf(before.trialStartedAt);
    const endsAt = billing.millisOf(before.trialEndsAt);
    const out = await billing.ensureFamilyBillingImpl(db, AB, [ALICE, BOB], depsWith({}, NOW + 30 * DAY));
    assert.strictEqual(out, 'existed');
    const after = docOf(db, 'family_billing', AB);
    assert.strictEqual(billing.millisOf(after.trialStartedAt), startedAt);
    assert.strictEqual(billing.millisOf(after.trialEndsAt), endsAt);
  });

  it('a new co-parent starts a new trial', async () => {
    const db = fakeDb({});
    await billing.ensureFamilyBillingImpl(db, AB, [ALICE, BOB], depsWith());
    await billing.ensureFamilyBillingImpl(db, AC, [ALICE, CAROL], depsWith({}, NOW + 30 * DAY));
    assert.strictEqual(billing.millisOf(docOf(db, 'family_billing', AC).trialStartedAt), NOW + 30 * DAY);
    assert.strictEqual(billing.millisOf(docOf(db, 'family_billing', AB).trialStartedAt), NOW);
  });

  it('matches case-insensitively', async () => {
    const db = fakeDb({billing_comps: [{id: 'tester@example.com', addedAt: NOW}]});
    const deps = depsWith({[ALICE]: {email: 'Tester@Example.com', emailVerified: true}});
    await billing.ensureFamilyBillingImpl(db, AB, [ALICE, BOB], deps);
    assert.strictEqual(docOf(db, 'family_billing', AB).comped, true);
  });

  it('an unverified address is not comped', async () => {
    const db = fakeDb({billing_comps: [{id: 'tester@example.com', addedAt: NOW}]});
    const deps = depsWith({[ALICE]: {email: 'tester@example.com', emailVerified: false}});
    await billing.ensureFamilyBillingImpl(db, AB, [ALICE, BOB], deps);
    assert.strictEqual(docOf(db, 'family_billing', AB).comped, false);
  });

  it('a comp removal turns comped off', async () => {
    const db = fakeDb({
      users: [{id: ALICE, partnerIds: [BOB]}],
      families: [{id: AB}],
      billing_comps: [{id: 'tester@example.com', addedAt: NOW}],
    });
    const deps = depsWith({[ALICE]: {email: 'tester@example.com', emailVerified: true}});
    await billing.ensureFamilyBillingImpl(db, AB, [ALICE, BOB], deps);
    assert.strictEqual(docOf(db, 'family_billing', AB).comped, true);
    await db.collection('billing_comps').doc('tester@example.com').delete();
    await myFunctions.billingCompChangedImpl(db, 'tester@example.com', deps);
    assert.strictEqual(docOf(db, 'family_billing', AB).comped, false);
  });

  it('a member\'s entitled purchase makes the family subscribed', async () => {
    const db = fakeDb({billing_purchases: [purchase('p1', BOB, 'active', NOW + 20 * DAY)]});
    await billing.ensureFamilyBillingImpl(db, AB, [ALICE, BOB], depsWith());
    const doc = docOf(db, 'family_billing', AB);
    assert.strictEqual(doc.subscription.state, 'active');
    assert.strictEqual(doc.subscription.plan, 'monthly');
    assert.strictEqual(doc.subscription.purchaserUid, BOB);
    assert.strictEqual(billing.millisOf(doc.subscription.expiresAt), NOW + 20 * DAY);
    assert.strictEqual(doc.otherActiveSubscriptions, 0);
  });

  it('an expired purchase is shown but not entitled', async () => {
    const db = fakeDb({billing_purchases: [purchase('p1', ALICE, 'expired', NOW - DAY)]});
    await billing.ensureFamilyBillingImpl(db, AB, [ALICE, BOB], depsWith());
    const doc = docOf(db, 'family_billing', AB);
    assert.strictEqual(doc.subscription.state, 'expired');
    assert.strictEqual(billing.subscriptionEntitles(
        {state: doc.subscription.state, expiresAtMillis: billing.millisOf(doc.subscription.expiresAt)},
        NOW), false);
  });

  it('two entitled purchases count one other', async () => {
    const db = fakeDb({billing_purchases: [
      purchase('p1', ALICE, 'active', NOW + 20 * DAY),
      purchase('p2', BOB, 'active', NOW + 300 * DAY),
    ]});
    await billing.ensureFamilyBillingImpl(db, AB, [ALICE, BOB], depsWith());
    const doc = docOf(db, 'family_billing', AB);
    assert.strictEqual(doc.subscription.purchaserUid, BOB);
    assert.strictEqual(doc.otherActiveSubscriptions, 1);
  });

  it('onFamilyCreated creates nothing while BILLING_ENABLED is not true', async () => {
    delete process.env.BILLING_ENABLED;
    const db = fakeDb({});
    const out = await myFunctions.billingOnFamilyCreatedImpl(db, AB, depsWith());
    assert.strictEqual(out, 'disabled');
    assert.strictEqual(docOf(db, 'family_billing', AB), undefined);
    process.env.BILLING_ENABLED = 'true';
    assert.strictEqual(await myFunctions.billingOnFamilyCreatedImpl(db, AB, depsWith()), 'created');
  });

  it('the backfill starts every existing family\'s trial now', async () => {
    const db = fakeDb({families: [{id: AB}, {id: AC}, {id: 'not-a-pair'}]});
    const out = await myFunctions.ensureAllFamilyBillingImpl(db, depsWith());
    assert.deepStrictEqual(out, {created: 2, existed: 0, skipped: 1});
    assert.strictEqual(billing.millisOf(docOf(db, 'family_billing', AC).trialStartedAt), NOW);
    const again = await myFunctions.ensureAllFamilyBillingImpl(db, depsWith({}, NOW + DAY));
    assert.deepStrictEqual(again, {created: 0, existed: 2, skipped: 1});
  });

  it('one family that fails does not stop the sweep for the others', async () => {
    const db = fakeDb({families: [{id: AB}, {id: AC}]});
    const deps = depsWith();
    deps.getUser = async (uid) => {
      if (uid === BOB) throw new Error('auth unavailable');
      return null;
    };
    const out = await myFunctions.ensureAllFamilyBillingImpl(db, deps);
    assert.deepStrictEqual(out, {created: 1, existed: 0, skipped: 0, failed: 1});
    assert.ok(docOf(db, 'family_billing', AC));
  });

  it('a comp reaches every live family of the comped parent', async () => {
    const db = fakeDb({
      users: [{id: ALICE, partnerIds: [BOB, CAROL]}],
      families: [{id: AB}, {id: AC}],
    });
    const deps = depsWith({[ALICE]: {email: 'tester@example.com', emailVerified: true}});
    await billing.ensureFamilyBillingImpl(db, AB, [ALICE, BOB], deps);
    await billing.ensureFamilyBillingImpl(db, AC, [ALICE, CAROL], deps);
    await db.collection('billing_comps').doc('tester@example.com').set({addedAt: NOW});
    assert.deepStrictEqual(await myFunctions.livePayerFamiliesImpl(db, ALICE), [AB, AC].sort());
    await myFunctions.billingCompChangedImpl(db, 'tester@example.com', deps);
    assert.strictEqual(docOf(db, 'family_billing', AB).comped, true);
    assert.strictEqual(docOf(db, 'family_billing', AC).comped, true);
  });

  it('account deletion removes the member\'s billing documents and purchases', async () => {
    const db = fakeDb({
      users: [{id: ALICE, partnerId: BOB}, {id: BOB, partnerId: ALICE}],
      family_billing: [{id: AB, members: [ALICE, BOB]}, {id: 'x__y', members: ['x', 'y']}],
      billing_purchases: [purchase('p1', ALICE, 'active', NOW + DAY), purchase('p2', 'x', 'active', NOW)],
    });
    const out = await myFunctions.deleteAccountDataImpl(db, ALICE);
    assert.deepStrictEqual(db._store.family_billing.map((d) => d.id), ['x__y']);
    assert.deepStrictEqual(db._store.billing_purchases.map((d) => d.id), ['p2']);
    assert.strictEqual(out.family_billing, 1);
    assert.strictEqual(out.billing_purchases, 1);
  });
});
