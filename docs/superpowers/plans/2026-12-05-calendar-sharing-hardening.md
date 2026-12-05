# Calendar sharing hardening (M2–M9) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Fix the eight deferred findings M2–M9 of the MON-26 final review, so that a co-parent's shared calendar never ends silently, never claims more than it covers, never shows a share that ended, and stays off in a build whose flag is off.

**Architecture:** The changes are small and live in the places the research names: the server's unpair and accept transactions, the `:shared` codec and sources, the `shared-data` publisher and import, the `shared-ui` viewer source and calendar line, and both platforms' push paths. The wire format and the rules stay as they are.

**Tech Stack:** Kotlin Multiplatform (`:shared`, `:shared-data`, `:shared-ui`, `:push-wording`), Compose Multiplatform, Cloud Functions (Node, mocha), Swift (iOS notification extension).

**Spec:** `docs/superpowers/specs/2026-12-05-calendar-sharing-hardening-design.md`. Its "Decisions" section binds; each finding's research section (`### M<n>`) has the file:line citations, the root cause, the fix and the tests. The feature's own spec is `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`, and CLAUDE.md item 53 holds its eight rules.

## Global Constraints

- No Gradle in this environment. Implementers run the local Node suites (`cd functions && npm test && npm run lint`, `cd firestore-tests && npm test` when rules are touched, `node tools/check-invariants.js`, `node --test tools/test/*.test.js`). The Kotlin compile and the JVM, iOS and emulator tests are proven by CI on the PR.
- Every new user-facing string goes into all five locales of its `shared-ui/src/commonMain/composeResources/values*/` file in the same commit. Follow the "Localization" rules in CLAUDE.md, including check 7 of `tools/check-invariants.js` (`'` for an apostrophe, no `%%` beside arguments, and so on).
- A backticked test name in commonTest may contain no comma and no parentheses (Kotlin/Native).
- No model id and no email address in any repository content. Conventional Commits. End every commit with the session's trailer lines.
- Item 53's eight rules stand. In particular, nothing of this writes `events`, and a layer that cannot be read is `Unavailable`, never the last intervals read.
- Docs move with code (Legal item 1): CLAUDE.md item 53, the feature spec and, where the research says so, `docs/legal/*`. Regenerate `web/privacy/` when `PRIVACY-POLICY.md` changes (`web/README.md`).
- A screenshot test that changes needs new baselines from the Regenerate workflow. Touch `.github/regenerate-request` in the task that changes the rendered UI, and say so in the report.

## Review Focus

1. A transient Firestore failure: the layer must come back by itself, with no restart of the app, and the screens must say it cannot be read rather than show nothing (M2).
2. A layer whose interval cap cut it short: the grid must say where sharing ends, never draw "free" past it (M3 + M4).
3. A Google-imported event whose type the parent edited, with the Google flag off: it must still be left out (M5).
4. Re-pairing the same two parents after an unpair whose cleanup failed: no share, no layer and no titles from before may come back (M8).
5. A release build, flag off, receiving a calendar-share push: no notification on either platform, and a tap opens nothing (M7).

---

### Task 1: The end of sharing is atomic on the server (M8)

**Files:** `functions/index.js` (unpair and accept transactions), `functions/test/` (the unpair and accept suites).

Implement the spec's `### M8` section. Inside the unpair transaction, delete by id `calendar_shares/{familyId}__{uid}` and `availability/{familyId}__{uid}` for both parents. Inside the accept transaction, delete the same four documents for the family being formed, so leftovers from an earlier failed cleanup die too. Tests:
- unpair deletes all four in the same commit;
- a re-pair after a stale share was planted leaves none of the four;
- an unpair whose transaction fails deletes nothing (no half state).

Update CLAUDE.md item 53's "It ends with the family" bullet if its wording changes.

- [ ] Write the failing tests, then watch them fail
- [ ] Implement, then run `cd functions && npm test && npm run lint`
- [ ] Commit

### Task 2: The publisher claims only what it covers and knows a Google import by its mark (M4, M5, M6 doc)

**Files:** `:shared` `AvailabilityCodec`, `AvailabilitySources` (and its candidate type); `shared-data` `AvailabilityPublisher`, `CalendarSyncRepository` (import writes `events.availability`); their tests; CLAUDE.md item 53 and the feature spec.

