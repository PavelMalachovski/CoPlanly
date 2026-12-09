const test = require('firebase-functions-test')();
const assert = require('assert');

const feed = require('../calendar-feed');
const {
  createCalendarFeedImpl,
  listCalendarFeedsImpl,
  revokeCalendarFeedImpl,
  serveCalendarFeedImpl,
  sweepIdleCalendarFeedsImpl,
  calendarFeedNames,
} = require('../index');

/**
 * The calendar feed (MON-17): the custody port against fixtures the Kotlin answers, the RFC 5545
 * text, and the four callables' security properties over an in-memory Firestore.
 */

const ALICE = 'uidAlice';
const BOB = 'uidBob';
const CAROL = 'uidCarol';
const FAMILY = [ALICE, BOB].sort().join('__');
const OTHER_FAMILY = [ALICE, CAROL].sort().join('__');
const NOW = Date.parse('2026-09-23T10:00:00Z');
const DAY = 24 * 60 * 60 * 1000;
const TOKEN = 'A'.repeat(43);

/**
 * In-memory Firestore with documents keyed by collection then id. Supports what the feed code
 * uses: doc get/set/update/delete, `==`, `<` and `array-contains` queries (chained), batches, and
 * a per-collection read counter so the cache can be observed.
 *
 * @param {!Object<string, !Object<string, !Object>>} seed Documents.
 * @return {!Object} The fake.
 */
function fakeDb(seed) {
  const docs = JSON.parse(JSON.stringify(seed));
  const reads = {};
  const bucket = (name) => (docs[name] = docs[name] || {});
  const count = (name) => {
    reads[name] = (reads[name] || 0) + 1;
  };
  const ref = (name, id) => ({
    _name: name,
    id,
    async get() {
      count(name);
      const data = bucket(name)[id];
      return {id, exists: data !== undefined, data: () => data, ref: ref(name, id)};
    },
    async set(value) {
      bucket(name)[id] = JSON.parse(JSON.stringify(value));
    },
    async update(value) {
      bucket(name)[id] = Object.assign({}, bucket(name)[id], value);
    },
    async delete() {
      delete bucket(name)[id];
    },
  });
  const test = (doc, [field, op, value]) => {
    const actual = doc[field];
    if (op === '==') return actual === value;
    if (op === '<') return typeof actual === 'number' && actual < value;
    if (op === 'array-contains') return Array.isArray(actual) && actual.includes(value);
    throw new Error(`unsupported ${op}`);
  };
  const query = (name, predicates) => ({
    where: (f, o, v) => query(name, predicates.concat([[f, o, v]])),
    async get() {
      count(name);
      const found = Object.keys(bucket(name))
          .filter((id) => predicates.every((p) => test(bucket(name)[id], p)))
          .map((id) => ({id, exists: true, data: () => bucket(name)[id], ref: ref(name, id)}));
      return {docs: found, size: found.length};
    },
  });
  return {
    _docs: docs,
    _reads: reads,
    collection: (name) => ({
      doc: (id) => ref(name, id),
      where: (f, o, v) => query(name, [[f, o, v]]),
    }),
    batch() {
      const ops = [];
      return {
        delete: (r) => ops.push(r),
        async commit() {
          for (const r of ops) await r.delete();
        },
      };
    },
  };
}

/**
 * Two live parents, a family document with separated slots, and names.
 *
 * @return {!Object} Seed documents for [fakeDb].
 */
function pairedUsers() {
  return {
    users: {
      [ALICE]: {name: 'Alice', role: 'mom', partnerIds: [BOB], partnerId: BOB},
      [BOB]: {name: 'Bob', role: 'dad', partnerIds: [ALICE], partnerId: ALICE},
      [CAROL]: {name: 'Carol', role: 'dad', partnerIds: [ALICE]},
    },
    families: {[FAMILY]: {members: [ALICE, BOB], slots: {[ALICE]: 'mom', [BOB]: 'dad'}}},
  };
}

/** Week on, week off from Monday 2026-09-07, Alice (slot 1) first. */
const WEEK_ON_WEEK_OFF = {
  startDate: '2026-09-07',
  patternDays: 14,
  momDayIndices: [0, 1, 2, 3, 4, 5, 6],
};

/**
 * An event document as `EventRepositoryImpl.toFirestoreMap` writes one.
 *
 * @param {!Object=} overrides Fields to change.
 * @return {!Object} The document.
 */
function event(overrides) {
  return Object.assign({
    id: 'ev-1',
    title: 'Dentist',
    description: '',
    startDateTime: '2026-09-25T15:00:00',
    endDateTime: '2026-09-25T16:00:00',
    parentOwner: 'mom',
    isRecurring: false,
    recurrencePattern: '',
    recurrenceEndDate: '',
    createdByFirebaseUid: ALICE,
    sharedWith: [ALICE, BOB],
    familyId: FAMILY,
  }, overrides);
}

