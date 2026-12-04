'use strict';

const assert = require('assert');
const {Timestamp} = require('firebase-admin/firestore');
const {fakeDb} = require('./support/account-fake-db');
const notices = require('../trial-notices');

/*
 * The two pushes before a family's free period ends (design
 * `docs/superpowers/specs/2026-12-04-trial-ending-notifications-design.md`): three days before,
 * and on the last day, each to both parents, each once.
 */

const ALICE = 'alice';
const BOB = 'bob';
const AB = [ALICE, BOB].sort().join('__');
const NOW = Date.parse('2026-12-10T08:00:00Z');
const HOUR = 60 * 60 * 1000;
const DAY = 24 * HOUR;

/**
 * A family's billing document whose trial ends [leftMillis] after [NOW].
 *
 * @param {number} leftMillis Time left in the trial.
 * @param {!Object=} extra Fields to add or replace.
 * @return {!Object} The document data.
 */
function billingDoc(leftMillis, extra) {
  return Object.assign({
    members: [ALICE, BOB],
    trialStartedAt: Timestamp.fromMillis(NOW + leftMillis - 14 * DAY),
    trialEndsAt: Timestamp.fromMillis(NOW + leftMillis),
    comped: false,
    subscription: null,
  }, extra || {});
}

/**
 * The live-family check, answering for [AB] with both profiles.
 *
 * @param {!Object} tokens `{uid: fcmToken}`.
 * @param {boolean=} live Whether the family is live.
 * @return {function(!Object, string, string): !Promise<?Object>} The check.
 */
function liveFamilyWith(tokens, live) {
  return async (db, familyId, uid) => {
    if (live === false || familyId !== AB) return null;
    const profile = (u) => (tokens[u] ? {fcmToken: tokens[u]} : {});
    const other = uid === ALICE ? BOB : ALICE;
    return {members: [uid, other], profiles: {[uid]: profile(uid), [other]: profile(other)}};
  };
}

/**
 * The queued pushes, oldest first.
 *
 * @param {!Object} db The fake.
 * @return {!Array<!Object>} The queue's documents.
 */
function queued(db) {
  return (db._store.notification_queue || []).slice();
}

describe('trial notices: which one is due', () => {
  it('is the three-day notice with two and a half days left', () => {
    assert.strictEqual(notices.trialNoticeDue(billingDoc(2.5 * DAY), NOW), 'soon');
  });

  it('is the three-day notice with exactly three days left', () => {
    assert.strictEqual(notices.trialNoticeDue(billingDoc(3 * DAY), NOW), 'soon');
  });

  it('is the last-day notice with twelve hours left', () => {
    assert.strictEqual(notices.trialNoticeDue(billingDoc(12 * HOUR), NOW), 'today');
  });

  it('is the last-day notice with exactly a day left', () => {
    assert.strictEqual(notices.trialNoticeDue(billingDoc(DAY), NOW), 'today');
  });

  it('is nothing with four days left', () => {
    assert.strictEqual(notices.trialNoticeDue(billingDoc(4 * DAY), NOW), null);
  });

  it('is nothing once the trial has ended', () => {
    assert.strictEqual(notices.trialNoticeDue(billingDoc(-HOUR), NOW), null);
    assert.strictEqual(notices.trialNoticeDue(billingDoc(0), NOW), null);
  });

  it('is nothing for a comped family', () => {
    assert.strictEqual(notices.trialNoticeDue(billingDoc(2 * DAY, {comped: true}), NOW), null);
  });

  it('is nothing for a family with an entitling subscription', () => {
    const subscription = {state: 'active', expiresAt: Timestamp.fromMillis(NOW + 30 * DAY)};
    assert.strictEqual(notices.trialNoticeDue(billingDoc(2 * DAY, {subscription}), NOW), null);
  });

  it('is nothing once that notice was sent', () => {
    assert.strictEqual(
        notices.trialNoticeDue(billingDoc(2 * DAY, {trialNotices: {soon: NOW - HOUR}}), NOW), null);
    assert.strictEqual(
        notices.trialNoticeDue(billingDoc(12 * HOUR, {trialNotices: {today: NOW - HOUR}}), NOW),
        null);
  });

  it('is the last-day notice after the three-day one', () => {
    assert.strictEqual(
        notices.trialNoticeDue(billingDoc(12 * HOUR, {trialNotices: {soon: NOW - 2 * DAY}}), NOW),
        'today');
  });

  it('is nothing for a document with no trial end', () => {
    assert.strictEqual(notices.trialNoticeDue({members: [ALICE, BOB]}, NOW), null);
    assert.strictEqual(notices.trialNoticeDue(null, NOW), null);
  });
});

