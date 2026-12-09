package com.coparently.app.data.remote.firebase

/**
 * What a queued push carries — the one definition both ends of it agree on (SEC-3).
 *
 * A notification used to arrive with its **text already written**: the sending device composed
 * `title` and `body` in English and `notification_queue` relayed them verbatim for the other
 * phone to render with the app's own icon and branding. That is a push that can claim to be
 * anything. The document is created by the client, so nothing between the two devices ever
 * decided what a notification was allowed to say — the bounds in `firestore.rules` capped its
 * *length*, which stops a wall of text on a lock screen and nothing else.
 *
 * Now a payload carries a [type] and the few facts that type needs, and the **receiving** device
 * writes the sentence. The frame — "New event", "Change requested", "Co-parent unlinked" — comes
 * from that device's own string resources and cannot be forged by anyone; only the names inside
 * it come from the payload, and those are names the co-parent is entitled to choose anyway,
 * because they are the event titles and child names they type into the app.
 *
 * ## Why this did not need the localization work it was blocked behind
 *
 * The backlog filed SEC-3 behind CQ-14 — service-layer strings are hardcoded English, so moving
 * composition server-side would need a locale stored per user and a string catalogue in
 * JavaScript. That reasoning assumed *server-side* was the only alternative to *sender-side*.
 * It is not: [buildFcmMessage in functions/index.js] already sends **data-only** messages with
 * no `notification` block, deliberately, so that the app always renders the push itself in every
 * app state. The receiving device is therefore already the one drawing the notification — and it
 * is the device that holds all five translations and knows which one the reader wants. Composing
 * there is both more secure and better localized than composing on a server, and it needs no new
 * profile field.
 *
 * ## The rule this pairs with
 *
 * `firestore.rules` refuses a client-written payload that carries `title` or `body` at all, and
 * accepts only the types listed in [CLIENT_TYPES]. The server-only types below are
 * produced by Cloud Functions, which write as admin and bypass rules — so a client cannot forge
 * a pairing notification or a chat message it did not send. Both halves are needed: without the
 * type allow-list a client could send `chat_message` with any sender name; without the
 * title/body refusal it could go back to writing the sentence itself.
 */
object PushPayload {

    // ---- keys ----------------------------------------------------------------

    /** Which kind of notification this is; one of the constants below. */
    const val TYPE = "type"

    /** Display name of the parent who did the thing being announced. */
    const val ACTOR = "actorName"

    /**
     * What the notification is about, named by a person — an event's title, a child's name.
     *
     * One key rather than `eventTitle`/`childName`/… because the security rule has to bound
     * every free-text field a client can write, and a field the rule does not know about is a
     * field with no bound. One name keeps that list closed.
     */
    const val SUBJECT = "subject"

    /** The day a swap concerns, ISO `yyyy-MM-dd`. For a group, its first day. */
    const val DATE = "date"

    /**
     * How many days a grouped swap covers, as a decimal string.
     *
     * A count rather than a range string, and that is a rule interaction rather than a style
     * choice: `firestore.rules` bounds `date` at 20 characters, which `2026-09-05..2026-09-11`
     * exceeds. The receiving device turns the count into a sentence in its own language, where
     * Czech, Russian and Ukrainian each need three plural forms the sender could not know.
     */
    const val DAY_COUNT = "dayCount"

    /**
     * A day-swap offer's days that would go to the addressee: comma-separated ISO dates (day swap
     * design, 28 October 2026). Written by the offering phone on [DAY_SWAP_OFFERED] and
     * [DAY_SWAP_GROUP_OFFERED] only when the offer gives at least one day; the receiving phone
     * words them ("Lana offers you 2 days: Fri, Nov 6, Sat, Nov 7"). A field, not a type, so an
     * older build ignores it and words the sentence it always did; `firestore.rules` bounds it at
     * 160 characters, fourteen dates.
     */
    const val DATES_TO_YOU = "datesToYou"

    /** The other side of [DATES_TO_YOU]: the addressee's days that would go to the sender. */
    const val DATES_TO_SENDER = "datesToSender"

