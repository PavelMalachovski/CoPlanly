/**
 * The family subscription's documents (docs/superpowers/specs/2026-12-03-family-subscription-design.md).
 *
 * `family_billing/{familyId}` says whether a family may create and change; Cloud Functions alone
 * write it, and each of its two members may read it by id. `billing_purchases` (a parent's store
 * purchases, tokens included) and `billing_comps` (the comp list, keyed by e-mail address) are
 * closed to every client in both directions, the purchaser included: a readable purchase leaks its
 * token, a writable comp list makes a family free.
 */

const {
  CURRENT_RULES, testEnv, seed, assertFails, assertSucceeds,
} = require('../harness');

const PROJECT = 'demo-coplanly-family-billing';
const ALICE = 'uid-alice';
const BOB = 'uid-bob';
const CAROL = 'uid-carol';
const STRANGER = 'uid-stranger';
const FAMILY = [ALICE, BOB].sort().join('__');
const BILLING = `family_billing/${FAMILY}`;
const PURCHASE = 'billing_purchases/' + 'b'.repeat(64);
const COMP = 'billing_comps/tester@example.com';

const RECORD = {
  members: [ALICE, BOB].sort(),
  memberHashes: ['x', 'y'],
  trialStartedAt: 1,
  trialEndsAt: 2,
  comped: false,
  subscription: null,
  otherActiveSubscriptions: 0,
};

describe('family_billing, billing_purchases and billing_comps', () => {
  let env;

  before(async () => { env = await testEnv(PROJECT, CURRENT_RULES); });
  beforeEach(async () => {
    await env.clearFirestore();
    await seed(env, {
      [BILLING]: RECORD,
      [PURCHASE]: {purchaserUid: ALICE, purchaseToken: 'secret-token', state: 'active'},
      [COMP]: {addedAt: 1},
      [`users/${ALICE}`]: {id: ALICE, partnerIds: [BOB, CAROL]},
      [`users/${CAROL}`]: {id: CAROL, partnerIds: [ALICE]},
    });
  });

  const as = (uid) => env.authenticatedContext(uid).firestore();

  it('a member reads the family\'s billing document', async () => {
    await assertSucceeds(as(ALICE).doc(BILLING).get());
    await assertSucceeds(as(BOB).doc(BILLING).get());
  });

  it('a stranger, another family\'s co-parent and a signed-out reader cannot', async () => {
    await assertFails(as(STRANGER).doc(BILLING).get());
    await assertFails(as(CAROL).doc(BILLING).get());
    await assertFails(env.unauthenticatedContext().firestore().doc(BILLING).get());
  });

  it('nobody lists family_billing, even filtered to themselves', async () => {
    await assertFails(as(ALICE).collection('family_billing')
        .where('members', 'array-contains', ALICE).get());
  });

  it('no client creates, updates or deletes a billing document', async () => {
    await assertFails(as(ALICE).doc(`family_billing/${[ALICE, CAROL].sort().join('__')}`).set(RECORD));
    await assertFails(as(ALICE).doc(BILLING).update({comped: true}));
    await assertFails(as(ALICE).doc(BILLING).set(Object.assign({}, RECORD, {trialEndsAt: 9e15})));
    await assertFails(as(ALICE).doc(BILLING).delete());
  });

  it('billing_purchases refuse every client, the purchaser included', async () => {
    await assertFails(as(ALICE).doc(PURCHASE).get());
    await assertFails(as(BOB).doc(PURCHASE).get());
    await assertFails(as(ALICE).collection('billing_purchases').where('purchaserUid', '==', ALICE).get());
    await assertFails(as(ALICE).doc('billing_purchases/' + 'c'.repeat(64))
        .set({purchaserUid: ALICE, state: 'active'}));
    await assertFails(as(ALICE).doc(PURCHASE).update({state: 'active'}));
    await assertFails(as(ALICE).doc(PURCHASE).delete());
  });

  it('billing_comps refuse every client', async () => {
    await assertFails(as(ALICE).doc(COMP).get());
    await assertFails(as(ALICE).collection('billing_comps').get());
    await assertFails(as(ALICE).doc('billing_comps/alice@example.com').set({addedAt: 1}));
    await assertFails(as(ALICE).doc(COMP).delete());
  });
});