describe('trial notices: the sweep', () => {
  it('pushes the three-day notice to both parents and records it', async () => {
    const db = fakeDb({family_billing: [Object.assign({id: AB}, billingDoc(2 * DAY))]});
    const out = await notices.sweepTrialNoticesImpl(db, NOW,
        {liveFamily: liveFamilyWith({[ALICE]: 'ta', [BOB]: 'tb'})});

    assert.deepStrictEqual(out, {soon: 1, today: 0, skipped: 0, failed: 0});
    const pushes = queued(db);
    assert.deepStrictEqual(pushes.map((d) => d.id).sort(),
        [`srv_trial_ending_soon_${AB}_${ALICE}`, `srv_trial_ending_soon_${AB}_${BOB}`]);
    pushes.forEach((push) => {
      assert.deepStrictEqual(push.data,
          {type: notices.PUSH_SOON, familyId: AB, endsAt: String(NOW + 2 * DAY)});
      assert.strictEqual(push.status, 'pending');
      assert.ok([ALICE, BOB].includes(push.targetUserId));
    });
    const doc = db._store.family_billing.find((d) => d.id === AB);
    assert.strictEqual(doc.trialNotices.soon, NOW);
  });

  it('pushes nothing on a second run the same day', async () => {
    const db = fakeDb({family_billing: [Object.assign({id: AB}, billingDoc(2 * DAY))]});
    const deps = {liveFamily: liveFamilyWith({[ALICE]: 'ta', [BOB]: 'tb'})};
    await notices.sweepTrialNoticesImpl(db, NOW, deps);
    const out = await notices.sweepTrialNoticesImpl(db, NOW + HOUR, deps);

    assert.deepStrictEqual(out, {soon: 0, today: 0, skipped: 0, failed: 0});
    assert.strictEqual(queued(db).length, 2);
  });

  it('pushes the last-day notice once the last day comes', async () => {
    const db = fakeDb({family_billing: [Object.assign({id: AB}, billingDoc(2.5 * DAY))]});
    const deps = {liveFamily: liveFamilyWith({[ALICE]: 'ta', [BOB]: 'tb'})};
    await notices.sweepTrialNoticesImpl(db, NOW, deps);
    const out = await notices.sweepTrialNoticesImpl(db, NOW + 2 * DAY, deps);

    assert.deepStrictEqual(out, {soon: 0, today: 1, skipped: 0, failed: 0});
    assert.deepStrictEqual(queued(db).filter((d) => d.data.type === notices.PUSH_TODAY)
        .map((d) => d.targetUserId).sort(), [ALICE, BOB]);
    const doc = db._store.family_billing.find((d) => d.id === AB);
    assert.strictEqual(doc.trialNotices.today, NOW + 2 * DAY);
    assert.strictEqual(doc.trialNotices.soon, NOW);
  });

  it('records the notice but pushes nothing to a parent without a push token', async () => {
    const db = fakeDb({family_billing: [Object.assign({id: AB}, billingDoc(2 * DAY))]});
    await notices.sweepTrialNoticesImpl(db, NOW, {liveFamily: liveFamilyWith({[ALICE]: 'ta'})});

    assert.deepStrictEqual(queued(db).map((d) => d.targetUserId), [ALICE]);
    assert.strictEqual(db._store.family_billing.find((d) => d.id === AB).trialNotices.soon, NOW);
  });

  it('pushes nothing to a family that has ended, and records nothing', async () => {
    const db = fakeDb({family_billing: [Object.assign({id: AB}, billingDoc(2 * DAY))]});
    const out = await notices.sweepTrialNoticesImpl(db, NOW,
        {liveFamily: liveFamilyWith({[ALICE]: 'ta', [BOB]: 'tb'}, false)});

    assert.deepStrictEqual(out, {soon: 0, today: 0, skipped: 1, failed: 0});
    assert.strictEqual(queued(db).length, 0);
    assert.strictEqual(db._store.family_billing.find((d) => d.id === AB).trialNotices, undefined);
  });

  it('keeps sweeping when one family fails', async () => {
    const CD = ['carol', 'dave'].join('__');
    const db = fakeDb({family_billing: [
      Object.assign({id: CD}, billingDoc(2 * DAY, {members: ['carol', 'dave']})),
      Object.assign({id: AB}, billingDoc(2 * DAY)),
    ]});
    const live = liveFamilyWith({[ALICE]: 'ta', [BOB]: 'tb'});
    const out = await notices.sweepTrialNoticesImpl(db, NOW, {
      liveFamily: async (d, familyId, uid) => {
        if (familyId === CD) throw new Error('transient');
        return live(d, familyId, uid);
      },
    });

    assert.deepStrictEqual(out, {soon: 1, today: 0, skipped: 0, failed: 1});
    assert.strictEqual(queued(db).length, 2);
  });

  it('pushes nothing to a comped family in the window', async () => {
    const db = fakeDb({family_billing: [Object.assign({id: AB}, billingDoc(2 * DAY, {comped: true}))]});
    const out = await notices.sweepTrialNoticesImpl(db, NOW,
        {liveFamily: liveFamilyWith({[ALICE]: 'ta', [BOB]: 'tb'})});

    assert.deepStrictEqual(out, {soon: 0, today: 0, skipped: 0, failed: 0});
    assert.strictEqual(queued(db).length, 0);
  });

  it('leaves out a family whose trial ends later than three days from now', async () => {
    const db = fakeDb({family_billing: [Object.assign({id: AB}, billingDoc(5 * DAY))]});
    const out = await notices.sweepTrialNoticesImpl(db, NOW,
        {liveFamily: liveFamilyWith({[ALICE]: 'ta', [BOB]: 'tb'})});

    assert.deepStrictEqual(out, {soon: 0, today: 0, skipped: 0, failed: 0});
    assert.strictEqual(queued(db).length, 0);
  });
});

describe('trial notices: the schedule', () => {
  let myFunctions;
  const savedFlag = process.env.BILLING_ENABLED;

  before(() => {
    myFunctions = require('../index');
  });

  afterEach(() => {
    if (savedFlag === undefined) delete process.env.BILLING_ENABLED;
    else process.env.BILLING_ENABLED = savedFlag;
  });

  it('is exported, and the emulator-only sweep is not on a deploy', () => {
    assert.ok(myFunctions.sweepTrialNotices, 'the scheduled sweep is exported');
    assert.strictEqual(myFunctions.sweepTrialNoticesOnEmulator, undefined);
  });

  it('queues nothing while billing is off', async () => {
    delete process.env.BILLING_ENABLED;
    const db = fakeDb({family_billing: [Object.assign({id: AB}, billingDoc(2 * DAY))]});
    const out = await myFunctions.runTrialNoticesImpl(db, NOW,
        {liveFamily: liveFamilyWith({[ALICE]: 'ta', [BOB]: 'tb'})});

    assert.strictEqual(out, null);
    assert.strictEqual(queued(db).length, 0);
  });
});