    /**
     * The children a day-swap offer moves, by first name, one a line (meeting of 25 November 2026,
     * item 3): the family's children but one with a schedule of their own, in display order. Written
     * by the offering phone on [DAY_SWAP_OFFERED] and [DAY_SWAP_GROUP_OFFERED] beside the dates, so
     * the receiving phone words "Lenička with you on Fri, Nov 13"; absent when the family has no
     * such child. A field, not a type, so an older build ignores it; `firestore.rules` bounds it at
     * 200 characters, and the offering phone cuts it there on a name boundary.
     */
    const val CHILD_NAMES = "childNames"

    /**
     * A request's deadline, as an instant: epoch millis in decimal text (phase 3a).
     *
     * Two uses. On the first push of a request that waits for an answer ([DAY_SWAP_OFFERED],
     * [DAY_SWAP_GROUP_OFFERED], [CHANGE_REQUEST_CREATED], [CUSTODY_PROPOSAL_PROPOSED],
     * [SPLIT_RATIO_PROPOSED]) it is the deadline the proposer chose, and the receiving phone adds
     * "Answer by <time>." to the sentence it writes. On a [REQUEST_LAST_CHANCE] it is where the last
     * chance ends, and the push cannot be worded without it.
     *
     * An instant rather than a sentence or a day, because the receiving phone is the one that
     * knows its reader's zone, language and 12/24-hour clock. Epoch millis is 13 digits today;
     * `firestore.rules` bounds the key to 20 characters, as it does every key a client writes. An
     * older build ignores it.
     */
    const val ANSWER_BY = "answerBy"

    /**
     * When a family's free period ends, as epoch millis in text: carried by [TRIAL_ENDING_SOON] and
     * [TRIAL_ENDS_TODAY] (server-written only), and when an unused account is deleted, by
     * [ACCOUNT_INACTIVE_WARNING]. The receiving phone says it on its reader's clock,
     * as it says [ANSWER_BY]; a notice without a readable one is not shown.
     */
    const val ENDS_AT = "endsAt"

    /**
     * A calendar share's answer ([CALENDAR_SHARE_ANSWERED], design 2026-12-04): `busy` (busy times
     * only), `titles` (everything, the events' titles included) or `declined` (a "No"). Written by
     * the answering phone; the receiving phone picks its sentence by it, and words nothing for a
     * mode it does not know. Never a title: the push names the answer alone. `firestore.rules`
     * bounds it at 10 characters, like every key a client writes.
     */
    const val SHARE_MODE = "shareMode"

    /**
     * Which kind of request a [REQUEST_REMINDER] is about: `RequestKind.wire` (`swap`, `change`,
     * `event`, `proposal`, `split`). Server-written only (iPhone phase 4 part C). The sentence does
     * not name it; it is there for the tap and for a later wording.
     */
    const val REQUEST_KIND = "requestKind"

    /** The longest [SUBJECT] `firestore.rules` accepts. */
    const val SUBJECT_MAX = 200

    /**
     * An expense's amount ([EXPENSE_ADDED]), a plain decimal with two places ("1000.00"). A figure
     * rather than a sentence: the receiving phone formats it with [CURRENCY] in its reader's
     * language. Bounded by `firestore.rules` like every key a client writes.
     */
    const val AMOUNT = "amount"

    /** What an expense costs the parent the push is for, in [AMOUNT]'s form; absent when it is not split with them. */
    const val SHARE = "share"

    /** The ISO 4217 code of [AMOUNT] and [SHARE] ("CZK"). */
    const val CURRENCY = "currency"

    /** Deep-link targets. Ids, not text — nothing renders them. */
    const val EVENT_ID = "eventId"
    const val CHILD_INFO_ID = "childInfoId"
    const val CHANGE_REQUEST_ID = "changeRequestId"
    const val CONVERSATION_ID = "conversationId"

    /**
     * The uid a push was queued for, stamped by `sendNotification` into the data it sends.
     *
     * Read by `CoPlanlyMessagingService` and compared with the signed-in account: a token names a
     * device, not a person, and a device that has changed hands must not show the previous
     * account's co-parent chat to whoever holds it now.
     */
    const val TARGET_USER_ID = "targetUserId"

