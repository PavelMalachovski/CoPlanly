# Trial-ending notifications — design

Status: approved approach (owner, 4 December 2026); short design for a small change.
Builds on `2026-12-03-family-subscription-design.md` (MON-11) and CLAUDE.md item 52.

## Intent

A family's 14 free days end at a moment set by the pairing, and today the only warning is Home's
banner three days before, which a parent sees only by opening the app. The owner wants both parents
told by a push, so the end never comes as a surprise and they can subscribe before creating and
changing lock.

## Goals

- Two pushes per family, each to both parents, each sent once:
  1. **three days before** (at most three and more than one left) — "Free period ends in a few
     days" / "Your family's free period ends on <weekday, date, time>. Reading, the chat and
     answering stay free." (worded like `billing_banner_trial_ending`);
  2. **on the last day** (at most a day left) — "Free period ends within a day" / "… ends on <…>. …;
     creating and changing need a subscription", so a parent can still subscribe before the lock.
  The end is said on each phone's own clock, from `endsAt`; never "in 3 days" or "today" (review
  finding, 4 December 2026: a daily sweep sends with two to three days left, and a night pairing's
  end falls on the next calendar day).
- A tap opens the subscription screen on the family the push names.
- Calm wording, no urgency words (the project avoids pressure: CLAUDE.md design item 21).

## Non-goals

- No push after the lock, no repeated reminders, no e-mail.
- No per-parent local time (owner chose approach A; B is a later option).
- No iPhone purchase flow (iPhone billing is still `NoStoreBilling`); the iPhone still receives and
  words the push, and its tap opens the subscription screen, which explains the state.

## Anti-goals

- A push to a comped family (testers), a subscribed family, a solo parent or an ended family.
- A push while billing is off (`BILLING_ENABLED`), or the same stage twice.
- A sentence written by a client: the type is server-only, like `request_reminder`.

## Approaches

- **A. A daily schedule at 08:00 UTC** (chosen): one scheduled function, 09:00 in Prague in winter,
  10–11 in Kyiv and Moscow. Simple; "in 3 days" means between two and three days, since the trial's
  end time follows the pairing moment.
- B. Hourly, in each parent's own morning (`users/{uid}.timeZone`): more precise for a parent abroad,
  more code and a fallback for profiles with no zone. Left as a later step.
- C. One Cloud Task per family: no such infrastructure in the project, no gain over B. Dropped.

## Design

- **Server** (`functions/billing.js` for the pure decision, `functions/index.js` for the sweep):
  `trialNoticeDue(billingDoc, nowMillis)` answers `soon`, `today` or nothing:
  - only while `evaluate(...)` says `trial` (so not comped, not subscribed, not locked);
  - `today` when `trialEndsAt − now ≤ 24 h`; `soon` when `≤ 3 days` and more than 24 h;
  - not a stage already recorded in `family_billing.trialNotices` (`{soon, today}`, epoch millis,
    server-written; `recomputeFamilyBillingImpl` updates other fields and leaves it);
  - a family that is already inside the last day when first seen gets `today` only.
  `sweepTrialNoticesImpl(db, nowMillis)` reads the billing documents whose `trialEndsAt` lies in
  `(now, now + 3 days]`, checks the family is live (both parents' profiles name each other, as the
  other billing paths do), and in one transaction per family records the stage and queues
  `notification_queue/srv_<type>_<familyId>_<uid>` for each parent with a push token
  (a parent without one gets nothing; the stage is still recorded). A family whose step fails is
  logged and the sweep goes on. Scheduled as
  `sweepTrialNotices` at `0 8 * * *` UTC; does nothing while billing is off. An emulator-only
  `sweepTrialNoticesOnEmulator` (`atMillis`) runs it for the e2e test, as
  `sweepRequestClocksOnEmulator` does.
- **Push types `trial_ending_soon` and `trial_ends_today`** (ruling: two types rather than one with a
  `stage` field, so a frame stays per type and an unknown stage cannot happen), each with `familyId`
  and `endsAt` (epoch millis as text, worded like `answerBy`), in the four places item 15 names: `PushPayload` (server-only, so absent from the rules' client allow-list),
  `PushWording.PUSH_TEXT`, the five `push_strings.xml`, and `push-keys.txt`. Channel: money.
  Destination: a new `PushDestination.SUBSCRIPTION` (`"subscription"`), opening
  `Screen.Subscription` after the family switch (`MainActivity` and `LaunchLinks.forPush`), pushed
  on the selected tab like the other detail screens a push opens (child records, professionals).
  A notice without a readable `endsAt` is worded as nothing (dropped), never guessed.
- **Tests**: the decision in `functions/test/` (each stage, comped, subscribed, locked, already sent,
  no token, ended family, billing off); `PushRoutingTest`, `PushWordingGoldenTest`/the wording tests
  in five languages; an e2e case in `FamilyBillingTest` (both parents get `trial_ending_soon` once, then
  `trial_ends_today` once, with `endsAt`, read back from `notification_queue`), and `tools/e2e/coverage.json`.
- **Docs**: CLAUDE.md item 52, privacy policy (no new data; the push is a notice about the service),
  `DEVICE-CHECKLIST` §3.50 (the two pushes on a phone), ROADMAP MON-11.

## Left to the builder

Exact English wording within the lines above and its four translations; test names; whether the
decision lives in `billing.js` or a new `trial-notices.js`.
