/**
 * Part 1d — the `conversations` and `messages` blocks (chat).
 *
 * Shapes come from `MessageRepositoryImpl`. Conversation membership is immutable after
 * creation, and a message may only ever have its `isRead` flag flipped by a participant.
 */

const {
  CURRENT_RULES, testEnv, seed, assertSucceeds, assertFails,
} = require('../harness');

const PROJECT = 'demo-coplanly-chat';
const ALICE = 'alice-uid';
const BOB = 'bob-uid';
const CAROL = 'carol-uid';

/**
 * The canonical conversation id for [ALICE, BOB], computed by hand the same way
 * `firestore.rules`' `canonicalPairId` and Kotlin's `ConversationKey.of` both do:
 * sort the pair, join with `__`. 'alice-uid' < 'bob-uid', so this is 'alice-uid__bob-uid'.
 *
 * This literal is the drift pin: `ConversationKeyTest` (Kotlin) asserts
 * `ConversationKey.of("alice-uid", "bob-uid")` equals this same string. If either side's
 * formula ever changes, one of the two pins breaks — the two derivations cannot silently
 * disagree with each other.
 */
const CANONICAL_ID = `${ALICE}__${BOB}`;

const PAIRED_USERS = {
  'users/alice-uid': {name: 'Alice', email: 'a@x.test', partnerId: BOB},
  'users/bob-uid': {name: 'Bob', email: 'b@x.test', partnerId: ALICE},
  'users/carol-uid': {name: 'Carol', email: 'c@x.test', partnerId: ''},
};

/**
 * Builds a conversation document as `MessageRepositoryImpl.createConversation` writes it.
 *
 * @param {!Object} overrides Fields to override on the default document.
 * @return {!Object} The document data.
 */
function conversationDoc(overrides) {
  return Object.assign({
    id: 'conv-1',
    participants: [ALICE, BOB],
    title: 'Co-parent chat',
    unreadCount: 0,
    createdAt: '2026-08-01T10:00:00',
  }, overrides);
}

/**
 * Builds a message document as `MessageRepositoryImpl.sendMessage` writes it.
 *
 * @param {!Object} overrides Fields to override on the default document.
 * @return {!Object} The document data.
 */
function messageDoc(overrides) {
  return Object.assign({
    id: 'msg-1',
    conversationId: 'conv-1',
    senderId: ALICE,
    senderName: 'Alice',
    content: 'Pickup at six?',
    // Epoch millis, as every current build writes it; evaluated per document, so "now".
    timestamp: Date.now(),
    messageType: 'TEXT',
    attachments: [],
    isRead: false,
    replyToMessageId: '',
  }, overrides);
}

