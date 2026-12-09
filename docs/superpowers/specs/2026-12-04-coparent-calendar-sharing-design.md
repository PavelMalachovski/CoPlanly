# The co-parent's calendar, shared by consent — design

Status: approach A approved by the owner on 4 December 2026. The owner set the scope interactively:
what is shared, how access is asked for, where it is drawn, and what happens with another family's
events. Everything else is marked as Claude's call, with the reason.

## Intent

A parent who adds an event both parents must attend wants to see that the other parent is free at
that time, without a call or a message thread. Today they cannot see it, because everything that
fills a parent's day lives outside the family's shared calendar:

- events the parent created as private in CoPlanly (`Event.isPrivate`);
- every event imported from Google Calendar, which is always stored as private
  (`CalendarSyncRepository`).

Both stay on the phone: "a private event is never written to Firestore" (CLAUDE.md, "Things that
are easy to get wrong", item 3).

The feature lets one parent show the other when they are busy. It is shown only with their consent,
and either as busy times alone or with each event's title.

## Goals

1. **Asking for access.** Parent V (the viewer) asks parent O (the owner) for access to O's calendar.
   O answers on Home, like other requests, with one of three answers:
   - **Open everything:** times with titles.
   - **Busy times only:** times, no titles.
   - **No.**
2. **What "O's calendar" holds** (owner decision):
   - O's own private CoPlanly events;
   - O's Google Calendar imports, except those Google marks free (`transparency: transparent`) and
     invitations O declined there (owner decision, after the builder check);
   - **as busy only, whatever the mode**, O's commitments in O's other families (owner decision,
     multi-family). Which events count is set by Claude, after the builder check: the shared events
     of another family that **O created**, and that family's **important** events (O's presence is
     required). Not counted: the other co-parent's own events, a child's school-hours imports
     (`eventType = "school"`), or events waiting for an answer or declined. Counting everything would
     make O busy every school morning, and it would hand V the rhythm of the other household.
   - A private event belongs to no family (`Event.placementFamilyId`, item 46), whatever family was
     on screen when it was written. So in titles mode its title is shared like any other of O's
     private events. "Busy only" applies to another family's **shared** events (Claude's call: a
     private note is O's own, and O chose to share titles).
3. **Titles need a recorded consent** (owner decision). Before O's first "Open everything", a screen
   says that titles may reveal health, relationships or other people, and that the co-parent will
   read them. O's agreement is stored with a version and a time, as the child's health consent is
   (`domain/consent/HealthConsent.kt`). Bumping the version locks titles mode back to busy only until
   O agrees again. Busy-only mode needs no such screen.
4. **Busy-only mode is enforced, not hidden.** In busy-only mode no title leaves O's phone. The
   server holds intervals only, and the rules refuse a busy-only document that carries titles.
5. **Where the layer is drawn.** While access is open, V sees O's layer:
   - in Day and Week: neutral blocks beside the grid, titled or "Busy";
   - in Month: a thin neutral mark on each day that has busy time, never a title (owner decision).
6. **Turning the layer on and off** (owner decisions).
   - **O's avatar joins the header row of both Home and the Calendar**, next to the children's and
     pets' avatars, while access is granted, so the row still stands still between the two tabs (the
     ruling of 24 November). On the Calendar it toggles the layer; on Home it is a picture.
   - **A long press removes it from the header**, in both tabs at once, because the avatar may
     irritate a parent. The same is offered as a TalkBack and VoiceOver action. The layer then goes
     off too, and Settings brings the avatar back.
   - A Settings row turns the layer on and off too, and is where access is asked for (owner request).
7. **The event form warns.** When V marks an event important (the presence of both parents is
   required: `Event.isImportant`) and its time overlaps O's busy time, the form says
   "Lana is busy 14:00–16:00". It warns only; saving is never blocked.
8. **O stays in control.** O can narrow access (everything → busy only) or close it at any time,
   from Settings. A narrowing takes effect on the server at once.

## Non-goals

- Finding a free slot automatically, or suggesting times.
- Sharing a child's, a calendar friend's or a professional's calendar.
- The server reading Google Calendar itself (approach C, rejected below).
- Sharing descriptions, locations, attendees or reminders. Titles only, in open mode.
- Showing the past. The window starts today.