    /**
     * The family a push belongs to, `FamilyKey.of(sender, addressee)` (M-8).
     *
     * A **field**, not a type: every type may carry it, and a build that does not know it
     * ignores it. `FcmService.queueNotificationForUser` stamps it on every client push and the
     * Cloud Functions on the two server pushes that belong to a live family. The tap reads it
     * back as an intent extra of the same name and switches the selected family before opening
     * anything — what arrives from family B must not open on family A's calendar or thread.
     * `firestore.rules` bounds it, like every key a client writes, to a family both the sender
     * and the addressee are in.
     */
    const val FAMILY_ID = "familyId"

    /** The first line or so of a chat message, written by the Cloud Function that saw it. */
    const val PREVIEW = "preview"

    /**
     * An instant a push's sentence names as a day, epoch millis as a decimal string — the deadline
     * of a thread kept after a co-parent deleted their account ([COPARENT_ACCOUNT_DELETED]). The
     * receiving phone turns it into a day in its own zone; [DATE] beside it is the UTC day, for a
     * payload whose millis cannot be read. Server-written only.
     */
    const val RETAINED_UNTIL = "retainedUntilMillis"

    /**
     * A chat card's facts on its `chat_message` push (notification audit, 9 November 2026): the
     * `activity` sub-map's `kind`, `entityType`, `entityId`, `title`, `whenIso`, `amount` and `currency`, each
     * under a key of its own. **Fields**, not types, written by `notifyOfChatMessage` alone. The
     * receiving phone words the card from them in its reader's language, as the thread does;
     * [PREVIEW] beside them is the card's base-English fallback, which an older build shows.
     */
    const val ACTIVITY_KIND = "activityKind"
    const val ACTIVITY_ENTITY_TYPE = "activityEntityType"
    const val ACTIVITY_ENTITY_ID = "activityEntityId"
    const val ACTIVITY_TITLE = "activityTitle"
    const val ACTIVITY_WHEN_ISO = "activityWhenIso"
    const val ACTIVITY_AMOUNT = "activityAmount"
    const val ACTIVITY_CURRENCY = "activityCurrency"

    // ---- types a client may produce -------------------------------------------

    const val EVENT_CREATED = "event_created"
    const val EVENT_UPDATED = "event_updated"
    const val EVENT_DELETED = "event_deleted"

    /**
     * The co-parent added an event marked important (21 October 2026, Zuzana's test): it is on
     * both calendars at once, without asking, and this says their presence is required. Carries
     * [EVENT_ID], [SUBJECT] and [ACTOR], like [EVENT_CREATED].
     */
    const val EVENT_IMPORTANT = "event_important"
    const val CHILD_INFO_UPDATED = "child_info_updated"
    const val CHANGE_REQUEST_CREATED = "change_request_created"
    const val CHANGE_REQUEST_ACCEPTED = "change_request_accepted"
    const val CHANGE_REQUEST_DECLINED = "change_request_declined"
    const val CHANGE_REQUEST_CANCELLED = "change_request_cancelled"
    const val CUSTODY_PROPOSAL_PROPOSED = "custody_proposal_proposed"
    const val CUSTODY_PROPOSAL_ACCEPTED = "custody_proposal_accepted"
    const val CUSTODY_PROPOSAL_DECLINED = "custody_proposal_declined"
    const val DAY_SWAP_OFFERED = "day_swap_offered"
    const val DAY_SWAP_ACCEPTED = "day_swap_accepted"
    const val DAY_SWAP_DECLINED = "day_swap_declined"

    /**
     * A run of days offered, agreed or turned down as one.
     *
     * Separate types rather than a count on the single-day ones so an older build, which has no
     * wording for these, drops them instead of announcing "1 day" for five. Dropping is the
     * intended behaviour for an unrecognised type; see the class KDoc.
     */
    const val DAY_SWAP_GROUP_OFFERED = "day_swap_group_offered"
    const val DAY_SWAP_GROUP_ACCEPTED = "day_swap_group_accepted"
    const val DAY_SWAP_GROUP_DECLINED = "day_swap_group_declined"