describe('Part 1d: conversations', () => {
  let env;

  before(async () => {
    env = await testEnv(PROJECT, CURRENT_RULES);
  });

  beforeEach(async () => {
    await env.clearFirestore();
    await seed(env, PAIRED_USERS);
  });

  it('lets a paired parent create the 1:1 thread under the pair\'s own id', async () => {
    // The shape `ensureConversation` writes: `ConversationKey.of` as the id, the two uids sorted.
    const db = env.authenticatedContext(ALICE).firestore();
    await assertSucceeds(db.doc(`conversations/${CANONICAL_ID}`).set(
        conversationDoc({id: CANONICAL_ID}), {merge: true}));
  });

  it('refuses a thread for the pair under any other id', async () => {
    // A look-alike nobody else's phone observes — the destination the message-hiding attack
    // needed, and a thread one parent could keep talking into alone.
    const db = env.authenticatedContext(ALICE).firestore();
    await assertFails(db.doc('conversations/conv-1').set(conversationDoc({})));
    await assertFails(db.doc(`conversations/${CANONICAL_ID}x`).set(conversationDoc({})));
  });

  it('refuses the pair\'s id with the participants out of order', async () => {
    const db = env.authenticatedContext(ALICE).firestore();
    await assertFails(db.doc(`conversations/${CANONICAL_ID}`)
        .set(conversationDoc({participants: [BOB, ALICE]})));
  });

  it('refuses squatting another pair\'s id with the caller\'s own participants', async () => {
    // Alice is paired with Bob; she must not be able to create `bob__carol` naming herself, which
    // would turn Bob and Carol's own first write into a refused update for ever.
    await seed(env, {
      'users/bob-uid': {name: 'Bob', email: 'b@x.test', partnerIds: [ALICE, CAROL]},
      'users/carol-uid': {name: 'Carol', email: 'c@x.test', partnerId: BOB},
    });
    const db = env.authenticatedContext(ALICE).firestore();
    await assertFails(db.doc(`conversations/${BOB}__${CAROL}`).set(conversationDoc({})));
  });

  it('denies creating a thread the caller is not part of', async () => {
    const db = env.authenticatedContext(CAROL).firestore();
    await assertFails(db.doc('conversations/conv-1').set(conversationDoc({})));
  });

  it('denies creating a thread with an unpaired counterpart', async () => {
    const db = env.authenticatedContext(ALICE).firestore();
    await assertFails(db.doc('conversations/conv-1')
        .set(conversationDoc({participants: [ALICE, CAROL]})));
  });

  it('denies a group thread of three', async () => {
    const db = env.authenticatedContext(ALICE).firestore();
    await assertFails(db.doc('conversations/conv-1')
        .set(conversationDoc({participants: [ALICE, BOB, CAROL]})));
  });

  it('lets participants read, and denies outsiders', async () => {
    await seed(env, {'conversations/conv-1': conversationDoc({})});
    await assertSucceeds(
        env.authenticatedContext(BOB).firestore().doc('conversations/conv-1').get());
    await assertFails(
        env.authenticatedContext(CAROL).firestore().doc('conversations/conv-1').get());
  });

  it('serves the participants query the conversation list runs', async () => {
    await seed(env, {'conversations/conv-1': conversationDoc({})});
    const db = env.authenticatedContext(BOB).firestore();
    await assertSucceeds(db.collection('conversations')
        .where('participants', 'array-contains', BOB).get());
  });

  it('lets a participant update the thread metadata', async () => {
    await seed(env, {'conversations/conv-1': conversationDoc({})});
    const db = env.authenticatedContext(BOB).firestore();
    await assertSucceeds(db.doc('conversations/conv-1').update({unreadCount: 3}));
  });

  it('denies changing the participant list (membership is immutable)', async () => {
    await seed(env, {'conversations/conv-1': conversationDoc({})});
    const db = env.authenticatedContext(ALICE).firestore();
    await assertFails(db.doc('conversations/conv-1').update({participants: [ALICE, CAROL]}));
  });

  it('denies adding a third participant', async () => {
    await seed(env, {'conversations/conv-1': conversationDoc({})});
    const db = env.authenticatedContext(ALICE).firestore();
    await assertFails(
        db.doc('conversations/conv-1').update({participants: [ALICE, BOB, CAROL]}));
  });

  it('denies reordering the participant list', async () => {
    // The rule compares the list by value, so order counts. Documented here so a
    // future client that rebuilds the list in a different order is not a surprise.
    await seed(env, {'conversations/conv-1': conversationDoc({})});
    const db = env.authenticatedContext(ALICE).firestore();
    await assertFails(db.doc('conversations/conv-1').update({participants: [BOB, ALICE]}));
  });

  it('denies deletes outright', async () => {
    await seed(env, {'conversations/conv-1': conversationDoc({})});
    await assertFails(
        env.authenticatedContext(ALICE).firestore().doc('conversations/conv-1').delete());
  });
});