## Anti-goals (a failure even if it works)

- A title reaches V while O chose busy only, or after O narrowed or closed access. This includes the
  minutes before O's phone has rewritten the document.
- A title of a shared event from O's other family reaches V in any mode (CLAUDE.md item 46, "the
  families must be isolated one hundred per cent"), or an event of the other family that is not O's
  own commitment shows as busy (Goal 2).
- A private event reaches the `events` collection, the court export, the calendar feed, a friend, a
  professional or the revision history. All of these read `events`; this feature never writes there.
- Access survives an unpair or an account deletion.
- V's phone keeps O's titles after access closes. There is no Room copy (below).
- A request that nags. Asking again after a "No" is limited.
- Pressure or a score between the parents (CLAUDE.md design item 21). No "Lana is busy 80 % of the
  week", no count.

## Constraints

- **Privacy and the platform.**
  - CLAUDE.md item 3 stays true for `events`: no private event is ever written there.
  - Legal item 10: Google Calendar data "stays on the phone" is no longer absolute. It may now leave,
    to the co-parent, by explicit consent, as busy times or titles.
  - The privacy policy, `web/privacy/`, ROPA, DPIA and `DATA-SAFETY.md` change in the same PR
    (Legal item 1). The Google paragraphs and `web/index.html` change only with the Google flag
    (§ Release).
  - Google's Limited Use allows a transfer to others only for a user-facing feature, with consent.
    Whether that wording covers this, and whether the OAuth verification must be redone, is a
    question for the owner (and counsel); the Google part ships behind its own flag until it is settled (§ Release).
- **Families.** Every share belongs to one family. The family must be live: the caller is one of
  the id's two parents and `families/{id}` exists (`isLiveFamilyMember`; unpair deletes it). Unpair and account deletion end it (items 23, 29, 46).
- **One wire form.** The encoding goes through a codec string, never Gson or bare JSON (items 24 and
  30). The new collection gets a wire contract with fixtures (item 5) and two-parent e2e coverage
  (`tools/check-e2e-coverage.js` fails without it).
- **Pushes.** New push types live in the four places of item 15.
- **Strings.** Every new string is in all five locales and passes check 7 (Localization).
- **Billing.** The feature is free (spec §5 of the subscription design: reading is free), and asking
  or answering is never gated. An important event is still created through the existing gate.
- **The calendar's look.** A new hue is not allowed: pink and blue are the parents, teal is a
  calendar friend, grey is the weekend, and the school-vacation line already runs along a month
  cell's bottom edge. Busy marks use theme neutrals and a shape of their own (below).
- **Both platforms.** The UI is in `:shared-ui`, the data layer in `:shared-data`, and the iPhone
  publishes from `ForegroundSyncRunner` and the background refresh, as it does for the widget.

## Approaches

- **A. A separate availability layer (chosen).** On each sync, O's phone gathers O's private and
  Google events for the next 60 days and writes one document per share. In busy-only mode it holds
  intervals; in open mode, intervals with titles. Rules let only V read it, only while access is
  granted and the family is live. V's phone draws it.
  - *Gives:* `events` and everything that reads it are untouched; closing access is one delete.
  - *Costs:* the layer is only as fresh as O's last sync, so the viewer is told when it was updated.
- **B. Private events into `events` with a "viewable" mark.** Less new code, but the "private never
  leaves" rule is enforced in many places (sync, export, feed, friends, professionals, revisions).
  One missed check puts O's titles in a court export. Rejected.
- **C. The server reads O's Google Calendar (freebusy).** The server would have to hold O's Google
  token, which today lives on the phone alone. It widens the Google scope story and needs a new
  verification, and it misses CoPlanly's own private events. Rejected.

## Design

### Data

**`calendar_shares/{familyId}__{ownerUid}`** — the consent. One per direction per family.

| Field | Meaning |
| --- | --- |
| `familyId`, `ownerUid`, `viewerUid` | The id repeats `familyId` and `ownerUid`; `viewerUid` is the family's other parent. |
| `familyParents` | The family's two uids, for the read rule, as the professional grant does. |
| `status` | `requested`, `granted`, `declined` or `closed`. |
| `mode` | `busy` or `titles`; present only while granted. |
| `titlesConsentVersion` | Present with `mode: titles`: the version of the titles consent O agreed to (Goal 3). |
| `requestedAt`, `decidedAt` | Server time (`request.time`). |

