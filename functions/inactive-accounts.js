'use strict';

/**
 * Accounts nobody has used for two years are warned, then deleted (GDPR Art. 5(1)(e), storage
 * limitation; LEGAL-REVIEW L-16, owner decision of 5 December 2026).
 *
 * - **Inactive** means no sign-in and no token refresh for [INACTIVE_AFTER_MILLIS] (24 months),
 *   read from Firebase Authentication's own metadata. The app writes nothing for it, and an older
 *   build counts the same as this one: every launch refreshes the ID token.
 * - **Warned** once: a push (`account_inactive_warning`) and an e-mail to the account address,
 *   written to the `mail` collection in the shape Firebase's "Trigger Email from Firestore"
 *   extension sends. The warning is recorded in `inactive_notices/{uid}`, which is closed to every
 *   client.
 * - **Deleted** [GRACE_MILLIS] (60 days) after the warning, through the same path as "Delete
 *   account" (`deleteAccountDataImpl`, then the Auth user): the co-parent keeps the shared chat for
 *   30 days with a notice, and their own records stay.
 * - **Cancelled** the moment the account is used again: any sign-in or refresh after the warning.
 *
 * Three things keep a bug from deleting active people:
 * - an account whose metadata cannot be read is never warned or deleted;
 * - a deletion re-reads the Auth user first;
 * - at most [MAX_DELETIONS_PER_RUN] accounts go per run.
 *
 * The sweep does nothing until `INACTIVE_ACCOUNTS_ENABLED=true` is set in `functions/.env`; the
 * owner turns it on once the e-mail extension is installed (`functions/README.md`).
 */

const {FieldValue} = require('firebase-admin/firestore');

const DAY_MILLIS = 24 * 60 * 60 * 1000;

/** No sign-in and no token refresh for this long makes an account inactive: 24 months. */
const INACTIVE_AFTER_MILLIS = 730 * DAY_MILLIS;

/** How long after the warning the account is deleted, unless it is used. */
const GRACE_MILLIS = 60 * DAY_MILLIS;

/** A bound on one run's deletions, so a misread clock or metadata cannot sweep everyone. */
const MAX_DELETIONS_PER_RUN = 50;

/** Where a warning is recorded. Closed to every client (`firestore.rules`). */
const NOTICES_COLLECTION = 'inactive_notices';

/** The collection the "Trigger Email from Firestore" extension reads. */
const MAIL_COLLECTION = 'mail';

/** The warning's push type: server-only (CLAUDE.md item 15). */
const PUSH_TYPE = 'account_inactive_warning';

/**
 * Whether the sweep may run: `INACTIVE_ACCOUNTS_ENABLED=true` in `functions/.env`.
 *
 * @return {boolean} True when switched on.
 */
function inactiveSweepEnabled() {
  return process.env.INACTIVE_ACCOUNTS_ENABLED === 'true';
}

/**
 * The last moment the account was used: the latest of its creation, last sign-in and last token
 * refresh, from an Auth user record's `metadata`.
 *
 * @param {?Object} user An Auth `UserRecord`, or its plain shape.
 * @return {?number} Epoch millis, or null when nothing in the metadata can be read.
 */
function lastActiveMillis(user) {
  const meta = user && user.metadata ? user.metadata : null;
  if (!meta) return null;
  const times = [meta.creationTime, meta.lastSignInTime, meta.lastRefreshTime]
      .map((t) => (typeof t === 'string' && t ? Date.parse(t) : NaN))
      .filter((t) => Number.isFinite(t));
  return times.length > 0 ? Math.max(...times) : null;
}

/**
 * What the sweep does for one account.
 *
 * - `cancel` when a warning exists and the account was used after it;
 * - `delete` when a warning exists, its grace has passed and it was not used since;
 * - `warn` when there is no warning and the account has been idle for 24 months;
 * - null otherwise, and always when the last activity cannot be read.
 *
 * @param {?number} lastActive From [lastActiveMillis].
 * @param {?{warnedAtMillis: number, deleteAfterMillis: number}} notice The stored warning.
 * @param {number} nowMillis The clock.
 * @return {?string} `'warn'`, `'cancel'`, `'delete'` or null.
 */
function inactivityStep(lastActive, notice, nowMillis) {
  if (typeof lastActive !== 'number' || !Number.isFinite(lastActive)) return null;
  const warned = notice && Number.isFinite(notice.warnedAtMillis) &&
    Number.isFinite(notice.deleteAfterMillis);
  if (warned) {
    if (lastActive > notice.warnedAtMillis) return 'cancel';
    // Never sooner than the grace after the warning, whatever the stored deadline says.
    const due = Math.max(notice.deleteAfterMillis, notice.warnedAtMillis + GRACE_MILLIS);
    return nowMillis >= due ? 'delete' : null;
  }
  return nowMillis - lastActive >= INACTIVE_AFTER_MILLIS ? 'warn' : null;
}

