'use strict';

/**
 * The bound on wrong invitation codes (`redeem-guard.js`): every redeem callable counts a miss
 * per account on the server, and refuses an account that missed too often before reading any
 * invitation.
 */

const assert = require('assert');
const guard = require('../redeem-guard');

/** Stands in for `functions.https.HttpsError`. */
class FakeHttpsError extends Error {
  /**
   * @param {string} code The error code.
   * @param {string} message The message.
   * @param {Object=} details The details.
   */
  constructor(code, message, details) {
    super(message);
    this.code = code;
    this.details = details;
  }
}
const https = {HttpsError: FakeHttpsError};

/**
 * A Firestore holding `redeem_attempts` only, with transactions.
 *
 * @return {!Object} The fake.
 */
function fakeDb() {
  const store = {};
  const ref = (id) => ({
    async get() {
      return {exists: id in store, data: () => store[id]};
    },
    async set(data) {
      store[id] = Object.assign({}, data);
    },
  });
  return {
    _store: store,
    collection(name) {
      assert.strictEqual(name, guard.REDEEM_ATTEMPTS_COLLECTION);
      return {doc: ref};
    },
    // Serialised, as Firestore's transactions are for one document: each runs alone, reads
    // what the one before it committed, and commits its writes before the next starts.
    _lock: Promise.resolve(),
    runTransaction(fn) {
      const run = this._lock.then(async () => {
        const writes = [];
        const out = await fn({get: (r) => r.get(), set: (r, data) => writes.push([r, data])});
        for (const [r, data] of writes) await r.set(data);
        return out;
      });
      this._lock = run.catch(() => {});
      return run;
    },
  };
}

const NOW = 1800000000000;
const miss = () => Promise.reject(new FakeHttpsError('not-found', 'Invitation not found', {reason: 'not-found'}));