    /**
     * A change to how a shared expense divides between the two parents.
     *
     * No figure rides along, deliberately. A push saying "your co-parent proposes 70/30" would
     * put a number a reader may act on onto a lock screen, written by the other side and
     * unverifiable until the app is opened — and the app is where the proposal, with its
     * Confirm and Decline, actually is. A proposal may carry its deadline ([ANSWER_BY]), an instant
     * and not a figure.
     */
    const val SPLIT_RATIO_PROPOSED = "split_ratio_proposed"
    const val SPLIT_RATIO_ACCEPTED = "split_ratio_accepted"
    const val SPLIT_RATIO_DECLINED = "split_ratio_declined"

    /**
     * The pair's **first** agreement, carried over from before they paired (UX-18).
     *
     * A separate type from [SPLIT_RATIO_PROPOSED] because it is not a proposal and must not read
     * as one: there is nothing to confirm or decline. A parent who set 70/30 in the onboarding
     * wizard has it published as the pair's agreement of record the moment they pair, priced
     * onto every expense from then on, and until this existed the co-parent learned of it only
     * by opening Settings.
     *
     * Routing it through the proposal path instead is the tempting fix and the wrong one: an
     * unanswered proposal leaves the pair splitting evenly, which is the exact bug
     * `publishCachedRatioIfMissing` was written to end.
     *
     * No figure rides along, for the reason the three types above give.
     */
    const val SPLIT_RATIO_AGREED = "split_ratio_agreed"

    /**
     * The co-parent added a shared expense (tester feedback, 21 October 2026): its title
     * ([SUBJECT]), [AMOUNT], [CURRENCY] and, when it is split with the reader, their [SHARE].
     *
     * Unlike the split-ratio types above it carries figures, by owner decision: the expense is
     * already recorded — nothing here is a proposal to act on from the lock screen — and "what
     * do I owe" is the one thing the reader asked to be told. A build with no wording for it drops
     * it, and the chat card about the expense still arrives as a message.
     */
    const val EXPENSE_ADDED = "expense_added"

    /**
     * Everything this parent entered before pairing has just been shared with the co-parent.
     *
     * Sent **once** by `SyncService`, after the audience backfills have re-uploaded this
     * parent's events, children and pets with the new co-parent in `sharedWith`. Before it
     * existed each re-uploaded event announced itself as "created" — a tray full of years-old
     * events on the co-parent's phone the moment they paired — and the pets, which announce
     * nothing, arrived whenever the next sync happened to run. One push says what happened,
     * and it is also the wake-up the receiving phone needs to download what it can now read.
     */
    const val RECORDS_SHARED = "records_shared"

    /**
     * The proposer's phone telling the parent who did not answer in time that the request is
     * theirs to answer once more (phase 3a): "<name> is waiting for your answer until <time>."
     *
     * Queued by the proposer's phone, because it must reach a phone that may not be syncing.
     * Carries [ANSWER_BY], where the last chance ends, and no word about the request itself — the
     * receiving phone names the person and the time, and the tap opens the Requests inbox, where
     * the card names the request. A build with no wording for it drops it, as for any unknown type.
     */
    const val REQUEST_LAST_CHANCE = "request_last_chance"

    /**
     * The co-parent sent this parent a sticker (October 2026, owner decisions): one of the fixed
     * phrases, never free text. Carries [ACTOR] alone — the receiving phone words the sticker
     * itself on Home, from `stickers/{id}.kind` and its own `parentRole`, so the lock screen says
     * only who sent one. A sticker the app gives sends no push.
     */
    const val STICKER_RECEIVED = "sticker_received"

    /**
     * A parent asks to see the co-parent's calendar (design 2026-12-04): queued by the asking phone
     * to the co-parent, whose calendar it is. Carries [ACTOR] (the asker's first name) and
     * [FAMILY_ID]; the tap opens Home, where the request waits with its three answers.
     */
    const val CALENDAR_SHARE_REQUESTED = "calendar_share_requested"

