const assert = require('assert');
const inactive = require('../inactive-accounts');

/**
 * Tests for the inactive-account sweep (inactive-accounts.js; LEGAL-REVIEW L-16): warned after 24
 * months without use, deleted 60 days later unless the account is used, never on unreadable
 * metadata, and never more than a bounded number per run.
 */

const DAY = 24 * 60 * 60 * 1000;
const NOW = Date.parse('2028-12-05T09:00:00Z');

/**
 * A user record whose last use was [idleDays] before [NOW].
 *
 * @param {string} uid The uid.
 * @param {number} idleDays Days since the last refresh.
 * @param {!Object=} extra Fields to add.
 * @return {!Object} The record.
 */
function user(uid, idleDays, extra) {
  const at = new Date(NOW - idleDays * DAY).toUTCString();
  return Object.assign({
    uid,
    email: `${uid}@example.test`,
    metadata: {creationTime: at, lastSignInTime: at, lastRefreshTime: at},
  }, extra || {});
}

/**
 * In-memory Firestore covering what the sweep uses: document reads, sets and deletes, and batches.
 *
 * @param {!Object<string, !Object<string, !Object>>} seed Documents by collection, then id.
 * @return {!Object} The fake, carrying `_docs`.
 */
function fakeDb(seed) {
  const docs = JSON.parse(JSON.stringify(seed || {}));
  const ref = (name, id) => ({
    async get() {
      const data = (docs[name] || {})[id];
      return {exists: data !== undefined, data: () => data};
    },
    async delete() {
      if (docs[name]) delete docs[name][id];
    },
    _path: [name, id],
  });
  return {
    _docs: docs,
    collection(name) {
      return {doc: (id) => ref(name, id)};
    },
    batch() {
      const ops = [];
      return {
        set(r, data) {
          ops.push([r._path, data]);
        },
        async commit() {
          for (const [[name, id], data] of ops) {
            docs[name] = docs[name] || {};
            docs[name][id] = data;
          }
        },
      };
    },
  };
}

/**
 * Sweep dependencies over a fixed list of users, recording deletions.
 *
 * @param {!Array<!Object>} users The listing, in one page unless [pageSize] is given.
 * @param {number=} pageSize Users per page.
 * @return {!Object} The deps, carrying `deleted`.
 */
function deps(users, pageSize) {
  const size = pageSize || users.length || 1;
  const deleted = [];
  return {
    deleted,
    fresh: {},
    async listUsers(token) {
      const start = token ? Number(token) : 0;
      const next = start + size;
      return {users: users.slice(start, next), pageToken: next < users.length ? String(next) : undefined};
    },
    async getUser(uid) {
      return this.fresh[uid] || users.find((u) => u.uid === uid);
    },
    async deleteAccount(uid) {
      deleted.push(uid);
    },
  };
}

