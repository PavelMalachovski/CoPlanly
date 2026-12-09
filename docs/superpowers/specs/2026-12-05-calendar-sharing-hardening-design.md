# Calendar sharing hardening: the final review's M2–M9 (design)

The final review of MON-26 (co-parent calendar sharing, `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`, CLAUDE.md item 53) deferred eight minor findings, M2–M9. The owner asked on 5 December 2026 to fix them, through subagents. This note is the research behind the fixes, read against the code at `4fe268ab`, with the decisions taken.

## Decisions (controller rulings, 5 December 2026)

- **M6: accept and document.** A private event with no creator stamp keeps not counting. Item 16 makes that deliberate: on a phone older than the account-switch guard, such a row may belong to another account. Counting it could publish another person's busy time. The limitation goes into CLAUDE.md item 53 and the spec.
- **M5: reuse `events.availability`.** Every Google import writes `busy` or `free` there, and nothing else writes it. That column is the import marker, never `eventType`. No schema bump.
- **M7: client-side gating only, no server switch.** In a release build nothing sends the two calendar-share pushes, because the flag hides the feature that queues them. Only a debug build can, and the phones dropping the pushes is enough. A server switch is code for a case that does not occur.
- **M2: keep the co-parent's avatar** while the layer is temporarily unreadable, and say why on the calendar line and in the event form.
- **M9: the viewer purges its cached copy** of the layer once a server read confirms the share is closed. The policy keeps its disclosure. There is no unpair hook: unpair deletes the layer on the server, and the viewer's listener then sees the deletion.

## Research

### M2: the availability listener gives up after 8 reconnects; the form goes silent and the calendar drops the layer without saying why

**Real: yes, and the silence starts on the *first* failure, not only after the 8th.**

- `shared-data/src/commonMain/kotlin/com/coparently/app/data/availability/AvailabilitySource.kt:106-125`:
  `reconnecting()` emits `failed` at once on each failure, retries up to `MAX_RECONNECT_ATTEMPTS = 8` (line 133),
  then `giveUp` emits `failed` and the flow **completes**.
  - Layer (line 92-96): `failed = AvailabilityLayer.Unreadable`.
  - Share (line 83-86): `failed = null`, so a failed share listener reads as "no share".
- `shared-ui/.../presentation/common/CoParentCalendar.kt:379-392`: `stateOf` uses `flatMapLatest` over the share and
  `combine(observeLayer(ours), switches(...))`.
  - Once the layer flow completes, `combine` keeps the last `Unreadable` alive, because `switchChanges` never
    completes. The state stays `Unavailable` until the share document itself changes. Nothing re-attaches.
  - Once the share flow gives up, its last inner value is `flowOf(None)`, and the state stays `None`.
- The class KDoc (`AvailabilitySource.kt:66-71`) says "a caller attaches a fresh one whenever the share it follows
  changes". That is the only restart path. Unlike `ChatMirror` (`data/chat/ChatMirror.kt:173-189`, the
  CQ-8 outer `supervise` loop with `RESTART_DELAY_MILLIS` = 5 min, line 204), there is no outer supervisor.
- **The UI says nothing about `Unavailable`:**
  - `coParentLayerOf` (`CoParentHeaderViewModel.kt:116-127`) and `coParentHeaderOf` (`:90-95`) return null for
    anything but `Granted`. The grid draws no layer, and `CoParentCalendarLine` is drawn only while `coParentBusy != null`
    (`calendar/CalendarScreen.kt:954-960`). So the line disappears too, and so does the co-parent's avatar in both
    headers. The avatar also flickers out on every transient failure.
  - `coParentFormOf` (`:147-152`) requires `Granted` and `CoParentFormCalendar.state` is typed `Granted`, so
    `ImportantEventCoParentWarning` draws nothing (`event/CoParentConflict.kt:133`).
  - Only Settings maps `Unavailable` to a row (`availability/CalendarSharingRows.kt:127`, shown as Granted).

**Root cause.** The bounded inner retry was copied from `MessageRepositoryImpl.reconnecting()`, but the outer
restart that `ChatMirror` adds was not. The `Unavailable` state was modelled, but no screen renders it.

**Smallest correct fix.**

