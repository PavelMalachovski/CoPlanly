# Trial-ending notifications Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Both parents of a family in its free trial get a push three days before the trial ends and one on its last day.

**Architecture:** A daily scheduled Cloud Function (08:00 UTC) decides, per family billing document, which notice is due and queues server-only pushes in `notification_queue`; the phones word them through `:push-wording` and open the subscription screen on tap.

**Tech Stack:** Cloud Functions v1 (Node, mocha), Kotlin Multiplatform (`:push-wording`, `:shared-data`, `:shared-ui`), Compose Multiplatform resources, Android instrumented e2e on the Firebase emulators.

**Spec:** `docs/superpowers/specs/2026-12-04-trial-ending-notifications-design.md`

## Global Constraints

- Two **server-only** push types, `trial_ending_soon` and `trial_ends_today` (ruling below), each with `familyId`; never in `PushPayload.CLIENT_TYPES` nor the rules' `isClientPushType`.
- Sent only while `BILLING_ENABLED`, only for a family `billing.evaluate(...)` calls `trial`, only for a live family (`liveFamily`), each stage once per family (`family_billing.trialNotices.{soon,today}`, epoch millis).
- `soon` when `1 day < trialEndsAt − now ≤ 3 days`; `today` when `0 < trialEndsAt − now ≤ 1 day`; a family first seen inside the last day gets `today` only.
- Queue doc id `srv_<type>_<familyId>` per parent: `srv_<type>_<familyId>_<uid>`; a parent without `fcmToken` gets nothing, the stage is still recorded.
- Schedule `0 8 * * *`, `timeZone('UTC')`, region through `regional`.
- Channel: money. Destination: new `PushDestination.SUBSCRIPTION("subscription")` → `Screen.Subscription.route` over the Family tab.
- Wording names nobody (names are never declined in cs/ru/uk); calm, no urgency words; every new string in all five locales; keys added to `push-wording/push-keys.txt` and `app/src/main/res/raw/card_push_keep.xml`.

**Ruling:** two types instead of one type with a `stage` field — `PushWording` frames are per type, so a `stage` field would need new `BodyArgs` logic; two types keep "a type, never a sentence" and an unknown stage impossible. Cost if wrong: two more entries in each of the four places.

## Review Focus

1. A comped or subscribed family whose trial window is open: no push (test in Task 1).
2. A sweep that runs twice in a day (retry, manual run): no second push (Task 1, `already sent`).
3. An ended family (unpaired inside the window): no push (Task 1).
4. Billing off: the sweep queues nothing even for a family in the window (Task 1).
5. A tap while signed in to another account: dropped by the existing `targetUserId` check — no new code; the iPhone extension likewise (no test needed beyond the existing ones).

---

### Task 1: The server sweep

**Files:**
- Create: `functions/trial-notices.js`
- Modify: `functions/index.js` (schedule `sweepTrialNotices`, emulator-only `sweepTrialNoticesOnEmulator`)
- Test: `functions/test/trial-notices.test.js`

**Interfaces:**
- Produces: `trialNoticeDue(doc, nowMillis) -> 'soon' | 'today' | null` (doc is the `family_billing` data), `sweepTrialNoticesImpl(db, nowMillis, {liveFamily}) -> Promise<{soon, today, skipped}>`, constants `PUSH_SOON = 'trial_ending_soon'`, `PUSH_TODAY = 'trial_ends_today'`.