describe('Part 1d: messages', () => {
  let env;

  before(async () => {
    env = await testEnv(PROJECT, CURRENT_RULES);
  });

  beforeEach(async () => {
    await env.clearFirestore();
    await seed(env, Object.assign({
      'conversations/conv-1': conversationDoc({}),
    }, PAIRED_USERS));
  });

  it('lets a participant send as themselves', async () => {
    const db = env.authenticatedContext(ALICE).firestore();
    await assertSucceeds(db.doc('messages/msg-1').set(messageDoc({})));
  });

  it('denies sending under somebody else name', async () => {
    const db = env.authenticatedContext(BOB).firestore();
    await assertFails(db.doc('messages/msg-1').set(messageDoc({})));
  });

  it('denies an outsider sending into the thread', async () => {
    const db = env.authenticatedContext(CAROL).firestore();
    await assertFails(db.doc('messages/msg-1').set(messageDoc({senderId: CAROL})));
  });

  it('lets a participant post an announcement carrying its activity payload', async () => {
    // No rule change was needed - `create` does not enumerate keys - which is why this is
    // pinned rather than assumed.
    const db = env.authenticatedContext(ALICE).firestore();
    await assertSucceeds(db.doc('messages/msg-1').set(messageDoc({
      messageType: 'ACTIVITY',
      content: 'New expense: School trip',
      activity: {
        kind: 'EXPENSE_ADDED',
        entityType: 'EXPENSE',
        entityId: 'x1',
        title: 'School trip',
      },
    })));
  });

  // MON-23. A chat attachment travels as a reference string in the `attachments` list the
  // message already had (`ChatAttachmentCodec`), so no field is added and an older build sees
  // the content fallback. The bytes are Storage's business; this pins that the reference is
  // accepted as written and that the list stays bounded.
  it('lets a participant send a message carrying an attachment reference', async () => {
    const db = env.authenticatedContext(ALICE).firestore();
    const ref = 'att1|chat_attachments/conv-1/msg-1/report.pdf|application/pdf|2048|' +
      'a'.repeat(64) + '|report.pdf';
    await assertSucceeds(db.doc('messages/msg-1').set(messageDoc({
      content: 'report.pdf',
      attachments: [ref],
    })));
  });

  it('refuses a message carrying more than ten attachment entries', async () => {
    const db = env.authenticatedContext(ALICE).firestore();
    await assertFails(db.doc('messages/msg-1').set(messageDoc({
      attachments: Array.from({length: 11}, (_, i) => `att1|x/${i}`),
    })));
  });

  it('refuses an announcement forged as coming from the co-parent', async () => {
    // `senderId == request.auth.uid` already covers this, and it matters more now: a card the
    // reader renders themselves looks exactly as trustworthy as one the app wrote, so a forged
    // sender would be a forged fact rather than a forged sentence.
    const db = env.authenticatedContext(BOB).firestore();
    await assertFails(db.doc('messages/msg-1').set(messageDoc({
      senderId: ALICE,
      messageType: 'ACTIVITY',
      activity: {
        kind: 'EVENT_DELETED',
        entityType: 'EVENT',
        entityId: 'e1',
        title: 'Football',
      },
    })));
  });

  it('accepts a message timed now, or written offline days ago and sent now', async () => {
    const db = env.authenticatedContext(ALICE).firestore();
    await assertSucceeds(db.doc('messages/msg-1').set(messageDoc({timestamp: Date.now()})));
    await assertSucceeds(db.doc('messages/msg-2').set(
        messageDoc({id: 'msg-2', timestamp: Date.now() - 3 * 24 * 60 * 60 * 1000})));
  });

  it('refuses a message backdated by more than thirty days, or dated ahead', async () => {
    // The export prints the sender's time in date order: a message posted today "a month ago"
    // would sit in the record beside what the other parent wrote then.
    const db = env.authenticatedContext(ALICE).firestore();
    await assertFails(db.doc('messages/msg-1').set(
        messageDoc({timestamp: Date.now() - 31 * 24 * 60 * 60 * 1000})));
    await assertFails(db.doc('messages/msg-1').set(
        messageDoc({timestamp: Date.now() + 60 * 60 * 1000})));
  });

  it('refuses a timestamp that is not a number, which no bound reached', async () => {
    // Security audit, December 2026: the ISO string a build before schema 13 wrote went through
    // unbounded, and the readers still parse one into the time the export prints.
    const db = env.authenticatedContext(ALICE).firestore();
    await assertFails(db.doc('messages/msg-1').set(messageDoc({timestamp: '2026-08-01T10:05:00'})));
    const missing = messageDoc({});
    delete missing.timestamp;
    await assertFails(db.doc('messages/msg-1').set(missing));
  });

  it('refuses a message under a server id, which the request clocks write with set()', async () => {
    const db = env.authenticatedContext(ALICE).firestore();
    await assertFails(db.doc('messages/srv_unanswered_clock-1').set(messageDoc({id: 'srv_unanswered_clock-1'})));
  });

  it('still accepts a retried send of a message that already landed', async () => {
    // The outbox re-sends with `set()` when it never heard back; an identical write is no change.
    const db = env.authenticatedContext(ALICE).firestore();
    const doc = messageDoc({timestamp: Date.now()});
    await assertSucceeds(db.doc('messages/msg-1').set(doc));
    await assertSucceeds(db.doc('messages/msg-1').set(doc));
  });

  it('denies sending once the pairing behind the thread has ended', async () => {
    // Unpair keeps the thread for its history; it must not keep the writing. An ex-partner
    // who could still post had exactly the channel the notification_queue rule closed,
    // reopened through chat — and the server pushed it to the other parent's lock screen.
    await seed(env, {
      'users/alice-uid': {name: 'Alice', email: 'a@x.test', partnerId: ''},
      'users/bob-uid': {name: 'Bob', email: 'b@x.test', partnerId: ''},
    });
    const db = env.authenticatedContext(ALICE).firestore();
    await assertFails(db.doc('messages/msg-2').set(messageDoc({id: 'msg-2'})));
  });

  it('still lets a participant read the history after the pairing has ended', async () => {
    await seed(env, {
      'messages/msg-1': messageDoc({}),
      'users/alice-uid': {name: 'Alice', email: 'a@x.test', partnerId: ''},
      'users/bob-uid': {name: 'Bob', email: 'b@x.test', partnerId: ''},
    });
    await assertSucceeds(env.authenticatedContext(ALICE).firestore().doc('messages/msg-1').get());
  });

  it('denies sending into a conversation that does not exist', async () => {
    const db = env.authenticatedContext(ALICE).firestore();
    await assertFails(db.doc('messages/msg-1').set(messageDoc({conversationId: 'nope'})));
  });

  it('lets participants read, and denies outsiders', async () => {
    await seed(env, {'messages/msg-1': messageDoc({})});
    await assertSucceeds(
        env.authenticatedContext(BOB).firestore().doc('messages/msg-1').get());
    await assertFails(
        env.authenticatedContext(CAROL).firestore().doc('messages/msg-1').get());
  });

  it('serves the conversationId query the chat screen runs', async () => {
    await seed(env, {'messages/msg-1': messageDoc({})});
    const db = env.authenticatedContext(BOB).firestore();
    await assertSucceeds(
        db.collection('messages').where('conversationId', '==', 'conv-1').get());
  });

  describe('update is restricted to the isRead flag', () => {
    beforeEach(async () => {
      await seed(env, {'messages/msg-1': messageDoc({})});
    });

    it('lets the recipient flip isRead', async () => {
      const db = env.authenticatedContext(BOB).firestore();
      await assertSucceeds(db.doc('messages/msg-1').update({isRead: true}));
    });

    it('lets the sender flip isRead too', async () => {
      const db = env.authenticatedContext(ALICE).firestore();
      await assertSucceeds(db.doc('messages/msg-1').update({isRead: true}));
    });

    it('denies editing the content', async () => {
      const db = env.authenticatedContext(ALICE).firestore();
      await assertFails(db.doc('messages/msg-1').update({content: 'rewritten'}));
    });

    it('denies smuggling a content edit alongside isRead', async () => {
      const db = env.authenticatedContext(BOB).firestore();
      await assertFails(
          db.doc('messages/msg-1').update({isRead: true, content: 'rewritten'}));
    });

    it('denies swapping the attachments after sending', async () => {
      const db = env.authenticatedContext(ALICE).firestore();
      await assertFails(db.doc('messages/msg-1').update({attachments: ['att1|elsewhere']}));
    });

    it('denies reassigning the sender', async () => {
      const db = env.authenticatedContext(BOB).firestore();
      await assertFails(db.doc('messages/msg-1').update({senderId: BOB}));
    });

    // Moving a message to another conversation is not blanket-denied any more — the
    // legacy-conversation merge (Task 5) needs it, gated by `canRepointMessage`. What it is
    // restricted to (only the canonical conversation for the pair, denied for anything else,
    // including a look-alike with the same two participants) is the full subject of the
    // dedicated describe block below; folded in here rather than duplicated.

    it('denies an outsider flipping isRead', async () => {
      const db = env.authenticatedContext(CAROL).firestore();
      await assertFails(db.doc('messages/msg-1').update({isRead: true}));
    });
  });

  describe('conversationId re-point is restricted to the canonical conversation (Task 5)', () => {
    beforeEach(async () => {
      await seed(env, {
        'messages/msg-1': messageDoc({}),
        // The one legitimate destination: the canonical conversation for [ALICE, BOB].
        [`conversations/${CANONICAL_ID}`]:
            conversationDoc({id: CANONICAL_ID, participants: [ALICE, BOB]}),
        // A look-alike: the exact same two participants, but not the canonical id — as if a
        // participant created a second thread nobody else observes. This is the shape of the
        // message-hiding attack this rule exists to close; see the dedicated test below.
        'conversations/hidden-1': conversationDoc({id: 'hidden-1', participants: [ALICE, BOB]}),
        // A conversation the caller belongs to, but with a different partner entirely.
        'conversations/conv-3': conversationDoc({id: 'conv-3', participants: [ALICE, CAROL]}),
        // A conversation the caller does not belong to at all.
        'conversations/conv-4': conversationDoc({id: 'conv-4', participants: [BOB, CAROL]}),
      });
    });

    it('computes the same canonical id Kotlin\'s ConversationKey.of does for the pair',
        async () => {
          // This is the drift pin's Rules-side half — see CANONICAL_ID's comment. If
          // `canonicalPairId` in firestore.rules ever stops matching
          // `ConversationKey.of`'s sorted-join formula, this literal string stops being the
          // conversation the rule actually computes, and this assertion fails.
          const db = env.authenticatedContext(ALICE).firestore();
          await assertSucceeds(db.doc('messages/msg-1').update({conversationId: CANONICAL_ID}));
        });

    it('lets the other participant re-point into the canonical conversation too', async () => {
      const db = env.authenticatedContext(BOB).firestore();
      await assertSucceeds(db.doc('messages/msg-1').update({conversationId: CANONICAL_ID}));
    });

    it('denies smuggling a second field alongside the re-point', async () => {
      const db = env.authenticatedContext(ALICE).firestore();
      await assertFails(
          db.doc('messages/msg-1').update({conversationId: CANONICAL_ID, isRead: true}));
    });

    it('denies smuggling a content edit alongside the re-point', async () => {
      const db = env.authenticatedContext(ALICE).firestore();
      await assertFails(
          db.doc('messages/msg-1').update({conversationId: CANONICAL_ID, content: 'rewritten'}));
    });

    it('denies the message-hiding attack: re-pointing into a same-participants ' +
        'conversation that is not canonical', async () => {
      // The exact attack this rule was tightened to close: Alice (or Bob) could otherwise
      // create a second [ALICE, BOB] conversation nobody else's device ever observes, then
      // move the other parent's message into it — removing it from the shared thread in
      // every way that matters, even though `messages` states `allow delete: if false`.
      const db = env.authenticatedContext(ALICE).firestore();
      await assertFails(db.doc('messages/msg-1').update({conversationId: 'hidden-1'}));
    });

    it('denies the same attack run by the other participant', async () => {
      const db = env.authenticatedContext(BOB).firestore();
      await assertFails(db.doc('messages/msg-1').update({conversationId: 'hidden-1'}));
    });

    it('denies re-pointing into a conversation with a different pair, even one the caller ' +
        'belongs to', async () => {
      const db = env.authenticatedContext(ALICE).firestore();
      await assertFails(db.doc('messages/msg-1').update({conversationId: 'conv-3'}));
    });

    it('denies re-pointing into a conversation the caller is not part of at all', async () => {
      const db = env.authenticatedContext(ALICE).firestore();
      await assertFails(db.doc('messages/msg-1').update({conversationId: 'conv-4'}));
    });

    it('denies re-pointing into an arbitrary id that happens not to exist', async () => {
      // Existence of the destination is not what the rule checks any more — only whether it
      // equals the canonical id — so this is denied for the same reason as 'conv-3'/'conv-4'
      // above (it is simply not that string), not because of a missing-document check.
      const db = env.authenticatedContext(ALICE).firestore();
      await assertFails(db.doc('messages/msg-1').update({conversationId: 'conv-nope'}));
    });

    it('denies an outsider re-pointing a message they cannot even read', async () => {
      const db = env.authenticatedContext(CAROL).firestore();
      await assertFails(db.doc('messages/msg-1').update({conversationId: CANONICAL_ID}));
    });
  });

  it('denies deletes outright', async () => {
    await seed(env, {'messages/msg-1': messageDoc({})});
    await assertFails(
        env.authenticatedContext(ALICE).firestore().doc('messages/msg-1').delete());
  });
});

