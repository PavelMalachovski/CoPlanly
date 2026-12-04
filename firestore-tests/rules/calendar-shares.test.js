/**
 * A co-parent's calendar, shared with the other parent (design
 * docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md, § Data).
 *
 * Three things work together:
 *   - `calendar_shares/{familyId}__{ownerUid}` — the consent, one per direction per family. The
 *     viewer asks; the owner grants a mode (busy times or everything), declines, narrows, widens or
 *     closes; a "No" or a closing holds for seven days before the viewer may ask again; the viewer
 *     may withdraw a request or stop viewing, never delete their way round the hold.
 *   - `availability/{familyId}__{ownerUid}` — the layer the owner's phone publishes, readable by
 *     the viewer only while the share is granted, and a document with titles only while the share
 *     still says "titles", so a narrowing takes the titles away before the owner's phone rewrites.
 *   - `users/{uid}.calendarTitlesConsent` — the owner's own consent to showing titles, shaped like
 *     `aiConsent`.
 */

const {
  CURRENT_RULES, testEnv, seed, assertSucceeds, assertFails,
} = require('../harness');

const firebase = require('firebase/compat/app').default;
require('firebase/compat/firestore');

const PROJECT = 'demo-coplanly-calendar-shares';
const MOM = 'uid-mom';
const DAD = 'uid-dad';
const STRANGER = 'uid-stranger';

// `FamilyKey.of` — the two uids sorted and joined.
const FAMILY = 'uid-dad__uid-mom';
// Dad asks to see Mom's calendar: Mom is the owner, Dad the viewer.
const SHARE_ID = `${FAMILY}__${MOM}`;
const SHARE = `calendar_shares/${SHARE_ID}`;
const LAYER = `availability/${SHARE_ID}`;

const DAY_MS = 24 * 60 * 60 * 1000;
const GRANTED_AT = 1790000000000;

/** @return {!Object} The compat server-timestamp sentinel. */
function serverTimestamp() {
  return firebase.firestore.FieldValue.serverTimestamp();
}

/** @return {!Object} The compat delete sentinel. */
function deleteField() {
  return firebase.firestore.FieldValue.delete();
}

/**
 * @param {number} days How many days ago.
 * @return {!Object} A stored timestamp that many days before now.
 */
function daysAgo(days) {
  return firebase.firestore.Timestamp.fromMillis(Date.now() - days * DAY_MS);
}

/**
 * The request Dad's phone writes.
 *
 * @param {!Object=} overrides Keys to replace.
 * @return {!Object} The document.
 */
function request(overrides) {
  return Object.assign({
    familyId: FAMILY, ownerUid: MOM, viewerUid: DAD, familyParents: [DAD, MOM],
    status: 'requested', requestedAt: serverTimestamp(),
  }, overrides);
}

/**
 * A share as stored (for seeding), in [status].
 *
 * @param {string} status The stored status.
 * @param {!Object=} overrides Keys to replace.
 * @return {!Object} The document.
 */
function stored(status, overrides) {
  const base = {
    familyId: FAMILY, ownerUid: MOM, viewerUid: DAD, familyParents: [DAD, MOM],
    status: status, requestedAt: daysAgo(30),
  };
  if (status !== 'requested') base.decidedAt = daysAgo(1);
  if (status === 'granted') base.mode = 'busy';
  return Object.assign(base, overrides);
}

/**
 * The layer Mom's phone writes.
 *
 * @param {!Object=} overrides Keys to replace.
 * @return {!Object} The document.
 */
function layer(overrides) {
  return Object.assign({
    familyId: FAMILY, ownerUid: MOM, viewerUid: DAD, familyParents: [DAD, MOM],
    mode: 'busy', busy: [1000, 2000, 3000, 4000],
    windowFrom: 0, windowTo: 10000, updatedAt: serverTimestamp(),
  }, overrides);
}

