/**
 * The terms of service accepted: `users/{uid}.termsAccepted` is `{version, acceptedAt}` on the
 * parent's own profile, written by the acceptance screen (`TermsAcceptance`). The rule keeps it to
 * that shape, lets only the owner write it, and never refuses an ordinary profile save because of
 * an acceptance already stored.
 */

const {
  CURRENT_RULES, testEnv, seed, assertSucceeds, assertFails,
} = require('../harness');

const firebase = require('firebase/compat/app').default;
require('firebase/compat/firestore');

const PROJECT = 'demo-coplanly-terms-accepted';
const ALICE = 'alice-uid';
const BOB = 'bob-uid';
const ACCEPTED_AT = 1790000000000;

/**
 * @return {!Object} The compat server-timestamp sentinel.
 */
function serverTimestamp() {
  return firebase.firestore.FieldValue.serverTimestamp();
}

/**
 * Merges [patch] into Alice's profile as [uid].
 *
 * @param {!Object} env Rules test environment.
 * @param {!Object} patch Keys to merge.
 * @param {string=} uid Who writes; Alice by default.
 * @return {!Promise} The pending write.
 */
function mergeProfile(env, patch, uid) {
  return env.authenticatedContext(uid || ALICE).firestore()
      .doc(`users/${ALICE}`).set(patch, {merge: true});
}

describe('users profile: the terms accepted', () => {
  let env;

  before(async () => {
    env = await testEnv(PROJECT, CURRENT_RULES);
  });

  beforeEach(async () => {
    await env.clearFirestore();
    await seed(env, {
      [`users/${ALICE}`]: {name: 'Alice Novak', partnerId: BOB, partnerIds: [BOB]},
      [`users/${BOB}`]: {name: 'Bob Novak', partnerId: ALICE, partnerIds: [ALICE]},
    });
  });

  it('lets the owner record the acceptance with the server\'s timestamp', async () => {
    await assertSucceeds(mergeProfile(env, {termsAccepted: {version: 1, acceptedAt: serverTimestamp()}}));
  });

  it('lets the owner record it with epoch millis, and a later version', async () => {
    await assertSucceeds(mergeProfile(env, {termsAccepted: {version: 2, acceptedAt: ACCEPTED_AT}}));
  });

  it('still allows an ordinary profile save after a server-timestamped acceptance', async () => {
    await mergeProfile(env, {termsAccepted: {version: 1, acceptedAt: serverTimestamp()}});
    await assertSucceeds(mergeProfile(env, {name: 'Alice N.'}));
  });

  it('refuses an acceptance of another shape', async () => {
    await assertFails(mergeProfile(env, {termsAccepted: {version: 1, acceptedAt: ACCEPTED_AT, all: true}}));
    await assertFails(mergeProfile(env, {termsAccepted: {version: 1}}));
    await assertFails(mergeProfile(env, {termsAccepted: {version: 0, acceptedAt: ACCEPTED_AT}}));
    await assertFails(mergeProfile(env, {
      termsAccepted: {version: 1, acceptedAt: firebase.firestore.Timestamp.fromMillis(ACCEPTED_AT)},
    }));
    await assertFails(mergeProfile(env, {termsAccepted: true}));
  });

  it('refuses the co-parent writing it', async () => {
    await assertFails(mergeProfile(env, {termsAccepted: {version: 1, acceptedAt: ACCEPTED_AT}}, BOB));
  });
});