describe('calendar feed: tokens', () => {
  it('mints 256-bit base64url tokens and stores a 64-hex SHA-256', () => {
    const token = feed.newFeedToken();
    assert.match(token, /^[A-Za-z0-9_-]{43}$/);
    assert.notStrictEqual(token, feed.newFeedToken());
    assert.match(feed.feedTokenHash(token), /^[0-9a-f]{64}$/);
  });

  it('reads the token from either path shape and nothing else', () => {
    assert.strictEqual(feed.tokenFromPath(`/${TOKEN}.ics`), TOKEN);
    assert.strictEqual(feed.tokenFromPath(`/calendarFeed/${TOKEN}.ics`), TOKEN);
    assert.strictEqual(feed.tokenFromPath(`/${TOKEN}`), null);
    assert.strictEqual(feed.tokenFromPath('/short.ics'), null);
    assert.strictEqual(feed.tokenFromPath(`/${TOKEN.slice(1)}!.ics`), null);
    assert.strictEqual(feed.tokenFromPath(undefined), null);
  });
});

describe('calendar feed: the custody port', () => {
  const day = (iso) => feed.dayNumber(iso);

  it('decodes contact windows as ContactWindowCodec does, dropping what it cannot read', () => {
    assert.deepStrictEqual(feed.decodeContactWindow('9|15:00|19:00|dad'),
        {dayIndex: 9, start: '15:00', end: '19:00', parent: 'dad'});
    ['9|15:00|19:00', '-1|15:00|19:00|dad', '9|19:00|15:00|dad', '9|15:00|15:00|mom',
      '9|9:00|19:00|dad', '9|15:00|24:00|dad', '9|15:00|19:00|father', 'x|15:00|19:00|dad', 7]
        .forEach((bad) => assert.strictEqual(feed.decodeContactWindow(bad), null, String(bad)));
  });

  it('assigns week on, week off from the start date, before it too', () => {
    const model = feed.parseCustodyModel(WEEK_ON_WEEK_OFF);
    assert.strictEqual(feed.custodyOn(model, day('2026-09-07')), 'mom');
    assert.strictEqual(feed.custodyOn(model, day('2026-09-13')), 'mom');
    assert.strictEqual(feed.custodyOn(model, day('2026-09-14')), 'dad');
    assert.strictEqual(feed.custodyOn(model, day('2026-09-21')), 'mom');
    // floorMod(-7, 14) = 7: the week before the start is slot 2's.
    assert.strictEqual(feed.custodyOn(model, day('2026-08-31')), 'dad');
  });

  it('matches the every-other-weekend preset (fortnight from a Monday, weekend 5–6)', () => {
    const resident = [0, 1, 2, 3, 4, 7, 8, 9, 10, 11, 12, 13];
    const model = feed.parseCustodyModel(
        {startDate: '2026-09-07', patternDays: 14, momDayIndices: resident});
    assert.strictEqual(feed.custodyOn(model, day('2026-09-12')), 'dad');
    assert.strictEqual(feed.custodyOn(model, day('2026-09-13')), 'dad');
    assert.strictEqual(feed.custodyOn(model, day('2026-09-19')), 'mom');
    assert.strictEqual(feed.custodyOn(model, day('2026-09-26')), 'dad');
  });

  it('moves a day only for an ACCEPTED swap', () => {
    const model = feed.parseCustodyModel(Object.assign({}, WEEK_ON_WEEK_OFF, {
      dayOverrides: {
        '2026-09-08': {toParent: 'dad', requestedBy: BOB, status: 'ACCEPTED'},
        '2026-09-09': {toParent: 'dad', requestedBy: BOB, status: 'PENDING'},
        '2026-09-10': {toParent: 'dad', requestedBy: BOB, status: 'DECLINED'},
      },
    }));
    assert.strictEqual(feed.custodyOn(model, day('2026-09-08')), 'dad');
    assert.strictEqual(feed.custodyOn(model, day('2026-09-09')), 'mom');
    assert.strictEqual(feed.custodyOn(model, day('2026-09-10')), 'mom');
  });

  it('keeps an agreed swap while a change to it waits, and after the change is declined', () => {
    const agreed = `d1|dad|${BOB}|2026-09-01T10:00:00|ACCEPTED|alice|2026-09-01T12:00:00|g1`;
    const model = feed.parseCustodyModel(Object.assign({}, WEEK_ON_WEEK_OFF, {
      dayOverrides: {
        '2026-09-08': {toParent: 'mom', requestedBy: 'alice', status: 'PENDING', earlier: [agreed]},
        '2026-09-09': {toParent: 'mom', requestedBy: 'alice', status: 'DECLINED', earlier: [agreed]},
        '2026-09-10': {toParent: 'mom', requestedBy: 'alice', status: 'PENDING',
          earlier: [`d1|dad|${BOB}|2026-09-01T10:00:00|DECLINED|alice|2026-09-01T12:00:00|`, 'd9|x']},
        '2026-09-11': {toParent: 'mom', requestedBy: 'alice', status: 'ACCEPTED', earlier: [agreed]},
      },
    }));
    assert.strictEqual(feed.custodyOn(model, day('2026-09-08')), 'dad');
    assert.strictEqual(feed.custodyOn(model, day('2026-09-09')), 'dad');
    // A declined earlier offer and an unreadable entry agree on nothing: the pattern decides.
    assert.strictEqual(feed.custodyOn(model, day('2026-09-10')), 'mom');
    // The change itself was accepted: the newest agreement wins.
    assert.strictEqual(feed.custodyOn(model, day('2026-09-11')), 'mom');
  });

  it('shows a contact window only when it names the parent who does not have the day', () => {
    const model = feed.parseCustodyModel(Object.assign({}, WEEK_ON_WEEK_OFF, {
      contactWindows: ['2|15:00|19:00|dad', '3|10:00|12:00|mom', 'garbage'],
      dayOverrides: {'2026-09-23': {toParent: 'dad', requestedBy: BOB, status: 'ACCEPTED'}},
    }));
    // Index 2 is Wednesday 2026-09-09, a slot-1 day: Bob's afternoon shows.
    assert.deepStrictEqual(feed.contactWindowsOn(model, day('2026-09-09')).map((w) => w.parent), ['dad']);
    // Index 3 names slot 1 on slot 1's own day: nothing new, dropped.
    assert.deepStrictEqual(feed.contactWindowsOn(model, day('2026-09-10')), []);
    // Index 2 again a fortnight later, but a swap already gave Bob the day.
    assert.deepStrictEqual(feed.contactWindowsOn(model, day('2026-09-23')), []);
  });

  // The same fixtures as `SeasonalLayerTest` on the Kotlin side (MON-14): the two must agree.
  const JULY_MUM_AUGUST_DAD = 'L1;summer-26;0;2026-07-01;2026-08-31;2026-07-01;62;' +
      Array.from({length: 31}, (_, i) => i).join(',') + ';;Summer';
  const WINTER_MUM = 'L1;winter-26;0;2026-12-20;2027-01-03;2026-12-20;1;0;;Winter';
  const CHRISTMAS_DAD = 'L1;xmas-26;1;2026-12-24;2026-12-26;2026-12-24;1;;;Christmas';

  it('decodes seasonal layers as SeasonalLayerCodec does, ignoring what it cannot read', () => {
    const summer = feed.decodeSeasonalLayer(JULY_MUM_AUGUST_DAD);
    assert.strictEqual(summer.patternDays, 62);
    assert.strictEqual(summer.momDays.size, 31);
    assert.strictEqual(feed.isoOfDay(summer.to), '2026-08-31');
    [
      'L2;summer-26;0;2026-07-01;2026-08-31;2026-07-01;62;0;;Summer',
      'L1;summer 26;0;2026-07-01;2026-08-31;2026-07-01;62;0;;Summer',
      'L1;s;0;2026-08-31;2026-07-01;2026-07-01;62;0;;Summer',
      'L1;s;0;2026-01-01;2027-01-02;2026-01-01;1;0;;Too long',
      'L1;s;0;2026-07-01;2026-08-31;2026-07-01;14;14;;Index past the cycle',
      'L1;s;0;2026-07-01;2026-08-31;2026-07-01;14;0;14|15:00|19:00|dad;Window past the cycle',
      'L1;s;5000;2026-07-01;2026-08-31;2026-07-01;14;0;;Priority',
      'L1;s;0;2026-07-01;2026-08-31;2026-07-01;+14;0;;Signed',
      7,
    ]
        .forEach((bad) => assert.strictEqual(feed.decodeSeasonalLayer(bad), null, String(bad)));
    // An empty name is a name.
    assert.notStrictEqual(feed.decodeSeasonalLayer('L1;s;0;2026-07-01;2026-08-31;2026-07-01;14;0;;'), null);
  });

  it('lets a layer replace the base pattern inside its dates, and only there', () => {
    const model = feed.parseCustodyModel(Object.assign({}, WEEK_ON_WEEK_OFF, {
      seasonalLayers: [JULY_MUM_AUGUST_DAD],
    }));
    // 2026-07-06 is a base slot-2 week (floorMod(-63, 14) = 7), but July is Mum's.
    assert.strictEqual(feed.custodyOn(model, day('2026-07-06')), 'mom');
    // 2026-08-10 is index 0 of the base pattern (Mum's), but the second half is Dad's.
    assert.strictEqual(feed.custodyOn(model, day('2026-08-10')), 'dad');
    assert.strictEqual(feed.custodyOn(model, day('2026-08-31')), 'dad');
    // The day after the layer, the base pattern answers again: 2026-09-01 is index 8, Dad.
    assert.strictEqual(feed.custodyOn(model, day('2026-09-01')), 'dad');
    assert.strictEqual(feed.custodyOn(model, day('2026-09-07')), 'mom');
    // Before it: 2026-06-24 is index 9, Dad's under the base pattern.
    assert.strictEqual(feed.custodyOn(model, day('2026-06-24')), 'dad');
  });

  it('picks the higher priority where layers overlap, then the later start, then the id', () => {
    const model = feed.parseCustodyModel(Object.assign({}, WEEK_ON_WEEK_OFF, {
      seasonalLayers: [WINTER_MUM, CHRISTMAS_DAD],
    }));
    assert.strictEqual(feed.custodyOn(model, day('2026-12-23')), 'mom');
    assert.strictEqual(feed.custodyOn(model, day('2026-12-24')), 'dad');
    assert.strictEqual(feed.custodyOn(model, day('2026-12-26')), 'dad');
    assert.strictEqual(feed.custodyOn(model, day('2026-12-27')), 'mom');

    const tie = feed.parseCustodyModel(Object.assign({}, WEEK_ON_WEEK_OFF, {
      seasonalLayers: [WINTER_MUM, CHRISTMAS_DAD.replace(';1;', ';0;')],
    }));
    // Same priority: the layer that starts later — the inner one — wins.
    assert.strictEqual(feed.custodyOn(tie, day('2026-12-25')), 'dad');
  });

  // `CustodyHistory` on the Kotlin side: an accepted change keeps the past as the lowest-priority
  // layer, so the feed serves the days already lived as they were drawn.
  const HISTORY_ALL_DAD = 'L1;hist-20260301;-1000;2026-03-01;2026-09-06;2026-03-01;1;;;' +
      'Earlier%20schedule%20until%202026-09-06';

  it('serves a history layer below a real layer and above the base pattern', () => {
    const model = feed.parseCustodyModel(Object.assign({}, WEEK_ON_WEEK_OFF, {
      seasonalLayers: [HISTORY_ALL_DAD, JULY_MUM_AUGUST_DAD],
    }));
    // 2026-06-01 is base index 0 (Mum's), but the history before 7 September gives it to Dad.
    assert.strictEqual(feed.custodyOn(model, day('2026-06-01')), 'dad');
    // A real layer on a past date still decides it: July is Mum's.
    assert.strictEqual(feed.custodyOn(model, day('2026-07-06')), 'mom');
    // From the day the change took effect, the base pattern answers: index 0, Mum's.
    assert.strictEqual(feed.custodyOn(model, day('2026-09-07')), 'mom');
    // Before the history, the base pattern again: 2026-02-23 is index 0 too.
    assert.strictEqual(feed.custodyOn(model, day('2026-02-23')), 'mom');
  });

  it('keeps an accepted swap above every layer', () => {
    const model = feed.parseCustodyModel(Object.assign({}, WEEK_ON_WEEK_OFF, {
      seasonalLayers: [JULY_MUM_AUGUST_DAD],
      dayOverrides: {'2026-07-02': {toParent: 'dad', requestedBy: BOB, status: 'ACCEPTED'}},
    }));
    assert.strictEqual(feed.custodyOn(model, day('2026-07-02')), 'dad');
    assert.strictEqual(feed.custodyOn(model, day('2026-07-03')), 'mom');
  });

  it('takes a day\'s contact windows from the layer that decides it', () => {
    const model = feed.parseCustodyModel(Object.assign({}, WEEK_ON_WEEK_OFF, {
      contactWindows: ['0|10:00|12:00|dad', '1|10:00|12:00|dad', '2|10:00|12:00|dad',
        '3|10:00|12:00|dad', '4|10:00|12:00|dad', '5|10:00|12:00|dad', '6|10:00|12:00|dad'],
      seasonalLayers: ['L1;aug-26;0;2026-08-01;2026-08-31;2026-08-01;1;0;0|15:00|19:00|dad;August'],
    }));
    // Inside the layer: every day is Mum's and carries the layer's 15:00 window, not the base's.
    assert.deepStrictEqual(feed.contactWindowsOn(model, day('2026-08-10')).map((w) => w.start), ['15:00']);
    // Outside it: the base pattern's windows, on the base pattern's slot-1 week.
    assert.deepStrictEqual(feed.contactWindowsOn(model, day('2026-09-07')).map((w) => w.start), ['10:00']);
  });

  it('ignores an unreadable layer rather than guessing it', () => {
    const model = feed.parseCustodyModel(Object.assign({}, WEEK_ON_WEEK_OFF, {
      seasonalLayers: ['L2;future;9;2026-07-01;2026-08-31;x', 'L1;broken', 42],
    }));
    assert.strictEqual(model.layers.length, 0);
    assert.strictEqual(feed.custodyOn(model, day('2026-07-06')), 'dad');
  });

  it('serves the family schedule whatever per-child overrides the document carries (FAM-4)', () => {
    const withOverride = feed.parseCustodyModel(Object.assign({}, WEEK_ON_WEEK_OFF, {
      // The same wire form as `ChildOverrideCodec`: this child is with slot 1 every day.
      childOverrides: ['C1;child:baby-1;2026-09-07;1;0;'],
    }));
    const plain = feed.parseCustodyModel(WEEK_ON_WEEK_OFF);
    assert.deepStrictEqual(
        feed.custodyRuns(withOverride, day('2026-09-07'), day('2026-10-05')),
        feed.custodyRuns(plain, day('2026-09-07'), day('2026-10-05')));
    assert.strictEqual(feed.custodyOn(withOverride, day('2026-09-14')), 'dad');
  });

  it('refuses a document without a pattern rather than guessing one', () => {
    assert.strictEqual(feed.parseCustodyModel({patternDays: 14}), null);
    assert.strictEqual(feed.parseCustodyModel({startDate: '2026-02-30', patternDays: 14}), null);
    assert.strictEqual(feed.parseCustodyModel({startDate: '2026-09-07', patternDays: 0}), null);
  });

  it('merges consecutive days with one parent into a run', () => {
    const model = feed.parseCustodyModel(WEEK_ON_WEEK_OFF);
    const runs = feed.custodyRuns(model, day('2026-09-07'), day('2026-09-28'));
    assert.deepStrictEqual(runs.map((r) => [r.slot, feed.isoOfDay(r.start), feed.isoOfDay(r.end)]), [
      ['mom', '2026-09-07', '2026-09-14'],
      ['dad', '2026-09-14', '2026-09-21'],
      ['mom', '2026-09-21', '2026-09-28'],
    ]);
  });
});