describe('inactive accounts: the decision', () => {
  it('reads the last use as the latest of creation, sign-in and refresh', () => {
    const at = (iso) => new Date(iso).toUTCString();
    assert.strictEqual(inactive.lastActiveMillis({metadata: {
      creationTime: at('2020-01-01T00:00:00Z'),
      lastSignInTime: at('2021-01-01T00:00:00Z'),
      lastRefreshTime: at('2026-06-01T00:00:00Z'),
    }}), Date.parse('2026-06-01T00:00:00Z'));
    assert.strictEqual(inactive.lastActiveMillis({metadata: {lastRefreshTime: null}}), null);
    assert.strictEqual(inactive.lastActiveMillis({}), null);
  });

  it('warns at 24 months idle, and not a day sooner', () => {
    assert.strictEqual(inactive.inactivityStep(NOW - 730 * DAY, null, NOW), 'warn');
    assert.strictEqual(inactive.inactivityStep(NOW - 729 * DAY, null, NOW), null);
  });

  it('deletes only once the grace after the warning has passed', () => {
    const warnedAt = NOW - 60 * DAY;
    const notice = {warnedAtMillis: warnedAt, deleteAfterMillis: warnedAt + 60 * DAY};
    assert.strictEqual(inactive.inactivityStep(NOW - 800 * DAY, notice, NOW), 'delete');
    assert.strictEqual(inactive.inactivityStep(NOW - 800 * DAY, notice, NOW - 1), null);
  });

  it('never deletes sooner than the grace, whatever deadline is stored', () => {
    const notice = {warnedAtMillis: NOW - DAY, deleteAfterMillis: NOW - DAY};
    assert.strictEqual(inactive.inactivityStep(NOW - 800 * DAY, notice, NOW), null);
  });

  it('cancels when the account was used after the warning', () => {
    const notice = {warnedAtMillis: NOW - 70 * DAY, deleteAfterMillis: NOW - 10 * DAY};
    assert.strictEqual(inactive.inactivityStep(NOW - 5 * DAY, notice, NOW), 'cancel');
  });

  it('does nothing when the last use cannot be read', () => {
    assert.strictEqual(inactive.inactivityStep(null, null, NOW), null);
    assert.strictEqual(inactive.inactivityStep(NaN, null, NOW), null);
  });

  it('writes the e-mail in the parent\'s language, with the deletion day', () => {
    assert.strictEqual(inactive.mailLanguage({countryCode: 'CZ'}), 'cs');
    assert.strictEqual(inactive.mailLanguage({countryCode: 'at'}), 'de');
    assert.strictEqual(inactive.mailLanguage({countryCode: 'FR'}), 'en');
    assert.strictEqual(inactive.mailLanguage(null), 'en');
    const mail = inactive.warningMail('a@example.test', 'cs', Date.parse('2029-02-03T09:00:00Z'));
    assert.strictEqual(mail.to, 'a@example.test');
    assert.ok(mail.message.text.includes('2029-02-03'));
    assert.ok(!mail.message.text.includes('%s'));
    for (const language of Object.keys(inactive.MAIL_TEXT)) {
      assert.strictEqual(inactive.MAIL_TEXT[language].text.split('%s').length, 2, language);
    }
  });
});