1. **Outer restart, in the data layer** (it keeps the CQ-8 shape: a bounded fast inner retry, then a slow,
   unbounded outer loop):
   - In `AvailabilitySource`, wrap both public flows in a private
     `supervised(what: String, attach: () -> Flow<T>): Flow<T> = flow { while (currentCoroutineContext().isActive) { emitAll(attach()); logger.w(...); delay(RESTART_DELAY_MILLIS) } }`.
   - Add `companion const val RESTART_DELAY_MILLIS = 5L * 60 * 1000`, the same as `ChatMirror`, with the same KDoc
     reasoning.
   - `observeLayer(share)` becomes `supervised(LAYER) { firestore.observe(layerPath(share)).map{…}.distinctUntilChanged().reconnecting(LAYER, Unreadable) }`.
     `observeShare` gets the same wrapper.
   - `delay` runs on the collector's dispatcher, so `runTest` drives it virtually. No constructor seam is needed, and
     Koin's `singleOf(::AvailabilitySource)` is unchanged.
   - A Firestore snapshot flow never completes on its own, so the inner flow completes only on give-up.
   - **Do not** make the inner retry unbounded (CLAUDE.md, CQ-8 entry).
   - Update the class KDoc's third "not to undo" bullet.
2. **Say why, on both screens** (shared with M3, see "Interactions"):
   - `CoParentLayer` (`CoParentHeaderViewModel.kt:104`) gains `readable: Boolean` and `windowToMillis: Long?` (the
     latter for M3). `coParentLayerOf` also answers for `CoParentCalendarState.Unavailable` while `layerOn`, with
     `intervals = emptyList(), readable = false`. The grid then draws no blocks, but the line stays.
   - `CoParentCalendarLine` (`calendar/components/CalendarMonthBar.kt:147`) takes `readable` and shows a new string
     when it is false: "Lana's calendar can't be loaded right now".
   - `CoParentFormCalendar.state` widens from `Granted` to `CoParentCalendarState`, and `coParentFormOf` admits
     `Unavailable`.
   - `conflictFor` (`CoParentConflict.kt:70`) answers a new `CoParentConflict.Unavailable` for `Unavailable` state.
     `CoParentConflictBanner` words it with the same new string, so the form never reads as free.
   - Header: let `coParentHeaderOf` also accept `Unavailable` (it carries `inHeader`/`layerOn`), so the avatar does
     not vanish on a blip. See the owner decision below.

**Tests.**
- `shared-data/src/commonTest/.../data/availability/AvailabilitySourceTest.kt`:
  - Rewrite `aListenerThatKeepsFailingGivesUpUnreadableAfterABoundedNumberOfAttempts` (line 159). It collects
    `toList()`, which would now spin forever on the virtual clock. Use `take(n)` or `backgroundScope` with
    `advanceTimeBy`.
  - Assert that exactly `1 + 8` listeners attach before `RESTART_DELAY_MILLIS`, and that a 10th attaches after
    it.
  - Add a case where a listener that heals after the restart emits `Read`.
  - Do the same for `aShareListenerThatFailsReadsAsNoShare` (line 177).
- `shared-ui/src/commonTest/.../presentation/common/CoParentHeaderTest.kt`: `coParentLayerOf(Unavailable(layerOn = true))`
  is non-null with `readable = false`, and `layerOn = false` gives null. Update `coParentFormOf` and `coParentHeaderOf`
  likewise.
- `shared-ui/src/commonTest/.../presentation/event/CoParentConflictTest.kt`: `conflictFor(…, Unavailable)` gives
  `CoParentConflict.Unavailable`.
- `shared-ui/src/androidHostTest/.../common/CoParentCalendarSourceTest.kt`: a fake whose layer flow gives up and then
  emits `Read` after the restart reaches `Granted` again without the share changing.
- Screenshots: the calendar header line in its unavailable variant, which needs a Regenerate run.

**Owner decision.** Should the header avatar stay while the layer is temporarily unreadable? Proposed default: yes,
it stays and the line explains. The design text says the avatar shows "while access is granted", and access is still
granted.

**Touches.**
- Strings: one new string, `coparent_calendar_unavailable`, in `calendar_strings.xml` ×5 locales. Use the typographic
  ’ as the neighbouring keys do, or `'`.
- Wire format, rules, legal docs: none.
- iPhone: none beyond the shared UI, which renders the same code.

---

### M3: past the 60-day window the calendar draws no busy time and gives no cue that the window ended

**Real: yes.**
- `AvailabilityLayer.Read.windowToMillis` reaches `CoParentCalendarState.Granted.windowToMillis`
  (`CoParentCalendar.kt:244, 416`).
- `CoParentLayer` (`CoParentHeaderViewModel.kt:104-108`) drops it. Only the event form uses it
  (`CoParentConflict.kt:82, 89`).
- `CoParentCalendarLine` (`CalendarMonthBar.kt:147-163`) says only "updated N ago". Months, weeks and days after
  `windowTo` look free.