/**
 * GDPR review, September 2026: when a parent deletes their account, `deleteAccount` keeps the 1:1
 * thread for the parent who remains for thirty days — so they can read and export it — marked
 * with `retainedUntilMillis`, `departedUid` and `departedName`. Bob's profile is gone, so there is
 * no pairing left; what these pin is that Alice can still read, that nobody can write into it any
 * more, and that the marks are the server's alone.
 */
describe('a thread kept after the co-parent deleted their account', () => {
  let env;
  const KEPT = conversationDoc({
    id: CANONICAL_ID,
    participants: [ALICE, BOB],
    retainedUntilMillis: Date.parse('2026-10-25T10:00:00Z'),
    departedUid: BOB,
    departedName: 'Bob',
  });

  before(async () => {
    env = await testEnv(PROJECT, CURRENT_RULES);
  });

  beforeEach(async () => {
    await env.clearFirestore();
    // Bob's profile is deleted with his account; Alice's no longer names him.
    await seed(env, {
      'users/alice-uid': {name: 'Alice', email: 'a@x.test', partnerId: ''},
      'users/carol-uid': {name: 'Carol', email: 'c@x.test', partnerId: ''},
      [`conversations/${CANONICAL_ID}`]: KEPT,
      'messages/msg-1': messageDoc({conversationId: CANONICAL_ID, senderId: BOB, senderName: 'Bob'}),
      'messages/msg-2': messageDoc({id: 'msg-2', conversationId: CANONICAL_ID}),
    });
  });

  it('lets the parent who remains read the thread and its messages', async () => {
    const db = env.authenticatedContext(ALICE).firestore();
    await assertSucceeds(db.doc(`conversations/${CANONICAL_ID}`).get());
    await assertSucceeds(db.doc('messages/msg-1').get());
    await assertSucceeds(db.collection('messages')
        .where('conversationId', '==', CANONICAL_ID).get());
  });

  it('serves the kept-threads query the app runs to find it', async () => {
    const db = env.authenticatedContext(ALICE).firestore();
    await assertSucceeds(db.collection('conversations')
        .where('participants', 'array-contains', ALICE)
        .where('retainedUntilMillis', '>', 0).get());
  });

  it('denies a stranger the thread and its messages', async () => {
    const db = env.authenticatedContext(CAROL).firestore();
    await assertFails(db.doc(`conversations/${CANONICAL_ID}`).get());
    await assertFails(db.doc('messages/msg-1').get());
    await assertFails(db.collection('conversations')
        .where('participants', 'array-contains', ALICE)
        .where('retainedUntilMillis', '>', 0).get());
  });

  it('takes no new message from anybody', async () => {
    await assertFails(env.authenticatedContext(ALICE).firestore().doc('messages/msg-3')
        .set(messageDoc({id: 'msg-3', conversationId: CANONICAL_ID})));
    await assertFails(env.authenticatedContext(BOB).firestore().doc('messages/msg-4')
        .set(messageDoc({id: 'msg-4', conversationId: CANONICAL_ID, senderId: BOB})));
  });

  it('refuses a message into a marked thread even while the pairing is still live', async () => {
    // The marks alone close the thread, whatever `isPartnerOf` answers: a deletion that marked the
    // thread before its unpair finished must not leave a window in which the thread takes messages.
    await seed(env, {
      'users/alice-uid': {name: 'Alice', email: 'a@x.test', partnerId: BOB},
      'users/bob-uid': {name: 'Bob', email: 'b@x.test', partnerId: ALICE},
    });
    await assertFails(env.authenticatedContext(ALICE).firestore().doc('messages/msg-5')
        .set(messageDoc({id: 'msg-5', conversationId: CANONICAL_ID})));
  });

  it('still lets the parent who remains mark it read', async () => {
    const db = env.authenticatedContext(ALICE).firestore();
    await assertSucceeds(db.doc(`conversations/${CANONICAL_ID}`)
        .update({[`lastReadAt.${ALICE}`]: Date.parse('2026-09-26T10:00:00Z')}));
    await assertSucceeds(db.doc('messages/msg-1').update({isRead: true}));
  });

  it('refuses a client moving, removing or adding any of the three marks', async () => {
    const db = env.authenticatedContext(ALICE).firestore();
    const ref = db.doc(`conversations/${CANONICAL_ID}`);
    await assertFails(ref.update({retainedUntilMillis: Date.parse('2030-01-01T00:00:00Z')}));
    await assertFails(ref.update({departedUid: ALICE}));
    await assertFails(ref.update({departedName: 'Somebody else'}));
    // Removing the marks would turn the thread back into one that takes messages.
    await assertFails(ref.set({participants: [ALICE, BOB], title: 'Co-parent chat'}));
  });

  it('refuses the marks on an ordinary thread, and on a new one', async () => {
    await seed(env, {
      'users/alice-uid': {name: 'Alice', email: 'a@x.test', partnerId: CAROL},
      'users/carol-uid': {name: 'Carol', email: 'c@x.test', partnerId: ALICE},
      'conversations/conv-ac': conversationDoc({id: 'conv-ac', participants: [ALICE, CAROL]}),
    });
    const db = env.authenticatedContext(ALICE).firestore();
    await assertFails(db.doc('conversations/conv-ac')
        .update({departedUid: CAROL, retainedUntilMillis: Date.parse('2026-10-25T10:00:00Z')}));
    const pairId = [ALICE, CAROL].sort().join('__');
    await assertFails(db.doc(`conversations/${pairId}`).set(conversationDoc({
      id: pairId,
      participants: [ALICE, CAROL],
      retainedUntilMillis: Date.parse('2026-10-25T10:00:00Z'),
    })));
    // The control: the same new thread without the mark is created.
    await assertSucceeds(db.doc(`conversations/${pairId}`).set(conversationDoc({
      id: pairId,
      participants: [ALICE, CAROL],
    })));
  });
});