O's titles consent itself is stored on O's own profile, as `users/{uid}.calendarTitlesConsent =
{version, grantedAt}`, written by O alone, as `aiConsent` is (Claude's call: the consent belongs to
the person, not to one family).

Rules (each with a `firestore-tests` case):

- **Create** by V alone, with `status: requested`. V and O must be the family id's two parents,
  `ownerUid != viewerUid`, and the family live.
- **Owner's update** — O alone, and only `status`, `mode`, `titlesConsentVersion` and `decidedAt`:
  - `requested → granted` with a mode, or `requested → declined`;
  - `granted → granted` with `mode` narrowed (`titles → busy`) or widened (`busy → titles`);
  - `granted → closed`, which drops `mode`: closing access is a state, not a delete, so the
    seven-day hold below survives it.
  - `mode: titles` needs `titlesConsentVersion`, a positive number.
- **Viewer's update** — V alone, and only `declined → requested` or `closed → requested`, no sooner
  than seven days after `decidedAt` (Claude's call, after the builder check: a "No" or a closing
  holds for a week, so a request cannot nag, and asking again is never refused for ever).
- **Delete.**
  - V may delete only a `requested` share (withdrawing the request) or a `granted` one (stopping the
    viewing). Never a `declined` or `closed` share, which would skip the hold.
  - O may delete any share, which leaves V free to ask at once — O's own choice.
  - Unpair and account deletion delete as admin.
- **Read** by the two parents.

**`availability/{familyId}__{ownerUid}`** — the layer. Written by O's phone alone.

| Field | Meaning |
| --- | --- |
| `familyId`, `ownerUid`, `viewerUid`, `mode` | As the share. |
| `busy` | Flat list of epoch millis, start and end pairs, sorted, merged where they overlap in busy mode. At most 2,000 numbers. |
| `titles` | Only in `titles` mode. One string per pair (`""` for a busy-only interval: another family's event, or an event with no title), each at most 100 characters. |
| `windowFrom`, `windowTo` | The window it covers (epoch millis). `windowTo` is what the layer really covers: the 60-day end, or, when the 2,000-number cap dropped intervals, the start of the first one dropped (hardening M4, December 2026). |
| `updatedAt` | `request.time`. |

Two notes on the encoding:

- **Two flat fields, not one codec string per interval, on purpose.** The rules can then check
  without a loop:
  - `mode == 'busy'` requires that the `titles` key is absent;
  - `titles.size() * 2 == busy.size()`;
  - the length caps.
- **No content is stored that the rules could not bound.** The interval's own encoding (instants,
  merging, the title cut) is defined once, in `domain/availability/AvailabilityCodec.kt`, and both
  directions go through it.

Rules:

- **Create and update** by O alone, only while the share exists with `status: granted`, the stored
  `mode` must equal the share's `mode`, and the family must be live.
- **Read** by V alone, only while:
  - the share is `granted`;
  - the share's `mode` is `titles`, or the document has no `titles` key.

  So narrowing to busy-only makes an old document with titles unreadable at once, before O's phone
  rewrites it (anti-goal 1). An `availability` read costs one `get()` of the share.
- **Delete** by either parent.

### O's phone: what is published

`data/availability/AvailabilityPublisher` (`shared-data`, commonMain) runs:

- after every sync (`SyncWorker` on Android; on the iPhone after `ForegroundSyncRunner` runs and in
  the background refresh);
- after a private event is saved or deleted (debounced);
- after a Google Calendar import.

For each share O owns with `status: granted`, it:

1. Reads O's events in Room for `[start of today, +60 days)`. Recurring events are expanded through
   `RecurrenceExpander`. Kept:
   - O's private events and Google imports (`isPrivate`, created by O), whatever their `familyId`
     stamp (Goal 2), except a Google event marked free or one O declined (below). A private event
     with **no creator stamp** never counts (hardening M6, accepted and documented): CLAUDE.md
     item 16 leaves such rows unmatched on purpose, because on a phone older than the account-switch
     guard one may belong to another account, and counting it could publish another person's busy
     time or titles. Only old Android builds wrote such rows (every insert and import stamps the
     creator now), and editing one keeps its null creator, so it stays out until it is re-created;
   - another family's **shared** events, live or not, that O created or that are important, as busy
     with no title.

   Dropped:
   - deleted (tombstoned) events;
   - events waiting for an answer or declined (`CalendarVisibility.visible`);
   - school-hours imports;
   - another family's events O neither created nor must attend;
   - this family's shared events, which V already sees.

   The rule is one pure function, `domain/availability/AvailabilitySources.kt`, so the tests reach
   each case.
1a. **The Google import reads two more facts** (owner decision): an event's `transparency`, and O's
   own `responseStatus` among its `attendees` (`self == true`). Both are kept in Room, so the
   database version grows to 48 by a common migration (item 1: `COMMON_MIGRATIONS`, written against
   `SQLiteConnection`), with the Regenerate workflow's `48.json`. The new column is
   `events.availability`, text: `free` for transparent or declined, `busy` for any other import,
   null for every event that is not a Google import (hardening M5, December 2026: it is the import's
   mark, so an import is recognised by it and never by `eventType`, which the parent may edit in the
   form; a re-import brings an older import's null up to `busy`, and a row the import has not marked
   yet falls back to the type `google`). It is never
   uploaded (imports are private) and has no Firestore field. The read stays within the one granted
   scope, `calendar.events.owned.readonly`, and goes through the same `events.list` call with the
   fields added to its `fields` mask. `GoogleCalendarRequestShapeTest` changes with it.
2. Turns all-day events into instants in O's zone: midnight to midnight, the import's 23:59 end read
   as the end of the day (`AllDayEvent`).
3. In busy mode, merges overlapping intervals; in titles mode, cuts titles to 100 characters and
   keeps an interval per event. At most 1,000 intervals are kept, the earliest; when the cap drops
   any, the layer's `windowTo` is the start of the first dropped interval, so the viewer reads "not
   shared after" there rather than "free" (hardening M4).
4. Writes only when the encoded content changed, comparing a hash kept in `SecurePreferences` per
   share. This saves writes; `updatedAt` then still says when it last changed, so V's "updated" line
   reads the share's freshness as "last confirmed" (builder: also keep a light `checkedAt` write at
   most once a day, so a quiet calendar does not look stale).

A narrowing or closing is written by O's phone **in one batch** with the share change: the rewritten
or deleted document goes with it. The read rule covers the gap if O is offline.

### V's phone: what is drawn

`data/availability/AvailabilitySource` is a Firestore listener on the one document of the family on
screen. There is no Room table (as for a professional, item 29): nothing of O's survives the share,
a sign-out or a switch of family. Decoding happens once, in `AvailabilityCodec`.

**On the Calendar:**