    /**
     * The co-parent answered a [CALENDAR_SHARE_REQUESTED]: queued by the answering phone to the
     * parent who asked. Carries [ACTOR] (the answerer's first name), [SHARE_MODE] and [FAMILY_ID];
     * the tap opens Settings, where the shared calendar is shown or stopped. A narrowing or a
     * closing later sends no push.
     */
    const val CALENDAR_SHARE_ANSWERED = "calendar_share_answered"

    /**
     * The two calendar-share pushes, which a build whose calendar-sharing flag is off never shows
     * and whose tap opens nothing there (hardening M7; CLAUDE.md item 53): `PushNotifier` drops them
     * before a notification is built and `LaunchLinks.forPush` arms nothing for them. They stay in
     * [CLIENT_TYPES] and every other list of item 15: only the reader decides. `:push-wording`, which
     * the iPhone's notification extension links alone, keeps the same set as
     * `PushWording.CALENDAR_SHARING_TYPES` (`CalendarSharingPushTypesTest` holds the two equal).
     */
    val CALENDAR_SHARING_TYPES: Set<String> = setOf(CALENDAR_SHARE_REQUESTED, CALENDAR_SHARE_ANSWERED)

    // ---- types only a Cloud Function may produce -------------------------------

    /** Queued by `acceptPairingInvitation`. */
    const val PAIRING_ACCEPTED = "pairing_accepted"

    /** Queued by `unpairCoParent`. */
    const val PAIRING_REMOVED = "pairing_removed"

    /**
     * Queued by the scheduled request-clock function (MON-25) for the proposer when the co-parent
     * did not answer by the deadline: "<name> didn't answer by the deadline". Carries [ACTOR], the
     * parent who did not answer, and [FAMILY_ID]; the tap opens the Requests inbox.
     */
    const val REQUEST_DEADLINE_PASSED = "request_deadline_passed"

    /**
     * Queued by the scheduled request-clock function (MON-25) for the proposer when a request is
     * closed as "No answer". Carries [ACTOR], the parent who did not answer, and [FAMILY_ID]; the
     * tap opens the Requests inbox.
     */
    const val REQUEST_NO_ANSWER = "request_no_answer"

    /**
     * Queued by the scheduled request-clock function (iPhone phase 4 part C) for the **answering**
     * parent at each of their reminder times: "<name> is waiting for your answer until <time>.",
     * the sentence the phone's own reminder said. Carries [FAMILY_ID], [ACTOR] (the proposer's
     * first name), [REQUEST_KIND] and [ANSWER_BY], the deadline; the tap opens the Requests inbox.
     * The server sends it only after re-reading the request, outside the quiet hours of the
     * parent's stored zone, so no client may produce it.
     */
    const val REQUEST_REMINDER = "request_reminder"

    /**
     * Queued by the scheduled `sweepTrialNotices` (MON-11, design 2026-12-04) to **both** parents
     * of a family in its free period, once at most three days are left. Carries [FAMILY_ID] and
     * [ENDS_AT]; names nobody;
     * the tap opens the subscription screen on that family. Server-only: the server reads the
     * family's billing state, which no client may write.
     */
    const val TRIAL_ENDING_SOON = "trial_ending_soon"

    /**
     * Queued by the scheduled `sweepTrialNotices` to both parents on the free period's last day
     * (at most a day left). Carries [FAMILY_ID] and [ENDS_AT]; the tap opens the subscription screen.
     */
    const val TRIAL_ENDS_TODAY = "trial_ends_today"

    /**
     * Queued by the scheduled `sweepInactiveAccounts` to an account nobody has used for 24 months
     * (LEGAL-REVIEW L-16): it will be deleted at [ENDS_AT] unless it is used. Carries [ENDS_AT]
     * alone, no family; the tap opens Home, and opening the app is what keeps the account.
     * Server-only: the server reads the account's sign-in history, which no client may write.
     */
    const val ACCOUNT_INACTIVE_WARNING = "account_inactive_warning"