- [ ] **Step 1: Write the failing tests** — `trialNoticeDue`: 2.5 days left → `soon`; 12 h left → `today`; 4 days left → null; ended → null; comped → null; active subscription → null; `trialNotices.soon` set and 2 days left → null; `trialNotices.today` set and 12 h left → null; `trialNotices.soon` set and 12 h left → `today`. `sweepTrialNoticesImpl` on an in-memory/emulated db (follow `billing-family.test.js`'s fake): queues one doc per parent with a token, `{targetUserId, data: {type, familyId}, status: 'pending'}`; records `trialNotices.soon`; second run queues nothing; a parent without `fcmToken` gets nothing but the stage is recorded; a family `liveFamily` rejects gets nothing and no record.
- [ ] **Step 2: Run** `cd functions && npx mocha test/trial-notices.test.js` — Expected: FAIL (module missing).
- [ ] **Step 3: Implement** in `functions/trial-notices.js`: the query `family_billing.where('trialEndsAt', '>', now).where('trialEndsAt', '<=', now + 3 days)`, per family a transaction that re-reads the doc and `trialNoticeDue`, reads both profiles' `fcmToken`, sets the queue docs and `trialNotices.<stage>`. Wire the schedule (returns early unless `billingEnabled()`) and the emulator export (`atMillis`) in `index.js`.
- [ ] **Step 4: Run** `cd functions && npm test && npm run lint` — Expected: all pass, lint clean.
- [ ] **Step 5: Commit** `feat(billing): tell both parents before the free period ends`.

### Task 2: The push types on the phones

**Files:**
- Modify: `shared-data/.../data/remote/firebase/PushPayload.kt` (two consts in the server-only section), `PushDestination.kt` (`SUBSCRIPTION`, `forType`), `app/.../data/remote/firebase/PushRouting.kt` (channel `MONEY`), `push-wording/.../PushWording.kt` (two `PUSH_TEXT` entries, `BodyArgs.NONE`), `shared-ui/.../composeResources/values*/push_strings.xml` (four keys × five locales), `push-wording/push-keys.txt`, `app/src/main/res/raw/card_push_keep.xml`, `shared-ui/.../navigation/NavGraph.kt` (`PushDestinationEffect`), `shared-ui/src/iosMain/.../ios/shell/NativeShell.kt`
- Test: `app/src/test/.../PushRoutingTest.kt`, `push-wording/src/commonTest/.../PushWordingTest.kt`, `PushWordingGoldenTest.NEWER_THAN_THE_MOVE`

**Interfaces:**
- Consumes: the type strings of Task 1.
- Produces: `PushPayload.TRIAL_ENDING_SOON`, `PushPayload.TRIAL_ENDS_TODAY`, `PushDestination.SUBSCRIPTION`.

Wording (EN; cs/de/ru/uk in the same sense):
- `push_trial_ending_soon_title` "Free period ends in 3 days"; `_body` "Your family's free period ends in 3 days. Reading, the chat and answering stay free."
- `push_trial_ends_today_title` "Free period ends today"; `_body` "Your family's free period ends today. Reading, the chat and answering stay free; creating and changing need a subscription."

- [ ] **Step 1: Tests** — `PushRoutingTest`: both types → `SUBSCRIPTION`, `MONEY`, worded, not client types. `PushWordingTest`: both compose to their keys with no arguments. Golden test: both in `NEWER_THAN_THE_MOVE`.
- [ ] **Step 2: Implement** the files listed; `node tools/check-invariants.js` and `node --test tools/test/*.test.js` pass locally.
- [ ] **Step 3: Commit** `feat(billing): word the trial notices and open the subscription screen`.

### Task 3: Two parents on the emulators, and the docs

**Files:**
- Modify: `app/src/androidTest/.../e2e/FamilyBillingTest.kt`, `tools/e2e/coverage.json`, `CLAUDE.md` (item 52), `docs/DEVICE-CHECKLIST.md` §3.50, `docs/ROADMAP.md` MON-11

- [ ] **Step 1:** `FamilyBillingTest#bothParentsAreToldBeforeTheTrialEnds`: pair, call `sweepTrialNoticesOnEmulator` at `trialEndsAt − 2 days` → each parent has one `trial_ending_soon` (`awaitQueuedPush`), a second call adds none; at `trialEndsAt − 6 h` → each has one `trial_ends_today`.
- [ ] **Step 2:** coverage entries for both types naming that test, checklist `3.50`; `node tools/check-e2e-coverage.js` passes.
- [ ] **Step 3:** docs; commit `test(billing): the trial notices on two phones` and push.
