'use strict';

const assert = require('assert');
const {fakeDb} = require('./support/account-fake-db');

/*
 * The server's half of the paywall: the callables behind paid actions refuse a locked family while
 * billing is live, and nothing else.
 */

const ALICE = 'alice';
const BOB = 'bob';
const AB = 'alice__bob';
const NOW = Date.parse('2026-12-20T10:00:00Z');
const DAY = 24 * 60 * 60 * 1000;

/**
 * Alice and Bob, paired, with a live family and a billing document.
 *
 * @param {!Object} billingDoc The family's billing fields.
 * @param {boolean=} ended Whether the family has ended (no `families` document).
 * @return {!Object} The fake.
 */
function world(billingDoc, ended) {
  return fakeDb({
    users: [{id: ALICE, partnerIds: [BOB]}, {id: BOB, partnerIds: [ALICE]}],
    families: ended ? [] : [{id: AB}],
    family_billing: [Object.assign({id: AB, members: [ALICE, BOB], comped: false, subscription: null},
        billingDoc)],
  });
}

const LOCKED = {trialEndsAt: 1};
const TRIAL = {trialEndsAt: NOW + DAY};

/**
 * Asserts a refusal for want of a subscription.
 *
 * @param {!Promise} promise The call.
 */
async function refusedForSubscription(promise) {
  await assert.rejects(promise, (err) => {
    assert.strictEqual(err.code, 'failed-precondition');
    assert.strictEqual(err.details && err.details.reason, 'subscription-required');
    return true;
  });
}

describe('server-side subscription gates', () => {
  let fn;
  const saved = process.env.BILLING_ENABLED;

  before(() => {
    fn = require('../index');
  });

  beforeEach(() => {
    process.env.BILLING_ENABLED = 'true';
  });

  after(() => {
    if (saved === undefined) delete process.env.BILLING_ENABLED;
    else process.env.BILLING_ENABLED = saved;
  });

  it('a locked live family cannot reserve an export', async () => {
    await refusedForSubscription(fn.reserveExportGatedImpl(world(LOCKED), ALICE,
        {familyId: AB, fromDate: '2026-11-01', toDate: '2026-11-30', format: 'pdf'}, {now: () => NOW}));
  });

  it('an ended family\'s export passes', async () => {
    await fn.assertFamilyEntitledImpl(world(LOCKED, true), AB, NOW);
  });

  it('a trial family passes', async () => {
    await fn.assertFamilyEntitledImpl(world(TRIAL), AB, NOW);
  });

  it('a comped or subscribed family passes', async () => {
    await fn.assertFamilyEntitledImpl(world(Object.assign({comped: true}, LOCKED)), AB, NOW);
    await fn.assertFamilyEntitledImpl(world(Object.assign(
        {subscription: {state: 'canceled', expiresAt: NOW + DAY}}, LOCKED)), AB, NOW);
  });

  it('a family without a billing document passes', async () => {
    const db = world(LOCKED);
    db._store.family_billing = [];
    await fn.assertFamilyEntitledImpl(db, AB, NOW);
  });

  it('nothing is gated while BILLING_ENABLED is not true', async () => {
    delete process.env.BILLING_ENABLED;
    await fn.assertFamilyEntitledImpl(world(LOCKED), AB, NOW);
  });

  it('a locked family cannot create a calendar link', async () => {
    await refusedForSubscription(fn.createCalendarFeedImpl(world(LOCKED), ALICE, AB, 'en', NOW, 'tok'));
  });

  it('a trial family can create a calendar link', async () => {
    const out = await fn.createCalendarFeedImpl(world(TRIAL), ALICE, AB, 'en', NOW, 'tok');
    assert.strictEqual(out.familyId, AB);
  });

  it('the AI summary without a familyId is invalid-argument for a paired parent', async () => {
    const ai = require('../ai-assist');
    const db = world(TRIAL);
    db._store.users[0].aiConsent = {version: ai.AI_CONSENT_VERSION, grantedAt: 1};
    await assert.rejects(ai.aiAssistImpl(ALICE, {task: 'monthSummary', locale: 'en', month: '2026-11', stats: {
      daysWithParent: [{name: 'Alice', days: 16}, {name: 'Bob', days: 14}], handovers: 8, swapsProposed: 2,
      swapsAccepted: 1, eventsCount: 11, expensesByCurrency: [], balanceByCurrency: [],
    }}, {
      db, config: {enabled: true}, provider: {complete: async () => ({text: 'x'})}, partnersOf: fn.partnersOf,
      log: () => undefined,
    }), (err) => err.code === 'invalid-argument' && /familyId/.test(err.message));
  });

  it('the AI assist refuses a locked family through its gate', async () => {
    const ai = require('../ai-assist');
    const db = world(LOCKED);
    db._store.users[0].aiConsent = {version: ai.AI_CONSENT_VERSION, grantedAt: 1};
    const config = {enabled: true};
    await refusedForSubscription(ai.aiAssistImpl(ALICE, {task: 'reply', locale: 'cs', conversationId: AB}, {
      db, config, provider: {complete: async () => ({text: 'x'})}, partnersOf: fn.partnersOf,
      assertEntitled: (familyId) => fn.assertFamilyEntitledImpl(db, familyId, NOW),
      log: () => undefined,
    }));
  });
});