- **Header (owner decisions).**
  - **Both headers.** While access is granted, O's avatar joins `FamilyAvatarsAndGear` on Home and on
    the Calendar, first in the row (Claude's call: before the children, so it never scrolls away).
    It takes one of the three slots, and children past it go into "+n" or the scroll sooner.
  - **Calendar.** On the Calendar the avatar is a toggle, ringed in `primary` while the layer is on,
    with a small busy glyph so it is not read as a child; for TalkBack it reads "Lana's calendar,
    on".
  - **Home.** On Home it is a picture; a tap does nothing (Claude's call: Home's avatars open a
    child's photo, and O's photo is not this feature's to open).
  - **A long press removes it** in both headers, after one confirmation ("Remove Lana from the top
    bar? Settings brings it back.").
    - The confirmation is a `ConfirmationDialog`; on the iPhone the system's (`NativeControls`).
    - The same action is offered for TalkBack and VoiceOver.
    - Removing turns the layer off and keeps access as it is.
    - A long press on a child's avatar does nothing new.
  - The row keeps its height and padding (`APP_HEADER_HEIGHT`), so the 24 November ruling holds:
    the row stands still between the two tabs.
- **Day and Week views.** O's busy time is drawn as a narrow column at the trailing edge of each day:
  `surfaceContainerHighest` blocks with a dashed `outline` edge. Each block reads "Busy" or the
  title, with O's name for TalkBack ("Lana: busy 14:00–16:00"). It is never in a parent's hue, and
  it is never draggable or tappable, except for a tap that shows the time.
- **Month view.** A day with busy time gets a short dashed `outline` mark at the **top** edge of the
  tile. The bottom edge is the school-vacation line (MON-13); a hue is ruled out. The cell's
  description adds "Lana busy".
- **Freshness.** Under the grid card's bar, one line while the layer is on:
  "Lana's calendar · updated 3 h ago". It becomes "updated 2 days ago" past 24 h. There are no times
  past `windowTo`.
- **Filter state.** Two booleans per family, kept in `SecurePreferences`, both on once access is
  granted:
  - the layer is on;
  - the avatar is in the header.

  Removing the avatar turns both off. Settings' "Show Lana's calendar" switch turns both on.

**On the event form:** while `isImportant` is on and the layer is readable, the form lists O's
intervals that overlap the event:

- "Lana is busy 14:00–16:00", with the title in open mode;
- "Lana's calendar is not shared after 3 Feb" past `windowTo`;
- nothing when it does not overlap.

It is a warning line (`InlineBanner`, INFO), never a block on Save.

### Asking and answering

- **Settings → Sync,** a new group "Calendars" (Claude's call: it sits beside Google Calendar's row,
  which is what fills O's calendar). It has two rows, both for the family on screen:
  - **"Lana's calendar"**, which reads one of:
    - "Ask for access" — a button, when there is no share;
    - "Waiting for Lana", with a "Withdraw" action;
    - "Busy times" or "Everything", with a show/hide switch (the same state as the header toggle)
      and "Stop" (a delete);
    - "Declined" or "Closed by Lana", with "Ask again" from the eighth day;
    - "Show in the top bar", a switch, while access is granted (Goal 6).
  - **"My calendar for Lana"**, which reads "Not shared", "Busy times only" or "Everything", and
    opens a dialog to narrow, widen or close access. When Lana has asked, the same dialog answers the
    request. "Everything" first shows the titles consent (Goal 3) when O has not agreed to its
    current version.

  The rows appear only in a family with a co-parent.
- **A request is an agreement row in the inbox.** A new `Waiting.calendarShare`, placed by
  `RequestInbox.withAgreements` like `support` and `professionals`:
  - it counts in Home's "N for you" and the Home tab's badge;
  - it is drawn as a compact row ("Pavel asks to see your calendar") that opens the answer sheet,
    with "Everything", "Busy times only", "No" (`AnswerButtons`-style, three answers);
  - the sheet says in one sentence what V will see, and that it can be changed or closed in Settings
    at any time.
- **No pop-up, no chat card.** It is not a co-parenting agreement for the record (Claude's call:
  design item 8 keeps the thread for the parents' own words). A withdrawn request disappears from the
  row.
- **Two client push types** (item 15's four places; the schedule channel):
  - `calendar_share_requested` — V asks; opens Home;
  - `calendar_share_answered` — O grants with a mode or declines; opens Settings → Calendars. The
    mode is a payload field `shareMode`; the push names the answer, never a title.

  A narrowing or closing sends no push (Claude's call): V's layer simply changes, and the Settings row
  says what it is now.

### Ending

- `unpairCoParent` deletes every `calendar_shares` and `availability` document of the ended family.
- `deleteAccountDataImpl` deletes those naming the departing uid, in both directions.
- Sign-out on V's phone keeps nothing, since there is no local copy.
- A family switch moves the listener to the family on screen.

### Legal

The same PR updates:

- **Privacy policy:** a new purpose, "showing your co-parent when you are busy, only if you agree",
  listing the data (times; titles if chosen), the recipient (the co-parent), the legal basis
  (consent, Art. 6(1)(a)), withdrawal (Settings, effective at once) and retention (only while
  shared, rewritten each sync, deleted on closing).
- **ROPA:** a new processing entry.
- **DPIA:** a risk entry — the co-parent learns O's schedule. Mitigations: consent, busy-only by
  choice, other families' events always busy, instant narrowing, no Room copy.
- **DATA-SAFETY.md:** "calendar events: shared with another user, optional".
- **The titles consent** (Goal 3) is named in the policy as the basis for titles mode: explicit
  consent, because a title may reveal health (GDPR Art. 9(2)(a)), recorded with its version.
- **`web/index.html` Google section and the policy's Google paragraph** — only in the PR that turns
  the Google flag on (below), never before: Google Calendar events may be shared with your co-parent,
  as busy times or titles, only if you turn it on. Regenerate `web/`.

### Release: two flags (owner decision)

- `BuildConfig.CALENDAR_SHARING` (`-PCOPLANLY_CALENDAR_SHARING`; on the iPhone `CoplanlyCalendarSharing`)
  turns the feature on for CoPlanly's own private events and other families' commitments. It is on
  in debug, and may be turned on in release once the legal texts above are in.
- `BuildConfig.CALENDAR_SHARING_GOOGLE` (`-PCOPLANLY_CALENDAR_SHARING_GOOGLE`; on the iPhone
  `CoplanlyCalendarSharingGoogle`) adds Google imports to what is published. It is on in debug, off
  in release, until the owner (with counsel) settles whether Google's Limited Use wording and the
  OAuth consent screen need updating or re-verification. With it off, imports are left out of the
  layer entirely, not shown as busy, and the answer sheet does not mention Google.

## Tests

- **Rules** (`firestore-tests/rules/calendar-shares.test.js`):
  - every allowed and refused transition;
  - a stranger and another family refused;
  - a busy-mode document with titles refused;
  - V refused to read after a narrowing until the rewrite;
  - V refused after a delete;
  - V refused once the family has ended;
  - closing keeps the seven-day hold;
  - V cannot delete a declined or closed share;
  - titles mode without a consent version is refused.
- **Pure** (`shared` commonTest):
  - `AvailabilityCodec` round trips;
  - merging, all-day instants across a DST change, titles cut at 100;
  - another family's shared event never titled, and counted only when O created it or it is important;
  - a private event stamped with another family is titled;
  - school-hours imports, waiting and declined events left out;
  - a Google event marked free or declined left out, and Google imports left out with the Google flag off;
  - the 60-day window.
- **Migration 47 → 48** (`events.availability`) through Room itself, as `migration46To47_…` does.
- **Data** (`shared-data`): `AvailabilityPublisher` over a fake Room and `FirestoreClient` — writes
  only on a change, batches the narrowing, publishes nothing without a granted share.
- **Wire contract** for `availability` and `calendar_shares`, with fixtures (item 5).
- **e2e** (`TwoParentAvailabilityTest`): Bob asks, Alice grants busy-only, Bob reads intervals and no
  titles; Alice widens, Bob reads titles; Alice narrows, Bob's read is refused, then gets busy-only;
  Alice's second family's event is busy and untitled; unpair ends both documents; the two pushes are
  read back from `notification_queue`. Coverage entries in `tools/e2e/coverage.json`.
- **Screenshots:** the Day and Week columns, the Month mark, the header with O's avatar, the Settings
  group, the answer sheet and the form warning, over the usual matrix.
- **Device checks** (`DEVICE-CHECKLIST.md` §3.51): two phones; Google imports showing as busy; a
  narrowing seen on the other phone; TalkBack and VoiceOver reading a block.

## Decided by the owner after the builder check (4 December 2026)

1. **The header.** O's avatar is in both headers, a toggle on the Calendar and a picture on Home, and
   a long press removes it, because it may irritate a parent (Goal 6).
2. **Google's free and declined events** are not busy (Goal 2, step 1a).
3. **Titles mode needs a recorded consent** (Goal 3).
4. **Two release flags** (§ Release).

Claude's calls, after the builder check:

- which of another family's events count (Goal 2);
- a private event's title is shared in titles mode, whatever family it was stamped with;
- closing is a state with the same seven-day hold as a "No", and V cannot delete a declined or
  closed share;
- the titles consent lives on O's profile;
- O's avatar comes first in the row.

## Left to the builder

The names of classes and strings, the exact colours and dash pattern within the theme's neutrals,
the dialog's layout, the debounce, and the size caps (2,000 numbers and 100 characters are starting
points; measure a heavy Google calendar's 60 days first).
