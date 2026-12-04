/**
 * The one custody document a pair shares. Gated on a `participants` array that must match the
 * derived document id; read/update additionally require the pairing to still be live, so an
 * ex-partner loses access without the document itself ever changing. Read by id only, so no
 * list query has to mirror the rule — enforced with `allow get`, not `allow read`.
 */

const {
  CURRENT_RULES, testEnv, seed, assertSucceeds, assertFails,
} = require('../harness');

const PROJECT = 'demo-coplanly-custody';
const MOM = 'uid-mom';
const DAD = 'uid-dad';
const STRANGER = 'uid-stranger';
const KEY = [MOM, DAD].sort().join('__');
const PATH = `custody_models/${KEY}`;

const PAIRED_USERS = {
  'users/uid-mom': {name: 'Olya', email: 'o@x.test', partnerId: DAD},
  'users/uid-dad': {name: 'Pavel', email: 'p@x.test', partnerId: MOM},
  'users/uid-stranger': {name: 'Carol', email: 'c@x.test', partnerId: ''},
};

/** Builds the document as `FirestoreCustodyDataSource` writes it. */
function custodyDoc(overrides) {
  return Object.assign({
    participants: [MOM, DAD].sort(),
    lastModifiedBy: MOM,
    modelType: 'WEEK_ON_WEEK_OFF',
    patternDays: 14,
    momDayIndices: [0, 1, 2, 3, 4, 5, 6],
    startDate: '2026-08-03',
    repeatYearly: true,
    createdAt: '2026-08-03T10:00:00',
    lastModifiedAt: '2026-08-03T10:00:00',
  }, overrides);
}

/**
 * One pending swap, as `FirestoreCustodyDataSource` writes it.
 *
 * @param {string} requestedBy Uid of the parent offering the day.
 * @param {string} toParent Slot taking the day.
 * @return {!Object} The sub-map stored under its ISO date.
 */
function pendingSwap(requestedBy, toParent) {
  return {
    toParent,
    requestedBy,
    requestedAt: '2026-08-23T10:00:00',
    status: 'PENDING',
  };
}

/**
 * Applies what `unpairCoParent` does to the pairing relationship, with security rules
 * disabled — the emulator cannot invoke the Cloud Function, so the effect is applied
 * directly, mirroring `unpair-revocation.test.js`'s `applyUnpairSweep`.
 *
 * @param {!Object} env Rules test environment.
 * @param {string} uidA One former co-parent.
 * @param {string} uidB The other former co-parent.
 * @return {!Promise<void>} Resolves once both profiles are cleared.
 */
async function clearPairing(env, uidA, uidB) {
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.doc(`users/${uidA}`).set({partnerId: ''}, {merge: true});
    await db.doc(`users/${uidB}`).set({partnerId: ''}, {merge: true});
  });
}