describe('calendar feed: RFC 5545 text', () => {
  it('escapes backslash, semicolon, comma and every newline shape', () => {
    assert.strictEqual(feed.escapeText('a\\b;c,d\ne\r\nf\rg'), 'a\\\\b\\;c\\,d\\ne\\nf\\ng');
    assert.strictEqual(feed.escapeText('bell\u0007tab\t'), 'belltab\t');
  });

  it('folds at 75 octets without splitting a UTF-8 character', () => {
    const line = 'SUMMARY:' + 'Příliš žluťoučký kůň úpěl ďábelské ódy – '.repeat(6);
    const folded = feed.foldLine(line);
    folded.split('\r\n').forEach((part, i) => {
      assert.ok(Buffer.byteLength(part, 'utf8') <= 75, `line ${i} is too long`);
      if (i > 0) assert.strictEqual(part[0], ' ');
    });
    assert.strictEqual(folded.replace(/\r\n /g, ''), line);
  });

  it('reads ISO_LOCAL_DATE_TIME in both of its shapes as floating time', () => {
    assert.strictEqual(feed.icsLocalDateTime('2026-09-25T15:00:00').text, '20260925T150000');
    assert.strictEqual(feed.icsLocalDateTime('2026-09-25T15:00:00.123').text, '20260925T150000');
    assert.strictEqual(feed.icsLocalDateTime('2026-09-25T15:00').text, '20260925T150000');
    assert.strictEqual(feed.icsLocalDateTime(''), null);
  });

  /**
   * A whole feed for Alice's family.
   *
   * @param {!Array<!Object>} events Event documents.
   * @param {?Object=} names Slot names; defaults to Alice/Bob.
   * @return {string} The iCalendar body.
   */
  function build(events, names) {
    return feed.buildFeed({
      familyId: FAMILY,
      members: [ALICE, BOB],
      ownerUid: ALICE,
      locale: 'en',
      nowMillis: NOW,
      custody: feed.parseCustodyModel(Object.assign({}, WEEK_ON_WEEK_OFF, {
        contactWindows: ['2|15:00|19:00|dad'],
      })),
      names: names === undefined ? {mom: 'Alice', dad: 'Bob'} : names,
      events,
    });
  }

  /**
   * The VEVENT blocks of a body, unfolded.
   *
   * @param {string} body An iCalendar body.
   * @return {!Array<string>} One string per VEVENT.
   */
  function vevents(body) {
    return body.replace(/\r\n /g, '').split('BEGIN:VEVENT').slice(1);
  }

  it('uses CRLF everywhere and wraps everything in one VCALENDAR', () => {
    const body = build([event()]);
    assert.ok(body.startsWith('BEGIN:VCALENDAR\r\nVERSION:2.0\r\n'));
    assert.ok(body.endsWith('END:VCALENDAR\r\n'));
    assert.ok(!/[^\r]\n/.test(body), 'a bare LF');
    body.split('\r\n').forEach((line) => assert.ok(Buffer.byteLength(line) <= 75));
  });

  it('names parents by name, never by slot', () => {
    const body = build([]);
    assert.ok(body.includes('SUMMARY:With Alice'));
    assert.ok(body.includes('SUMMARY:With Bob'));
    assert.ok(body.includes('SUMMARY:Contact with Bob'));
    assert.ok(!/\b(Mom|Dad|mom|dad)\b/.test(body.replace(/UID:[^\r]*/g, '')));
  });

  it('writes custody runs as all-day events with an exclusive DTEND', () => {
    const run = vevents(build([])).find((v) => v.includes('DTSTART;VALUE=DATE:20260921'));
    assert.ok(run.includes('DTEND;VALUE=DATE:20260928'));
    assert.ok(run.includes('SUMMARY:With Alice'));
    assert.ok(run.includes('TRANSP:TRANSPARENT'));
    const window = vevents(build([])).find((v) => v.includes('DTSTART:20260923T150000'));
    assert.ok(window.includes('DTEND:20260923T190000'));
  });

  it('keeps UIDs stable between two renders', () => {
    const uids = (body) => body.split('\r\n').filter((l) => l.startsWith('UID:'));
    assert.deepStrictEqual(uids(build([event()])), uids(build([event()])));
  });

  it('never serves a private, tombstoned, foreign or unreadable event', () => {
    const body = build([
      event({id: 'private', isPrivate: true}),
      event({id: 'tombstoned', deletedAtMillis: 1, deletedBy: ALICE}),
      event({id: 'other-family', familyId: OTHER_FAMILY, createdByFirebaseUid: ALICE}),
      event({id: 'unstamped', familyId: ''}),
      event({id: 'stranger', createdByFirebaseUid: CAROL}),
      event({id: 'not-shared', createdByFirebaseUid: BOB, sharedWith: [BOB]}),
      event({id: 'ok', title: 'School play; bring snacks, please'}),
    ]);
    ['private', 'tombstoned', 'other-family', 'unstamped', 'stranger', 'not-shared']
        .forEach((id) => assert.ok(!body.includes(`UID:${id}@`), id));
    assert.ok(body.includes('UID:ok@coplanly.app'));
    assert.ok(body.includes('SUMMARY:School play\\; bring snacks\\, please'));
  });

  it('never serves an event waiting for an answer, or declined, which the app hides', () => {
    const body = build([
      event({id: 'pending', acceptance: 'PENDING'}),
      event({id: 'declined', acceptance: 'DECLINED', acceptedBy: BOB}),
      event({id: 'accepted', acceptance: 'ACCEPTED', acceptedBy: BOB}),
      event({id: 'plain', acceptance: 'NOT_REQUIRED'}),
    ]);
    assert.ok(!body.includes('UID:pending@'));
    assert.ok(!body.includes('UID:declined@'));
    assert.ok(body.includes('UID:accepted@'));
    assert.ok(body.includes('UID:plain@'));
  });

  it('never lets an event id add lines to the calendar', () => {
    // `id` is written unescaped into the UID line, and nothing in the rules shapes it.
    const body = build([
      event({id: 'x\r\nATTACH:https://evil.example/\r\nX-A:b'}),
      event({id: 'with space'}),
      event({id: '6f1c2b0e-8a4d-4e7b-9c1f-2a3b4c5d6e7f'}),
      event({id: 'school-' + 'a'.repeat(32)}),
    ]);
    assert.ok(!body.includes('evil.example'));
    assert.ok(!body.includes('UID:with space@'));
    assert.ok(body.includes('UID:6f1c2b0e-8a4d-4e7b-9c1f-2a3b4c5d6e7f@coplanly.app'));
    assert.ok(body.includes(`UID:school-${'a'.repeat(32)}@coplanly.app`));
  });

  it('leaves out events wholly outside the window', () => {
    const body = build([
      event({id: 'old', startDateTime: '2025-01-01T10:00:00', endDateTime: '2025-01-01T11:00:00'}),
      event({id: 'far', startDateTime: '2028-01-01T10:00:00', endDateTime: '2028-01-01T11:00:00'}),
    ]);
    assert.ok(!body.includes('UID:old@'));
    assert.ok(!body.includes('UID:far@'));
  });

  it('maps the app recurrence patterns to RRULE, with a floating UNTIL', () => {
    const body = build([
      event({id: 'weekly', isRecurring: true, recurrencePattern: 'weekly',
        startDateTime: '2026-01-05T17:00:00', endDateTime: '2026-01-05T18:00:00',
        recurrenceEndDate: '2026-12-20'}),
      event({id: 'biweekly', isRecurring: true, recurrencePattern: 'biweekly'}),
      event({id: 'ended', isRecurring: true, recurrencePattern: 'daily',
        startDateTime: '2025-01-01T08:00:00', endDateTime: '', recurrenceEndDate: '2025-02-01'}),
      event({id: 'unknown', isRecurring: true, recurrencePattern: 'yearly'}),
    ]);
    const weekly = vevents(body).find((v) => v.includes('UID:weekly@'));
    assert.ok(weekly.includes('RRULE:FREQ=WEEKLY;UNTIL=20261220T235959'));
    assert.ok(weekly.includes('DTSTART:20260105T170000'));
    assert.ok(vevents(body).find((v) => v.includes('UID:biweekly@')).includes('RRULE:FREQ=WEEKLY;INTERVAL=2'));
    assert.ok(!body.includes('UID:ended@'));
    const unknown = vevents(body).find((v) => v.includes('UID:unknown@'));
    assert.ok(!unknown.includes('RRULE'), 'an unknown pattern is its first occurrence, as in the app');
  });

  it('hands a custom rule on as written, its count kept and UNTIL added only without one', () => {
    const body = build([
      event({id: 'custom', isRecurring: true,
        recurrencePattern: 'rrule:freq=weekly;interval=2;byday=th,tu',
        startDateTime: '2026-01-06T17:00:00', endDateTime: '2026-01-06T18:00:00',
        recurrenceEndDate: '2026-12-20'}),
      event({id: 'counted', isRecurring: true, recurrencePattern: 'RRULE:FREQ=MONTHLY;BYDAY=2SA;COUNT=5',
        recurrenceEndDate: '2026-12-20'}),
      event({id: 'foreign', isRecurring: true, recurrencePattern: 'RRULE:FREQ=YEARLY'}),
    ]);
    const custom = vevents(body).find((v) => v.includes('UID:custom@'));
    assert.ok(custom.includes('RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=TU,TH;UNTIL=20261220T235959'));
    const counted = vevents(body).find((v) => v.includes('UID:counted@'));
    assert.ok(counted.includes('RRULE:FREQ=MONTHLY;BYDAY=2SA;COUNT=5'));
    assert.ok(!counted.includes('UNTIL='));
    assert.ok(!vevents(body).find((v) => v.includes('UID:foreign@')).includes('RRULE'));
  });

  it('accepts only the app\'s own rule grammar', () => {
    assert.strictEqual(feed.customRrule('RRULE:FREQ=DAILY;INTERVAL=3'), 'FREQ=DAILY;INTERVAL=3');
    assert.strictEqual(feed.customRrule('RRULE:FREQ=MONTHLY;BYDAY=-1FR'), 'FREQ=MONTHLY;BYDAY=-1FR');
    for (const bad of ['weekly', 'RRULE:FREQ=YEARLY', 'RRULE:FREQ=WEEKLY;UNTIL=20270101',
      'RRULE:FREQ=WEEKLY;INTERVAL=0', 'RRULE:FREQ=MONTHLY;BYDAY=5SA', 'RRULE:FREQ=WEEKLY;BYDAY=MO,MO',
      'RRULE:FREQ=WEEKLY;COUNT=1000', 'RRULE:FREQ=DAILY;BYDAY=MO', undefined]) {
      assert.strictEqual(feed.customRrule(bad), undefined, String(bad));
    }
  });

  it('omits the custody layer, and says why, when the parents share a slot', () => {
    const body = build([], null);
    assert.ok(!body.includes('SUMMARY:With'));
    assert.ok(body.replace(/\r\n /g, '').includes('Custody days are not shown'));
  });

  it('writes its own words in the feed language', () => {
    const body = feed.buildFeed({
      familyId: FAMILY, members: [ALICE, BOB], ownerUid: ALICE, locale: 'cs-CZ', nowMillis: NOW,
      custody: feed.parseCustodyModel(WEEK_ON_WEEK_OFF), names: {mom: 'Alice', dad: 'Bob'}, events: [],
    });
    assert.ok(body.includes('SUMMARY:V péči: Alice'));
    assert.strictEqual(feed.feedLocale('pt'), 'en');
  });
});