Implement the spec's `### M4`, `### M5` and `### M6` sections under the Decisions.
- **M4:** the codec reports where coverage really ends (the start of the first interval it dropped), and the publisher writes that as `windowTo`.
- **M5:** a candidate is a Google import when its `availability` is `busy` or `free`, whatever its `eventType`. Every import path writes that column, and a re-import keeps it.
- **M6:** documentation only. Item 53 and the spec say that a private event with no creator stamp never counts, and why (item 16).

Tests:
- a layer over the cap has `windowTo` equal to the first dropped interval's start, and a layer under the cap keeps the 60-day end;
- an import whose `eventType` was edited is still left out with the Google flag off, and still free or declined-aware with it on;
- every import write sets the column.

- [ ] Write the failing tests
- [ ] Implement
- [ ] Update the docs
- [ ] Commit

### Task 3: The viewer recovers by itself and says when it cannot see, or sees no further (M2, M3)

**Files:**
- `shared-ui`: `AvailabilitySource` (outer restart), `CoParentCalendarSource`/`CoParentLayer`, the event form's conflict model (`CoParentFormCalendar`, `conflictFor`), `CoParentCalendarLine` and `CalendarScreen`;
- one new string in five locales;
- tests and screenshot tests;
- `.github/regenerate-request`.

Implement the spec's `### M2` and `### M3` sections under the Decisions.
- **M2:** an outer restart loop like `ChatMirror`'s (CQ-8) brings the listener back after the bounded retries give up. While the layer is unreadable, the co-parent's avatar stays, and the calendar line and the form say the calendar cannot be loaded right now (the one new string).
- **M3:** the layer carries its `windowTo`. When the screen shows days past it, a line says sharing does not reach those days (reusing `coparent_conflict_not_shared`), and no busy time is drawn there.

The line shows one sentence at a time (unreadable means no window). Tests:
- the source restarts after give-up and emits the layer again;
- an unreadable layer keeps the avatar and produces the unreadable cue;
- a month past `windowTo` produces the window cue;
- the form's conflict for a time past the window is "not shared".

- [ ] Write the failing tests
- [ ] Implement
- [ ] Add the strings ×5 and touch `.github/regenerate-request`
- [ ] Commit

### Task 4: The viewer forgets a closed share's titles (M9)

**Files:** `shared-data` `CalendarShareStore` (`purgeLayerCopy`), `shared-ui` `CoParentCalendarSource` (the trigger), their tests, and `docs/legal/PRIVACY-POLICY.md` with `web/privacy/` if the disclosure's wording changes.

Implement the spec's `### M9` section under the Decisions. Once a server read confirms the share is `CLOSED`, the viewer's phone deletes the layer document, once per decision (keyed on `decidedAt`). That delete overwrites the offline cache. A refused or failed delete is logged and never retried in a loop. There is no unpair hook.

Tests:
- `CLOSED` from the server triggers exactly one purge per decision;
- a cached (non-server) `CLOSED` triggers none;
- a failure is swallowed and logged.

- [ ] Write the failing tests
- [ ] Implement
- [ ] Update the docs
- [ ] Commit

### Task 5: A build whose flag is off shows no calendar-share push, on either platform (M7)

**Files:**
- Android: `PushNotifier` (or the routing it uses);
- iPhone: `:push-wording` `wordPushFrom`/`ExtensionEntry`, `iosApp/CoPlanlyNotifications/Info.plist`, `iosApp/project.yml` (the extension target's `COPLANLY_CALENDAR_SHARING` per config), `presentation/LaunchLinks.forPush` and `IosApp.openPush`;
- tests: `PushWordingTest`/`ExtensionEntryTest`, a `LaunchLinks` test, and the Android notifier's unit test where one exists.

Implement the spec's `### M7` section, with no server switch.
- **Android:** with `BuildConfig.CALENDAR_SHARING` false, the two types are dropped before a notification is built. Any sync the push triggers may still run.
- **iPhone:** the extension reads its own `CoplanlyCalendarSharing` key and, when it is off, does not word the two types. iOS then shows the neutral fallback; the spec says why that is acceptable. `LaunchLinks.forPush` opens nothing for them when the flag is off.

Keep `androidTest/.../PushNotificationTest` passing: it runs a debug build, where the flag is on. Tests:
- the wording returns null for both types with the flag off, and the text it gives today with it on;
- `LaunchLinks` arms nothing with the flag off.

- [ ] Write the failing tests
- [ ] Implement
- [ ] Commit
