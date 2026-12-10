/**
 * Firebase Cloud Functions для CoParently
 *
 * Обрабатывает отправку push-уведомлений при создании записей в notification_queue
 */

const functions = require('firebase-functions/v1');
const admin = require('firebase-admin');
const util = require('util');
// The sentinels and `Timestamp` come from the modular entry point, never through
// `admin.firestore.FieldValue`. They are the same classes — `instanceof` against either holds, so
// the tests are unaffected — but the Functions emulator wraps `firebase-admin` in a proxy that
// hands out `admin.firestore` as a *bound copy* of the function, and a bound function carries none
// of the original's static properties. Under the emulator `admin.firestore.FieldValue` was
// therefore `undefined`, and `acceptPairingInvitation` died with "Cannot read properties of
// undefined (reading 'arrayUnion')" — found the first time anything ran the callable end to end
// (`tools/e2e/pairing-smoke.js`). Production never saw it, because production has no proxy.
const {FieldValue, FieldPath, Timestamp} = require('firebase-admin/firestore');
const exportReceipts = require('./export-receipts');
const recordPhotos = require('./record-photos');
const aiAssist = require('./ai-assist');
const redeemGuard = require('./redeem-guard');
const appleAuth = require('./apple-auth');
const billing = require('./billing');
const trialNotices = require('./trial-notices');
const inactiveAccounts = require('./inactive-accounts');
const playApi = require('./play-api');

/**
 * Where every function here runs. The European Union, because the payloads are a family's own —
 * chat text on its way to a push, a child's medical profile changing, an account being deleted —
 * and keeping them inside the EEA means no transfer to a third country is needed to process them
 * (GDPR Chapter V; `docs/legal/LEGAL-REVIEW-2026-09.md` L-3). Frankfurt, as the nearest region to
 * the Czech families the app is written for. 1st-generation triggers are not tied to the
 * Firestore database's location, so this holds whatever that is.
 *
 * The app (`FUNCTIONS_REGION` in `shared-data`'s `di/koin/FunctionsRegion.kt`), `web/verify/`, the
 * e2e smoke and the web tests name the same region; change them together.
 */
const FUNCTIONS_REGION = 'europe-west3';
const regional = functions.region(FUNCTIONS_REGION);


// Инициализация Firebase Admin SDK
admin.initializeApp();

/**
 * Cloud Function для отправки push-уведомлений.
 * Триггерится при создании нового документа в коллекции notification_queue.
 *
 * Структура документа notification_queue:
 * {
 *   targetUserId: string,
 *   data: {
 *     title: string,
 *     body: string,
 *     type: string (optional),
 *     eventId: string (optional),
 *     childInfoId: string (optional)
 *   },
 *   status: 'pending' | 'sent' | 'failed',
 *   createdAt: timestamp,
 *   sentAt: timestamp (optional),
 *   error: string (optional)
 * }
 */
/**
 * Builds the FCM message for a queued notification.
 *
 * Data-only: no top-level `notification` block. A message carrying one is auto-displayed
 * by the OS from the system tray whenever the app is backgrounded or killed, and FCM never
 * calls the app's onMessageReceived in that case — so the app's own notification-building
 * code (deep links, icon, per-type notification id) would only ever run while the app
 * happens to be in the foreground. A data-only message with android.priority 'high' is
 * delivered to onMessageReceived uniformly in all three app states, so the client always
 * decides how to render it. title/body therefore live in `data`.
 *
 * FCM requires every `data` value to be a string and rejects the whole message otherwise, so
 * every value is coerced here and an absent key becomes '' rather than the string 'undefined'.
 *
 * **The payload no longer carries the notification's text** (SEC-3). It carries a `type` and the
 * few names that type needs; the receiving device writes the sentence from its own string
 * resources, in the reader's language, and drops a `type` it has no wording for. The `title` and
 * `body` defaults this used to inject are gone with that — they encoded a contract in which the
 * sender wrote what the other parent's lock screen would say. `type` keeps its 'general'
 * fallback, which is now a value no client composes and every client therefore discards: the
 * right outcome for a payload that arrived malformed.
 *
 * @param {string} token The recipient's FCM registration token.
 * @param {Object} data The queued `data` payload.
 * @return {Object} A message ready for `admin.messaging().send`.
 */
function buildFcmMessage(token, data) {
  const payload = data || {};
  const stringified = Object.keys(payload).reduce((acc, key) => {
    acc[key] = payload[key] === null || payload[key] === undefined ?
      '' :
      String(payload[key]);
    return acc;
  }, {});

  const messageData = Object.assign(
      {
        type: 'general',
        eventId: '',
        childInfoId: '',
      },
      stringified,
      // A present-but-empty type must still fall back to 'general', matching the
      // previous `notificationData.data.type || 'general'` behaviour.
      stringified.type ? {} : {type: 'general'},
  );

  return {
    token: token,
    data: messageData,
    android: {
      priority: 'high',
    },
    apns: apnsAlertFor(messageData),
  };
}

/** The alert an iPhone shows when its notification extension cannot word a push (design §7.2). */
const APNS_FALLBACK_TITLE = 'CoPlanly';
const APNS_FALLBACK_BODY = 'You have a new update in CoPlanly.';

/**
 * The pairing pushes share one collapse id, so on an iPhone a removal replaces an acceptance (and
 * the other way round), as Android's `PushNotifier` replaces one with the other under its single
 * `PAIRING_NOTIFICATION_ID`.
 */
const APNS_PAIRING_TYPES = new Set(['pairing_accepted', 'pairing_removed']);
const APNS_PAIRING_COLLAPSE_ID = 'pairing';

/** The longest `apns-collapse-id` APNs accepts, in bytes. */
const APNS_COLLAPSE_ID_MAX_BYTES = 64;

/**
 * The `apns` block of a push (iPhone phase 4 part C, design §7.2). A data-only push is not
 * reliably delivered to an iPhone in the background, so every message is also an alert with
 * `mutable-content: 1`: the phone's Notification Service Extension replaces its text with the
 * sentence it words from `data` in the reader's language, and drops a push for another account.
 * When the extension fails or runs out of time, iOS shows this alert as it is — a fixed, neutral,
 * English text decided here, never by a client and never from the payload (SEC-3, item 15).
 *
 * The thread id and the collapse id play the role of Android's tray id (`PushNotifier`): a chat
 * message is grouped and replaced per conversation, a chat card per entity, the two pairing pushes
 * by one another, and every other push is grouped by its type and kept. Android ignores the
 * block, so its delivery is unchanged.
 *
 * @param {!Object<string, string>} data The message's stringified `data`, type already defaulted.
 * @return {!Object} The `apns` block.
 */
function apnsAlertFor(data) {
  const isChat = data.type === 'chat_message';
  const conversationId = isChat ? data.conversationId || '' : '';
  const entityId = isChat ? data.activityEntityId || '' : '';
  let collapseId = '';
  if (entityId) collapseId = `card_${entityId}`;
  else if (conversationId) collapseId = conversationId;
  else if (APNS_PAIRING_TYPES.has(data.type)) collapseId = APNS_PAIRING_COLLAPSE_ID;
  const headers = {'apns-push-type': 'alert'};
  if (collapseId) headers['apns-collapse-id'] = truncateToBytes(collapseId, APNS_COLLAPSE_ID_MAX_BYTES);
  return {
    payload: {
      aps: {
        'alert': {title: APNS_FALLBACK_TITLE, body: APNS_FALLBACK_BODY},
        'mutable-content': 1,
        'thread-id': conversationId || data.type,
      },
    },
    headers,
  };
}

/**
 * [text] cut to at most [maxBytes] bytes of UTF-8, never inside a character.
 *
 * @param {string} text The text.
 * @param {number} maxBytes The limit.
 * @return {string} The text, or its longest prefix that fits.
 */
function truncateToBytes(text, maxBytes) {
  let out = '';
  for (const ch of text) {
    if (Buffer.byteLength(out + ch) > maxBytes) break;
    out += ch;
  }
  return out;
}

exports.buildFcmMessage = buildFcmMessage;

exports.sendNotification = regional.firestore
    .document('notification_queue/{notificationId}')
    .onCreate(async (snap, context) => {
      const notificationId = context.params.notificationId;
      const notificationData = snap.data();

      console.log(`Processing notification ${notificationId} for user ${notificationData.targetUserId}`);

      try {
      // Получаем FCM токен целевого пользователя
        const userDoc = await admin.firestore()
            .collection('users')
            .doc(notificationData.targetUserId)
            .get();

        if (!userDoc.exists) {
          throw new Error(`User ${notificationData.targetUserId} not found`);
        }

        const userData = userDoc.data();
        const fcmToken = userData.fcmToken;

        if (!fcmToken) {
          console.log(`User ${notificationData.targetUserId} has no FCM token. Skipping notification.`);
          await snap.ref.update({
            status: 'skipped',
            error: 'No FCM token',
            sentAt: FieldValue.serverTimestamp(),
          });
          return null;
        }

        // The addressee rides along in the data. A token identifies a *device*, and the device
        // may since have signed in as somebody else: the receiving service compares this with
        // the signed-in uid and drops a push meant for the previous user rather than showing
        // their co-parent's chat on the lock screen of whoever holds the phone now.
        const message = buildFcmMessage(fcmToken, Object.assign(
            {}, notificationData.data, {targetUserId: notificationData.targetUserId}));

        // Отправка уведомления
        const response = await admin.messaging().send(message);
        console.log(`Successfully sent notification ${notificationId}:`, response);

        // Обновление статуса в базе данных
        await snap.ref.update({
          status: 'sent',
          sentAt: FieldValue.serverTimestamp(),
          messageId: response,
        });

        return response;
      } catch (error) {
        console.error(`Error sending notification ${notificationId}:`, error);

        // Обновление статуса с ошибкой
        await snap.ref.update({
          status: 'failed',
          error: error.message,
          sentAt: FieldValue.serverTimestamp(),
        });

        // Повторная попытка для определенных ошибок
        if (error.code === 'messaging/registration-token-not-registered') {
          console.log(`FCM token for user ${notificationData.targetUserId} is invalid. Clearing token.`);
          // Очищаем недействительный токен
          await admin.firestore()
              .collection('users')
              .doc(notificationData.targetUserId)
              .update({
                fcmToken: FieldValue.delete(),
              });
        }

        throw error;
      }
    });

/**
 * Cloud Function для очистки старых уведомлений.
 * Запускается каждый день в 2:00 по UTC.
 * Удаляет уведомления старше 30 дней.
 */
exports.cleanupOldNotifications = regional.pubsub
    .schedule('0 2 * * *')
    .timeZone('UTC')
    .onRun(async (context) => {
      const thirtyDaysAgo = new Date();
      thirtyDaysAgo.setDate(thirtyDaysAgo.getDate() - 30);

      console.log(`Cleaning up notifications older than ${thirtyDaysAgo.toISOString()}`);

      // Two shapes of `createdAt`, so two queries: the Cloud Functions in this file stamp a
      // server `Timestamp`, while a client enqueue (`FcmService.queueNotificationForUser`)
      // writes epoch millis. A `<` on a Timestamp matches only Timestamps, so the millis rows —
      // every client-sent push, which is most of them — were never cleaned and the queue grew
      // without bound.
      const queue = admin.firestore().collection('notification_queue');
      const [byTimestamp, byMillis] = await Promise.all([
        queue.where('createdAt', '<', Timestamp.fromDate(thirtyDaysAgo)).get(),
        queue.where('createdAt', '<', thirtyDaysAgo.getTime()).get(),
      ]);
      const oldNotificationsQuery = {docs: byTimestamp.docs.concat(byMillis.docs)};

      // Chunk the deletes: Firestore rejects a batch of more than 500 operations, so a single
      // batch over every stale notification threw INVALID_ARGUMENT once the backlog crossed
      // 500 — after which the daily job failed permanently and the queue only grew. The other
      // batch loops in this file (guest sweep, unpair revocation) already cap at 400; match
      // them.
      const CLEANUP_BATCH_LIMIT = 400;
      let count = 0;
      let batch = admin.firestore().batch();
      let pending = 0;

      for (const doc of oldNotificationsQuery.docs) {
        batch.delete(doc.ref);
        pending++;
        count++;
        if (pending === CLEANUP_BATCH_LIMIT) {
          await batch.commit();
          batch = admin.firestore().batch();
          pending = 0;
        }
      }

      if (pending > 0) {
        await batch.commit();
      }

      console.log(count > 0 ?
        `Deleted ${count} old notifications` :
        'No old notifications to delete');

      return null;
    });

// The legacy push triggers `onEventCreated` (events onCreate) and `onChildInfoUpdated`
// (child_info onUpdate) were removed (September 2026). Each queued a push with English `title`
// and `body` text carrying the author's e-mail address, addressed to `users/{author}.partnerId` —
// since M-4 the co-parent of whichever family the author happened to be showing, not the family
// the record belongs to — and fired on every write, school-import events included, which the
// client deliberately writes quietly (item 35). The client already says the same things in typed
// pushes: an event saved and uploaded is announced by its chat activity card (pushed by
// `notifyOfChatMessage`), an upload the sync carries up queues `event_created` or
// `child_info_updated` from `SyncService`. The deployed functions must be deleted by hand, since
// a deploy does not remove a function that is no longer exported — see functions/README.md.

const eventRevisions = require('./event-revisions');

exports.recordServerRevisionImpl = eventRevisions.recordServerRevisionImpl;

/**
 * Records a revision of an event write that no phone recorded (MON-4, docs/DESIGN-court-record.md
 * §11). An older build saves events without writing `event_versions`, and the events rule cannot
 * demand a revision without refusing that build's every edit; this closes the gap from the
 * server's side. What is recorded, when a write is skipped, and how the export avoids printing a
 * write twice is `event-revisions.js`'s file comment.
 *
 * Never throws: a revision that could not be written is logged, and the event write it describes
 * has already landed — failing here would only make Functions retry into the same error.
 */
exports.recordServerEventRevision = regional.firestore
    .document('events/{eventId}')
    .onWrite(async (change, context) => {
      const eventId = context.params.eventId;
      try {
        const outcome = await eventRevisions.recordServerRevisionImpl(admin.firestore(), {
          eventId,
          before: change.before.exists ? change.before.data() : null,
          after: change.after.exists ? change.after.data() : null,
          updateTime: change.after.exists ? change.after.updateTime : null,
        }, {serverTimestamp: () => FieldValue.serverTimestamp()});
        if (outcome.recorded) {
          console.log(`Server revision ${outcome.id} recorded (${outcome.reason})`);
        }
      } catch (err) {
        console.error(`recordServerEventRevision failed for ${eventId}`, err);
      }
      return null;
    });

// Email invitations were removed (owner decision, August 2026). Sharing a code — by QR, by the
// share sheet, or read out loud — is the whole invitation story now, and the share message
// carries a Play Store link for a recipient who does not have the app yet.
//
// What went with them: the SendGrid client, the invitation email itself, and the
// `invitations/{id}` onCreate trigger that sent it. `EmailDelivery` went too; nothing records a
// delivery outcome any more because nothing delivers. The deployed `sendEmailInvitation`
// function was deleted from production in the same change rather than left orphaned — a trigger
// live in the project but absent from this file is the exact gap that cost a day on the OAuth
// clients.
//
// `toEmail` survives on the invitation document. Guest and friend invitations still write it as
// an empty string, `acceptPairingInvitation` still reads it to match an invitation addressed to
// the caller, and a co-parent on an older build may still hold one that was addressed by email.

/**
 * Refuses an invitation that `acceptPairingInvitation` must not redeem for this caller: another
 * kind of invitation, one no longer pending or expired, the caller's own, or one addressed to
 * somebody else.
 *
 * Shared by [acceptPairingInvitationImpl] and [previewPairingInvitationImpl], so the preview
 * refuses exactly what the accept would refuse — a confirmation naming somebody, followed by a
 * refusal, would be worse than no name at all.
 *
 * @param {!Object} invite The invitation document's data.
 * @param {string} acceptingUserId The caller's UID.
 * @param {string} acceptingEmail The caller's verified email, or ''.
 * @throws {functions.https.HttpsError} With a `reason` the client maps to a `PairingError`.
 */
function assertRedeemableCoParentInvite(invite, acceptingUserId, acceptingEmail) {
  // The dangerous direction of the two-callable split. A guest invitation redeemed here
  // would run `assignSlots` and write `partnerId` on both users, turning a grandmother into
  // a co-parent with a parent colour and a full view of the family. Refused outright rather
  // than downgraded: the client already knows which kind of code it holds in the ordinary
  // case, and the reason below tells it when it does not.
  if (invite.kind === GUEST_INVITATION) {
    throw new functions.https.HttpsError(
        'failed-precondition', 'This is a guest invitation, not a co-parent invitation',
        {reason: 'guest-invitation'});
  }
  // The same hazard for a friend invitation (item 16), and worse: a friend's grant is
  // read-only and expires, while `assignSlots` here would hand them a permanent parent slot,
  // the other parent's colour, and write access to the whole family. Absent `kind` still
  // means co-parent — only these two named kinds are refused.
  if (invite.kind === FRIEND_INVITATION) {
    throw new functions.https.HttpsError(
        'failed-precondition', 'This is a friend invitation, not a co-parent invitation',
        {reason: 'friend-invitation'});
  }
  // And for a professional invitation (MON-18): a mediator redeeming here would become a parent
  // of the family they were asked to observe, with a slot, a colour and write access to all of it.
  if (invite.kind === PROFESSIONAL_INVITATION) {
    throw new functions.https.HttpsError(
        'failed-precondition', 'This is a professional invitation, not a co-parent invitation',
        {reason: 'professional-invitation'});
  }
  if (invite.status !== 'pending') {
    throw new functions.https.HttpsError(
        'failed-precondition', 'Invitation is no longer pending',
        {reason: 'invitation-not-pending'});
  }
  if (typeof invite.expiresAt === 'number' && invite.expiresAt < Date.now()) {
    throw new functions.https.HttpsError(
        'failed-precondition', 'Invitation has expired',
        {reason: 'invitation-expired'});
  }
  if (invite.fromUserId === acceptingUserId) {
    throw new functions.https.HttpsError(
        'invalid-argument', 'You cannot accept your own invitation',
        {reason: 'self-pairing'});
  }
  if (invite.toEmail && invite.toEmail !== acceptingEmail) {
    throw new functions.https.HttpsError(
        'permission-denied', 'This invitation is addressed to somebody else',
        {reason: 'wrong-recipient'});
  }
}

/**
 * Body of the `acceptPairingInvitation` callable. Takes `db` as a parameter for the same
 * reason `unpairCoParentImpl` does: it is the only way to exercise the transaction and the
 * returned slot without a live Firestore.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} acceptingUserId The signed-in caller's UID.
 * @param {string} acceptingEmail The signed-in caller's email, or ''.
 * @param {{code: ?string, invitationId: ?string}} ref Exactly one identifier.
 * @return {Promise<{partnerId: string, role: string}>} The UID the caller is now paired
 *   with, and the parent slot (`assignSlots`) this device was just assigned — the client
 *   compares it to its own last-known slot to decide whether records created before pairing
 *   need re-stamping (see `ParentSlotMigrator` on the Android side).
 */
async function acceptPairingInvitationImpl(db, acceptingUserId, acceptingEmail, ref) {
  const inviteRef = await findInvitation(db, ref);
  const invite = (await inviteRef.get()).data();

  assertRedeemableCoParentInvite(invite, acceptingUserId, acceptingEmail);

  const inviterRef = db.collection('users').doc(invite.fromUserId);
  const accepterRef = db.collection('users').doc(acceptingUserId);
  const pairedAt = Date.now();

  // Hoisted out of the transaction closure so it is still in scope for the return
  // statement below — the client needs the accepter's new slot to know whether its own
  // records need re-stamping.
  let slots;

  await db.runTransaction(async (tx) => {
    const [inviterSnap, accepterSnap, inviteSnap] = await Promise.all([
      tx.get(inviterRef), tx.get(accepterRef), tx.get(inviteRef),
    ]);
    if (!inviterSnap.exists || !accepterSnap.exists) {
      throw new functions.https.HttpsError(
          'not-found', 'User profile missing', {reason: 'not-found'});
    }
    // Re-checked under the transaction, as the guest and friend paths already do: the read at
    // the top of this function is a plain `get()`, and two accounts redeeming the same code at
    // once both passed it. The second commit would then pair the inviter with a second person
    // on the strength of a code that had already been spent — an extra co-parent, with a
    // parent's access, that surviving the first one's unpair.
    if (!inviteSnap.exists || inviteSnap.data().status !== 'pending') {
      throw new functions.https.HttpsError(
          'failed-precondition', 'Invitation is no longer pending',
          {reason: 'invitation-not-pending'});
    }
    // Being paired is no longer a reason to refuse: a person may co-parent with more than one
    // other adult, and the second relationship is created exactly here. What is still refused
    // is a *repeat of this pair* — two people are one family, and a second `families/{id}`
    // between them is the same document, so accepting again would re-run `assignSlots` and
    // could flip the slots their whole history is stamped with.
    if (partnersOf(inviterSnap.data()).includes(acceptingUserId) ||
        partnersOf(accepterSnap.data()).includes(invite.fromUserId)) {
      throw new functions.https.HttpsError(
          'failed-precondition', 'You are already co-parenting with this person',
          {reason: 'already-paired'});
    }
    slots = slotsForPairing(inviterSnap.data(), accepterSnap.data());

    // The relationship itself, as a document. Its id is `FamilyKey.of` — the same string
    // `custody_models`, `family_settings` and `conversations` are already keyed by — and its
    // `members` array is what `firestore.rules` will read to answer "may this person see this
    // record" once a person can co-parent with more than one other person.
    //
    // Written here, as admin, and by no client ever: the membership *is* the grant, so a
    // create path open to clients would let anyone name themselves a member of any pair. The
    // same reasoning rules out keeping the list on `users/{uid}`, which its owner may write.
    // A new family never inherits an old share or layer (M8): leftovers of an earlier failed
    // cleanup sit at these deterministic ids. Accept refuses an already-paired pair above, so
    // this cannot touch a live family's sharing.
    deleteCalendarSharing(tx, db, custodyModelKey(invite.fromUserId, acceptingUserId),
        invite.fromUserId, acceptingUserId);

    tx.set(db.collection('families').doc(
        custodyModelKey(invite.fromUserId, acceptingUserId)), {
      members: [invite.fromUserId, acceptingUserId].sort(),
      // The slots the pair just agreed on, keyed by uid. The same two values written to
      // `users/{uid}.role` below, in the place they actually belong: a slot says "you are
      // parent 1 or parent 2 *in this pair*", so a person who co-parents with two others
      // holds two of them and one field on their profile cannot carry both. Written here as
      // admin and by no client, ever — a parent who could write their own slot would take the
      // co-parent's colour and re-point what `parentOwner` means across the whole calendar.
      slots: {
        [invite.fromUserId]: slots.inviterRole,
        [acceptingUserId]: slots.accepterRole,
      },
      // Each parent's own answer to "children, pets, or both", carried over from their
      // profile so the family starts out knowing what the two accounts already said. Unlike
      // `slots` this one is member-writable afterwards — for the caller's own key only —
      // because it decides which sections the app draws and nothing about whose records are
      // whose. An account that has never answered contributes `''`, which is not the same as
      // answering "neither": `FamilyKind.effective` reads an empty union as everything, so
      // silence never hides a section somebody was already using.
      //
      // The value keeps `users/{uid}.caresFor`'s exact stored form — the constant names
      // joined by `|`, which `FamilyKind.toStored` writes and `fromStored` reads — rather
      // than becoming an array here. One spelling of a `FamilyKind` set in the whole system:
      // a second one would be a second parser to keep in step with the enum.
      caresFor: {
        [invite.fromUserId]: storedKinds(inviterSnap.data().caresFor),
        [acceptingUserId]: storedKinds(accepterSnap.data().caresFor),
      },
      createdAt: pairedAt,
    });

    // `partnerIds` accumulates; `partnerId` is written only while it is still empty.
    //
    // Keeping the singular field pinned to the *first* co-parent is deliberate. It is what a
    // build that predates the array reads, and such a build can only cope with one
    // relationship — so it should keep showing the one it already knew rather than being
    // silently moved to a family it has never heard of. M-5 deletes the field.
    //
    // An unfinished revocation of the person being paired again goes too, on both sides: it names
    // a family that is live once more, and a later unpair from somebody else would resume it and
    // narrow this family's records (`unpairCoParentImpl` drops such an entry as well).
    // An inviter whose slot this pairing moved (`slotsForPairing`) is told so on their own
    // profile: their phone never called anything, and its next sync re-stamps the records it
    // stamped with the old slot, then removes the mark (`ParentSlotMigrator.adoptSlotMovedAtPairing`).
    tx.update(inviterRef, Object.assign({
      partnerIds: FieldValue.arrayUnion(acceptingUserId),
      partnerId: partnersOf(inviterSnap.data())[0] || acceptingUserId,
      pairedAt,
      role: slots.inviterRole,
    }, slots.inviterMoved ? {slotMovedAt: pairedAt} : {},
    pendingRevocationCleared(inviterSnap.data(), acceptingUserId)));
    tx.update(accepterRef, Object.assign({
      partnerIds: FieldValue.arrayUnion(invite.fromUserId),
      partnerId: partnersOf(accepterSnap.data())[0] || invite.fromUserId,
      pairedAt,
      // The family's slot, unless the accepter keeps their first family's on their profile.
      role: slots.accepterProfileRole || slots.accepterRole,
    }, pendingRevocationCleared(accepterSnap.data(), invite.fromUserId)));
    tx.update(inviteRef, {
      status: 'accepted',
      acceptedBy: acceptingUserId,
      acceptedAt: pairedAt,
    });
  });

  // The name only. The sentence around it is written by the receiving device, from its own
  // string resources, in the reader's language (SEC-3) — an English `title`/`body` written here
  // would reach a Czech parent in English, and would also be the shape that let a *client*
  // write whatever it liked. An empty name is fine: the app substitutes a translated
  // "your co-parent" for it.
  const accepterName = (await accepterRef.get()).data().name || '';
  await db.collection('notification_queue').add({
    targetUserId: invite.fromUserId,
    data: {
      type: 'pairing_accepted',
      actorName: accepterName,
      // The family the pairing just created (M-8): the inviter's tap switches to it, which is
      // where a parent with two families wants to land after the second one is made.
      familyId: custodyModelKey(invite.fromUserId, acceptingUserId),
    },
    status: 'pending',
    createdAt: FieldValue.serverTimestamp(),
  });

  // `role` is what the accepter's profile now says, which an older build applies; a slot that
  // differs in the new family is named apart, for the build that reads it from the family.
  return Object.assign({partnerId: invite.fromUserId, role: slots.accepterProfileRole || slots.accepterRole},
      slots.accepterProfileRole ? {familyRole: slots.accepterRole} : {});
}

exports.acceptPairingInvitationImpl = acceptPairingInvitationImpl;

/**
 * Stages, inside a transaction, the deletion of both parents' calendar shares and availability
 * layers for one family (M8). The ids are `familyId__ownerUid` (the rules bind them), so they
 * are deleted by id and a missing document is a no-op. Used when the family ends and when it
 * forms, so a share left behind by an earlier failed cleanup can never revive.
 *
 * @param {!Object} tx The Firestore transaction.
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} familyId The family's id.
 * @param {string} uidA One parent.
 * @param {string} uidB The other parent.
 */
function deleteCalendarSharing(tx, db, familyId, uidA, uidB) {
  for (const collection of ['calendar_shares', 'availability']) {
    for (const uid of [uidA, uidB]) {
      tx.delete(db.collection(collection).doc(`${familyId}__${uid}`));
    }
  }
}

/**
 * Accepts a pairing invitation identified either by its short code or by its
 * document id, and links the two parents.
 *
 * Runs server-side because linking writes BOTH user documents, and no Firestore
 * rule can grant a client write access to another user's profile without
 * granting it for every user.
 *
 * @param {{code?: string, invitationId?: string}} data Exactly one identifier.
 * @return {Promise<{partnerId: string, role: string}>} See [acceptPairingInvitationImpl].
 */
exports.acceptPairingInvitation = regional.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError('unauthenticated', 'Sign in first');
  }

  const code = data && data.code ? String(data.code).trim().toUpperCase() : null;
  const invitationId = data && data.invitationId ? String(data.invitationId) : null;

  if ((!code && !invitationId) || (code && invitationId)) {
    throw new functions.https.HttpsError(
        'invalid-argument',
        'Provide exactly one of code or invitationId',
    );
  }

  const db = admin.firestore();
  return redeemGuard.guardRedeem(db, context.auth.uid, () => acceptPairingInvitationImpl(
      db, context.auth.uid, verifiedEmailOf(context), {code, invitationId}), functions.https);
});

/** Previews one account may ask for per window, per function instance. */
const PAIRING_PREVIEW_RATE_LIMIT = 20;

/** The preview's rate-limit window. */
const PAIRING_PREVIEW_WINDOW_MS = 10 * 60 * 1000;

/**
 * The instance cap `previewPairingInvitation` is deployed with, which turns the per-instance
 * limiter into a bound on the service, as `exportReceipts.MAX_INSTANCES` does for its two.
 */
const PAIRING_PREVIEW_MAX_INSTANCES = 10;

const pairingPreviewLimiter = exportReceipts.rateLimiter(
    PAIRING_PREVIEW_RATE_LIMIT, PAIRING_PREVIEW_WINDOW_MS);

// The rule lives in `first-name.js`, which `request-clock-steps.js` shares.
const {previewFirstName} = require('./first-name');

exports.previewFirstName = previewFirstName;

/**
 * Body of the `previewPairingInvitation` callable: who sent this code, before the caller links.
 *
 * Beta testers did not know whose code they were entering, and the confirmation could only say
 * "the person who sent you this code". This answers with the inviter's first name and nothing
 * else — no uid, no email, no family — after the same refusals the accept would make, so a
 * confirmation that names somebody is one the accept can honour. It writes nothing: the
 * invitation stays pending and nobody is told.
 *
 * The caller's own profile is read only for the two refusals that depend on it (a repeat of the
 * pair, a slot the pairing would move); a caller with no profile yet is left to the accept, which
 * refuses it with its own reason.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} callerId The signed-in caller's UID.
 * @param {string} callerEmail The caller's verified email, or ''.
 * @param {{code: ?string, invitationId: ?string}} ref Exactly one identifier.
 * @return {Promise<{inviterName: string}>} The inviter's first name, '' when they have none.
 */
async function previewPairingInvitationImpl(db, callerId, callerEmail, ref) {
  const inviteRef = await findInvitation(db, ref);
  const invite = (await inviteRef.get()).data();
  assertRedeemableCoParentInvite(invite, callerId, callerEmail);

  const [inviterSnap, callerSnap] = await Promise.all([
    db.collection('users').doc(invite.fromUserId).get(),
    db.collection('users').doc(callerId).get(),
  ]);
  if (!inviterSnap.exists) {
    throw new functions.https.HttpsError(
        'not-found', 'User profile missing', {reason: 'not-found'});
  }
  if (callerSnap.exists) {
    if (partnersOf(inviterSnap.data()).includes(callerId) ||
        partnersOf(callerSnap.data()).includes(invite.fromUserId)) {
      throw new functions.https.HttpsError(
          'failed-precondition', 'You are already co-parenting with this person',
          {reason: 'already-paired'});
    }
    slotsForPairing(inviterSnap.data(), callerSnap.data());
  }
  return {inviterName: previewFirstName(inviterSnap.data().name)};
}

exports.previewPairingInvitationImpl = previewPairingInvitationImpl;

/**
 * Names the person behind a pairing code, so the app can ask "Link with Alice?" rather than
 * "Link with this code?" — see [previewPairingInvitationImpl].
 *
 * Signed-in callers only, by code only, and rate-limited per account: a valid code is a bearer
 * credential for a whole family, and a preview must not become a cheaper way to sweep codes than
 * the accept already is. A limited caller is refused without a reason; the app then asks without
 * a name and lets the accept decide, so the limit never stops a real parent from linking.
 *
 * @param {{code: string}} data The code as typed, scanned or carried by a link.
 * @return {Promise<{inviterName: string}>} See [previewPairingInvitationImpl].
 */
exports.previewPairingInvitation = regional
    .runWith({maxInstances: PAIRING_PREVIEW_MAX_INSTANCES})
    .https.onCall(async (data, context) => {
      if (!context.auth) {
        throw new functions.https.HttpsError('unauthenticated', 'Sign in first');
      }
      const code = data && data.code ? String(data.code).trim().toUpperCase() : null;
      if (!code) {
        throw new functions.https.HttpsError('invalid-argument', 'Provide a code');
      }
      if (!pairingPreviewLimiter.allow(context.auth.uid, Date.now())) {
        throw new functions.https.HttpsError('resource-exhausted', 'Too many previews; try again later');
      }
      const db = admin.firestore();
      return redeemGuard.guardRedeem(db, context.auth.uid, () => previewPairingInvitationImpl(
          db, context.auth.uid, verifiedEmailOf(context), {code, invitationId: null}), functions.https);
    });

/**
 * The `kind` marking an invitation as a guest invitation rather than a co-parent one.
 *
 * Absent means co-parent: every invitation written before guests existed carries no `kind`
 * at all, and those must keep pairing. So the guest path tests for this value explicitly and
 * the pairing path refuses only this value — neither treats "unrecognised" as its own.
 */
const GUEST_INVITATION = 'guest';
exports.GUEST_INVITATION = GUEST_INVITATION;

/**
 * Body of the `acceptGuestInvitation` callable — lets somebody read one child's record
 * without becoming a parent.
 *
 * **A deliberate second function rather than a branch in `acceptPairingInvitationImpl`.**
 * That one assigns parent slots and writes `partnerId` on two user documents; a `kind`
 * branch inside it is a mistake waiting for a tired evening, and the mistake's outcome is a
 * grandmother holding a parent slot and reading every event, expense and message in the
 * family. Two functions cannot be confused by accident, and `pairing-guard` above makes the
 * refusal explicit in the other direction too.
 *
 * What this writes, and nothing else: one entry in the child record's `guests` map, and the
 * guest's uid appended to that record's `sharedWith`. No user document is touched at all.
 *
 * The grant's end comes from the invitation (`guestExpiresAt`, epoch millis, chosen by the
 * parent when they made it) and must still be in the future — an invitation redeemed after
 * its window elapsed grants nothing. There is deliberately no fallback duration here: the
 * one default this feature must never have is "forever", and a server that quietly supplies
 * thirty days for a malformed invitation is a server that would also supply them for a
 * `guestExpiresAt` some future change forgets to write.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} acceptingUserId The signed-in caller's UID.
 * @param {string} acceptingEmail The signed-in caller's email, or ''.
 * @param {{code: ?string, invitationId: ?string}} ref Exactly one identifier.
 * @return {Promise<{childInfoId: string, expiresAtMillis: number}>} The record the caller may
 *   now read, and the instant their access ends.
 */
async function acceptGuestInvitationImpl(db, acceptingUserId, acceptingEmail, ref) {
  const inviteRef = await findInvitation(db, ref);
  const invite = (await inviteRef.get()).data();

  if (invite.kind !== GUEST_INVITATION) {
    throw new functions.https.HttpsError(
        'failed-precondition', 'This is not a guest invitation',
        {reason: 'not-a-guest-invitation'});
  }
  if (invite.status !== 'pending') {
    throw new functions.https.HttpsError(
        'failed-precondition', 'Invitation is no longer pending',
        {reason: 'invitation-not-pending'});
  }
  if (typeof invite.expiresAt === 'number' && invite.expiresAt < Date.now()) {
    throw new functions.https.HttpsError(
        'failed-precondition', 'Invitation has expired',
        {reason: 'invitation-expired'});
  }
  if (invite.fromUserId === acceptingUserId) {
    throw new functions.https.HttpsError(
        'invalid-argument', 'You cannot accept your own invitation',
        {reason: 'self-pairing'});
  }
  if (invite.toEmail && invite.toEmail !== acceptingEmail) {
    throw new functions.https.HttpsError(
        'permission-denied', 'This invitation is addressed to somebody else',
        {reason: 'wrong-recipient'});
  }

  const childInfoId = typeof invite.childInfoId === 'string' ? invite.childInfoId : '';
  if (!childInfoId) {
    throw new functions.https.HttpsError(
        'failed-precondition', 'Invitation names no child record',
        {reason: 'invitation-malformed'});
  }
  const expiresAtMillis = typeof invite.guestExpiresAt === 'number' ? invite.guestExpiresAt : 0;
  if (expiresAtMillis <= Date.now()) {
    throw new functions.https.HttpsError(
        'failed-precondition', 'This guest access has already ended',
        {reason: 'grant-expired'});
  }

  const childRef = db.collection('child_info').doc(childInfoId);
  const accepterRef = db.collection('users').doc(acceptingUserId);
  const grantedAtMillis = Date.now();
  // The record's family, read in the transaction below; `''` when it names none.
  let recordFamily = '';

  await db.runTransaction(async (tx) => {
    const [childSnap, inviteSnap] = await Promise.all([tx.get(childRef), tx.get(inviteRef)]);
    if (!childSnap.exists) {
      throw new functions.https.HttpsError(
          'not-found', 'Child record not found', {reason: 'not-found'});
    }
    // Re-read inside the transaction: two devices redeeming the same code at once would
    // otherwise both pass the check above and the second grant would overwrite the first,
    // silently moving somebody else's expiry.
    if (inviteSnap.data().status !== 'pending') {
      throw new functions.https.HttpsError(
          'failed-precondition', 'Invitation is no longer pending',
          {reason: 'invitation-not-pending'});
    }

    const child = childSnap.data();
    const sharedWith = Array.isArray(child.sharedWith) ? child.sharedWith : [];
    const guests = child.guests && typeof child.guests === 'object' ? child.guests : {};

    // The inviter must hold the record as a **parent**. Membership of `sharedWith` alone is
    // not enough: a guest is in it too, and a guest who can invite another guest is how a
    // thirty-day grant becomes permanent — each hand-off restarts the clock and no parent
    // ever sees who is really reading. Nothing stops a client writing an invitation that
    // names somebody else's child id either; the rules shape that document, and this is what
    // stops it meaning anything.
    //
    // **And of the record's own family, once it names one.** Being in `sharedWith` is not being a
    // parent of the child: a co-parent of the creator from *another* family can be there (the
    // item-38 leak put them there), and a guest they minted would outlive the repair that takes
    // them out. A record that names no family keeps the older test.
    recordFamily = isBlankFamilyId(child.familyId) ? '' : child.familyId;
    if (sharedWith.indexOf(invite.fromUserId) < 0 ||
        Object.prototype.hasOwnProperty.call(guests, invite.fromUserId) ||
        (recordFamily !== '' && partnerFromFamilyId(recordFamily, invite.fromUserId) === '')) {
      throw new functions.https.HttpsError(
          'permission-denied', 'The inviter cannot grant access to this record',
          {reason: 'inviter-not-entitled'});
    }
    // Inviting a child's guest is a paid action of the record's family (spec §4).
    if (recordFamily !== '') await assertFamilyEntitledImpl(db, recordFamily, Date.now());

    // Somebody who already reads this record gains nothing from a grant, and a co-parent who
    // took one would gain a trap: they would sit in `guests` while also being a parent in
    // `sharedWith`, and when the grant ran out `sweepExpiredGuests` would take a *parent* out
    // of the audience of their own child's record. The sweep declines to remove the creator
    // for exactly that reason, but it cannot recognise the other parent — this can.
    if (sharedWith.indexOf(acceptingUserId) >= 0) {
      throw new functions.https.HttpsError(
          'failed-precondition', 'You can already see this record',
          {reason: 'already-entitled'});
    }

    // Written whole rather than through a `guests.<uid>` field path so the read and the
    // write are the same transaction's view of the map — a dotted update would be a blind
    // write over whatever a concurrent revoke had just done.
    const nextGuests = Object.assign({}, guests, {
      [acceptingUserId]: {
        name: await guestName(accepterRef, acceptingEmail),
        grantedBy: invite.fromUserId,
        grantedAtMillis,
        expiresAtMillis,
      },
    });
    tx.update(childRef, {
      guests: nextGuests,
      sharedWith: sharedWith.indexOf(acceptingUserId) < 0 ?
        sharedWith.concat([acceptingUserId]) : sharedWith,
      // The sweep's range index (L-10). `maintainGuestExpiryIndex` would set it after the
      // write anyway; writing it here keeps the record consistent from the first commit.
      [GUEST_EXPIRY_INDEX_FIELD]: guestsMinExpiresAtMillis(nextGuests),
    });
    tx.update(inviteRef, {
      status: 'accepted',
      acceptedBy: acceptingUserId,
      acceptedAt: grantedAtMillis,
    });
  });

  // A type and a name, never a sentence (SEC-3, CLAUDE.md item 15): this used to send an English
  // `title`/`body`, the shape the client must never render. No build has wording for the type yet,
  // so the phone drops it; when one does, it writes the sentence in the reader's language. The
  // name is the profile's own, never the address `guestName` falls back to.
  await db.collection('notification_queue').add({
    targetUserId: invite.fromUserId,
    data: Object.assign({
      type: 'guest_accepted',
      actorName: await profileName(accepterRef),
    }, recordFamily !== '' ? {familyId: recordFamily} : {}),
    status: 'pending',
    createdAt: FieldValue.serverTimestamp(),
  });

  return {childInfoId, expiresAtMillis};
}

exports.acceptGuestInvitationImpl = acceptGuestInvitationImpl;

/**
 * A display name for the guest, never blank.
 *
 * `ChildInfoGuests.decode` on the Android side **drops a grant that has no name**, so a
 * blank here would be a guest the rules keep serving and the parent's screen cannot show —
 * access nobody can see to revoke. The email is the honest second choice; the constant is
 * the third only because a Firebase account with neither is possible (phone sign-in).
 *
 * @param {FirebaseFirestore.DocumentReference} accepterRef The guest's user document.
 * @param {string} acceptingEmail The signed-in caller's email, or ''.
 * @return {Promise<string>} A non-empty name.
 */
async function guestName(accepterRef, acceptingEmail) {
  const snap = await accepterRef.get();
  const stored = snap.exists && snap.data() ? snap.data().name : '';
  return (typeof stored === 'string' && stored.trim()) || acceptingEmail || 'Guest';
}

exports.guestName = guestName;

/**
 * The name a profile stores, trimmed, or `''` — never an address. What a push names somebody by:
 * the receiving phone substitutes its own translated fallback for a blank.
 *
 * @param {FirebaseFirestore.DocumentReference} userRef The user's document.
 * @return {Promise<string>} The stored name, or `''`.
 */
async function profileName(userRef) {
  const snap = await userRef.get();
  const stored = snap.exists && snap.data() ? snap.data().name : '';
  return typeof stored === 'string' ? stored.trim() : '';
}

/**
 * The accepter's avatar, as the one-key object to merge into a grant — `{}` when they have none.
 *
 * Returned as an object rather than a string so the caller never writes `photoUrl: undefined`,
 * which Firestore rejects outright. A Google sign-in puts the account's own picture in
 * `users/{uid}.profilePhotoUrl` (see `ProfileIdentity.resolvePhotoUrl` on the client); an
 * email/password account has none, and the reader's initial-letter fallback covers that.
 *
 * Copied into the grant for the same reason the name is: the parents' "who can see this" list
 * would otherwise need a second read of a document that is not theirs to read.
 *
 * @param {FirebaseFirestore.DocumentReference} accepterRef The accepter's user document.
 * @return {Promise<!Object>} `{photoUrl}` or an empty object.
 */
async function accepterPhoto(accepterRef) {
  const snap = await accepterRef.get();
  const stored = snap.exists && snap.data() ? snap.data().profilePhotoUrl : '';
  return typeof stored === 'string' && stored.trim() ? {photoUrl: stored} : {};
}

exports.accepterPhoto = accepterPhoto;

/**
 * Redeems a guest invitation identified either by its short code or by its document id.
 *
 * Runs server-side for the same reason the pairing callable does: it writes a child record
 * the caller cannot yet read, let alone write. The `child_info` update rule requires the
 * writer to already be in `sharedWith`, which the guest is not until this has run.
 *
 * @param {{code?: string, invitationId?: string}} data Exactly one identifier.
 * @return {Promise<{childInfoId: string, expiresAtMillis: number}>} See
 *   [acceptGuestInvitationImpl].
 */
exports.acceptGuestInvitation = regional.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError('unauthenticated', 'Sign in first');
  }

  const code = data && data.code ? String(data.code).trim().toUpperCase() : null;
  const invitationId = data && data.invitationId ? String(data.invitationId) : null;

  if ((!code && !invitationId) || (code && invitationId)) {
    throw new functions.https.HttpsError(
        'invalid-argument',
        'Provide exactly one of code or invitationId',
    );
  }

  const db = admin.firestore();
  return redeemGuard.guardRedeem(db, context.auth.uid, () => acceptGuestInvitationImpl(
      db, context.auth.uid, verifiedEmailOf(context), {code, invitationId}), functions.https);
});

/**
 * The `kind` marking an invitation as a **calendar friend** invitation (item 16).
 *
 * A third kind rather than a flag on the guest one: a guest opens exactly one child record, a
 * friend opens the whole calendar, and the two redemption paths write different documents. As
 * with `guest`, absent still means co-parent.
 */
const FRIEND_INVITATION = 'friend';
exports.FRIEND_INVITATION = FRIEND_INVITATION;

/**
 * The id of [friendUid]'s calendar-friend grant over [familyId] — `{familyId}__{friendUid}`
 * (L-5), the shape `professional_grants` uses and the one `isCalendarFriendOf` in firestore.rules
 * builds from the record's family and the caller. One document per family, so a friend admitted
 * by a second family holds a second grant instead of losing the first.
 *
 * @param {string} familyId `FamilyKey.of` the family's two parents.
 * @param {string} friendUid The friend's uid.
 * @return {string} The document id.
 */
function calendarFriendGrantId(familyId, friendUid) {
  return `${familyId}__${friendUid}`;
}

exports.calendarFriendGrantId = calendarFriendGrantId;

/**
 * What a grant stored under the pre-L-5 per-person id (`calendar_friends/{friendUid}`) becomes
 * under the per-family id, or null when it names no family that can be stated honestly.
 *
 * A legacy id is recognised by carrying no `__` — a Firebase uid never does, and every per-family
 * id does. The family comes from the stored `familyId`, else from `familyParents` (the two uids
 * sorted and joined, exactly as [backfillCalendarFriendFamilyIds] always stamped it); a grant
 * whose parents are not a pair names no family and is left for a person to decide, because
 * inventing one would grant access rather than withhold it.
 *
 * @param {string} docId The stored document id.
 * @param {!Object} data The stored document.
 * @return {?{id: string, data: !Object}} The re-keyed id and data, or null.
 */
function rekeyedLegacyCalendarFriendGrant(docId, data) {
  if (typeof docId !== 'string' || docId === '' || docId.includes('__')) return null;
  const parents = Array.isArray(data.familyParents) ? data.familyParents : [];
  if (parents.length !== 2 || parents[0] === parents[1] ||
      !parents.every((uid) => typeof uid === 'string' && uid !== '')) {
    return null;
  }
  const familyId = typeof data.familyId === 'string' && data.familyId !== '' ?
    data.familyId : custodyModelKey(parents[0], parents[1]);
  if (familyId !== custodyModelKey(parents[0], parents[1])) return null;
  return {
    id: calendarFriendGrantId(familyId, docId),
    data: Object.assign({}, data, {familyId, friendUid: docId}),
  };
}

exports.rekeyedLegacyCalendarFriendGrant = rekeyedLegacyCalendarFriendGrant;

/**
 * The two parents' first names, as a friend's grant carries them (phase 2): the friend's calendar
 * names whose day it is and who added an event, and a friend may not read `users/{uid}`. Each name
 * goes through [previewFirstName], so an address is never copied and a missing one is left out.
 *
 * @param {!Object<string, ?Object>} profilesByUid Each parent's stored profile, or null.
 * @return {?Object<string, string>} uid → first name, or null when neither has one to give.
 */
function grantParentNames(profilesByUid) {
  const names = {};
  for (const [uid, profile] of Object.entries(profilesByUid)) {
    const first = previewFirstName(profile && profile.name);
    if (first) names[uid] = first;
  }
  return Object.keys(names).length > 0 ? names : null;
}

exports.grantParentNames = grantParentNames;

/**
 * Body of the `acceptCalendarFriendInvitation` callable — lets a trusted third person read the
 * family's calendar without occupying a parent slot.
 *
 * A third function beside the pairing and guest ones, for the reason stated on
 * `acceptGuestInvitationImpl`: paths that grant different things must not be one `kind` branch
 * apart. This one writes one grant — `calendar_friends/{familyId}__{friendUid}` ([calendarFriendGrantId],
 * L-5) — and touches no user document, no event and no child record. **No event is ever rewritten
 * to admit a friend**: the events read rule consults this grant instead, so admitting or revoking
 * is one write rather than a fan-out over the family's whole history.
 *
 * **One grant per family.** A friend admitted by a second family gets a second document; the
 * first family's grant is not touched (before L-5 both lived at `calendar_friends/{friendUid}` and
 * the second redemption silently overwrote the first). Two housekeeping writes ride along: a
 * per-person grant from before L-5 is re-keyed to its own family ([rekeyedLegacyCalendarFriendGrant]),
 * and the friend's profile gate (`friend_profiles/{uid}.familyParents`) gains the new family's
 * parents, so both families can read who she is.
 *
 * The inviter must be a **paired parent** of the family the invitation names, linked from both
 * sides: that co-parent is the second uid the grant records, so a friend admitted by one parent can
 * read both parents' events — which is what "see the calendar" means for a family of two.
 *
 * The grant also carries the two parents' first names ([grantParentNames]) as they stood at
 * redemption: the friend reads no parent's profile, and her calendar has to say whose day it is.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} acceptingUserId The signed-in caller's UID.
 * @param {string} acceptingEmail The signed-in caller's email, or ''.
 * @param {{code: ?string, invitationId: ?string}} ref Exactly one identifier.
 * @return {Promise<{familyParents: !Array<string>, familyId: string,
 *   expiresAtMillis: number}>} The pair whose
 *   calendar the caller may now read, and the instant their access ends.
 */
async function acceptCalendarFriendInvitationImpl(db, acceptingUserId, acceptingEmail, ref) {
  const inviteRef = await findInvitation(db, ref);
  const invite = (await inviteRef.get()).data();

  if (invite.kind !== FRIEND_INVITATION) {
    throw new functions.https.HttpsError(
        'failed-precondition', 'This is not a friend invitation',
        {reason: 'not-a-friend-invitation'});
  }
  if (invite.status !== 'pending') {
    throw new functions.https.HttpsError(
        'failed-precondition', 'Invitation is no longer pending',
        {reason: 'invitation-not-pending'});
  }
  if (typeof invite.expiresAt === 'number' && invite.expiresAt < Date.now()) {
    throw new functions.https.HttpsError(
        'failed-precondition', 'Invitation has expired', {reason: 'invitation-expired'});
  }
  if (invite.fromUserId === acceptingUserId) {
    throw new functions.https.HttpsError(
        'invalid-argument', 'You cannot accept your own invitation', {reason: 'self-pairing'});
  }
  if (invite.toEmail && invite.toEmail !== acceptingEmail) {
    throw new functions.https.HttpsError(
        'permission-denied', 'This invitation is addressed to somebody else',
        {reason: 'wrong-recipient'});
  }

  // No fallback duration, for the reason the guest path states: the one default this must never
  // have is "forever".
  const expiresAtMillis = typeof invite.friendExpiresAt === 'number' ? invite.friendExpiresAt : 0;
  if (expiresAtMillis <= Date.now()) {
    throw new functions.https.HttpsError(
        'failed-precondition', 'This access has already ended', {reason: 'grant-expired'});
  }

  const inviterRef = db.collection('users').doc(invite.fromUserId);
  const accepterRef = db.collection('users').doc(acceptingUserId);
  // The per-person grant from before L-5, if this friend still holds one: re-keyed below so a
  // friend who redeems a second family's code keeps the first family rather than depending on
  // the operator's backfill having run.
  const legacyGrantRef = db.collection('calendar_friends').doc(acceptingUserId);
  const profileRef = db.collection('friend_profiles').doc(acceptingUserId);
  const grantedAtMillis = Date.now();
  let familyParents = [];
  let familyId = '';

  await db.runTransaction(async (tx) => {
    // Every read before any write, as a transaction requires.
    const [inviterSnap, inviteSnap, legacySnap, profileSnap] = await Promise.all([
      tx.get(inviterRef), tx.get(inviteRef), tx.get(legacyGrantRef), tx.get(profileRef),
    ]);
    // Re-read inside the transaction: two devices redeeming one code would otherwise both pass
    // the check above and the second grant would overwrite the first's expiry.
    if (inviteSnap.data().status !== 'pending') {
      throw new functions.https.HttpsError(
          'failed-precondition', 'Invitation is no longer pending',
          {reason: 'invitation-not-pending'});
    }
    const inviter = inviterSnap.exists ? inviterSnap.data() : null;
    // **Which of the inviter's families the friend is joining (M-6).** A person may co-parent
    // with more than one other adult, so "the inviter's co-parent" is no longer a single answer
    // and the grant has to name one family rather than one person.
    //
    // The invitation carries the family that was on screen when the code was generated. It is
    // never trusted as sent: the co-parent it names must still be one of the inviter's live
    // co-parents, checked against `partnersOf` inside this transaction. A stale id — the
    // relationship ended between generating the code and redeeming it — is **refused**, not
    // re-pointed: the inviter chose a family, and granting a friend a *different* household
    // (whichever one the inviter happens to be showing when the code is redeemed, days later)
    // is a disclosure nobody asked for. The same goes for an id that does not name the inviter.
    //
    // An invitation that names no family at all — what an older build generates — falls back to
    // the inviter's one co-parent, and **only while there is exactly one**. The fallback used to
    // be `users/{inviter}.partnerId`, which the server keeps on the *first* co-parent: a friend a
    // two-family parent meant for family B was granted family A's calendar, which A's other
    // parent never chose. With two families nothing says which one the friend was meant for, so
    // the code is refused (`ambiguous-family`) and the parent makes a new one; the rules now
    // refuse a friend invitation without a family, so only an older build's code reaches this.
    const livePartners = partnersOf(inviter);
    const namesFamily = typeof invite.familyId === 'string' && invite.familyId !== '';
    let partnerId = '';
    if (namesFamily) {
      const requestedPartner = partnerFromFamilyId(invite.familyId, invite.fromUserId);
      partnerId = requestedPartner && livePartners.includes(requestedPartner) ?
        requestedPartner : '';
    } else if (livePartners.length === 1) {
      partnerId = livePartners[0];
    } else if (livePartners.length > 1) {
      throw new functions.https.HttpsError(
          'failed-precondition', 'This invitation names no family; ask for a new code',
          {reason: 'ambiguous-family'});
    }
    if (!partnerId) {
      throw new functions.https.HttpsError(
          'failed-precondition', 'Only a paired parent can invite a friend',
          {reason: 'inviter-not-paired'});
    }
    // A parent must never end up in their own family's friend grant: they would read the
    // calendar through a door that expires, and a sweep would later "revoke" a parent.
    if (acceptingUserId === partnerId) {
      throw new functions.https.HttpsError(
          'failed-precondition', 'You are already a parent in this family',
          {reason: 'already-entitled'});
    }
    familyParents = [invite.fromUserId, partnerId].sort();
    familyId = custodyModelKey(invite.fromUserId, partnerId);
    // Admitting a family friend is a paid action of the family (spec §4).
    await assertFamilyEntitledImpl(db, familyId, Date.now());

    // A per-person grant from before L-5 over *another* family moves to its own per-family id,
    // unless a grant already stands there; one over this same family is simply superseded by the
    // grant written below. A lapsed one is only deleted — the sweep would have removed it anyway.
    const legacy = legacySnap.exists ?
      rekeyedLegacyCalendarFriendGrant(acceptingUserId, legacySnap.data() || {}) : null;
    const legacyLive = legacy !== null && legacy.id !== calendarFriendGrantId(familyId, acceptingUserId) &&
      typeof legacy.data.expiresAtMillis === 'number' && legacy.data.expiresAtMillis > Date.now();
    const legacyTargetRef = legacyLive ? db.collection('calendar_friends').doc(legacy.id) : null;
    const legacyTargetTaken = legacyTargetRef ? (await tx.get(legacyTargetRef)).exists : false;
    // The co-parent's name for the grant: the friend cannot read either parent's profile. The
    // same read proves the link from the other side too — an interrupted unpair can leave the
    // inviter naming a co-parent who no longer names them, and that family is not live.
    const partnerSnap = await tx.get(db.collection('users').doc(partnerId));
    if (!partnerSnap.exists || !partnersOf(partnerSnap.data()).includes(invite.fromUserId)) {
      throw new functions.https.HttpsError(
          'failed-precondition', 'Only a paired parent can invite a friend',
          {reason: 'inviter-not-paired'});
    }
    const parentNames = grantParentNames({
      [invite.fromUserId]: inviter,
      [partnerId]: partnerSnap.exists ? partnerSnap.data() : null,
    });

    const name = await guestName(accepterRef, acceptingEmail);
    const photo = await accepterPhoto(accepterRef);

    tx.set(db.collection('calendar_friends').doc(calendarFriendGrantId(familyId, acceptingUserId)),
        Object.assign({
          familyParents,
          // The field the events read rule keys on. `familyParents` alone answered "is the
          // creator one of my two parents", which is true of the *person* in both of their
          // families — see `isCalendarFriendOf` in firestore.rules for the calendar that leaked.
          familyId,
          // Repeats the id's second half, so the rule never has to trust the id alone and the
          // friend's own list query (`friendUid == me`) has a field to filter on.
          friendUid: acceptingUserId,
          name,
          grantedBy: invite.fromUserId,
          grantedAtMillis,
          expiresAtMillis,
        }, photo, parentNames ? {parentNames} : {}));
    // A legacy grant that names no family honestly is left where it is, as the backfill leaves
    // it: it admits nothing, and deciding what it meant is a person's call.
    if (legacy !== null) {
      if (legacyTargetRef && !legacyTargetTaken) {
        tx.set(legacyTargetRef, legacy.data);
      }
      tx.delete(legacyGrantRef);
    }
    // The friend's profile is read by the parents listed in its `familyParents`, which the
    // friend cannot change after creating it. A second family's parents are added here, so the
    // grandmother both families admitted is a name and a phone number to both, not only to the
    // first. Only ever widened, and only by the parents of a family that has just admitted her.
    if (profileSnap.exists) {
      const stored = Array.isArray((profileSnap.data() || {}).familyParents) ?
        profileSnap.data().familyParents : [];
      const widened = Array.from(new Set(stored.concat(familyParents)));
      if (widened.length !== stored.length) {
        tx.update(profileRef, {familyParents: widened});
      }
    }
    tx.update(inviteRef, {
      status: 'accepted', acceptedBy: acceptingUserId, acceptedAt: grantedAtMillis,
    });
  });

  // Both parents are told: a third person reading the family's calendar is a fact the parent who
  // did not send the invitation has as much right to know as the one who did.
  //
  // A type, the friend's profile name and the family — never a sentence (SEC-3, CLAUDE.md item
  // 15). This used to send an English `title`/`body` carrying the friend's verified e-mail
  // address. Builds from October 2026 word it and open the Family friends screen, where either
  // parent can end the access; older ones drop it.
  const actorName = await profileName(accepterRef);
  await Promise.all(familyParents.map((parentUid) =>
    db.collection('notification_queue').add({
      targetUserId: parentUid,
      data: {
        type: 'calendar_friend_accepted',
        actorName,
        familyId,
      },
      status: 'pending',
      createdAt: FieldValue.serverTimestamp(),
    })));

  return {familyParents, familyId, expiresAtMillis};
}

exports.acceptCalendarFriendInvitationImpl = acceptCalendarFriendInvitationImpl;

/**
 * Redeems a calendar-friend invitation identified either by its short code or by its id.
 *
 * Runs server-side because it must read the inviter's `users` document to prove they are a
 * paired parent — a document the caller cannot read until the grant it is deciding exists.
 *
 * @param {{code?: string, invitationId?: string}} data Exactly one identifier.
 * @return {Promise<{familyParents: !Array<string>, expiresAtMillis: number}>} See
 *   [acceptCalendarFriendInvitationImpl].
 */
exports.acceptCalendarFriendInvitation = regional.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError('unauthenticated', 'Sign in first');
  }

  const code = data && data.code ? String(data.code).trim().toUpperCase() : null;
  const invitationId = data && data.invitationId ? String(data.invitationId) : null;

  if ((!code && !invitationId) || (code && invitationId)) {
    throw new functions.https.HttpsError(
        'invalid-argument', 'Provide exactly one of code or invitationId');
  }

  const db = admin.firestore();
  return redeemGuard.guardRedeem(db, context.auth.uid, () => acceptCalendarFriendInvitationImpl(
      db, context.auth.uid, verifiedEmailOf(context), {code, invitationId}), functions.https);
});

/**
 * The `kind` marking an invitation as a **professional** invitation (MON-18): a mediator, lawyer,
 * guardian ad litem or therapist admitted to read one family's calendar, parenting plan and
 * custody schedule.
 *
 * A fourth kind rather than a flag on the friend one, because the two grants differ in the one
 * property that matters most: a friend is let in by either parent, a professional by **both**.
 * As with the other kinds, absent still means co-parent, and every other callable refuses this
 * value by name.
 */
const PROFESSIONAL_INVITATION = 'professional';
exports.PROFESSIONAL_INVITATION = PROFESSIONAL_INVITATION;

/**
 * The longest a professional grant may run, in days. The same ceiling is
 * `professionalMaxMillis()` in firestore.rules and `ProfessionalGrantPolicy.MAX_DURATION_DAYS` on
 * the client. A mediation is weeks, a custody case a few months; a grant that outlives the
 * reason for it is exactly what "always expiring" is there to prevent.
 */
const PROFESSIONAL_MAX_DAYS = 180;
exports.PROFESSIONAL_MAX_DAYS = PROFESSIONAL_MAX_DAYS;

/** One day, in millis. */
const DAY_MILLIS = 24 * 60 * 60 * 1000;

/** The professions a grant may name. A label for the parents' list, never a permission. */
const PROFESSIONAL_ROLES = ['mediator', 'lawyer', 'guardian_ad_litem', 'therapist', 'other'];
exports.PROFESSIONAL_ROLES = PROFESSIONAL_ROLES;

/**
 * The id of a professional grant: the family, then the professional. The rule builds the same
 * string from the record's `familyId` and the caller's uid, so it reads the grant in one `get()`.
 *
 * @param {string} familyId `FamilyKey.of` the two parents.
 * @param {string} proUid The professional's uid.
 * @return {string} The document id.
 */
function professionalGrantId(familyId, proUid) {
  return `${familyId}__${proUid}`;
}

exports.professionalGrantId = professionalGrantId;

/**
 * Body of the `acceptProfessionalInvitation` callable — the **fourth** redemption path, beside
 * pairing, guest and calendar friend (MON-18).
 *
 * Separate for the reason `acceptGuestInvitationImpl` gives: paths that grant different things
 * must not be one `kind` branch apart. This one writes exactly one document,
 * `professional_grants/{familyId}__{proUid}`, and touches no user, no event and no child record.
 *
 * **The grant it writes opens nothing yet.** It records the inviting parent's consent — making the
 * invitation *is* that parent's yes — and the other parent's key is missing until they add it from
 * their own phone; the rules admit a read only once `consents` holds both. That is why both
 * parents are told, and the push says consent is needed rather than that access began.
 *
 * Four checks the client cannot be trusted with:
 * - the family named on the invitation must still be a **live** pairing, seen from both sides — no
 *   fallback to the family on screen, unlike the friend path, because no older build writes this
 *   kind without a family;
 * - the accepter must not be a parent of that family;
 * - the role must be one of [PROFESSIONAL_ROLES];
 * - the end is clamped to [PROFESSIONAL_MAX_DAYS] from **now**, and must be in the future. No
 *   fallback duration: the one default this must never have is "forever".
 *
 * The parents' names and slots are copied in at acceptance, like a friend's name, because the
 * professional may read neither parent's profile and still has to be told whose day it is.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} acceptingUserId The signed-in caller's UID.
 * @param {string} acceptingEmail The signed-in caller's email, or ''.
 * @param {{code: ?string, invitationId: ?string}} ref Exactly one identifier.
 * @param {number=} nowMillis The instant to judge expiry at; defaults to the clock.
 * @return {Promise<{grantId: string, familyId: string, familyParents: !Array<string>,
 *   expiresAtMillis: number}>} The grant written and when it ends.
 */
async function acceptProfessionalInvitationImpl(
    db, acceptingUserId, acceptingEmail, ref, nowMillis) {
  const now = typeof nowMillis === 'number' ? nowMillis : Date.now();
  const inviteRef = await findInvitation(db, ref);
  const invite = (await inviteRef.get()).data();

  if (invite.kind !== PROFESSIONAL_INVITATION) {
    throw new functions.https.HttpsError(
        'failed-precondition', 'This is not a professional invitation',
        {reason: 'not-a-professional-invitation'});
  }
  if (invite.status !== 'pending') {
    throw new functions.https.HttpsError(
        'failed-precondition', 'Invitation is no longer pending',
        {reason: 'invitation-not-pending'});
  }
  if (typeof invite.expiresAt === 'number' && invite.expiresAt < now) {
    throw new functions.https.HttpsError(
        'failed-precondition', 'Invitation has expired', {reason: 'invitation-expired'});
  }
  if (invite.fromUserId === acceptingUserId) {
    throw new functions.https.HttpsError(
        'invalid-argument', 'You cannot accept your own invitation', {reason: 'self-pairing'});
  }
  if (invite.toEmail && invite.toEmail !== acceptingEmail) {
    throw new functions.https.HttpsError(
        'permission-denied', 'This invitation is addressed to somebody else',
        {reason: 'wrong-recipient'});
  }
  if (!PROFESSIONAL_ROLES.includes(invite.professionalRole)) {
    throw new functions.https.HttpsError(
        'failed-precondition', 'Invitation names no profession',
        {reason: 'invitation-malformed'});
  }
  const requested = typeof invite.professionalExpiresAt === 'number' ?
    invite.professionalExpiresAt : 0;
  const expiresAtMillis = Math.min(requested, now + PROFESSIONAL_MAX_DAYS * DAY_MILLIS);
  if (expiresAtMillis <= now) {
    throw new functions.https.HttpsError(
        'failed-precondition', 'This access has already ended', {reason: 'grant-expired'});
  }
  const partnerId = partnerFromFamilyId(invite.familyId, invite.fromUserId);
  if (!partnerId) {
    throw new functions.https.HttpsError(
        'failed-precondition', 'Invitation names no family', {reason: 'invitation-malformed'});
  }
  if (acceptingUserId === partnerId) {
    throw new functions.https.HttpsError(
        'failed-precondition', 'You are already a parent in this family',
        {reason: 'already-entitled'});
  }

  const familyId = custodyModelKey(invite.fromUserId, partnerId);
  const familyParents = [invite.fromUserId, partnerId].sort();
  // Admitting a professional is a paid action of the family (spec §4).
  await assertFamilyEntitledImpl(db, familyId, now);
  const inviterRef = db.collection('users').doc(invite.fromUserId);
  const partnerRef = db.collection('users').doc(partnerId);
  const familyRef = db.collection('families').doc(familyId);
  const accepterRef = db.collection('users').doc(acceptingUserId);
  const grantId = professionalGrantId(familyId, acceptingUserId);
  const grantRef = db.collection('professional_grants').doc(grantId);
  const name = await guestName(accepterRef, acceptingEmail);
  const photo = await accepterPhoto(accepterRef);

  await db.runTransaction(async (tx) => {
    const [inviterSnap, partnerSnap, familySnap, inviteSnap] = await Promise.all([
      tx.get(inviterRef), tx.get(partnerRef), tx.get(familyRef), tx.get(inviteRef),
    ]);
    // Re-read inside the transaction: two devices redeeming one code would otherwise both pass
    // the check above.
    if (inviteSnap.data().status !== 'pending') {
      throw new functions.https.HttpsError(
          'failed-precondition', 'Invitation is no longer pending',
          {reason: 'invitation-not-pending'});
    }
    const inviter = inviterSnap.exists ? inviterSnap.data() : {};
    const partner = partnerSnap.exists ? partnerSnap.data() : {};
    // A live pairing, from both sides. A family id on an invitation is a claim, not proof: the
    // relationship may have ended between generating the code and redeeming it.
    if (!partnersOf(inviter).includes(partnerId) ||
        !partnersOf(partner).includes(invite.fromUserId)) {
      throw new functions.https.HttpsError(
          'failed-precondition', 'Only a paired parent can invite a professional',
          {reason: 'inviter-not-paired'});
    }
    const family = familySnap.exists && familySnap.data() ? familySnap.data() : {};
    const storedSlots = family.slots && typeof family.slots === 'object' ? family.slots : {};
    const slotOf = (uid, profile) => normalizedSlot(storedSlots[uid] || profile.role);
    const nameOf = (profile) =>
      (typeof profile.name === 'string' && profile.name.trim()) || '';

    tx.set(grantRef, Object.assign({
      familyId,
      familyParents,
      proUid: acceptingUserId,
      role: invite.professionalRole,
      name,
      invitedBy: invite.fromUserId,
      grantedAtMillis: now,
      expiresAtMillis,
      // The inviting parent's yes. The other key is the co-parent's to add, from their phone.
      consents: {[invite.fromUserId]: now},
      parentNames: {
        [invite.fromUserId]: nameOf(inviter),
        [partnerId]: nameOf(partner),
      },
      parentSlots: {
        [invite.fromUserId]: slotOf(invite.fromUserId, inviter),
        [partnerId]: slotOf(partnerId, partner),
      },
    }, photo));
    tx.update(inviteRef, {status: 'accepted', acceptedBy: acceptingUserId, acceptedAt: now});
  });

  // Both parents are told, in the same words: the inviter learns the code was redeemed, the
  // co-parent that their consent is asked for. A type, not a sentence (CLAUDE.md item 15).
  await Promise.all(familyParents.map((parentUid) =>
    db.collection('notification_queue').add({
      targetUserId: parentUid,
      data: {type: 'professional_access_requested', actorName: name, familyId},
      status: 'pending',
      createdAt: FieldValue.serverTimestamp(),
    })));

  return {grantId, familyId, familyParents, expiresAtMillis};
}

exports.acceptProfessionalInvitationImpl = acceptProfessionalInvitationImpl;

/**
 * Redeems a professional invitation identified either by its short code or by its id.
 *
 * Server-side because it must read both parents' `users` documents to prove the pairing is live
 * — documents a professional may never read — and because no client may write a grant at all.
 *
 * @param {{code?: string, invitationId?: string}} data Exactly one identifier.
 * @return {Promise<Object>} See [acceptProfessionalInvitationImpl].
 */
exports.acceptProfessionalInvitation = regional.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError('unauthenticated', 'Sign in first');
  }

  const code = data && data.code ? String(data.code).trim().toUpperCase() : null;
  const invitationId = data && data.invitationId ? String(data.invitationId) : null;

  if ((!code && !invitationId) || (code && invitationId)) {
    throw new functions.https.HttpsError(
        'invalid-argument', 'Provide exactly one of code or invitationId');
  }

  const db = admin.firestore();
  return redeemGuard.guardRedeem(db, context.auth.uid, () => acceptProfessionalInvitationImpl(
      db, context.auth.uid, verifiedEmailOf(context), {code, invitationId}), functions.https);
});

/** Firestore caps a batched write at 500 operations; stay clear of the edge. */
const GUEST_SWEEP_BATCH_LIMIT = 400;

/**
 * Whether a stored guest grant has run out, at [nowMillis].
 *
 * The third implementation of the question `GuestGrantPolicy` states and the `guests` block
 * in `firestore.rules` asks — read that file before changing this. All three use the same
 * strict comparison, so a grant expiring at noon is inactive at noon for every one of them;
 * if this one rounded the other way a grant would be live for the rules and swept here.
 *
 * Fail closed: anything that is not a positive number is expired, never absent. A grant that
 * reached the record without an end — an older client, a partial write — is removed rather
 * than kept forever, which is the one outcome this feature must never produce.
 *
 * @param {*} grant The stored grant, whatever shape it turned out to be.
 * @param {number} nowMillis The instant to judge it at.
 * @return {boolean} True when the grant may no longer be used.
 */
function guestGrantExpired(grant, nowMillis) {
  const expiresAtMillis = grant && typeof grant.expiresAtMillis === 'number' ?
    grant.expiresAtMillis : 0;
  return expiresAtMillis <= 0 || expiresAtMillis <= nowMillis;
}

exports.guestGrantExpired = guestGrantExpired;

/**
 * The denormalised field that makes "a record with an expired guest" a query (audit L-10).
 *
 * Firestore cannot filter on a value inside a map, so the sweep used to read the whole of
 * `child_info` every day. This top-level number is the earliest `expiresAtMillis` among the
 * record's grants, and absent when there are none; the sweep range-queries `<= now` on it.
 * Server-only: nothing in the app reads or writes it, and the app's whole-document `set()`
 * drops it, which is what `maintainGuestExpiryIndex` is for.
 */
const GUEST_EXPIRY_INDEX_FIELD = 'guestsMinExpiresAtMillis';

exports.GUEST_EXPIRY_INDEX_FIELD = GUEST_EXPIRY_INDEX_FIELD;

/**
 * Where the sweep records that every record written before the index existed has been
 * stamped. Absent, or an older version → the next run is a full scan that stamps as it
 * sweeps, then writes the marker. Deleting the document forces one more full scan.
 */
const GUEST_SWEEP_MARKER = {collection: 'ops', doc: 'guestSweep'};

/** Bump to make the sweep run its full, stamping scan once more (e.g. after a trigger outage). */
const GUEST_EXPIRY_INDEX_VERSION = 1;

exports.GUEST_EXPIRY_INDEX_VERSION = GUEST_EXPIRY_INDEX_VERSION;

/**
 * The value [GUEST_EXPIRY_INDEX_FIELD] should hold for a `guests` map: the smallest expiry
 * among its grants, or null when there is no grant.
 *
 * Fails closed like [guestGrantExpired]: a grant without a positive numeric expiry counts as
 * 0, so the record matches the sweep's `<= now` on the next run and the grant is removed —
 * never kept because it fell outside the range.
 *
 * @param {*} guests The stored `guests` value, whatever shape it turned out to be.
 * @return {?number} The earliest expiry, or null when the record names no guest.
 */
function guestsMinExpiresAtMillis(guests) {
  if (!guests || typeof guests !== 'object' || Array.isArray(guests)) {
    return null;
  }
  let min = null;
  for (const uid of Object.keys(guests)) {
    const grant = guests[uid];
    const expiresAtMillis = grant && typeof grant.expiresAtMillis === 'number' &&
      grant.expiresAtMillis > 0 ? grant.expiresAtMillis : 0;
    if (min === null || expiresAtMillis < min) {
      min = expiresAtMillis;
    }
  }
  return min;
}

exports.guestsMinExpiresAtMillis = guestsMinExpiresAtMillis;

/**
 * Whether [data] already carries the index value [desired]: present and equal, or absent when
 * [desired] is null.
 *
 * @param {!Object} data A `child_info` document.
 * @param {?number} desired What [guestsMinExpiresAtMillis] says it should hold.
 * @return {boolean} True when no write is needed.
 */
function guestExpiryIndexMatches(data, desired) {
  const present = Object.prototype.hasOwnProperty.call(data, GUEST_EXPIRY_INDEX_FIELD);
  return desired === null ? !present : present && data[GUEST_EXPIRY_INDEX_FIELD] === desired;
}

/**
 * The value that stores [desired] in an `update()`: the number, or a field delete for null.
 *
 * @param {?number} desired The value to store.
 * @return {*} A value for [GUEST_EXPIRY_INDEX_FIELD].
 */
function guestExpiryIndexValue(desired) {
  return desired === null ? FieldValue.delete() : desired;
}

/**
 * Body of the `maintainGuestExpiryIndex` trigger: brings a `child_info` record's
 * [GUEST_EXPIRY_INDEX_FIELD] back in line with its `guests` map after any write.
 *
 * Why a trigger and not only the writers. The server's writers (`acceptGuestInvitation`, the
 * sweep) set the field themselves, but the app saves a child record with a whole-document
 * `set()` built from Room (`ChildInfoRepositoryImpl.toFirestoreMap`), which knows nothing of
 * this field and so **drops it on every save** — and a build already installed will go on
 * doing so. A client may also write any value there, since the update rule does not pin the
 * keys. Recomputing from `guests` after every write covers all of that without teaching the
 * app, the rules or the wire contract about a server-only column.
 *
 * Reads nothing when the written document already agrees — the common case, and the second
 * invocation its own write causes, which is what ends the loop. Otherwise it re-reads in a
 * transaction and computes from the stored map, so an invocation that arrives late cannot put
 * back a value from an older version of the document.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} childInfoId The written document's id.
 * @param {?Object} after The document as the write left it, or null when it was deleted.
 * @return {Promise<string>} `absent`, `unchanged` or `written`.
 */
async function syncGuestExpiryIndexImpl(db, childInfoId, after) {
  if (!after) {
    return 'absent';
  }
  if (guestExpiryIndexMatches(after, guestsMinExpiresAtMillis(after.guests))) {
    return 'unchanged';
  }
  const ref = db.collection('child_info').doc(childInfoId);
  return db.runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    if (!snap.exists) {
      return 'absent';
    }
    const data = snap.data();
    const desired = guestsMinExpiresAtMillis(data.guests);
    if (guestExpiryIndexMatches(data, desired)) {
      return 'unchanged';
    }
    tx.update(ref, {[GUEST_EXPIRY_INDEX_FIELD]: guestExpiryIndexValue(desired)});
    return 'written';
  });
}

exports.syncGuestExpiryIndexImpl = syncGuestExpiryIndexImpl;

/**
 * Keeps `child_info/{id}.guestsMinExpiresAtMillis` true to the record's `guests` map (L-10).
 * See [syncGuestExpiryIndexImpl] for why this is a trigger.
 *
 * Never throws: Functions would only retry into the same error. A stamp it missed is picked up
 * by the sweep's full scan once [GUEST_EXPIRY_INDEX_VERSION] is bumped, and the read rule
 * refuses an expired guest in the meantime — the sweep is cleanup, not enforcement.
 */
exports.maintainGuestExpiryIndex = regional.firestore
    .document('child_info/{childInfoId}')
    .onWrite(async (change, context) => {
      const childInfoId = context.params.childInfoId;
      try {
        await syncGuestExpiryIndexImpl(admin.firestore(), childInfoId,
            change.after.exists ? change.after.data() : null);
      } catch (err) {
        console.error(`maintainGuestExpiryIndex failed for ${childInfoId}`, err);
      }
      return null;
    });

/**
 * Body of the `sweepExpiredGuests` schedule — removes guest grants that have run out.
 *
 * The read rule refusing an expired guest is only half of the expiry. It stops the read, but
 * the uid stays in `sharedWith`, so the record keeps coming back from every audience query
 * the guest issues and the app keeps listing them as somebody with access. This is the half
 * that actually ends it, and it writes both places: the grant leaves `guests` and the uid
 * leaves `sharedWith`.
 *
 * **A range query on [GUEST_EXPIRY_INDEX_FIELD]** (audit L-10), not a scan: only records whose
 * earliest grant has ended are read. The field is kept true by `maintainGuestExpiryIndex`, by
 * `acceptGuestInvitation` and by this sweep, which rewrites it on every record it reads —
 * including one whose value was stale-low and had nothing to remove, so it stops matching.
 * Records written before the field existed carry none, so until `ops/guestSweep` records
 * [GUEST_EXPIRY_INDEX_VERSION] a run reads the whole collection once, stamping every record
 * with guests as it sweeps, and then writes the marker. A record written after that scan read
 * it is stamped by the trigger.
 *
 * A uid is never removed from `sharedWith` of a document it created — the same rule
 * `revokeSharedAudience` follows, and for the same reason: `sharedWith` is what the parent's
 * own audience query reads, so dropping the creator would hide the child from the parent who
 * entered them. A parent should never be in `guests` at all (`acceptGuestInvitation` refuses
 * an accepter who already reads the record), and the stale grant is still cleaned off the
 * map — this only declines to touch the audience.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {number} nowMillis The instant to sweep at.
 * @return {Promise<number>} How many grants were removed.
 */
async function sweepExpiredGuestsImpl(db, nowMillis) {
  const markerRef = db.collection(GUEST_SWEEP_MARKER.collection).doc(GUEST_SWEEP_MARKER.doc);
  const marker = await markerRef.get();
  const markerData = marker.exists ? marker.data() || {} : {};
  const indexed = typeof markerData.guestExpiryIndexVersion === 'number' &&
    markerData.guestExpiryIndexVersion >= GUEST_EXPIRY_INDEX_VERSION;

  const snap = indexed ?
    await db.collection('child_info')
        .where(GUEST_EXPIRY_INDEX_FIELD, '<=', nowMillis)
        .get() :
    await db.collection('child_info').get();

  let batch = db.batch();
  let pending = 0;
  let removed = 0;

  for (const doc of snap.docs) {
    const data = doc.data();
    const guests = data.guests && typeof data.guests === 'object' &&
      !Array.isArray(data.guests) ? data.guests : {};
    const expired = Object.keys(guests)
        .filter((uid) => guestGrantExpired(guests[uid], nowMillis));

    const kept = {};
    Object.keys(guests)
        .filter((uid) => expired.indexOf(uid) < 0)
        .forEach((uid) => {
          kept[uid] = guests[uid];
        });
    const desired = guestsMinExpiresAtMillis(kept);

    if (expired.length === 0 && guestExpiryIndexMatches(data, desired)) {
      continue;
    }

    const update = {[GUEST_EXPIRY_INDEX_FIELD]: guestExpiryIndexValue(desired)};
    if (expired.length > 0) {
      update.guests = kept;
      const fromAudience = expired.filter((uid) => uid !== data.createdByFirebaseUid);
      if (fromAudience.length > 0) {
        update.sharedWith = FieldValue.arrayRemove(...fromAudience);
      }
    }

    batch.update(doc.ref, update);
    pending++;
    removed += expired.length;

    if (pending === GUEST_SWEEP_BATCH_LIMIT) {
      await batch.commit();
      batch = db.batch();
      pending = 0;
    }
  }

  if (pending > 0) {
    await batch.commit();
  }

  if (!indexed) {
    await markerRef.set({
      guestExpiryIndexVersion: GUEST_EXPIRY_INDEX_VERSION,
      backfilledAtMillis: nowMillis,
    }, {merge: true});
  }

  return removed;
}

exports.sweepExpiredGuestsImpl = sweepExpiredGuestsImpl;

/**
 * Daily sweep of guest grants that have run out.
 *
 * An hour after `cleanupOldNotifications` so the two never contend, and daily rather than
 * hourly because the read rule already refuses an expired guest from the moment their grant
 * ends — this is cleanup, not enforcement. The gap between the two is the only window in
 * which a swept guest still appears in a parent's list, and it is bounded by a day.
 */
exports.sweepExpiredGuests = regional.pubsub
    .schedule('0 3 * * *')
    .timeZone('UTC')
    .onRun(async () => {
      const removed = await sweepExpiredGuestsImpl(admin.firestore(), Date.now());
      console.log(`Swept ${removed} expired guest grants`);
      return null;
    });

/**
 * Body of the `sweepLapsedCalendarFriends` schedule — deletes calendar-friend grants whose
 * `expiresAtMillis` has passed.
 *
 * The events read rule (`isCalendarFriendOf`) already refuses a lapsed friend from the instant
 * `request.time` reaches the expiry, so this is cleanup, not enforcement — the same split as
 * [sweepExpiredGuestsImpl]. What it cleans up is the row itself: until it goes, the parents'
 * friends list keeps naming somebody who can no longer see anything, and the friend's own phone
 * keeps believing it holds a grant. Deleting the document is exactly what a parent's "revoke"
 * does (`FriendRepositoryImpl.revokeFriend`), so both phones already handle the outcome.
 *
 * **A query, not a scan**, unlike the guest sweep: the expiry is a top-level number here, so
 * "lapsed" is a range on a field Firestore indexes by itself. Two properties of that range are
 * the whole safety argument, and both are pinned by tests:
 *
 * - `<= nowMillis`, matching the rule's strict `request.time < expiresAtMillis`: a grant ending
 *   at noon is refused at noon and swept at noon, never one before the other.
 * - `> 0`, and a range filter only ever matches a document whose field **is a number** — so a
 *   grant with no expiry at all (absent, null, or not a positive number) is never returned and
 *   never deleted. The callable does not write such a grant (it refuses a missing
 *   `friendExpiresAt`), and the rule reads a missing expiry as 0 and admits nothing through it,
 *   so none should exist; if one does, deciding what it means is a person's call, not a
 *   scheduled job's.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {number} nowMillis The instant to sweep at.
 * @return {Promise<number>} How many grants were deleted.
 */
async function sweepLapsedCalendarFriendsImpl(db, nowMillis) {
  return sweepLapsedByExpiry(db, 'calendar_friends', nowMillis);
}

exports.sweepLapsedCalendarFriendsImpl = sweepLapsedCalendarFriendsImpl;

/**
 * Deletes every document in [collection] whose top-level `expiresAtMillis` is a positive number
 * at or before [nowMillis] — the one query both grant sweeps run.
 *
 * Shared by the calendar-friend and professional sweeps because the safety argument is the
 * same and must not drift between two copies: `<=` matches the rules' strict `<`, and `> 0`
 * means a document with no numeric expiry is never matched and never deleted.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} collection The grant collection.
 * @param {number} nowMillis The instant to sweep at.
 * @return {Promise<number>} How many documents were deleted.
 */
async function sweepLapsedByExpiry(db, collection, nowMillis) {
  const snap = await db.collection(collection)
      .where('expiresAtMillis', '>', 0)
      .where('expiresAtMillis', '<=', nowMillis)
      .get();

  let batch = db.batch();
  let pending = 0;
  let removed = 0;

  for (const doc of snap.docs) {
    batch.delete(doc.ref);
    pending++;
    removed++;

    if (pending === GUEST_SWEEP_BATCH_LIMIT) {
      await batch.commit();
      batch = db.batch();
      pending = 0;
    }
  }

  if (pending > 0) {
    await batch.commit();
  }

  return removed;
}

exports.sweepLapsedByExpiry = sweepLapsedByExpiry;

/**
 * Daily removal of calendar-friend grants that have lapsed.
 *
 * At 05:00 UTC, an hour after `sweepDeletedDocuments`, keeping the scheduled jobs an hour apart
 * as the others are. Daily for the reason the guest sweep is: access already ended at the expiry,
 * so the only thing a day's delay costs is a row lingering in a list.
 */
exports.sweepLapsedCalendarFriends = regional.pubsub
    .schedule('0 5 * * *')
    .timeZone('UTC')
    .onRun(async () => {
      const removed = await sweepLapsedCalendarFriendsImpl(admin.firestore(), Date.now());
      console.log(`Swept ${removed} lapsed calendar-friend grants`);
      return null;
    });

/**
 * Body of the `sweepLapsedProfessionalGrants` schedule — deletes professional grants (MON-18)
 * whose `expiresAtMillis` has passed.
 *
 * Cleanup, not enforcement, exactly as for calendar friends: `isProfessionalOf` in
 * firestore.rules refuses a lapsed grant from the instant `request.time` reaches its end, with or
 * without this. What the sweep removes is the row — the parents' list would otherwise keep
 * naming somebody who can see nothing, and the professional's phone keeps a dead entry. Deleting
 * the document is exactly what a parent's revoke does, so both sides already handle it.
 *
 * A grant with no positive numeric expiry is never matched (see [sweepLapsedByExpiry]); the
 * callable never writes one and the rule admits nothing through it.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {number} nowMillis The instant to sweep at.
 * @return {Promise<number>} How many grants were deleted.
 */
async function sweepLapsedProfessionalGrantsImpl(db, nowMillis) {
  return sweepLapsedByExpiry(db, 'professional_grants', nowMillis);
}

exports.sweepLapsedProfessionalGrantsImpl = sweepLapsedProfessionalGrantsImpl;

/**
 * Daily removal of lapsed professional grants, at 06:00 UTC — an hour after the friend sweep, to
 * keep the scheduled jobs an hour apart as the others are.
 */
exports.sweepLapsedProfessionalGrants = regional.pubsub
    .schedule('0 6 * * *')
    .timeZone('UTC')
    .onRun(async () => {
      const removed = await sweepLapsedProfessionalGrantsImpl(admin.firestore(), Date.now());
      console.log(`Swept ${removed} lapsed professional grants`);
      return null;
    });

/**
 * How long an invitation nobody accepted is kept after its expiry.
 *
 * An invitation carries the inviter's name and e-mail (`fromUserName`, `fromUserEmail`) and, for
 * an e-mailed one, the address it was sent to — personal data with no use once nobody can redeem
 * the code (GDPR Art. 5(1)(e)). Thirty days past the expiry rather than at once so that a parent
 * whose code "stopped working" can still be helped by somebody looking at what was sent.
 */
const INVITATION_EXPIRED_GRACE_DAYS = 30;

/**
 * How long an unaccepted invitation with **no** numeric expiry is kept after it was created.
 *
 * The invitations create rule requires a numeric `expiresAt`, so this covers only documents
 * written before that rule or by hand. Ninety days is far longer than any invitation the app
 * issues stays redeemable (seven days at most), so nothing a person could still use is taken.
 */
const INVITATION_UNDATED_MAX_AGE_DAYS = 90;

/**
 * The states of an invitation that was never accepted: still waiting, withdrawn by the inviter,
 * or declined by the addressee. `accepted` is deliberately absent — see
 * [sweepUnacceptedInvitationsImpl].
 */
const UNACCEPTED_INVITATION_STATUSES = ['pending', 'cancelled', 'rejected'];

/** How many invitations of each kind one run deletes; the next run takes the rest. */
const INVITATION_SWEEP_LIMIT = 500;

/**
 * Deletes invitations of every kind (co-parent, guest, calendar friend, professional) that were
 * never accepted and can no longer be: their `expiresAt` passed more than
 * [INVITATION_EXPIRED_GRACE_DAYS] ago, or — for one with no positive numeric expiry — their
 * `createdAt` is more than [INVITATION_UNDATED_MAX_AGE_DAYS] old.
 *
 * **An accepted invitation is never deleted**, by this or by anything but account deletion. It is
 * the one trace an ended co-parenting relationship leaves once unpair has cleaned up after it, and
 * two things read it as that evidence: [hadAnotherCoParent], and through it the server-side
 * `familyId` stamping ([stampOwnBlankFamilyIds]), which refuses to guess a family for a person who
 * has co-parented with somebody else before. Sweeping accepted invitations would make an old
 * household's records look like the new one's. The status filter is in the query, and checked
 * again per document.
 *
 * Two range queries (`status in […]` plus a range on the date, each with a composite index in
 * `firestore.indexes.json`), bounded by [INVITATION_SWEEP_LIMIT] and deleted in batches. A range
 * only ever matches a number, so a document whose date is missing or not a number is never matched
 * by that query. The limits are strict: an invitation exactly at its limit is kept a day longer.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {number} nowMillis The instant to sweep at.
 * @return {Promise<{expired: number, undated: number}>} What was deleted.
 */
async function sweepUnacceptedInvitationsImpl(db, nowMillis) {
  const expiredBefore = nowMillis - INVITATION_EXPIRED_GRACE_DAYS * DAY_MILLIS;
  const createdBefore = nowMillis - INVITATION_UNDATED_MAX_AGE_DAYS * DAY_MILLIS;
  const unaccepted = (data) => data.status !== 'accepted' &&
    UNACCEPTED_INVITATION_STATUSES.includes(data.status);
  const hasExpiry = (data) => typeof data.expiresAt === 'number' && data.expiresAt > 0;

  const expired = await deleteMatching(db, db.collection('invitations')
      .where('status', 'in', UNACCEPTED_INVITATION_STATUSES)
      .where('expiresAt', '>', 0)
      .where('expiresAt', '<', expiredBefore)
      .limit(INVITATION_SWEEP_LIMIT),
  (data) => unaccepted(data) && hasExpiry(data));
  const undated = await deleteMatching(db, db.collection('invitations')
      .where('status', 'in', UNACCEPTED_INVITATION_STATUSES)
      .where('createdAt', '>', 0)
      .where('createdAt', '<', createdBefore)
      .limit(INVITATION_SWEEP_LIMIT),
  (data) => unaccepted(data) && !hasExpiry(data));
  return {expired, undated};
}

exports.sweepUnacceptedInvitationsImpl = sweepUnacceptedInvitationsImpl;
exports.INVITATION_EXPIRED_GRACE_DAYS = INVITATION_EXPIRED_GRACE_DAYS;
exports.INVITATION_UNDATED_MAX_AGE_DAYS = INVITATION_UNDATED_MAX_AGE_DAYS;

/**
 * Deletes the documents [query] returns that [shouldDelete] confirms, in batches.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {FirebaseFirestore.Query} query The candidates.
 * @param {function(!Object): boolean} shouldDelete The per-document check.
 * @return {Promise<number>} How many were deleted.
 */
async function deleteMatching(db, query, shouldDelete) {
  const snap = await query.get();
  let batch = db.batch();
  let pending = 0;
  let removed = 0;
  for (const doc of snap.docs) {
    if (!shouldDelete(doc.data() || {})) continue;
    batch.delete(doc.ref);
    pending++;
    removed++;
    if (pending === GUEST_SWEEP_BATCH_LIMIT) {
      await batch.commit();
      batch = db.batch();
      pending = 0;
    }
  }
  if (pending > 0) {
    await batch.commit();
  }
  return removed;
}

/**
 * The daily storage-limitation sweep (GDPR Art. 5(1)(e), September 2026): conversations kept for
 * a parent whose co-parent deleted their account, once their 30 days are up
 * ([sweepRetainedConversationsImpl]); export receipts past ten years and reservations past seven
 * days (`exportReceipts.sweepReceiptsImpl`); and invitations that were never accepted
 * ([sweepUnacceptedInvitationsImpl]).
 *
 * At 07:00 UTC, an hour after the professional-grant sweep, keeping the scheduled jobs an hour
 * apart as the others are. The three run independently — one failing does not keep the others
 * from their work — and the run then fails with the first error, so the scheduler's log shows it.
 */
exports.sweepRetentionLimits = regional.runWith({timeoutSeconds: 540}).pubsub
    .schedule('0 7 * * *')
    .timeZone('UTC')
    .onRun(async () => {
      const db = admin.firestore();
      const now = Date.now();
      const steps = [
        ['retained conversations', () => sweepRetainedConversationsImpl(db, now, admin.storage().bucket())],
        ['export receipts', () => exportReceipts.sweepReceiptsImpl(db, now, Timestamp.fromMillis)],
        ['unaccepted invitations', () => sweepUnacceptedInvitationsImpl(db, now)],
      ];
      let firstError = null;
      for (const [what, run] of steps) {
        try {
          console.log(`Swept ${what}: ${JSON.stringify(await run())}`);
        } catch (err) {
          console.error(`Sweeping ${what} failed`, err);
          firstError = firstError || err;
        }
      }
      if (firstError) throw firstError;
      return null;
    });

/**
 * Collections whose documents are deleted by being tombstoned rather than removed (CQ-3, CQ-19).
 *
 * Each is read by the co-parent's phone through a filtered collection query, which is the
 * channel a deletion travels down: the client marks the document `deletedAtMillis` instead of
 * removing it, the other device sees the field on its next sync and drops its local row. That
 * only works while the document is still there, which is what this sweep is bounding.
 *
 * `child_info` and `pets` joined in CQ-19. They had the defect the other two were fixed for and
 * kept it a release longer: both repositories called the data source's `.delete()` and discarded
 * the `Result`, so a co-parent never learned a child or a pet had been removed, and a refused or
 * offline delete left the local row gone and the document alive for the next download to restore.
 *
 * A collection listed here without a client that writes tombstones sweeps nothing; a client that
 * writes tombstones into a collection *not* listed here keeps them for ever. Add to both halves.
 *
 * `family_documents` joined with the vault (MON-23). Every collection here also loses its files
 * with the document — see [FILES_SWEPT_WITH_TOMBSTONE].
 */
const TOMBSTONED_COLLECTIONS = ['events', 'expenses', 'child_info', 'pets', 'family_documents'];

exports.TOMBSTONED_COLLECTIONS = TOMBSTONED_COLLECTIONS;

/**
 * Tombstoned collections whose file goes with the document when the sweep removes it.
 *
 * A vault document is nothing but the index of its file (MON-23), and the Storage rule lets no
 * client delete a file the co-parent uploaded — so once the tombstone is swept nothing else
 * could ever name the file again, and the bytes of a deleted court order would stay in the
 * bucket for good. The file is removed **before** the document, for the reason
 * [deleteAuthoredFiles] gives: the document is the only record of where the file is.
 *
 * The four record collections joined with L-4 (owner decision): a deleted event's photo, a deleted
 * expense's receipt and a deleted child's or pet's photos go with the tombstone, 90 days after the
 * deletion. Their photos live in the record's own folders (`recordPhotoFolders` — the family's and
 * the creator's personal one), which no client may list, so once the tombstone is gone nothing
 * could ever name them again.
 */
const FILES_SWEPT_WITH_TOMBSTONE = ['events', 'expenses', 'child_info', 'pets', 'family_documents'];

exports.FILES_SWEPT_WITH_TOMBSTONE = FILES_SWEPT_WITH_TOMBSTONE;

/**
 * How long a tombstone is kept before the document is removed for good.
 *
 * This is the deadline for a co-parent's phone to come back and collect the deletion. Long,
 * because the cost of the two outcomes is not symmetric: sweeping early leaves a cancelled
 * event on a returning parent's calendar with nothing left to correct it — the exact defect
 * CQ-3 exists to fix, reintroduced by the cleanup for it — whereas sweeping late costs a few
 * bytes per deleted row. Ninety days is well past any period a phone that opens this app at
 * all goes without syncing.
 *
 * A device offline for longer than this still keeps that one event. Bounded and rare, and it
 * is the reason this number is not smaller.
 */
const TOMBSTONE_RETENTION_DAYS = 90;

exports.TOMBSTONE_RETENTION_DAYS = TOMBSTONE_RETENTION_DAYS;

const TOMBSTONE_SWEEP_BATCH_LIMIT = 400;

/**
 * Body of the `sweepDeletedDocuments` schedule — removes tombstones nobody is still waiting for.
 *
 * Unlike `sweepExpiredGuestsImpl` this does **not** scan the collection: `deletedAtMillis` is a
 * top-level number, so "deleted before the cutoff" is an ordinary range query on a field
 * Firestore indexes by itself. A live document has no such field at all, and a document missing
 * the field is not returned by a range query on it — so the query cannot match anything that is
 * not already a tombstone, which is the property that makes a scheduled delete safe to run
 * unattended.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {number} nowMillis The instant to sweep at.
 * @param {number=} retentionDays Override the retention window; defaults to
 *     [TOMBSTONE_RETENTION_DAYS].
 * @param {?Object=} bucket The Storage bucket; when given, the files of
 *     [FILES_SWEPT_WITH_TOMBSTONE] collections are removed with their documents.
 * @return {Promise<number>} How many documents were removed.
 */
async function sweepDeletedDocumentsImpl(db, nowMillis, retentionDays, bucket) {
  const days = typeof retentionDays === 'number' ? retentionDays :
    TOMBSTONE_RETENTION_DAYS;
  const cutoff = nowMillis - days * 24 * 60 * 60 * 1000;

  let removed = 0;

  for (const collection of TOMBSTONED_COLLECTIONS) {
    const snap = await db.collection(collection)
        .where('deletedAtMillis', '<=', cutoff)
        .get();

    let batch = db.batch();
    let pending = 0;

    for (const doc of snap.docs) {
      if (bucket && FILES_SWEPT_WITH_TOMBSTONE.includes(collection)) {
        await deleteFilesOf(bucket, collection, doc.id, doc.data());
      }
      batch.delete(doc.ref);
      pending++;
      removed++;

      if (pending === TOMBSTONE_SWEEP_BATCH_LIMIT) {
        await batch.commit();
        batch = db.batch();
        pending = 0;
      }
    }

    if (pending > 0) {
      await batch.commit();
    }
  }

  return removed;
}

exports.sweepDeletedDocumentsImpl = sweepDeletedDocumentsImpl;

/**
 * Daily removal of tombstones past their retention window.
 *
 * An hour after `sweepExpiredGuests` so the scheduled jobs never contend, and daily rather
 * than more often for the same reason that one is: nothing depends on this running promptly.
 * A tombstone that outlives its window by a day is a document; a tombstone swept a day early
 * is a deletion that was never delivered.
 *
 * 540 seconds rather than the default 60: the sweep walks every tombstoned collection and
 * deletes the files of each record it removes, and a run cut short simply leaves the rest for
 * tomorrow — but a busy day's backlog should not have to wait for several.
 */
exports.sweepDeletedDocuments = regional.runWith({timeoutSeconds: 540}).pubsub
    .schedule('0 4 * * *')
    .timeZone('UTC')
    .onRun(async () => {
      const removed = await sweepDeletedDocumentsImpl(
          admin.firestore(), Date.now(), undefined, admin.storage().bucket());
      console.log(`Swept ${removed} tombstoned documents`);
      return null;
    });

/**
 * Collections whose per-document `sharedWith` audience an unpair narrows.
 *
 * These (`events`, `child_info`, `pets`) each keep a per-document `sharedWith` list that only
 * ever widens on the client, so unpair has to narrow it here. **`family_documents` is not one of
 * them since 25 October 2026** (owner decision): a vault document is the family's papers — a
 * court order, a birth certificate — and both parents keep reading it after an unpair, from
 * Family → Earlier families, as they keep the chat. Account deletion still takes the departing
 * parent out of it ([ERASED_AUDIENCE_COLLECTIONS]).
 * `expenses` and `budgets` carry no audience: the rules admit a co-parent only while the record's
 * family is live (`isLiveFamilyMember` — the id names them *and* `families/{id}` exists), so the
 * `families/{id}` delete in [unpairCoParentImpl]'s transaction is what revokes them. (This used to
 * say they were gated on the live `isPartnerOf`; since M-4 they are gated on the family, and until
 * September 2026 on the family id alone — which an unpair never changes, so the ex-partner kept
 * reading them.) `conversations` membership is deliberately immutable — whether an ended
 * co-parent link should also erase the chat history is a product decision, not a leak to close
 * here.
 */
const SHARED_AUDIENCE_COLLECTIONS = ['events', 'child_info', 'pets'];

exports.SHARED_AUDIENCE_COLLECTIONS = SHARED_AUDIENCE_COLLECTIONS;

/**
 * Collections whose `sharedWith` audience account deletion narrows: everything an unpair
 * narrows, and the vault, which an unpair leaves to both parents but an erased account leaves.
 */
const ERASED_AUDIENCE_COLLECTIONS = [...SHARED_AUDIENCE_COLLECTIONS, 'family_documents'];

exports.ERASED_AUDIENCE_COLLECTIONS = ERASED_AUDIENCE_COLLECTIONS;

/** Firestore caps a batched write at 500 operations; stay clear of the edge. */
const REVOCATION_BATCH_LIMIT = 400;

/**
 * Removes each of two former co-parents from the other's per-document `sharedWith` lists.
 *
 * `EventRepositoryImpl` and `SyncService` only ever *widen* `sharedWith`, so without this
 * an ex-partner stayed in the audience of every event ever shared with them. Because
 * `Event.permissions` defaults to `read_write`, the `events` update rule kept admitting
 * them indefinitely — including on edits made long after the link ended. In an app for
 * separated parents, unpair has to actually revoke something.
 *
 * Revocation is symmetric: it runs in both directions, so neither parent keeps access to
 * documents the other created. Anything else would be a trap, since the person pressing
 * unpair is usually the one who needs the boundary and has no way to ask the other side
 * to press it too.
 *
 * A uid is never removed from a document it created. `sharedWith` is what
 * `FirestoreEventDataSource.observeEventsSharedWith` and
 * `FirestoreChildInfoDataSource.getChildInfoForParent` query on, so dropping the creator
 * would hide the document from the parent it belongs to.
 *
 * **Only the ended family's records, and records that name no family** (October 2026). A parent
 * may co-parent in two families, so "a document both of them are in" is not "a document of their
 * family": the ex of family B can be a guest of a family-A child, and the pass on their behalf
 * used to remove the *other* parent of B — a member of family A — from that A record. A document
 * stamped with any other family is left exactly as it is: this pair ending says nothing about who
 * reads it, and on the ended family's own records the two members are exactly the two uids being
 * separated, so no other family's member is ever removed. For the same reason only a document
 * one of the two *created* is narrowed: a third person's record, stamped or not, belongs to that
 * person's family. A uid named in the document's `guests`
 * map is left too: their grant was given for its own reasons and has its own end, which
 * `sweepExpiredGuests` enforces on both fields at once, and removing them from `sharedWith` alone
 * would leave a grant that the next parent's save puts straight back.
 *
 * Runs with Admin credentials, which is why this belongs on the server: a client sweep
 * would only ever run on the device that pressed unpair, would be blocked by the `events`
 * update rule on any document shared `read_only`, and would silently do nothing at all if
 * that device were offline or the app uninstalled.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} uidA One former co-parent.
 * @param {string} uidB The other former co-parent.
 * @return {Promise<number>} How many documents were narrowed.
 */
async function revokeSharedAudience(db, uidA, uidB) {
  let revoked = 0;
  const endedFamilyId = custodyModelKey(uidA, uidB);

  for (const collection of SHARED_AUDIENCE_COLLECTIONS) {
    for (const [reader, removed] of [[uidA, uidB], [uidB, uidA]]) {
      const snap = await db.collection(collection)
          .where('sharedWith', 'array-contains', reader)
          .get();

      let batch = db.batch();
      let pending = 0;

      for (const doc of snap.docs) {
        const docData = doc.data();
        if (docData.createdByFirebaseUid === removed) {
          continue;
        }
        if (!(docData.sharedWith || []).includes(removed)) {
          continue;
        }
        // A third person's record — one the reader is in as a guest, or as that person's
        // co-parent — is not this pair's either, even unstamped: the removed uid may be its
        // creator's own co-parent. Only the reader's own records are narrowed (a creatorless
        // record from before the field existed is still treated as the pair's).
        const creator = docData.createdByFirebaseUid;
        if (typeof creator === 'string' && creator !== '' && creator !== reader) {
          continue;
        }
        // Another family's record: not this pair's to narrow (see above).
        if (!isBlankFamilyId(docData.familyId) && docData.familyId !== endedFamilyId) {
          continue;
        }
        // A guest: left to the guest sweep, which takes both fields out together.
        const guests = docData.guests;
        if (guests && typeof guests === 'object' &&
            Object.prototype.hasOwnProperty.call(guests, removed)) {
          continue;
        }

        batch.update(doc.ref, {
          sharedWith: FieldValue.arrayRemove(removed),
        });
        pending++;
        revoked++;

        if (pending === REVOCATION_BATCH_LIMIT) {
          await batch.commit();
          batch = db.batch();
          pending = 0;
        }
      }

      if (pending > 0) {
        await batch.commit();
      }
    }
  }

  return revoked;
}

exports.revokeSharedAudience = revokeSharedAudience;

/**
 * Reads `pendingRevocationOf` as a list, whatever shape it is stored in.
 *
 * The field shipped as a bare UID string and is an array from this version on, so live
 * `users` documents carry both shapes. Anything unrecognised yields an empty list rather
 * than throwing: a malformed marker must not make unpair itself impossible.
 *
 * @param {*} raw The stored field value.
 * @return {!Array<string>} The ex-partner UIDs still awaiting a sweep.
 */
function pendingRevocations(raw) {
  const list = Array.isArray(raw) ? raw : [raw];
  return list.filter((uid) => typeof uid === 'string' && uid.length > 0);
}

exports.pendingRevocations = pendingRevocations;

/**
 * The update that takes [uid] out of a user document's `pendingRevocationOf`, or `{}` when it is
 * not there — so a pairing writes nothing to a marker it has no business with.
 *
 * Written as the remaining list (or a delete) rather than `arrayRemove`, because the field may
 * still hold the legacy bare string, which `arrayRemove` would overwrite with an empty array and
 * lose whatever other ex-partner it named.
 *
 * @param {?Object} data The user document's data.
 * @param {string} uid The person whose entry goes.
 * @return {!Object} The update fields.
 */
function pendingRevocationCleared(data, uid) {
  const pending = pendingRevocations((data || {}).pendingRevocationOf);
  if (!pending.includes(uid)) {
    return {};
  }
  const rest = pending.filter((other) => other !== uid);
  return {pendingRevocationOf: rest.length > 0 ? rest : FieldValue.delete()};
}

exports.pendingRevocationCleared = pendingRevocationCleared;

/**
 * The id of the one custody document a pair shares: the two UIDs sorted and joined with
 * `__`. Matches `firestore-tests/rules/custody-models.test.js` and the Android
 * `FirestoreCustodyDataSource`/`CustodyKey`, which derive the same id from the same rule.
 *
 * @param {string} uidA One participant.
 * @param {string} uidB The other participant.
 * @return {string} The shared document id.
 */
function custodyModelKey(uidA, uidB) {
  return [uidA, uidB].sort().join('__');
}

exports.custodyModelKey = custodyModelKey;

/**
 * The other member of the family [familyId] names, seen from [selfUid]'s side — or `''` when
 * the id does not name [selfUid] and one other person.
 *
 * The inverse of [custodyModelKey], and it exists because membership of a family is derivable
 * from its id alone: no document read is needed to answer "who is the co-parent in this one".
 * Callers must still check the answer against a live pairing — an id is a claim about a
 * relationship, not proof that the relationship still exists.
 *
 * Returns `''` rather than throwing on anything malformed: a self-referential id, a stranger's
 * family, or one that does not split into exactly two members. A Firebase uid is alphanumeric,
 * so the `__` separator cannot appear inside one.
 *
 * @param {*} familyId The candidate family id, from wherever — it is never trusted.
 * @param {string} selfUid The uid the answer is relative to.
 * @return {string} The other member's uid, or `''`.
 */
function partnerFromFamilyId(familyId, selfUid) {
  if (typeof familyId !== 'string' || !familyId) {
    return '';
  }
  const members = familyId.split('__');
  if (members.length !== 2 || members[0] === members[1] || !members.includes(selfUid)) {
    return '';
  }
  return members[0] === selfUid ? members[1] : members[0];
}

exports.partnerFromFamilyId = partnerFromFamilyId;

/**
 * Removes the link between the caller and their co-parent, and revokes the access that
 * link handed out.
 *
 * One-sided by product decision: no confirmation from the other parent is
 * required. Chat history and expenses are left as they are — see
 * [SHARED_AUDIENCE_COLLECTIONS] for why.
 *
 * The decision of who to unlink is made and re-verified entirely inside the
 * transaction (both docs are read via `tx.get`, never via a plain `get()`
 * beforehand). Without that, a concurrent unpair/re-pair on the other side
 * between this call's start and its commit could make this transaction blindly
 * clear a partnerId the caller is no longer actually linked to.
 *
 * The audience sweep runs *after* the transaction, because it can touch an unbounded
 * number of documents and a Firestore transaction cannot. That leaves a window where the
 * link is gone but some documents still list the ex-partner, so the transaction records
 * `pendingRevocationOf` on the caller and the sweep clears each entry only once that
 * entry finishes. A partial failure therefore leaves: the link broken on both sides (the
 * safety-critical half, and it is what the `expenses`/`budgets`/`notification_queue` rules
 * gate on), some prefix of the documents narrowed, the rest still listing the ex-partner,
 * and a marker that makes the next call resume the sweep. The call itself fails rather
 * than reporting a success it did not achieve, so the user is told to retry instead of
 * being left believing the boundary is in place.
 *
 * `pendingRevocationOf` **accumulates** rather than being overwritten. It used to hold a
 * single UID, so a failed sweep followed by a re-pair and a second unpair silently
 * discarded the first ex-partner's marker — and since `partnerId` was long since cleared,
 * nothing anywhere remembered whose access still had to be revoked, leaving those
 * documents exposed permanently.
 *
 * The pair's shared `custody_models/{uidA}__{uidB}` document is deleted inside the same
 * transaction that clears `partnerId`. Both parents keep their own local Room copy of the
 * schedule — only the one Firestore document they shared goes, mirroring the delete
 * `firestore-tests/rules/custody-models.test.js` already lets a participant perform. The
 * delete runs whichever branch below fires, including the half-torn-link one: if the other
 * side has already re-paired with someone new, the document at this pair's old key is stale
 * either way and nothing will ever read it through the rule's live-pairing gate again.
 *
 * The `pairing_removed` notification is queued *before* the sweep, not after. Queued
 * afterwards it was lost on exactly the path that needs it: the sweep threw, and on the
 * retry `unpairedFrom` was already null because the link was gone, so neither attempt ever
 * told the ex-partner the link had ended. Queuing first means it goes out exactly once —
 * on the single attempt that actually tore the link down — and it is truthful at that
 * point, because the transaction has already committed. A failure to enqueue is logged and
 * swallowed: an undelivered notice must not abort the revocation behind it.
 *
 * Takes `db` as a parameter for the same reason [revokeSharedAudience] is exported: it is
 * the only way to exercise the transaction, the marker bookkeeping and the notification
 * ordering without a live Firestore.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} callerUid The signed-in caller's UID.
 * @param {?string} requestedPartnerId Which co-parent to unpair from. Null means "the only
 *   one", which is what a build that predates multiple families sends; with several, a null
 *   is refused rather than guessed at.
 * @param {{notifyPartner: (boolean|undefined)}=} options `notifyPartner: false` skips the
 *   `pairing_removed` push. Only account deletion passes it, and only for a co-parent who is
 *   about to be told something more specific — that the account is gone and their thread is kept
 *   for them to export (`coparent_account_deleted`, see [retainOrDeleteConversations]). Two pushes
 *   for one departure would be one too many, and the generic one is the less truthful of the two.
 * @return {Promise<Object>} `{unpairedFrom, revokedDocuments}`: the former partner's UID
 *   (null when no intact link was torn down) and how many documents the sweep narrowed.
 */
async function unpairCoParentImpl(db, callerUid, requestedPartnerId, options) {
  const notifyPartner = !(options && options.notifyPartner === false);
  const callerRef = db.collection('users').doc(callerUid);

  const result = await db.runTransaction(async (tx) => {
    const callerSnap = await tx.get(callerRef);
    const callerData = callerSnap.exists ? callerSnap.data() : {};
    const partners = partnersOf(callerData);

    // **One family, not "the" pairing.** A person may co-parent with more than one other
    // adult, so the caller names which relationship to end. Naming somebody they do not
    // co-parent with ends nothing rather than half-clearing the wrong link.
    //
    // Omitted is still valid and means "the only one", which is what a build that predates
    // multiple families sends. With several, an unnamed target is refused instead of guessed
    // at: ending the wrong relationship deletes that pair's custody schedule and money
    // agreement, and there is no undo.
    let partnerId = null;
    if (requestedPartnerId) {
      partnerId = partners.includes(requestedPartnerId) ? requestedPartnerId : null;
    } else if (partners.length === 1) {
      partnerId = partners[0];
    } else if (partners.length > 1) {
      throw new functions.https.HttpsError(
          'invalid-argument', 'Name which co-parent to unpair from',
          {reason: 'ambiguous-partner'});
    }
    // Set by earlier calls whose sweeps did not finish. Resuming them is the only way
    // those documents ever get narrowed: once partnerId is cleared, nothing else
    // remembers who the ex-partner was.
    //
    // **Except for an ex who is a co-parent again.** Pairing clears the entry
    // (`acceptPairingInvitationImpl`), but a marker written before it did, or by a sweep that
    // failed after the re-pair, still names a live family — and resuming it here tore that
    // family's audiences apart while ending a different one. Such an entry is dropped from the
    // marker in this transaction, whatever else the call does.
    const recorded = pendingRevocations(callerData.pendingRevocationOf);
    const unfinished = recorded.filter((uid) => uid === partnerId || !partners.includes(uid));

    if (!partnerId) {
      if (unfinished.length !== recorded.length) {
        tx.update(callerRef, {
          pendingRevocationOf: unfinished.length > 0 ? unfinished : FieldValue.delete(),
        });
      }
      return {unpairedFrom: null, revokeFrom: unfinished};
    }

    // Accumulate: never drop an ex-partner an earlier sweep failed to reach.
    const revokeFrom = unfinished.includes(partnerId) ?
      unfinished : unfinished.concat([partnerId]);

    const partnerRef = db.collection('users').doc(partnerId);
    const partnerSnap = await tx.get(partnerRef);

    // The shared custody document belongs to this pair specifically; it goes regardless
    // of which branch below runs.
    tx.delete(db.collection('custody_models').doc(custodyModelKey(callerUid, partnerId)));

    // The pair's money agreement goes with it, at the same derived key and for the same
    // reason: left behind, it would silently reattach if these two ever re-paired, and a
    // split neither of them remembers agreeing would start pricing their expenses again.
    tx.delete(db.collection('family_settings').doc(custodyModelKey(callerUid, partnerId)));

    // And its child support agreement (25 October 2026), for the same reason. The payments the
    // two made stay: they are the family's history, read from Family -> Earlier families.
    tx.delete(db.collection('support_agreements').doc(custodyModelKey(callerUid, partnerId)));

    // And the relationship itself. This one is not tidiness: `families/{id}.members` is what
    // grants access to everything the pair shares, so leaving it behind leaves the ex-partner
    // reading this household after the unpair — the sweep below narrows documents, but a live
    // membership would let them all back in.
    tx.delete(db.collection('families').doc(custodyModelKey(callerUid, partnerId)));

    // Calendar sharing ends atomically with the family (M8): by id, in this transaction, so a
    // failed best-effort cleanup afterwards can never leave a granted share to revive on a
    // re-pair.
    deleteCalendarSharing(tx, db, custodyModelKey(callerUid, partnerId), callerUid, partnerId);

    // Re-verify the link is still mutually intact before clearing it. If the
    // partner has already unpaired or re-paired with someone else, the link
    // this call was asked to remove is already gone from their side — but the
    // caller is still pointing at them, so clear the caller's own half.
    // Returning without doing so left anyone whose ex deleted their account
    // permanently "paired", with no way out: the unpair button would keep
    // succeeding and keep changing nothing.
    //
    // Mutual means *either* shape of the partner's document names the caller. Comparing the
    // singular `partnerId` alone treated every multi-family link as half-torn from the second
    // co-parent's side — Alice, paired with Bob and then Carol, keeps `partnerId: bob`, so Carol
    // unpairing from her cleared only Carol's half, left Alice's `partnerIds` naming Carol, and
    // `isPartnerOf(alice)` stayed true for Carol after the app had reported the link ended.
    if (!partnerSnap.exists || !partnersOf(partnerSnap.data()).includes(callerUid)) {
      tx.update(callerRef, withPartnerRemoved(callerData, partnerId, {
        pendingRevocationOf: revokeFrom,
      }));
      // No notification: there is no intact link, and the other side either does
      // not exist or is already paired with somebody else. The sweep still runs —
      // a half-torn link leaves the shared documents just as exposed.
      return {
        unpairedFrom: null,
        revokeFrom: revokeFrom,
        endedFamilyId: custodyModelKey(callerUid, partnerId),
      };
    }

    tx.update(callerRef, withPartnerRemoved(callerData, partnerId, {
      pendingRevocationOf: revokeFrom,
    }));
    tx.update(partnerRef, withPartnerRemoved(partnerSnap.data(), callerUid, {}));

    return {
      unpairedFrom: partnerId,
      callerName: callerData.name || 'Your co-parent',
      revokeFrom: revokeFrom,
      endedFamilyId: custodyModelKey(callerUid, partnerId),
    };
  });

  // Queued before the sweep: the transaction has committed, so the link really is gone,
  // and this is the only attempt on which `unpairedFrom` is non-null. See the block
  // comment above for why queuing it after the sweep lost it altogether.
  if (result.unpairedFrom && notifyPartner) {
    try {
      await db.collection('notification_queue').add({
        targetUserId: result.unpairedFrom,
        data: {
          type: 'pairing_removed',
          actorName: result.callerName || '',
          // The family that ended (M-8), so a phone in two families opens the right one.
          familyId: result.endedFamilyId,
        },
        status: 'pending',
        createdAt: FieldValue.serverTimestamp(),
      });
    } catch (err) {
      console.error(
          `Unpair notification could not be queued for ${result.unpairedFrom}`, err);
    }
  }

  // The family's professional grants end with the family (MON-18). A mediator was admitted by
  // two parents to one relationship; once it is gone there is nobody left to consent, and the
  // events the grant reads still carry the old `familyId`. After the transaction because a
  // query cannot run inside one here, and swallowed on failure for the reason the notice above
  // is: a leftover grant must not abort the revocation of shared audiences behind it. The
  // nightly sweep still bounds it by the grant's own expiry.
  if (result.endedFamilyId) {
    try {
      await deleteQueryInBatches(db, db.collection('professional_grants')
          .where('familyId', '==', result.endedFamilyId));
    } catch (err) {
      console.error(`Professional grants for ${result.endedFamilyId} were not removed`, err);
    }
    // The same for a calendar friend admitted to this family (item 16, M-6). The events rule
    // would still admit them to every event that keeps the old `familyId` — which is all of the
    // ex-partner's history — until the grant's own expiry, up to a year out. The family that
    // invited them no longer exists to answer for them, so the grant ends with it. Friends of
    // the caller's *other* families carry other ids and are not touched.
    try {
      await deleteQueryInBatches(db, db.collection('calendar_friends')
          .where('familyId', '==', result.endedFamilyId));
    } catch (err) {
      console.error(`Calendar-friend grants for ${result.endedFamilyId} were not removed`, err);
    }
    // Stickers are kept while the family exists (October 2026, owner decision): a badge from a
    // relationship that ended is not one either parent asked to keep.
    try {
      await deleteQueryInBatches(db, db.collection('stickers')
          .where('familyId', '==', result.endedFamilyId));
    } catch (err) {
      console.error(`Stickers of ${result.endedFamilyId} were not removed`, err);
    }
    // Consent-based busy-time sharing (December 2026): ended by id in the transaction (M8);
    // this query is only a backstop for anything stamped with the family under another id.
    for (const collection of ['calendar_shares', 'availability']) {
      try {
        await deleteQueryInBatches(db, db.collection(collection)
            .where('familyId', '==', result.endedFamilyId));
      } catch (err) {
        console.error(`${collection} of ${result.endedFamilyId} were not removed`, err);
      }
    }
  }

  let revokedDocuments = 0;
  let remaining = result.revokeFrom.slice();
  for (const exPartnerId of result.revokeFrom) {
    try {
      revokedDocuments += await revokeSharedAudience(db, callerUid, exPartnerId);
      remaining = remaining.filter((uid) => uid !== exPartnerId);
      // Clear this entry as soon as its own sweep is done, so a later failure cannot
      // undo the bookkeeping for the ones that already finished.
      await callerRef.update({
        pendingRevocationOf: remaining.length > 0 ?
          remaining : FieldValue.delete(),
      });
    } catch (err) {
      console.error(`Shared-audience revocation failed for ${callerUid}`, err);
      throw new functions.https.HttpsError(
          'internal',
          'Unpaired, but shared access was not fully revoked. Please try again.',
          {reason: 'revocation-incomplete'});
    }
  }

  return {unpairedFrom: result.unpairedFrom, revokedDocuments: revokedDocuments};
}

exports.unpairCoParentImpl = unpairCoParentImpl;

// 540 seconds, as `deleteAccount` has: the audience sweep behind an unpair narrows every record
// the pair ever shared, in both directions, and a sweep cut off at the default 60 seconds leaves
// `pendingRevocationOf` for the next call to resume — correct, but it tells the parent the unpair
// failed when it only ran out of time.
exports.unpairCoParent = regional.runWith({timeoutSeconds: 540}).https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError('unauthenticated', 'Sign in first');
  }
  // Optional, and absent is not an error: a build that predates multiple families sends
  // nothing and means "the only one". See [unpairCoParentImpl] for what happens when there
  // is more than one and nobody said which.
  const partnerId = data && data.partnerId ? String(data.partnerId) : null;
  return unpairCoParentImpl(admin.firestore(), context.auth.uid, partnerId);
});

/**
 * The caller's email address, but **only when Firebase has verified it**.
 *
 * Every `accept*InvitationImpl` refuses an invitation addressed to somebody else by comparing
 * `invite.toEmail` against the address the caller presents. That comparison is only worth
 * anything if the address is proven, and `context.auth.token.email` does not prove one: Firebase
 * fills it in for an email/password account the moment it is registered, with no verification
 * step in between. So anybody who knew the address an invitation was sent to could register it,
 * be handed a token claiming it, and redeem the invitation — and an invitation is a bearer
 * credential for a co-parent link, a child's record, or a family's calendar.
 *
 * Returning '' for an unverified caller is what makes them fail that comparison: an invitation
 * with a `toEmail` no longer matches. A **code-based** invitation carries `toEmail: ''` and is
 * unaffected, which is correct — there the six-character code is the credential, and it was
 * delivered out of band to whoever holds it.
 *
 * Google sign-in always carries a verified address, so the ordinary path does not notice this.
 * An email/password user who has not confirmed their address can still pair by code.
 *
 * @param {?{auth: ?{token: ?Object}}} context The `onCall` context.
 * @return {string} The verified address, or ''.
 */
function verifiedEmailOf(context) {
  const token = (context && context.auth && context.auth.token) || {};
  return token.email_verified === true && typeof token.email === 'string' ? token.email : '';
}

exports.verifiedEmailOf = verifiedEmailOf;

/**
 * Resolves an invitation reference from a code or a document id.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {{code: ?string, invitationId: ?string}} ref Identifier.
 * @return {Promise<FirebaseFirestore.DocumentReference>} The invitation.
 */
async function findInvitation(db, ref) {
  if (ref.invitationId) {
    const doc = await db.collection('invitations').doc(ref.invitationId).get();
    if (!doc.exists) {
      throw new functions.https.HttpsError(
          'not-found', 'Invitation not found', {reason: 'not-found'});
    }
    return doc.ref;
  }

  const query = await db.collection('invitations')
      .where('code', '==', ref.code)
      .where('status', '==', 'pending')
      .limit(2)
      .get();

  if (query.size !== 1) {
    throw new functions.https.HttpsError(
        'not-found', 'Invitation not found', {reason: 'not-found'});
  }
  return query.docs[0].ref;
}

/**
 * Every co-parent a user document names, in either shape it may carry.
 *
 * A person may co-parent with more than one other adult (docs/DESIGN-multi-family.md, M-4), so
 * the stored answer is `partnerIds`, an array. `partnerId` — the single field that came before
 * it — is still written, and still read here, because a co-parent on an older build knows only
 * that one; it is dropped in M-5.
 *
 * The two are unioned rather than one winning, so a document mid-migration, carrying a
 * `partnerId` the array has not caught up with, names both.
 *
 * @param {?Object} data A user document's data, or null/undefined.
 * @return {!Array<string>} The co-parents' UIDs, de-duplicated, blanks removed.
 */
function partnersOf(data) {
  const d = data || {};
  const many = Array.isArray(d.partnerIds) ? d.partnerIds : [];
  const one = typeof d.partnerId === 'string' && d.partnerId ? [d.partnerId] : [];
  return Array.from(new Set(many.concat(one).filter(
      (uid) => typeof uid === 'string' && uid.length > 0)));
}

exports.partnersOf = partnersOf;

/**
 * The two parent slots after pairing.
 *
 * "mom" and "dad" are slot identifiers, not roles: no user picks them and no screen shows
 * them. What matters is only that the two parents end up in different slots, so custody,
 * event ownership and parent colours can tell them apart. The inviter keeps whatever slot
 * they already had — their existing events are stamped with it — and the accepter takes the
 * other one, which is why the accepter's device has re-stamping to do (ParentSlotMigrator).
 *
 * The accepter's own stored slot never factors in: their slot is always the strict
 * inverse of the inviter's, whatever value they currently carry.
 *
 * @param {string|undefined} inviterRole Slot stored on the inviter, if any.
 * @return {{inviterRole: string, accepterRole: string}} The slots to write.
 */
function assignSlots(inviterRole) {
  const inviter = inviterRole === 'dad' ? 'dad' : 'mom';
  return {inviterRole: inviter, accepterRole: inviter === 'mom' ? 'dad' : 'mom'};
}
exports.assignSlots = assignSlots;

/**
 * The two slots a pairing writes, and whether the inviter's moved — without moving an accepter who
 * already co-parents with somebody else.
 *
 * A slot belongs to the family (25 October 2026, owner decision): `families/{id}.slots` is the
 * truth, and `users/{uid}.role` is the mirror an older build reads — this parent's slot in their
 * first family, never moved by a later one. [assignSlots] keeps the inviter's slot and gives the
 * accepter the other one, which would move an accepter who already holds a slot with their first
 * co-parent: the two parents of that family would then share a colour, and the accepter's phone
 * would re-stamp every record and invert its custody pattern. So such an accepter's **profile**
 * keeps their slot:
 *
 * - an inviter with no other family takes the other one (October 2026, tester report: a parent
 *   with a family could share her code but not enter a new co-parent's). Their slot is read by
 *   nobody else, so moving it is the ordinary first pairing seen from the other side; the move is
 *   marked on their profile (`slotMovedAt`) so their phone re-stamps what it holds;
 * - an inviter who co-parents elsewhere in the same slot keeps theirs too. The new family takes
 *   the inviter's slot for the inviter and the other for the accepter, in `families/{id}.slots`
 *   only: the accepter's profile keeps the slot of their first family ([accepterProfileRole]),
 *   and the app reads the slot of each family from the family. This used to be refused
 *   (`slot-conflict`), which left two parents who both had a family unable to link at all.
 *
 * @param {?Object} inviter The inviter's user document.
 * @param {?Object} accepter The accepter's user document.
 * @return {{inviterRole: string, accepterRole: string, inviterMoved: boolean,
 *     accepterProfileRole: ?string}} The family's slots, whether the inviter's profile slot moved,
 *     and the slot the accepter's profile keeps when it is not the family's (null otherwise).
 */
function slotsForPairing(inviter, accepter) {
  const slots = assignSlots((inviter || {}).role);
  const held = (accepter || {}).role;
  const holdsSlot = held === 'mom' || held === 'dad';
  if (!holdsSlot || partnersOf(accepter).length === 0 || held === slots.accepterRole) {
    return Object.assign({}, slots, {inviterMoved: false, accepterProfileRole: null});
  }
  if (partnersOf(inviter).length === 0) {
    return {
      inviterRole: held === 'mom' ? 'dad' : 'mom', accepterRole: held, inviterMoved: true,
      accepterProfileRole: null,
    };
  }
  return Object.assign({}, slots, {inviterMoved: false, accepterProfileRole: held});
}
exports.slotsForPairing = slotsForPairing;

/**
 * The update that removes exactly one co-parent from a user document.
 *
 * Three fields move together, and the reason each one does:
 *
 * - `partnerIds` loses that uid and keeps the rest, because ending one relationship must not
 *   end another. `arrayRemove` rather than a rewritten array, so a concurrent accept adding a
 *   third co-parent is not clobbered by a stale read.
 * - `partnerId` — the singular field an older build reads — is re-pointed at whichever
 *   relationship survives, and blanked when none does. Leaving it naming the ex-partner would
 *   leave that build showing a family the account is no longer in.
 * - `pairedAt` is cleared only when the last relationship goes. It describes "when this account
 *   became a co-parent", and it is still true while any remain.
 *
 * @param {?Object} data The user document's data before the removal.
 * @param {string} removedUid The co-parent to drop.
 * @param {!Object} extra Further fields to set in the same update.
 * @return {!Object} The update map.
 */
function withPartnerRemoved(data, removedUid, extra) {
  const remaining = partnersOf(data).filter((uid) => uid !== removedUid);
  return Object.assign({
    partnerIds: FieldValue.arrayRemove(removedUid),
    partnerId: remaining[0] || '',
    pairedAt: remaining.length > 0 ? (data || {}).pairedAt || null : null,
  }, extra);
}

exports.withPartnerRemoved = withPartnerRemoved;

/**
 * The UIDs allowed to invoke `backfillParentSlots`.
 *
 * Read fresh from `process.env.BACKFILL_ADMIN_UIDS` on every call rather than cached at
 * module load, so tests can set it per-case. A re-slotting migration is not a user-facing
 * feature — "is authenticated" is not a strong enough gate for a callable that rewrites
 * someone else's `role` field — so the caller's uid must appear on this list.
 *
 * Populated at deploy time from `functions/.env` (see "Admin operations" in
 * `functions/README.md`), which the Firebase CLI loads into `process.env` for every
 * function — 1st and 2nd gen alike — with no extra binding on the function itself. That is
 * deliberately not a Secret Manager secret: a secret additionally requires
 * `functions.runWith({secrets: [...]})` on the callable that reads it, and without that
 * binding the value never reaches `process.env` at runtime even though `firebase
 * functions:secrets:set` reports success — which would leave this gate impossible to open by
 * the very route that looks like it should open it.
 *
 * @return {!Array<string>} The operator UIDs, or an empty list if none are configured.
 */
function backfillAdminUids() {
  const raw = process.env.BACKFILL_ADMIN_UIDS || '';
  return raw.split(',').map((uid) => uid.trim()).filter((uid) => uid.length > 0);
}

exports.backfillAdminUids = backfillAdminUids;

/**
 * Whether an `onCall` context belongs to an allow-listed backfill operator.
 *
 * Split out from `backfillParentSlots` itself so the gate — the allow-list check — can be
 * exercised directly for the uid it is supposed to *admit*, not only for the ones it
 * refuses. Testing only the refusal path leaves a gate that is broken **closed** (the wrong
 * env var name, an inverted condition) invisible: every "refuses ..." case would still pass,
 * since none of them ever supplies a uid the code is supposed to let through.
 *
 * @param {?{auth: ?{uid: string}}} context The `onCall` context.
 * @return {boolean} Whether the caller may invoke the backfill.
 */
function isBackfillOperator(context) {
  return Boolean(context && context.auth && backfillAdminUids().includes(context.auth.uid));
}

exports.isBackfillOperator = isBackfillOperator;

/**
 * A stored parent-slot value, normalized the same way `assignSlots` normalizes one: anything
 * other than `'dad'` is `'mom'`.
 *
 * Exists so "does this pair already hold two distinct slots" can be decided without
 * re-deriving that rule. Comparing two stored `role` values with plain `!==` would call a
 * pair "already separated" the moment one side is a stale or invalid value — `undefined`,
 * `''`, a typo — that happens to differ textually from `'mom'`, even though `assignSlots`
 * would treat both as the same slot.
 *
 * @param {string|undefined} role A stored slot value.
 * @return {string} `'dad'` or `'mom'`.
 */
function normalizedSlot(role) {
  return assignSlots(role).inviterRole;
}

exports.normalizedSlot = normalizedSlot;

/**
 * A stored `caresFor` value, as a string this can safely write into a family document.
 *
 * `users/{uid}.caresFor` is the constant names joined by `|` (`FamilyKind.toStored`), absent on
 * every account that predates the question and `''` on one that answered and then cleared it.
 * All three of those mean "has not said", and `FamilyKind.effective` reads an empty union as
 * everything — so they collapse to `''` here rather than being distinguished.
 *
 * Anything that is not a string is discarded rather than coerced: `String(undefined)` is the
 * four characters `undefined`, which `fromStored` would read as an unknown name and drop, but
 * only after it had been written into the document and read by both phones.
 *
 * @param {*} caresFor The value stored on a user document, whatever shape it is in.
 * @return {string} The same stored form, or `''`.
 */
function storedKinds(caresFor) {
  return typeof caresFor === 'string' ? caresFor : '';
}

exports.storedKinds = storedKinds;

/**
 * Body of the `backfillParentSlots` callable — re-slots pairs that were created before
 * pairing started assigning distinct slots.
 *
 * Every pair created before this feature has both parents stamped `"mom"`, because
 * `DEFAULT_ROLE` gave everyone that value and pairing never changed it. Afterwards the two
 * user documents are symmetric — nothing on either one says who actually accepted — so this
 * reads `acceptedBy` off the invitation that created the pair, which is the one record that
 * still remembers.
 *
 * Every invitation returned by the query counts toward `scanned`, even the ones this then
 * skips — a migration whose only report is a bare "ok" cannot be checked afterwards, and
 * that is doubly true for the invitations lacking `acceptedBy`: those name the pairs the spec
 * calls *permanently* unrepairable, so how many of them exist is exactly what an operator
 * needs to see, not a count silently folded into "0 scanned, 0 skipped".
 *
 * Skipped, not guessed at, when:
 * - the invitation carries no `acceptedBy` (never accepted, or accepted before that field
 *   existed) — `skippedReasons.noAccepter`;
 * - either user document is missing (the account was deleted) —
 *   `skippedReasons.missingAccount`;
 * - the two users exist but are not *currently* mutually paired with each other — an
 *   invitation accepted and later unpaired, or re-paired with someone else, must not re-slot
 *   two people who are no longer, or never were, each other's live co-parent —
 *   `skippedReasons.notPaired`;
 * - either of them co-parents with somebody else as well — a slot is one per person, so moving
 *   it would move them in their other family too — `skippedReasons.multiFamily`;
 * - the inviter and accepter already hold the same normalized slot as each other is false —
 *   i.e. they already hold different slots — `skippedReasons.alreadySeparated`. Running this
 *   twice must look like running it once, and a pair a previous run (or a manual fix) already
 *   separated must not be flipped back.
 *
 * A pair with no surviving invitation at all is never seen by this function in the first
 * place, which is the correct outcome: guessing which parent to move would risk re-stamping
 * the wrong person's events, so those pairs are left indistinct until one of them re-saves.
 *
 * A failure processing one invitation — a malformed document (e.g. a missing
 * `fromUserId`, which makes `db.collection('users').doc(...)` throw synchronously) or a
 * transient Firestore error — is caught per-invitation and counted under `failed` rather than
 * aborting the run: a migration with no undo must not discard the outcome for every pair it
 * already reasoned about, or already wrote, because one later pair was broken.
 *
 * Reuses `assignSlots(inviterRole)` rather than re-deriving the two slots, so this and the
 * accept path can never disagree about what "separated" means.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @return {Promise<{scanned: number, updated: number, skipped: number, failed: number,
 *   skippedReasons: {noAccepter: number, missingAccount: number, notPaired: number,
 *   multiFamily: number,
 *   alreadySeparated: number}}>} What the migration did: how many accepted invitations were
 *   examined, how many pairs were re-slotted, and how many were skipped or failed, each
 *   broken down by reason.
 */
async function backfillParentSlotsImpl(db) {
  const summary = {
    scanned: 0,
    updated: 0,
    skipped: 0,
    failed: 0,
    skippedReasons: {
      noAccepter: 0,
      missingAccount: 0,
      notPaired: 0,
      multiFamily: 0,
      alreadySeparated: 0,
    },
  };

  const acceptedInvitations = await db.collection('invitations')
      .where('status', '==', 'accepted')
      .get();

  for (const doc of acceptedInvitations.docs) {
    summary.scanned++;
    const invite = doc.data();

    if (!invite.acceptedBy) {
      summary.skipped++;
      summary.skippedReasons.noAccepter++;
      continue;
    }

    try {
      const inviterId = invite.fromUserId;
      const accepterId = invite.acceptedBy;
      const inviterRef = db.collection('users').doc(inviterId);
      const accepterRef = db.collection('users').doc(accepterId);
      const [inviterSnap, accepterSnap] = await Promise.all([
        inviterRef.get(), accepterRef.get(),
      ]);

      if (!inviterSnap.exists || !accepterSnap.exists) {
        summary.skipped++;
        summary.skippedReasons.missingAccount++;
        continue;
      }

      const inviterData = inviterSnap.data();
      const accepterData = accepterSnap.data();
      const stillPaired = inviterData.partnerId === accepterId &&
        accepterData.partnerId === inviterId;

      if (!stillPaired) {
        summary.skipped++;
        summary.skippedReasons.notPaired++;
        continue;
      }

      // A slot is still stored once per person (`slotsForPairing`), so re-slotting
      // somebody who co-parents in another family moves them there too: that family's two
      // parents would share a slot and their phones would re-stamp every record. Not ours to
      // decide from one family's invitation.
      if (partnersOf(inviterData).length > 1 || partnersOf(accepterData).length > 1) {
        summary.skipped++;
        summary.skippedReasons.multiFamily++;
        continue;
      }

      if (normalizedSlot(inviterData.role) === normalizedSlot(accepterData.role)) {
        const slots = assignSlots(inviterData.role);
        await inviterRef.update({role: slots.inviterRole});
        await accepterRef.update({role: slots.accepterRole});
        // And the pair's family, if it has one, so the two copies of the slot cannot drift.
        // `update` on an existing document only: a `set` here would create a family carrying
        // `slots` and no `members`, and the read rule keys on `members` — a missing key is an
        // evaluation error in Rules, so that document would be unreadable by either parent
        // with no way back. Which is also why this is not the function that *creates* a
        // family; `backfillFamilyDocuments` is, and it reads the slots this just wrote.
        const familyRef = db.collection('families').doc(
            custodyModelKey(inviterId, accepterId));
        if ((await familyRef.get()).exists) {
          await familyRef.update({
            slots: {[inviterId]: slots.inviterRole, [accepterId]: slots.accepterRole},
          });
        }
        summary.updated++;
      } else {
        summary.skipped++;
        summary.skippedReasons.alreadySeparated++;
      }
    } catch (err) {
      console.error(`backfillParentSlots failed on invitation ${doc.id}`, err);
      summary.failed++;
    }
  }

  return summary;
}

exports.backfillParentSlotsImpl = backfillParentSlotsImpl;

/**
 * Body of the `backfillFamilyDocuments` callable — gives every pair already in production the
 * `families/{id}` document that pairing only started writing for pairs formed afterwards.
 *
 * `families/{id}.members` is what the security rules read to answer "may this person see this
 * record", and `slots`/`caresFor` are the two fields that stop being facts about a person the
 * moment somebody co-parents with two others (docs/DESIGN-multi-family.md, M-3). None of that
 * reaches a pair whose accept ran before M-1, so without this pass those pairs would sit on the
 * `users/{uid}` fallback forever and no family-keyed feature could ever be switched on for them.
 *
 * **The source is `users`, not `invitations`, and that is the difference from
 * [backfillParentSlotsImpl].** That one has to know *who accepted* — the two profiles are
 * symmetric afterwards and only the invitation remembers — so a pair whose invitation was
 * deleted is beyond its help. A family needs no such fact: any two accounts that name each other
 * are a family, whatever paperwork survives. Reading the live `partnerId` on both sides is also
 * what keeps a stale one-sided link from inventing one.
 *
 * A pair is seen twice, once from each member, and the second sighting is dropped rather than
 * counted: `scanned` is pairs examined, not user rows read.
 *
 * Skipped, not guessed at, when:
 * - the named partner's document is gone (a deleted account) — `skippedReasons.missingAccount`;
 * - the two do not name *each other* — `skippedReasons.notMutual`. A one-sided `partnerId` is
 *   what an interrupted unpair leaves behind, and turning it into a family would hand somebody
 *   membership of a relationship the other person has already left;
 * - the family document already carries all three fields — `skippedReasons.alreadyComplete`. A
 *   second run must look like the first, and a `caresFor` either parent has edited since must
 *   not be reset to what their profile happened to say.
 *
 * `slots` records what the two profiles hold **right now**, normalized the way `assignSlots`
 * normalizes: this does not decide who is parent 1: that needs the invitation, and it is
 * [backfillParentSlotsImpl]'s job. A pair that one has not separated yet lands here with both
 * members in the same slot, which is faithful and is counted as `sameSlot` so an operator can
 * see it. **Run `backfillParentSlots` first.** Run in the other order and nothing is lost —
 * that function updates an existing family's `slots` as it separates a pair — but the operator
 * then has to run it knowing this one already went.
 *
 * A failure on one pair is caught and counted rather than aborting: a migration with no undo
 * must not discard what it already wrote because a later pair was malformed.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @return {Promise<{scanned: number, created: number, updated: number, skipped: number,
 *   failed: number, sameSlot: number, skippedReasons: {missingAccount: number,
 *   notMutual: number, alreadyComplete: number}}>} What the migration did.
 */
async function backfillFamilyDocumentsImpl(db) {
  const summary = {
    scanned: 0,
    created: 0,
    updated: 0,
    skipped: 0,
    failed: 0,
    sameSlot: 0,
    skippedReasons: {
      missingAccount: 0,
      notMutual: 0,
      alreadyComplete: 0,
    },
  };

  const users = await db.collection('users').get();
  const seen = new Set();

  for (const doc of users.docs) {
    const uid = doc.id;
    const user = doc.data() || {};
    const partnerId = user.partnerId;

    // Unpaired, or a document that names itself — neither is a relationship, and neither is
    // an error worth counting.
    if (typeof partnerId !== 'string' || !partnerId || partnerId === uid) {
      continue;
    }

    const familyId = custodyModelKey(uid, partnerId);
    if (seen.has(familyId)) {
      continue;
    }
    seen.add(familyId);
    summary.scanned++;

    try {
      const partnerSnap = await db.collection('users').doc(partnerId).get();
      if (!partnerSnap.exists) {
        summary.skipped++;
        summary.skippedReasons.missingAccount++;
        continue;
      }
      const partner = partnerSnap.data() || {};
      if (partner.partnerId !== uid) {
        summary.skipped++;
        summary.skippedReasons.notMutual++;
        continue;
      }

      const familyRef = db.collection('families').doc(familyId);
      const familySnap = await familyRef.get();
      const family = familySnap.exists ? (familySnap.data() || {}) : {};
      if (family.members && family.slots && family.caresFor) {
        summary.skipped++;
        summary.skippedReasons.alreadyComplete++;
        continue;
      }

      const mySlot = normalizedSlot(user.role);
      const theirSlot = normalizedSlot(partner.role);
      if (mySlot === theirSlot) {
        summary.sameSlot++;
      }

      // `set` with merge rather than `update`: the document may not exist at all, and where it
      // does — an M-1 pairing that wrote `members` before `slots` and `caresFor` existed — the
      // fields it already has must survive. Only the missing ones are supplied, so a `caresFor`
      // a parent has since edited through the app is never rolled back to their profile's copy.
      const patch = {};
      if (!family.members) {
        patch.members = [uid, partnerId].sort();
      }
      if (!family.slots) {
        patch.slots = {[uid]: mySlot, [partnerId]: theirSlot};
      }
      if (!family.caresFor) {
        patch.caresFor = {
          [uid]: storedKinds(user.caresFor),
          [partnerId]: storedKinds(partner.caresFor),
        };
      }
      await familyRef.set(patch, {merge: true});

      if (familySnap.exists) {
        summary.updated++;
      } else {
        summary.created++;
      }
    } catch (err) {
      console.error(`backfillFamilyDocuments failed on ${familyId}`, err);
      summary.failed++;
    }
  }

  return summary;
}

exports.backfillFamilyDocumentsImpl = backfillFamilyDocumentsImpl;

/**
 * The six collections a co-parenting pair shares, and the field on each that names its author.
 *
 * A change request is the odd one: it names both adults directly, so its "author" field is
 * `requestedBy` rather than the `createdByFirebaseUid` the other five carry.
 */
const FAMILY_SCOPED_COLLECTIONS = [
  {name: 'events', authorField: 'createdByFirebaseUid'},
  {name: 'expenses', authorField: 'createdByFirebaseUid'},
  {name: 'budgets', authorField: 'createdByFirebaseUid'},
  {name: 'child_info', authorField: 'createdByFirebaseUid'},
  {name: 'pets', authorField: 'createdByFirebaseUid'},
  {name: 'change_requests', authorField: 'requestedBy'},
];

exports.FAMILY_SCOPED_COLLECTIONS = FAMILY_SCOPED_COLLECTIONS;

/** Firestore's hard cap on operations in one batched write. */
const FAMILY_ID_BATCH_LIMIT = 450;

/**
 * Whether a stored `familyId` is the "no family named" value: absent, `''`, or not a string.
 *
 * `''` is what a null becomes on the wire (`familyId ?: ""` on every client writer), so it is the
 * shape a record written before its author paired actually carries.
 *
 * @param {*} stored The document's `familyId` field.
 * @return {boolean} True when the record names no family.
 */
function isBlankFamilyId(stored) {
  return typeof stored !== 'string' || stored === '';
}

exports.isBlankFamilyId = isBlankFamilyId;

/**
 * Whether one of [uid]'s own records carries evidence of a co-parenting relationship other than
 * the one with [partnerId] — a second adult it names, or a family it is already stamped with.
 *
 * Read off records the caller has already fetched, so it costs nothing. Each signal is a field a
 * client writes only while paired with that person:
 *
 * - a non-blank `familyId` naming any family but [familyId] (stamped at create since M-2);
 * - an expense's `splitBetween` naming a third uid (`addExpense` names both parents);
 * - an event's `sharedWith` naming a third uid (events carry no guests; unpair narrows the list,
 *   but only once its sweep has run — `pendingRevocationOf` covers the window before that);
 * - a change request addressed (`requestedTo`) to anybody but [partnerId].
 *
 * @param {string} collection The record's collection.
 * @param {!Object} data The record.
 * @param {string} uid The author.
 * @param {string} partnerId The author's one current co-parent.
 * @param {string} familyId `FamilyKey.of(uid, partnerId)`.
 * @return {boolean} True when the record belongs to, or names, another relationship.
 */
function recordNamesAnotherRelationship(collection, data, uid, partnerId, familyId) {
  if (!isBlankFamilyId(data.familyId) && data.familyId !== familyId) {
    return true;
  }
  const outsider = (other) =>
    typeof other === 'string' && other !== '' && other !== uid && other !== partnerId;
  if (collection === 'expenses' && Array.isArray(data.splitBetween)) {
    return data.splitBetween.some(outsider);
  }
  if (collection === 'events' && Array.isArray(data.sharedWith)) {
    return data.sharedWith.some(outsider);
  }
  if (collection === 'change_requests') {
    return outsider(data.requestedTo);
  }
  return false;
}

exports.recordNamesAnotherRelationship = recordNamesAnotherRelationship;

/**
 * Whether [uid] has an accepted co-parent invitation, in either direction, with anybody but
 * [partnerId] — the one trace an ended relationship leaves once unpair has cleaned up after it.
 *
 * Guest and friend invitations are not co-parenting and are ignored, as are invitations that were
 * never accepted. Accepted invitations are not deleted by anything but account deletion, which
 * is what makes them worth asking.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} uid The person.
 * @param {string} partnerId Their one current co-parent.
 * @return {Promise<boolean>} True when they have co-parented with somebody else before.
 */
async function hadAnotherCoParent(db, uid, partnerId) {
  const everyone = await coParentsByInvitation(db, uid);
  return everyone.some((other) => other !== partnerId);
}

exports.hadAnotherCoParent = hadAnotherCoParent;

/**
 * Everybody [uid] has ever co-parented with, as far as accepted co-parent invitations in either
 * direction say — current co-parents included. The evidence [hadAnotherCoParent] reads, and what
 * account deletion reads to find the parenting plans of relationships that already ended.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} uid The person.
 * @return {Promise<!Array<string>>} The other parties' uids, each once.
 */
async function coParentsByInvitation(db, uid) {
  const [sent, accepted] = await Promise.all([
    db.collection('invitations').where('fromUserId', '==', uid).get(),
    db.collection('invitations').where('acceptedBy', '==', uid).get(),
  ]);
  const others = new Set();
  sent.docs.concat(accepted.docs).forEach((doc) => {
    const invite = doc.data() || {};
    if (!isAcceptedCoParentInvitation(invite)) return;
    const other = invite.fromUserId === uid ? invite.acceptedBy : invite.fromUserId;
    if (typeof other === 'string' && other !== '' && other !== uid) others.add(other);
  });
  return Array.from(others);
}

exports.coParentsByInvitation = coParentsByInvitation;

/**
 * Whether [invite] made two people co-parents: accepted, and not a guest's, a calendar friend's or
 * a professional's. What [coParentsByInvitation] counts, and what account deletion keeps.
 *
 * @param {!Object} invite The invitation's data.
 * @return {boolean} Whether it is an accepted co-parent invitation.
 */
function isAcceptedCoParentInvitation(invite) {
  return invite.status === 'accepted' &&
    invite.kind !== GUEST_INVITATION && invite.kind !== FRIEND_INVITATION &&
    invite.kind !== PROFESSIONAL_INVITATION;
}

/**
 * Stamps [uid]'s own unstamped records with the one family they can be said to belong to — or,
 * when that family cannot be decided from what the server holds, stamps nothing and says why.
 *
 * **The policy is the client's, moved server-side.** `FamilyIdBackfill` stamps every null local
 * row with the family the device knows of, the moment there is one: a record written while its
 * author was unpaired is "mine alone" only until there is a family to share it with (CLAUDE.md
 * items 18 and 22). What it never did is reach the remote copy, so an expense recorded before
 * pairing stayed `familyId: ""` on the server and, under the family-keyed read rules, invisible
 * to the co-parent. This is the remote half of the same step.
 *
 * **It stamps only when the answer is not a guess.** "The family" means exactly one live,
 * mutual co-parent, and a person who has never been in another co-parenting relationship. In
 * every other case nothing is written and the reason is returned:
 *
 * - `unpaired` — nobody to share with; a blank is the right value and is not counted.
 * - `ambiguous` — more than one co-parent (`partnersOf` over `partnerIds` and `partnerId`).
 *   "Which of their families is this about" has no server-side answer, and the wrong one hands a
 *   record to a co-parent it was never about. `partnerId` alone is *not* consulted as a
 *   tie-breaker: since M-4 it is the family a phone happens to be showing.
 * - `missingAccount` / `notMutual` — the co-parent's profile is gone, or does not name this
 *   person back (an interrupted unpair). Reviving a half-ended relationship is not ours to do.
 * - `priorRelationship` — the person has one co-parent *now* but evidence of another before:
 *   an unfinished `pendingRevocationOf`, an accepted co-parent invitation with somebody else, or
 *   one of their own records naming another family or another adult. A blank record of theirs
 *   may then date from the earlier relationship, and stamping it with the current one would move
 *   an old household's expenses into a new household's ledger — the re-derivation item 18
 *   forbids. Residual: a relationship that left none of those traces is indistinguishable from
 *   none, and its unstamped records would be stamped. That is the same thing the client's
 *   `FamilyIdBackfill` already does to its local copy on re-pairing.
 *
 * For every reason but `unpaired` the blank records left behind are counted as `unresolved`, so
 * the operator sees how much a skip is costing rather than a bare "skipped".
 *
 * Only `familyId` is written — never `deletedAtMillis`/`deletedBy`, never `sharedWith` — and only
 * on a record whose `familyId` is blank, so a record that already names a family keeps it
 * (never re-derived) and a second run writes nothing. A tombstone is stamped like any record:
 * the stamp is what lets the co-parent's family-keyed query collect the deletion.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} uid The author whose records to stamp.
 * @param {?Object} user Their `users/{uid}` data.
 * @param {string=} expectedFamilyId When given, stamp only if the resolved family is this one
 *     (the trigger passes the family that was just created); anything else is `otherFamily`.
 * @return {Promise<{familyId: string, reason: string, stamped: number, unresolved: number,
 *   perCollection: !Object<string, number>}>} What was done; `reason` is `''` when it stamped.
 */
async function stampOwnBlankFamilyIds(db, uid, user, expectedFamilyId) {
  const result = {familyId: '', reason: '', stamped: 0, unresolved: 0, perCollection: {}};
  FAMILY_SCOPED_COLLECTIONS.forEach(({name}) => {
    result.perCollection[name] = 0;
  });

  const partners = partnersOf(user).filter((p) => p !== uid);
  if (partners.length === 0) {
    result.reason = 'unpaired';
    return result;
  }

  // Every record of theirs, read once: the stamping needs the blanks, the evidence check needs the
  // rest, and a skip needs the blanks counted.
  const owned = [];
  for (const {name, authorField} of FAMILY_SCOPED_COLLECTIONS) {
    const snap = await db.collection(name).where(authorField, '==', uid).get();
    snap.docs.forEach((d) => owned.push({name, doc: d, data: d.data() || {}}));
  }
  const blanks = owned.filter((r) => isBlankFamilyId(r.data.familyId));
  const skip = (reason) => {
    result.reason = reason;
    result.unresolved = blanks.length;
    return result;
  };

  if (partners.length > 1) {
    return skip('ambiguous');
  }
  const partnerId = partners[0];
  const partnerSnap = await db.collection('users').doc(partnerId).get();
  if (!partnerSnap.exists) {
    return skip('missingAccount');
  }
  if (!partnersOf(partnerSnap.data()).includes(uid)) {
    return skip('notMutual');
  }
  const familyId = custodyModelKey(uid, partnerId);
  if (expectedFamilyId && expectedFamilyId !== familyId) {
    return skip('otherFamily');
  }
  if (pendingRevocations((user || {}).pendingRevocationOf).length > 0 ||
      owned.some((r) => recordNamesAnotherRelationship(r.name, r.data, uid, partnerId, familyId))) {
    return skip('priorRelationship');
  }
  if (blanks.length > 0 && await hadAnotherCoParent(db, uid, partnerId)) {
    return skip('priorRelationship');
  }

  result.familyId = familyId;
  let batch = db.batch();
  let pending = 0;
  for (const {name, doc} of blanks) {
    batch.update(doc.ref, {familyId});
    pending++;
    result.perCollection[name]++;
    result.stamped++;
    if (pending === FAMILY_ID_BATCH_LIMIT) {
      await batch.commit();
      batch = db.batch();
      pending = 0;
    }
  }
  if (pending > 0) {
    await batch.commit();
  }
  return result;
}

exports.stampOwnBlankFamilyIds = stampOwnBlankFamilyIds;

/**
 * Body of the `backfillRecordFamilyIds` callable — stamps `familyId` on every record whose author
 * now has exactly one family, whether the record predates the field or predates the pairing.
 *
 * **This must finish before the family-scoped rules are deployed, not after.** `expenses` and
 * `budgets` are read by membership of the record's own family, with no fallback to "a co-parent
 * of the author" — deliberately, because such a fallback re-opens the leak it was meant to
 * soften: Firestore validates a query by its structure, so while any branch mentioned
 * `isPartnerOf(createdByFirebaseUid)`, the old `whereIn` query satisfied the rule and served a
 * second family's documents. A document with no `familyId` is therefore readable only by its
 * author, and a co-parent's whole expense history reads as empty until this has run.
 *
 * It is also the **repair for the pre-pairing records of CLAUDE.md item 22**: an expense or a
 * budget recorded while its author was unpaired uploads with `familyId: ""`, and the client never
 * re-uploads it after `FamilyIdBackfill` stamps its local row. The `onFamilyCreated` trigger
 * stamps those at the moment a pair forms; this callable is the backstop for anything that trigger
 * missed (a pair formed before it was deployed, a failed run, an upload that raced it), and is
 * safe to re-run at any time.
 *
 * Which records are stamped, and which are left and counted, is [stampOwnBlankFamilyIds]'s
 * decision — read it before changing anything here. In short: only when the author has exactly
 * one live, mutual co-parent and no trace of another relationship. Everything else is skipped
 * with a reason, and the blank records it leaves behind are summed into `unresolved`.
 *
 * It also stamps and re-keys the calendar-friend grants (M-6, L-5) — see
 * [backfillCalendarFriendFamilyIds]. Those are in here rather than in a callable of their own so
 * the ops runbook keeps four steps: a fifth one is a step somebody skips.
 *
 * It also moves each resolved author's personal photos into the family's folder (L-4,
 * [recordPhotos.movePhotosToFamily]) when a bucket is given — the backstop for a photo whose
 * record reached the server after `onFamilyCreated` had run.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {?Object=} bucket The Storage bucket; without it no photo is moved.
 * @return {Promise<{users: number, stamped: number, skipped: number, failed: number,
 *   unresolved: number, perCollection: !Object<string, number>, skippedReasons: {notMutual:
 *   number, missingAccount: number, unpaired: number, ambiguous: number,
 *   priorRelationship: number}, calendarFriends: {stamped: number, skipped: number,
 *   alreadyStamped: number, rekeyed: number}, photos: {moved: number, rewritten: number,
 *   missing: number}}>}
 *   What the migration did.
 */
async function backfillRecordFamilyIdsImpl(db, bucket) {
  const summary = {
    users: 0,
    stamped: 0,
    skipped: 0,
    failed: 0,
    unresolved: 0,
    perCollection: {},
    skippedReasons: {
      notMutual: 0, missingAccount: 0, unpaired: 0, ambiguous: 0, priorRelationship: 0,
    },
    calendarFriends: {stamped: 0, skipped: 0, alreadyStamped: 0, rekeyed: 0},
    photos: {moved: 0, rewritten: 0, missing: 0},
  };
  FAMILY_SCOPED_COLLECTIONS.forEach(({name}) => {
    summary.perCollection[name] = 0;
  });

  const users = await db.collection('users').get();

  for (const doc of users.docs) {
    const uid = doc.id;
    try {
      const outcome = await stampOwnBlankFamilyIds(db, uid, doc.data() || {});
      if (outcome.reason) {
        summary.skipped++;
        summary.skippedReasons[outcome.reason]++;
        summary.unresolved += outcome.unresolved;
        continue;
      }
      summary.users++;
      summary.stamped += outcome.stamped;
      Object.keys(outcome.perCollection).forEach((name) => {
        summary.perCollection[name] += outcome.perCollection[name];
      });
      if (bucket) {
        const photos = await recordPhotos.movePhotosToFamily(db, bucket, uid, outcome.familyId);
        Object.keys(summary.photos).forEach((key) => {
          summary.photos[key] += photos[key];
        });
      }
    } catch (err) {
      console.error(`backfillRecordFamilyIds failed for ${uid}`, err);
      summary.failed++;
    }
  }

  summary.calendarFriends = await backfillCalendarFriendFamilyIds(db);
  return summary;
}

exports.backfillRecordFamilyIdsImpl = backfillRecordFamilyIdsImpl;

/**
 * Body of the `onFamilyCreated` trigger — stamps both members' pre-pairing records with the family
 * that was just formed.
 *
 * This is what makes item 22's repair automatic rather than an operator's chore. A family document
 * is created only by Admin code (`acceptPairingInvitation`, `backfillFamilyDocuments`; the rules
 * refuse every client create), so the trigger's input is trusted, and it is created in the same
 * transaction that writes the two profiles' `partnerIds` — by the time it fires, the pairing it
 * describes is already visible to [stampOwnBlankFamilyIds].
 *
 * Each member is decided separately and with the same policy as the callable. The common case —
 * two people who each had nobody before — stamps both. A member for whom this is a second family
 * comes out `ambiguous` and keeps their blanks; the other member, whose only family this is, is
 * still stamped. `expectedFamilyId` guards the one race the trigger adds: if the pair has already
 * unpaired and re-paired elsewhere by the time it runs, nothing is stamped with a family that is
 * no longer theirs.
 *
 * **It also moves the photos each member took alone** (L-4, [recordPhotos.movePhotosToFamily]):
 * for a member whose family was resolved — never for one skipped — the photos on their own records
 * that now name this family are copied from their `solo_` folder into the family's, the references
 * rewritten, and the personal copies deleted.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} familyId The id of the family document that was created.
 * @param {?Object} family Its data.
 * @param {?Object=} bucket The Storage bucket; without it no photo is moved (tests of the stamping
 *     alone).
 * @return {Promise<!Object<string, {reason: string, stamped: number, unresolved: number}>>} The
 *   outcome per member uid, with `photos` (moved, rewritten, missing) when a bucket was given;
 *   empty when the document does not describe a pair.
 */
async function stampFamilyOnCreateImpl(db, familyId, family, bucket) {
  const members = family && Array.isArray(family.members) ? family.members : [];
  const outcomes = {};
  if (members.length !== 2 || members[0] === members[1] ||
      custodyModelKey(members[0], members[1]) !== familyId) {
    return outcomes;
  }
  for (const uid of members) {
    const snap = await db.collection('users').doc(uid).get();
    if (!snap.exists) {
      outcomes[uid] = {reason: 'missingAccount', stamped: 0, unresolved: 0};
      continue;
    }
    const outcome = await stampOwnBlankFamilyIds(db, uid, snap.data() || {}, familyId);
    outcomes[uid] = {
      reason: outcome.reason, stamped: outcome.stamped, unresolved: outcome.unresolved,
    };
    if (bucket && outcome.reason === '') {
      outcomes[uid].photos =
          await recordPhotos.movePhotosToFamily(db, bucket, uid, outcome.familyId);
    }
  }
  return outcomes;
}

exports.stampFamilyOnCreateImpl = stampFamilyOnCreateImpl;

/**
 * Stamps a new pair's pre-pairing records with their family (item 22). See
 * [stampFamilyOnCreateImpl].
 *
 * Deliberately a trigger on `families/{id}` and **not** on the six record collections. A per-record
 * `onWrite` that stamped every blank upload was considered and rejected: it would bill a function
 * invocation and a profile read on every event and expense write for the life of the app; it could
 * not help the case that matters, because a record uploaded while its author was unpaired has no
 * family to be stamped with at write time and nothing writes it again after pairing; and it would
 * race the budgets update rule, which pins `familyId` to the stored value — a client that read the
 * document, then had the trigger stamp it, then wrote back the value it had read would be refused.
 * The family's creation is the one moment the answer changes, so that is the moment to act. That
 * race does not vanish here, it shrinks to one instant: a parent editing a budget in the very
 * milliseconds between the client's read and write at pairing time has that edit refused
 * remotely (older builds only: this client no longer writes budgets, September 2026).
 *
 * Best-effort: a failure is logged and not retried (1st-gen triggers do not retry by default), and
 * `backfillRecordFamilyIds` repairs anything it left.
 */
exports.onFamilyCreated = regional.runWith({timeoutSeconds: 540}).firestore
    .document('families/{familyId}')
    .onCreate(async (snap, context) => {
      try {
        const outcomes = await stampFamilyOnCreateImpl(
            admin.firestore(), context.params.familyId, snap.data(), admin.storage().bucket());
        console.log(`Family ${context.params.familyId} stamped: ${JSON.stringify(outcomes)}`);
      } catch (err) {
        console.error(`onFamilyCreated failed for ${context.params.familyId}`, err);
      }
      // The family subscription's trial starts when the pair forms. Apart from the stamping, so a
      // failure of either never costs the other.
      try {
        const outcome = await billingOnFamilyCreatedImpl(
            admin.firestore(), context.params.familyId, billingDeps());
        console.log(`Family ${context.params.familyId} billing: ${outcome}`);
      } catch (err) {
        console.error(`billing on family created failed for ${context.params.familyId}`, err);
      }
      return null;
    });

// ---------------------------------------------------------------------------------------------
// The family subscription (docs/superpowers/specs/2026-12-03-family-subscription-design.md).
// `family_billing/{familyId}` is written here alone: the trial, the comp list's answer and the
// subscription that pays. Nothing is charged or gated until BILLING_ENABLED is 'true'.
// ---------------------------------------------------------------------------------------------

/**
 * Whether billing is live: the trial starts, the sweep runs and the server gates paid actions.
 * Off until the first public release (owner decision, 3 December 2026).
 *
 * @return {boolean}
 */
function billingEnabled() {
  return process.env.BILLING_ENABLED === 'true';
}

exports.billingEnabled = billingEnabled;

/**
 * What the billing functions ask of Firebase Auth, behind a seam the tests replace.
 *
 * @param {number=} nowMillis the clock, now by default.
 * @return {!Object} `{nowMillis, getUser(uid), getUserByEmail(email)}`, each user
 *   `{email, emailVerified}` or `{uid, emailVerified}`, or null when there is none.
 */
function billingDeps(nowMillis) {
  const notFound = (err) => err && err.code === 'auth/user-not-found';
  return {
    nowMillis: typeof nowMillis === 'number' ? nowMillis : Date.now(),
    getUser: async (uid) => {
      try {
        const user = await admin.auth().getUser(uid);
        return {email: user.email || '', emailVerified: user.emailVerified === true};
      } catch (err) {
        if (notFound(err)) return null;
        throw err;
      }
    },
    getUserByEmail: async (email) => {
      try {
        const user = await admin.auth().getUserByEmail(email);
        return {uid: user.uid, emailVerified: user.emailVerified === true};
      } catch (err) {
        if (notFound(err)) return null;
        throw err;
      }
    },
  };
}

/**
 * The two parents a family id names, or null when it does not name exactly two.
 *
 * @param {string} familyId
 * @return {?Array<string>}
 */
function familyMembersOf(familyId) {
  const parts = String(familyId || '').split('__');
  return parts.length === 2 && parts[0] && parts[1] && parts[0] !== parts[1] ? parts : null;
}

/**
 * A new family's billing document, while billing is live.
 *
 * @param {!Object} db Firestore.
 * @param {string} familyId The new family.
 * @param {!Object} deps `{nowMillis, getUser, getUserByEmail}`.
 * @return {!Promise<string>} 'disabled', 'skipped' (the id is not a pair), 'created' or 'existed'.
 */
async function billingOnFamilyCreatedImpl(db, familyId, deps) {
  if (!billingEnabled()) return 'disabled';
  const members = familyMembersOf(familyId);
  if (!members) return 'skipped';
  return billing.ensureFamilyBillingImpl(db, familyId, members, deps);
}

exports.billingOnFamilyCreatedImpl = billingOnFamilyCreatedImpl;

/**
 * Every live family gets its billing document, and every existing one is worked out again. The
 * launch backfill (a family that formed before billing went live starts its trial at the backfill)
 * and the daily sweep share it.
 *
 * @param {!Object} db Firestore.
 * @param {!Object} deps `{nowMillis, getUser, getUserByEmail}`.
 * @return {!Promise<{created: number, existed: number, skipped: number}>}
 */
async function ensureAllFamilyBillingImpl(db, deps) {
  const out = {created: 0, existed: 0, skipped: 0};
  const families = await db.collection('families').get();
  for (const doc of families.docs) {
    const members = familyMembersOf(doc.id);
    if (!members) {
      out.skipped += 1;
      continue;
    }
    // One family that fails (an Auth lookup, a contended write) is counted and the sweep goes on:
    // the next day's run retries it, and the other families are not held back.
    try {
      const outcome = await billing.ensureFamilyBillingImpl(db, doc.id, members, deps);
      out[outcome] += 1;
    } catch (err) {
      out.failed = (out.failed || 0) + 1;
      console.error(`billing sweep failed for ${doc.id}`, err.message);
    }
  }
  return out;
}

exports.ensureAllFamilyBillingImpl = ensureAllFamilyBillingImpl;

/**
 * The families [uid] pays for or could be comped through: every co-parent their profile names whose
 * `families/{id}` still exists (one subscription covers all of the payer's families).
 *
 * @param {!Object} db Firestore.
 * @param {string} uid The payer.
 * @return {!Promise<!Array<string>>} family ids, sorted.
 */
async function livePayerFamiliesImpl(db, uid) {
  const profile = await db.collection('users').doc(uid).get();
  const ids = [];
  for (const partner of partnersOf(profile.exists ? profile.data() : null)) {
    const id = custodyModelKey(uid, partner);
    const family = await db.collection('families').doc(id).get();
    if (family.exists) ids.push(id);
  }
  return ids.sort();
}

exports.livePayerFamiliesImpl = livePayerFamiliesImpl;

/**
 * Works out again every live family of [uid], after their purchase or comp changed.
 *
 * @param {!Object} db Firestore.
 * @param {string} uid The payer.
 * @param {!Object} deps `{nowMillis, getUser, getUserByEmail}`.
 * @return {!Promise<number>} how many families were updated.
 */
async function recomputePayerFamiliesImpl(db, uid, deps) {
  let updated = 0;
  for (const familyId of await livePayerFamiliesImpl(db, uid)) {
    if (await billing.recomputeFamilyBillingImpl(db, familyId, deps) === 'updated') updated += 1;
  }
  return updated;
}

exports.recomputePayerFamiliesImpl = recomputePayerFamiliesImpl;

/**
 * A comp-list entry was added or removed: the families of the account with that address change.
 *
 * @param {!Object} db Firestore.
 * @param {string} email the comp document's id, a lower-cased address.
 * @param {!Object} deps `{nowMillis, getUser, getUserByEmail}`.
 * @return {!Promise<number>} families updated.
 */
async function billingCompChangedImpl(db, email, deps) {
  const user = await deps.getUserByEmail(String(email || '').trim().toLowerCase());
  if (!user) return 0;
  return recomputePayerFamiliesImpl(db, user.uid, deps);
}

exports.billingCompChangedImpl = billingCompChangedImpl;

/**
 * Refuses a paid action for a locked family (spec §8): a live family whose trial is over, with no
 * comp and no entitling subscription. Passes while billing is off, for an ended family (whose
 * records stay readable and exportable for free) and for a family with no billing document yet
 * (the phone fails open in the same case).
 *
 * @param {!Object} db Firestore.
 * @param {string} familyId The family the action is in.
 * @param {number} nowMillis The clock.
 * @return {!Promise<void>} Resolves when the action may go ahead.
 */
async function assertFamilyEntitledImpl(db, familyId, nowMillis) {
  if (!billingEnabled() || typeof familyId !== 'string' || !familyId) return;
  const [family, billingSnap] = await Promise.all([
    db.collection('families').doc(familyId).get(),
    db.collection('family_billing').doc(familyId).get(),
  ]);
  if (!family.exists || !billingSnap.exists) return;
  const d = billingSnap.data() || {};
  const sub = d.subscription && typeof d.subscription === 'object' ? {
    state: d.subscription.state,
    expiresAtMillis: billing.millisOf(d.subscription.expiresAt),
  } : null;
  const state = billing.evaluate({
    trialEndsAtMillis: billing.millisOf(d.trialEndsAt),
    comped: d.comped === true,
    subscription: sub,
  }, true, nowMillis);
  if (!billing.isOpen(state)) {
    throw new functions.https.HttpsError('failed-precondition', 'Subscription required',
        {reason: 'subscription-required'});
  }
}

exports.assertFamilyEntitledImpl = assertFamilyEntitledImpl;

/**
 * Launch backfill (operator only): every family formed before billing went live starts its
 * thirty-day trial now. Idempotent: a family with a billing document keeps it.
 */
exports.backfillFamilyBilling = regional.runWith({timeoutSeconds: 540}).https
    .onCall(async (data, context) => {
      if (!isBackfillOperator(context)) {
        throw new functions.https.HttpsError('permission-denied', 'Not allowed.');
      }
      if (!billingEnabled()) {
        throw new functions.https.HttpsError('failed-precondition', 'Billing is not enabled.');
      }
      return ensureAllFamilyBillingImpl(admin.firestore(), billingDeps());
    });

/**
 * Daily: every live family has a billing document, and each is worked out again (a lapsed
 * subscription, a comp the trigger missed). Does nothing while billing is off.
 */
exports.sweepFamilyBilling = regional.runWith({timeoutSeconds: 540}).pubsub
    .schedule('0 4 * * *').timeZone('UTC')
    .onRun(async () => {
      if (!billingEnabled()) return null;
      const deps = Object.assign(billingDeps(), {play: livePlayApi()});
      const lapsed = await refreshLapsedPurchasesImpl(admin.firestore(), deps);
      const out = await ensureAllFamilyBillingImpl(admin.firestore(), deps);
      console.log(`sweepFamilyBilling: ${JSON.stringify(Object.assign({lapsed}, out))}`);
      return null;
    });

/**
 * Runs [trialNotices.sweepTrialNoticesImpl] while billing is on; null, and nothing sent, while it
 * is off.
 *
 * @param {!Object} db Firestore.
 * @param {number} nowMillis The clock.
 * @param {!Object=} deps `{liveFamily}`, the live check (tests pass their own).
 * @return {!Promise<?Object>} The sweep's counts, or null while billing is off.
 */
async function runTrialNoticesImpl(db, nowMillis, deps) {
  if (!billingEnabled()) return null;
  return trialNotices.sweepTrialNoticesImpl(db, nowMillis, deps || {liveFamily});
}

exports.runTrialNoticesImpl = runTrialNoticesImpl;

/**
 * Daily at 08:00 UTC (09:00 in Prague in winter): both parents of a family in its free period are
 * told three days before it ends and on its last day (design 2026-12-04). A separate schedule from
 * [sweepFamilyBilling], which runs at night.
 */
exports.sweepTrialNotices = regional.runWith({timeoutSeconds: 300}).pubsub
    .schedule('0 8 * * *').timeZone('UTC')
    .onRun(async () => {
      const out = await runTrialNoticesImpl(admin.firestore(), Date.now());
      if (out) console.log(`sweepTrialNotices: ${JSON.stringify(out)}`);
      return null;
    });

/** A comp-list entry changed: the families of that address are worked out again. */
exports.onBillingCompWritten = regional.firestore
    .document('billing_comps/{email}')
    .onWrite(async (change, context) => {
      try {
        const updated = await billingCompChangedImpl(
            admin.firestore(), context.params.email, billingDeps());
        console.log(`onBillingCompWritten: ${updated} families`);
      } catch (err) {
        console.error('onBillingCompWritten failed', err);
      }
      return null;
    });

/** The app whose purchases count, and its one subscription product. */
const PLAY_PACKAGE = 'app.coplanly';
const PLAY_PRODUCT = 'family';

/** The stored states in which a purchase may still entitle, the sweep's candidates. */
const PURCHASE_ENTITLING_STATES = ['active', 'grace', 'canceled'];

let playApiInstance = null;

/**
 * The live Play API, made once per instance.
 *
 * @return {!Object} `{getSubscription, acknowledge}`.
 */
function livePlayApi() {
  playApiInstance = playApiInstance || playApi.createPlayApi({packageName: PLAY_PACKAGE});
  return playApiInstance;
}

/**
 * An HttpsError with the reason the phone words.
 *
 * @param {string} code The HttpsError code.
 * @param {string} reason `details.reason`.
 * @return {!functions.https.HttpsError} The error.
 */
function billingError(code, reason) {
  return new functions.https.HttpsError(code, reason, {reason});
}

/**
 * What a `subscriptionsv2` resource says, in the words `billing_purchases` stores.
 *
 * @param {!Object} resource The Play resource.
 * @return {!Object} `{productId, basePlanId, state, expiresAtMillis, startedAtMillis, autoRenewing,
 *     acknowledged, latestOrderId, linkedPurchaseToken, accountHash}`.
 */
function purchaseFromPlay(resource) {
  const r = resource || {};
  const items = Array.isArray(r.lineItems) ? r.lineItems : [];
  // The line item that runs longest is the one the purchase is paid up to.
  const item = items.slice().sort((a, b) =>
    (Date.parse(b.expiryTime) || 0) - (Date.parse(a.expiryTime) || 0))[0] || {};
  const expires = Date.parse(item.expiryTime);
  const started = Date.parse(r.startTime);
  return {
    productId: typeof item.productId === 'string' ? item.productId : '',
    basePlanId: (item.offerDetails && item.offerDetails.basePlanId) || '',
    state: billing.stateFromPlay(r.subscriptionState),
    expiresAtMillis: Number.isFinite(expires) ? expires : 0,
    startedAtMillis: Number.isFinite(started) ? started : 0,
    autoRenewing: Boolean(item.autoRenewingPlan && item.autoRenewingPlan.autoRenewEnabled),
    acknowledged: r.acknowledgementState === 'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED',
    latestOrderId: typeof r.latestOrderId === 'string' ? r.latestOrderId : '',
    linkedPurchaseToken: typeof r.linkedPurchaseToken === 'string' ? r.linkedPurchaseToken : '',
    accountHash: (r.externalAccountIdentifiers &&
        r.externalAccountIdentifiers.obfuscatedExternalAccountId) || '',
  };
}

/**
 * Reads a purchase from Play; an unknown token is `invalid-argument`, anything else that fails is
 * `store-unavailable`.
 *
 * @param {!Object} play The Play API.
 * @param {string} token The purchase token.
 * @return {!Promise<!Object>} The resource.
 */
async function readPlayPurchase(play, token) {
  try {
    return await play.getSubscription(token);
  } catch (err) {
    const status = err && (err.status || (err.response && err.response.status) || err.code);
    if (status === 400 || status === 404 || status === 410) {
      throw billingError('invalid-argument', 'invalid-argument');
    }
    throw billingError('unavailable', 'store-unavailable');
  }
}

/**
 * Writes `billing_purchases/{sha256hex(token)}` from Play's answer, keeping what was there
 * (`createdAt`, `supersededBy`, the consent to start at once and a withdrawal), and marks the
 * purchase it replaced superseded.
 *
 * @param {!Object} db Firestore.
 * @param {string} token The purchase token.
 * @param {!Object} fromPlay [purchaseFromPlay]'s answer.
 * @param {string} purchaserUid The payer, or '' while unknown.
 * @param {!Object} deps `{nowMillis}`.
 * @param {{immediateStartConsent: (boolean|undefined)}=} options Whether the buyer asked, before
 *     buying, for the subscription to start at once (terms §3a, Civil Code § 1823).
 * @return {!Promise<string>} The document id.
 */
async function recordPurchase(db, token, fromPlay, purchaserUid, deps, options) {
  const id = billing.sha256hex(token);
  const ref = db.collection('billing_purchases').doc(id);
  const before = await ref.get();
  const old = before.exists ? before.data() || {} : {};
  const now = Timestamp.fromMillis(deps.nowMillis);
  await ref.set({
    store: 'play',
    purchaseToken: token,
    packageName: PLAY_PACKAGE,
    productId: fromPlay.productId,
    basePlanId: fromPlay.basePlanId,
    purchaserUid,
    accountHash: fromPlay.accountHash,
    state: fromPlay.state,
    expiresAt: Timestamp.fromMillis(fromPlay.expiresAtMillis),
    autoRenewing: fromPlay.autoRenewing,
    acknowledged: fromPlay.acknowledged,
    latestOrderId: fromPlay.latestOrderId,
    linkedPurchaseToken: fromPlay.linkedPurchaseToken,
    supersededBy: old.supersededBy || null,
    startedAt: fromPlay.startedAtMillis ? Timestamp.fromMillis(fromPlay.startedAtMillis) :
        (old.startedAt || null),
    immediateStartConsentAt: old.immediateStartConsentAt ||
        (options && options.immediateStartConsent === true ? now : null),
    withdrawnAt: old.withdrawnAt || null,
    createdAt: old.createdAt || now,
    updatedAt: now,
  });
  if (fromPlay.linkedPurchaseToken) {
    const linked = db.collection('billing_purchases').doc(billing.sha256hex(fromPlay.linkedPurchaseToken));
    if ((await linked.get()).exists) await linked.update({supersededBy: id, updatedAt: now});
  }
  return id;
}

/**
 * Acknowledges a purchase Play has not seen acknowledged (Play refunds one after three days).
 *
 * @param {!Object} play The Play API.
 * @param {!Object} db Firestore.
 * @param {string} id The purchase document.
 * @param {string} token The purchase token.
 * @param {!Object} fromPlay [purchaseFromPlay]'s answer.
 */
async function acknowledgeIfNeeded(play, db, id, token, fromPlay) {
  if (fromPlay.acknowledged || fromPlay.state === 'pending' || fromPlay.state === 'expired') return;
  try {
    await play.acknowledge(fromPlay.productId, token);
    await db.collection('billing_purchases').doc(id).update({acknowledged: true});
  } catch (err) {
    // A later verify, notification or sweep acknowledges it: Play allows three days.
    console.error('acknowledging a Play purchase failed', err && err.message);
  }
}

/**
 * The phone's report of a purchase (or a restore): reads it from Play, refuses another account's or
 * another product's, records it under the caller, acknowledges it, and works out every live family
 * of the caller again (spec §7.3).
 *
 * @param {!Object} db Firestore.
 * @param {string} uid The caller.
 * @param {{purchaseToken: string, immediateStartConsent: (boolean|undefined)}} data The call's
 *     data; `immediateStartConsent` is the box the buyer ticked before the store's sheet opened.
 * @param {!Object} deps `{nowMillis, getUser, getUserByEmail, play}`.
 * @return {!Promise<{state: string}>} The purchase's state.
 */
async function verifyPlaySubscriptionImpl(db, uid, data, deps) {
  const token = data && typeof data.purchaseToken === 'string' ? data.purchaseToken : '';
  if (!token || token.length > 4096) throw billingError('invalid-argument', 'invalid-argument');
  const resource = await readPlayPurchase(deps.play, token);
  const fromPlay = purchaseFromPlay(resource);
  if (fromPlay.productId !== PLAY_PRODUCT) throw billingError('invalid-argument', 'invalid-argument');
  if (fromPlay.accountHash !== billing.sha256hex(uid)) {
    throw billingError('permission-denied', 'wrong-account');
  }
  const existing = await db.collection('billing_purchases').doc(billing.sha256hex(token)).get();
  const holder = existing.exists ? (existing.data() || {}).purchaserUid : '';
  if (holder && holder !== uid) throw billingError('already-exists', 'already-bound');

  const id = await recordPurchase(db, token, fromPlay, uid, deps,
      {immediateStartConsent: data.immediateStartConsent === true});
  await acknowledgeIfNeeded(deps.play, db, id, token, fromPlay);
  await recomputePayerFamiliesImpl(db, uid, deps);
  return {state: fromPlay.state};
}

exports.verifyPlaySubscriptionImpl = verifyPlaySubscriptionImpl;

/** A consumer may withdraw within 14 days of buying (Civil Code § 1829, terms §3a). */
const WITHDRAWAL_PERIOD_MILLIS = 14 * 24 * 60 * 60 * 1000;

/**
 * The withdrawal function (Directive 2011/83/EU art. 11a, as amended by 2023/2673): the buyer ends
 * their subscription within 14 days of buying it, and Google Play refunds the part of the period
 * not yet provided. Only the purchaser's own, live, unsuperseded purchase bought within the last
 * 14 days qualifies; anything else is `failed-precondition`, `withdrawal-period-over` or
 * `nothing-to-withdraw`, which the phone words. The purchase is then read again from Play and
 * every family of the payer worked out again.
 *
 * @param {!Object} db Firestore.
 * @param {string} uid The caller.
 * @param {!Object} deps `{nowMillis, getUser, getUserByEmail, play}`.
 * @return {!Promise<{state: string}>} The purchase's state after the withdrawal.
 */
async function withdrawPlaySubscriptionImpl(db, uid, deps) {
  const found = await db.collection('billing_purchases').where('purchaserUid', '==', uid).get();
  const live = found.docs
      .map((doc) => doc.data() || {})
      .filter((d) => !d.supersededBy && !d.withdrawnAt && PURCHASE_ENTITLING_STATES.includes(d.state) &&
          typeof d.purchaseToken === 'string' && d.purchaseToken);
  if (live.length === 0) throw billingError('failed-precondition', 'nothing-to-withdraw');
  const boughtAt = (d) => billing.millisOf(d.startedAt) || billing.millisOf(d.createdAt) || 0;
  const latest = live.sort((a, b) => boughtAt(b) - boughtAt(a))[0];
  if (deps.nowMillis - boughtAt(latest) > WITHDRAWAL_PERIOD_MILLIS) {
    throw billingError('failed-precondition', 'withdrawal-period-over');
  }
  try {
    await deps.play.revokeWithProratedRefund(latest.purchaseToken);
  } catch (err) {
    console.error('withdrawPlaySubscription: revoking failed', err && err.message);
    throw billingError('unavailable', 'store-unavailable');
  }
  const id = billing.sha256hex(latest.purchaseToken);
  await db.collection('billing_purchases').doc(id)
      .update({withdrawnAt: Timestamp.fromMillis(deps.nowMillis)});
  try {
    await refreshPurchase(db, latest.purchaseToken, deps);
  } catch (err) {
    // The notification Play sends for the revocation, or the daily sweep, records the end.
    console.error('withdrawPlaySubscription: re-reading failed', err && err.message);
  }
  const after = await db.collection('billing_purchases').doc(id).get();
  return {state: (after.data() || {}).state || 'expired'};
}

exports.withdrawPlaySubscriptionImpl = withdrawPlaySubscriptionImpl;

/**
 * The payer a purchase's account hash names: a member of a family billing document whose hash
 * matches. Every parent who can see the paywall is in a family.
 *
 * @param {!Object} db Firestore.
 * @param {string} accountHash `sha256hex(uid)` as Play holds it.
 * @return {!Promise<string>} The uid, or ''.
 */
async function payerByAccountHash(db, accountHash) {
  if (!accountHash) return '';
  const found = await db.collection('family_billing')
      .where('memberHashes', 'array-contains', accountHash).limit(1).get();
  for (const doc of found.docs) {
    const d = doc.data() || {};
    const i = (d.memberHashes || []).indexOf(accountHash);
    if (i >= 0 && Array.isArray(d.members) && typeof d.members[i] === 'string') return d.members[i];
  }
  return '';
}

/**
 * Re-reads one purchase from Play and records it, binding it by its account hash while nobody
 * holds it, then works out its payer's families again.
 *
 * @param {!Object} db Firestore.
 * @param {string} token The purchase token.
 * @param {!Object} deps `{nowMillis, getUser, getUserByEmail, play}`.
 * @return {!Promise<string>} 'updated', 'unbound' or 'ignored' (another product).
 */
async function refreshPurchase(db, token, deps) {
  const fromPlay = purchaseFromPlay(await readPlayPurchase(deps.play, token));
  if (fromPlay.productId !== PLAY_PRODUCT) return 'ignored';
  const existing = await db.collection('billing_purchases').doc(billing.sha256hex(token)).get();
  let payer = existing.exists ? (existing.data() || {}).purchaserUid || '' : '';
  if (!payer) payer = await payerByAccountHash(db, fromPlay.accountHash);
  const id = await recordPurchase(db, token, fromPlay, payer, deps);
  await acknowledgeIfNeeded(deps.play, db, id, token, fromPlay);
  if (!payer) return 'unbound';
  await recomputePayerFamiliesImpl(db, payer, deps);
  return 'updated';
}

/**
 * A Real-time developer notification: only a wake-up. The purchase is re-read whatever the
 * notification's type says (spec §7.3).
 *
 * @param {!Object} db Firestore.
 * @param {!Object} message The decoded notification.
 * @param {!Object} deps `{nowMillis, getUser, getUserByEmail, play}`.
 * @return {!Promise<string>} 'test', 'ignored', 'updated' or 'unbound'.
 */
async function onPlayBillingNotificationImpl(db, message, deps) {
  const m = message || {};
  if (m.testNotification) return 'test';
  const sub = m.subscriptionNotification;
  if (!sub || typeof sub.purchaseToken !== 'string' || !sub.purchaseToken) return 'ignored';
  if (m.packageName && m.packageName !== PLAY_PACKAGE) return 'ignored';
  return refreshPurchase(db, sub.purchaseToken, deps);
}

exports.onPlayBillingNotificationImpl = onPlayBillingNotificationImpl;

/**
 * The sweep's half for missed notifications: every recorded purchase whose stored state entitles
 * but whose paid period has passed is read again from Play.
 *
 * @param {!Object} db Firestore.
 * @param {!Object} deps `{nowMillis, getUser, getUserByEmail, play}`.
 * @return {!Promise<{refreshed: number, failed: number}>} Counts.
 */
async function refreshLapsedPurchasesImpl(db, deps) {
  const out = {refreshed: 0, failed: 0};
  for (const state of PURCHASE_ENTITLING_STATES) {
    const found = await db.collection('billing_purchases').where('state', '==', state).get();
    for (const doc of found.docs) {
      const d = doc.data() || {};
      const expires = billing.millisOf(d.expiresAt);
      if (d.supersededBy || expires === null || expires > deps.nowMillis || !d.purchaseToken) continue;
      try {
        await refreshPurchase(db, d.purchaseToken, deps);
        out.refreshed += 1;
      } catch (err) {
        out.failed += 1;
      }
    }
  }
  return out;
}

exports.refreshLapsedPurchasesImpl = refreshLapsedPurchasesImpl;

/** The phone reports a purchase, or restores one. */
exports.verifyPlaySubscription = regional.https.onCall(async (data, context) => {
  if (!context.auth) throw new functions.https.HttpsError('unauthenticated', 'Sign in first.');
  return verifyPlaySubscriptionImpl(admin.firestore(), context.auth.uid, data,
      Object.assign(billingDeps(), {play: livePlayApi()}));
});

/** The buyer withdraws from the subscription within 14 days of buying it. */
exports.withdrawPlaySubscription = regional.https.onCall(async (data, context) => {
  if (!context.auth) throw new functions.https.HttpsError('unauthenticated', 'Sign in first.');
  return withdrawPlaySubscriptionImpl(admin.firestore(), context.auth.uid,
      Object.assign(billingDeps(), {play: livePlayApi()}));
});

/** Google Play's Real-time developer notifications, through the `play-billing` topic. */
exports.onPlayBillingNotification = regional.pubsub.topic('play-billing')
    .onPublish(async (message) => {
      try {
        const outcome = await onPlayBillingNotificationImpl(admin.firestore(), message.json,
            Object.assign(billingDeps(), {play: livePlayApi()}));
        console.log(`onPlayBillingNotification: ${outcome}`);
      } catch (err) {
        console.error('onPlayBillingNotification failed', err && err.message);
      }
      return null;
    });

/**
 * Operator only: puts an address on the comp list or takes it off. The address never appears in a
 * log line, a response or the repository.
 */
exports.setBillingComp = regional.https.onCall(async (data, context) => {
  if (!isBackfillOperator(context)) {
    throw new functions.https.HttpsError('permission-denied', 'Not allowed.');
  }
  const email = typeof (data || {}).email === 'string' ? data.email.trim().toLowerCase() : '';
  if (!email || !email.includes('@') || email.includes('/') || email.length > 254) {
    throw new functions.https.HttpsError('invalid-argument', 'An address is required.');
  }
  const ref = admin.firestore().collection('billing_comps').doc(email);
  if (data.comped === true) {
    await ref.set({addedAt: FieldValue.serverTimestamp()});
  } else {
    await ref.delete();
  }
  return {ok: true};
});

/**
 * Moves every calendar-friend grant from before L-5 to its per-family id, stamping `familyId` on
 * the way for a grant that also predates M-6.
 *
 * A grant used to live at `calendar_friends/{friendUid}` — one per person, so a second family's
 * invitation overwrote the first. Since L-5 it lives at `{familyId}__{friendUid}` and carries
 * `friendUid`, and `isCalendarFriendOf` reads nothing else: **until this runs, a friend whose
 * grant predates L-5 sees nothing.** Run it right after deploying the rules that read the new
 * id. The callable also re-keys a redeemer's own legacy grant, so a friend who redeems a second
 * code in between keeps the first family.
 *
 * A pass of its own rather than part of the per-user loop above, because a grant needs no lookup
 * at all: `familyParents` already holds the two parents, and the family id *is* those two uids
 * sorted and joined ([rekeyedLegacyCalendarFriendGrant]). Nothing has to be derived from a live
 * pairing, so a grant issued by a pair who have since separated keeps the family it was actually
 * issued for — which is the honest answer, and the one the expiry then ends on schedule.
 *
 * Deliberately no fallback to `familyParents` alone for a grant it cannot re-key: that is the
 * same softening that re-opened the expenses leak (M-6). A grant whose `familyParents` is not a
 * pair, or whose stored `familyId` disagrees with it, is left where it is and counted as skipped:
 * there is no family to name, and inventing one would grant access rather than withhold it. A
 * legacy grant whose per-family id is already taken (the friend redeemed that family again) is
 * superseded and deleted. Idempotent: a second run finds only per-family ids.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @return {Promise<{stamped: number, skipped: number, alreadyStamped: number, rekeyed: number}>}
 *   `stamped`: legacy grants that carried no `familyId`; `alreadyStamped`: grants that did;
 *   `rekeyed`: legacy grants moved (or superseded); `skipped`: left alone.
 */
async function backfillCalendarFriendFamilyIds(db) {
  const result = {stamped: 0, skipped: 0, alreadyStamped: 0, rekeyed: 0};
  const grants = await db.collection('calendar_friends').get();
  const existingIds = new Set(grants.docs.map((doc) => doc.id));

  let batch = db.batch();
  let pending = 0;
  for (const doc of grants.docs) {
    const data = doc.data() || {};
    const hadFamily = typeof data.familyId === 'string' && data.familyId !== '';
    if (doc.id.includes('__')) {
      result.alreadyStamped++;
      continue;
    }
    const rekeyed = rekeyedLegacyCalendarFriendGrant(doc.id, data);
    if (rekeyed === null) {
      result.skipped++;
      continue;
    }
    if (!existingIds.has(rekeyed.id)) {
      batch.set(db.collection('calendar_friends').doc(rekeyed.id), rekeyed.data);
      existingIds.add(rekeyed.id);
      pending++;
    }
    batch.delete(doc.ref);
    pending++;
    result.rekeyed++;
    if (hadFamily) {
      result.alreadyStamped++;
    } else {
      result.stamped++;
    }
    if (pending >= FAMILY_ID_BATCH_LIMIT) {
      await batch.commit();
      batch = db.batch();
      pending = 0;
    }
  }
  if (pending > 0) {
    await batch.commit();
  }
  return result;
}

exports.backfillCalendarFriendFamilyIds = backfillCalendarFriendFamilyIds;

/**
 * Stamps `familyId` on every record whose author has exactly one family and none before it —
 * records that predate the field, and records uploaded before their author paired (item 22).
 *
 * Operator-only on the same allow-list as the other backfills, and 540 seconds for the same
 * reason: a pass over a bounded set. Run it **after** `backfillFamilyDocuments` and **before**
 * deploying the family-scoped rules — see docs/DESIGN-multi-family.md, M-4, for the ordered steps
 * and what each one costs if skipped. Idempotent, and safe to re-run at any time afterwards as
 * the backstop for `onFamilyCreated`.
 *
 * @return {Promise<{users: number, stamped: number, skipped: number, failed: number,
 *   unresolved: number, perCollection: !Object<string, number>, skippedReasons: {notMutual:
 *   number, missingAccount: number, unpaired: number, ambiguous: number,
 *   priorRelationship: number}}>} See [backfillRecordFamilyIdsImpl].
 */
exports.backfillRecordFamilyIds = regional.runWith({timeoutSeconds: 540}).https.onCall(
    async (data, context) => {
      if (!isBackfillOperator(context)) {
        throw new functions.https.HttpsError(
            'permission-denied', 'Operator access only', {reason: 'not-operator'});
      }
      return backfillRecordFamilyIdsImpl(admin.firestore(), admin.storage().bucket());
    },
);

exports.purgeLegacyPhotoPathsImpl = recordPhotos.purgeLegacyPhotoPathsImpl;
exports.movePhotosToFamily = recordPhotos.movePhotosToFamily;

/**
 * Deletes what the record-photo layouts from before L-4 left behind — every object under the flat
 * `receipts/{id}.jpg`, `event_images/{id}.jpg`, `medical_photos/{childId}/{photoId}.jpg` and
 * `pet_photos/{petId}/{photoId}.jpg` paths, and every download URL or flat path the records still
 * carry. See [recordPhotos.purgeLegacyPhotoPathsImpl].
 *
 * Operator-only on the same allow-list as the other backfills. Run once, after `storage.rules`
 * with the L-4 blocks is deployed (from then on no client can reach those objects anyway);
 * idempotent, so a second run is harmless. An owner decision: before release these are test data,
 * so they are deleted rather than migrated.
 *
 * @return {Promise<{objectsDeleted: number, recordsCleared: number,
 *   perCollection: !Object<string, number>}>} What was removed.
 */
exports.purgeLegacyPhotoPaths = regional.runWith({timeoutSeconds: 540}).https.onCall(
    async (data, context) => {
      if (!isBackfillOperator(context)) {
        throw new functions.https.HttpsError(
            'permission-denied', 'Operator access only', {reason: 'not-operator'});
      }
      return recordPhotos.purgeLegacyPhotoPathsImpl(admin.firestore(), admin.storage().bucket());
    },
);

/** Firestore caps a batched write at 500 operations; stay clear of the edge. */
const HEALTH_PURGE_BATCH_LIMIT = 400;

/**
 * The keys a parent's own health data used to live under on `users/{uid}` (GDPR data
 * minimisation). The app no longer writes them, `firestore.rules` refuses a write that adds or
 * changes one, and every profile save from a current build deletes both.
 */
const PARENT_HEALTH_KEYS = ['medicalProfile', 'allergies'];

/**
 * Body of the `purgeParentHealthFields` callable — deletes a parent's own `medicalProfile` and
 * `allergies` from every `users` document that still holds either.
 *
 * The feature was removed because `users/{uid}` is readable by the co-parent, so an adult's
 * diagnoses reached their ex-partner. A current build erases the keys on its next profile save,
 * but a parent who never saves again — or never updates — would keep them on the server for
 * ever; this is the one-off pass that removes them all. Only the two keys are touched, only on
 * documents that carry one, and `FieldValue.delete()` is idempotent, so it is safe to re-run.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @return {Promise<{scanned: number, purged: number}>} How many `users` documents were read, and
 *   how many had the keys removed.
 */
async function purgeParentHealthFieldsImpl(db) {
  const users = await db.collection('users').get();

  let batch = db.batch();
  let pending = 0;
  let purged = 0;

  for (const doc of users.docs) {
    const data = doc.data() || {};
    if (!PARENT_HEALTH_KEYS.some((key) => key in data)) {
      continue;
    }
    const update = {};
    PARENT_HEALTH_KEYS.forEach((key) => {
      update[key] = FieldValue.delete();
    });
    batch.update(doc.ref, update);
    pending++;
    purged++;

    if (pending === HEALTH_PURGE_BATCH_LIMIT) {
      await batch.commit();
      batch = db.batch();
      pending = 0;
    }
  }

  if (pending > 0) {
    await batch.commit();
  }

  return {scanned: users.docs.length, purged};
}

exports.purgeParentHealthFieldsImpl = purgeParentHealthFieldsImpl;

/**
 * Deletes every parent's own health data from `users/{uid}` — the server half of removing the
 * feature (see [purgeParentHealthFieldsImpl]).
 *
 * Operator-only on the same allow-list as the other backfills, and 540 seconds for the same
 * reason: one pass over a bounded collection. Run once, after the build that stops writing the
 * keys has shipped; idempotent, so a second run is harmless.
 *
 * @return {Promise<{scanned: number, purged: number}>} See [purgeParentHealthFieldsImpl].
 */
exports.purgeParentHealthFields = regional.runWith({timeoutSeconds: 540}).https.onCall(
    async (data, context) => {
      if (!isBackfillOperator(context)) {
        throw new functions.https.HttpsError(
            'permission-denied', 'Operator access only', {reason: 'not-operator'});
      }
      return purgeParentHealthFieldsImpl(admin.firestore());
    },
);

/**
 * The collections [repairChildAndPetAudiencesImpl] bounds to their own family. `child_info` and
 * `pets` are the per-document audiences a phone used to widen with the co-parent of whichever
 * family it was showing; events took their family's co-parent already (`FamilyAudience`).
 */
const FAMILY_BOUND_AUDIENCE_COLLECTIONS = ['child_info', 'pets'];

/** Firestore caps a batched write at 500 operations; stay clear of the edge. */
const AUDIENCE_REPAIR_BATCH_LIMIT = 400;

/**
 * The guests of a child's record that one of [members] granted, as their uids — the grants that
 * may stay. A grant somebody else gave (a co-parent of another family the leak had put in the
 * audience could mint them) is not the family's, and neither is one that names no granter.
 *
 * @param {!Object} data The record.
 * @param {!Array<string>} members The family's two parents.
 * @return {!Array<string>} The uids whose grants stay.
 */
function familyGrantedGuests(data, members) {
  const guests = data.guests && typeof data.guests === 'object' && !Array.isArray(data.guests) ?
    data.guests : {};
  return Object.keys(guests).filter((uid) =>
    guests[uid] && typeof guests[uid] === 'object' && members.includes(guests[uid].grantedBy));
}

/**
 * The part of a child's or a pet's audience that may stay, given the two parents its family id
 * names: every uid of `sharedWith` that is one of [members] or — on a child's record — a guest one
 * of [members] granted ([familyGrantedGuests]), in stored order and once each. A pet has no guests,
 * so a `guests` key on a pet document admits nobody.
 *
 * @param {string} collection `child_info` or `pets`.
 * @param {!Object} data The record.
 * @param {!Array<string>} members The family's two parents.
 * @return {!Array<string>} The uids of `sharedWith` that may stay.
 */
function familyBoundAudience(collection, data, members) {
  const guests = collection === 'child_info' ? familyGrantedGuests(data, members) : [];
  const stored = Array.isArray(data.sharedWith) ? data.sharedWith : [];
  return Array.from(new Set(stored.filter((uid) =>
    typeof uid === 'string' && (members.includes(uid) || guests.includes(uid)))));
}

/**
 * Body of the `repairChildAndPetAudiences` callable — takes the parent of another family out of
 * every child's and pet's record, and puts the record's own co-parent back where they were lost.
 *
 * **The leak it repairs.** A parent in two families (M-8) switched their phone to the second
 * family, and the next sync re-uploaded every child they had entered for the first with
 * `sharedWith: [them, the second family's parent]` — medical profile, allergies and medications
 * readable by that parent, and gone from the first family's — while a pet's audience repair added
 * the second family's parent beside the first's. `firestore.rules` let it through, because it bounded
 * an audience by the writer's co-parents rather than by the record's family. The client and the
 * rules no longer allow it; this pass undoes what was already written.
 *
 * For every `child_info` and `pets` document whose `familyId` names a family:
 *
 * - every uid of `sharedWith` that is neither one of the family's two parents — the id is
 *   `FamilyKey.of`'s two uids sorted and joined — nor, on a child's record, a guest one of those
 *   two parents granted (`guests[uid].grantedBy`) is dropped. A grant's expiry is not judged
 *   here; `sweepExpiredGuests` does that.
 * - a child's grant that somebody outside the family gave — a co-parent of another family whom
 *   the leak had put in the audience could mint them — goes from `guests` as well, whether or not
 *   its guest is still in `sharedWith`: every parent's save re-admits each active grant it holds,
 *   so a grant left in the map would put its guest straight back (October 2026).
 * - the family's other parent is put back if missing — **only while the family is live**
 *   ([liveFamily]: both profiles exist and name each other). An unpair's sweep narrowed the
 *   record on purpose, and re-admitting an ex-partner is not a repair.
 *
 * What it never does: write anything but `sharedWith` and those dropped grants — never a
 * tombstone's deletion fields,
 * never `updatedAt`, so no phone's conflict comparison changes its answer; touch a record whose
 * family is blank (which of a parent's families it is about is exactly what the server cannot say
 * — `stampOwnBlankFamilyIds` declines the same guess); or "repair" a record whose family does not
 * name its own creator, which the create rule never admits and which is left for a person. A
 * tombstone is repaired like any record: it keeps the record's data until the 90-day sweep.
 *
 * Idempotent: a second run finds every audience already inside its family and writes nothing.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * **Who was exposed** (breach response, December 2026): with `report: true` the summary also
 * carries `affectedFamilies`, one entry per family whose child or pet record named somebody outside
 * the family — `{familyId, childRecords, petRecords, outsiders}`, `outsiders` the uids that were
 * (or would be) taken out of `sharedWith` or `guests`. It is what an Art. 33 notification and the
 * Art. 34 messages to the families need, and it is returned to the operator only: the callable
 * never logs it, and it is never computed without `report`.
 *
 * @param {{dryRun: (boolean|undefined), report: (boolean|undefined)}=} options `dryRun` counts
 *     what would change and writes nothing — the scope of the leak, for the breach assessment,
 *     before anything is touched; `report` adds `affectedFamilies`.
 * @return {!Promise<{scanned: number, repaired: number, removed: number, readded: number,
 *     guestsDropped: number, dryRun: boolean, perCollection: !Object<string, number>,
 *     skipped: {blankFamily: number, malformedFamily: number, creatorOutsideFamily: number}}>}
 *     `repaired` counts records whose audience or grants changed (or would), `removed` the uids
 *     taken out of `sharedWith`, `guestsDropped` the grants taken out of `guests`, `readded` the
 *     records that got their own co-parent back.
 */
async function repairChildAndPetAudiencesImpl(db, options) {
  const dryRun = Boolean(options && options.dryRun === true);
  const report = Boolean(options && options.report === true);
  /** @type {!Map<string, {childRecords: number, petRecords: number, outsiders: !Set<string>}>} */
  const exposed = new Map();
  const summary = {
    scanned: 0,
    repaired: 0,
    removed: 0,
    readded: 0,
    guestsDropped: 0,
    dryRun,
    perCollection: {},
    skipped: {blankFamily: 0, malformedFamily: 0, creatorOutsideFamily: 0},
  };
  // One liveness check per family, however many of its records there are.
  const liveness = new Map();
  const isLive = (familyId, uid) => {
    if (!liveness.has(familyId)) {
      liveness.set(familyId, liveFamily(db, familyId, uid).then((family) => family !== null));
    }
    return liveness.get(familyId);
  };

  for (const collection of FAMILY_BOUND_AUDIENCE_COLLECTIONS) {
    summary.perCollection[collection] = 0;
    const snap = await db.collection(collection).get();
    let batch = db.batch();
    let pending = 0;

    for (const doc of snap.docs) {
      summary.scanned++;
      const data = doc.data() || {};
      if (isBlankFamilyId(data.familyId)) {
        summary.skipped.blankFamily++;
        continue;
      }
      const members = data.familyId.split('__');
      if (members.length !== 2 || members.some((uid) => uid === '') || members[0] === members[1]) {
        summary.skipped.malformedFamily++;
        continue;
      }
      const creator = data.createdByFirebaseUid;
      if (!members.includes(creator)) {
        summary.skipped.creatorOutsideFamily++;
        continue;
      }

      const stored = Array.isArray(data.sharedWith) ? data.sharedWith : [];
      const next = familyBoundAudience(collection, data, members);
      const removed = stored.filter((uid) => !next.includes(uid)).length;
      const otherParent = members[0] === creator ? members[1] : members[0];
      const readd = !next.includes(otherParent) && await isLive(data.familyId, creator);
      if (readd) next.push(otherParent);
      // A child's grants nobody in the family gave go from the map too, whether or not their
      // guest is still in the audience: every parent's save re-admits each active grant it holds.
      const storedGuests = collection === 'child_info' && data.guests &&
        typeof data.guests === 'object' && !Array.isArray(data.guests) ? data.guests : null;
      const keptGuests = storedGuests ? familyGrantedGuests(data, members) : [];
      const guestsDropped = storedGuests ? Object.keys(storedGuests).length - keptGuests.length : 0;
      const audienceKept = next.length === stored.length && next.every((uid, i) => uid === stored[i]);
      if (audienceKept && guestsDropped === 0) continue;

      if (report && (removed > 0 || guestsDropped > 0)) {
        if (!exposed.has(data.familyId)) {
          exposed.set(data.familyId, {childRecords: 0, petRecords: 0, outsiders: new Set()});
        }
        const entry = exposed.get(data.familyId);
        if (collection === 'child_info') entry.childRecords++;
        else entry.petRecords++;
        stored.filter((uid) => !next.includes(uid)).forEach((uid) => entry.outsiders.add(uid));
        if (storedGuests) {
          Object.keys(storedGuests).filter((uid) => !keptGuests.includes(uid))
              .forEach((uid) => entry.outsiders.add(uid));
        }
      }
      summary.repaired++;
      summary.perCollection[collection]++;
      summary.removed += removed;
      summary.guestsDropped += guestsDropped;
      if (readd) summary.readded++;
      if (dryRun) continue;

      const update = {sharedWith: next};
      if (guestsDropped > 0) {
        update.guests = Object.fromEntries(keptGuests.map((uid) => [uid, storedGuests[uid]]));
      }
      batch.update(doc.ref, update);
      pending++;
      if (pending === AUDIENCE_REPAIR_BATCH_LIMIT) {
        await batch.commit();
        batch = db.batch();
        pending = 0;
      }
    }
    if (pending > 0) await batch.commit();
  }
  if (report) {
    summary.affectedFamilies = Array.from(exposed.keys()).sort().map((familyId) => {
      const entry = exposed.get(familyId);
      return {
        familyId,
        childRecords: entry.childRecords,
        petRecords: entry.petRecords,
        outsiders: Array.from(entry.outsiders).sort(),
      };
    });
  }
  return summary;
}

exports.repairChildAndPetAudiencesImpl = repairChildAndPetAudiencesImpl;

/**
 * What [repairChildAndPetAudiences] may log: the summary without `affectedFamilies`, whose family
 * ids and uids go back to the operator alone.
 *
 * @param {!Object} summary What [repairChildAndPetAudiencesImpl] returned.
 * @return {!Object} The counts.
 */
function audienceRepairCounts(summary) {
  // eslint-disable-next-line no-unused-vars
  const {affectedFamilies, ...counts} = summary;
  return counts;
}

exports.audienceRepairCounts = audienceRepairCounts;

/**
 * Takes another family's parent out of every child's and pet's record — the server half of the
 * cross-family leak's fix (see [repairChildAndPetAudiencesImpl]).
 *
 * Operator-only on the same allow-list as the other backfills, and 540 seconds for the same reason:
 * one pass over two bounded collections. Run it with `{dryRun: true}` first — the counts are the
 * scope of the leak — then without, once `firestore.rules` with the family bound on `child_info` and
 * `pets` is deployed (from then on no client can write the leak again). Idempotent, so a second run
 * is harmless. Logs the counts and nothing else: never a uid, a name or a record id. With
 * `{report: true}` it also returns, never logs, the affected families for the breach response.
 *
 * @return {!Promise<!Object>} See [repairChildAndPetAudiencesImpl].
 */
exports.repairChildAndPetAudiences = regional.runWith({timeoutSeconds: 540}).https.onCall(
    async (data, context) => {
      if (!isBackfillOperator(context)) {
        throw new functions.https.HttpsError(
            'permission-denied', 'Operator access only', {reason: 'not-operator'});
      }
      const summary = await repairChildAndPetAudiencesImpl(admin.firestore(), {
        dryRun: Boolean(data && data.dryRun === true),
        report: Boolean(data && data.report === true),
      });
      console.log(`repairChildAndPetAudiences: ${JSON.stringify(audienceRepairCounts(summary))}`);
      return summary;
    },
);

/**
 * Creates the `families/{id}` document for pairs that formed before pairing wrote one.
 *
 * Operator-only on the same allow-list as [backfillParentSlots] and for the same reason, only
 * more so: this writes the document the security rules read to decide who may see a family's
 * records. A signed-in caller must not be able to run it, whatever it happens to write today.
 *
 * 540 seconds, matching its sibling. The scan is one unbounded `.get()` over `users` with no
 * pagination, plus up to two reads and one write per pair — the same shape, and the same
 * reasoning: this runs once over a historical, bounded set.
 *
 * @return {Promise<{scanned: number, created: number, updated: number, skipped: number,
 *   failed: number, sameSlot: number, skippedReasons: {missingAccount: number,
 *   notMutual: number, alreadyComplete: number}}>} See [backfillFamilyDocumentsImpl].
 */
exports.backfillFamilyDocuments = regional.runWith({timeoutSeconds: 540}).https.onCall(
    async (data, context) => {
      if (!isBackfillOperator(context)) {
        throw new functions.https.HttpsError(
            'permission-denied', 'Operator access only', {reason: 'not-operator'});
      }
      return backfillFamilyDocumentsImpl(admin.firestore());
    },
);

/**
 * Re-slots pairs created before pairing started assigning distinct parent slots.
 *
 * Operator-only: gated on an allow-list (`backfillAdminUids`), not on `context.auth` alone.
 * This rewrites another user's `role` field from the server, which is exactly the kind of
 * write `firestore.rules` deliberately does not let a client make on its own behalf — the
 * same reason slot assignment lives server-side at all — so it must not be reachable by an
 * arbitrary signed-in caller.
 *
 * Runs with a 540-second timeout, well above the 60-second default `onCall` functions get
 * without a `runWith` override (`onCall` itself allows up to 3,600s; 540 is generous headroom
 * for this migration specifically, not the ceiling). The scan is a single unbounded `.get()`
 * over `invitations` with no pagination, and each qualifying pair costs two reads plus up to
 * two writes. Pagination was left out rather than added alongside the timeout bump: this is
 * expected to run once over a historical, bounded set, nothing else in `functions/` scans an
 * unbounded collection in one call, and there is no resume/retry bookkeeping to match it
 * against — the extra timeout budget is the proportionate fix, not a second migration-shaped
 * subsystem.
 *
 * Must not be invoked before the client that watches for a slot changing outside the accept
 * flow (Task 12b) has shipped to users. Flipping a slot here while no device is watching for
 * it leaves that parent's app still stamping their old slot on new records, while the
 * co-parent's app reads the change immediately — exactly the "history reads as the other
 * parent's" damage the accept-path re-stamp exists to prevent, delivered by this migration
 * instead.
 *
 * @return {Promise<{scanned: number, updated: number, skipped: number, failed: number,
 *   skippedReasons: {noAccepter: number, missingAccount: number, notPaired: number,
 *   multiFamily: number,
 *   alreadySeparated: number}}>} See [backfillParentSlotsImpl].
 */
exports.backfillParentSlots = regional.runWith({timeoutSeconds: 540}).https.onCall(
    async (data, context) => {
      if (!isBackfillOperator(context)) {
        throw new functions.https.HttpsError(
            'permission-denied', 'Operator access only', {reason: 'not-operator'});
      }
      return backfillParentSlotsImpl(admin.firestore());
    },
);

/**
 * How many characters of a chat message body are carried into the push notification preview.
 *
 * @const {number}
 */
const CHAT_MESSAGE_PREVIEW_LENGTH = 120;

/**
 * A chat message document's `timestamp` as epoch millis, in either wire format.
 *
 * A **number** is epoch millis already — that is what `Message.toFirestoreMap` writes now, the
 * same unit the read marks use, and the only form two devices in different timezones can agree
 * on. A **string** is the naive `DateTimeFormatter.ISO_LOCAL_DATE_TIME` value the previous
 * format used: it carries no offset, so `Date.parse` reads it in this runtime's own timezone
 * (UTC on Cloud Functions), which is the best available reading of a value that never recorded
 * where it was written. Both are accepted because both exist — documents written before the
 * change, and documents a phone still running an older build keeps writing.
 *
 * Returns `NaN` for anything unreadable, so the caller's `Number.isFinite` fallback still
 * covers it.
 *
 * @param {*} timestamp The document's `timestamp` field, of whatever type it happens to be.
 * @return {number} Epoch millis, or `NaN`.
 */
function sentAtMillisOf(timestamp) {
  if (typeof timestamp === 'number') return timestamp;
  if (typeof timestamp === 'string') return Date.parse(timestamp);
  return NaN;
}

/**
 * The chat cards (`ActivityKind` names in `message.activity.kind`) that are a record and never
 * a push. Every other message is pushed, cards included.
 *
 * - `REQUEST_LAST_CHANCE`: the proposer gave the other parent a last chance. They are told by
 *   its own push type, `request_last_chance`, which carries the new end; a chat push as well
 *   would tell them twice.
 * - `REQUEST_UNANSWERED`: the request ended with no answer. Nothing more is sent to the parent
 *   who did not answer once their last chance has run (the spec's "nagging" rule); the end is
 *   the proposer's news, not theirs.
 * - `STICKER_SENT`: a sticker's card in the thread (25 October 2026). The sticker has its own
 *   push, `sticker_received`, queued by the sender's phone; a chat push as well would tell the
 *   receiver twice.
 * - The cards whose news the sender's phone always pushes under its own type as well (notification
 *   audit, 9 November 2026): a change request (`change_request_created`), a day swap offered,
 *   accepted or declined (`day_swap_*`, `day_swap_group_*`), a custody proposal and its answer
 *   (`custody_proposal_*`), a new expense (`expense_added`) and an expense split proposal and its
 *   answer (`split_ratio_*`). Each reached the other parent twice — once in English on the chat
 *   channel, once in their language on the channel muting is for. A withdrawal has no push type
 *   of its own, so its card is still pushed.
 *
 * The names must stay the ones the app writes (`ActivityKind` in `ActivityAnnouncement.kt`): a
 * name that drifts here is a card that is pushed again, with nothing failing. An important event's
 * `EVENT_CREATED` card is skipped too, by [announcedByItsOwnPush], since only the event says it is
 * important.
 *
 * @const {!Set<string>}
 */
const SILENT_CARD_KINDS = new Set([
  'REQUEST_LAST_CHANCE', 'REQUEST_UNANSWERED', 'STICKER_SENT',
  'CHANGE_REQUESTED',
  'DAY_SWAP_OFFERED', 'DAY_SWAP_ACCEPTED', 'DAY_SWAP_DECLINED',
  'CUSTODY_PROPOSED', 'CUSTODY_ACCEPTED', 'CUSTODY_DECLINED',
  'EXPENSE_ADDED',
  'SPLIT_PROPOSED', 'SPLIT_ACCEPTED', 'SPLIT_DECLINED',
]);

/**
 * Whether [message] is the `EVENT_CREATED` card of an event marked important, whose sender's phone
 * pushes `event_important` for it: the card is then a record only, as for [SILENT_CARD_KINDS]. A
 * missing event document (its upload has not landed yet) pushes the card, as before.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {Object} message The created `messages/{messageId}` document's data.
 * @return {Promise<boolean>}
 */
async function announcedByItsOwnPush(db, message) {
  const activity = message.activity;
  if (!activity || activity.kind !== 'EVENT_CREATED' || !activity.entityId) return false;
  const eventSnap = await db.collection('events').doc(String(activity.entityId)).get();
  return eventSnap.exists === true && (eventSnap.data() || {}).isImportant === true;
}

/**
 * A chat card's facts for its push, so the receiving phone words the card in its reader's language
 * the way the thread does (notification audit, 9 November 2026). `preview` stays beside them: it is
 * the card's base-English fallback, which an older build shows, and which every reader used to get.
 * Plain strings under keys of their own, never the sentence; a message that is not a card adds
 * nothing.
 *
 * @param {Object} activity The message's `activity` map, or undefined.
 * @return {!Object<string, string>}
 */
function cardPushFields(activity) {
  if (!activity || !activity.kind || !activity.entityType || !activity.entityId) return {};
  const fields = {
    activityKind: String(activity.kind),
    activityEntityType: String(activity.entityType),
    activityEntityId: String(activity.entityId).slice(0, CHAT_MESSAGE_PREVIEW_LENGTH),
    activityTitle: String(activity.title || '').slice(0, CHAT_MESSAGE_PREVIEW_LENGTH),
  };
  if (activity.whenIso) fields.activityWhenIso = String(activity.whenIso).slice(0, CHAT_MESSAGE_PREVIEW_LENGTH);
  if (activity.amount) fields.activityAmount = String(activity.amount).slice(0, CHAT_MESSAGE_PREVIEW_LENGTH);
  if (activity.currency) fields.activityCurrency = String(activity.currency).slice(0, CHAT_MESSAGE_PREVIEW_LENGTH);
  return fields;
}

/**
 * Queues a push notification for the other participant when a chat message is created,
 * unless they have already read past it.
 *
 * Exposed separately from the `onChatMessageCreated` trigger (mirroring
 * `unpairCoParentImpl`) purely so it can be exercised against a fake Firestore in tests.
 *
 * Every failure mode below is a quiet no-op rather than a thrown error, because a Firestore
 * `onCreate` trigger retries an uncaught rejection indefinitely, and none of these describes
 * something a retry could fix:
 * - the conversation document does not exist (deleted, or the message somehow predates it),
 * - `participants` holds no second uid distinct from the sender (a malformed or legacy
 *   conversation document),
 * - the sender is not one of the conversation's participants (the same malformed-document
 *   case, from the other side).
 *
 * The suppression rule reads `lastReadAt[recipient]` — an epoch-millis number, written a
 * dotted-path field at a time by `FirestoreMessageDataSource.markRead` — and skips the push
 * once that mark is at or past the message. A conversation that predates the read-mark
 * feature, or one the recipient has simply never opened, carries no `lastReadAt` entry at
 * all: `(conversation.lastReadAt || {})[recipient]` is `undefined` either way, defaulted to
 * `0` here so a never-read conversation always favours notifying rather than silently
 * swallowing the very first message.
 *
 * `message.timestamp` comes in either wire format — see [sentAtMillisOf]. A timestamp that
 * cannot be read at all falls back to "now" rather than to epoch `0`: falling back to `0`
 * would make an unreadable value look "already read" against a never-read conversation's own
 * `0` default and silently swallow the push instead of sending one.
 *
 * Only the first non-sender uid in `participants` is ever notified. `ConversationKey.of`
 * only ever produces a two-uid conversation today, so a third participant is unreachable in
 * practice — but if that ever changes, this silently notifies just one of the other
 * participants rather than all of them, which would need a deliberate decision, not a
 * side effect of `Array.prototype.find`.
 *
 * `messageType` is not read here: only `TEXT` messages are sent today (`MessageType.IMAGE`
 * and `VOICE` exist on the model but nothing produces them yet), so `message.content` is
 * always the right preview source. Once either ships, this will push an empty-body
 * notification for it — not a live bug, but worth fixing at that point rather than being
 * rediscovered as one.
 *
 * A chat card's kind (`message.activity.kind`) is read first: those in [SILENT_CARD_KINDS]
 * push nobody, and are skipped before anything is looked up; an important event's card is skipped
 * once the event is read ([announcedByItsOwnPush]). Every other card carries its facts
 * ([cardPushFields]) for the receiving phone to word.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {Object} message The created `messages/{messageId}` document's data.
 * @return {Promise<void>}
 */
async function notifyOfChatMessage(db, message) {
  if (message && message.activity && SILENT_CARD_KINDS.has(message.activity.kind)) return;

  const conversationId = message && message.conversationId;
  if (!conversationId) return;

  const conversationSnap = await db.collection('conversations').doc(conversationId).get();
  const conversation = conversationSnap.data();
  if (!conversation) return;

  const participants = conversation.participants || [];
  if (!participants.includes(message.senderId)) return;

  const recipient = participants.find((uid) => uid !== message.senderId);
  if (!recipient) return;

  // The pairing behind the thread must still be live, and the name on the push is the one the
  // sender's own profile carries — never the `senderName` the message document was written
  // with. `firestore.rules` now refuses a message once the pair has unpaired, but a document
  // that predates that rule, or a rules deploy that lags this function, must not become a way
  // for an ex-partner to put text on the other parent's lock screen under any name they like.
  const senderSnap = await db.collection('users').doc(message.senderId).get();
  const sender = senderSnap.exists ? (senderSnap.data() || {}) : null;
  if (!sender || !partnersOf(sender).includes(recipient)) return;

  const readMark = (conversation.lastReadAt || {})[recipient] || 0;
  const parsedTimestamp = sentAtMillisOf(message.timestamp);
  const sentAt = Number.isFinite(parsedTimestamp) ? parsedTimestamp : Date.now();
  if (readMark >= sentAt) return;

  if (await announcedByItsOwnPush(db, message)) return;

  await db.collection('notification_queue').add({
    targetUserId: recipient,
    data: {
      type: 'chat_message',
      conversationId,
      // A conversation id *is* the family id — both are `FamilyKey.of` of the pair (M-8). Sent
      // under its own key anyway, so the receiving device reads one field for every type.
      familyId: conversationId,
      // `actorName`/`preview` rather than `title`/`body`, so that no queued payload anywhere
      // carries pre-written notification text and the security rule can refuse those two keys
      // outright (SEC-3). This one still relays rather than composes — a chat notification's
      // title *is* the sender and its body *is* the message — but only this function has seen
      // the message, and the rule refuses `chat_message` from a client, so relaying it here is
      // not the hole that relaying the others was.
      actorName: sender.name || '',
      preview: String(message.content || '').slice(0, CHAT_MESSAGE_PREVIEW_LENGTH),
      ...cardPushFields(message.activity),
    },
    status: 'pending',
    createdAt: FieldValue.serverTimestamp(),
  });
}

exports.notifyOfChatMessage = notifyOfChatMessage;

/**
 * Notifies the other parent when a message is created.
 *
 * Skipped when the recipient's read mark is already at or past this message — they are
 * looking at the thread as it arrives, and a push would be noise. See
 * [notifyOfChatMessage] for the suppression rule and the no-reader guards.
 */
exports.onChatMessageCreated = regional.firestore
    .document('messages/{messageId}')
    .onCreate(async (snap) => {
      await notifyOfChatMessage(admin.firestore(), snap.data());
      return null;
    });

/** Firestore caps a batched write at 500 operations; stay clear of the edge. */
const ACCOUNT_DELETE_BATCH_LIMIT = 400;

/**
 * Collections holding documents stamped with their author's uid in `createdByFirebaseUid`.
 *
 * Everything here is deleted outright when that author erases their account: it is content
 * they entered, and this app has no notion of transferring ownership of a record to the other
 * parent. See [deleteAccountDataImpl] for what that costs the co-parent and why it is still
 * the right default.
 */
const AUTHORED_COLLECTIONS =
  ['events', 'child_info', 'pets', 'expenses', 'budgets', 'family_documents'];

exports.AUTHORED_COLLECTIONS = AUTHORED_COLLECTIONS;

/**
 * Where each authored collection keeps its files in Cloud Storage, keyed by the document id.
 *
 * Mirrors `FirebaseImageStorage` on the client (L-4): a record's photos are in its own folder under
 * its family — `{prefix}/{familyId}/{recordId}/` — or, for a photo taken before the uploader had a
 * family, under their personal `{prefix}/solo_{uid}/{recordId}/`; both are deleted
 * (`recordPhotoFolders`). A photo the departing parent added to the co-parent's record stays with
 * that record, the way a vault document belongs to whoever filed it: the record is what it is a
 * photo *of*. `budgets` has no files. A layout added on the client without an entry here is a file
 * an erased account leaves behind.
 */
const AUTHORED_FILES = {
  events: {folders: (id, data) => recordPhotos.recordPhotoFolders('events', id, data)},
  expenses: {folders: (id, data) => recordPhotos.recordPhotoFolders('expenses', id, data)},
  child_info: {folders: (id, data) => recordPhotos.recordPhotoFolders('child_info', id, data)},
  pets: {folders: (id, data) => recordPhotos.recordPhotoFolders('pets', id, data)},
  // The vault (MON-23) keys its folder by family as well as by document, so the layout reads the
  // stored `familyId`. A document without one cannot exist under the create rule; the guard in
  // [deleteFilesOf] is for a hand-edited one, which must not become a prefix of the whole vault.
  family_documents: {prefix: (id, data) => `family_documents/${data.familyId}/${id}/`},
};

exports.AUTHORED_FILES = AUTHORED_FILES;

/**
 * Deletes the Storage files belonging to the records [uid] authored.
 *
 * Runs **before** the documents go, because the documents are the only index of which files
 * exist: once `events/{id}` is deleted nothing names `event_images/{id}.jpg` any more, and a
 * child's medical photographs would stay in the bucket under an id nobody can look up. A missing
 * object is not an error — most events have no photo — but any other failure propagates, so the
 * callable fails while the documents still exist and a retry can find the files again.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {?Object} bucket A `@google-cloud/storage` bucket, or null to skip (tests that do not
 *     exercise Storage).
 * @param {string} uid The account being erased.
 * @return {Promise<number>} How many objects or folders were deleted.
 */
async function deleteAuthoredFiles(db, bucket, uid) {
  if (!bucket) return 0;
  let deleted = 0;
  // The departing parent's personal photo folders, whole: photos taken before they had a family,
  // on records that may since have gone or never saved (L-4).
  for (const folder of recordPhotos.soloPhotoFolders(uid)) {
    await bucket.deleteFiles({prefix: folder, force: true});
    deleted++;
  }
  for (const collection of Object.keys(AUTHORED_FILES)) {
    const snap = await db.collection(collection)
        .where('createdByFirebaseUid', '==', uid)
        .get();
    for (const doc of snap.docs) {
      if (await deleteFilesOf(bucket, collection, doc.id, doc.data())) deleted++;
    }
  }
  return deleted;
}

exports.deleteAuthoredFiles = deleteAuthoredFiles;

/**
 * Deletes the file or folder [AUTHORED_FILES] names for one record.
 *
 * @param {!Object} bucket A `@google-cloud/storage` bucket.
 * @param {string} collection The record's collection.
 * @param {string} id The record's document id.
 * @param {!Object} data The record's data; the vault's layout reads `familyId` from it.
 * @return {Promise<boolean>} Whether anything was asked to go (false for a record whose layout
 *     cannot be derived).
 */
async function deleteFilesOf(bucket, collection, id, data) {
  const layout = AUTHORED_FILES[collection];
  if (!layout) return false;
  if (layout.folders) {
    const folders = layout.folders(id, data || {});
    for (const folder of folders) {
      await bucket.deleteFiles({prefix: folder, force: true});
    }
    return folders.length > 0;
  }
  if (collection === 'family_documents' && !(data && data.familyId)) return false;
  await bucket.deleteFiles({prefix: layout.prefix(id, data || {}), force: true});
  return true;
}

/**
 * Deletes every file sent in a conversation (MON-23), `chat_attachments/{conversationId}/`.
 *
 * Chat is erased whole with an account (see [deleteAccountDataImpl]), so its files go whole too,
 * whichever parent sent them — the same reasoning, and no client can delete one (the Storage rule
 * refuses it), so this is the only path that ever does.
 *
 * @param {?Object} bucket The Storage bucket, or null to skip.
 * @param {string} conversationId The thread being erased.
 * @return {Promise<number>} 1 when the folder was asked to go, 0 when skipped.
 */
async function deleteChatAttachments(bucket, conversationId) {
  if (!bucket || !conversationId) return 0;
  await bucket.deleteFiles({prefix: `chat_attachments/${conversationId}/`, force: true});
  return 1;
}

/**
 * Deletes every document a query returns, in batches below the write cap.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {FirebaseFirestore.Query} query The documents to remove.
 * @return {Promise<number>} How many documents were deleted.
 */
async function deleteQueryInBatches(db, query) {
  const snap = await query.get();
  let batch = db.batch();
  let pending = 0;
  let deleted = 0;

  for (const doc of snap.docs) {
    batch.delete(doc.ref);
    pending++;
    deleted++;
    if (pending === ACCOUNT_DELETE_BATCH_LIMIT) {
      await batch.commit();
      batch = db.batch();
      pending = 0;
    }
  }
  if (pending > 0) {
    await batch.commit();
  }
  return deleted;
}

exports.deleteQueryInBatches = deleteQueryInBatches;

/**
 * Removes [uid] from the `sharedWith` array of documents somebody else created.
 *
 * The counterpart to deleting the user's own records: a document another parent authored is
 * *their* data and stays, but the departing account must not remain in its audience. Documents
 * the user created are skipped here — they are deleted wholesale instead, and issuing both a
 * narrow and a delete for one document would be two writes for one outcome.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} uid The departing account.
 * @return {Promise<number>} How many documents were narrowed.
 */
async function scrubFromAudiences(db, uid) {
  let narrowed = 0;

  for (const collection of ERASED_AUDIENCE_COLLECTIONS) {
    const snap = await db.collection(collection)
        .where('sharedWith', 'array-contains', uid)
        .get();

    let batch = db.batch();
    let pending = 0;

    for (const doc of snap.docs) {
      const data = doc.data();
      if (data.createdByFirebaseUid === uid) {
        continue;
      }
      const update = {sharedWith: FieldValue.arrayRemove(uid)};
      // A guest of a child's record (`acceptGuestInvitation`) is in `sharedWith` *and* in the
      // `guests` map, which holds their name and grant. Both go: the grant would otherwise keep
      // naming a person who no longer has an account until the guest sweep found it expired.
      if (collection === 'child_info' && data.guests && typeof data.guests === 'object' &&
          Object.prototype.hasOwnProperty.call(data.guests, uid)) {
        update[`guests.${uid}`] = FieldValue.delete();
      }
      batch.update(doc.ref, update);
      pending++;
      narrowed++;
      if (pending === ACCOUNT_DELETE_BATCH_LIMIT) {
        await batch.commit();
        batch = db.batch();
        pending = 0;
      }
    }
    if (pending > 0) {
      await batch.commit();
    }
  }

  return narrowed;
}

exports.scrubFromAudiences = scrubFromAudiences;

/**
 * Removes [uid] from the audience of every event revision somebody else saved (MON-4).
 *
 * Separate from [scrubFromAudiences] because a revision's author is `editorUid`, not
 * `createdByFirebaseUid`, and because [SHARED_AUDIENCE_COLLECTIONS] also drives the unpair
 * sweep — which must **not** narrow revisions: an ex-partner keeps the history they could see,
 * as they keep the chat. Erasure is different: the account is gone and its uid is personal data.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} uid The departing account.
 * @return {Promise<number>} How many revisions were narrowed.
 */
async function scrubRevisionAudiences(db, uid) {
  const snap = await db.collection('event_versions')
      .where('sharedWith', 'array-contains', uid)
      .get();

  let batch = db.batch();
  let pending = 0;
  let narrowed = 0;

  for (const doc of snap.docs) {
    if (doc.data().editorUid === uid) {
      continue;
    }
    batch.update(doc.ref, {
      sharedWith: FieldValue.arrayRemove(uid),
    });
    pending++;
    narrowed++;
    if (pending === ACCOUNT_DELETE_BATCH_LIMIT) {
      await batch.commit();
      batch = db.batch();
      pending = 0;
    }
  }
  if (pending > 0) {
    await batch.commit();
  }
  return narrowed;
}

exports.scrubRevisionAudiences = scrubRevisionAudiences;

/**
 * How long a conversation outlives the account of a parent who deleted theirs, for the parent who
 * remains to read and export it.
 *
 * The owner's decision (GDPR review, September 2026). A 1:1 thread is both parents' record: the
 * departing parent's messages are their personal data, which Art. 17 lets them erase, and the
 * whole thread is the other parent's record of what was said to them — in a custody dispute it
 * is often the evidence. Erasing it the moment one side leaves took the second parent's record
 * without a word. Thirty days, announced by a push and a banner in the thread, lets them export
 * it (the Family tab → Export the record) first; Art. 17(3)(e) and 6(1)(f) are what carry the
 * retention. After that the thread goes whole, as it always did ([sweepRetainedConversationsImpl]).
 * Thirty days rather than longer because the only thing it has to allow is one export.
 */
const DEPARTED_CHAT_RETENTION_DAYS = 30;

exports.DEPARTED_CHAT_RETENTION_DAYS = DEPARTED_CHAT_RETENTION_DAYS;

/**
 * The push type that tells the remaining parent, and the one server-only type the account
 * deletion queues. `PushPayload.COPARENT_ACCOUNT_DELETED` on the client; not in `firestore.rules`'
 * client allow-list, so no client can forge it.
 */
const COPARENT_ACCOUNT_DELETED = 'coparent_account_deleted';

/**
 * The calendar day, `YYYY-MM-DD` in UTC, of an instant.
 *
 * What the push carries as its `date`, beside the exact `retainedUntilMillis`. The phone words the
 * deadline from the millis, as a day in its own zone — which is never later than the day the sweep
 * deletes the thread, since the sweep runs *after* the deadline — and falls back to this UTC day
 * only when the millis cannot be read.
 *
 * @param {number} millis Epoch millis.
 * @return {string} The ISO date.
 */
function isoDateUtc(millis) {
  return new Date(millis).toISOString().slice(0, 10);
}

/**
 * The other participants of [conversation] who still have an account, in stored order.
 *
 * "Has an account" is read as "has a profile": the profile is the last thing [deleteAccountDataImpl]
 * deletes, and `isPartnerOf` in the rules keys on it too.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {!Object} conversation The conversation's data.
 * @param {string} uid The departing account.
 * @return {Promise<!Array<string>>} The remaining participants.
 */
async function remainingParticipants(db, conversation, uid) {
  const others = (conversation.participants || [])
      .filter((p) => typeof p === 'string' && p !== '' && p !== uid);
  const remaining = [];
  for (const other of others) {
    const snap = await db.collection('users').doc(other).get();
    if (snap.exists) remaining.push(other);
  }
  return remaining;
}

/**
 * Deletes one conversation whole: its files, then its messages, then the document.
 *
 * The files first, while the messages that name them still exist — the same order as
 * [deleteAuthoredFiles] — so a failure leaves the thread for a retry to find.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {?Object} bucket The Storage bucket, or null to skip files.
 * @param {string} conversationId The thread.
 * @return {Promise<{messages: number, attachments: number}>} What went.
 */
async function deleteConversationWhole(db, bucket, conversationId) {
  const attachments = await deleteChatAttachments(bucket, conversationId);
  const messages = await deleteQueryInBatches(
      db, db.collection('messages').where('conversationId', '==', conversationId));
  await db.collection('conversations').doc(conversationId).delete();
  return {messages, attachments};
}

/**
 * What account deletion does to the departing parent's conversations.
 *
 * - **Somebody else in the thread still has an account**: the thread stays for
 *   [DEPARTED_CHAT_RETENTION_DAYS], messages and files untouched, and the document is marked with
 *   `retainedUntilMillis`, `departedUid` and `departedName` (read before the profile goes). Those
 *   three are written by this function only — `firestore.rules` refuses them from a client, and
 *   refuses any new message in a thread that carries `departedUid`. The remaining parent is queued
 *   one `coparent_account_deleted` push naming the deadline and the thread. The departing account
 *   loses every way to read it: its Auth user is deleted by the callable.
 * - **Nobody else remains** — the other parent deleted their account first, or never existed —
 *   the thread is deleted whole at once, as it always was.
 *
 * **Idempotent on a retry.** A thread this account already marked keeps its deadline and is not
 * announced again: re-marking it would move the deadline and send a second push for one departure.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} uid The departing account.
 * @param {string} departedName The departing parent's display name, '' when unknown.
 * @param {?Object} bucket The Storage bucket, or null to skip files.
 * @param {number} nowMillis The instant of the deletion.
 * @return {Promise<!Object>} `{retained, deleted, messages, attachments, notified}`.
 */
async function retainOrDeleteConversations(db, uid, departedName, bucket, nowMillis) {
  const result = {retained: 0, deleted: 0, messages: 0, attachments: 0, notified: []};
  const conversations = await db.collection('conversations')
      .where('participants', 'array-contains', uid)
      .get();
  for (const conversation of conversations.docs) {
    const data = conversation.data() || {};
    const remaining = await remainingParticipants(db, data, uid);
    if (remaining.length === 0) {
      const gone = await deleteConversationWhole(db, bucket, conversation.id);
      result.deleted++;
      result.messages += gone.messages;
      result.attachments += gone.attachments;
      continue;
    }
    result.retained++;
    if (data.departedUid === uid && typeof data.retainedUntilMillis === 'number') {
      continue;
    }
    const retainedUntilMillis = nowMillis + DEPARTED_CHAT_RETENTION_DAYS * DAY_MILLIS;
    await db.collection('conversations').doc(conversation.id).update({
      retainedUntilMillis,
      departedUid: uid,
      departedName,
    });
    for (const target of remaining) {
      try {
        await db.collection('notification_queue').add({
          targetUserId: target,
          data: {
            type: COPARENT_ACCOUNT_DELETED,
            actorName: departedName,
            date: isoDateUtc(retainedUntilMillis),
            retainedUntilMillis: String(retainedUntilMillis),
            conversationId: conversation.id,
            // The family the thread belonged to (M-8), so a phone in two families opens it. Built
            // from the pair rather than read off the thread id, which an older thread may not
            // share with its family.
            familyId: custodyModelKey(uid, target),
          },
          status: 'pending',
          createdAt: FieldValue.serverTimestamp(),
        });
        result.notified.push(target);
      } catch (err) {
        // The thread is kept either way; an undelivered notice must not stop an erasure. The
        // banner in the thread still says it.
        console.error(`Account-deleted notice could not be queued for ${target}`, err);
      }
    }
  }
  return result;
}

exports.retainOrDeleteConversations = retainOrDeleteConversations;

/** How many lapsed conversations one run of the retention sweep deletes; the next run takes the rest. */
const RETAINED_CHAT_SWEEP_LIMIT = 200;

/**
 * Deletes the conversations whose [DEPARTED_CHAT_RETENTION_DAYS] have run out — files, messages,
 * then the document, exactly as account deletion used to at once.
 *
 * A range query on `retainedUntilMillis` (`> 0` and `<= now`), which only ever matches a number,
 * so a thread nobody marked is never touched; and a marked thread without `departedUid` is left
 * alone as well, because only [retainOrDeleteConversations] writes the two together and anything
 * else is not ours to guess about. Bounded per run by [RETAINED_CHAT_SWEEP_LIMIT].
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {number} nowMillis The instant to sweep at.
 * @param {?Object=} bucket The Storage bucket, or null to skip files (tests).
 * @return {Promise<number>} How many conversations were deleted.
 */
async function sweepRetainedConversationsImpl(db, nowMillis, bucket) {
  const snap = await db.collection('conversations')
      .where('retainedUntilMillis', '>', 0)
      .where('retainedUntilMillis', '<=', nowMillis)
      .limit(RETAINED_CHAT_SWEEP_LIMIT)
      .get();
  let removed = 0;
  for (const doc of snap.docs) {
    const departedUid = (doc.data() || {}).departedUid;
    if (typeof departedUid !== 'string' || departedUid === '') continue;
    await deleteConversationWhole(db, bucket || null, doc.id);
    removed++;
  }
  return removed;
}

exports.sweepRetainedConversationsImpl = sweepRetainedConversationsImpl;

/**
 * The maps in `parenting_plans/{familyId}` keyed by a parent's uid — one parent's half of the
 * plan (CLAUDE.md item 21; the same four the rules' `hasOnly` checks name).
 */
const PLAN_HALF_FIELDS = ['answers', 'agreedTo', 'catalogueVersions', 'updatedAt'];

/**
 * Erases everything an account holds, and returns a per-collection tally.
 *
 * **Why this exists at all.** `FirebaseAuthService.deleteCurrentUser()` on the client removes
 * the Auth user and nothing else, so every event, every message, and a child's whole medical
 * profile stayed in Firestore under a uid nobody could sign in as — unreachable, unerasable,
 * and still there. Google Play requires an in-app deletion path for any app offering account
 * creation, and GDPR Art. 17 requires the data to actually go.
 *
 * **What is deleted, and the decision behind it.** Documents the user *authored* go
 * ([AUTHORED_COLLECTIONS]); documents somebody else authored stay, with the departing uid
 * scrubbed from their `sharedWith`. That is the honest reading of erasure — but it is worth
 * being plain about the cost, because it is not small: **the co-parent loses the events,
 * expenses and child records this parent created.** The alternative — transferring authorship
 * to the co-parent — keeps a shared calendar intact but means an erasure request leaves the
 * requester's entries in somebody else's account, which is the thing erasure is supposed to
 * prevent. Neither is free. This picks the one the regulation asks for, and the client warns
 * the user before calling it.
 *
 * **Chat is kept for the parent who remains, for [DEPARTED_CHAT_RETENTION_DAYS], then deleted
 * whole** (September 2026, owner decision; [retainOrDeleteConversations]). Deleting it at once
 * took the other parent's own record of what was said to them — often the evidence in a custody
 * case — without a word. Now the thread is marked with its deadline, the remaining parent gets
 * one `coparent_account_deleted` push (instead of `pairing_removed`: one departure, one push) and
 * a banner in the thread, and can export it; [sweepRetainedConversationsImpl] deletes it once the
 * deadline passes. A thread with nobody left in it is still deleted at once. Half a conversation
 * is still worse than none, which is why it is never trimmed to one side's messages.
 *
 * **Order matters.** The pairing is torn down first, through the existing
 * [unpairCoParentImpl], so the co-parent's `partnerId` is cleared and the audience sweep that
 * unpair already performs runs while both accounts still exist. The Auth user is deleted
 * **last**, by the callable rather than here: while it exists, a failed run can simply be
 * retried, and a partial deletion leaves an account the user can still sign into and try
 * again. Deleting the credential first would strand whatever remained.
 *
 * Takes `db` as a parameter for the reason every other `*Impl` in this file does: it is the
 * only way to exercise the batching and the ordering without a live Firestore.
 *
 * **Files go with their records.** Event photos, receipts, a child's medical photographs and pet
 * photographs live in Cloud Storage under paths derived from the record's id, and are deleted
 * through [deleteAuthoredFiles] before the records that name them. Until September 2026 they
 * were not: the documents went and the files stayed, which the deletion page promised otherwise.
 * The document vault (MON-23) is an authored collection like the others — this parent's filings
 * and their files go, the co-parent's stay — and files sent in chat go with the chat, whole,
 * when the chat goes.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} uid The account being erased.
 * @param {?Object=} bucket The Storage bucket holding the account's files; omitted in tests that
 *     do not exercise Storage, in which case no file is touched.
 * @param {number=} nowMillis The instant of the deletion; `Date.now()` when omitted.
 * @param {?{config: ?Object, fetch: ?Function}=} apple What Apple's token is revoked with;
 *     omitted, the deployment's configuration and the global `fetch` ([eraseAppleToken]).
 * @return {Promise<!Object>} Counts per collection, plus `unpairedFrom`.
 */
async function deleteAccountDataImpl(db, uid, bucket, nowMillis, apple) {
  const removed = {};
  const now = typeof nowMillis === 'number' ? nowMillis : Date.now();

  // Every co-parent, read before any of the links come down: unpairing clears the list this
  // is read from, and the parenting plans below are keyed by the pair. The name too, for the
  // retained threads below: the profile is the last thing to go, but the thread must name the
  // parent who left after it has.
  const profileSnap = await db.collection('users').doc(uid).get();
  const profile = profileSnap.exists ? profileSnap.data() : null;
  const partners = partnersOf(profile);
  const departedName = profile && typeof profile.name === 'string' ? profile.name : '';

  // The co-parents who will hear about this through their kept thread rather than through
  // `pairing_removed`: one departure, one push, and the more specific one wins.
  const threadsBefore = await db.collection('conversations')
      .where('participants', 'array-contains', uid)
      .get();
  const toldByThread = new Set();
  for (const doc of threadsBefore.docs) {
    for (const other of (doc.data() || {}).participants || []) {
      if (other !== uid) toldByThread.add(other);
    }
  }

  // Tear each co-parent link down first, while both accounts still exist. This also runs the
  // shared-audience revocation unpair already owns, so the ex-partner is out of this user's
  // documents before those documents are removed. One call per relationship: with two
  // co-parents an unnamed unpair is refused as ambiguous, and an account erased with its
  // pairings intact left every co-parent's `partnerIds` naming a uid nobody could sign in as.
  let unpairedFrom = null;
  for (const partnerId of partners.length > 0 ? partners : [null]) {
    try {
      const unpair = await unpairCoParentImpl(
          db, uid, partnerId, {notifyPartner: !toldByThread.has(partnerId)});
      unpairedFrom = unpairedFrom || unpair.unpairedFrom;
    } catch (err) {
      // An account with no partner, or a sweep that could not finish, must not stop an erasure
      // request. The deletions below remove the same documents the sweep would have narrowed.
      console.error(`Unpair during account deletion failed for ${uid}`, err);
    }
  }

  // The parenting plan is keyed by the pair and holds this parent's own answers under their
  // uid — personal data the erasure has to reach. The co-parent's half goes with it: a plan is
  // two halves and a derived agreement (CLAUDE.md item 21), and half a plan with nobody to
  // agree it with is the same "answering nothing" a half-deleted chat would be.
  removed.parenting_plans = 0;
  for (const partnerId of partners) {
    await db.collection('parenting_plans').doc(custodyModelKey(uid, partnerId)).delete();
    removed.parenting_plans += 1;
  }

  // The plans of relationships that had **already ended** before the deletion. Unpair leaves a
  // plan in place, so this parent's answers stayed in every former family's plan under their uid
  // — personal data the erasure did not reach. Nothing lists a person's former co-parents but
  // the accepted invitations [hadAnotherCoParent] reads, so they are the index here too. Only
  // this parent's half is taken out: the former co-parent's own answers are theirs, and the
  // agreement, derived from both halves (item 21), lapses on its own.
  removed.parenting_plans_scrubbed = 0;
  for (const other of await coParentsByInvitation(db, uid)) {
    if (partners.includes(other)) continue;
    const planRef = db.collection('parenting_plans').doc(custodyModelKey(uid, other));
    const plan = await planRef.get();
    if (!plan.exists) continue;
    await planRef.update(Object.fromEntries(PLAN_HALF_FIELDS.map((field) =>
      [`${field}.${uid}`, FieldValue.delete()])));
    removed.parenting_plans_scrubbed += 1;
  }

  // The Google OAuth fingerprint (SEC-1 §2). Nothing else deletes it, and a fingerprint of a
  // refresh token issued to an account that no longer exists has no reason to remain.
  await db.collection('google_oauth').doc(uid).delete();

  // Apple's refresh token (MON-24 phase 4): revoked, as Apple requires of an account deleted in
  // the app, and deleted whether or not Apple answered — a failed revoke is logged with the uid
  // and never stops the erasure. Early, so a later failure cannot leave the token unrevoked.
  removed.apple_tokens = await eraseAppleToken(db, uid,
      apple === undefined ? {config: appleConfigFromEnv(), fetch} : apple, now);

  // The AI assist quota (MON-12): a date and a count, keyed by the uid, and nothing else.
  await db.collection(aiAssist.AI_USAGE_COLLECTION).doc(uid).delete();

  // The count of wrong invitation codes (redeem-guard.js): a window and a number, keyed by uid.
  await db.collection(redeemGuard.REDEEM_ATTEMPTS_COLLECTION).doc(uid).delete();

  // An inactivity warning (inactive-accounts.js): two times and the last activity, keyed by uid.
  await db.collection(inactiveAccounts.NOTICES_COLLECTION).doc(uid).delete();

  // Files first: the documents deleted next are the only record of which files exist.
  removed.storage = await deleteAuthoredFiles(db, bucket || null, uid);

  for (const collection of AUTHORED_COLLECTIONS) {
    removed[collection] = await deleteQueryInBatches(
        db, db.collection(collection).where('createdByFirebaseUid', '==', uid));
  }

  removed.sharedWithScrubbed = await scrubFromAudiences(db, uid);

  // Event revisions (MON-4). The ones this parent saved are their words and go; the co-parent's
  // stay — including revisions of events this parent created, which are the co-parent's record
  // of what they changed — with the departing uid taken out of their audience. Clients can never
  // delete a revision (`firestore.rules`), so this is the one path that does.
  removed.event_versions = await deleteQueryInBatches(
      db, db.collection('event_versions').where('editorUid', '==', uid));
  removed.event_versions_scrubbed = await scrubRevisionAudiences(db, uid);

  // Export receipts (MON-16): scrubbed, never deleted once registered — the hash may already be
  // vouching for a file in front of a court, and erasing one parent must not un-verify the other
  // parent's evidence. Runs before the conversations go, because a surviving thread's id is one
  // of the ways a family this account was once in can still be named.
  const threads = await db.collection('conversations')
      .where('participants', 'array-contains', uid)
      .get();
  const receipts = await exportReceipts.scrubReceipts(db, uid,
      partners.map((partnerId) => custodyModelKey(uid, partnerId))
          .concat(threads.docs.map((doc) => doc.id)));
  removed.export_receipts_scrubbed = receipts.scrubbed;
  removed.export_receipts_deleted = receipts.deleted;

  // Change requests name their two parties directly rather than through an audience array.
  removed.change_requests =
    await deleteQueryInBatches(db, db.collection('change_requests').where('requestedBy', '==', uid)) +
    await deleteQueryInBatches(db, db.collection('change_requests').where('requestedTo', '==', uid));

  // Conversations: kept for the parent who remains, deleted whole when nobody does — see the
  // block comment above.
  const chats = await retainOrDeleteConversations(db, uid, departedName, bucket || null, now);
  removed.messages = chats.messages;
  removed.chat_attachments = chats.attachments;
  removed.conversations = chats.deleted;
  removed.conversations_retained = chats.retained;

  removed.custody_models = await deleteQueryInBatches(
      db, db.collection('custody_models').where('participants', 'array-contains', uid));

  // Holds both parents' uids, so it is personal data of a deleted account either way.
  removed.family_settings = await deleteQueryInBatches(
      db, db.collection('family_settings').where('participants', 'array-contains', uid));

  // Child support agreements and payments (25 October 2026): each names both parents in
  // `participants`, so they are personal data of a deleted account either way.
  removed.support_agreements = await deleteQueryInBatches(
      db, db.collection('support_agreements').where('participants', 'array-contains', uid));
  removed.payments = await deleteQueryInBatches(
      db, db.collection('payments').where('participants', 'array-contains', uid));

  // The clocks of this account's requests (phase 3a): each names both parents in `participants`,
  // whichever of them proposed. They are personal data of a deleted account either way, and of no
  // use to the parent who stays: a request with nobody left to answer it has no deadline to keep.
  removed.request_deadlines = await deleteQueryInBatches(
      db, db.collection('request_deadlines').where('participants', 'array-contains', uid));

  // Stickers this account received or sent (October 2026): each names its receiver, and a
  // parent's sticker its sender, in `participants`. Kept while the account exists, by owner
  // decision, and personal data of a deleted account either way.
  removed.stickers = await deleteQueryInBatches(
      db, db.collection('stickers').where('participants', 'array-contains', uid));

  // Busy-time sharing, in both directions: a share or an availability document names both
  // parents in `familyParents`, and is personal data of a deleted account either way.
  removed.calendar_shares = await deleteQueryInBatches(
      db, db.collection('calendar_shares').where('familyParents', 'array-contains', uid));
  removed.availability = await deleteQueryInBatches(
      db, db.collection('availability').where('familyParents', 'array-contains', uid));

  // Both directions of the calendar-friend relationship: the grant this user holds over
  // somebody's family, and the grants their own family handed out.
  // Since L-5 a friend holds one grant per family (`{familyId}__{uid}`, carrying `friendUid`), so
  // their own side is a query too; the per-person id from before L-5 is deleted as well, in case
  // the backfill has not re-keyed it yet.
  removed.calendar_friends = await deleteQueryInBatches(
      db, db.collection('calendar_friends').where('familyParents', 'array-contains', uid));
  removed.calendar_friends += await deleteQueryInBatches(
      db, db.collection('calendar_friends').where('friendUid', '==', uid));
  await db.collection('calendar_friends').doc(uid).delete();
  await db.collection('friend_profiles').doc(uid).delete();

  // Both directions of professional access (MON-18): grants over this user's families, and the
  // grants this user holds as a professional over somebody else's.
  removed.professional_grants = await deleteQueryInBatches(
      db, db.collection('professional_grants').where('familyParents', 'array-contains', uid));
  removed.professional_grants += await deleteQueryInBatches(
      db, db.collection('professional_grants').where('proUid', '==', uid));

  // Invitations this account *sent*: a co-parent invitation somebody accepted stays, as the
  // history of that family and the evidence [hadAnotherCoParent] reads for the parent who remains
  // (audit F8, owner decision, October 2026) — without it the server's backfill stamped that
  // parent's records from the ended family into their next one. It keeps the two uids, its status
  // and code; this account's name and both addresses go. Everything else this account sent goes
  // whole: a code nobody redeemed cannot be redeemed any more, and a guest's, friend's or
  // professional's grant ends with the account.
  const sentInvites = await keepAcceptedCoParentInvitations(db, uid);
  removed.invitations = sentInvites.deleted;
  removed.invitations_kept = sentInvites.kept;

  // Invitations this account *accepted* belong to their senders and stay: `acceptedBy` is the
  // evidence [hadAnotherCoParent] reads for the sender's other relationships. What goes is the
  // address the sender typed in to reach this person — their e-mail, in somebody else's record.
  removed.invitations_scrubbed = 0;
  const acceptedInvites = await db.collection('invitations').where('acceptedBy', '==', uid).get();
  for (const doc of acceptedInvites.docs) {
    const toEmail = (doc.data() || {}).toEmail;
    if (typeof toEmail !== 'string' || toEmail === '') continue;
    await db.collection('invitations').doc(doc.id).update({toEmail: ''});
    removed.invitations_scrubbed += 1;
  }

  // Every calendar-feed link into a family this account was in (MON-17), whoever made it: a
  // co-parent's link would stop serving on its own (the family is gone), but its record names
  // this uid and has no reason to outlive the account.
  removed.calendar_feeds = await deleteQueryInBatches(
      db, db.collection('calendar_feeds').where('familyMembers', 'array-contains', uid));

  // Queued pushes addressed to an account that is going away would otherwise be delivered to
  // whatever device still holds its FCM token.
  removed.notification_queue = await deleteQueryInBatches(
      db, db.collection('notification_queue').where('targetUserId', '==', uid));

  // The family subscription: every family billing document naming this parent, and their own store
  // purchases (the purchase token is a payment record of theirs; Google keeps the order).
  removed.family_billing = await deleteQueryInBatches(
      db, db.collection('family_billing').where('members', 'array-contains', uid));
  removed.billing_purchases = await deleteQueryInBatches(
      db, db.collection('billing_purchases').where('purchaserUid', '==', uid));

  // The profile last: while it exists, `isPartnerOf` and the rules keyed on it still resolve,
  // which keeps the deletions above evaluable if any of them are ever moved behind rules.
  await db.collection('users').doc(uid).delete();

  return Object.assign({unpairedFrom}, removed);
}

exports.deleteAccountDataImpl = deleteAccountDataImpl;

/** The fields of a kept invitation that name the account that sent it, blanked at its deletion. */
const SENDER_PERSONAL_FIELDS = ['fromUserName', 'fromUserEmail', 'toEmail'];

/**
 * Deletes the invitations [uid] sent, except the accepted co-parent ones, which lose
 * [SENDER_PERSONAL_FIELDS] and stay. See the call in [deleteAccountDataImpl].
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} uid The departing account.
 * @return {Promise<{deleted: number, kept: number}>} How many went, and how many stayed.
 */
async function keepAcceptedCoParentInvitations(db, uid) {
  const sent = await db.collection('invitations').where('fromUserId', '==', uid).get();
  const result = {deleted: 0, kept: 0};
  for (const doc of sent.docs) {
    const invite = doc.data() || {};
    if (!isAcceptedCoParentInvitation(invite)) {
      await db.collection('invitations').doc(doc.id).delete();
      result.deleted++;
      continue;
    }
    const blanked = {};
    SENDER_PERSONAL_FIELDS
        .filter((field) => typeof invite[field] === 'string' && invite[field] !== '')
        .forEach((field) => {
          blanked[field] = '';
        });
    if (Object.keys(blanked).length > 0) {
      await db.collection('invitations').doc(doc.id).update(blanked);
    }
    result.kept++;
  }
  return result;
}

/**
 * Erases an account's data and then its Auth user — the order [deleteAccount] keeps, for the
 * inactive-account sweep, which deletes an account nobody signed in to.
 *
 * @param {string} uid The account.
 * @return {!Promise<void>} Resolves once the Auth user is gone; rejects, with the data deleted,
 *     when it could not be removed (the next run tries again).
 */
async function deleteInactiveAccount(uid) {
  await deleteAccountDataImpl(admin.firestore(), uid, admin.storage().bucket());
  await admin.auth().deleteUser(uid);
}

/**
 * The daily inactive-account sweep (GDPR Art. 5(1)(e), LEGAL-REVIEW L-16; inactive-accounts.js):
 * a warning after 24 months without use, deletion 60 days later unless the account is used.
 * At 09:00 UTC, an hour after the trial notices. Nothing runs until `INACTIVE_ACCOUNTS_ENABLED`
 * is `true`; the log carries counts, never a uid but a failed account's.
 */
exports.sweepInactiveAccounts = regional.runWith({timeoutSeconds: 540}).pubsub
    .schedule('0 9 * * *').timeZone('UTC')
    .onRun(async () => {
      if (!inactiveAccounts.inactiveSweepEnabled()) return null;
      const out = await inactiveAccounts.sweepInactiveAccountsImpl(admin.firestore(), Date.now(), {
        listUsers: async (pageToken) => admin.auth().listUsers(1000, pageToken),
        getUser: (uid) => admin.auth().getUser(uid),
        deleteAccount: deleteInactiveAccount,
      });
      console.log(`sweepInactiveAccounts: ${JSON.stringify(out)}`);
      return null;
    });

/**
 * Erases the caller's account and everything it holds.
 *
 * Deliberately takes no arguments: an account may only ever delete itself. The client is
 * responsible for confirming the decision — see the warning it must show, in
 * [deleteAccountDataImpl]'s note on what the co-parent loses.
 *
 * The Auth user goes last and only if the data deletion returned cleanly, so a failure leaves
 * an account the user can sign into and retry rather than an orphaned pile of documents.
 *
 * 540 seconds, matching `backfillParentSlots`: the work is bounded by one family's history,
 * but that history has no cap and the default 60 seconds is not obviously enough for an
 * account of several years.
 *
 * @return {Promise<!Object>} What was removed, for the client to log or show.
 */
exports.deleteAccount = regional.runWith({timeoutSeconds: 540}).https.onCall(
    async (data, context) => {
      if (!context.auth) {
        throw new functions.https.HttpsError('unauthenticated', 'Sign in first');
      }
      const uid = context.auth.uid;

      const removed = await deleteAccountDataImpl(
          admin.firestore(), uid, admin.storage().bucket());

      try {
        await admin.auth().deleteUser(uid);
      } catch (err) {
        console.error(`Auth user ${uid} could not be deleted after its data was`, err);
        throw new functions.https.HttpsError(
            'internal',
            'Your data was deleted, but the account itself could not be removed. Please try again.',
            {reason: 'auth-delete-failed'});
      }

      return removed;
    });

// ---- Google OAuth token exchange (SEC-1 §2) ---------------------------------
//
// The Google **web** OAuth client needs a client secret to exchange an authorization code and
// to refresh an access token, and until this existed that secret was compiled into every APK
// (`BuildConfig.GOOGLE_CLIENT_SECRET`). An APK is not a secret: anyone who installs the app has
// it, and with it can mint tokens against the project's OAuth client.
//
// The secret now lives only in the functions' environment. The client sends its authorization
// code here and gets tokens back.

/** Google's token endpoint, which both grants below post to. */
const GOOGLE_TOKEN_HOST = 'oauth2.googleapis.com';

/** The path on [GOOGLE_TOKEN_HOST]. */
const GOOGLE_TOKEN_PATH = '/token';

/** Where a uid's refresh-token fingerprints are recorded. Nothing but Admin ever reads it. */
const GOOGLE_OAUTH_COLLECTION = 'google_oauth';

/**
 * How many refresh tokens one account keeps working: the newest five connections, so a second
 * phone — or a reinstall — does not end the first one's. Bounded, so an account that reconnects
 * every week does not keep every token it was ever issued.
 */
const GOOGLE_REFRESH_TOKENS_KEPT = 5;

/** How long Google's token endpoint may stay silent before it counts as unreachable. */
const GOOGLE_TOKEN_TIMEOUT_MS = 15000;

/**
 * A failure at Google's token endpoint: what Google answered, or that it did not answer.
 *
 * The message carries Google's own description for the log; it never reaches the app, which is
 * told only what [googleTokenFailure] makes of [status] and [oauthError].
 */
class GoogleTokenError extends Error {
  /**
   * @param {string} message For the log.
   * @param {number} status The HTTP status, 0 when no usable answer arrived.
   * @param {string} oauthError The `error` field of Google's answer (`invalid_grant`, …), or ''.
   */
  constructor(message, status, oauthError) {
    super(message);
    this.name = 'GoogleTokenError';
    this.status = status || 0;
    this.oauthError = oauthError || '';
  }
}

exports.GoogleTokenError = GoogleTokenError;

/**
 * The OAuth `error` code in the body of a refusal from Google's token endpoint, or ''.
 *
 * @param {string} body What Google answered.
 * @return {string} `invalid_grant`, `invalid_client`, … — '' when the body is not an OAuth error.
 */
function googleOAuthErrorOf(body) {
  try {
    const parsed = JSON.parse(body);
    return parsed && typeof parsed.error === 'string' ? parsed.error : '';
  } catch (err) {
    return '';
  }
}

exports.googleOAuthErrorOf = googleOAuthErrorOf;

/**
 * The OAuth client this deployment speaks for, or null when it is not configured.
 *
 * Read from `process.env` on every call rather than cached, for the reason
 * `backfillAdminUids` gives: a value bound at module load is a value a re-deploy cannot change.
 *
 * @return {?{clientId: string, clientSecret: string}} The configured client, or null.
 */
function googleOAuthConfig() {
  const clientId = process.env.GOOGLE_OAUTH_CLIENT_ID || '';
  const clientSecret = process.env.GOOGLE_OAUTH_CLIENT_SECRET || '';
  if (!clientId || !clientSecret) {
    return null;
  }
  return {clientId, clientSecret};
}

exports.googleOAuthConfig = googleOAuthConfig;

/**
 * Posts a form to Google's token endpoint and returns the parsed response.
 *
 * Takes the same shape as [sendViaSendGrid]: a plain `https.request`, so nothing is added to
 * the dependency graph, and the body is drained on failure so the error says what Google said
 * rather than only its status code.
 *
 * Every failure is a [GoogleTokenError]: a refusal carries Google's status and OAuth error code,
 * and no answer — a network error, a silence longer than [GOOGLE_TOKEN_TIMEOUT_MS], a success
 * that is not JSON — carries status 0.
 *
 * @param {!Object<string, string>} form The form fields to post.
 * @return {!Promise<!Object>} Google's parsed JSON response.
 */
function postToGoogleToken(form) {
  const https = require('https');
  const payload = new URLSearchParams(form).toString();

  return new Promise((resolve, reject) => {
    const request = https.request({
      hostname: GOOGLE_TOKEN_HOST,
      path: GOOGLE_TOKEN_PATH,
      method: 'POST',
      headers: {
        'Content-Type': 'application/x-www-form-urlencoded',
        'Content-Length': Buffer.byteLength(payload),
      },
    }, (response) => {
      const chunks = [];
      response.on('data', (chunk) => chunks.push(chunk));
      response.on('end', () => {
        const body = Buffer.concat(chunks).toString('utf8');
        if (response.statusCode >= 200 && response.statusCode < 300) {
          try {
            resolve(JSON.parse(body));
          } catch (err) {
            // Not echoed: a success body is where tokens travel.
            reject(new GoogleTokenError('Google returned a body that is not JSON', 0, ''));
          }
          return;
        }
        reject(new GoogleTokenError(
            `Google token endpoint said ${response.statusCode}: ${body}`,
            response.statusCode, googleOAuthErrorOf(body)));
      });
    });
    request.setTimeout(GOOGLE_TOKEN_TIMEOUT_MS, () => {
      request.destroy(new GoogleTokenError('Google token endpoint did not answer in time', 0, ''));
    });
    request.on('error', (err) => reject(err instanceof GoogleTokenError ?
      err : new GoogleTokenError(`Could not reach Google: ${err.message}`, 0, '')));
    request.write(payload);
    request.end();
  });
}

/**
 * What the app is told when Google's token endpoint fails, by whether anything but a new
 * connection can help.
 *
 * - **`invalid_grant`** is Google saying this refresh token or code is dead: revoked in the Google
 *   account, unused for six months, already redeemed, or — while the consent screen is in
 *   Testing — seven days old. `failed-precondition` / `reconnect`: the app drops the token and
 *   offers Reconnect. It used to reach the app as a bare `internal`, which no client could tell
 *   from a network blip, so the app went on refreshing a token Google had ended.
 * - **No answer, a 429 or a 5xx**: Google could not be reached or is struggling.
 *   `unavailable` / `google-unavailable`: the app keeps the token and says to try again.
 * - **Any other refusal** names this deployment's client or request (`invalid_client` after a
 *   rotated secret, `unauthorized_client`, …). The token may be fine and the owner has to fix the
 *   configuration, so the app is told `internal` / `google-refused`, which it also reads as "try
 *   again" — a corrected deployment then finds every connection still in place.
 *
 * Google's own words go to the log, never to the app.
 *
 * @param {*} err What the post rejected with.
 * @return {!functions.https.HttpsError} The error the callable throws.
 */
function googleTokenFailure(err) {
  const status = err && Number.isInteger(err.status) ? err.status : 0;
  const oauthError = err && typeof err.oauthError === 'string' ? err.oauthError : '';
  console.warn(`Google token endpoint failed (status ${status}, error ${oauthError || 'none'}):`,
      err && err.message);
  if (oauthError === 'invalid_grant') {
    return new functions.https.HttpsError(
        'failed-precondition',
        'Google no longer accepts this connection; connect Google Calendar again',
        {reason: 'reconnect', cause: 'invalid_grant'});
  }
  if (status === 0 || status === 429 || status >= 500) {
    return new functions.https.HttpsError(
        'unavailable', 'Google could not be reached; try again', {reason: 'google-unavailable'});
  }
  return new functions.https.HttpsError(
      'internal', 'Google refused the request',
      {reason: 'google-refused', cause: oauthError || String(status)});
}

/**
 * Posts [form] through [post], turning a failure into the error the app can act on.
 *
 * @param {function(!Object<string, string>): !Promise<!Object>} post Posts to Google.
 * @param {!Object<string, string>} form The form fields to post.
 * @return {!Promise<!Object>} Google's parsed JSON response.
 */
async function requestGoogleTokens(post, form) {
  try {
    return await post(form);
  } catch (err) {
    throw googleTokenFailure(err);
  }
}

/**
 * The refresh-token fingerprints a `google_oauth/{uid}` document accepts, newest first.
 *
 * Reads both shapes: the `refreshTokenHashes` list, and the single `refreshTokenHash` that a
 * document written before the list carries — an account connected then keeps working without
 * reconnecting, and its fingerprint is the oldest.
 *
 * @param {?Object|undefined} data The stored document, or nothing when there is none.
 * @return {!Array<string>} Fingerprints, newest first, each once.
 */
function recordedFingerprints(data) {
  const stored = data || {};
  const listed = Array.isArray(stored.refreshTokenHashes) ? stored.refreshTokenHashes : [];
  return [...new Set([...listed, stored.refreshTokenHash])]
      .filter((hash) => typeof hash === 'string' && hash);
}

/**
 * A stable fingerprint of a refresh token, for binding it to the uid it was issued for.
 *
 * A SHA-256 hash, never the token: this document exists so a *stolen* token cannot be used, and
 * storing the token itself would make the store worth stealing.
 *
 * @param {string} refreshToken The token to fingerprint.
 * @return {string} Hex digest.
 */
function refreshTokenFingerprint(refreshToken) {
  return require('crypto').createHash('sha256').update(refreshToken).digest('hex');
}

exports.refreshTokenFingerprint = refreshTokenFingerprint;

/**
 * Exchanges an authorization code for tokens, and records whose refresh token it is.
 *
 * **Why the fingerprint.** Moving the secret here closes one hole and would open another if the
 * refresh grant below simply refreshed whatever it was handed: the function would become an
 * oracle turning any stolen refresh token into an access token, which is precisely the
 * capability the secret's removal takes away from an attacker. So the exchange records a hash
 * of the refresh token against the caller's uid, and the refresh grant refuses a token that is
 * not one this account was issued.
 *
 * **A list, not one fingerprint.** The document used to hold a single `refreshTokenHash`, so
 * every exchange replaced the one before: connecting Calendar on a second phone, reinstalling,
 * or switching Google accounts silently refused the other phone's token on its next refresh,
 * about an hour later. It now keeps the [GOOGLE_REFRESH_TOKENS_KEPT] newest, under
 * `refreshTokenHashes`, newest first — and the newest alone under `refreshTokenHash` too, the
 * field the functions deployed before the list read, so a rollback still accepts the device that
 * connected last. One transaction, so two phones connecting at once cannot lose each other.
 *
 * The auth code itself needs no such check: Google issues it for this project's client and to
 * whoever completed the consent screen, so a caller can only ever redeem their own.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {!{clientId: string, clientSecret: string}} config The OAuth client.
 * @param {function(!Object<string, string>): !Promise<!Object>} post Posts to Google.
 * @param {string} uid The signed-in caller.
 * @param {string} authCode The authorization code to redeem.
 * @return {!Promise<{accessToken: string, refreshToken: string, expiresInSeconds: number}>}
 *   The tokens, for the client to store as it always has.
 */
async function exchangeGoogleAuthCodeImpl(db, config, post, uid, authCode) {
  // `redirect_uri` is **omitted**, not sent empty. The client-side exchange this replaced went
  // through `GoogleAuthorizationCodeTokenRequest`, which drops an empty redirect URI from the
  // body rather than posting `redirect_uri=`; sending the empty parameter explicitly made Google
  // answer `unauthorized_client` for a code that the identical request without the field
  // redeems. A code obtained through the native Android sign-in flow has no redirect URI to
  // match, so there is nothing to send.
  const response = await requestGoogleTokens(post, {
    code: authCode,
    client_id: config.clientId,
    client_secret: config.clientSecret,
    grant_type: 'authorization_code',
  });

  const accessToken = response.access_token || '';
  const refreshToken = response.refresh_token || '';
  if (!accessToken) {
    throw new functions.https.HttpsError(
        'internal', 'Google returned no access token', {reason: 'no-access-token'});
  }

  if (refreshToken) {
    const ref = db.collection(GOOGLE_OAUTH_COLLECTION).doc(uid);
    const fingerprint = refreshTokenFingerprint(refreshToken);
    await db.runTransaction(async (tx) => {
      const snap = await tx.get(ref);
      const earlier = recordedFingerprints(snap.exists ? snap.data() : null)
          .filter((hash) => hash !== fingerprint);
      tx.set(ref, {
        refreshTokenHashes: [fingerprint, ...earlier].slice(0, GOOGLE_REFRESH_TOKENS_KEPT),
        refreshTokenHash: fingerprint,
        updatedAtMillis: Date.now(),
      });
    });
  }

  return {
    accessToken,
    refreshToken,
    expiresInSeconds: Number(response.expires_in) || 0,
  };
}

exports.exchangeGoogleAuthCodeImpl = exchangeGoogleAuthCodeImpl;

/**
 * Refreshes an access token, but only for a refresh token this account was issued — any of the
 * [GOOGLE_REFRESH_TOKENS_KEPT] newest, so each device it connected keeps working.
 *
 * A token with no recorded fingerprint is refused rather than trusted on first use: trusting it
 * would let whoever presents a stolen token first bind it to themselves. The cost is one
 * re-consent for anybody whose Calendar was connected before this shipped, or whose token fell
 * off the list. The refusal says `reconnect`, which the app turns into its Reconnect button.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {!{clientId: string, clientSecret: string}} config The OAuth client.
 * @param {function(!Object<string, string>): !Promise<!Object>} post Posts to Google.
 * @param {string} uid The signed-in caller.
 * @param {string} refreshToken The token to refresh with.
 * @return {!Promise<{accessToken: string, expiresInSeconds: number}>} A fresh access token.
 */
async function refreshGoogleAccessTokenImpl(db, config, post, uid, refreshToken) {
  const snap = await db.collection(GOOGLE_OAUTH_COLLECTION).doc(uid).get();
  const recorded = recordedFingerprints(snap.exists ? snap.data() : null);
  if (!recorded.includes(refreshTokenFingerprint(refreshToken))) {
    throw new functions.https.HttpsError(
        'permission-denied',
        'This refresh token was not issued to this account',
        {reason: 'reconnect', cause: 'unknown-refresh-token'});
  }

  const response = await requestGoogleTokens(post, {
    refresh_token: refreshToken,
    client_id: config.clientId,
    client_secret: config.clientSecret,
    grant_type: 'refresh_token',
  });

  const accessToken = response.access_token || '';
  if (!accessToken) {
    throw new functions.https.HttpsError(
        'internal', 'Google returned no access token', {reason: 'no-access-token'});
  }

  return {accessToken, expiresInSeconds: Number(response.expires_in) || 0};
}

exports.refreshGoogleAccessTokenImpl = refreshGoogleAccessTokenImpl;

/**
 * Rejects the call when the deployment has no OAuth client configured.
 *
 * Visibly unconfigured rather than quietly broken, the same posture
 * `sendEmailInvitation` takes for its mail provider.
 *
 * @return {!{clientId: string, clientSecret: string}} The configured client.
 */
function requireGoogleOAuthConfig() {
  const config = googleOAuthConfig();
  if (!config) {
    throw new functions.https.HttpsError(
        'failed-precondition',
        'Google OAuth is not configured for this deployment',
        {reason: 'oauth-not-configured'});
  }
  return config;
}

/** Redeems an authorization code. See [exchangeGoogleAuthCodeImpl]. */
exports.exchangeGoogleAuthCode = regional.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError('unauthenticated', 'Sign in first');
  }
  const authCode = data && data.authCode ? String(data.authCode) : '';
  if (!authCode) {
    throw new functions.https.HttpsError('invalid-argument', 'authCode is required');
  }
  return exchangeGoogleAuthCodeImpl(
      admin.firestore(), requireGoogleOAuthConfig(), postToGoogleToken,
      context.auth.uid, authCode);
});

/** Refreshes an access token. See [refreshGoogleAccessTokenImpl]. */
exports.refreshGoogleAccessToken = regional.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError('unauthenticated', 'Sign in first');
  }
  const refreshToken = data && data.refreshToken ? String(data.refreshToken) : '';
  if (!refreshToken) {
    throw new functions.https.HttpsError('invalid-argument', 'refreshToken is required');
  }
  return refreshGoogleAccessTokenImpl(
      admin.firestore(), requireGoogleOAuthConfig(), postToGoogleToken,
      context.auth.uid, refreshToken);
});

// ── Sign in with Apple (MON-24 phase 4, part A) ────────────────────────────────────────────
//
// Apple requires its token to be revoked when an account is deleted (guideline 5.1.1(v)), so the
// server keeps the refresh token Apple issues and revokes it. Four things hold it up:
//
// - **The key and every token stay here.** The client secret is signed with the `.p8` key in
//   `functions/.env` (`apple-auth.js`); the refresh token lives in `apple_tokens/{uid}`
//   (`{refreshToken, clientId, storedAtMillis}`), closed to every client (`firestore.rules`). The
//   callables answer `{stored: true}` and `{unlinked: true}`, never a token.
// - **Only the iPhone stores one.** Its sheet hands the app an authorization code the callable
//   redeems. Firebase's web flow on Android hands the app none, so an Apple method added there
//   stores nothing and has nothing to revoke (spec §3.8 call 1).
// - **The last way in is never removed.** `unlinkApple` refuses when Apple is the account's only
//   provider, before it touches anything.
// - **A revoke that fails never blocks an erasure.** Account deletion logs it with the uid and
//   deletes the document anyway; `unlinkApple`, which the parent can simply try again, changes
//   nothing instead.
//
// Every log line names the uid and an outcome, never a token, a code or the key.

/**
 * The deployment's Apple configuration from `functions/.env`, or null when any value is missing.
 *
 * @return {?Object} See [appleAuth.appleConfig].
 */
function appleConfigFromEnv() {
  return appleAuth.appleConfig(process.env);
}

/**
 * The HttpsError for a deployment with no Apple configuration.
 *
 * @return {!functions.https.HttpsError} `failed-precondition` / `apple-not-configured`.
 */
function appleNotConfigured() {
  return new functions.https.HttpsError(
      'failed-precondition',
      'Sign in with Apple is not configured for this deployment',
      {reason: 'apple-not-configured'});
}

/**
 * What the app is told when Apple's endpoint fails: `unavailable` when Apple could not be reached
 * or is struggling (try again), `failed-precondition` / `apple-refused` otherwise. Apple's error
 * code goes to the log with the uid; its body never does. A failure before any request (a key
 * that cannot sign) is `failed-precondition` / `apple-not-configured`.
 *
 * @param {string} uid The caller, for the log.
 * @param {string} step `exchange` or `revoke`, for the log.
 * @param {*} err What the request rejected with.
 * @return {!functions.https.HttpsError} The error the callable throws.
 */
function appleFailure(uid, step, err) {
  if (!(err instanceof appleAuth.AppleTokenError)) {
    // The request was never made: signing the client secret failed, so the key in
    // `functions/.env` is malformed. Not Apple's outage, and nothing of the key is logged.
    console.error(`Apple ${step} for ${uid}: apple key unusable`);
    return appleNotConfigured();
  }
  const status = err && Number.isInteger(err.status) ? err.status : 0;
  const appleError = err && typeof err.appleError === 'string' ? err.appleError : '';
  console.warn(`Apple ${step} failed for ${uid} (status ${status}, error ${appleError || 'none'})`);
  if (status === 0 || status === 429 || status >= 500) {
    return new functions.https.HttpsError(
        'unavailable', 'Apple could not be reached; try again', {reason: 'apple-unavailable'});
  }
  return new functions.https.HttpsError(
      'failed-precondition', 'Apple refused the request',
      {reason: 'apple-refused', cause: appleError || String(status)});
}

/**
 * The `uid` Firebase Auth records for the caller's linked Apple ID, or '' when none is linked.
 *
 * @param {!Object} auth The Admin SDK's `auth()`, or a fake with `getUser`.
 * @param {string} uid The signed-in caller.
 * @return {!Promise<string>} Apple's `sub` for this account, or ''.
 */
async function linkedAppleSubject(auth, uid) {
  const user = await auth.getUser(uid);
  const apple = (user.providerData || [])
      .find((info) => info && info.providerId === appleAuth.APPLE_PROVIDER_ID);
  return apple && typeof apple.uid === 'string' ? apple.uid : '';
}

/**
 * The HttpsError for a code that is not the caller's own Apple ID.
 *
 * @return {!functions.https.HttpsError} `failed-precondition` / `apple-account-mismatch`.
 */
function appleAccountMismatch() {
  return new functions.https.HttpsError(
      'failed-precondition', 'This Apple ID is not the one linked to this account',
      {reason: 'apple-account-mismatch'});
}

/**
 * Redeems Apple's authorization code and keeps the refresh token in `apple_tokens/{uid}`.
 *
 * **Only the caller's own Apple ID.** The code is a bearer credential, so a caller could send one
 * issued to somebody else's Apple ID and have the server keep — and later revoke — that person's
 * grant. The exchange therefore requires the `sub` of the identity token Apple returns with the
 * tokens to equal the `apple.com` provider's `uid` Firebase Auth holds for the caller, and refuses
 * a caller with no Apple ID linked before asking Apple anything. A mismatch stores nothing and
 * revokes nothing: the grant is somebody else's. Decoding the identity token without checking its
 * signature is sound here because it came from Apple's token endpoint over TLS, in answer to this
 * server's own request ([appleAuth.subjectOf]).
 *
 * A later exchange replaces the document: Apple issues a new refresh token for each authorization,
 * and revoking any one of them ends the app's authorization as a whole, so the newest is enough.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {!Object} auth The Admin SDK's `auth()`, or a fake with `getUser`.
 * @param {?Object} config The Apple configuration, or null when the deployment has none.
 * @param {function(string, !Object): !Promise<!Object>} fetchFn `fetch`, or a fake.
 * @param {string} uid The signed-in caller.
 * @param {string} code Apple's authorization code.
 * @param {string} clientId The bundle id or the Services ID the code was issued to.
 * @param {number=} nowMillis The current time; `Date.now()` when omitted.
 * @return {!Promise<{stored: boolean}>} `{stored: true}`.
 */
async function exchangeAppleAuthCodeImpl(
    db, auth, config, fetchFn, uid, code, clientId, nowMillis) {
  if (!config) throw appleNotConfigured();
  if (!appleAuth.isKnownClientId(config, clientId)) {
    throw new functions.https.HttpsError(
        'invalid-argument', 'clientId is not this app\'s', {reason: 'unknown-client-id'});
  }
  const linkedSubject = await linkedAppleSubject(auth, uid);
  if (!linkedSubject) {
    console.warn(`Apple exchange for ${uid}: no Apple ID linked`);
    throw appleAccountMismatch();
  }
  const now = typeof nowMillis === 'number' ? nowMillis : Date.now();

  let refreshToken;
  let idToken;
  try {
    ({refreshToken, idToken} = await appleAuth.exchangeCode(
        config, clientId, code, {fetch: fetchFn, nowSeconds: now / 1000}));
  } catch (err) {
    throw appleFailure(uid, 'exchange', err);
  }
  if (appleAuth.subjectOf(idToken) !== linkedSubject) {
    console.warn(`Apple exchange for ${uid}: the code is for another Apple ID`);
    throw appleAccountMismatch();
  }
  if (!refreshToken) {
    console.warn(`Apple exchange for ${uid}: no refresh token`);
    throw new functions.https.HttpsError(
        'internal', 'Apple returned no refresh token', {reason: 'no-refresh-token'});
  }

  await db.collection(appleAuth.APPLE_TOKENS_COLLECTION).doc(uid)
      .set({refreshToken, clientId, storedAtMillis: now});
  console.log(`Apple token stored for ${uid}`);
  return {stored: true};
}

exports.exchangeAppleAuthCodeImpl = exchangeAppleAuthCodeImpl;

/**
 * Unlinks Apple from the caller's account: revokes the kept token, deletes `apple_tokens/{uid}`,
 * then removes the `apple.com` provider from the Firebase user.
 *
 * Refused with `failed-precondition` / `last-method` when Apple is the account's only provider,
 * before anything changes. When a kept token cannot be revoked (Apple unreachable or refusing, or
 * no usable Apple configuration), nothing changes either and the parent tries again: unlinking
 * with the token still alive would leave an authorization the app no longer knows of. Apple's
 * 400 `invalid_grant` is the exception: the token is already dead, so the unlink goes on.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {!Object} auth The Admin SDK's `auth()`, or a fake: `getUser` and `updateUser`.
 * @param {?Object} config The Apple configuration, or null when the deployment has none.
 * @param {function(string, !Object): !Promise<!Object>} fetchFn `fetch`, or a fake.
 * @param {string} uid The signed-in caller.
 * @param {number=} nowMillis The current time; `Date.now()` when omitted.
 * @return {!Promise<{unlinked: boolean}>} `{unlinked: true}`.
 */
async function unlinkAppleImpl(db, auth, config, fetchFn, uid, nowMillis) {
  const user = await auth.getUser(uid);
  const providers = (user.providerData || []).map((info) => info && info.providerId);
  if (providers.length > 0 && providers.every((id) => id === appleAuth.APPLE_PROVIDER_ID)) {
    throw new functions.https.HttpsError(
        'failed-precondition', 'Apple is this account\'s only sign-in method',
        {reason: 'last-method'});
  }

  const ref = db.collection(appleAuth.APPLE_TOKENS_COLLECTION).doc(uid);
  const snap = await ref.get();
  const stored = snap.exists ? (snap.data() || {}) : null;
  let tokenOutcome = stored ? 'revoked' : 'none kept';
  if (stored && stored.refreshToken) {
    if (!config) throw appleNotConfigured();
    const now = typeof nowMillis === 'number' ? nowMillis : Date.now();
    try {
      await appleAuth.revoke(config, stored.clientId || config.bundleId, stored.refreshToken,
          {fetch: fetchFn, nowSeconds: now / 1000});
    } catch (err) {
      // Apple saying the token is no longer valid means there is nothing left to revoke.
      if (!isDeadToken(err)) throw appleFailure(uid, 'revoke', err);
      tokenOutcome = 'already revoked';
    }
  }
  if (snap.exists) await ref.delete();

  if (providers.includes(appleAuth.APPLE_PROVIDER_ID)) {
    await auth.updateUser(uid, {providersToUnlink: [appleAuth.APPLE_PROVIDER_ID]});
  }
  console.log(`Apple unlinked for ${uid} (token ${tokenOutcome})`);
  return {unlinked: true};
}

exports.unlinkAppleImpl = unlinkAppleImpl;

/**
 * Whether a revoke failed because Apple no longer knows the token (400 `invalid_grant`): it was
 * already revoked in the Apple ID's settings, or has expired, so the revocation has nothing left
 * to do. Every other failure is a real one.
 *
 * @param {*} err What the revoke rejected with.
 * @return {boolean} True for a dead token.
 */
function isDeadToken(err) {
  return err instanceof appleAuth.AppleTokenError &&
    err.status === 400 && err.appleError === 'invalid_grant';
}

/**
 * Account deletion's Apple step: revokes the kept token when it can, and deletes
 * `apple_tokens/{uid}` whatever happened, so a failed revoke never blocks the erasure.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} uid The account being erased.
 * @param {?{config: ?Object, fetch: ?function(string, !Object): !Promise<!Object>}} apple The
 *     configuration and `fetch` to revoke with.
 * @param {number} now The instant of the deletion.
 * @return {!Promise<number>} 1 when a document was deleted, else 0.
 */
async function eraseAppleToken(db, uid, apple, now) {
  const ref = db.collection(appleAuth.APPLE_TOKENS_COLLECTION).doc(uid);
  const snap = await ref.get();
  if (!snap.exists) return 0;

  const stored = snap.data() || {};
  let outcome = 'revoked';
  if (!stored.refreshToken) {
    outcome = 'no-token';
  } else if (!apple || !apple.config || !apple.fetch) {
    outcome = 'not-configured';
  } else {
    try {
      await appleAuth.revoke(apple.config, stored.clientId || apple.config.bundleId,
          stored.refreshToken, {fetch: apple.fetch, nowSeconds: now / 1000});
    } catch (err) {
      const status = err && Number.isInteger(err.status) ? err.status : 0;
      outcome = err instanceof appleAuth.AppleTokenError ?
        `revoke-failed (status ${status})` : 'revoke-failed (apple key unusable)';
    }
  }
  await ref.delete();
  const log = outcome === 'revoked' ? console.log : console.error;
  log(`Apple token at account deletion for ${uid}: ${outcome}`);
  return 1;
}

/** The longest authorization code the callable accepts; Apple's are far shorter. */
const APPLE_CODE_MAX_LENGTH = 1024;

/** Keeps Apple's refresh token after a sign-in on the iPhone. See [exchangeAppleAuthCodeImpl]. */
exports.exchangeAppleAuthCode = regional.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError('unauthenticated', 'Sign in first');
  }
  const code = data && typeof data.code === 'string' ? data.code : '';
  const clientId = data && typeof data.clientId === 'string' ? data.clientId : '';
  if (!code || code.length > APPLE_CODE_MAX_LENGTH || !clientId) {
    throw new functions.https.HttpsError(
        'invalid-argument', 'code (1-1024 characters) and clientId are required');
  }
  return exchangeAppleAuthCodeImpl(admin.firestore(), admin.auth(), appleConfigFromEnv(), fetch,
      context.auth.uid, code, clientId);
});

/** Unlinks Apple from the caller's account. See [unlinkAppleImpl]. */
exports.unlinkApple = regional.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError('unauthenticated', 'Sign in first');
  }
  return unlinkAppleImpl(
      admin.firestore(), admin.auth(), appleConfigFromEnv(), fetch, context.auth.uid);
});

// ── Calendar feed (MON-17) ─────────────────────────────────────────────────────────────────
//
// A read-only iCalendar subscription for a parent whose phone cannot run the app — an iPhone,
// today. The token in the URL is the whole authorisation, so four things hold it up:
//
// - **Only a hash is stored.** `calendar_feeds/{sha256(token)}`; the token is returned once, to
//   the parent who asked, and never written anywhere. No client may read or write the collection
//   (`firestore.rules`), so the callables below are its only door.
// - **A link names one family and one owner**, and is served only while that family is live —
//   both profiles present and naming each other. An unpair, or either account's deletion, ends it.
// - **What is served is what the owner could read in the app, minus what must never leave it**:
//   custody days and contact windows, and the family's shared events — never a private event
//   (item 3), never a tombstone (item 14), never another family's record (M-6). No chat, no
//   expenses, no children's records.
// - **Parents are named, never "Mom"/"Dad"**: the slots are resolved to the names on the two
//   `users/{uid}` documents.
//
// The pure half — the custody port and the RFC 5545 text — is `calendar-feed.js`.

const calendarFeed = require('./calendar-feed');

/**
 * Where feed URLs point: `CALENDAR_FEED_BASE_URL` when a deployment sets one (a Hosting rewrite
 * or a custom domain), otherwise the function's own default URL.
 *
 * @return {string} The base URL, without a trailing slash.
 */
function calendarFeedBaseUrl() {
  const configured = process.env.CALENDAR_FEED_BASE_URL || '';
  if (configured) return configured.replace(/\/+$/, '');
  let projectId = process.env.GCLOUD_PROJECT || '';
  if (!projectId && process.env.FIREBASE_CONFIG) {
    try {
      projectId = JSON.parse(process.env.FIREBASE_CONFIG).projectId || '';
    } catch (err) {
      projectId = '';
    }
  }
  return `https://${FUNCTIONS_REGION}-${projectId}.cloudfunctions.net/calendarFeed`;
}

exports.calendarFeedBaseUrl = calendarFeedBaseUrl;

/**
 * The family's two members and their profiles, when [uid] is live in [familyId] — both profiles
 * exist and name each other — or null.
 *
 * An id is a claim about a relationship, not proof it still exists (see [partnerFromFamilyId]),
 * so both sides are read: a one-sided `partnerIds` is what an interrupted unpair leaves.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {*} familyId The family the caller named.
 * @param {string} uid The parent.
 * @return {Promise<?{members: !Array<string>, profiles: !Object<string, !Object>}>} The family.
 */
async function liveFamily(db, familyId, uid) {
  const partner = partnerFromFamilyId(familyId, uid);
  if (!partner) return null;
  const [mine, theirs] = await Promise.all([
    db.collection('users').doc(uid).get(),
    db.collection('users').doc(partner).get(),
  ]);
  if (!mine.exists || !theirs.exists) return null;
  const myData = mine.data() || {};
  const theirData = theirs.data() || {};
  if (!partnersOf(myData).includes(partner) || !partnersOf(theirData).includes(uid)) return null;
  return {members: [uid, partner], profiles: {[uid]: myData, [partner]: theirData}};
}

exports.liveFamily = liveFamily;

/**
 * Whether a feed has gone unused for [calendarFeed.FEED_IDLE_EXPIRY_DAYS].
 *
 * @param {!Object} feed The stored record.
 * @param {number} nowMillis Now.
 * @return {boolean} True when it must no longer be served.
 */
function calendarFeedExpired(feed, nowMillis) {
  const last = Number(feed.lastUsedAtMillis || feed.createdAtMillis || 0);
  return nowMillis - last > calendarFeed.FEED_IDLE_EXPIRY_DAYS * calendarFeed.DAY_MS;
}

exports.calendarFeedExpired = calendarFeedExpired;

/**
 * Slot → display name for the two parents, or null when they cannot be told apart.
 *
 * The slot comes from `families/{id}.slots` (M-3), falling back to each profile's `role` the way
 * the client's `ParentsSource` does; a pair still sharing one slot gets no custody layer, because
 * naming either parent for a day would be a guess. A blank name reads as the neutral "Parent" in
 * the feed's language — never "Mom" or "Dad".
 *
 * @param {?Object} family The family document's data.
 * @param {!{members: !Array<string>, profiles: !Object<string, !Object>}} live From [liveFamily].
 * @param {string} locale The feed's language.
 * @return {?Object<string, string>} `{mom: name, dad: name}`, or null.
 */
function calendarFeedNames(family, live, locale) {
  const slots = family && family.slots && typeof family.slots === 'object' ? family.slots : {};
  const slotOf = (uid) => (slots[uid] === 'mom' || slots[uid] === 'dad' ?
    slots[uid] : normalizedSlot(live.profiles[uid].role));
  const nameOf = (uid) => {
    const stored = live.profiles[uid].name;
    return (typeof stored === 'string' && stored.trim()) || calendarFeed.label(locale, 'parent');
  };
  const [a, b] = live.members;
  if (slotOf(a) === slotOf(b)) return null;
  return {[slotOf(a)]: nameOf(a), [slotOf(b)]: nameOf(b)};
}

exports.calendarFeedNames = calendarFeedNames;

/**
 * Body of `createCalendarFeed`: mints a link to [familyId]'s calendar for the caller.
 *
 * The token is returned **once**, inside the URL, and only its hash is stored. `feedId` is a
 * separate random id the client lists and revokes by, so nothing the app keeps can fetch a feed.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} callerUid The signed-in parent.
 * @param {*} familyId The family the link is for; the caller must be live in it.
 * @param {*} locale The app language, for the few words the feed writes itself.
 * @param {number} nowMillis Now.
 * @param {string=} token Injected by tests; minted otherwise.
 * @return {Promise<{feedId: string, familyId: string, url: string, webcalUrl: string,
 *   createdAtMillis: number}>} The new link.
 */
async function createCalendarFeedImpl(db, callerUid, familyId, locale, nowMillis, token) {
  const live = await liveFamily(db, familyId, callerUid);
  if (!live) {
    throw new functions.https.HttpsError(
        'permission-denied', 'Not a parent in this family', {reason: 'not-in-family'});
  }
  await assertFamilyEntitledImpl(db, familyId, nowMillis);
  const owned = await db.collection(calendarFeed.FEED_COLLECTION)
      .where('ownerUid', '==', callerUid).get();
  const liveCount = owned.docs.filter((doc) => !calendarFeedExpired(doc.data(), nowMillis)).length;
  if (liveCount >= calendarFeed.MAX_FEEDS_PER_OWNER) {
    throw new functions.https.HttpsError(
        'resource-exhausted', 'Too many calendar links', {reason: 'too-many-feeds'});
  }

  const secret = token || calendarFeed.newFeedToken();
  const feedId = require('crypto').randomBytes(12).toString('hex');
  await db.collection(calendarFeed.FEED_COLLECTION).doc(calendarFeed.feedTokenHash(secret)).set({
    feedId,
    familyId,
    familyMembers: live.members.slice().sort(),
    ownerUid: callerUid,
    locale: calendarFeed.feedLocale(locale),
    createdAtMillis: nowMillis,
    lastUsedAtMillis: nowMillis,
  });

  const url = `${calendarFeedBaseUrl()}/${secret}.ics`;
  return {feedId, familyId, url, webcalUrl: url.replace(/^https?:/, 'webcal:'), createdAtMillis: nowMillis};
}

exports.createCalendarFeedImpl = createCalendarFeedImpl;

/**
 * Body of `listCalendarFeeds`: the caller's links, newest first, **without their tokens** —
 * there are none to return, only hashes. An idle-expired link is deleted on the way.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} callerUid The signed-in parent.
 * @param {number} nowMillis Now.
 * @return {Promise<{feeds: !Array<{feedId: string, familyId: string, createdAtMillis: number,
 *   lastUsedAtMillis: number}>}>} The links.
 */
async function listCalendarFeedsImpl(db, callerUid, nowMillis) {
  const snap = await db.collection(calendarFeed.FEED_COLLECTION)
      .where('ownerUid', '==', callerUid).get();
  const feeds = [];
  for (const doc of snap.docs) {
    const data = doc.data() || {};
    if (calendarFeedExpired(data, nowMillis)) {
      await doc.ref.delete();
      continue;
    }
    feeds.push({
      feedId: String(data.feedId || ''),
      familyId: String(data.familyId || ''),
      createdAtMillis: Number(data.createdAtMillis || 0),
      lastUsedAtMillis: Number(data.lastUsedAtMillis || 0),
    });
  }
  feeds.sort((a, b) => b.createdAtMillis - a.createdAtMillis);
  return {feeds};
}

exports.listCalendarFeedsImpl = listCalendarFeedsImpl;

/**
 * Body of `revokeCalendarFeed`: deletes the caller's link [feedId]. Idempotent — revoking a link
 * that is already gone is not an error, since the outcome the parent asked for holds.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {string} callerUid The signed-in parent; only their own links match.
 * @param {*} feedId The link to revoke.
 * @return {Promise<{revoked: number}>} How many records went.
 */
async function revokeCalendarFeedImpl(db, callerUid, feedId) {
  if (typeof feedId !== 'string' || !feedId) {
    throw new functions.https.HttpsError('invalid-argument', 'feedId is required');
  }
  const snap = await db.collection(calendarFeed.FEED_COLLECTION)
      .where('ownerUid', '==', callerUid)
      .where('feedId', '==', feedId)
      .get();
  for (const doc of snap.docs) {
    await doc.ref.delete();
  }
  return {revoked: snap.docs.length};
}

exports.revokeCalendarFeedImpl = revokeCalendarFeedImpl;

/**
 * Serves one feed request: `{status, body}` for the HTTPS handler to send.
 *
 * Order matters. The rate limit comes before any read, so a hammering client costs no Firestore.
 * The record and the family's liveness (the two profiles) are read on **every** request, so a
 * revoked link or an ended family stops at once; only the render — the family, custody and
 * events reads — is cached, per token, for [calendarFeed.CACHE_TTL_MS]. Every way a token can
 * fail to name a live feed — unknown, revoked, idle-expired, family ended — answers the same
 * 404, and an ended one is deleted.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {?string} token The token from the path, or null when the path was not a feed URL.
 * @param {number} nowMillis Now.
 * @param {!Object} cache A [calendarFeed.ttlCache].
 * @param {!Object} limiter A [calendarFeed.rateLimiter].
 * @return {Promise<{status: number, body: string}>} The response.
 */
async function serveCalendarFeedImpl(db, token, nowMillis, cache, limiter) {
  const notFound = {status: 404, body: 'Not found\n'};
  if (!token) return notFound;
  const hash = calendarFeed.feedTokenHash(token);
  if (!limiter.allow(hash, nowMillis)) return {status: 429, body: 'Too many requests\n'};

  const ref = db.collection(calendarFeed.FEED_COLLECTION).doc(hash);
  const snap = await ref.get();
  if (!snap.exists) {
    cache.delete(hash);
    return notFound;
  }
  const feed = snap.data() || {};
  if (calendarFeedExpired(feed, nowMillis)) {
    await ref.delete();
    cache.delete(hash);
    return notFound;
  }
  if (nowMillis - Number(feed.lastUsedAtMillis || 0) >= calendarFeed.LAST_USED_WRITE_INTERVAL_MS) {
    await ref.update({lastUsedAtMillis: nowMillis});
  }

  // Liveness before the cache, never after: a render cached a minute before an unpair or an
  // account deletion must not keep serving the ended family for the rest of its TTL. Two profile
  // reads a request, behind the rate limit.
  const live = await liveFamily(db, feed.familyId, feed.ownerUid);
  if (!live) {
    await ref.delete();
    cache.delete(hash);
    return notFound;
  }

  const cached = cache.get(hash, nowMillis);
  if (cached !== undefined) return {status: 200, body: cached};
  const [family, custody, events] = await Promise.all([
    db.collection('families').doc(feed.familyId).get(),
    db.collection('custody_models').doc(feed.familyId).get(),
    db.collection('events').where('familyId', '==', feed.familyId).get(),
  ]);
  const body = calendarFeed.buildFeed({
    familyId: feed.familyId,
    members: live.members,
    ownerUid: feed.ownerUid,
    locale: feed.locale,
    nowMillis,
    custody: custody.exists ? calendarFeed.parseCustodyModel(custody.data()) : null,
    names: calendarFeedNames(family.exists ? family.data() : null, live, feed.locale),
    events: events.docs.map((doc) => doc.data() || {}),
  });
  cache.set(hash, body, nowMillis);
  return {status: 200, body};
}

exports.serveCalendarFeedImpl = serveCalendarFeedImpl;

/**
 * Body of the daily sweep: deletes every link unused for [calendarFeed.FEED_IDLE_EXPIRY_DAYS].
 * Housekeeping, not enforcement — a request already refuses an idle link.
 *
 * @param {FirebaseFirestore.Firestore} db Firestore instance.
 * @param {number} nowMillis Now.
 * @return {Promise<number>} How many went.
 */
async function sweepIdleCalendarFeedsImpl(db, nowMillis) {
  const cutoff = nowMillis - calendarFeed.FEED_IDLE_EXPIRY_DAYS * calendarFeed.DAY_MS;
  return deleteQueryInBatches(
      db, db.collection(calendarFeed.FEED_COLLECTION).where('lastUsedAtMillis', '<', cutoff));
}

exports.sweepIdleCalendarFeedsImpl = sweepIdleCalendarFeedsImpl;

/** The instance cap [exports.calendarFeed] is deployed with. */
const CALENDAR_FEED_MAX_INSTANCES = 20;

/** Per-instance render cache and rate limit for [exports.calendarFeed]. */
const calendarFeedCache = calendarFeed.ttlCache(calendarFeed.CACHE_TTL_MS);
const calendarFeedLimiter = calendarFeed.rateLimiter(calendarFeed.RATE_LIMIT, calendarFeed.RATE_WINDOW_MS);

/**
 * `GET /calendarFeed/<token>.ics` — the subscription itself. No sign-in: the token is the
 * authorisation, and it is never logged.
 *
 * Capped in instances, as the verification page's functions are (security audit, October 2026):
 * the feed is unauthenticated and every request costs a read whatever token it carries, so the
 * per-instance limiter bounds the service only while the number of instances is bounded too.
 */
exports.calendarFeed = regional
    .runWith({maxInstances: CALENDAR_FEED_MAX_INSTANCES})
    .https.onRequest(async (req, res) => {
      res.set('X-Content-Type-Options', 'nosniff');
      res.set('Referrer-Policy', 'no-referrer');
      if (req.method !== 'GET' && req.method !== 'HEAD') {
        res.set('Allow', 'GET, HEAD');
        res.set('Cache-Control', 'no-store');
        res.status(405).send('Method not allowed\n');
        return;
      }
      try {
        const result = await serveCalendarFeedImpl(
            admin.firestore(), calendarFeed.tokenFromPath(req.path), Date.now(),
            calendarFeedCache, calendarFeedLimiter);
        if (result.status === 200) {
          res.set('Content-Type', 'text/calendar; charset=utf-8');
          res.set('Content-Disposition', 'inline; filename="coplanly.ics"');
          res.set('Cache-Control', `private, max-age=${Math.round(calendarFeed.CACHE_TTL_MS / 1000)}`);
        } else {
          res.set('Content-Type', 'text/plain; charset=utf-8');
          res.set('Cache-Control', 'no-store');
          if (result.status === 429) {
            res.set('Retry-After', String(Math.round(calendarFeed.RATE_WINDOW_MS / 1000)));
          }
        }
        res.status(result.status).send(req.method === 'HEAD' ? '' : result.body);
      } catch (err) {
        // The message only: an error object can carry the request, and the request carries the token.
        console.error('Calendar feed failed', err && err.message);
        res.set('Content-Type', 'text/plain; charset=utf-8');
        res.set('Cache-Control', 'no-store');
        res.status(500).send('Error\n');
      }
    });

/** Creates a feed link. See [createCalendarFeedImpl]. */
exports.createCalendarFeed = regional.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError('unauthenticated', 'Sign in first');
  }
  const familyId = data && typeof data.familyId === 'string' ? data.familyId : '';
  if (!familyId) {
    throw new functions.https.HttpsError('invalid-argument', 'familyId is required');
  }
  return createCalendarFeedImpl(
      admin.firestore(), context.auth.uid, familyId, data && data.locale, Date.now());
});

/** Lists the caller's feed links. See [listCalendarFeedsImpl]. */
exports.listCalendarFeeds = regional.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError('unauthenticated', 'Sign in first');
  }
  return listCalendarFeedsImpl(admin.firestore(), context.auth.uid, Date.now());
});

/** Revokes one of the caller's feed links. See [revokeCalendarFeedImpl]. */
exports.revokeCalendarFeed = regional.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError('unauthenticated', 'Sign in first');
  }
  return revokeCalendarFeedImpl(admin.firestore(), context.auth.uid, data && data.feedId);
});

/** Deletes idle links daily, after the other sweeps. See [sweepIdleCalendarFeedsImpl]. */
exports.sweepIdleCalendarFeeds = regional.pubsub
    .schedule('30 4 * * *')
    .timeZone('UTC')
    .onRun(async () => {
      const removed = await sweepIdleCalendarFeedsImpl(admin.firestore(), Date.now());
      console.log(`Swept ${removed} idle calendar feeds`);
      return null;
    });

// ---- Verifiable exports (MON-16) --------------------------------------------------------------
//
// The logic lives in `export-receipts.js`; these wrappers only authenticate, rate-limit and
// translate its `ReceiptError` into an `HttpsError` carrying a stable `reason`.

const reserveLimiter = exportReceipts.rateLimiter(
    exportReceipts.RESERVE_RATE_LIMIT, exportReceipts.RATE_WINDOW_MS);
const verifyLimiter = exportReceipts.rateLimiter(
    exportReceipts.VERIFY_RATE_LIMIT, exportReceipts.RATE_WINDOW_MS);

/** The receipts' server clock: the function's own, as a Firestore timestamp. */
const receiptDeps = {now: () => Timestamp.now()};

/**
 * Runs a receipt implementation and turns its refusals into `HttpsError`s.
 *
 * @param {function(): !Promise<*>} run The implementation call.
 * @return {!Promise<*>} Its result.
 */
async function asCallable(run) {
  try {
    return await run();
  } catch (err) {
    if (err instanceof exportReceipts.ReceiptError) {
      throw new functions.https.HttpsError(err.code, err.message, {reason: err.reason});
    }
    throw err;
  }
}

/**
 * Reserves an export's record id once the family may make one: a live family's export is a paid
 * action, an ended family's or a departed thread's is free (it names no live family).
 *
 * @param {!Object} db Firestore.
 * @param {string} uid The caller.
 * @param {*} data The callable's data.
 * @param {!Object} deps The receipts' deps.
 * @return {!Promise<{recordId: string}>} The reservation.
 */
async function reserveExportGatedImpl(db, uid, data, deps) {
  const familyId = data && typeof data.familyId === 'string' ? data.familyId : '';
  if (familyId && familyId.split('__').includes(uid)) {
    await assertFamilyEntitledImpl(db, familyId, Date.now());
  }
  return asCallable(() => exportReceipts.reserveImpl(db, uid, data, deps));
}

exports.reserveExportGatedImpl = reserveExportGatedImpl;

/**
 * Mints the record id an export prints on its face, before the file is rendered. Signed-in
 * parents only. See `export-receipts.js` for why the id comes first.
 */
exports.reserveExportRecordId = regional
    .runWith({maxInstances: exportReceipts.MAX_INSTANCES})
    .https.onCall(async (data, context) => {
      if (!context.auth) {
        throw new functions.https.HttpsError('unauthenticated', 'Sign in first');
      }
      if (!reserveLimiter.allow(context.auth.uid, Date.now())) {
        throw new functions.https.HttpsError('resource-exhausted', 'Too many exports',
            {reason: 'rate-limited'});
      }
      return reserveExportGatedImpl(admin.firestore(), context.auth.uid, data, receiptDeps);
    });

/**
 * Registers the SHA-256 of a rendered export under the id it prints. Create-once; the caller
 * must be the parent who reserved the id.
 */
exports.registerExportReceipt = regional.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.https.HttpsError('unauthenticated', 'Sign in first');
  }
  return asCallable(() => exportReceipts.registerImpl(
      admin.firestore(), context.auth.uid, data, receiptDeps));
});

/**
 * Answers the verification page: was this hash (or this record id) registered, and when.
 * **Callable without signing in** — a lawyer has no account — and therefore rate-limited per
 * address and deployed with an instance cap, and answering with nothing that identifies anybody.
 */
exports.verifyExport = regional
    .runWith({maxInstances: exportReceipts.MAX_INSTANCES})
    .https.onCall(async (data, context) => {
      if (!verifyLimiter.allow(exportReceipts.clientKey(context), Date.now())) {
        throw new functions.https.HttpsError('resource-exhausted', 'Too many lookups; try again later',
            {reason: 'rate-limited'});
      }
      return asCallable(() => exportReceipts.verifyImpl(admin.firestore(), data));
    });

// ---- AI assist (MON-12) --------------------------------------------------------
// The logic lives in `ai-assist.js`; this wrapper only authenticates and translates its refusals
// into an `HttpsError` carrying a stable `reason`. Off unless `AI_ENABLED=true` and the model,
// region and project are configured (see `functions/README.md`): until then every call answers
// `failed-precondition` / `ai-disabled`, reading nothing.

exports.AI_CONSENT_VERSION = aiAssist.AI_CONSENT_VERSION;
exports.aiAssistImpl = aiAssist.aiAssistImpl;

/** The provider, built once per instance on the first call that needs it. */
let aiProvider = null;

/**
 * Drafts a chat reply or a month's summary with Claude on Vertex AI, for a signed-in parent who
 * has consented. Never stores or logs the text. See `ai-assist.js`.
 */
exports.aiAssist = regional
    .runWith({timeoutSeconds: 60, maxInstances: 10})
    .https.onCall(async (data, context) => {
      const config = aiAssist.aiConfig(process.env);
      if (config.enabled && !aiProvider) aiProvider = aiAssist.vertexProvider(config);
      try {
        return await aiAssist.aiAssistImpl(context.auth ? context.auth.uid : null, data, {
          db: admin.firestore(),
          config,
          provider: aiProvider,
          partnersOf,
          assertEntitled: (familyId) => assertFamilyEntitledImpl(admin.firestore(), familyId, Date.now()),
        });
      } catch (err) {
        if (err instanceof aiAssist.AiAssistError) {
          throw new functions.https.HttpsError(err.code, err.message, {reason: err.reason});
        }
        throw err;
      }
    });

const aiAgent = require('./ai-agent');

exports.aiAgentImpl = aiAgent.aiAgentImpl;

/**
 * The CoPlanly assistant: answers a parent's question about their family's calendar from the
 * family's own records, read through narrow read-only tools, and prepares swaps and events for the
 * parent to send themselves. Same consent, quota and logging rules as [exports.aiAssist]; its
 * model is `AI_AGENT_MODEL`, else `AI_MODEL`.
 * See `ai-agent.js`.
 */
/** The assistant's provider, on its own model ([aiAssist.aiConfig]'s `agentModel`), made once. */
let aiAgentProvider = null;

exports.aiAgent = regional
    .runWith({timeoutSeconds: 120, maxInstances: 10})
    .https.onCall(async (data, context) => {
      const config = aiAssist.aiConfig(process.env);
      if (config.enabled && !aiAgentProvider) {
        aiAgentProvider = aiAssist.vertexProvider(Object.assign({}, config, {model: config.agentModel}));
      }
      try {
        return await aiAgent.aiAgentImpl(context.auth ? context.auth.uid : null, data, {
          db: admin.firestore(),
          config,
          provider: aiAgentProvider,
          liveFamily,
          assertEntitled: (familyId) => assertFamilyEntitledImpl(admin.firestore(), familyId, Date.now()),
        });
      } catch (err) {
        if (err instanceof aiAssist.AiAssistError) {
          throw new functions.https.HttpsError(err.code, err.message, {reason: err.reason});
        }
        throw err;
      }
    });

// ---- Request clocks on the server (MON-25) -------------------------------------------------
// The steps live in `request-clock-steps.js` and the arithmetic in `request-clocks.js`; this
// section keeps the schedule (spec §5.1), sweeps it (§5.2) and fills it for the clocks open at
// deploy (§5.6).

const requestClocks = require('./request-clocks');
const requestClockSteps = require('./request-clock-steps');

/** The clocks' collection. */
const REQUEST_CLOCKS = 'request_deadlines';

/**
 * The fields only the server writes on a clock: part B's four (spec §5.1) and the reminders' three
 * (iPhone phase 4 part C, spec §7.3, §11 call 1: the server's own plan, how many reminders it sent,
 * and the latest planned time it acted on).
 */
const REQUEST_CLOCK_SERVER_FIELDS = new Set([
  'serverNextStepAt', 'serverToldDeadlineAt', 'serverToldNoAnswerAt', 'serverSettledAt',
  'serverReminderTimesMillis', 'serverRemindersSent', 'serverLastReminderAt',
]);

/** How many due clocks the sweep reads per page. */
const REQUEST_CLOCK_SWEEP_PAGE = 100;

/**
 * How long one sweep run may keep starting steps: four minutes of the function's five, so a run
 * ends before the next one starts. What it leaves stays due for the next run.
 */
const REQUEST_CLOCK_SWEEP_BUDGET_MILLIS = 4 * 60 * 1000;

/**
 * Whether a write changed nothing but the server's four fields: the sweep's writes and the
 * trigger's own. Values are compared deeply, so a Firestore `Timestamp` read twice is the same.
 *
 * @param {!Object} before the data before the write.
 * @param {!Object} after the data after it.
 * @return {boolean}
 */
function onlyServerFieldsChanged(before, after) {
  const keys = new Set(Object.keys(before).concat(Object.keys(after)));
  for (const key of keys) {
    if (REQUEST_CLOCK_SERVER_FIELDS.has(key)) continue;
    if (!util.isDeepStrictEqual(before[key], after[key])) return false;
  }
  return true;
}

/**
 * Keeps a clock's `serverNextStepAt` (spec §5.1) after a write.
 *
 * - a deleted clock: nothing, `deleted`;
 * - a write of only the server's fields (a step's, or this trigger's own): nothing, `ignored`, so
 *   it never re-arms what a step settled and never fires itself;
 * - a clock the server closed but has not settled (`serverToldNoAnswerAt` without
 *   `serverSettledAt`): nothing, `ownedByStep` — the close kept the field due for its step to try
 *   again, which [requestClocks.nextStepAt] would clear;
 * - otherwise [requestClocks.nextStepAt] of the clock as it stands, written only when it differs
 *   from the stored value (`scheduled`, `cleared` or `unchanged`).
 *
 * It decides from the clock re-read inside a transaction, not from the write's snapshot, so a step
 * that committed between the write and this trigger is never undone.
 *
 * @param {!Object} db Firestore.
 * @param {{clockId: string, before: ?Object, after: ?Object}} write the clock's id and its data
 *   before and after the write (null where it did not exist).
 * @return {!Promise<{action: string}>}
 */
async function onRequestClockWrittenImpl(db, write) {
  if (!write.after) return {action: 'deleted'};
  if (write.before && onlyServerFieldsChanged(write.before, write.after)) return {action: 'ignored'};
  const ref = db.collection(REQUEST_CLOCKS).doc(write.clockId);
  return db.runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    if (!snap.exists) return {action: 'deleted'};
    const doc = snap.data() || {};
    const has = (value) => value !== undefined && value !== null;
    if (has(doc.serverToldNoAnswerAt) && !has(doc.serverSettledAt)) return {action: 'ownedByStep'};
    const next = requestClocks.nextStepAt(doc);
    const stored = has(doc.serverNextStepAt) ? doc.serverNextStepAt : null;
    if (next === stored) return {action: 'unchanged'};
    tx.update(ref, {serverNextStepAt: next === null ? FieldValue.delete() : next});
    return {action: next === null ? 'cleared' : 'scheduled'};
  });
}

exports.onRequestClockWrittenImpl = onRequestClockWrittenImpl;

/**
 * Keeps each request clock's `serverNextStepAt` as phones write the clock. See
 * [onRequestClockWrittenImpl].
 *
 * Never throws: a schedule that could not be written is logged, and the next write of the clock,
 * or the operator backfill, writes it again.
 */
exports.onRequestClockWritten = regional.firestore
    .document(`${REQUEST_CLOCKS}/{id}`)
    .onWrite(async (change, context) => {
      const clockId = context.params.id;
      try {
        await onRequestClockWrittenImpl(admin.firestore(), {
          clockId,
          before: change.before.exists ? change.before.data() : null,
          after: change.after.exists ? change.after.data() : null,
        });
      } catch (err) {
        console.error(`onRequestClockWritten failed for ${clockId}`, err);
      }
      return null;
    });

/**
 * Steps every clock due at [nowMillis] (spec §5.2): `serverNextStepAt <= nowMillis`, oldest first,
 * a page at a time. Each step is its own transaction ([requestClockSteps.stepClock]), so two
 * overlapping runs cannot both act on a clock, and a step that throws is logged and passed over.
 *
 * Pages resume after the last clock read, by the value it was read with, so a clock whose step
 * left it due (a read failed) is not taken again in the same run. Once the time budget is spent no
 * new step starts: what is left stays due for the next run.
 *
 * @param {!Object} db Firestore.
 * @param {number} nowMillis the moment to sweep at.
 * @param {{serverTimestamp: (function(): *|undefined), pageSize: (number|undefined),
 *   budgetMillis: (number|undefined), elapsedMillis: (function(): number|undefined)}=} deps
 *   the steps' timestamp sentinel, the page size, the time budget and the clock it is measured
 *   on (`Date.now` by default).
 * @return {!Promise<{stepped: number, left: number}>} how many clocks were stepped, and how many
 *   this run read as due but did not reach (a lower bound on what is left).
 */
async function sweepRequestClocksImpl(db, nowMillis, deps) {
  const opts = deps || {};
  const pageSize = opts.pageSize || REQUEST_CLOCK_SWEEP_PAGE;
  const budget = opts.budgetMillis !== undefined ? opts.budgetMillis : REQUEST_CLOCK_SWEEP_BUDGET_MILLIS;
  const elapsed = opts.elapsedMillis || Date.now;
  const started = elapsed();
  let stepped = 0;
  let last = null;
  for (;;) {
    let query = db.collection(REQUEST_CLOCKS)
        .where('serverNextStepAt', '<=', nowMillis)
        .orderBy('serverNextStepAt')
        .limit(pageSize);
    if (last) query = query.startAfter(last);
    const page = await query.get();
    for (let i = 0; i < page.docs.length; i++) {
      if (elapsed() - started >= budget) return {stepped, left: page.docs.length - i};
      const doc = page.docs[i];
      try {
        await requestClockSteps.stepClock(db, doc.id, nowMillis, opts);
      } catch (err) {
        console.error(`Request clock ${doc.id} could not be stepped`, err);
      }
      stepped++;
      last = doc;
    }
    if (page.docs.length < pageSize) return {stepped, left: 0};
  }
}

exports.sweepRequestClocksImpl = sweepRequestClocksImpl;

/**
 * Every five minutes, the request clocks' deadline and end steps that the proposer's phone ran
 * until MON-25. See [sweepRequestClocksImpl].
 */
exports.sweepRequestClocks = regional.runWith({timeoutSeconds: 300}).pubsub
    .schedule('every 5 minutes')
    .timeZone('UTC')
    .onRun(async () => {
      const result = await sweepRequestClocksImpl(admin.firestore(), Date.now());
      console.log(`Stepped ${result.stepped} request clocks, ${result.left} left due`);
      return null;
    });

/**
 * Whether this process is the Functions emulator talking to the Firestore emulator: both variables
 * are set by `firebase emulators:exec` and by nothing in production, and with the second one set the
 * Admin SDK reaches only the emulator, so code behind this can never touch the live project.
 *
 * @return {boolean}
 */
function onFirestoreEmulator() {
  return process.env.FUNCTIONS_EMULATOR === 'true' && Boolean(process.env.FIRESTORE_EMULATOR_HOST);
}

if (onFirestoreEmulator()) {
  /**
   * **Emulator only**: runs [sweepRequestClocksImpl] at once, for the two-parent tests
   * (`TwoParentServerClocksTest`), where waiting five minutes for the schedule — and a day for a
   * clock's end — is not possible. `atMillis`, when a safe integer, is the moment to sweep at;
   * otherwise the function's clock.
   *
   * Exported only when [onFirestoreEmulator], so a deploy, which loads this file without those
   * variables, never sees it; the handler asks again in case it is ever reached some other way.
   * In production only the schedule runs the sweep.
   */
  exports.sweepRequestClocksOnEmulator = regional.https.onCall(async (data) => {
    if (!onFirestoreEmulator()) {
      throw new functions.https.HttpsError('failed-precondition', 'Emulator only', {reason: 'not-emulator'});
    }
    const at = data && Number.isSafeInteger(data.atMillis) ? data.atMillis : Date.now();
    return sweepRequestClocksImpl(admin.firestore(), at);
  });

  /**
   * **Emulator only**: runs [runTrialNoticesImpl] at once, at `atMillis` when a safe integer, for
   * `FamilyBillingTest`, where waiting for 08:00 UTC and for a trial's last days is not possible.
   * Exported only when [onFirestoreEmulator], like [sweepRequestClocksOnEmulator].
   */
  exports.sweepTrialNoticesOnEmulator = regional.https.onCall(async (data) => {
    if (!onFirestoreEmulator()) {
      throw new functions.https.HttpsError('failed-precondition', 'Emulator only', {reason: 'not-emulator'});
    }
    const at = data && Number.isSafeInteger(data.atMillis) ? data.atMillis : Date.now();
    return runTrialNoticesImpl(admin.firestore(), at);
  });
}

/**
 * Fills `serverNextStepAt` for the clocks open at deploy (spec §5.6), which no write has yet given
 * the trigger a chance to schedule:
 * - a clock with no outcome: [requestClocks.nextStepAt], unless it is settled;
 * - a custody or split clock a phone closed, whose proposal still waits
 *   ([requestClockSteps.lookRecord] says pending): its closing, or [nowMillis] when that cannot be
 *   read, so the sweep checks the withdrawal;
 * - anything else (closed otherwise, settled, or closed by the server): skipped.
 *
 * Writes only a value that differs from the stored one, so it is safe to run again. A closed
 * proposal whose record could not be read is counted as failed and left for a rerun.
 *
 * @param {!Object} db Firestore.
 * @param {number} nowMillis the moment of the run.
 * @param {{pageSize: (number|undefined)}=} options the page size of the scan.
 * @return {!Promise<{scanned: number, scheduled: number, unchanged: number, skipped: number,
 *   failed: number}>}
 */
async function backfillRequestClockScheduleImpl(db, nowMillis, options) {
  const pageSize = (options && options.pageSize) || 300;
  const counts = {scanned: 0, scheduled: 0, unchanged: 0, skipped: 0, failed: 0};
  const has = (value) => value !== undefined && value !== null;
  let last = null;
  for (;;) {
    let query = db.collection(REQUEST_CLOCKS).orderBy(FieldPath.documentId()).limit(pageSize);
    if (last) query = query.startAfter(last);
    const page = await query.get();
    for (const snap of page.docs) {
      counts.scanned++;
      last = snap;
      const doc = snap.data() || {};
      let next = null;
      if (has(doc.serverSettledAt) || has(doc.serverToldNoAnswerAt)) {
        next = null;
      } else if (!has(doc.outcome)) {
        next = requestClocks.nextStepAt(doc);
      } else if (requestClocks.withdrawnAtEnd(doc.kind)) {
        const look = await requestClockSteps.lookRecord(db, doc);
        if (look.status === 'unknown') {
          counts.failed++;
          continue;
        }
        if (look.status === 'pending') {
          const closedAt = requestClocks.nextStepAt(doc);
          next = closedAt === null ? nowMillis : closedAt;
        }
      }
      if (typeof next !== 'number') {
        counts.skipped++;
      } else if (doc.serverNextStepAt === next) {
        counts.unchanged++;
      } else {
        await db.collection(REQUEST_CLOCKS).doc(snap.id).update({serverNextStepAt: next});
        counts.scheduled++;
      }
    }
    if (page.docs.length < pageSize) return counts;
  }
}

exports.backfillRequestClockScheduleImpl = backfillRequestClockScheduleImpl;

/**
 * Schedules the request clocks open at deploy. See [backfillRequestClockScheduleImpl].
 *
 * Operator-only on the same allow-list as the other backfills. Run once right after the functions
 * and rules deploy (spec §5.7); safe to run again.
 */
exports.backfillRequestClockSchedule = regional.runWith({timeoutSeconds: 540}).https.onCall(
    async (data, context) => {
      if (!isBackfillOperator(context)) {
        throw new functions.https.HttpsError(
            'permission-denied', 'Operator access only', {reason: 'not-operator'});
      }
      return backfillRequestClockScheduleImpl(admin.firestore(), Date.now());
    },
);
