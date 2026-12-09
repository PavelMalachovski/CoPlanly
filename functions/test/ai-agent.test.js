/* eslint-disable require-jsdoc, valid-jsdoc, max-len */
const assert = require('assert');
const ai = require('../ai-assist');
const agent = require('../ai-agent');

const ALICE = 'alice';
const BOB = 'bob';
const CAROL = 'carol';
const FAMILY = 'alice__bob';
const OTHER_FAMILY = 'alice__carol';
const NOW = Date.UTC(2026, 11, 9, 12);

const ENABLED = ai.aiConfig({AI_ENABLED: 'true', AI_MODEL: 'test-model', GCLOUD_PROJECT: 'p'});

/** A Firestore-shaped fake: documents by collection, `==` queries, a transaction with get and set. */
function fakeDb(seed) {
  const store = JSON.parse(JSON.stringify(seed || {}));
  const reads = [];
  const docs = (name) => (store[name] = store[name] || {});
  const snapOf = (name, id) => ({id, exists: docs(name)[id] !== undefined, data: () => docs(name)[id]});
  const docRef = (name, id) => ({
    async get() {
      reads.push(`${name}/${id}`);
      return snapOf(name, id);
    },
    async set(data) {
      docs(name)[id] = JSON.parse(JSON.stringify(data));
    },
  });
  const query = (name, where) => ({
    where(field, op, value) {
      assert.strictEqual(op, '==');
      return query(name, where.concat([[field, value]]));
    },
    async get() {
      reads.push(`${name}?${where.map(([f, v]) => `${f}=${v}`).join('&')}`);
      const found = Object.keys(docs(name)).filter((id) => where.every(([f, v]) => docs(name)[id][f] === v));
      return {docs: found.map((id) => snapOf(name, id))};
    },
  });
  return {
    _store: store,
    _reads: reads,
    collection(name) {
      return Object.assign(query(name, []), {doc: (id) => docRef(name, id)});
    },
    async runTransaction(fn) {
      const writes = [];
      const result = await fn({get: (ref) => ref.get(), set: (ref, data) => writes.push([ref, data])});
      for (const [ref, data] of writes) await ref.set(data);
      return result;
    },
  };
}

/** Week-on, week-off from Monday 1 December 2025: Alice ('mom') first. */
function family(extra) {
  return Object.assign({
    users: {
      [ALICE]: {name: 'Alice Smith', partnerIds: [BOB, CAROL], aiConsent: {version: ai.AI_CONSENT_VERSION, grantedAt: 1}},
      [BOB]: {name: 'Bob', partnerIds: [ALICE]},
      [CAROL]: {name: 'Carol', partnerIds: [ALICE]},
    },
    families: {[FAMILY]: {slots: {[ALICE]: 'mom', [BOB]: 'dad'}}},
    custody_models: {
      [FAMILY]: {
        startDate: '2025-12-01', patternDays: 14, momDayIndices: [0, 1, 2, 3, 4, 5, 6],
        dayOverrides: {'2026-12-20': {status: 'PENDING', toParent: 'dad', requestedBy: ALICE}},
      },
    },
    child_info: {
      c1: {familyId: FAMILY, name: 'Lenička Smith'},
      c2: {familyId: OTHER_FAMILY, name: 'Other'},
      c3: {familyId: FAMILY, name: 'Gone', deletedAtMillis: 5},
    },
    events: {
      e1: {familyId: FAMILY, title: 'Dentist', startDateTime: '2026-12-15T09:00:00', endDateTime: '2026-12-15T10:00:00',
        createdByFirebaseUid: BOB, acceptance: 'PENDING', eventType: 'medical'},
      e2: {familyId: OTHER_FAMILY, title: 'Carol secret', startDateTime: '2026-12-15T09:00:00', createdByFirebaseUid: CAROL},
      e3: {familyId: FAMILY, title: 'Deleted', startDateTime: '2026-12-16T09:00:00', createdByFirebaseUid: ALICE,
        deletedAtMillis: 1},
      e4: {familyId: FAMILY, title: 'Skating', startDateTime: '2026-09-01T16:00:00', createdByFirebaseUid: ALICE,
        isRecurring: true, recurrencePattern: 'WEEKLY'},
    },
  }, extra || {});
}

/** A model that answers from a script, recording every request. */
function scripted(responses) {
  const calls = [];
  return {
    calls,
    async message(request) {
      calls.push(JSON.parse(JSON.stringify(request)));
      const next = responses.shift();
      if (next instanceof Error) throw next;
      return next;
    },
  };
}

const ask = (text, extra) => Object.assign({
  familyId: FAMILY, locale: 'cs', today: '2026-12-09', messages: [{role: 'user', text}],
}, extra || {});