/**
 * A layer as stored (for seeding), with titles when [titles] is given.
 *
 * @param {Array<string>=} titles The titles, one per pair.
 * @return {!Object} The document.
 */
function storedLayer(titles) {
  const doc = {
    familyId: FAMILY, ownerUid: MOM, viewerUid: DAD, familyParents: [DAD, MOM],
    mode: titles ? 'titles' : 'busy', busy: [1000, 2000, 3000, 4000],
    windowFrom: 0, windowTo: 10000, updatedAt: daysAgo(0),
  };
  if (titles) doc.titles = titles;
  return doc;
}

function as(env, uid) {
  return env.authenticatedContext(uid).firestore();
}

describe('calendar shares', () => {
  let env;
  before(async () => { env = await testEnv(PROJECT, CURRENT_RULES); });
  beforeEach(async () => {
    await env.clearFirestore();
    await seed(env, {
      [`users/${MOM}`]: {name: 'Mom', email: 'm@x.test', partnerId: DAD, partnerIds: [DAD]},
      [`users/${DAD}`]: {name: 'Dad', email: 'd@x.test', partnerId: MOM, partnerIds: [MOM]},
      [`users/${STRANGER}`]: {name: 'Stranger', email: 's@x.test', partnerId: ''},
      [`families/${FAMILY}`]: {members: [DAD, MOM]},
    });
  });

  describe('asking', () => {
    it('a viewer requests', async () => {
      await assertSucceeds(as(env, DAD).doc(SHARE).set(request()));
      // Both parents read it: the owner to answer, the viewer to see where it stands.
      await assertSucceeds(as(env, MOM).doc(SHARE).get());
      await assertSucceeds(as(env, DAD).doc(SHARE).get());
    });

    it('refuses a request that is not what the viewer\'s phone writes', async () => {
      const dad = as(env, DAD);
      // Born granted: access nobody gave.
      await assertFails(dad.doc(SHARE).set(request({status: 'granted', mode: 'busy'})));
      // The owner asking on the viewer's behalf.
      await assertFails(as(env, MOM).doc(SHARE).set(request()));
      // Asking to see one's own calendar.
      await assertFails(dad.doc(`calendar_shares/${FAMILY}__${DAD}`)
          .set(request({ownerUid: DAD})));
      // An id that does not spell the family and the owner.
      await assertFails(dad.doc(`calendar_shares/${FAMILY}__${DAD}`).set(request()));
      // The parents unsorted, or not the family's.
      await assertFails(dad.doc(SHARE).set(request({familyParents: [MOM, DAD]})));
      await assertFails(dad.doc(SHARE).set(request({familyParents: [DAD, STRANGER]})));
      // A request time of the phone's own choosing.
      await assertFails(dad.doc(SHARE).set(request({requestedAt: daysAgo(0)})));
      // A key the rule does not know.
      await assertFails(dad.doc(SHARE).set(request({note: 'please'})));
    });

    it('refuses a request in a family that has ended', async () => {
      await env.withSecurityRulesDisabled(async (ctx) => {
        await ctx.firestore().doc(`families/${FAMILY}`).delete();
      });
      await assertFails(as(env, DAD).doc(SHARE).set(request()));
    });

    it('a stranger cannot request', async () => {
      const stranger = as(env, STRANGER);
      await assertFails(stranger.doc(SHARE).set(request({viewerUid: STRANGER})));
      // A family of the stranger's own making with Mom: there is no such family.
      const fake = 'uid-mom__uid-stranger';
      await assertFails(stranger.doc(`calendar_shares/${fake}__${MOM}`).set(request({
        familyId: fake, viewerUid: STRANGER, familyParents: [MOM, STRANGER],
      })));
      // Nor read one.
      await seed(env, {[SHARE]: stored('granted')});
      await assertFails(stranger.doc(SHARE).get());
    });

    it('lets either parent read a share that does not exist yet, and nobody else', async () => {
      // The phones listen by id before anybody has asked.
      await assertSucceeds(as(env, DAD).doc(SHARE).get());
      await assertSucceeds(as(env, MOM).doc(SHARE).get());
      await assertFails(as(env, STRANGER).doc(SHARE).get());
    });
  });

  describe('the owner\'s answer', () => {
    beforeEach(async () => { await seed(env, {[SHARE]: stored('requested')}); });

    it('the owner grants busy', async () => {
      await assertSucceeds(as(env, MOM).doc(SHARE).update({
        status: 'granted', mode: 'busy', decidedAt: serverTimestamp(),
      }));
    });

    it('refuses a grant the owner did not make, or not as the app makes it', async () => {
      // The viewer granting themselves.
      await assertFails(as(env, DAD).doc(SHARE).update({
        status: 'granted', mode: 'busy', decidedAt: serverTimestamp(),
      }));
      const mom = as(env, MOM);
      // A decision time of the phone's own choosing.
      await assertFails(mom.doc(SHARE).update({
        status: 'granted', mode: 'busy', decidedAt: daysAgo(0),
      }));
      // No mode, or a mode nobody defines.
      await assertFails(mom.doc(SHARE).update({status: 'granted', decidedAt: serverTimestamp()}));
      await assertFails(mom.doc(SHARE).update({
        status: 'granted', mode: 'all', decidedAt: serverTimestamp(),
      }));
      // Busy times with a titles consent beside them.
      await assertFails(mom.doc(SHARE).update({
        status: 'granted', mode: 'busy', titlesConsentVersion: 1, decidedAt: serverTimestamp(),
      }));
      // Moving who sees.
      await assertFails(mom.doc(SHARE).update({
        status: 'granted', mode: 'busy', decidedAt: serverTimestamp(), viewerUid: STRANGER,
      }));
    });

    it('titles mode needs a consent version', async () => {
      const mom = as(env, MOM);
      const grant = {status: 'granted', mode: 'titles', decidedAt: serverTimestamp()};
      await assertFails(mom.doc(SHARE).update(grant));
      await assertFails(mom.doc(SHARE).update(Object.assign({}, grant, {titlesConsentVersion: 0})));
      await assertFails(mom.doc(SHARE).update(Object.assign({}, grant, {titlesConsentVersion: '1'})));
      await assertFails(mom.doc(SHARE).update(Object.assign({}, grant, {titlesConsentVersion: 1.5})));
      await assertSucceeds(mom.doc(SHARE).update(Object.assign({}, grant, {titlesConsentVersion: 1})));
    });

    it('lets the owner decline', async () => {
      await assertFails(as(env, MOM).doc(SHARE).update({
        status: 'declined', mode: 'busy', decidedAt: serverTimestamp(),
      }));
      await assertSucceeds(as(env, MOM).doc(SHARE).update({
        status: 'declined', decidedAt: serverTimestamp(),
      }));
    });

    it('refuses the owner closing a request, rather than answering it', async () => {
      await assertFails(as(env, MOM).doc(SHARE).update({
        status: 'closed', decidedAt: serverTimestamp(),
      }));
    });
  });

  describe('while granted', () => {
    it('the owner narrows and widens', async () => {
      await seed(env, {[SHARE]: stored('granted', {mode: 'titles', titlesConsentVersion: 1})});
      const mom = as(env, MOM);
      // Narrowing to busy times drops the consent version with the titles.
      await assertFails(mom.doc(SHARE).update({mode: 'busy', decidedAt: serverTimestamp()}));
      await assertSucceeds(mom.doc(SHARE).update({
        mode: 'busy', titlesConsentVersion: deleteField(), decidedAt: serverTimestamp(),
      }));
      // Widening again needs the consent version again.
      await assertFails(mom.doc(SHARE).update({mode: 'titles', decidedAt: serverTimestamp()}));
      await assertSucceeds(mom.doc(SHARE).update({
        mode: 'titles', titlesConsentVersion: 2, decidedAt: serverTimestamp(),
      }));
      // The viewer changes nothing.
      await assertFails(as(env, DAD).doc(SHARE).update({
        mode: 'busy', titlesConsentVersion: deleteField(), decidedAt: serverTimestamp(),
      }));
      // The owner cannot send it back to "requested".
      await assertFails(mom.doc(SHARE).update({
        status: 'requested', mode: deleteField(), titlesConsentVersion: deleteField(),
        decidedAt: serverTimestamp(),
      }));
    });

    it('the owner closes', async () => {
      await seed(env, {[SHARE]: stored('granted')});
      const mom = as(env, MOM);
      // Closing keeps no mode: a closed share shows nothing.
      await assertFails(mom.doc(SHARE).update({status: 'closed', decidedAt: serverTimestamp()}));
      await assertSucceeds(mom.doc(SHARE).update({
        status: 'closed', mode: deleteField(), decidedAt: serverTimestamp(),
      }));
    });
  });

  describe('asking again', () => {
    it('the viewer asks again after seven days and not before', async () => {
      const again = {status: 'requested', requestedAt: serverTimestamp()};
      for (const status of ['declined', 'closed']) {
        await seed(env, {[SHARE]: stored(status, {decidedAt: daysAgo(6)})});
        await assertFails(as(env, DAD).doc(SHARE).update(again));

        await seed(env, {[SHARE]: stored(status, {decidedAt: daysAgo(8)})});
        // Not with a time of the phone's own choosing, and not as the owner.
        await assertFails(as(env, DAD).doc(SHARE).update(
            {status: 'requested', requestedAt: daysAgo(0)}));
        await assertFails(as(env, MOM).doc(SHARE).update(again));
        // Not by rewriting the decision either.
        await assertFails(as(env, DAD).doc(SHARE).update(
            Object.assign({}, again, {decidedAt: daysAgo(30)})));
        await assertSucceeds(as(env, DAD).doc(SHARE).update(again));
      }
    });

    it('refuses the viewer asking again once the family has ended', async () => {
      await seed(env, {[SHARE]: stored('declined', {decidedAt: daysAgo(8)})});
      await env.withSecurityRulesDisabled(async (ctx) => {
        await ctx.firestore().doc(`families/${FAMILY}`).delete();
      });
      await assertFails(as(env, DAD).doc(SHARE).update(
          {status: 'requested', requestedAt: serverTimestamp()}));
    });
  });

  describe('deleting', () => {
    it('the viewer cannot delete a declined share', async () => {
      for (const status of ['declined', 'closed']) {
        await seed(env, {[SHARE]: stored(status)});
        // That would skip the seven days' hold.
        await assertFails(as(env, DAD).doc(SHARE).delete());
        // The owner may: it is her choice to let him ask at once.
        await assertSucceeds(as(env, MOM).doc(SHARE).delete());
      }
    });

    it('the viewer withdraws a request', async () => {
      await seed(env, {[SHARE]: stored('requested')});
      await assertFails(as(env, STRANGER).doc(SHARE).delete());
      await assertSucceeds(as(env, DAD).doc(SHARE).delete());

      // And stops viewing a granted one.
      await seed(env, {[SHARE]: stored('granted')});
      await assertSucceeds(as(env, DAD).doc(SHARE).delete());
    });
  });
});

