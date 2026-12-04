'use strict';

/**
 * The two pushes before a family's free period ends (design
 * `docs/superpowers/specs/2026-12-04-trial-ending-notifications-design.md`; CLAUDE.md item 52):
 * three days before, and on the last day, each to both parents, each once.
 *
 * Server-only push types (CLAUDE.md item 15): no client may queue them, and the phones word them
 * through `:push-wording`. Sent only to a live family still in its trial (not comped, not
 * subscribed); a stage is recorded in `family_billing/{familyId}.trialNotices` once it is sent, so
 * a second run the same day, or a retry, sends nothing.
 */

const {Timestamp, FieldValue} = require('firebase-admin/firestore');
const billing = require('./billing');

const HOUR_MILLIS = 60 * 60 * 1000;
const DAY_MILLIS = 24 * HOUR_MILLIS;

/** How long before the end the three-day notice may go. */
const SOON_WINDOW_MILLIS = 3 * DAY_MILLIS;

/** How long before the end the last-day notice may go. */
const TODAY_WINDOW_MILLIS = DAY_MILLIS;

/** The three-day notice's push type. */
const PUSH_SOON = 'trial_ending_soon';

/** The last-day notice's push type. */
const PUSH_TODAY = 'trial_ends_today';

/**
 * Which notice a family's billing document is due, if any.
 *
 * - only while `billing.evaluate` says `trial` (so never comped, subscribed, ended or locked);
 * - `today` while at most a day is left, unless it was sent;
 * - `soon` while more than a day and at most three are left, unless it was sent;
 * - a family first seen inside the last day gets `today` alone.
 *
 * @param {?Object} doc The `family_billing` document's data.
 * @param {number} nowMillis The clock.
 * @return {?string} `'soon'`, `'today'` or null.
 */
function trialNoticeDue(doc, nowMillis) {
  if (!doc || typeof doc !== 'object') return null;
  const endsAt = billing.millisOf(doc.trialEndsAt);
  if (endsAt === null) return null;
  const sub = doc.subscription && typeof doc.subscription === 'object' ? {
    state: doc.subscription.state,
    expiresAtMillis: billing.millisOf(doc.subscription.expiresAt),
  } : null;
  const state = billing.evaluate({
    trialEndsAtMillis: endsAt,
    comped: doc.comped === true,
    subscription: sub,
  }, true, nowMillis);
  if (state !== 'trial') return null;

  const left = endsAt - nowMillis;
  const sent = doc.trialNotices && typeof doc.trialNotices === 'object' ? doc.trialNotices : {};
  if (left <= TODAY_WINDOW_MILLIS) return sent.today ? null : 'today';
  if (left <= SOON_WINDOW_MILLIS) return sent.soon ? null : 'soon';
  return null;
}

/**
 * Sends every notice that is due: the billing documents whose trial ends within three days, each
 * checked again inside its own transaction, so a run that overlaps another sends nothing twice.
 *
 * A parent with no push token gets nothing (`sendNotification` would skip it), but the stage is
 * still recorded: the Home banner says the same to a parent who opens the app. A family that is no
 * longer live (an unpair inside the window) gets nothing and keeps no record.
 *
 * @param {!Object} db Firestore.
 * @param {number} nowMillis The clock.
 * @param {!Object} deps `{liveFamily(db, familyId, uid)}`, which answers the two members and their
 *     profiles for a live family, else null.
 * A family whose check or transaction fails is counted and logged, and the sweep goes on: one
 * transient error must not cost every later family its only last-day notice.
 *
 * @return {!Promise<{soon: number, today: number, skipped: number, failed: number}>} Families told,
 *     by stage; families skipped as not live; families whose step failed.
 */
async function sweepTrialNoticesImpl(db, nowMillis, deps) {
  const out = {soon: 0, today: 0, skipped: 0, failed: 0};
  const found = await db.collection('family_billing')
      .where('trialEndsAt', '>', Timestamp.fromMillis(nowMillis))
      .where('trialEndsAt', '<=', Timestamp.fromMillis(nowMillis + SOON_WINDOW_MILLIS))
      .get();

  for (const snap of found.docs) {
    try {
      const outcome = await noticeFamily(db, snap, nowMillis, deps);
      if (outcome) out[outcome]++;
    } catch (e) {
      out.failed++;
      console.error(`sweepTrialNotices: ${snap.id} failed: ${e && e.message}`);
    }
  }
  return out;
}

/**
 * One family's step of [sweepTrialNoticesImpl].
 *
 * @param {!Object} db Firestore.
 * @param {!Object} snap The family's billing document, as the query read it.
 * @param {number} nowMillis The clock.
 * @param {!Object} deps `{liveFamily}`.
 * @return {!Promise<?string>} `'soon'` or `'today'` when told, `'skipped'` when not live, else null.
 */
async function noticeFamily(db, snap, nowMillis, deps) {
  const data = snap.data() || {};
  if (!trialNoticeDue(data, nowMillis)) return null;
  const members = Array.isArray(data.members) ? data.members : [];
  if (members.length !== 2) return null;
  const family = await deps.liveFamily(db, snap.id, members[0]);
  if (!family) return 'skipped';

  const ref = db.collection('family_billing').doc(snap.id);
  return db.runTransaction(async (tx) => {
    const fresh = await tx.get(ref);
    const freshData = fresh.exists ? fresh.data() : null;
    const due = freshData ? trialNoticeDue(freshData, nowMillis) : null;
    if (!due) return null;
    const type = due === 'today' ? PUSH_TODAY : PUSH_SOON;
    // The end as an instant (epoch millis as text, like a request's `answerBy`): the phone says it
    // on its reader's own clock, which the server does not know.
    const endsAt = String(billing.millisOf(freshData.trialEndsAt));
    for (const uid of family.members) {
      const token = (family.profiles[uid] || {}).fcmToken;
      if (typeof token !== 'string' || !token) continue;
      tx.set(db.collection('notification_queue').doc(`srv_${type}_${snap.id}_${uid}`), {
        targetUserId: uid,
        data: {type, familyId: snap.id, endsAt},
        status: 'pending',
        createdAt: FieldValue.serverTimestamp(),
      });
    }
    tx.update(ref, {[`trialNotices.${due}`]: nowMillis});
    return due;
  });
}

module.exports = {
  PUSH_SOON,
  PUSH_TODAY,
  trialNoticeDue,
  sweepTrialNoticesImpl,
};