    /** Queued by `onChatMessageCreated`, which is the only thing that has seen the message. */
    const val CHAT_MESSAGE = "chat_message"

    /**
     * Queued by `acceptProfessionalInvitation` (MON-18) to **both** parents: a mediator, lawyer or
     * therapist redeemed a code for this family. The actor is the professional's name. It says that
     * consent is being asked for, never that access began — the grant opens only once the second
     * parent consents, and a push claiming otherwise would be the forged frame item 15 forbids.
     */
    const val PROFESSIONAL_ACCESS_REQUESTED = "professional_access_requested"

    /**
     * Queued by `acceptCalendarFriendInvitation` to **both** parents: a family friend redeemed a
     * code and now reads the family's calendar. The actor is the friend's name. The parent who did
     * not send the invitation learns it here, and either parent can end the access on the Family
     * friends screen the tap opens (second audit: one parent could admit a friend unseen). The
     * server queued it since August 2026; no build had wording for it until now.
     */
    const val CALENDAR_FRIEND_ACCEPTED = "calendar_friend_accepted"

    /**
     * Queued by `deleteAccount` for the parent who **remains** when their co-parent deletes their
     * account (GDPR review, September 2026). The conversation is not deleted with the account: it is
     * kept for 30 days so this parent can export it, then deleted. The actor is the departed
     * parent's name, [RETAINED_UNTIL] (and [DATE], its UTC day) when the thread goes, and
     * [CONVERSATION_ID] the thread — tapping it opens the thread, where the banner and the export
     * action are.
     *
     * Sent **instead of** [PAIRING_REMOVED] to a co-parent who has a thread to keep: one departure,
     * one push. Server-only, like the pairing types, so no client can announce a deletion that did
     * not happen.
     */
    const val COPARENT_ACCOUNT_DELETED = "coparent_account_deleted"

    /**
     * Every type a client is allowed to enqueue.
     *
     * Kept as an allow-list rather than a deny-list of the server-only types, and the
     * asymmetry is deliberate: forgetting to add a new *client* type here makes its push fail
     * to enqueue, which is annoying and obvious, while forgetting to add a new *server* type to
     * a deny-list would let any co-parent forge it, which is neither. `firestore.rules` holds
     * the same list — it is the half that is actually enforced; this one is here so a reader of
     * the sending code can see what the rule will accept.
     */
    val CLIENT_TYPES: Set<String> = setOf(
        EVENT_CREATED,
        EVENT_UPDATED,
        EVENT_DELETED,
        EVENT_IMPORTANT,
        CHILD_INFO_UPDATED,
        CHANGE_REQUEST_CREATED,
        CHANGE_REQUEST_ACCEPTED,
        CHANGE_REQUEST_DECLINED,
        CHANGE_REQUEST_CANCELLED,
        CUSTODY_PROPOSAL_PROPOSED,
        CUSTODY_PROPOSAL_ACCEPTED,
        CUSTODY_PROPOSAL_DECLINED,
        DAY_SWAP_OFFERED,
        DAY_SWAP_ACCEPTED,
        DAY_SWAP_DECLINED,
        DAY_SWAP_GROUP_OFFERED,
        DAY_SWAP_GROUP_ACCEPTED,
        DAY_SWAP_GROUP_DECLINED,
        SPLIT_RATIO_PROPOSED,
        SPLIT_RATIO_ACCEPTED,
        SPLIT_RATIO_DECLINED,
        SPLIT_RATIO_AGREED,
        RECORDS_SHARED,
        REQUEST_LAST_CHANCE,
        EXPENSE_ADDED,
        STICKER_RECEIVED,
        CALENDAR_SHARE_REQUESTED,
        CALENDAR_SHARE_ANSWERED
    )

    /** The type for a change-request action, or null for one nothing announces. */
    fun changeRequestType(action: String): String? = when (action) {
        "created" -> CHANGE_REQUEST_CREATED
        "accepted" -> CHANGE_REQUEST_ACCEPTED
        "declined" -> CHANGE_REQUEST_DECLINED
        "cancelled" -> CHANGE_REQUEST_CANCELLED
        else -> null
    }
}
