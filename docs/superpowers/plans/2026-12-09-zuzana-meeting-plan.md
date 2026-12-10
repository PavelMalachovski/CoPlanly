# Plan: the owner's meeting with Zuzana, 9 December 2026

The owner's handwritten notes, seventeen points, and the owner's answers of the same day. The goal
is a Google Play closed test by Wednesday 16 December 2026, then the App Store. Everything below
goes into that build, the AI agent included (owner decision), so the order is chosen to keep a
shippable build at the end of every step: if the week runs out, what is not done stays behind a
flag or a later update, never half-shipped.

## Decisions taken

| # | Note | Decision |
|---|---|---|
| 1 | The "Pavel must come" push for an important event did not arrive | Investigate as a defect (below). The type itself goes with item 13 |
| 2 | Custom recurrence | Every N days/weeks/months, chosen weekdays, an end (a date or N times), "the n-th weekday of the month" |
| 3 | Remove the event-type icons | Remove them from pills, bars and blocks. Custom types keep their name |
| 4 | Disconnecting the school should remove its block | Disconnecting a school connection deletes (tombstones) every event that connection imported, today and later, through its ledger |
| 5 | Reminders that know the event type (doctor → insurance card, skates → helmet) | A checklist per event type, offered in the reminder's text. Built-in suggestions for doctor and sport, editable |
| 6–9 | What we sell: the AI agent, "CoPlanly assistant" | A full agent with voice: answers about the schedule and its history, proposes swaps and plans, creates events. Everything it would write is shown to the parent and sent by the parent's tap. Included in the subscription, with a daily limit |
| 10 | Hatching for private events in month view | **Open**: to be shown to Zuzana as two pictures first (hatching now means "waiting for an answer") |
| 11 | A large event cannot be moved | Investigate as a defect (multi-day bars and long blocks are not draggable) |
| 12 | The other parent's events in their colour | An event is drawn in the colour of the parent who created it. The day's wash still follows custody |
| 13 | Every event the other parent adds must be accepted or declined; drop "important" | Every shared (non-private) event waits for the other parent's answer, on any day. The important flag leaves the form and the rules stop landing on it |
| 14 | "Máte dotaz? Pište nám na coplanly@gmail.com" | A row in Settings → Account and a line on the sign-in screen, five languages; also the Play listing's contact |
| 15 | Publish on Google Play | Closed test on the owner's current personal account by Wednesday. Production needs 12 testers for 14 days on a personal account, or an organisation account |
| 16 | We go through the company Alamar P.M. | The controller in the privacy policy and the terms. **Its legal name, IČO and seat are needed from the owner**: the registers searched did not list it |
| 17 | 30 days free, then 149 Kč a month, 1,490 Kč a year | Trial 30 days for families paired from the release on. Families already in their trial keep the end they were given |

## Order of work

Each step ends with CI green on the draft pull request.

1. **Small and certain** (Day 1): item 3, item 14, item 17 (`TRIAL_MILLIS` in `functions/billing.js`
   and `EntitlementRule`, its fixture, the terms and the trial pushes' wording, which name no
   number of days), item 12 (the pill, bar and block colour from `createdByFirebaseUid` through
   `ParentNames`, the slot of the creator; the friend and imported events unchanged).
2. **Item 13 with item 1** (Day 2): `EventAcceptanceTransition.required` answers for every shared
   event created by a paired parent; `isImportant` stays a stored field that nothing writes or
   reads (older builds still send it; the rule keeps admitting it), the form loses its switch, the
   `event_important` push type stays in the four places for older builds. Item 1 is then the
   event request's push: check that it is queued for the right uid, carries `familyId`, and that
   the phone posts it (token, channel, `PushNotifier`). Two-parent e2e test updated.
3. **Item 11 and item 4** (Day 2–3): the drag of a multi-day bar and of a long block; the school
   disconnect's clean-up through `SchoolConnectionStore`'s ledger and the event use cases
   (`announce = false`), never by absence.
4. **Item 2** (Day 3): the recurrence model and `RecurrenceExpander` (an RRULE subset: FREQ,
   INTERVAL, BYDAY with an ordinal, UNTIL, COUNT), stored so an older build reads a rule it does not
   know as "does not repeat" rather than misreading it; the wire fixture; the form's "Custom" sheet.
5. **The AI agent** (Day 3–6), behind `BuildConfig.AI_AGENT` until it passes the device check:
   - Server: an `aiAgent` callable beside `aiAssist` in `europe-west3`, Claude on Vertex AI (EU
     region), with tools the server runs itself against the caller's own family, never the client's
     word: the custody schedule for a date range (swaps, seasonal and history layers through the
     ported resolver), events in a range, requests and their history, the co-parent's busy time
     only when calendar sharing is granted (item 53), and three write proposals (a swap, an event, a
     seasonal layer) returned as drafts, never written.
   - App: a "CoPlanly assistant" screen from Home and the Calendar header, text and on-device voice
     (the existing dictation, item 28), the drafts shown as cards the parent sends through the
     ordinary paths (so every rule, clock and push applies).
   - Consent (new `AI_CONSENT_VERSION`), the daily limit in `ai_usage`, nothing logged but numbers,
     the subscription gate.
   - Legal: DPIA R17 rewritten for the agent's scope, ROPA P15, the privacy policy's AI section,
     Data safety.
6. **Release** (Day 6–7): signing, `versionCode`, the Play listing in five languages with the
   contact address, Data safety, the hosted privacy policy and terms, closed test track.

## What the owner does

- Vertex AI: enable the API in the Firebase project, enable a Claude model in Model Garden in an EU
  region, set `AI_ENABLED`, `AI_MODEL`, `AI_VERTEX_REGION` in `functions/.env` (steps in
  `functions/README.md`, "AI assist").
- Alamar P.M.'s legal name, IČO and seat; the Play developer account moved to the company
  (D-U-N-S) when production follows; the upload key.
- Show Zuzana the two designs for item 10.

## Risks said plainly

- A full agent with write proposals and voice in a week is the largest item; it is the one that
  stays behind its flag if it is not ready, rather than delaying the closed test.
- Item 13 is decided at create on the creating phone: an older build still lands an event on its
  own day without asking. Testers update both phones.
