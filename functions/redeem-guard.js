'use strict';

/**
 * The bound on how many wrong invitation codes one account may try.
 *
 * An invitation code is six characters of a 31-character alphabet — about 8.9×10⁸ values — and
 * a bearer credential: a co-parent code makes whoever redeems it a parent of the family at once,
 * with the children's records, medical profiles, chat and money, and a guest code opens one
 * child's record. Before this, the four redeem callables (`acceptPairingInvitation`,
 * `acceptGuestInvitation`, `acceptCalendarFriendInvitation`, `acceptProfessionalInvitation`)
 * had no limit at all, and the preview's was in memory, per instance: a signed-in account could
 * loop guesses for the price of an invocation and a read each.
 *
 * So every miss is counted on the server, per account, in `redeem_attempts/{uid}` — closed to
 * every client (no `match` in `firestore.rules`, so Firestore's default denies), one window and
 * one count, deleted with the account. A caller over the limit is refused before any invitation
 * is read, with `resource-exhausted` and the reason `too-many-attempts`, by all five callables:
 * a code found through one of them redeems through another, so one counter serves all.
 *
 * Only a miss counts — an unknown code (`not-found`). A code that exists but is refused for
 * another reason (expired, wrong kind, already paired) was a hit, and refusing a parent who
 * retries a real code would punish the wrong person. A parent who mistypes their co-parent's
 * code a few times is far inside the limit; a sweep is not: at ten misses an hour, finding one
 * of a hundred live codes takes about a thousand account-years.
 *
 * What this does not stop is a sweep spread over many accounts. That is App Check's job (a
 * console step, `docs/SECURITY-AUDIT-2026-10.md`), and a longer code's for the link and QR paths.
 */

/** The server-only collection holding each account's count of wrong codes. */
const REDEEM_ATTEMPTS_COLLECTION = 'redeem_attempts';

/** Wrong codes one account may try per window. */
const REDEEM_FAILURE_LIMIT = 10;

/** The window the limit counts over. */
const REDEEM_FAILURE_WINDOW_MS = 60 * 60 * 1000;

/** The `reason` of the refusal, which the app may map to its own words. */
const TOO_MANY_ATTEMPTS = 'too-many-attempts';

/**
 * The count that applies at [nowMillis]: the stored one while its window is open, else none.
 *
 * `pending` counts the redeems running now, each of which may still miss (security audit,
 * December 2026). It is reserved before the redeem and settled after it, so it ends with its
 * window like `failures` does: a reservation a crashed instance never settled costs one slot
 * until then, never longer.
 *
 * @param {?Object} stored `redeem_attempts/{uid}`'s data, or null.
 * @param {number} nowMillis The server's clock.
 * @return {{windowStartMillis: number, failures: number, pending: number}} The live window.
 */
function liveWindow(stored, nowMillis) {
  const start = stored && Number.isFinite(stored.windowStartMillis) ? stored.windowStartMillis : 0;
  const failures = stored && Number.isInteger(stored.failures) ? stored.failures : 0;
  const pending = stored && Number.isInteger(stored.pending) && stored.pending > 0 ? stored.pending : 0;
  if (start <= 0 || start > nowMillis || nowMillis - start >= REDEEM_FAILURE_WINDOW_MS) {
    return {windowStartMillis: nowMillis, failures: 0, pending: 0};
  }
  return {windowStartMillis: start, failures, pending};
}

/**
 * Whether [error] says the code named no invitation — a guess that missed.
 *
 * @param {*} error What the redeem threw.
 * @return {boolean} True for a `not-found` refusal.
 */
function isMiss(error) {
  if (!error) return false;
  const reason = error.details && error.details.reason;
  return error.code === 'not-found' && (reason === undefined || reason === 'not-found');
}

/**
 * Runs one redeem for [uid] under the limit: refuses it when the account already missed too
 * often, and counts it when it misses.
 *
 * **The check and the count are one step** (security audit, December 2026). The guard used to
 * read the count, run the redeem and count a miss afterwards, so a burst of calls fired at once
 * all read "under the limit" before any miss was written — and the counting transactions,
 * contending on one document, could fail and be swallowed. Now a transaction reserves the
 * attempt first: it is refused while the misses so far *plus the redeems still running* reach
 * the limit, so no more than the limit can be in flight. Afterwards the reservation is settled
 * — into a miss, or released. Failing to reserve refuses the redeem; failing to settle leaves
 * the reservation standing as a miss until the window ends. Both fail closed.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance (admin).
 * @param {string} uid The signed-in caller.
 * @param {function(): Promise<*>} redeem The callable's body.
 * @param {{HttpsError: Function}} https `functions.https`, for the refusal.
 * @param {number=} nowMillis The server's clock; injectable for tests.
 * @return {Promise<*>} What [redeem] returned.
 */
async function guardRedeem(db, uid, redeem, https, nowMillis = Date.now()) {
  const ref = db.collection(REDEEM_ATTEMPTS_COLLECTION).doc(uid);
  let admitted;
  try {
    admitted = await db.runTransaction(async (tx) => {
      const current = await tx.get(ref);
      const live = liveWindow(current.exists ? current.data() : null, nowMillis);
      if (live.failures + live.pending >= REDEEM_FAILURE_LIMIT) return false;
      tx.set(ref, {windowStartMillis: live.windowStartMillis, failures: live.failures, pending: live.pending + 1});
      return true;
    });
  } catch (reserveError) {
    // Fail closed: an attempt that could not be counted is not made.
    console.error('redeem-guard: could not reserve an attempt', {uid, error: String(reserveError)});
    throw new https.HttpsError('unavailable', 'Please try again in a moment', {reason: 'busy'});
  }
  if (!admitted) {
    throw new https.HttpsError(
        'resource-exhausted', 'Too many wrong codes; try again later', {reason: TOO_MANY_ATTEMPTS});
  }
  let missed = false;
  try {
    return await redeem();
  } catch (error) {
    missed = isMiss(error);
    throw error;
  } finally {
    await settle(db, ref, uid, missed, nowMillis);
  }
}

/**
 * Turns one reservation into a miss, or releases it. The window is re-read inside the
 * transaction; a window that ended meanwhile holds no reservation to release, and a miss is then
 * counted in the new one.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance (admin).
 * @param {FirebaseFirestore.DocumentReference} ref `redeem_attempts/{uid}`.
 * @param {string} uid The caller, for the log line.
 * @param {boolean} missed Whether the redeem missed.
 * @param {number} nowMillis The clock the reservation was made at.
 * @return {Promise<void>} Never rejects: the caller is owed the redeem's own answer.
 */
async function settle(db, ref, uid, missed, nowMillis) {
  try {
    await db.runTransaction(async (tx) => {
      const current = await tx.get(ref);
      const live = liveWindow(current.exists ? current.data() : null, nowMillis);
      tx.set(ref, {
        windowStartMillis: live.windowStartMillis,
        failures: live.failures + (missed ? 1 : 0),
        pending: Math.max(0, live.pending - 1),
      });
    });
  } catch (countError) {
    // The reservation stands, so the attempt still counts against the window: fail closed.
    console.error('redeem-guard: could not settle an attempt', {uid, missed, error: String(countError)});
  }
}

module.exports = {
  REDEEM_ATTEMPTS_COLLECTION,
  REDEEM_FAILURE_LIMIT,
  REDEEM_FAILURE_WINDOW_MS,
  TOO_MANY_ATTEMPTS,
  guardRedeem,
  isMiss,
  liveWindow,
};