const live = async (db, familyId, uid) => {
  const [a, b] = familyId.split('__');
  if (a !== uid && b !== uid) return null;
  const other = a === uid ? b : a;
  const mine = (await db.collection('users').doc(uid).get()).data();
  const theirs = (await db.collection('users').doc(other).get()).data();
  if (!mine || !theirs || !mine.partnerIds.includes(other) || !theirs.partnerIds.includes(uid)) return null;
  return {members: [a, b], profiles: {[uid]: mine, [other]: theirs}};
};

async function run(db, uid, data, provider, extra) {
  const lines = [];
  try {
    const result = await agent.aiAgentImpl(uid, data, Object.assign({
      db, config: ENABLED, provider, liveFamily: live, now: () => NOW, log: (l) => lines.push(l),
    }, extra || {}));
    return {result, lines};
  } catch (error) {
    return {error, lines};
  }
}

const toolUse = (id, name, input) => ({stopReason: 'tool_use', inputTokens: 10, outputTokens: 5,
  content: [{type: 'thinking', thinking: '', signature: 'sig'}, {type: 'tool_use', id, name, input}]});
const answer = (text) => ({stopReason: 'end_turn', inputTokens: 10, outputTokens: 5, content: [{type: 'text', text}]});

describe('aiAgent — gates', () => {
  it('refuses while switched off, reading nothing', async () => {
    const db = fakeDb(family());
    const out = await run(db, ALICE, ask('hi'), scripted([]), {config: ai.aiConfig({})});
    assert.strictEqual(out.error.reason, 'ai-disabled');
    assert.deepStrictEqual(db._reads, []);
  });

  it('refuses without the current consent', async () => {
    const seed = family();
    seed.users[ALICE].aiConsent = {version: 1, grantedAt: 1};
    const out = await run(fakeDb(seed), ALICE, ask('hi'), scripted([]));
    assert.strictEqual(out.error.reason, 'ai-consent-required');
  });

  it('refuses a family the caller is not a live parent of', async () => {
    const seed = family();
    seed.users[BOB].partnerIds = [];
    const out = await run(fakeDb(seed), ALICE, ask('hi'), scripted([]));
    assert.strictEqual(out.error.reason, 'ai-pairing-not-live');
    const withConsent = family();
    withConsent.users[CAROL].aiConsent = {version: ai.AI_CONSENT_VERSION, grantedAt: 1};
    const stranger = await run(fakeDb(withConsent), CAROL, ask('hi'), scripted([]));
    assert.strictEqual(stranger.error.reason, 'ai-pairing-not-live');
  });

  it('refuses a malformed conversation', async () => {
    for (const messages of [[], [{role: 'assistant', text: 'x'}], [{role: 'user', text: ''}],
      [{role: 'user', text: 'a'}, {role: 'assistant', text: 'b'}], [{role: 'user', text: 'x'.repeat(2001)}]]) {
      const out = await run(fakeDb(family()), ALICE, ask('', {messages}), scripted([]));
      assert.strictEqual(out.error.reason, 'ai-invalid-request', JSON.stringify(messages));
    }
  });

  it('counts one question against the daily limit, however many rounds it takes', async () => {
    const db = fakeDb(family());
    await run(db, ALICE, ask('who?'), scripted([
      toolUse('t1', 'custody_schedule', {from: '2025-12-24', to: '2025-12-26'}), answer('Alice.'),
    ]));
    assert.strictEqual(db._store.ai_usage[ALICE].count, 1);
  });
});