describe('calendar feed: names', () => {
  const live = {members: [ALICE, BOB], profiles: {[ALICE]: {name: ' ', role: 'mom'}, [BOB]: {name: 'Bob'}}};

  it('takes the slot from the family document and falls back to a neutral word', () => {
    const names = calendarFeedNames({slots: {[ALICE]: 'dad', [BOB]: 'mom'}}, live, 'de');
    assert.deepStrictEqual(names, {dad: 'Elternteil', mom: 'Bob'});
  });

  it('refuses to name days when both parents read one slot', () => {
    assert.strictEqual(calendarFeedNames(null, live, 'en'), null);
  });
});

describe('calendar feed: callables and serving', () => {
  const noLimit = {allow: () => true};

  it('refuses a caller who is not live in the family', async () => {
    const db = fakeDb(pairedUsers());
    await assert.rejects(createCalendarFeedImpl(db, CAROL, FAMILY, 'en', NOW, TOKEN),
        (err) => err.code === 'permission-denied');
    // Carol names Alice, but Alice does not name Carol back.
    await assert.rejects(createCalendarFeedImpl(db, CAROL, OTHER_FAMILY, 'en', NOW, TOKEN),
        (err) => err.code === 'permission-denied');
    assert.deepStrictEqual(db._docs.calendar_feeds || {}, {});
  });

  it('stores the hash and never the token, and returns the token once in the URL', async () => {
    const db = fakeDb(pairedUsers());
    const created = await createCalendarFeedImpl(db, ALICE, FAMILY, 'de-AT', NOW, TOKEN);
    assert.ok(created.url.endsWith(`/${TOKEN}.ics`));
    assert.ok(created.webcalUrl.startsWith('webcal://'));
    const stored = db._docs.calendar_feeds;
    assert.deepStrictEqual(Object.keys(stored), [feed.feedTokenHash(TOKEN)]);
    const record = stored[feed.feedTokenHash(TOKEN)];
    assert.ok(!JSON.stringify(record).includes(TOKEN));
    assert.strictEqual(record.locale, 'de');
    assert.deepStrictEqual(record.familyMembers, [ALICE, BOB].sort());

    const listed = await listCalendarFeedsImpl(db, ALICE, NOW);
    assert.strictEqual(listed.feeds.length, 1);
    assert.ok(!JSON.stringify(listed).includes(TOKEN));
    assert.ok(!JSON.stringify(listed).includes(feed.feedTokenHash(TOKEN)));
    assert.deepStrictEqual((await listCalendarFeedsImpl(db, BOB, NOW)).feeds, []);
  });

  it('serves the family calendar, then 404s once the owner revokes it', async () => {
    const seed = pairedUsers();
    seed.custody_models = {[FAMILY]: WEEK_ON_WEEK_OFF};
    seed.events = {'ev-1': event(), 'ev-private': event({id: 'ev-private', isPrivate: true})};
    const db = fakeDb(seed);
    const {feedId} = await createCalendarFeedImpl(db, ALICE, FAMILY, 'en', NOW, TOKEN);

    const served = await serveCalendarFeedImpl(db, TOKEN, NOW, feed.ttlCache(60000), noLimit);
    assert.strictEqual(served.status, 200);
    assert.ok(served.body.includes('UID:ev-1@coplanly.app'));
    assert.ok(!served.body.includes('ev-private'));
    assert.ok(served.body.includes('SUMMARY:With Alice'));

    assert.deepStrictEqual(await revokeCalendarFeedImpl(db, BOB, feedId), {revoked: 0});
    assert.deepStrictEqual(await revokeCalendarFeedImpl(db, ALICE, feedId), {revoked: 1});
    const after = await serveCalendarFeedImpl(db, TOKEN, NOW, feed.ttlCache(60000), noLimit);
    assert.strictEqual(after.status, 404);
  });

  it('answers an unknown token 404 with one read and nothing else', async () => {
    const db = fakeDb(pairedUsers());
    const result = await serveCalendarFeedImpl(db, TOKEN, NOW, feed.ttlCache(60000), noLimit);
    assert.strictEqual(result.status, 404);
    assert.deepStrictEqual(db._reads, {calendar_feeds: 1});
    assert.strictEqual((await serveCalendarFeedImpl(db, null, NOW, feed.ttlCache(1), noLimit)).status, 404);
  });

  it('reuses a render from the cache, but still reads the record every time', async () => {
    const seed = pairedUsers();
    seed.events = {'ev-1': event()};
    const db = fakeDb(seed);
    await createCalendarFeedImpl(db, ALICE, FAMILY, 'en', NOW, TOKEN);
    const cache = feed.ttlCache(60000);
    await serveCalendarFeedImpl(db, TOKEN, NOW, cache, noLimit);
    await serveCalendarFeedImpl(db, TOKEN, NOW + 1000, cache, noLimit);
    assert.strictEqual(db._reads.events, 1);
    assert.strictEqual(db._reads.calendar_feeds, 3); // the create's count query, then two gets
  });

  it('expires a link unused for 90 days, and deletes it', async () => {
    const db = fakeDb(pairedUsers());
    await createCalendarFeedImpl(db, ALICE, FAMILY, 'en', NOW, TOKEN);
    const later = NOW + 91 * DAY;
    const result = await serveCalendarFeedImpl(db, TOKEN, later, feed.ttlCache(60000), noLimit);
    assert.strictEqual(result.status, 404);
    assert.deepStrictEqual(db._docs.calendar_feeds, {});
  });

  it('refreshes lastUsedAtMillis at most daily', async () => {
    const db = fakeDb(pairedUsers());
    await createCalendarFeedImpl(db, ALICE, FAMILY, 'en', NOW, TOKEN);
    const record = () => db._docs.calendar_feeds[feed.feedTokenHash(TOKEN)];
    await serveCalendarFeedImpl(db, TOKEN, NOW + 60000, feed.ttlCache(1), noLimit);
    assert.strictEqual(record().lastUsedAtMillis, NOW);
    await serveCalendarFeedImpl(db, TOKEN, NOW + 2 * DAY, feed.ttlCache(1), noLimit);
    assert.strictEqual(record().lastUsedAtMillis, NOW + 2 * DAY);
  });

  it('stops serving, and deletes the link, once the family has ended', async () => {
    const db = fakeDb(pairedUsers());
    await createCalendarFeedImpl(db, ALICE, FAMILY, 'en', NOW, TOKEN);
    db._docs.users[BOB].partnerIds = [];
    db._docs.users[BOB].partnerId = '';
    const result = await serveCalendarFeedImpl(db, TOKEN, NOW, feed.ttlCache(60000), noLimit);
    assert.strictEqual(result.status, 404);
    assert.deepStrictEqual(db._docs.calendar_feeds, {});
  });

  it('stops serving a cached render the moment the family ends', async () => {
    const seed = pairedUsers();
    seed.events = {'ev-1': event()};
    const db = fakeDb(seed);
    await createCalendarFeedImpl(db, ALICE, FAMILY, 'en', NOW, TOKEN);
    const cache = feed.ttlCache(60000);
    assert.strictEqual((await serveCalendarFeedImpl(db, TOKEN, NOW, cache, noLimit)).status, 200);

    // Unpaired a second later, well inside the cache's minute.
    db._docs.users[BOB].partnerIds = [];
    db._docs.users[BOB].partnerId = '';
    const result = await serveCalendarFeedImpl(db, TOKEN, NOW + 1000, cache, noLimit);
    assert.strictEqual(result.status, 404);
    assert.deepStrictEqual(db._docs.calendar_feeds, {});
    assert.strictEqual(cache.get(feed.feedTokenHash(TOKEN), NOW + 1000), undefined);
  });

  it('rate-limits one token before touching Firestore', async () => {
    const db = fakeDb(pairedUsers());
    const limiter = feed.rateLimiter(2, 60000);
    await serveCalendarFeedImpl(db, TOKEN, NOW, feed.ttlCache(1), limiter);
    await serveCalendarFeedImpl(db, TOKEN, NOW, feed.ttlCache(1), limiter);
    const third = await serveCalendarFeedImpl(db, TOKEN, NOW, feed.ttlCache(1), limiter);
    assert.strictEqual(third.status, 429);
    assert.strictEqual(db._reads.calendar_feeds, 2);
    assert.ok(limiter.allow(TOKEN, NOW + 60001), 'the window resets');
  });

  it('caps the live links one parent may hold', async () => {
    const db = fakeDb(pairedUsers());
    for (let i = 0; i < feed.MAX_FEEDS_PER_OWNER; i++) {
      await createCalendarFeedImpl(db, ALICE, FAMILY, 'en', NOW, `${i}`.padStart(43, 'x'));
    }
    await assert.rejects(createCalendarFeedImpl(db, ALICE, FAMILY, 'en', NOW, TOKEN),
        (err) => err.code === 'resource-exhausted');
  });

  it('sweeps only idle links', async () => {
    const db = fakeDb(pairedUsers());
    await createCalendarFeedImpl(db, ALICE, FAMILY, 'en', NOW - 100 * DAY, TOKEN);
    await createCalendarFeedImpl(db, ALICE, FAMILY, 'en', NOW, 'B'.repeat(43));
    assert.strictEqual(await sweepIdleCalendarFeedsImpl(db, NOW), 1);
    assert.deepStrictEqual(Object.keys(db._docs.calendar_feeds), [feed.feedTokenHash('B'.repeat(43))]);
  });
});

after(() => test.cleanup());