describe('availability', () => {
  let env;
  before(async () => { env = await testEnv(PROJECT, CURRENT_RULES); });
  beforeEach(async () => {
    await env.clearFirestore();
    await seed(env, {
      [`users/${MOM}`]: {name: 'Mom', email: 'm@x.test', partnerId: DAD, partnerIds: [DAD]},
      [`users/${DAD}`]: {name: 'Dad', email: 'd@x.test', partnerId: MOM, partnerIds: [MOM]},
      [`families/${FAMILY}`]: {members: [DAD, MOM]},
    });
  });

  it('a busy document with titles is refused', async () => {
    await seed(env, {[SHARE]: stored('granted')});
    const mom = as(env, MOM);
    await assertFails(mom.doc(LAYER).set(layer({titles: ['Dentist', '']})));
    await assertSucceeds(mom.doc(LAYER).set(layer()));
  });

  it('bounds the layer and ties it to the share', async () => {
    await seed(env, {[SHARE]: stored('granted', {mode: 'titles', titlesConsentVersion: 1})});
    const mom = as(env, MOM);
    const titled = layer({mode: 'titles', titles: ['Dentist', '']});
    await assertSucceeds(mom.doc(LAYER).set(titled));
    // A mode other than the share's.
    await assertFails(mom.doc(LAYER).set(layer({mode: 'busy'})));
    // A title for every pair, no more and no fewer.
    await assertFails(mom.doc(LAYER).set(Object.assign({}, titled, {titles: ['Dentist']})));
    await assertFails(mom.doc(LAYER).set(Object.assign({}, titled, {titles: 'Dentist'})));
    // Pairs, at most 2,000 numbers.
    await assertFails(mom.doc(LAYER).set(Object.assign({}, titled, {
      busy: [1000, 2000, 3000], titles: ['Dentist'],
    })));
    const many = Array.from({length: 2002}, (_, i) => i);
    await assertFails(mom.doc(LAYER).set(Object.assign({}, titled, {
      busy: many, titles: Array(1001).fill(''),
    })));
    // The share's parents, and the time of this write.
    await assertFails(mom.doc(LAYER).set(Object.assign({}, titled, {familyParents: [MOM, DAD]})));
    await assertFails(mom.doc(LAYER).set(Object.assign({}, titled, {updatedAt: daysAgo(0)})));
    // A key the rule does not know.
    await assertFails(mom.doc(LAYER).set(Object.assign({}, titled, {note: 'x'})));
  });

  it('the viewer cannot read titles after a narrowing until the rewrite', async () => {
    await seed(env, {
      [SHARE]: stored('granted', {mode: 'titles', titlesConsentVersion: 1}),
      [LAYER]: storedLayer(['Dentist', '']),
    });
    const dad = as(env, DAD);
    await assertSucceeds(dad.doc(LAYER).get());

    await assertSucceeds(as(env, MOM).doc(SHARE).update({
      mode: 'busy', titlesConsentVersion: deleteField(), decidedAt: serverTimestamp(),
    }));
    // The old document still carries titles; the share no longer allows them.
    await assertFails(dad.doc(LAYER).get());

    await assertSucceeds(as(env, MOM).doc(LAYER).set(layer()));
    await assertSucceeds(dad.doc(LAYER).get());
  });

  it('nobody reads after the family ended', async () => {
    await seed(env, {[SHARE]: stored('granted'), [LAYER]: storedLayer()});
    await assertSucceeds(as(env, DAD).doc(LAYER).get());
    await env.withSecurityRulesDisabled(async (ctx) => {
      await ctx.firestore().doc(`families/${FAMILY}`).delete();
    });
    await assertFails(as(env, DAD).doc(LAYER).get());
    await assertFails(as(env, MOM).doc(LAYER).set(layer()));
  });

  it('nobody reads once the share is no longer granted', async () => {
    for (const status of ['requested', 'declined', 'closed']) {
      await seed(env, {[SHARE]: stored(status), [LAYER]: storedLayer()});
      await assertFails(as(env, DAD).doc(LAYER).get());
    }
    // And with no share at all.
    await env.withSecurityRulesDisabled(async (ctx) => {
      await ctx.firestore().doc(SHARE).delete();
    });
    await assertFails(as(env, DAD).doc(LAYER).get());
  });

  it('the owner alone writes availability', async () => {
    await seed(env, {[SHARE]: stored('granted')});
    await assertFails(as(env, DAD).doc(LAYER).set(layer()));
    await assertFails(as(env, STRANGER).doc(LAYER).set(layer()));
    // And reads her own layer? No: it is the viewer's to read; the owner has her calendar.
    await assertSucceeds(as(env, MOM).doc(LAYER).set(layer()));
    await assertFails(as(env, MOM).doc(LAYER).get());

    // Not while the share waits for an answer.
    await seed(env, {[SHARE]: stored('requested')});
    await assertFails(as(env, MOM).doc(LAYER).set(layer()));
  });

  it('lets the viewer listen before the first layer arrives', async () => {
    await seed(env, {[SHARE]: stored('granted')});
    await assertSucceeds(as(env, DAD).doc(LAYER).get());
    await assertFails(as(env, STRANGER).doc(LAYER).get());
  });

  it('lets either parent delete the layer, and nobody else', async () => {
    await seed(env, {[SHARE]: stored('closed'), [LAYER]: storedLayer()});
    await assertFails(as(env, STRANGER).doc(LAYER).delete());
    await assertSucceeds(as(env, DAD).doc(LAYER).delete());
    await seed(env, {[LAYER]: storedLayer()});
    await assertSucceeds(as(env, MOM).doc(LAYER).delete());
  });
});