/** The warning e-mail, per app language. `%s` is the deletion date, written out in English. */
const MAIL_TEXT = {
  en: {
    subject: 'Your CoPlanly account will be deleted',
    text: 'You have not used CoPlanly for two years. To protect your family\'s data we delete ' +
      'accounts that are no longer used.\n\nIf you want to keep your account, open the app and ' +
      'sign in before %s. Otherwise your account and the records you created will be deleted on ' +
      'that day. If you share a family with a co-parent, they keep your shared chat for 30 days ' +
      'and their own records stay.\n\nIf you no longer need the account, you do not need to do ' +
      'anything.',
  },
  cs: {
    subject: 'Váš účet CoPlanly bude smazán',
    text: 'CoPlanly jste nepoužili dva roky. Abychom chránili údaje vaší rodiny, mažeme účty, ' +
      'které se už nepoužívají.\n\nPokud si chcete účet ponechat, otevřete aplikaci a přihlaste ' +
      'se před %s. Jinak bude váš účet i záznamy, které jste vytvořili, v ten den smazány. Pokud ' +
      'sdílíte rodinu s druhým rodičem, společný chat mu zůstane 30 dní a jeho vlastní záznamy ' +
      'zůstanou.\n\nPokud účet už nepotřebujete, nemusíte nic dělat.',
  },
  de: {
    subject: 'Ihr CoPlanly-Konto wird gelöscht',
    text: 'Sie haben CoPlanly seit zwei Jahren nicht verwendet. Zum Schutz der Daten Ihrer ' +
      'Familie löschen wir Konten, die nicht mehr genutzt werden.\n\nWenn Sie Ihr Konto behalten ' +
      'möchten, öffnen Sie die App und melden Sie sich vor dem %s an. Andernfalls werden Ihr Konto ' +
      'und die von Ihnen erstellten Einträge an diesem Tag gelöscht. Wenn Sie eine Familie mit ' +
      'einem anderen Elternteil teilen, behält dieser den gemeinsamen Chat 30 Tage lang, und ' +
      'seine eigenen Einträge bleiben erhalten.\n\nWenn Sie das Konto nicht mehr brauchen, müssen ' +
      'Sie nichts tun.',
  },
  ru: {
    subject: 'Ваш аккаунт CoPlanly будет удалён',
    text: 'Вы не пользовались CoPlanly два года. Чтобы защитить данные вашей семьи, мы удаляем ' +
      'аккаунты, которыми больше не пользуются.\n\nЕсли вы хотите сохранить аккаунт, откройте ' +
      'приложение и войдите до %s. Иначе в этот день ваш аккаунт и созданные вами записи будут ' +
      'удалены. Если у вас общая семья со вторым родителем, общий чат останется у него на 30 дней, ' +
      'а его собственные записи сохранятся.\n\nЕсли аккаунт вам больше не нужен, ничего делать ' +
      'не нужно.',
  },
  uk: {
    subject: 'Ваш обліковий запис CoPlanly буде видалено',
    text: 'Ви не користувалися CoPlanly два роки. Щоб захистити дані вашої родини, ми видаляємо ' +
      'облікові записи, якими більше не користуються.\n\nЯкщо ви хочете зберегти обліковий запис, ' +
      'відкрийте застосунок і увійдіть до %s. Інакше цього дня ваш обліковий запис і створені вами ' +
      'записи буде видалено. Якщо у вас спільна родина з іншим батьком чи матір\'ю, спільний чат ' +
      'залишиться в нього на 30 днів, а його власні записи збережуться.\n\nЯкщо обліковий запис ' +
      'вам більше не потрібен, нічого робити не треба.',
  },
};

/** The app's languages by the holiday country a parent chose, the one hint the server has. */
const LANGUAGE_BY_COUNTRY = {CZ: 'cs', SK: 'cs', DE: 'de', AT: 'de', RU: 'ru', UA: 'uk'};

/**
 * The warning e-mail's language: the parent's country, else English.
 *
 * @param {?Object} profile `users/{uid}`'s data.
 * @return {string} One of [MAIL_TEXT]'s keys.
 */
function mailLanguage(profile) {
  const country = profile && typeof profile.countryCode === 'string' ? profile.countryCode : '';
  return LANGUAGE_BY_COUNTRY[country.toUpperCase()] || 'en';
}

/**
 * The warning e-mail, in the extension's document shape.
 *
 * @param {string} to The account address.
 * @param {string} language From [mailLanguage].
 * @param {number} deleteAfterMillis When the account will be deleted.
 * @return {!Object} `{to, message: {subject, text}}`.
 */
function warningMail(to, language, deleteAfterMillis) {
  const text = MAIL_TEXT[language] || MAIL_TEXT.en;
  // ISO date (YYYY-MM-DD): unambiguous in every language, where a written month would need a
  // locale the server does not reliably have.
  const day = new Date(deleteAfterMillis).toISOString().slice(0, 10);
  return {to, message: {subject: text.subject, text: text.text.replace('%s', day)}};
}