describe('inactive accounts: the sweep', () => {
  it('warns an idle account once, by push and e-mail, and records it', async () => {
    const db = fakeDb({users: {idle: {fcmToken: 'token', countryCode: 'DE'}}});
    const d = deps([user('idle', 731), user('active', 3)]);

    const out = await inactive.sweepInactiveAccountsImpl(db, NOW, d);

    assert.strictEqual(out.warned, 1);
    assert.deepStrictEqual(db._docs.inactive_notices.idle,
        {warnedAtMillis: NOW, deleteAfterMillis: NOW + 60 * DAY, lastActiveMillis: Date.parse(
            new Date(NOW - 731 * DAY).toUTCString())});
    const push = db._docs.notification_queue[`srv_account_inactive_warning_idle_${NOW}`];
    assert.deepStrictEqual(push.data, {type: 'account_inactive_warning', endsAt: String(NOW + 60 * DAY)});
    assert.strictEqual(push.targetUserId, 'idle');
    const mail = db._docs.mail[`inactive_idle_${NOW}`];
    assert.strictEqual(mail.to, 'idle@example.test');
    assert.strictEqual(mail.message.subject, inactive.MAIL_TEXT.de.subject);
    assert.strictEqual(db._docs.inactive_notices.active, undefined);

    const again = await inactive.sweepInactiveAccountsImpl(db, NOW + DAY, d);
    assert.strictEqual(again.warned, 0, 'a recorded warning is not sent again');
  });

  it('queues no push without a token, and no e-mail without an address', async () => {
    const db = fakeDb({users: {idle: {}}});
    await inactive.sweepInactiveAccountsImpl(db, NOW, deps([user('idle', 800, {email: undefined})]));
    assert.strictEqual(db._docs.notification_queue, undefined);
    assert.strictEqual(db._docs.mail, undefined);
    assert.ok(db._docs.inactive_notices.idle);
  });

  it('deletes after the grace, and the warning with it', async () => {
    const warnedAt = NOW - 61 * DAY;
    const db = fakeDb({inactive_notices: {idle: {
      warnedAtMillis: warnedAt, deleteAfterMillis: warnedAt + 60 * DAY, lastActiveMillis: 0}}});
    const d = deps([user('idle', 800)]);

    const out = await inactive.sweepInactiveAccountsImpl(db, NOW, d);

    assert.deepStrictEqual(d.deleted, ['idle']);
    assert.strictEqual(out.deleted, 1);
    assert.strictEqual(db._docs.inactive_notices.idle, undefined);
  });

  it('does not delete an account signed in to since the listing', async () => {
    const warnedAt = NOW - 61 * DAY;
    const db = fakeDb({inactive_notices: {idle: {
      warnedAtMillis: warnedAt, deleteAfterMillis: warnedAt + 60 * DAY, lastActiveMillis: 0}}});
    const d = deps([user('idle', 800)]);
    d.fresh.idle = user('idle', 0);

    const out = await inactive.sweepInactiveAccountsImpl(db, NOW, d);

    assert.deepStrictEqual(d.deleted, []);
    assert.strictEqual(out.deferred, 1);
  });

  it('cancels the warning of an account used again', async () => {
    const db = fakeDb({inactive_notices: {back: {
      warnedAtMillis: NOW - 20 * DAY, deleteAfterMillis: NOW + 40 * DAY, lastActiveMillis: 0}}});
    const out = await inactive.sweepInactiveAccountsImpl(db, NOW, deps([user('back', 1)]));
    assert.strictEqual(out.cancelled, 1);
    assert.strictEqual(db._docs.inactive_notices.back, undefined);
  });

  it('touches no account whose metadata cannot be read', async () => {
    const db = fakeDb();
    const d = deps([{uid: 'odd', email: 'odd@example.test', metadata: {}}]);
    const out = await inactive.sweepInactiveAccountsImpl(db, NOW, d);
    assert.strictEqual(out.unreadable, 1);
    assert.strictEqual(db._docs.inactive_notices, undefined);
  });

  it('deletes at most the bound per run, and pages through every user', async () => {
    const warnedAt = NOW - 61 * DAY;
    const notices = {};
    const users = [];
    for (let i = 0; i < inactive.MAX_DELETIONS_PER_RUN + 5; i++) {
      notices[`u${i}`] = {warnedAtMillis: warnedAt, deleteAfterMillis: warnedAt + 60 * DAY, lastActiveMillis: 0};
      users.push(user(`u${i}`, 800));
    }
    const d = deps(users, 7);

    const out = await inactive.sweepInactiveAccountsImpl(fakeDb({inactive_notices: notices}), NOW, d);

    assert.strictEqual(out.scanned, users.length);
    assert.strictEqual(out.deleted, inactive.MAX_DELETIONS_PER_RUN);
    assert.strictEqual(out.deferred, 5);
  });

  it('goes on past an account whose step fails', async () => {
    const db = fakeDb({users: {b: {}}});
    const d = deps([user('a', 800), user('b', 800)]);
    const original = db.collection.bind(db);
    db.collection = (name) => {
      const c = original(name);
      return {doc: (id) => {
        const r = c.doc(id);
        if (name === 'inactive_notices' && id === 'a') {
          r.get = async () => {
            throw new Error('unavailable');
          };
        }
        return r;
      }};
    };
    const out = await inactive.sweepInactiveAccountsImpl(db, NOW, d);
    assert.strictEqual(out.failed, 1);
    assert.strictEqual(out.warned, 1);
  });

  it('is off unless switched on', () => {
    const before = process.env.INACTIVE_ACCOUNTS_ENABLED;
    delete process.env.INACTIVE_ACCOUNTS_ENABLED;
    assert.strictEqual(inactive.inactiveSweepEnabled(), false);
    process.env.INACTIVE_ACCOUNTS_ENABLED = 'true';
    assert.strictEqual(inactive.inactiveSweepEnabled(), true);
    if (before === undefined) delete process.env.INACTIVE_ACCOUNTS_ENABLED;
    else process.env.INACTIVE_ACCOUNTS_ENABLED = before;
  });
});