describe('users profile: the calendar titles consent', () => {
  let env;
  before(async () => { env = await testEnv(PROJECT, CURRENT_RULES); });
  beforeEach(async () => {
    await env.clearFirestore();
    await seed(env, {
      [`users/${MOM}`]: {name: 'Mom', email: 'm@x.test', partnerId: DAD, partnerIds: [DAD]},
      [`users/${DAD}`]: {name: 'Dad', email: 'd@x.test', partnerId: MOM, partnerIds: [MOM]},
    });
  });

  function merge(patch, uid) {
    return as(env, uid || MOM).doc(`users/${MOM}`).set(patch, {merge: true});
  }

  it('calendarTitlesConsent is written by its owner in shape', async () => {
    await assertSucceeds(merge({calendarTitlesConsent: {version: 1, grantedAt: GRANTED_AT}}));
    await assertSucceeds(merge({calendarTitlesConsent: {version: 2, grantedAt: serverTimestamp()}}));
    // An ordinary save after a server-timestamped consent.
    await assertSucceeds(merge({name: 'Mom N.'}));
    // Withdrawn by deleting it.
    await assertSucceeds(merge({calendarTitlesConsent: deleteField()}));

    // Not by the co-parent.
    await assertFails(merge({calendarTitlesConsent: {version: 1, grantedAt: GRANTED_AT}}, DAD));
    // Not out of shape.
    await assertFails(merge({calendarTitlesConsent: {version: 1}}));
    await assertFails(merge({calendarTitlesConsent: {version: 0, grantedAt: GRANTED_AT}}));
    await assertFails(merge({calendarTitlesConsent: {version: 1, grantedAt: 0}}));
    await assertFails(merge({calendarTitlesConsent: {version: 1, grantedAt: GRANTED_AT, mode: 'x'}}));
    await assertFails(merge({calendarTitlesConsent: {
      version: 1, grantedAt: firebase.firestore.Timestamp.fromMillis(GRANTED_AT),
    }}));
    await assertFails(merge({calendarTitlesConsent: true}));
  });

  it('accepts the consent on a create too, and refuses it out of shape there', async () => {
    await env.clearFirestore();
    const profile = {id: MOM, firebaseUid: MOM, name: 'Mom', email: 'm@x.test'};
    await assertFails(as(env, MOM).doc(`users/${MOM}`).set(Object.assign({}, profile, {
      calendarTitlesConsent: {version: 0, grantedAt: GRANTED_AT},
    })));
    await assertSucceeds(as(env, MOM).doc(`users/${MOM}`).set(Object.assign({}, profile, {
      calendarTitlesConsent: {version: 1, grantedAt: GRANTED_AT},
    })));
  });
});