- The spec's own Freshness bullet (design md, about line 286: "There are no times past `windowTo`") implies a cue,
  and the event-form wording already exists.

**Root cause.** `windowToMillis` was not carried into the calendar's model.

**Smallest correct fix.**
- Add `windowToMillis` to `CoParentLayer`, filled from `Granted`.
- In `CalendarScreen`, compute the last day the view shows. For Month, use the end of `queryRangeFor()` (CLAUDE.md
  item 6: extend it, don't inline). For Week and Day, use the anchor's end. Pass it to `CoParentCalendarLine` as
  `shownUntil: LocalDate`.
- Add a pure helper `notSharedAfter(windowToMillis: Long?, shownUntil: LocalDate, zone: TimeZone): LocalDate?` beside
  the line. It answers `lastSharedDay(window)` when that day is before `shownUntil`, else null.
  - Reuse `lastSharedDay`, which is `internal` in `presentation/event/CoParentConflict.kt:210`. It can be moved to
    `presentation/common/CoParentCalendar.kt`; both are in the same module.
- When the helper answers a day, the line gets a second sentence reusing the existing string
  `coparent_conflict_not_shared` ("%1$s's calendar is not shared after %2$s", `event_strings.xml:115`), with the same
  `dMMM` skeleton. **No new string.**
- Month cells past the window keep drawing nothing.
  - A dimmed or hatched tile was rejected: it would add a fill competing with `DayCellFills` (design item 10), and
    the grid's single line is the established cue.

**Tests.**
- `shared-ui/src/commonTest/.../calendar/components/` (new `CoParentCalendarLineTest`, or in `CoParentHeaderTest`):
  - `notSharedAfter(window, shownUntil)` is null when the view ends inside the window.
  - The last covered day is the day before the exclusive midnight end, checked at UTC+14 and UTC−11 as
    `lastSharedDay` does.
- `CoParentHeaderTest`: `windowToMillis` is carried.
- Screenshot variant: the month after the window, which needs Regenerate.

**Owner decision.** None. Optional: whether the cue should say "not shared after" or "shared until". Reusing the
design's own event-form wording is the default.

**Touches.** No strings (reuse), no wire format, rules or legal docs. The iPhone gets it through the shared UI.

---

### M4: a layer cut at 1,000 intervals still claims to cover 60 days

**Real: yes.**
- `shared/src/commonMain/.../domain/availability/AvailabilityCodec.kt:34-48`: `encode` keeps the earliest
  `MAX_NUMBERS / 2 = 1000` intervals. In busy mode it keeps them after merging (line 39), in titles mode before
  (line 43). It reports nothing about the cut.
- `AvailabilityPublisher.publish` (`data/availability/AvailabilityPublisher.kt:132-147`) always writes
  `window.toMillis` as `windowTo` (line 143).
- So the viewer's form says "Free" (`CoParentConflict.kt:90`), and the grid draws free days, for time after the last
  kept interval. The owner was in fact busy then.

**Root cause.** The truncation is silent, and the window is computed independently of what was kept.

**Smallest correct fix (no wire or rules change: `windowTo` keeps its meaning, "what the layer covers").**
- `AvailabilityCodec.encode(mode, intervals, windowTo: Long): EncodedAvailability`, and `EncodedAvailability` gains
  `coveredToMillis: Long`.
  - When nothing is dropped, `coveredToMillis = windowTo`.
  - When intervals are dropped, it is the `startMillis` of the first dropped interval: the merged list in busy mode,
    the sorted list in titles mode. Everything before that instant is complete, because every dropped interval starts
    at or after it.
- `AvailabilityPublisher.publish` passes `window.toMillis` and writes `AvailabilityDocument.write(share, mode, encoded, window.fromMillis, encoded.coveredToMillis)`.
- Include `coveredToMillis` in `LayerHash.of` (`AvailabilityPublisher.kt:240`). Otherwise a change of the cut point
  that leaves the kept intervals unchanged would wait a day.
- `AvailabilitySource.readStored` already drops a `windowTo < windowFrom` (line 157), and the reader already treats a
  smaller `windowTo` correctly: the form says "not shared after X", and with M3 so does the calendar line.
- `firestore.rules` `availabilityShape` (lines 1204-1220) checks only that `windowTo is int`, so it needs no change.

**Tests.**
- `shared/src/commonTest/.../domain/availability/AvailabilityCodecTest.kt`:
  - 1,001 disjoint intervals, busy mode: `coveredToMillis` = start of the 1,001st, 1,000 pairs kept.
  - The same in titles mode.
  - 2,000 raw intervals that merge to 900: `coveredToMillis == windowTo`.
  - Exactly 1,000: `windowTo`.
- `shared-data/src/commonTest/.../data/availability/AvailabilityPublisherTest.kt`: the written document's `windowTo`
  equals the cut, and a run with fewer intervals writes the full window.
- `AvailabilityWireContract` (`shared-data/src/commonTest/.../wire/`): optionally a hand fixture with `windowTo`
  before `windowFrom + 60 days`, read as is. `wire/current/` is unchanged for the generated case.

**Owner decision.** None. Optional and unrelated: the spec (line 427) says the 2,000-number cap was "a starting point;
measure a heavy Google calendar's 60 days first".

**Touches.** Domain (`:shared`), so iOS compiles it too. No strings, legal docs or rules. Wire format: same fields,
honest value. Mention the cut in CLAUDE.md item 53 / spec "O's phone" step 3.

---

### M5: a Google import is recognised by its event type only

**Real: yes.**
- `AvailabilitySources.kt:72-73`: `isGoogleLeftOut = eventType == GOOGLE && !includeGoogle`.
- The import stamps `eventType = "google"` (`data/sync/CalendarSyncRepository.kt:279`). No other column marks an
  import:
  - `Event`/`EventEntity` have no source, `googleEventId` or calendar id. The Room id is Google's id, which is
    indistinguishable in practice.
  - `availability` is `"free"` or null, with **null meaning busy and also meaning "not a Google import"**
    (`CalendarSyncRepository.kt:306`).
- The event form lets a parent change an imported event's type: `eventType` is a saveable form field
  (`presentation/event/AddEditEventScreen.kt:380, 592, 620`), and saving uses `copy()`.
- A re-import does not restore it: `withGoogleFieldsOf` (`CalendarSyncRepository.kt:196-210`) copies only title,
  description, times, recurrence and `availability`.
- **Consequence:** with `CALENDAR_SHARING_GOOGLE` off (release), a Google event whose type was edited, say to
  "doctor", is published as the owner's private event **with its title** in titles mode. That contradicts CLAUDE.md
  item 53 ("no Google import on any path while `CALENDAR_SHARING_GOOGLE` is off") and the Limited Use open question.
  `googleFree` survives (it is `availability`-based), so only the flag check is fooled.

**Root cause.** "Is this from Google" is inferred from a user-editable field.

**Smallest correct fix (no schema bump).** Make the phone-only column `events.availability` mark every import:
- The import writes `"busy"` for an ordinary Google event and `"free"` for transparent or declined
  (`CalendarSyncRepository.toEventEntity`).
- Add `const val GOOGLE_BUSY = "busy"` beside `GOOGLE_FREE`.
- Null then means "not a Google import" (manual, school, downloaded).
- `AvailabilityCandidate` gains `fromGoogle: Boolean`. `AvailabilityPublisher.candidateOf` sets it to
  `event.eventType == "google" || event.availability != null`. The type stays as a fallback for rows imported before
  this build.
- `isGoogleLeftOut` reads `fromGoogle`.
- Existing rows converge on the next import: `availability` is a `GoogleFields` member, so null to `"busy"` counts
  as a change and is written by `rowsToWrite`. That covers every future event Google still returns, which is all the
  60-day window needs.
- The edit form preserves the column through `copy()` (CLAUDE.md item 2). `EventRepositoryImpl` maps it
  (`EventRepositoryImpl.kt:605, 650`).
- Caveat: a shared, downloaded copy never had the column, which is fine. The column is never uploaded
  (`EventDocument` has no field).

Alternatives:
- (b) A dedicated `importSource` column: schema 49, a common migration, and Regenerate. Cleaner, but heavier.
- (c) Lock the event type of an imported event in the form. A product change, and it does not fix rows already
  edited.

**Tests.**
- `shared/src/commonTest/.../availability/AvailabilitySourcesTest.kt`: a private candidate with
  `eventType = "doctor", fromGoogle = true`.
  - It is left out with `includeGoogle = false`.
  - It is kept with `includeGoogle = true` and not free.
  - The same holds on the other-family shared path.
- `AvailabilityPublisherTest` (`candidateOf`): `availability = "busy"` with a non-google type gives `fromGoogle`.
- `shared-data` `CalendarSyncRepository` tests (find the existing import test, e.g. `CalendarSyncRepositoryTest` in
  androidHostTest):
  - An import writes `"busy"` for an opaque event.
  - A re-import of a row holding null writes `"busy"` and keeps an edited `eventType`.
- `GsonParityTest` and the wire tests are unaffected: the column is not JSON and not on the wire.

**Owner decision.** Choose (a), the reused column, or (b), a new column. Proposed default: (a). Item 53's
"`events.availability`… `free` for transparent or declined, null for busy" sentence and the spec's step 1a must be
reworded to "`busy`/`free` for an import, null for anything else".

**Touches.**
- Room: a semantic change of a phone-only column, with no migration.
- Docs: CLAUDE.md item 53 and the spec.
- No strings, rules or wire format.
- Legal: none. It makes the existing promise true.
- iPhone: none. The Google import is common code.

---

### M6: legacy private events with no creator stamp never count as the owner's busy time

**Real: yes.**
- `AvailabilitySources.kt:81-82`: `isOwnPrivate = createdByUid == scope.ownerUid`.
- `candidateOf` passes `event.createdByFirebaseUid` (`AvailabilityPublisher.kt:179`).
- A private row with a null creator is dropped. Since `EventRepositoryImpl.insertEvent` stamps every insert
  (`EventRepositoryImpl.kt:192-206`), and the import stamps too (`CalendarSyncRepository.kt:286`), only rows written
  by old Android builds can have a null creator. Private rows never sync, so no sync ever stamps them. The iPhone
  always stamps.

**Root cause (deliberate today).** CLAUDE.md item 16: "Rows whose `createdByFirebaseUid` is null are deliberately not
matched — nothing distinguishes this user's un-stamped event from anybody else's."
- `AccountSwitchGuard` (`app/.../data/session/AccountSwitchGuard.kt:57-89`) wipes Room on a uid change.
- But on the first run of a build that introduced the guard, `lastUid == null` and nothing is wiped
  (`if (lastUid != null && lastUid != uid)`). A phone used by two accounts before the guard can still hold the other
  account's null-creator private rows.
- Counting them **with titles** could publish another person's private event titles to this co-parent.

**Options.**
- (a) **Accept and document**, the default: add a line to CLAUDE.md item 53 and the spec ("legacy private events
  without a creator stamp are not shared; edit and save one to stamp it"). Check whether editing actually stamps:
  `updateEvent` keeps `createdByFirebaseUid` through `copy()`, and only `insertEvent` fills `?: signedInUid`. So
  editing alone may not stamp. If so, either note "re-create", or make `updateEvent` fill a null creator with the
  signed-in uid **only for `isPrivate` rows**. That re-opens item 16's argument, so it needs an owner decision.
- (b) Count a null-creator private row as **busy, untitled** in both modes: change `isOwnPrivate` to `createdByUid ==
  ownerUid || createdByUid == null`, and set `title = null` in `clip` for `createdByUid == null`. The residual leak is
  timing only, of possibly another account's legacy rows on a pre-release (tester-only) phone.

**Tests (if b).** `AvailabilitySourcesTest`:
- A null-creator private candidate is kept in busy mode.
- In titles mode its title is null.
- A null-creator **shared** candidate is still dropped (`isOtherFamilyCommitment` requires `createdByUid == ownerUid
  || isImportant`; keep it that way).

**Owner decision: required.** Proposed default: (a), accept and document, because the affected population is legacy
Android tester installs and item 16's rule is explicit. Offer (b) as the alternative.

**Touches.** (a): docs only. (b): domain plus one sentence in the privacy policy section ("your private events")
saying old events without an author are shared as busy without titles. That is a judgement call. Also the DPIA risk
register if counsel wants it. No strings, rules or wire format.

---

### M7: a release build would word and show a `calendar_share_requested` / `calendar_share_answered` push although the feature flag is off

**Real: yes, on both platforms.**
- **Android:** `PushNotifier.receive` (`app/.../data/remote/firebase/PushNotifier.kt:62-85`) calls
  `compose(type, data)`, which is `PushWording.compose`, and posts whatever it words.
  - `PushWording.PUSH_TEXT` holds both types (`push-wording/.../PushWording.kt:486-496, 529-531`).
  - `PushRouting` gives them the SCHEDULE channel (`PushRouting.kt:82-83`).
  - `PushDestination.forType` gives `CALENDAR_SHARING` (`PushDestination.kt:101, 119`), so a tap opens Settings
    (`NavGraph.kt:511`).
  - Nothing reads `BuildConfig.CALENDAR_SHARING`, which is consulted only in `AndroidPlatform.kt:89` and
    `DataModule.kt:90`.
- **iPhone:** `NotificationService.swift` calls `ExtensionEntryKt.wordPush(data:sharedUid:language:)`
  (`push-wording/src/iosMain/.../ExtensionEntry.kt:25-41`), which words both types.
  - Tap: `IosApp.openPush` calls `LaunchLinks.forPush(data, uid)` (`shared-ui/.../presentation/LaunchLinks.kt:104-124`),
    and `NativeShell.kt:291` opens Settings.
  - The flag is `CoplanlyCalendarSharing` in the **app's** `Info.plist` (`iosApp/CoPlanly/Info.plist:95-96`), read by
    `bundleFlag` in `shared-ui/src/iosMain/.../ios/CalendarSharingFlags.kt`.
  - The extension is its own process and bundle. `NSBundle.mainBundle` there is the extension's, whose Info.plist has
    no such key.
  - The build setting `COPLANLY_CALENDAR_SHARING` is defined only in the CoPlanly target's configs
    (`iosApp/project.yml:211-219`), not in `CoPlanlyNotifications` (`project.yml:230+`).
- Producers today are client phones (`PushPayload` client allow-list `:444-445`, queued by `CalendarShareStore.push`),
  so a release phone receives one when its co-parent runs a debug or flag-on build against the same project, as
  testers do.

**Root cause.** The feature flag gates the screens and the publisher, but not the push wording or routing, which are
platform-wide tables.

**Smallest correct fix.**
1. **One list of gated types**: in `shared-data`'s `PushPayload`, add
   `val CALENDAR_SHARING_TYPES = setOf(CALENDAR_SHARE_REQUESTED, CALENDAR_SHARE_ANSWERED)`.
   - `:push-wording` depends on nothing of ours, so it gets its own mirrored constant (for example
     `PushWording.CALENDAR_SHARING_TYPES`) plus a test that holds the two equal. `shared` exposes push-wording, and a
     shared-data test can compare them.
2. **Android, `PushNotifier`**: add a constructor parameter
   `class PushNotifier(context: Context, private val calendarSharing: Boolean = BuildConfig.CALENDAR_SHARING)`.
   - In `receive`, after `onAccepted()` (keep the sync: the push is still evidence of a change) and before `compose`:
     `if (!calendarSharing && type in PushPayload.CALENDAR_SHARING_TYPES) return null`.
   - `CoPlanlyMessagingService` constructs it as now. Existing callers keep the default.
3. **iPhone extension**:
   - Add `<key>CoplanlyCalendarSharing</key><string>$(COPLANLY_CALENDAR_SHARING)</string>` to
     `iosApp/CoPlanlyNotifications/Info.plist`.
   - Add `COPLANLY_CALENDAR_SHARING` Debug "YES" / Release "NO" configs to the `CoPlanlyNotifications` target in
     `project.yml`.
   - In `ExtensionEntry.kt`, `wordPushFrom` reads the key from the bundle it is given (a small `bundleFlag`-like
     reader in push-wording's iosMain, which cannot depend on shared-ui's `appleSignInFrom`) and returns null for a
     gated type when it is off.
   - Signature unchanged, so the Swift needs no edit.
   - Result: iOS shows the server's **neutral fallback** ("You have a new update in CoPlanly."). It cannot suppress
     the push until Apple grants the filtering entitlement (CLAUDE.md item 15). It names nothing, which is the
     accepted behaviour for undecodable pushes.
4. **Tap routing**: `LaunchLinks.forPush(data, signedInUid, calendarSharing: Boolean)` returns
   `destination = null` for a gated type when off. `IosApp.openPush` passes the `AppBuildValues.calendarSharing` it
   already built (`IosApp.kt:183`).
   - Android needs nothing more, because nothing is posted.
   - The NavGraph `PushDestination.CALENDAR_SHARING` branch could also be gated on `LocalAppBuildValues.calendarSharing`
     (defence in depth, optional).
5. **Optional server half (owner decision):** a `CALENDAR_SHARING_ENABLED` env switch in `functions/`, where
   `sendNotification` drops the two types when off. This is the only way to stop the iPhone's neutral banner and
   pushes to older builds. It mirrors `BILLING_ENABLED` (item 52).

**Tests.**
- `app/src/test/.../data/remote/firebase/` (new `PushNotifierFlagTest`, Robolectric):
  - `PushNotifier(ctx, calendarSharing = false).receive(calendar_share_requested payload, uid)` returns null, and
    `onAccepted` still ran.
  - With `true` it posts.
  - Other types are unaffected.
- `app/src/androidTest/.../PushNotificationTest` (every leg): one case with `calendarSharing = false`, no active
  notification.
- `push-wording/src/iosTest/.../ExtensionEntryTest.kt`: `wordPushFrom(bundleWithFlag(false), …)` gives null for both
  types, and non-null with the flag on. The tests' bundle needs a plist key or an injectable reader. Make the flag a
  parameter of the internal `wordPushFrom(bundle, data, uid, language, calendarSharing = bundleFlag(bundle))` for
  testability.
- `shared-ui/src/commonTest/.../presentation/LaunchLinksTest.kt`: `forPush(…, calendarSharing = false)` gives a null
  destination for both types.
- If the server half is chosen: `functions/test/` `send-notification` test, both types dropped when the env is off.
- `tools/check-invariants.js` check of the four-way push agreement: unaffected, nothing removed.

**Owner decision.**
- Whether to add the server switch. Proposed default: yes. It is cheap and stops the iPhone banner too.
- Note for the owner: the iPhone will still show a nameless neutral banner without it.

**Touches.**
- Android app, `:push-wording` (iosMain), the iPhone extension's `Info.plist` and `project.yml`, shared-ui
  `LaunchLinks`, optionally `functions/`.
- No strings, rules, wire format or legal docs.
- `docs/DEVICE-CHECKLIST.md` §3.51 could add "a release build receives no calendar-share push".

---

### M8: a failed unpair delete followed by re-pairing revives the old share

**Real: yes.**
- `functions/index.js:2741-2751` deletes `calendar_shares` and `availability` **after** the unpair transaction, by
  query (`deleteQueryInBatches(... where('familyId','==',endedFamilyId))`), and **swallows** a failure (logs only).
  Nothing retries it; the `pendingRevocationOf` resume path covers only `revokeSharedAudience`.
- Share ids are `CalendarShareId.of(familyId, ownerUid)`, with `familyId = FamilyKey.of(a, b)`, so re-pairing the
  same two people yields the same ids.
- A leftover `granted` share becomes live again as soon as `families/{id}` exists:
  - the `availability` read rule (`firestore.rules:1224-1233`) needs only the share granted and
    `isLiveFamilyMember`;
  - the owner's `AvailabilityPublisher` resumes writing (it reads the share from the server, `:117-121`).
- Consent given in an earlier relationship is silently reused. That contradicts item 53 ("It ends with the family")
  and the spec's anti-goal "Access survives an unpair" (spec line 85).

**Root cause.** A best-effort, query-based cleanup outside the transaction, for documents whose ids are deterministic.

**Smallest correct fix.**
- Inside the unpair transaction (beside the `custody_models`, `family_settings`, `support_agreements` and `families`
  deletes at `index.js:2626-2646`), delete the four documents by id. The deletes are idempotent on missing documents:
  - `calendar_shares/${familyId}__${callerUid}`
  - `calendar_shares/${familyId}__${partnerId}`
  - `availability/${familyId}__${callerUid}`
  - `availability/${familyId}__${partnerId}`

  This applies in both the intact and half-torn branches; the existing deletes run before the branch.
  - The `firestore.rules` create rules bind `shareId == familyId + '__' + ownerUid` (lines 1155, 1240-1241), so no
    share or layer of that family can live under another id.
  - Keep the post-transaction query as a backstop, or remove it.
- **Belt and braces for leftovers from before the fix**: in `acceptPairingInvitationImpl`'s transaction
  (`index.js:466+`, beside `tx.set(families/...)` at line 520), delete the same four ids. A new family then never
  inherits an old share.
  - Accept refuses an already-paired pair (line 504-508), so it cannot delete a live family's share.
  - Check whether `onFamilyCreated` or another create path (e.g. lines 3186, 3304, the re-pair paths) also forms a
    family. If so, apply the same deletes there, or factor out a `deleteCalendarSharing(tx, familyId, uidA, uidB)`
    helper.

**Tests: `functions/test/unpair-callable.test.js`** (beside the existing case at line 562):
- "deletes the shares and layers in the transaction": make the fake db's query path for `calendar_shares` throw, and
  assert both by-id documents are gone anyway.
- Half-torn branch: the same.
- In the accept tests (`functions/test/pairing*.test.js`, wherever `acceptPairingInvitationImpl` is tested): seed a
  `granted` share and a layer at the pair's family id, accept, and assert both are gone.
- Optional e2e: `TwoParentAvailabilityTest` already covers "unpair ends both documents". A re-pair step would show
  the viewer cannot read a revived layer.

**Owner decision.** None. Same class of issue, out of scope: `professional_grants`, `calendar_friends` and `stickers`
are deleted the same best-effort way (`index.js:2711-2740`), but their ids are not reused deterministically in the
same way (friends' ids are `familyId__friendUid`, so the same argument applies to them). Worth a separate task.

**Touches.** `functions/` only. No client, strings, rules, wire format or legal docs. The CLAUDE.md item 53 sentence
stays true.

---

### M9: a titled layer may remain in the Firebase offline cache after a share is closed (disclosed in the policy)

**Real: yes, as described.**
- Offline persistence is on by default (`app/.../di/koin/FirebaseModule.kt:37-42`; GitLive on the iPhone also uses
  the SDK default). Nothing calls `clearPersistence` (grep: none).
- The viewer's layer listener (`AvailabilitySource.observeLayer`) caches the document.
- On closing, the owner deletes the layer in the share's own transaction (`CalendarShareStore.close`, line 157-165).
  The viewer then:
  - (1) sees the share as `CLOSED`, and `flatMapLatest` cancels the layer listener (`CoParentCalendar.kt:381-386`);
  - (2) any later listen is refused by the read rule.

  Neither path writes the deletion into the viewer's cache. A rejected listen removes the target, and the cached
  document stays until LRU garbage collection.
- Narrowing is fine: the owner deletes the layer in the narrowing transaction, the share stays `granted`, the viewer's
  new listener reads "missing" (allowed), and the cache is overwritten.
- The viewer's own stop (`withdrawOrStop`, line 98-106) deletes the layer on the viewer's phone, so that path
  self-cleans too.
- Remaining cases are the owner's close, the owner's delete of the share, unpair and account deletion.
- Policy: `docs/legal/PRIVACY-POLICY.md:328-329` ("it keeps no copy of its own beyond the offline cache the Firebase
  library keeps…").

**What is practical client-side.**
- A **viewer-side delete of the layer document** is the one operation that overwrites the cached copy:
  - it applies a local tombstone at once, even offline;
  - after the server acknowledges, the cache holds "no document";
  - the rule allows it (`firestore.rules` availability `allow delete`, lines 1250-1255: by id parents when the
    document is gone, by `familyParents` when it exists);
  - after a close it deletes nothing real, because the owner already deleted it.
- Other ideas do not work:
  - A `Source.SERVER` read is refused by the rules, so it changes nothing in the cache.
  - There is no per-collection persistence switch.
  - `clearPersistence()` needs `terminate()` of the whole instance: too disruptive, and it drops the chat's offline
    copy too.

**Smallest fix.**
- Add `CalendarShareStore.purgeLayerCopy(familyId: String, ownerUid: String)`, which calls `firestore.delete(layerPath(...))`,
  best effort and logged.
- Call it from `CoParentCalendarSource.stateOf` when the viewed share reads `CLOSED`:
  - but only after `store.readFromServer(familyId, ownerUid)` confirms `CLOSED`, `DECLINED` or no share, so a stale
    cached `CLOSED` can never delete a freshly granted layer (the owner's hash would not rewrite it for a day);
  - once per decision, through a marker in `SecurePreferences`: `availability_purged_<shareId> = decidedAtMillis`.
    Mind the replay of `WhileSubscribed`; launch it in the source's own `scope`.
- Optional extension for unpair: when a co-parent leaves the account's set (`PairingRepositoryImpl.onPairingStateObserved`
  already detects the set change, CLAUDE.md item 39), blind-delete `availability/{FamilyKey(me, left)}__{left}` on the
  viewer's phone. The family is gone, so there is no live layer to damage.
- Account deletion of the owner: the viewer's phone sees the pairing end in the same way, so the same hook covers it.
- Residual: until the viewer's phone runs once and sees the change, the copy stays. The policy sentence stays (keep
  the disclosure; optionally add "and removes it the next time the app sees access has ended").

**Tests.**
- `shared-data/src/commonTest/.../availability/CalendarShareStoreTest.kt`: `purgeLayerCopy` deletes the layer path.
- `shared-ui/src/androidHostTest/.../CoParentCalendarSourceTest.kt`:
  - share `CLOSED` plus a server read `CLOSED` purges once;
  - a second emission with the same `decidedAt` does not purge;
  - a server read `GRANTED` (stale cache) does not purge.
- `firestore-tests/rules/calendar-shares.test.js` (or the availability file): the viewer may delete the layer after
  the share is closed, whether the document exists or not. Probably already covered; add it if not.
- Optional: an e2e case in `TwoParentAvailabilityTest`. Asserting on the cache itself is not practical; asserting
  that the delete was issued is.

**Owner decision.** Whether to implement the purge, or leave it as a documented limitation. Proposed default:
implement the CLOSED-path purge (small, strictly reduces exposure) and keep the policy disclosure. Treat the
unpair/deletion hook as optional.

**Touches.**
- Client data and presentation (common code, so the iPhone gets it).
- Optionally one policy clause, regenerating `web/privacy/` and keeping five languages per Legal item 1.
- No strings, rules or wire format.

---