describe('custody_models', () => {
  let env;

  before(async () => {
    env = await testEnv(PROJECT, CURRENT_RULES);
  });

  beforeEach(async () => {
    await env.clearFirestore();
    await seed(env, PAIRED_USERS);
  });

  it('lets a participant create the pair document', async () => {
    const db = env.authenticatedContext(MOM).firestore();
    await assertSucceeds(db.doc(PATH).set(custodyDoc({})));
  });

  it('lets both participants read it', async () => {
    await seed(env, {[PATH]: custodyDoc({})});
    await assertSucceeds(env.authenticatedContext(MOM).firestore().doc(PATH).get());
    await assertSucceeds(env.authenticatedContext(DAD).firestore().doc(PATH).get());
  });

  it('lets a participant listen before the document exists', async () => {
    // What every client actually does first. `CustodyModelRepository` subscribes the shared
    // listener on startup, long before either parent has saved a schedule, so the very first
    // read of a brand-new pair is a read of a document that is not there yet. `resource` is
    // null for a missing document, so a rule that dereferences `resource.data.participants`
    // errors — and a rule error is a denial. The listener then fails permanently and the
    // stream's retry loop spins forever, which is what both handsets were observed doing.
    await assertSucceeds(env.authenticatedContext(MOM).firestore().doc(PATH).get());
  });

  it('refuses a third account the empty snapshot too', async () => {
    // The missing-document clause keys on the document id rather than on `participants`,
    // which do not exist yet. It must still name the caller, or the rule becomes an
    // existence oracle: `canonicalPairId` is derivable from any two uids, so anyone could
    // otherwise probe whether a given pair has a schedule.
    await assertFails(env.authenticatedContext(STRANGER).firestore().doc(PATH).get());
  });

  it('lets the other participant overwrite it, which is last-write-wins', async () => {
    await seed(env, {[PATH]: custodyDoc({})});
    const db = env.authenticatedContext(DAD).firestore();
    await assertSucceeds(db.doc(PATH).update({
      momDayIndices: [7, 8, 9, 10, 11, 12, 13], lastModifiedBy: DAD,
    }));
  });

  it('refuses a third account', async () => {
    await seed(env, {[PATH]: custodyDoc({})});
    const db = env.authenticatedContext(STRANGER).firestore();
    await assertFails(db.doc(PATH).get());
    await assertFails(db.doc(PATH).update({patternDays: 7}));
    await assertFails(db.doc(PATH).delete());
  });

  it('refuses a create that leaves the author out of participants', async () => {
    const db = env.authenticatedContext(STRANGER).firestore();
    // Self-stamped, so the only clause this can fail on is the membership one under test.
    await assertFails(db.doc(PATH).set(custodyDoc({lastModifiedBy: STRANGER})));
  });

  describe('the author a write claims must be the caller', () => {
    // `lastModifiedBy` is not bookkeeping: `CustodyChangeAnnouncement.toAnnounce` suppresses any
    // change whose `lastModifiedBy` equals the reader's own uid, which is how a device ignores
    // the echo of its own write. Leave the field unvalidated and either parent can overwrite the
    // shared schedule while stamping the *other's* uid on it — the co-parent's phone then files
    // the change as its own echo and says nothing. The spec's guarantee is "last write wins, but
    // never silently", and this is the one field that defeats it, in a product whose premise is
    // an adversarial counterparty.

    it('refuses a create that stamps the co-parent as the author', async () => {
      const db = env.authenticatedContext(MOM).firestore();
      await assertFails(db.doc(PATH).set(custodyDoc({lastModifiedBy: DAD})));
    });

    it('refuses an update that stamps the co-parent as the author', async () => {
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertFails(db.doc(PATH).update({
        momDayIndices: [7, 8, 9, 10, 11, 12, 13], lastModifiedBy: MOM,
      }));
    });

    it('refuses an update that silently leaves the co-parent as the author', async () => {
      // The shape that needs no bad faith to write, only a partial update: the field is simply
      // not touched, so DAD's change keeps MOM's uid and is suppressed on MOM's phone. Every
      // real client write goes through `FirestoreCustodyDataSource.setCustody`, which always
      // stamps the signed-in uid, so nothing legitimate is refused here.
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertFails(db.doc(PATH).update({momDayIndices: [7, 8, 9]}));
    });

    it('lets a participant stamp themselves, which is all any client ever does', async () => {
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertSucceeds(db.doc(PATH).update({momDayIndices: [7], lastModifiedBy: DAD}));
    });
  });

  it('refuses a create whose participants are not a pair', async () => {
    const db = env.authenticatedContext(MOM).firestore();
    await assertFails(db.doc(PATH).set(custodyDoc({participants: [MOM]})));
    await assertFails(
        db.doc(PATH).set(custodyDoc({participants: [MOM, DAD, STRANGER]})));
  });

  it('refuses an update that removes the other participant', async () => {
    await seed(env, {[PATH]: custodyDoc({})});
    const db = env.authenticatedContext(MOM).firestore();
    await assertFails(db.doc(PATH).update({participants: [MOM]}));
  });

  it('refuses an update that swaps a stranger in for the co-parent', async () => {
    // Without the immutability check this passes every other clause: the author is still in
    // participants and there are still two of them - but the document's id no longer names
    // the pair it is now shared with, and the co-parent silently loses their schedule.
    await seed(env, {[PATH]: custodyDoc({})});
    const db = env.authenticatedContext(MOM).firestore();
    await assertFails(
        db.doc(PATH).update({participants: [MOM, STRANGER].sort()}));
  });

  it('refuses every client a delete, which unpair and account deletion make as admin', async () => {
    // Security audit, December 2026: a delete followed by a create was a way round every update
    // rule — the create starts with no day swaps, so it erased every agreed swap and its history.
    await seed(env, {[PATH]: custodyDoc({dayOverrides: {'2026-09-05': Object.assign(
        pendingSwap(MOM, 'dad'), {status: 'ACCEPTED', decidedBy: DAD, decidedAt: '2026-08-24T10:00:00'})}})});
    await assertFails(env.authenticatedContext(DAD).firestore().doc(PATH).delete());
    await assertFails(env.authenticatedContext(MOM).firestore().doc(PATH).delete());
  });

  describe('the id must match its own participants (squatting)', () => {
    // Without this check, an account that IS one of the two named participants — the
    // realistic attacker is the co-parent themselves — could still create the document with
    // participants that don't actually name the pair the id encodes. That would permanently
    // squat the real pair's document: Mom could never again pass read/update/delete (she is
    // not in the stored array), and her own genuine create attempt would be evaluated as an
    // update against someone else's data and denied the same way.
    it('refuses a create whose participants do not match the derived id', async () => {
      const db = env.authenticatedContext(MOM).firestore();
      await assertFails(
          db.doc(PATH).set(custodyDoc({participants: [MOM, STRANGER].sort()})));
    });

    it('lets a participant create at the id their real pairing derives', async () => {
      // Sanity check for the same clause from the other side: this is not "any two names
      // matching the id succeeds" — the id must be canonicalPairId(participants), and here
      // it genuinely is.
      const db = env.authenticatedContext(DAD).firestore();
      await assertSucceeds(db.doc(PATH).set(custodyDoc({lastModifiedBy: DAD})));
    });
  });

  describe('the stored participants array must itself be sorted', () => {
    // canonicalPairId normalises order for the *id* comparison: [MOM, DAD] and [DAD, MOM]
    // both resolve to the same id, since the function tries both orderings internally. That
    // is not enough on its own — nothing else re-sorts what actually gets *stored*, and
    // `update` demands exact array equality, which is order-sensitive (see the "reorders"
    // case below). A client that creates with the right pair in the wrong order would
    // therefore brick the document for every future write from a client that sends
    // `CustodyKey.of`'s sorted order — permanently, since no rule path can rewrite
    // `participants` back into the matching order (delete-then-recreate is the only way out,
    // and no client path does that; Task 9 only ever `.set()`s an existing document, which
    // Firestore evaluates as `update`).
    it('refuses a create whose participants are the right pair but stored in the wrong order',
        async () => {
          const db = env.authenticatedContext(MOM).firestore();
          // [MOM, DAD] is the right pair - MOM and DAD really are each other's partner, and
          // canonicalPairId(['uid-mom', 'uid-dad']) is still KEY - but it is not the sorted
          // order ([DAD, MOM], since 'uid-dad' < 'uid-mom'), which is what must be stored.
          await assertFails(db.doc(PATH).set(custodyDoc({participants: [MOM, DAD]})));
        });

    it('leaves an unsorted document permanently un-updatable by a client that sorts',
        async () => {
          // Stands in for a document that reached this state despite the rule above - an
          // older client build, or (before this fix existed) the create case just above.
          // seed() bypasses rules entirely, which is exactly the point: this is what the rule
          // can no longer let happen, and what already-existing bad data would still suffer.
          await seed(env, {[PATH]: custodyDoc({participants: [MOM, DAD]})});
          const db = env.authenticatedContext(DAD).firestore();
          await assertFails(db.doc(PATH).update({
            participants: [MOM, DAD].sort(), patternDays: 7, lastModifiedBy: DAD,
          }));
        });
  });

  describe('access follows the live pairing, not just stored participants', () => {
    it('refuses a create between two accounts that are not currently paired', async () => {
      // MOM and STRANGER are both real, authenticated accounts, and STRANGER would be a
      // legitimate second participant by every other clause (in participants, pair size 2,
      // id matches) - but they have never paired, so isPartnerOf is false on both sides.
      const otherKey = [MOM, STRANGER].sort().join('__');
      const db = env.authenticatedContext(MOM).firestore();
      await assertFails(
          db.doc(`custody_models/${otherKey}`).set(custodyDoc({
            participants: [MOM, STRANGER].sort(),
          })));
    });

    it('denies read and update once the pairing is cleared, but still allows delete', async () => {
      await seed(env, {[PATH]: custodyDoc({})});
      await clearPairing(env, MOM, DAD);

      const momDb = env.authenticatedContext(MOM).firestore();
      const dadDb = env.authenticatedContext(DAD).firestore();

      await assertFails(momDb.doc(PATH).get());
      await assertFails(dadDb.doc(PATH).get());
      await assertFails(momDb.doc(PATH).update({patternDays: 7}));
      await assertFails(dadDb.doc(PATH).update({patternDays: 7}));

      // Nor deletable: `unpairCoParent` removes the document as admin, so a stale one with a
      // cleared pairing is not left behind by any client path (security audit, December 2026).
      await assertFails(dadDb.doc(PATH).delete());
    });
  });

  describe('the .set() write path Task 9 actually uses', () => {
    // FirestoreCustodyDataSource calls `.set()` over a document that may already exist, which
    // Firestore's rules evaluate as an `update`, not a `create` - the two verbs are keyed on
    // whether the document exists yet, not on which SDK method the client called.
    it('lets a full .set() with the identical sorted participants overwrite the document',
        async () => {
          await seed(env, {[PATH]: custodyDoc({})});
          const db = env.authenticatedContext(MOM).firestore();
          await assertSucceeds(db.doc(PATH).set(custodyDoc({
            patternDays: 7, momDayIndices: [0, 1, 2],
          })));
        });

    it('refuses a full .set() that omits participants over an existing document', async () => {
      await seed(env, {[PATH]: custodyDoc({})});
      const withoutParticipants = custodyDoc({});
      delete withoutParticipants.participants;
      const db = env.authenticatedContext(MOM).firestore();
      await assertFails(db.doc(PATH).set(withoutParticipants));
    });
  });

  it('refuses an update that only reorders participants', async () => {
    // The id is the sorted join, so the stored array is only ever meaningfully "the same
    // pair" in one order; `==` on the array is order-sensitive, and that is the right
    // answer here, not an accident of how Firestore compares arrays.
    await seed(env, {[PATH]: custodyDoc({})});
    const db = env.authenticatedContext(MOM).firestore();
    await assertFails(db.doc(PATH).update({participants: [MOM, DAD]}));
  });

  describe('one-off day swaps', () => {
    // A swap is an agreement, so the rule has to enforce the one thing that makes it one: the
    // parent who offered a day may not be the one who grants it. `DayOverrideTransition` refuses
    // it client-side too, but a client is not where an adversarial counterparty is stopped.
    const DATE = '2026-09-05';

    it('lets a participant offer a day', async () => {
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(MOM).firestore();
      await assertSucceeds(db.doc(PATH).update({
        dayOverrides: {[DATE]: pendingSwap(MOM, 'dad')},
        lastModifiedBy: MOM,
        lastModifiedKind: 'SWAP',
        lastSwapDate: DATE,
      }));
    });

    it('lets the other parent decide a swap they did not request', async () => {
      await seed(env, {
        [PATH]: custodyDoc({dayOverrides: {[DATE]: pendingSwap(MOM, 'dad')}}),
      });
      const db = env.authenticatedContext(DAD).firestore();
      await assertSucceeds(db.doc(PATH).update({
        dayOverrides: {
          [DATE]: Object.assign(pendingSwap(MOM, 'dad'), {
            status: 'ACCEPTED', decidedBy: DAD, decidedAt: '2026-08-23T11:00:00',
          }),
        },
        lastModifiedBy: DAD,
        lastModifiedKind: 'SWAP',
        lastSwapDate: DATE,
      }));
    });

    it('refuses the requester deciding their own swap', async () => {
      // The whole point. Without this either parent grants themselves a day and the other is
      // merely told - which is an announcement, not an agreement.
      await seed(env, {
        [PATH]: custodyDoc({dayOverrides: {[DATE]: pendingSwap(MOM, 'dad')}}),
      });
      const db = env.authenticatedContext(MOM).firestore();
      await assertFails(db.doc(PATH).update({
        dayOverrides: {
          [DATE]: Object.assign(pendingSwap(MOM, 'dad'), {
            status: 'ACCEPTED', decidedBy: MOM, decidedAt: '2026-08-23T11:00:00',
          }),
        },
        lastModifiedBy: MOM,
        lastModifiedKind: 'SWAP',
        lastSwapDate: DATE,
      }));
    });

    it('refuses the requester declining their own swap too', async () => {
      // Declining one's own offer looks harmless, but it writes the record the other parent
      // reads: it would tell them they turned down something they were never shown.
      await seed(env, {
        [PATH]: custodyDoc({dayOverrides: {[DATE]: pendingSwap(MOM, 'dad')}}),
      });
      const db = env.authenticatedContext(MOM).firestore();
      await assertFails(db.doc(PATH).update({
        dayOverrides: {
          [DATE]: Object.assign(pendingSwap(MOM, 'dad'), {
            status: 'DECLINED', decidedBy: MOM, decidedAt: '2026-08-23T11:00:00',
          }),
        },
        lastModifiedBy: MOM,
        lastModifiedKind: 'SWAP',
        lastSwapDate: DATE,
      }));
    });

    it('refuses a decision that stamps the other parent as the decider', async () => {
      // The mirror of the `lastModifiedBy` rule, one level down: an unvalidated `decidedBy`
      // would let the requester grant themselves the day while crediting the co-parent.
      await seed(env, {
        [PATH]: custodyDoc({dayOverrides: {[DATE]: pendingSwap(MOM, 'dad')}}),
      });
      const db = env.authenticatedContext(DAD).firestore();
      await assertFails(db.doc(PATH).update({
        dayOverrides: {
          [DATE]: Object.assign(pendingSwap(MOM, 'dad'), {
            status: 'ACCEPTED', decidedBy: MOM, decidedAt: '2026-08-23T11:00:00',
          }),
        },
        lastModifiedBy: DAD,
        lastModifiedKind: 'SWAP',
        lastSwapDate: DATE,
      }));
    });

    it('refuses a swap write that names the wrong date', async () => {
      // The named date is what the rule checks the entry at; Rules cannot iterate a map, so a
      // lie here has to be self-defeating rather than merely useless.
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(MOM).firestore();
      await assertFails(db.doc(PATH).update({
        dayOverrides: {[DATE]: pendingSwap(MOM, 'dad')},
        lastModifiedBy: MOM,
        lastModifiedKind: 'SWAP',
        lastSwapDate: '2026-09-06',
      }));
    });

    it('refuses an offer that credits the co-parent as its author', async () => {
      // `requestedBy` is what stops a parent deciding their own swap, so a forged author here
      // would defeat the whole mechanism one level down: offer as "them", then accept as you.
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(MOM).firestore();
      await assertFails(db.doc(PATH).update({
        dayOverrides: {[DATE]: pendingSwap(DAD, 'mom')},
        lastModifiedBy: MOM,
        lastModifiedKind: 'SWAP',
        lastSwapDate: DATE,
      }));
    });

    it('refuses a pattern rewrite riding along on a write stamped as a swap', async () => {
      // `CustodyChangeAnnouncement` suppresses the banner for a SWAP stamp. Without the
      // only-the-swap clause, that stamp becomes a way to replace the co-parent's schedule in
      // total silence - the same silencing the `lastModifiedBy` rule exists to prevent.
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(MOM).firestore();
      await assertFails(db.doc(PATH).update({
        dayOverrides: {[DATE]: pendingSwap(MOM, 'dad')},
        momDayIndices: [7, 8, 9, 10, 11, 12, 13],
        lastModifiedBy: MOM,
        lastModifiedKind: 'SWAP',
        lastSwapDate: DATE,
      }));
    });

    it('refuses a swap write that re-dates the document', async () => {
      // `lastModifiedAt` is what decides which phone's document survives, and the winner is
      // re-pushed over the loser - so a swap that re-dated it would make this device win every
      // future comparison.
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(MOM).firestore();
      await assertFails(db.doc(PATH).update({
        dayOverrides: {[DATE]: pendingSwap(MOM, 'dad')},
        lastModifiedAt: '2026-09-01T08:00:00',
        lastModifiedBy: MOM,
        lastModifiedKind: 'SWAP',
        lastSwapDate: DATE,
      }));
    });

    it('refuses a create that bakes in an already-accepted swap', async () => {
      // Whoever's client wins the race to create the deterministic-id document would otherwise
      // grant themselves a day before any restriction on deciding one can apply.
      const db = env.authenticatedContext(MOM).firestore();
      await assertFails(db.doc(PATH).set(custodyDoc({
        dayOverrides: {
          [DATE]: Object.assign(pendingSwap(MOM, 'dad'), {status: 'ACCEPTED', decidedBy: DAD}),
        },
      })));
    });

    describe('asking to change an agreed day (the earlier list)', () => {
      // Dad offered the day to himself and Mom accepted; Mom now asks for it back. The accepted
      // answer moves into the new offer's `earlier` list, and `DayOverride.agreedToParent` keeps
      // the day with Dad until Dad answers - so the list moves a day and must not be forged.
      const accepted = Object.assign(pendingSwap(DAD, 'dad'), {
        status: 'ACCEPTED', decidedBy: MOM, decidedAt: '2026-08-23T11:00:00', groupId: 'g1',
      });
      const answer = `d1|dad|${DAD}|2026-08-23T10:00:00|ACCEPTED|${MOM}|2026-08-23T11:00:00|g1`;
      const changeOffer = (earlier) => Object.assign(pendingSwap(MOM, 'mom'),
          {requestedAt: '2026-08-30T09:00:00', groupId: 'g2'}, earlier ? {earlier} : {});
      const swapWrite = (uid, entry) => ({
        dayOverrides: {[DATE]: entry},
        lastModifiedBy: uid,
        lastModifiedKind: 'SWAP',
        lastSwapDate: DATE,
      });

      it('lets a parent offer an accepted day back, carrying its answer as the app does', async () => {
        await seed(env, {[PATH]: custodyDoc({dayOverrides: {[DATE]: accepted}})});
        const db = env.authenticatedContext(MOM).firestore();
        await assertSucceeds(db.doc(PATH).update(swapWrite(MOM, changeOffer([answer]))));
      });

      it('lets an older build offer it back with no list, as it always could', async () => {
        await seed(env, {[PATH]: custodyDoc({dayOverrides: {[DATE]: accepted}})});
        const db = env.authenticatedContext(MOM).firestore();
        await assertSucceeds(db.doc(PATH).update(swapWrite(MOM, changeOffer(null))));
      });

      it('refuses an offer that forges an acceptance over a day nobody had answered', async () => {
        await seed(env, {[PATH]: custodyDoc({})});
        const db = env.authenticatedContext(MOM).firestore();
        const forged = `d1|mom|${MOM}|2026-08-23T10:00:00|ACCEPTED|${DAD}|2026-08-23T11:00:00|`;
        await assertFails(db.doc(PATH).update(swapWrite(MOM, changeOffer([forged]))));
      });

      it('refuses an offer whose list rewrites the answer it replaces', async () => {
        await seed(env, {[PATH]: custodyDoc({dayOverrides: {[DATE]: accepted}})});
        const db = env.authenticatedContext(MOM).firestore();
        const rewritten = answer.replace('|dad|', '|mom|');
        await assertFails(db.doc(PATH).update(swapWrite(MOM, changeOffer([rewritten]))));
        await assertFails(db.doc(PATH).update(swapWrite(MOM, changeOffer([answer, answer]))));
      });

      it('carries a pending offer\'s list unchanged when it is replaced, adding nothing', async () => {
        await seed(env, {[PATH]: custodyDoc({dayOverrides: {[DATE]: changeOffer([answer])}})});
        const db = env.authenticatedContext(DAD).firestore();
        const counter = Object.assign(pendingSwap(DAD, 'dad'), {earlier: [answer]});
        await assertSucceeds(db.doc(PATH).update(swapWrite(DAD, counter)));
        const appended = Object.assign(pendingSwap(DAD, 'dad'), {
          earlier: [answer, `d1|mom|${MOM}|2026-08-30T09:00:00|PENDING|||g2`],
        });
        await assertFails(db.doc(PATH).update(swapWrite(DAD, appended)));
      });

      it('lets the answer keep the list, and refuses one that drops or rewrites it', async () => {
        await seed(env, {[PATH]: custodyDoc({dayOverrides: {[DATE]: changeOffer([answer])}})});
        const db = env.authenticatedContext(DAD).firestore();
        const decline = (earlier) => Object.assign(changeOffer(earlier),
            {status: 'DECLINED', decidedBy: DAD, decidedAt: '2026-08-30T10:00:00'});
        await assertFails(db.doc(PATH).update(swapWrite(DAD, decline(null))));
        await assertFails(db.doc(PATH).update(swapWrite(DAD, decline([answer.replace('|dad|', '|mom|')]))));
        await assertSucceeds(db.doc(PATH).update(swapWrite(DAD, decline([answer]))));
      });
    });

    describe('withdrawing an offer (October 2026)', () => {
      // The parent who offered a day may take it back while it waits; the entry becomes
      // CANCELLED with its slot, author and earlier answers as they were, so a day agreed earlier
      // stays where it was agreed. Only the author may: the co-parent's way to say no is a decline.
      const answer = `d1|dad|${DAD}|2026-08-23T10:00:00|ACCEPTED|${MOM}|2026-08-23T11:00:00|g1`;
      const offer = Object.assign(pendingSwap(MOM, 'mom'), {groupId: 'g2', earlier: [answer]});
      const withdrawn = (overrides) => Object.assign({}, offer,
          {status: 'CANCELLED', decidedBy: MOM, decidedAt: '2026-08-30T10:00:00'}, overrides);
      const swapWrite = (uid, entry) => ({
        dayOverrides: {[DATE]: entry},
        lastModifiedBy: uid,
        lastModifiedKind: 'SWAP',
        lastSwapDate: DATE,
      });

      it('lets the parent who offered a day withdraw it, keeping its earlier answers', async () => {
        await seed(env, {[PATH]: custodyDoc({dayOverrides: {[DATE]: offer}})});
        const db = env.authenticatedContext(MOM).firestore();
        await assertSucceeds(db.doc(PATH).update(swapWrite(MOM, withdrawn({}))));
      });

      it('refuses the co-parent withdrawing an offer made to them', async () => {
        await seed(env, {[PATH]: custodyDoc({dayOverrides: {[DATE]: offer}})});
        const db = env.authenticatedContext(DAD).firestore();
        await assertFails(db.doc(PATH).update(swapWrite(DAD, withdrawn({decidedBy: DAD}))));
      });

      it('refuses a withdrawal credited to the other parent', async () => {
        await seed(env, {[PATH]: custodyDoc({dayOverrides: {[DATE]: offer}})});
        const db = env.authenticatedContext(MOM).firestore();
        await assertFails(db.doc(PATH).update(swapWrite(MOM, withdrawn({decidedBy: DAD}))));
      });

      it('refuses withdrawing an offer already answered', async () => {
        const accepted = Object.assign({}, offer,
            {status: 'ACCEPTED', decidedBy: DAD, decidedAt: '2026-08-30T09:30:00'});
        await seed(env, {[PATH]: custodyDoc({dayOverrides: {[DATE]: accepted}})});
        const db = env.authenticatedContext(MOM).firestore();
        await assertFails(db.doc(PATH).update(swapWrite(MOM, withdrawn({}))));
      });

      it('refuses a withdrawal that moves the slot or drops or rewrites the earlier answers', async () => {
        await seed(env, {[PATH]: custodyDoc({dayOverrides: {[DATE]: offer}})});
        const db = env.authenticatedContext(MOM).firestore();
        await assertFails(db.doc(PATH).update(swapWrite(MOM, withdrawn({toParent: 'dad'}))));
        await assertFails(db.doc(PATH).update(swapWrite(MOM, withdrawn({earlier: []}))));
        await assertFails(db.doc(PATH).update(
            swapWrite(MOM, withdrawn({earlier: [answer.replace('|dad|', '|mom|')]}))));
      });

      it('carries a withdrawn offer into the next offer of the day, as the app does', async () => {
        await seed(env, {[PATH]: custodyDoc({dayOverrides: {[DATE]: withdrawn({})}})});
        const db = env.authenticatedContext(DAD).firestore();
        const cancelled = `d1|mom|${MOM}|2026-08-23T10:00:00|CANCELLED|${MOM}|2026-08-30T10:00:00|g2`;
        const next = Object.assign(pendingSwap(DAD, 'dad'), {earlier: [answer, cancelled]});
        await assertSucceeds(db.doc(PATH).update(swapWrite(DAD, next)));
      });
    });

    it('refuses a non-participant either half', async () => {
      await seed(env, {
        [PATH]: custodyDoc({dayOverrides: {[DATE]: pendingSwap(MOM, 'dad')}}),
      });
      const db = env.authenticatedContext(STRANGER).firestore();
      await assertFails(db.doc(PATH).update({
        dayOverrides: {[DATE]: pendingSwap(STRANGER, 'mom')},
        lastModifiedBy: STRANGER,
        lastModifiedKind: 'SWAP',
        lastSwapDate: DATE,
      }));
    });
  });

  it('denies a list query, even one a participant could otherwise satisfy per-document',
      async () => {
        await seed(env, {[PATH]: custodyDoc({})});
        const db = env.authenticatedContext(MOM).firestore();
        await assertFails(
            db.collection('custody_models')
                .where('participants', 'array-contains', MOM).get());
      });

  describe('contact windows (MON-6b)', () => {
    // Part of a cycle day with the parent who does not have that day, as
    // `ContactWindowCodec` strings. Part of the agreed pattern: only a pattern write, which
    // stamps its author and is announced, may change them.
    const WINDOWS = ['2|15:00|19:00|dad', '9|15:00|19:00|dad'];
    const DATE = '2026-09-05';
    const proposal = (by, extra) => Object.assign({
      modelType: 'EVERY_OTHER_WEEKEND',
      patternDays: 14,
      momDayIndices: [0, 1, 2, 3, 4, 7, 8, 9, 10, 11, 12, 13],
      startDate: '2026-08-03',
      repeatYearly: true,
      proposedBy: by,
      proposedAt: '2026-08-24T10:00:00',
    }, extra);

    it('lets a participant create the document with windows', async () => {
      const db = env.authenticatedContext(MOM).firestore();
      await assertSucceeds(db.doc(PATH).set(custodyDoc({contactWindows: WINDOWS})));
    });

    it('lets a pattern write set, change and clear them', async () => {
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertSucceeds(db.doc(PATH).update({contactWindows: WINDOWS, lastModifiedBy: DAD}));
      await assertSucceeds(db.doc(PATH).update({contactWindows: [WINDOWS[0]], lastModifiedBy: DAD}));
      // A removal is an explicit empty list, which is how a current build says "none".
      await assertSucceeds(db.doc(PATH).update({contactWindows: [], lastModifiedBy: DAD}));
    });

    it('lets a current build propose while carrying the stored windows unchanged', async () => {
      // `FirestoreCustodyDataSource` re-sends the whole document; the stored list goes back
      // verbatim, so it is not among the affected keys.
      await seed(env, {[PATH]: custodyDoc({contactWindows: WINDOWS})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertSucceeds(db.doc(PATH).set(custodyDoc({
        contactWindows: WINDOWS,
        proposal: proposal(DAD, {contactWindows: [WINDOWS[0]]}),
      })));
    });

    it('lets an older build propose, although its set() drops the windows', async () => {
      // A build that predates the field cannot carry a key it has never heard of. Refusing its
      // write would lock a co-parent on an older build out of proposing at all.
      await seed(env, {[PATH]: custodyDoc({contactWindows: WINDOWS})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertSucceeds(db.doc(PATH).set(custodyDoc({proposal: proposal(DAD)})));
    });

    it('refuses a proposal-only write that rewrites the agreed windows', async () => {
      // A proposal write does not stamp its author and raises no banner, so changing the agreed
      // windows through one would move the co-parent's afternoons in silence.
      await seed(env, {[PATH]: custodyDoc({contactWindows: WINDOWS})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertFails(db.doc(PATH).update({
        proposal: proposal(DAD),
        contactWindows: ['2|12:00|19:00|dad'],
      }));
      await assertFails(db.doc(PATH).update({
        proposal: proposal(DAD),
        contactWindows: [],
      }));
    });

    it('refuses a proposal-only write that adds windows where there were none', async () => {
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertFails(db.doc(PATH).update({proposal: proposal(DAD), contactWindows: WINDOWS}));
    });

    it('lets a swap carry the windows unchanged, and an older build\'s swap drop them', async () => {
      await seed(env, {[PATH]: custodyDoc({contactWindows: WINDOWS})});
      const db = env.authenticatedContext(MOM).firestore();
      const swap = {
        dayOverrides: {[DATE]: pendingSwap(MOM, 'dad')},
        lastModifiedBy: MOM,
        lastModifiedKind: 'SWAP',
        lastSwapDate: DATE,
      };
      await assertSucceeds(db.doc(PATH).set(custodyDoc(Object.assign({contactWindows: WINDOWS}, swap))));

      await seed(env, {[PATH]: custodyDoc({contactWindows: WINDOWS})});
      await assertSucceeds(db.doc(PATH).set(custodyDoc(swap)));
    });

    it('refuses a swap write that changes the windows', async () => {
      // `CustodyChangeAnnouncement` suppresses the banner for a SWAP stamp, so a window change
      // riding on one would be a pattern change nobody is told about.
      await seed(env, {[PATH]: custodyDoc({contactWindows: WINDOWS})});
      const db = env.authenticatedContext(MOM).firestore();
      await assertFails(db.doc(PATH).update({
        dayOverrides: {[DATE]: pendingSwap(MOM, 'dad')},
        contactWindows: ['2|15:00|20:00|mom'],
        lastModifiedBy: MOM,
        lastModifiedKind: 'SWAP',
        lastSwapDate: DATE,
      }));
    });
  });

  describe('seasonal layers (MON-14)', () => {
    // Date ranges on which another pattern replaces the base one, as `SeasonalLayerCodec`
    // strings. Part of the agreed pattern — a layer decides whose day a whole summer is — so only
    // a pattern write, which stamps its author and is announced, may change them.
    const SUMMER = 'L1;summer-26;0;2026-07-01;2026-08-31;2026-07-01;62;' +
        Array.from({length: 31}, (_, i) => i).join(',') + ';;Summer';
    const CHRISTMAS = 'L1;xmas-26;1;2026-12-23;2026-12-31;2026-12-23;1;0;;Christmas';
    const LAYERS = [CHRISTMAS, SUMMER].sort();
    const DATE = '2026-09-05';
    const proposal = (by, extra) => Object.assign({
      modelType: 'WEEK_ON_WEEK_OFF',
      patternDays: 14,
      momDayIndices: [0, 1, 2, 3, 4, 5, 6],
      startDate: '2026-08-03',
      repeatYearly: true,
      proposedBy: by,
      proposedAt: '2026-08-24T10:00:00',
    }, extra);
    const swap = {
      dayOverrides: {[DATE]: pendingSwap(MOM, 'dad')},
      lastModifiedBy: MOM,
      lastModifiedKind: 'SWAP',
      lastSwapDate: DATE,
    };

    it('lets a participant create the document with layers', async () => {
      const db = env.authenticatedContext(MOM).firestore();
      await assertSucceeds(db.doc(PATH).set(custodyDoc({seasonalLayers: LAYERS})));
    });

    it('lets a pattern write set, change and clear them', async () => {
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertSucceeds(db.doc(PATH).update({seasonalLayers: LAYERS, lastModifiedBy: DAD}));
      await assertSucceeds(db.doc(PATH).update({seasonalLayers: [SUMMER], lastModifiedBy: DAD}));
      // A removal is an explicit empty list, which is how a current build says "none".
      await assertSucceeds(db.doc(PATH).update({seasonalLayers: [], lastModifiedBy: DAD}));
    });

    it('lets accepting a proposal replace the layers, as the pattern write it is', async () => {
      await seed(env, {[PATH]: custodyDoc({
        seasonalLayers: [SUMMER],
        proposal: proposal(MOM, {seasonalLayers: LAYERS}),
      })});
      const db = env.authenticatedContext(DAD).firestore();
      await assertSucceeds(db.doc(PATH).set(custodyDoc({
        seasonalLayers: LAYERS,
        lastModifiedBy: DAD,
        lastModifiedAt: '2026-08-25T10:00:00',
        lastDecision: {outcome: 'ACCEPTED', by: DAD, at: '2026-08-25T10:00:00', proposalAt: '2026-08-24T10:00:00'},
      })));
    });

    it('lets a current build propose new layers while carrying the stored ones unchanged', async () => {
      await seed(env, {[PATH]: custodyDoc({seasonalLayers: [SUMMER]})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertSucceeds(db.doc(PATH).set(custodyDoc({
        seasonalLayers: [SUMMER],
        proposal: proposal(DAD, {seasonalLayers: LAYERS}),
      })));
    });

    it('lets an older build propose, although its set() drops the layers', async () => {
      await seed(env, {[PATH]: custodyDoc({seasonalLayers: LAYERS})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertSucceeds(db.doc(PATH).set(custodyDoc({proposal: proposal(DAD)})));
    });

    it('refuses a proposal-only write that rewrites or clears the agreed layers', async () => {
      // A proposal write does not stamp its author and raises no banner: changing the agreed
      // layers through one would hand a summer to one parent in silence.
      await seed(env, {[PATH]: custodyDoc({seasonalLayers: LAYERS})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertFails(db.doc(PATH).update({proposal: proposal(DAD), seasonalLayers: [SUMMER]}));
      await assertFails(db.doc(PATH).update({proposal: proposal(DAD), seasonalLayers: []}));
    });

    it('refuses a proposal-only write that adds layers where there were none', async () => {
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertFails(db.doc(PATH).update({proposal: proposal(DAD), seasonalLayers: LAYERS}));
    });

    it('lets a swap carry the layers unchanged, and an older build\'s swap drop them', async () => {
      await seed(env, {[PATH]: custodyDoc({seasonalLayers: LAYERS})});
      const db = env.authenticatedContext(MOM).firestore();
      await assertSucceeds(db.doc(PATH).set(custodyDoc(Object.assign({seasonalLayers: LAYERS}, swap))));

      await seed(env, {[PATH]: custodyDoc({seasonalLayers: LAYERS})});
      await assertSucceeds(db.doc(PATH).set(custodyDoc(swap)));
    });

    it('refuses a swap write that changes the layers', async () => {
      // A SWAP stamp suppresses the banner, so a layer change riding on one would move a whole
      // season with nobody told.
      await seed(env, {[PATH]: custodyDoc({seasonalLayers: LAYERS})});
      const db = env.authenticatedContext(MOM).firestore();
      await assertFails(db.doc(PATH).update(Object.assign({seasonalLayers: [CHRISTMAS]}, swap)));
      await assertFails(db.doc(PATH).update(Object.assign({seasonalLayers: []}, swap)));
    });

    it('refuses a swap write that adds layers where there were none', async () => {
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(MOM).firestore();
      await assertFails(db.doc(PATH).update(Object.assign({seasonalLayers: LAYERS}, swap)));
    });
  });

  describe('per-child overrides (FAM-4)', () => {
    // A child's own schedule, as `ChildOverrideCodec` strings, beside the family pattern. Part of
    // the agreed arrangement — it decides every day of that child — so only a pattern write,
    // which stamps its author and is announced, may change it: item 24's three wire rules.
    const BABY = 'C1;child:baby-1;2026-09-07;1;0;';
    const TEEN = 'C1;child:teen-1;2026-09-07;14;7,8,9,10,11,12,13;2|15:00|19:00|mom';
    const OVERRIDES = [BABY, TEEN].sort();
    const DATE = '2026-09-05';
    const proposal = (by, extra) => Object.assign({
      modelType: 'WEEK_ON_WEEK_OFF',
      patternDays: 14,
      momDayIndices: [0, 1, 2, 3, 4, 5, 6],
      startDate: '2026-08-03',
      repeatYearly: true,
      proposedBy: by,
      proposedAt: '2026-08-24T10:00:00',
    }, extra);
    const swap = {
      dayOverrides: {[DATE]: pendingSwap(MOM, 'dad')},
      lastModifiedBy: MOM,
      lastModifiedKind: 'SWAP',
      lastSwapDate: DATE,
    };

    it('lets a participant create the document with overrides', async () => {
      const db = env.authenticatedContext(MOM).firestore();
      await assertSucceeds(db.doc(PATH).set(custodyDoc({childOverrides: OVERRIDES})));
    });

    it('lets a pattern write set, change and clear them', async () => {
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertSucceeds(db.doc(PATH).update({childOverrides: OVERRIDES, lastModifiedBy: DAD}));
      await assertSucceeds(db.doc(PATH).update({childOverrides: [BABY], lastModifiedBy: DAD}));
      // A removal is an explicit empty list, which is how a build that knows the key says "none".
      await assertSucceeds(db.doc(PATH).update({childOverrides: [], lastModifiedBy: DAD}));
    });

    it('lets accepting a proposal replace the overrides, as the pattern write it is', async () => {
      await seed(env, {[PATH]: custodyDoc({
        childOverrides: [BABY],
        proposal: proposal(MOM, {childOverrides: OVERRIDES}),
      })});
      const db = env.authenticatedContext(DAD).firestore();
      await assertSucceeds(db.doc(PATH).set(custodyDoc({
        childOverrides: OVERRIDES,
        lastModifiedBy: DAD,
        lastModifiedAt: '2026-08-25T10:00:00',
        lastDecision: {outcome: 'ACCEPTED', by: DAD, at: '2026-08-25T10:00:00', proposalAt: '2026-08-24T10:00:00'},
      })));
    });

    it('lets a proposal name new overrides while carrying the stored ones unchanged', async () => {
      await seed(env, {[PATH]: custodyDoc({childOverrides: [BABY]})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertSucceeds(db.doc(PATH).set(custodyDoc({
        childOverrides: [BABY],
        proposal: proposal(DAD, {childOverrides: OVERRIDES}),
      })));
    });

    it('lets an older build propose, although its set() drops the overrides', async () => {
      await seed(env, {[PATH]: custodyDoc({childOverrides: OVERRIDES})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertSucceeds(db.doc(PATH).set(custodyDoc({proposal: proposal(DAD)})));
    });

    it('refuses a proposal-only write that rewrites, clears or adds overrides', async () => {
      // A proposal write does not stamp its author and raises no banner: changing a child's
      // schedule through one would move that child in silence.
      await seed(env, {[PATH]: custodyDoc({childOverrides: OVERRIDES})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertFails(db.doc(PATH).update({proposal: proposal(DAD), childOverrides: [BABY]}));
      await assertFails(db.doc(PATH).update({proposal: proposal(DAD), childOverrides: []}));

      await seed(env, {[PATH]: custodyDoc({})});
      await assertFails(db.doc(PATH).update({proposal: proposal(DAD), childOverrides: OVERRIDES}));
    });

    it('lets a swap carry the overrides unchanged, and an older build\'s swap drop them', async () => {
      await seed(env, {[PATH]: custodyDoc({childOverrides: OVERRIDES})});
      const db = env.authenticatedContext(MOM).firestore();
      await assertSucceeds(db.doc(PATH).set(custodyDoc(Object.assign({childOverrides: OVERRIDES}, swap))));

      await seed(env, {[PATH]: custodyDoc({childOverrides: OVERRIDES})});
      await assertSucceeds(db.doc(PATH).set(custodyDoc(swap)));
    });

    it('refuses a swap write that changes, clears or adds overrides', async () => {
      // A SWAP stamp suppresses the banner, so an override riding on one would hand a child's
      // every day to one parent with nobody told.
      await seed(env, {[PATH]: custodyDoc({childOverrides: OVERRIDES})});
      const db = env.authenticatedContext(MOM).firestore();
      await assertFails(db.doc(PATH).update(Object.assign({childOverrides: [TEEN]}, swap)));
      await assertFails(db.doc(PATH).update(Object.assign({childOverrides: []}, swap)));

      await seed(env, {[PATH]: custodyDoc({})});
      await assertFails(db.doc(PATH).update(Object.assign({childOverrides: OVERRIDES}, swap)));
    });
  });

  describe('custody-pattern proposals (item 7)', () => {
    const proposal = (by) => ({
      modelType: 'WEEK_ON_WEEK_OFF',
      patternDays: 14,
      momDayIndices: [7, 8, 9, 10, 11, 12, 13],
      startDate: '2026-08-03',
      repeatYearly: true,
      proposedBy: by,
      proposedAt: '2026-08-24T10:00:00',
    });

    it('lets a participant put a proposal without stamping lastModifiedBy', async () => {
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(DAD).firestore();
      // A proposal-only write: the agreed pattern and lastModifiedBy are untouched.
      await assertSucceeds(db.doc(PATH).update({proposal: proposal(DAD)}));
    });

    it('refuses a proposal write that also rewrites the agreed pattern', async () => {
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertFails(db.doc(PATH).update({
        proposal: proposal(DAD),
        momDayIndices: [7, 8, 9, 10, 11, 12, 13],
      }));
    });

    it('lets the co-parent accept: a pattern write that stamps them as author', async () => {
      await seed(env, {[PATH]: custodyDoc({proposal: proposal(DAD)})});
      const db = env.authenticatedContext(MOM).firestore();
      await assertSucceeds(db.doc(PATH).update({
        momDayIndices: [7, 8, 9, 10, 11, 12, 13],
        lastModifiedBy: MOM,
        lastModifiedAt: '2026-08-24T11:00:00',
        proposal: null,
        lastDecision: {outcome: 'ACCEPTED', by: MOM, at: '2026-08-24T11:00:00',
          proposalAt: '2026-08-24T10:00:00'},
      }));
    });

    it('lets the co-parent decline: a proposal-only write clearing it', async () => {
      await seed(env, {[PATH]: custodyDoc({proposal: proposal(DAD)})});
      const db = env.authenticatedContext(MOM).firestore();
      await assertSucceeds(db.doc(PATH).update({
        proposal: null,
        lastDecision: {outcome: 'DECLINED', by: MOM, at: '2026-08-24T11:00:00',
          proposalAt: '2026-08-24T10:00:00'},
      }));
    });

    it('refuses a stranger touching the proposal', async () => {
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(STRANGER).firestore();
      await assertFails(db.doc(PATH).update({proposal: proposal(STRANGER)}));
    });

    describe('what is said about a proposal is the caller\'s own (security audit, December 2026)', () => {
      const decision = (by, outcome, proposalAt) => ({
        outcome, by, at: '2026-08-24T11:00:00', proposalAt, note: 'A note nobody wrote',
      });

      it('refuses a proposal credited to the co-parent, which the caller could then accept', async () => {
        await seed(env, {[PATH]: custodyDoc({})});
        const mom = env.authenticatedContext(MOM).firestore();
        await assertFails(mom.doc(PATH).update({proposal: proposal(DAD)}));
        await assertFails(mom.doc(PATH).set(custodyDoc({proposal: proposal(DAD)})));
      });

      it('refuses the proposer recording the co-parent\'s answer to their own proposal', async () => {
        await seed(env, {[PATH]: custodyDoc({proposal: proposal(DAD)})});
        const dad = env.authenticatedContext(DAD).firestore();
        await assertFails(dad.doc(PATH).update({
          proposal: null, lastDecision: decision(MOM, 'DECLINED', '2026-08-24T10:00:00'),
        }));
        await assertFails(dad.doc(PATH).update({
          proposal: null, lastDecision: decision(DAD, 'ACCEPTED', '2026-08-24T10:00:00'),
        }));
      });

      it('refuses rewriting a decision once the proposal is gone', async () => {
        await seed(env, {[PATH]: custodyDoc({
          lastDecision: decision(MOM, 'DECLINED', '2026-08-24T10:00:00'),
        })});
        const dad = env.authenticatedContext(DAD).firestore();
        await assertFails(dad.doc(PATH).update({
          lastDecision: decision(MOM, 'ACCEPTED', '2026-08-24T10:00:00'),
        }));
        const mom = env.authenticatedContext(MOM).firestore();
        await assertFails(mom.doc(PATH).update({
          lastDecision: decision(MOM, 'ACCEPTED', '2026-08-24T10:00:00'),
        }));
      });

      it('refuses a decision that names another proposal or leaves this one standing', async () => {
        await seed(env, {[PATH]: custodyDoc({proposal: proposal(DAD)})});
        const mom = env.authenticatedContext(MOM).firestore();
        await assertFails(mom.doc(PATH).update({
          proposal: null, lastDecision: decision(MOM, 'DECLINED', '2026-01-01T10:00:00'),
        }));
        await assertFails(mom.doc(PATH).update({
          lastDecision: decision(MOM, 'DECLINED', '2026-08-24T10:00:00'),
        }));
      });

      it('still lets the proposer withdraw, which records no decision', async () => {
        await seed(env, {[PATH]: custodyDoc({
          proposal: proposal(DAD),
          lastDecision: decision(MOM, 'DECLINED', '2026-08-20T10:00:00'),
        })});
        const dad = env.authenticatedContext(DAD).firestore();
        await assertSucceeds(dad.doc(PATH).update({proposal: null}));
      });
    });

    it('refuses a pattern rewrite disguised under a proposal accept without stamping the author',
        async () => {
          await seed(env, {[PATH]: custodyDoc({proposal: proposal(DAD)})});
          const db = env.authenticatedContext(MOM).firestore();
          // Changing the model must stamp lastModifiedBy; leaving MOM's own... here the doc's
          // author is MOM already, so stamping DAD (not the caller) must fail.
          await assertFails(db.doc(PATH).update({
            momDayIndices: [1, 2, 3],
            lastModifiedBy: DAD,
          }));
        });
  });

  describe('parenting-plan citation (MON-21)', () => {
    // A proposal built from an agreed parenting-plan answer names it in a top-level key beside
    // the `proposal` sub-map: "p1|<questionId>|<16 hex chars of SHA-256>". A citation, never a
    // parse — the reader's phone re-hashes the plan to say whether it still says the same thing.
    const CITATION = 'p1|care_weekday|0123456789abcdef';
    const DATE = '2026-09-05';
    const proposal = (by) => ({
      modelType: 'WEEK_ON_WEEK_OFF',
      patternDays: 14,
      momDayIndices: [7, 8, 9, 10, 11, 12, 13],
      startDate: '2026-08-03',
      repeatYearly: true,
      proposedBy: by,
      proposedAt: '2026-08-24T10:00:00',
    });
    const cited = (by) => ({proposal: proposal(by), proposalPlanCitation: CITATION});
    const swap = {
      dayOverrides: {[DATE]: pendingSwap(MOM, 'dad')},
      lastModifiedBy: MOM,
      lastModifiedKind: 'SWAP',
      lastSwapDate: DATE,
    };

    it('lets a proposer attach a citation to their proposal, by update and by set()', async () => {
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertSucceeds(db.doc(PATH).update(cited(DAD)));

      await seed(env, {[PATH]: custodyDoc({})});
      // What `FirestoreCustodyDataSource.setCustody` actually sends: the whole document.
      await assertSucceeds(db.doc(PATH).set(custodyDoc(cited(DAD))));
    });

    it('still lets an older build propose with no citation at all', async () => {
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertSucceeds(db.doc(PATH).set(custodyDoc({proposal: proposal(DAD)})));
    });

    it('refuses a citation longer than 128 characters', async () => {
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertFails(db.doc(PATH).update({
        proposal: proposal(DAD),
        proposalPlanCitation: 'p1|care_weekday|' + 'a'.repeat(120),
      }));
    });

    it('refuses a citation that is not a string', async () => {
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertFails(db.doc(PATH).update({proposal: proposal(DAD), proposalPlanCitation: 42}));
      await assertFails(db.doc(PATH).update({
        proposal: proposal(DAD),
        proposalPlanCitation: {questionId: 'care_weekday'},
      }));
    });

    it('refuses a citation with no proposal beside it', async () => {
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(DAD).firestore();
      await assertFails(db.doc(PATH).update({proposalPlanCitation: CITATION}));
    });

    it('refuses the co-parent re-attributing somebody else\'s proposal to the plan', async () => {
      await seed(env, {[PATH]: custodyDoc({proposal: proposal(DAD)})});
      const db = env.authenticatedContext(MOM).firestore();
      await assertFails(db.doc(PATH).update({proposalPlanCitation: CITATION}));
    });

    it('refuses a cited proposal written in the co-parent\'s name', async () => {
      // The citation is only ever the proposer's to set: a write that names somebody else as the
      // proposer cannot carry one, new or changed.
      await seed(env, {[PATH]: custodyDoc({})});
      const db = env.authenticatedContext(MOM).firestore();
      await assertFails(db.doc(PATH).update(cited(DAD)));
    });

    it('lets the co-parent decline, clearing the citation with the proposal', async () => {
      await seed(env, {[PATH]: custodyDoc(cited(DAD))});
      const db = env.authenticatedContext(MOM).firestore();
      await assertSucceeds(db.doc(PATH).set(custodyDoc({
        lastDecision: {outcome: 'DECLINED', by: MOM, at: '2026-08-24T11:00:00',
          proposalAt: '2026-08-24T10:00:00'},
      })));
    });

    it('refuses a decline that leaves the citation behind with no proposal', async () => {
      await seed(env, {[PATH]: custodyDoc(cited(DAD))});
      const db = env.authenticatedContext(MOM).firestore();
      await assertFails(db.doc(PATH).set(custodyDoc({
        proposalPlanCitation: CITATION,
        lastDecision: {outcome: 'DECLINED', by: MOM, at: '2026-08-24T11:00:00',
          proposalAt: '2026-08-24T10:00:00'},
      })));
    });

    it('lets the proposer withdraw, clearing both', async () => {
      await seed(env, {[PATH]: custodyDoc(cited(DAD))});
      const db = env.authenticatedContext(DAD).firestore();
      await assertSucceeds(db.doc(PATH).set(custodyDoc({})));
    });

    it('lets the co-parent accept: the pattern write clears the citation', async () => {
      await seed(env, {[PATH]: custodyDoc(cited(DAD))});
      const db = env.authenticatedContext(MOM).firestore();
      await assertSucceeds(db.doc(PATH).set(custodyDoc({
        momDayIndices: [7, 8, 9, 10, 11, 12, 13],
        lastModifiedBy: MOM,
        lastModifiedAt: '2026-08-24T11:00:00',
        lastDecision: {outcome: 'ACCEPTED', by: MOM, at: '2026-08-24T11:00:00',
          proposalAt: '2026-08-24T10:00:00'},
      })));
    });

    it('lets a swap carry the citation unchanged, and an older build\'s swap drop it', async () => {
      await seed(env, {[PATH]: custodyDoc(cited(DAD))});
      const db = env.authenticatedContext(MOM).firestore();
      await assertSucceeds(db.doc(PATH).set(custodyDoc(Object.assign({}, cited(DAD), swap))));

      await seed(env, {[PATH]: custodyDoc(cited(DAD))});
      await assertSucceeds(db.doc(PATH).set(custodyDoc(Object.assign({proposal: proposal(DAD)}, swap))));
    });

    it('refuses a swap write that changes the citation', async () => {
      await seed(env, {[PATH]: custodyDoc(cited(DAD))});
      const db = env.authenticatedContext(DAD).firestore();
      const dadSwap = Object.assign({}, swap, {
        dayOverrides: {[DATE]: pendingSwap(DAD, 'mom')},
        lastModifiedBy: DAD,
      });
      await assertFails(db.doc(PATH).set(custodyDoc(Object.assign(
          {proposal: proposal(DAD), proposalPlanCitation: 'p1|holidays_school|fedcba9876543210'},
          dadSwap))));
    });

    it('refuses a create that plants an oversized citation', async () => {
      const db = env.authenticatedContext(MOM).firestore();
      await assertFails(db.doc(PATH).set(custodyDoc({
        proposal: proposal(MOM),
        proposalPlanCitation: 'x'.repeat(200),
      })));
    });
  });
});