describe('redeem-guard: wrong invitation codes are counted per account', () => {
  it('passes a redeem through and counts nothing when it succeeds', async () => {
    const db = fakeDb();
    const out = await guard.guardRedeem(db, 'alice', async () => ({ok: true}), https, NOW);
    assert.deepStrictEqual(out, {ok: true});
    assert.deepStrictEqual(db._store.alice, {windowStartMillis: NOW, failures: 0, pending: 0});
  });

  it('counts a miss and rethrows the redeem\'s own error', async () => {
    const db = fakeDb();
    await assert.rejects(guard.guardRedeem(db, 'alice', miss, https, NOW), (e) => e.code === 'not-found');
    assert.deepStrictEqual(db._store.alice, {windowStartMillis: NOW, failures: 1, pending: 0});
  });

  it('does not count a code that exists but is refused for another reason', async () => {
    const db = fakeDb();
    const expired = () => Promise.reject(
        new FakeHttpsError('failed-precondition', 'Expired', {reason: 'invitation-expired'}));
    const wrongKind = () => Promise.reject(
        new FakeHttpsError('failed-precondition', 'Guest code', {reason: 'guest-invitation'}));
    await assert.rejects(guard.guardRedeem(db, 'alice', expired, https, NOW));
    await assert.rejects(guard.guardRedeem(db, 'alice', wrongKind, https, NOW));
    assert.deepStrictEqual(db._store.alice, {windowStartMillis: NOW, failures: 0, pending: 0});
  });

  it('refuses the account once it reached the limit, without running the redeem', async () => {
    const db = fakeDb();
    for (let i = 0; i < guard.REDEEM_FAILURE_LIMIT; i++) {
      await assert.rejects(guard.guardRedeem(db, 'alice', miss, https, NOW + i));
    }
    let ran = false;
    await assert.rejects(
        guard.guardRedeem(db, 'alice', async () => {
          ran = true;
        }, https, NOW + 100),
        (e) => e.code === 'resource-exhausted' && e.details.reason === guard.TOO_MANY_ATTEMPTS);
    assert.strictEqual(ran, false);
  });

  it('keeps one account\'s misses from refusing another', async () => {
    const db = fakeDb();
    for (let i = 0; i < guard.REDEEM_FAILURE_LIMIT; i++) {
      await assert.rejects(guard.guardRedeem(db, 'mallory', miss, https, NOW));
    }
    const out = await guard.guardRedeem(db, 'alice', async () => 'linked', https, NOW);
    assert.strictEqual(out, 'linked');
  });

  it('opens a new window once the old one has passed', async () => {
    const db = fakeDb();
    for (let i = 0; i < guard.REDEEM_FAILURE_LIMIT; i++) {
      await assert.rejects(guard.guardRedeem(db, 'alice', miss, https, NOW));
    }
    const later = NOW + guard.REDEEM_FAILURE_WINDOW_MS;
    assert.strictEqual(await guard.guardRedeem(db, 'alice', async () => 'linked', https, later), 'linked');
    await assert.rejects(guard.guardRedeem(db, 'alice', miss, https, later));
    assert.deepStrictEqual(db._store.alice, {windowStartMillis: later, failures: 1, pending: 0});
  });

  it('reads a stored window from the future or of the wrong shape as none', () => {
    assert.deepStrictEqual(guard.liveWindow({windowStartMillis: NOW + 1, failures: 99, pending: 3}, NOW),
        {windowStartMillis: NOW, failures: 0, pending: 0});
    assert.deepStrictEqual(guard.liveWindow({windowStartMillis: 'x', failures: 'y', pending: 'z'}, NOW),
        {windowStartMillis: NOW, failures: 0, pending: 0});
    assert.deepStrictEqual(guard.liveWindow(null, NOW), {windowStartMillis: NOW, failures: 0, pending: 0});
  });

  it('lets no more than the limit run at once, however many calls arrive together', async () => {
    // Security audit, December 2026: the guard used to read the count, run the redeem and count
    // a miss afterwards, so a burst fired at once all read "under the limit".
    const db = fakeDb();
    let ran = 0;
    const slowMiss = async () => {
      ran++;
      await new Promise((resolve) => setTimeout(resolve, 5));
      throw new FakeHttpsError('not-found', 'Invitation not found', {reason: 'not-found'});
    };
    const burst = 3 * guard.REDEEM_FAILURE_LIMIT;
    const results = await Promise.allSettled(
        Array.from({length: burst}, () => guard.guardRedeem(db, 'mallory', slowMiss, https, NOW)));
    assert.strictEqual(ran, guard.REDEEM_FAILURE_LIMIT);
    const refused = results.filter((r) => r.status === 'rejected' && r.reason.code === 'resource-exhausted');
    assert.strictEqual(refused.length, burst - guard.REDEEM_FAILURE_LIMIT);
    assert.deepStrictEqual(db._store.mallory,
        {windowStartMillis: NOW, failures: guard.REDEEM_FAILURE_LIMIT, pending: 0});
  });

  it('refuses the redeem, without running it, when the attempt cannot be counted', async () => {
    const db = fakeDb();
    db.runTransaction = async () => {
      throw new Error('aborted');
    };
    let ran = false;
    const quiet = console.error;
    console.error = () => {};
    try {
      await assert.rejects(
          guard.guardRedeem(db, 'alice', async () => {
            ran = true;
          }, https, NOW),
          (e) => e.code === 'unavailable');
    } finally {
      console.error = quiet;
    }
    assert.strictEqual(ran, false);
  });

  it('still answers with the redeem\'s error when settling fails, and keeps the attempt counted', async () => {
    const db = fakeDb();
    const real = db.runTransaction.bind(db);
    let calls = 0;
    db.runTransaction = (fn) => {
      calls++;
      if (calls === 1) return real(fn);
      return Promise.reject(new Error('aborted'));
    };
    const quiet = console.error;
    console.error = () => {};
    try {
      await assert.rejects(guard.guardRedeem(db, 'alice', miss, https, NOW), (e) => e.code === 'not-found');
    } finally {
      console.error = quiet;
    }
    assert.deepStrictEqual(db._store.alice, {windowStartMillis: NOW, failures: 0, pending: 1});
  });
});
