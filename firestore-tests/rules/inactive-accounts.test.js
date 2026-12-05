/**
 * LEGAL-REVIEW L-16 — inactive accounts. `inactive_notices/{uid}` records when the daily sweep
 * warned an idle account and when it will delete it; `mail/{id}` is the e-mail extension's queue.
 * Both are the server's alone: a client who could write a notice could make the sweep delete
 * somebody's account, and one who could write mail could send it from the project's address.
 */

const {
  CURRENT_RULES, testEnv, seed, assertSucceeds, assertFails,
} = require('../harness');

const PROJECT = 'demo-coplanly-inactive-accounts';
const ALICE = 'alice-uid';
const BOB = 'bob-uid';
const NOTICE = {warnedAtMillis: 1790000000000, deleteAfterMillis: 1795184000000, lastActiveMillis: 1};

describe('inactive_notices and mail are the server\'s alone', () => {
  let env;

  before(async () => {
    env = await testEnv(PROJECT, CURRENT_RULES);
  });

  beforeEach(async () => {
    await env.clearFirestore();
    await seed(env, {
      [`users/${ALICE}`]: {name: 'Alice', partnerId: BOB, partnerIds: [BOB]},
      [`users/${BOB}`]: {name: 'Bob', partnerId: ALICE, partnerIds: [ALICE]},
      [`inactive_notices/${ALICE}`]: NOTICE,
      ['mail/inactive_alice']: {to: 'alice@example.test', message: {subject: 's', text: 't'}},
    });
  });

  const as = (uid) => env.authenticatedContext(uid).firestore();

  it('the rules suite can see the seeded documents (so the refusals below mean something)', async () => {
    await env.withSecurityRulesDisabled(async (ctx) => {
      await assertSucceeds(ctx.firestore().doc(`inactive_notices/${ALICE}`).get());
      await assertSucceeds(ctx.firestore().doc('mail/inactive_alice').get());
    });
  });

  it('refuses the owner reading, changing or deleting their notice', async () => {
    await assertFails(as(ALICE).doc(`inactive_notices/${ALICE}`).get());
    await assertFails(as(ALICE).doc(`inactive_notices/${ALICE}`).update({deleteAfterMillis: 0}));
    await assertFails(as(ALICE).doc(`inactive_notices/${ALICE}`).delete());
  });

  it('refuses a co-parent writing a notice that would delete the other\'s account', async () => {
    await assertFails(as(BOB).doc(`inactive_notices/${ALICE}`).set(Object.assign({}, NOTICE, {warnedAtMillis: 1})));
    await assertFails(as(BOB).doc(`inactive_notices/${BOB}`).set(NOTICE));
  });

  it('refuses every client the mail queue, both ways', async () => {
    await assertFails(as(ALICE).doc('mail/inactive_alice').get());
    await assertFails(as(BOB).collection('mail').get());
    await assertFails(as(BOB).doc('mail/forged').set({to: 'x@example.test', message: {subject: 'Hi', text: 'Hi'}}));
    await assertFails(env.unauthenticatedContext().firestore().doc('mail/forged').set({to: 'x@example.test'}));
  });
});