describe('aiAgent — the loop', () => {
  it('answers last Christmas from the custody schedule, in the system prompt\'s language', async () => {
    const provider = scripted([
      toolUse('t1', 'custody_schedule', {from: '2025-12-24', to: '2025-12-26'}),
      answer('Lenička byla na Štědrý den s Alicí.'),
    ]);
    const out = await run(fakeDb(family()), ALICE, ask('S kým byla Lenička loni na Vánoce?'), provider);
    assert.strictEqual(out.result.text, 'Lenička byla na Štědrý den s Alicí.');
    assert.deepStrictEqual(out.result.actions, []);
    assert.match(provider.calls[0].system, /Reply in Czech/);
    assert.match(provider.calls[0].system, /"children": \[\n {2}"Lenička"\n \]/);
    // The tool result went back after the assistant's content, thinking block included.
    const second = provider.calls[1].messages;
    assert.strictEqual(second[1].role, 'assistant');
    assert.strictEqual(second[1].content[0].type, 'thinking');
    const result = JSON.parse(second[2].content[0].content);
    // 1 Dec 2025 + 14-day cycle: 15–21 Dec is Alice's week, 22–28 Dec Bob's.
    assert.deepStrictEqual(result.runs, [{from: '2025-12-24', to: '2025-12-26', with: 'Bob'}]);
  });

  it('reads only this family\'s shared events, never another family\'s or a deleted one', async () => {
    const db = fakeDb(family());
    const out = await agent.runTool(db, await ctxOf(db), 'family_events', {from: '2026-12-01', to: '2026-12-31'}, [],
        '2026-12-09');
    const titles = out.events.map((e) => e.title);
    assert.deepStrictEqual(titles, ['Skating', 'Dentist']);
    assert.strictEqual(out.events[1].status, 'waiting for an answer');
    assert.strictEqual(out.events[1].addedBy, 'Bob');
  });

  it('lists the waiting day swap', async () => {
    const db = fakeDb(family());
    const out = await agent.runTool(db, await ctxOf(db), 'open_requests', {}, [], '2026-12-09');
    assert.deepStrictEqual(out.daySwaps, [{day: '2026-12-20', goesTo: 'Bob', askedBy: 'Alice'}]);
  });

  it('reads the co-parent\'s busy time only while they share it, and titles only in titles mode', async () => {
    const shareId = `${FAMILY}__${BOB}`;
    const start = Date.UTC(2026, 11, 14, 8);
    const layer = {busy: [start, start + 3600000], titles: ['Work trip'], windowTo: Date.UTC(2027, 1, 1)};
    const none = fakeDb(family({availability: {[shareId]: layer}}));
    assert.strictEqual((await agent.runTool(none, await ctxOf(none), 'coparent_busy',
        {from: '2026-12-14', to: '2026-12-20'}, [], '2026-12-09')).shared, false);

    const busyOnly = fakeDb(family({availability: {[shareId]: layer},
      calendar_shares: {[shareId]: {status: 'granted', viewerUid: ALICE, mode: 'busy'}}}));
    const b = await agent.runTool(busyOnly, await ctxOf(busyOnly), 'coparent_busy',
        {from: '2026-12-14', to: '2026-12-20'}, [], '2026-12-09');
    assert.strictEqual(b.shared, true);
    assert.strictEqual(b.busy.length, 1);
    assert.strictEqual(b.busy[0].title, undefined);

    const titled = fakeDb(family({availability: {[shareId]: layer},
      calendar_shares: {[shareId]: {status: 'granted', viewerUid: ALICE, mode: 'titles'}}}));
    const t = await agent.runTool(titled, await ctxOf(titled), 'coparent_busy',
        {from: '2026-12-14', to: '2026-12-20'}, [], '2026-12-09');
    assert.strictEqual(t.busy[0].title, 'Work trip');
  });

  it('prepares a day swap and an event as actions, and refuses past days', async () => {
    const provider = scripted([
      toolUse('t1', 'suggest_day_swap', {dates: ['2026-12-28', '2026-12-27']}),
      toolUse('t2', 'suggest_event', {title: 'Swimming', date: '2026-12-12', startTime: '15:00'}),
      toolUse('t3', 'suggest_day_swap', {dates: ['2026-12-01']}),
      answer('Prepared.'),
    ]);
    const out = await run(fakeDb(family()), ALICE, ask('swap please'), provider);
    assert.deepStrictEqual(out.result.actions, [
      {type: 'daySwap', dates: ['2026-12-27', '2026-12-28']},
      {type: 'event', title: 'Swimming', date: '2026-12-12', startTime: '15:00', endTime: null, description: null},
    ]);
    const refused = JSON.parse(provider.calls[3].messages[6].content[0].content);
    assert.match(refused.error, /future/);
    assert.strictEqual(provider.calls[3].messages[6].content[0].is_error, true);
  });

  it('stops after the round limit', async () => {
    const responses = [];
    for (let i = 0; i < agent.MAX_ROUNDS + 2; i++) responses.push(toolUse(`t${i}`, 'open_requests', {}));
    const provider = scripted(responses);
    const out = await run(fakeDb(family()), ALICE, ask('loop'), provider);
    assert.strictEqual(provider.calls.length, agent.MAX_ROUNDS);
    assert.strictEqual(out.error.reason, 'ai-unavailable');
  });

  it('answers unavailable on a provider failure and logs no text', async () => {
    const out = await run(fakeDb(family()), ALICE, ask('secret words'), scripted([new ai.AiProviderError('http', 529)]));
    assert.strictEqual(out.error.reason, 'ai-unavailable');
    assert.ok(out.lines.every((l) => !/secret words/.test(l)));
    assert.ok(out.lines.some((l) => /"status":529/.test(l)));
  });

  it('logs numbers only on success', async () => {
    const out = await run(fakeDb(family()), ALICE, ask('secret words'), scripted([answer('The private answer')]));
    assert.strictEqual(out.lines.length, 1);
    assert.ok(!/secret words|private answer|Lenička/.test(out.lines[0]));
  });
});

async function ctxOf(db) {
  return agent.loadFamilyContext(db, FAMILY, ALICE, await live(db, FAMILY, ALICE));
}