/**
 * Warns, cancels and deletes, one account at a time. Never throws for one account: it is counted
 * as `failed` and logged by uid, and the sweep goes on.
 *
 * @param {!Object} db Firestore.
 * @param {number} nowMillis The clock.
 * @param {!Object} deps
 *     `listUsers(pageToken)` → `{users, pageToken}`;
 *     `getUser(uid)` → a fresh user record;
 *     `deleteAccount(uid)` → deletes the data and then the Auth user.
 * @return {!Promise<{scanned: number, warned: number, cancelled: number, deleted: number,
 *     deferred: number, unreadable: number, failed: number}>} Counts only.
 */
async function sweepInactiveAccountsImpl(db, nowMillis, deps) {
  const out = {scanned: 0, warned: 0, cancelled: 0, deleted: 0, deferred: 0, unreadable: 0, failed: 0};
  let pageToken;
  do {
    const page = await deps.listUsers(pageToken);
    for (const user of page.users || []) {
      out.scanned++;
      try {
        await stepAccount(db, user, nowMillis, deps, out);
      } catch (e) {
        out.failed++;
        console.error(`sweepInactiveAccounts: ${user.uid} failed: ${e && e.message}`);
      }
    }
    pageToken = page.pageToken;
  } while (pageToken);
  return out;
}

/**
 * One account's step of [sweepInactiveAccountsImpl].
 *
 * @param {!Object} db Firestore.
 * @param {!Object} user The Auth user record from the listing.
 * @param {number} nowMillis The clock.
 * @param {!Object} deps See [sweepInactiveAccountsImpl].
 * @param {!Object} out The counts, updated in place.
 */
async function stepAccount(db, user, nowMillis, deps, out) {
  const lastActive = lastActiveMillis(user);
  if (lastActive === null) {
    out.unreadable++;
    return;
  }
  const noticeRef = db.collection(NOTICES_COLLECTION).doc(user.uid);
  const noticeSnap = await noticeRef.get();
  const notice = noticeSnap.exists ? noticeSnap.data() : null;
  const step = inactivityStep(lastActive, notice, nowMillis);

  if (step === 'cancel') {
    await noticeRef.delete();
    out.cancelled++;
  } else if (step === 'warn') {
    await warn(db, user, lastActive, nowMillis);
    out.warned++;
  } else if (step === 'delete') {
    if (out.deleted >= MAX_DELETIONS_PER_RUN) {
      out.deferred++;
      return;
    }
    // Read the account again: a sign-in since the listing cancels, never deletes.
    const fresh = await deps.getUser(user.uid);
    if (inactivityStep(lastActiveMillis(fresh), notice, nowMillis) !== 'delete') {
      out.deferred++;
      return;
    }
    await deps.deleteAccount(user.uid);
    await noticeRef.delete();
    out.deleted++;
  }
}

/**
 * Records the warning and queues its push and e-mail, together, so a retry never warns twice.
 *
 * @param {!Object} db Firestore.
 * @param {!Object} user The Auth user record.
 * @param {number} lastActive When the account was last used.
 * @param {number} nowMillis The clock.
 */
async function warn(db, user, lastActive, nowMillis) {
  const deleteAfterMillis = nowMillis + GRACE_MILLIS;
  const profileSnap = await db.collection('users').doc(user.uid).get();
  const profile = profileSnap.exists ? profileSnap.data() : null;
  const batch = db.batch();
  batch.set(db.collection(NOTICES_COLLECTION).doc(user.uid), {
    warnedAtMillis: nowMillis,
    deleteAfterMillis,
    lastActiveMillis: lastActive,
  });
  if (profile && typeof profile.fcmToken === 'string' && profile.fcmToken) {
    batch.set(db.collection('notification_queue').doc(`srv_${PUSH_TYPE}_${user.uid}_${nowMillis}`), {
      targetUserId: user.uid,
      // The deletion as an instant: the phone says it on its reader's own clock.
      data: {type: PUSH_TYPE, endsAt: String(deleteAfterMillis)},
      status: 'pending',
      createdAt: FieldValue.serverTimestamp(),
    });
  }
  if (typeof user.email === 'string' && user.email) {
    batch.set(db.collection(MAIL_COLLECTION).doc(`inactive_${user.uid}_${nowMillis}`),
        warningMail(user.email, mailLanguage(profile), deleteAfterMillis));
  }
  await batch.commit();
}

module.exports = {
  INACTIVE_AFTER_MILLIS,
  GRACE_MILLIS,
  MAX_DELETIONS_PER_RUN,
  NOTICES_COLLECTION,
  MAIL_COLLECTION,
  PUSH_TYPE,
  MAIL_TEXT,
  inactiveSweepEnabled,
  lastActiveMillis,
  inactivityStep,
  mailLanguage,
  warningMail,
  sweepInactiveAccountsImpl,
};
