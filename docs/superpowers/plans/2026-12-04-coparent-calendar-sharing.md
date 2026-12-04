# Sharing a co-parent's calendar by consent — implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal.** One parent can show the other when they are busy:
- only with their consent;
- either as busy intervals alone or with titles;
- drawn as a layer on the other parent's calendar;
- used to warn when an important event overlaps.

**Architecture.**
- **Two Firestore documents per direction per family:**
  - `calendar_shares/{familyId}__{ownerUid}` holds the consent and its state;
  - `availability/{familyId}__{ownerUid}` holds the layer.
- **The owner's phone** publishes the layer from Room after each sync, a private-event save or a
  Google import.
- **The viewer's phone** listens to the layer and keeps no copy.
- **The pure decisions** live in `shared` `domain/availability/`. The stores and the publisher live
  in `shared-data` `data/availability/`. The screens live in `shared-ui`.

**Tech stack.** Kotlin Multiplatform, Compose Multiplatform, Room KMP, GitLive Firestore,
Cloud Functions (Node), Firestore rules with the emulator suite.

**Spec.** `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`. Read it whole
before Task 1; it is the authority wherever this plan is silent.

## Global constraints

**Data and privacy**
- A private event is never written to `events`; nothing here touches `events` on Firestore.
- The 60-day window starts at the start of today in the owner's zone; nothing past or before it
  is published.
- In `busy` mode the `availability` document has no `titles` key. A title is at most 100
  characters, and `busy` holds at most 2,000 numbers.
- Another family's **shared** events count only when the owner created them or they are important
  (`isImportant`). They are always untitled.
- Never counted:
  - `eventType == "school"`;
  - events not visible (`CalendarVisibility.visible` false: waiting or declined);
  - tombstoned events;
  - this family's shared events.
- A private event is titled in `titles` mode whatever its `familyId` stamp.
- A Google import whose `availability == "free"` is never counted.

**The consent and its states**
- The titles consent version is `CALENDAR_TITLES_CONSENT_VERSION = 1`. It is stored as
  `users/{uid}.calendarTitlesConsent = {version, grantedAt}`.
- Re-asking is allowed seven days (`7 * 24 * 60 * 60 * 1000` ms) after `decidedAt`, from
  `declined` or `closed`.
- Status words on the wire: `requested`, `granted`, `declined`, `closed`. Mode words: `busy`,
  `titles`.

**Flags**
- `BuildConfig.CALENDAR_SHARING` (`-PCOPLANLY_CALENDAR_SHARING`) gates the feature.
- `BuildConfig.CALENDAR_SHARING_GOOGLE` (`-PCOPLANLY_CALENDAR_SHARING_GOOGLE`) adds Google imports.
- Both are on in debug and off in release.
- On the iPhone they are the Info.plist keys `CoplanlyCalendarSharing` and
  `CoplanlyCalendarSharingGoogle`: `YES` in Debug, `NO` in Release.

**Pushes and strings**
- Two client push types: `calendar_share_requested` and `calendar_share_answered`, with the field
  `shareMode` (`busy`, `titles` or `declined`).
- Both go to the schedule channel. `requested` opens Home, `answered` opens Settings.
- Every new string goes into all five locales, in sentence case, passing check 7. No
  `RoundedCornerShape`, literal dp icon sizes, literal hex or a parent's hue.

**Build rules**
- Common migrations are written against `SQLiteConnection` and appended to `COMMON_MIGRATIONS`.
- Database version 48. `app/schemas/.../48.json` comes from the Regenerate workflow
  (touch `.github/regenerate-request`).
- Conventional Commits; no model id in commits.

## Review focus

1. **A recurring private event** whose occurrences cross the window's ends. Only the occurrences
   inside `[windowFrom, windowTo)` are published, clipped to the window (Task 1 test
   `clipsOccurrencesToTheWindow`).
2. **An all-day Google import across a daylight-saving change.** It is busy from the local midnight
   to the next local midnight, 23 or 25 hours (Task 1 test `allDayAcrossDstIsTheLocalDay`).
3. **The owner narrows to busy while offline.** The viewer's read is refused until the rewrite lands,
   and the viewer's screen shows the layer as unavailable, not as an empty calendar (Task 3 rules
   test and Task 8 state `Unavailable`).
4. **A parent in two families.** The viewer sees only the family-on-screen's share, and a switch
   moves the listener (Task 8 test `followsTheFamilyOnScreen`).
5. **The co-parent unpairs while a share is granted.** Both documents go server-side, and the
   viewer's layer disappears without an error banner (Task 4 test and Task 8 state `None`).

---

### Task 1: The pure model — shares, intervals, codec and source selection

**Files:**
- Create in `shared/src/commonMain/kotlin/com/coparently/app/domain/availability/`:
  `CalendarShare.kt`, `AvailabilityCodec.kt`, `AvailabilitySources.kt`.
- Test in `shared/src/commonTest/kotlin/com/coparently/app/domain/availability/`:
  `AvailabilityCodecTest.kt`, `AvailabilitySourcesTest.kt`, `CalendarSharePolicyTest.kt`.

**Interfaces — Produces:**
```kotlin
enum class ShareStatus(val wire: String) { REQUESTED("requested"), GRANTED("granted"), DECLINED("declined"), CLOSED("closed");
    companion object { fun of(wire: String?): ShareStatus? } }
enum class ShareMode(val wire: String) { BUSY("busy"), TITLES("titles");
    companion object { fun of(wire: String?): ShareMode? } }
data class CalendarShare(val familyId: String, val ownerUid: String, val viewerUid: String,
    val status: ShareStatus, val mode: ShareMode?, val titlesConsentVersion: Int?,
    val requestedAtMillis: Long?, val decidedAtMillis: Long?)
object CalendarShareId { fun of(familyId: String, ownerUid: String): String /* "$familyId__$ownerUid" */ }
object CalendarSharePolicy {
    const val HOLD_MILLIS: Long = 604_800_000
    fun canAskAgain(share: CalendarShare?, nowMillis: Long): Boolean
}
const val CALENDAR_TITLES_CONSENT_VERSION = 1
data class BusyInterval(val startMillis: Long, val endMillis: Long, val title: String?)
data class EncodedAvailability(val busy: List<Long>, val titles: List<String>?)
object AvailabilityCodec {
    const val MAX_NUMBERS = 2_000; const val MAX_TITLE = 100
    fun encode(mode: ShareMode, intervals: List<BusyInterval>): EncodedAvailability
    fun decode(busy: List<Long>, titles: List<String>?): List<BusyInterval>
}
data class AvailabilityCandidate(val startMillis: Long, val endMillis: Long, val title: String,
    val isPrivate: Boolean, val createdByUid: String?, val familyId: String?, val eventType: String,
    val isImportant: Boolean, val visible: Boolean, val googleFree: Boolean, val deleted: Boolean)
object AvailabilitySources {
    fun select(candidates: List<AvailabilityCandidate>, ownerUid: String, shareFamilyId: String,
        includeGoogle: Boolean, windowFrom: Long, windowTo: Long): List<BusyInterval>
}
```

`select` returns intervals sorted by start and clipped to the window.
- A kept private event keeps its title; an `eventType == "google"` event is kept only when
  `includeGoogle`.
- Another family's shared event gets `title = null`.

`encode`:
- In `BUSY` mode it merges overlaps and drops every title.
- In `TITLES` mode it keeps one interval per entry, `""` for a null title, each cut at `MAX_TITLE`.
- It caps at `MAX_NUMBERS / 2` intervals, keeping the earliest.

`canAskAgain` is true for `null`; for `DECLINED` or `CLOSED` it is true when
`nowMillis >= decidedAtMillis + HOLD_MILLIS`; for anything else it is false.

- [ ] **Step 1: Write the failing tests.** Names (each with the obvious assertion on `select`,
  `encode`, `decode` or `canAskAgain`):
  - `AvailabilitySourcesTest`:
    - `keepsThePrivateEventsTitle`
    - `keepsAPrivateEventStampedWithAnotherFamilyTitled`
    - `keepsAnotherFamilysSharedEventTheOwnerCreatedUntitled`
    - `keepsAnotherFamilysImportantEventUntitled`
    - `dropsAnotherFamilysEventTheOwnerNeitherCreatedNorMustAttend`
    - `dropsThisFamilysSharedEvents`
    - `dropsSchoolHours`
    - `dropsWaitingAndDeclined`
    - `dropsTombstoned`
    - `dropsGoogleFree`
    - `dropsGoogleImportsWhenGoogleIsOff`
    - `clipsOccurrencesToTheWindow`
  - `AvailabilityCodecTest`:
    - `busyModeMergesOverlapsAndHasNoTitles` — `encode(BUSY, [[0,10,"a"],[5,20,"b"],[30,40,null]])`
      gives `busy = [0,20,30,40]` and `titles = null`.
    - `titlesModeKeepsOnePerEventAndCutsAt100`
    - `capsAt2000Numbers`
    - `decodeRoundTripsEncode`
    - `decodeRejectsOddLength` — returns an empty list.
  - `CalendarSharePolicyTest`:
    - `asksAgainWhenNoShare`
    - `holdsSevenDaysAfterADecline`
    - `holdsSevenDaysAfterAClosing`
    - `neverWhileRequestedOrGranted`
  - Add `allDayAcrossDstIsTheLocalDay` in Task 6, where all-day events become instants.
  - No commas or parentheses in backticked names.
- [ ] **Step 2:** Run `./gradlew :shared:testAndroidHostTest --tests '*availability*'`.
  Expected: compilation fails (types missing).
- [ ] **Step 3:** Implement the three files with the interfaces above, KDoc on each public
  declaration citing the spec.
- [ ] **Step 4:** Run the same command, then `./gradlew :shared:compileKotlinIosSimulatorArm64`.
  Expected: PASS and BUILD SUCCESSFUL. (A cloud session has no Gradle; CI proves it. Push and read
  the `shared` job.)
- [ ] **Step 5:** Commit `feat(availability): the share model, codec and what counts as busy`.

### Task 2: Room column, migration 47 → 48 and the Google import's free/declined

**Files:**
- Modify `shared-data/src/commonMain/kotlin/com/coparently/app/`:
  - `data/local/entity/EventEntity.kt` — add `val availability: String? = null`;
  - `data/local/CommonMigrations.kt` — `MIGRATION_47_48`, appended to `COMMON_MIGRATIONS`;
  - `data/local/CoPlanlyDatabase.kt` — `version = 48`;
  - `data/remote/google/GoogleCalendarEvents.kt`, `GoogleCalendarJson.kt`;
  - `data/sync/CalendarSyncRepository.kt` — `toEventEntity` and `withGoogleFieldsOf`;
  - `data/repository/EventRepositoryImpl.kt` — the `toDomain` / `toEntity` mappers.
- Modify `shared/src/commonMain/kotlin/com/coparently/app/domain/model/Event.kt` — add
  `val availability: String? = null`. It goes after `familyId`; it is not uploaded, so
  `EventDocument` does not change.
- Test:
  - `shared-data/src/commonTest/.../data/remote/google/GoogleCalendarJsonTest.kt`
    (cases `transparentEventIsFree`, `declinedBySelfIsFree`, `acceptedOrAbsentIsBusy`);
  - `app/src/androidTest/.../CoPlanlyDatabaseMigrationTest.kt`
    (`migration47To48_addsAnEmptyAvailability`, through Room as `migration46To47_…` is);
  - `shared-data/src/commonTest/.../data/sync/CalendarSyncRepositoryTest.kt`
    (`reimportKeepsFamilyAndUpdatesAvailability`).

**Interfaces — Produces:**
- `GoogleCalendarEvent.free: Boolean` — `transparency == "transparent"`, or the attendee with
  `self == true` has `responseStatus == "declined"`.
- `EventEntity.availability` and `Event.availability`: `"free"` or `null`.
- The constant `GOOGLE_FREE = "free"` in `data/sync/CalendarSyncRepository.kt` companion.

- [ ] **Step 1:** Write the three failing JSON cases, the migration test and the repository case.
- [ ] **Step 2:** Run `./gradlew :shared-data:testAndroidHostTest --tests '*GoogleCalendarJson*'`.
  Expected: FAIL (`free` missing).
- [ ] **Step 3:** Implement:
  - `MIGRATION_47_48`: `ALTER TABLE events ADD COLUMN availability TEXT`;
  - the parser reads `transparency` and `attendees[].self/responseStatus`;
  - `toEventEntity` sets `availability = if (free) GOOGLE_FREE else null`;
  - `withGoogleFieldsOf` carries `availability` as a Google field;
  - the mappers copy it both ways.
- [ ] **Step 4:** Run the JSON test and `./gradlew :shared-data:kspAndroidMain --rerun`.
  Expected: PASS, and `app/schemas/.../48.json` written locally (not committed: Regenerate writes
  it). Touch `.github/regenerate-request` in the commit.
- [ ] **Step 5:** Commit `feat(google): remember free and declined Google events (schema 48)`.

### Task 3: Firestore rules for shares, availability, the titles consent and the two pushes

**Files:**
- Modify `firestore.rules`:
  - new `match /calendar_shares/{shareId}` and `match /availability/{shareId}`;
  - a `calendarTitlesConsentShapeValid` beside `aiConsentShapeValid`, wired into the user create and
    update the same way;
  - `'calendar_share_requested', 'calendar_share_answered'` in `isClientPushType`, and
    `isValidLength(data.shareMode, 0, 10)` in the `notification_queue` create.
- Test:
  - create `firestore-tests/rules/calendar-shares.test.js`;
  - extend `firestore-tests/rules/notification-payload.test.js`.

**Rules as the spec states them** (§ Data):
- `calendar_shares`:
  - create by the viewer with `status == 'requested'`;
  - the id equals `familyId + '__' + ownerUid`;
  - `familyParents` equals both, sorted;
  - `isLiveFamilyMember(familyId)`;
  - `ownerUid != viewerUid`, and both in the family id;
  - `requestedAt == request.time`.
- The owner's transitions, the viewer's `declined|closed → requested` after
  `decidedAt + 604800000` (millis compared with `request.time.toMillis()`; store `decidedAt` as
  `request.time`), and the delete matrix.
- `mode == 'titles'` needs `titlesConsentVersion is int && > 0`.
- `availability`:
  - written by `ownerUid` while `get(share).status == 'granted'` and `mode == share.mode`, with
    `familyParents` equal to the share's (Task 4's deletion queries it);
  - `mode == 'busy'` requires `!('titles' in data)`;
  - `busy is list && busy.size() <= 2000 && busy.size() % 2 == 0`;
  - with titles: `titles.size() * 2 == busy.size()`;
  - `updatedAt == request.time`.
- Read by `viewerUid` while granted, with `share.mode == 'titles' || !('titles' in resource.data)`,
  and `isLiveFamilyMember`.
- Delete by either parent.

- [ ] **Step 1:** Write the failing tests:
  - `a viewer requests`, `a stranger cannot request`, `the owner grants busy`,
    `titles mode needs a consent version`, `the owner narrows and widens`, `the owner closes`;
  - `the viewer asks again after seven days and not before`,
    `the viewer cannot delete a declined share`, `the viewer withdraws a request`;
  - `a busy document with titles is refused`;
  - `the viewer cannot read titles after a narrowing until the rewrite`;
  - `nobody reads after the family ended`, `the owner alone writes availability`;
  - `calendarTitlesConsent is written by its owner in shape`;
  - `a calendar share push is a client type with a bounded shareMode`.
- [ ] **Step 2:** Run `cd firestore-tests && npm test`. Expected: the new cases FAIL.
- [ ] **Step 3:** Write the rules.
- [ ] **Step 4:** Run `cd firestore-tests && npm test`. Expected: all PASS, old ones included.
- [ ] **Step 5:** Commit `feat(rules): calendar shares, availability and the titles consent`.

### Task 4: Server cleanup on unpair and account deletion

**Files:**
- Modify `functions/index.js`:
  - `unpairCoParentImpl`, after the stickers deletion: delete `calendar_shares` and `availability`
    `where('familyId', '==', endedFamilyId)`;
  - `deleteAccountDataImpl`: delete both collections `where('familyParents', 'array-contains', uid)`.
    `availability` therefore also carries `familyParents`; add it to Task 3's rule and Task 5's
    writer.
- Test in `functions/test/` (where unpair and deletion are tested):
  - `unpair deletes the ended family's calendar shares and availability`;
  - `account deletion deletes calendar shares and availability in both directions`.

- [ ] **Step 1:** Write the failing tests with the fake db.
- [ ] **Step 2:** Run `cd functions && npm test`. Expected: FAIL.
- [ ] **Step 3:** Implement with `deleteQueryInBatches`, each in its own try/catch as the neighbours
  are.
- [ ] **Step 4:** Run `cd functions && npm test && npm run lint`. Expected: PASS.
- [ ] **Step 5:** Commit `feat(functions): calendar shares end with the family and the account`.

### Task 5: The share store and the titles consent

**Files:**
- Create `shared-data/src/commonMain/kotlin/com/coparently/app/data/availability/`:
  `CalendarShareStore.kt`, `CalendarShareDocument.kt` (map ↔ `CalendarShare`).
- Modify `data/remote/firebase/FirestoreClient.kt` — `FirestoreTransaction.delete(path)` — plus
  `GitLiveFirestoreClient` and the test fakes.
- Modify `UserRepository` / `UserRepositoryImpl` — `setCalendarTitlesConsent(version)` and
  `observeCalendarTitlesConsent(): Flow<Int?>`.
- Register in `di/koin/` as a new `availabilityDataModule` in `dataModules`.
- Test: `shared-data/src/commonTest/.../data/availability/CalendarShareStoreTest.kt` over the fake
  `FirestoreClient`.

**Interfaces — Consumes:** Task 1's types; `SignedInUser`; `PushQueue`.

**Interfaces — Produces:**
```kotlin
class CalendarShareStore(firestore: FirestoreClient, signedInUser: SignedInUser, pushQueue: PushQueue) {
    fun observe(familyId: String, ownerUid: String): Flow<CalendarShare?>
    suspend fun request(familyId: String, coParentUid: String): Result<Unit>          // viewer
    suspend fun withdrawOrStop(familyId: String, coParentUid: String): Result<Unit>   // viewer delete
    suspend fun answer(familyId: String, viewerUid: String, mode: ShareMode?): Result<Unit> // owner; null = decline
    suspend fun changeMode(familyId: String, viewerUid: String, mode: ShareMode): Result<Unit> // owner, batched with the layer
    suspend fun close(familyId: String, viewerUid: String): Result<Unit>             // owner: status closed + delete layer, one transaction
}
```
- `request`, and `answer` with a mode or a decline, queue the two pushes (`PushPayload` keys from
  Task 7).
- `changeMode(BUSY)` and `close` run in one `firestore.transaction`, so the layer never outlives the
  narrowing. The transaction rewrites the share and deletes the `availability` document; the next
  publish writes it afresh in the new mode.
- `answer(TITLES)` and `changeMode(TITLES)` fail with `IllegalStateException("titles consent")`
  unless the owner's stored consent is current.

- [ ] **Step 1:** Write the failing tests:
  - `requestWritesARequestedShareAndPushes`
  - `answerGrantsWithTheModeAndPushes`
  - `declineRecordsDeclined`
  - `titlesNeedsTheCurrentConsent`
  - `narrowingDeletesTheLayerInTheSameTransaction`
  - `closeIsAStateAndDeletesTheLayer`
  - `withdrawOrStopDeletes`
- [ ] **Step 2:** Run `./gradlew :shared-data:testAndroidHostTest --tests '*CalendarShareStore*'`.
  Expected: FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** Run the same command. Expected: PASS; `KoinGraphTest` passes too.
- [ ] **Step 5:** Commit `feat(availability): ask, answer, narrow and close a calendar share`.

### Task 6: The publisher on the owner's phone, and the two flags

**Files:**
- Create `shared-data/.../data/availability/AvailabilityPublisher.kt`.
- Modify `shared/.../domain/repository/EventRepository.kt` — add
  `fun getEventsByDateRangeInEveryFamily(start: LocalDateTime, end: LocalDateTime): Flow<List<Event>> = getEventsByDateRange(start, end)`.
  Override it in `EventRepositoryImpl` with the same expansion as `getEventsByDateRange` but no
  `inFamilyOnScreen` filter and no `drawn` filter; Task 1's `visible` flag decides instead.
- Flags:
  - `app/build.gradle.kts`: `calendarSharingFlag(default)` and `calendarSharingGoogleFlag(default)`,
    shaped like `billingFlag`, for debug `true` and release `false`;
  - `presentation/platform/AppBuildValues.kt`: `calendarSharing` and `calendarSharingGoogle`;
  - iPhone: `iosApp/project.yml` and Info.plist keys, read in `IosApp.start` like
    `bundleAppleSignIn()`.
- The publisher takes a `AvailabilityFlags(sharing: Boolean, google: Boolean)` bound in each
  platform module from those values.
- Hooks:
  - Android: `SyncWorker.doWork` after `importFromGoogle()`;
  - iPhone: `ForegroundSyncRunner`'s `afterSync` lambda, which `IosApp` builds;
  - `EventRepositoryImpl` after an insert, update or delete of a private event — through a
    `AvailabilityRefresh` fun interface it takes, so the repository does not depend on the
    publisher.
  - Each call is wrapped so that a failure is logged and never fails the sync.
- Test: `shared-data/src/commonTest/.../data/availability/AvailabilityPublisherTest.kt`.

**Interfaces — Produces:**
```kotlin
class AvailabilityPublisher(events: EventRepository, store: CalendarShareStore, firestore: FirestoreClient,
    signedInUser: SignedInUser, prefs: SecurePreferences, flags: AvailabilityFlags, clock: Clock, zone: () -> TimeZone) {
    suspend fun publishAll()
}
fun interface AvailabilityRefresh { fun requestRefresh() }
```

`publishAll`, for every family the owner is in, reads the share
`(familyId, ownerUid = me)`. Only when it is `GRANTED`, it:
1. Builds candidates from `getEventsByDateRangeInEveryFamily` for the 60-day window.
2. Converts wall clocks to instants. An all-day event (`AllDayEvent`) runs midnight to the next
   midnight in `zone()`.
3. Runs `AvailabilitySources.select` and `AvailabilityCodec.encode`.
4. Writes the document (`familyId`, `ownerUid`, `viewerUid`, `familyParents`, `mode`, `busy`,
   `titles`?, `windowFrom`, `windowTo`, `updatedAt = ServerValue.ServerTimestamp`). It writes only
   when the SHA-256 of the encoded content differs from `SecurePreferences`
   `availability_hash_<shareId>`, or the stored write is older than 24 h.

With `flags.sharing` false it does nothing.

- [ ] **Step 1:** Write the failing tests:
  - `publishesNothingWithoutAGrantedShare`
  - `busyModeWritesNoTitles`
  - `skipsAnUnchangedLayer`
  - `rewritesAfterADay`
  - `leavesGoogleOutWithTheGoogleFlagOff`
  - `allDayAcrossDstIsTheLocalDay` (Europe/Prague, 29 March 2026: 23 h)
  - `doesNothingWithTheFeatureOff`
- [ ] **Step 2:** Run `./gradlew :shared-data:testAndroidHostTest --tests '*AvailabilityPublisher*'`.
  Expected: FAIL.
- [ ] **Step 3:** Implement the publisher, the repository method, the flags and the hooks.
- [ ] **Step 4:** Run the same command plus `./gradlew testDebugUnitTest`. Expected: PASS
  (`KoinGraphTest` included).
- [ ] **Step 5:** Commit `feat(availability): publish the owner's busy time after each sync`.

### Task 7: The two push types in the four places

**Files:**
- `shared-data/.../data/remote/firebase/PushPayload.kt`: `CALENDAR_SHARE_REQUESTED`,
  `CALENDAR_SHARE_ANSWERED`, field `SHARE_MODE = "shareMode"`.
- `push-wording/.../PushWording.kt`: `PUSH_TEXT` entries and a `BodyArgs` case for the answered mode
  (three wordings by `shareMode`), plus `PushFields.SHARE_MODE`.
- The five `push_strings.xml`:
  - `push_calendar_share_requested_title` / `_body` — "%1$s asks to see your calendar";
  - `push_calendar_share_answered_busy_body`, `_titles_body`, `_declined_body`, with a shared title.
- `push-wording/push-keys.txt` and `app/src/main/res/raw/card_push_keep.xml`.
- `shared-data/.../PushDestination.kt` maps requested → `HOME` and answered → a new
  `CALENDAR_SHARING("calendar_sharing")`.
- `app/.../PushRouting.kt` maps both to `PushChannel.SCHEDULE`.
- `NavGraph`'s `PushDestinationEffect` and iOS `NativeShell.openDestination`:
  `CALENDAR_SHARING → Screen.Settings.route` (scrolled to the group is not required).
- Tests:
  - `PushRoutingTest`, `PushWordingTest`;
  - `PushWordingGoldenTest` — `NEWER_THAN_THE_MOVE` includes both, and the five languages;
  - `PushNotificationTest` (androidTest) — a `SHARE_MODE` branch in its `when`s, as `ENDS_AT` was
    added for the trial notices.

- [ ] **Step 1:** Write the failing tests named above, for both types and the three answers.
- [ ] **Step 2:** Run `node tools/check-invariants.js && node --test tools/test/*.test.js`.
  Expected: FAIL until all places agree.
- [ ] **Step 3:** Implement the four places, the keys and the routing.
- [ ] **Step 4:** Run the same, plus `./gradlew :push-wording:testAndroidHostTest testDebugUnitTest`.
  Expected: PASS.
- [ ] **Step 5:** Commit `feat(push): calendar share requested and answered`.

### Task 8: The viewer's source and state

**Files:**
- Create `shared-data/.../data/availability/AvailabilitySource.kt` — a listener on
  `availability/{familyId}__{coParentUid}` for the family on screen (`FamilyViewSource`).
- Create `shared-ui/.../presentation/common/CoParentCalendar.kt` — the state every screen reads:
  ```kotlin
  sealed interface CoParentCalendarState {
      data object None : CoParentCalendarState            // no co-parent, feature off, or no share
      data class Asked(val share: CalendarShare) : CoParentCalendarState
      data class Refused(val share: CalendarShare) : CoParentCalendarState     // declined or closed
      data class Granted(val share: CalendarShare, val intervals: List<BusyInterval>,
          val updatedAtMillis: Long?, val windowToMillis: Long?,
          val layerOn: Boolean, val inHeader: Boolean) : CoParentCalendarState
      data class Unavailable(val share: CalendarShare) : CoParentCalendarState  // granted, read refused or failed
  }
  class CoParentCalendarSource(...) { fun observe(): Flow<CoParentCalendarState>
      suspend fun setLayerOn(on: Boolean); suspend fun removeFromHeader(); suspend fun showAgain() }
  ```
  The two booleans live in `SecurePreferences` as `coparent_calendar_layer_<familyId>` and
  `coparent_calendar_header_<familyId>`, default `true`. `removeFromHeader` sets both false;
  `showAgain` sets both true.
- Register as a `single` in `commonUiModule`, like `ParentsSource`.
- Test: `shared-ui/src/androidHostTest/.../CoParentCalendarSourceTest.kt`:
  - `noneWithoutACoParent`
  - `noneWithTheFeatureOff`
  - `grantedCarriesTheIntervals`
  - `unavailableWhenTheReadIsRefused`
  - `followsTheFamilyOnScreen`
  - `removeFromHeaderTurnsTheLayerOff`
  - `noneAfterTheShareIsDeleted`

- [ ] **Step 1:** Write the failing tests.
- [ ] **Step 2:** Run `./gradlew :shared-ui:testAndroidHostTest --tests '*CoParentCalendar*'`.
  Expected: FAIL.
- [ ] **Step 3:** Implement. The co-parent comes from `CoParentOnScreen` — never from
  `PairingState.Paired.partner` (design item 12).
- [ ] **Step 4:** Run the same command. Expected: PASS.
- [ ] **Step 5:** Commit `feat(availability): the viewer's calendar state for the family on screen`.

### Task 9: The header avatar — both tabs, a toggle on the Calendar, a long press to remove

**Files:**
- Modify `shared-ui/.../presentation/common/FamilyAvatars.kt`:
  - `FamilyAvatarsAndGear` gains `coParent: CoParentAvatar? = null`;
  - `data class CoParentAvatar(val name: String, val photoUrl: String?, val layerOn: Boolean, val onToggle: (() -> Unit)?, val onRemove: () -> Unit)`.
- Behaviour:
  - Drawn first, in a slot.
  - With `onToggle` (Calendar) it is a `toggleable` ringed in `primary` when on, with a small
    `Icons.Default.Schedule` badge at `IconSizes.Inline`. Without it (Home) it is a picture.
  - `combinedClickable(onLongClick)` opens a `ConfirmationDialog`, and on the iPhone the native one
    through `ConfirmationDialog`'s existing branch.
  - It also carries a `customActions` semantics entry with the same removal.
  - The row's width rule stays: at most three slots in sight; the children scroll or go to "+n"
    sooner.
- Modify `BrandHeader.kt` (Home) and `calendar/components/CalendarHeader.kt` to pass it from
  `CoParentCalendarState.Granted` when `inHeader`.
- New strings in `calendar_strings.xml` (five locales):
  - `coparent_calendar_toggle` "%1$s’s calendar";
  - `coparent_calendar_remove_title` "Remove %1$s from the top bar?";
  - `coparent_calendar_remove_body` "Settings brings it back.";
  - `coparent_calendar_remove_confirm` "Remove".
  - Write the apostrophe `'` where straight; prefer "%1$s calendar" phrasing in languages that
    decline.
- Tests:
  - `app/src/test/.../FamilyAvatarsCoParentTest.kt` (Robolectric):
    - `homeShowsTheCoParentAsAPicture`
    - `calendarTogglesTheLayer`
    - `longPressAsksThenRemoves`
    - `talkBackHasTheRemoveAction`
    - `rowKeepsItsHeight`
  - Screenshots: add the header with a co-parent to `CalendarScreenshots` and `HomeScreenshots`.

- [ ] **Step 1:** Write the failing Robolectric tests.
- [ ] **Step 2:** Run `./gradlew testDebugUnitTest --tests '*FamilyAvatarsCoParent*'`. Expected: FAIL.
- [ ] **Step 3:** Implement and wire both headers.
- [ ] **Step 4:** Run the same command. Expected: PASS. Touch `.github/regenerate-request` for the new
  baselines.
- [ ] **Step 5:** Commit `feat(calendar): the co-parent's calendar toggle in both headers`.

### Task 10: Drawing the layer in Day, Week and Month, with its freshness line

**Files:**
- Create `shared-ui/.../presentation/calendar/CoParentBusy.kt`:
  ```kotlin
  internal fun busyOnDay(intervals: List<BusyInterval>, day: LocalDate, zone: TimeZone): List<BusyInterval>
  internal fun dayHasBusy(intervals: List<BusyInterval>, day: LocalDate, zone: TimeZone): Boolean
  ```
  Each interval is clipped to the day.
- Modify:
  - `DayWeekView.kt` — a trailing column per day, 12 dp wide in Week and 40 dp in Day. Blocks are
    `surfaceContainerHighest` with a dashed `outline` edge, through the existing `DashedBorder`.
    The label is "Busy" or the title on Day; nothing on Week's narrow column. The description is
    "%1$s: busy %2$s–%3$s". Not draggable; a tap shows a tooltip with the time.
  - `MonthView.kt` / `MonthCellPills.kt` — a 2 dp dashed `outline` mark along the tile's top edge,
    inset by the tile's padding, when `dayHasBusy`. The cell description appends "%1$s busy".
  - `components/CalendarMonthBar.kt` — under the bar while the layer is on: "%1$s’s calendar ·
    updated %2$s". It is relative time; past 24 h the line takes `onSurfaceVariant` and the
    "updated 2 days ago" wording, through `pluralStringResource`.
  - `CalendarScreen.kt` — reads `CoParentCalendarSource`, passes intervals when `Granted.layerOn`.
- Strings in `calendar_strings.xml` (five locales):
  - `coparent_busy` "Busy";
  - `coparent_busy_description` "%1$s: busy %2$s–%3$s";
  - `coparent_busy_cell` "%1$s busy";
  - `coparent_calendar_updated` "%1$s’s calendar · updated %2$s";
  - plurals `coparent_calendar_updated_hours`, `coparent_calendar_updated_days`.
- Tests:
  - `shared-ui/src/commonTest/.../calendar/CoParentBusyTest.kt`:
    - `clipsAnOvernightIntervalToEachDay`
    - `dayWithoutIntervalsHasNoBusy`
    - `allDayFillsTheDay`
  - Screenshots of Day, Week and Month with the layer, in both themes.

- [ ] **Step 1:** Write the failing pure tests.
- [ ] **Step 2:** Run `./gradlew :shared-ui:testAndroidHostTest --tests '*CoParentBusy*'`. Expected: FAIL.
- [ ] **Step 3:** Implement the helpers and the three views.
- [ ] **Step 4:** Run the same command and `./gradlew testDebugUnitTest`. Expected: PASS.
- [ ] **Step 5:** Commit `feat(calendar): draw the co-parent's busy time in day, week and month`.

### Task 11: The event form's warning

**Files:**
- Create `shared-ui/.../presentation/event/CoParentConflict.kt`:
  ```kotlin
  sealed interface CoParentConflict { data class Busy(val intervals: List<BusyInterval>) : CoParentConflict
      data class NotSharedAfter(val windowToMillis: Long) : CoParentConflict; data object Free : CoParentConflict }
  internal fun conflictFor(start: Instant, end: Instant, state: CoParentCalendarState): CoParentConflict?
  ```
  It returns null unless the state is `Granted`.
- Modify `AddEditEventScreen.kt`: while `isImportant` is on, an `InlineBanner(BannerTone.INFO)` under
  the Important row shows each overlapping interval ("%1$s is busy %2$s–%3$s", with the title in
  titles mode as "%1$s: %4$s, %2$s–%3$s") or "%1$s’s calendar is not shared after %2$s". Save is
  unchanged.
- Strings in `event_strings.xml` or the form's feature file (five locales).
- Tests:
  - `shared-ui/src/commonTest/.../event/CoParentConflictTest.kt`:
    - `overlapIsBusy`
    - `touchingEndsIsFree`
    - `pastTheWindowIsNotShared`
    - `nullWithoutAGrant`
  - Extend `AddEditEventScreenTest` with `importantEventShowsTheCoParentsBusyTime`.

- [ ] **Step 1:** Write the failing tests.
- [ ] **Step 2:** Run `./gradlew :shared-ui:testAndroidHostTest --tests '*CoParentConflict*'`.
  Expected: FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** Run the same command and `./gradlew testDebugUnitTest`. Expected: PASS.
- [ ] **Step 5:** Commit `feat(event): warn when an important event overlaps the co-parent's busy time`.

### Task 12: Settings' Calendars group, the answer sheet, the titles consent and the inbox row

**Files:**
- Create in `shared-ui/.../presentation/availability/`:
  - `CalendarSharingViewModel.kt` (`calendarSharingUiModule`): it exposes the two rows' states and
    calls `CalendarShareStore` and `CoParentCalendarSource`;
  - `CalendarSharingRows.kt` — the two `SectionRow`s;
  - `CalendarShareAnswerSheet.kt` — an `AdaptiveSheet` with Everything, Busy times only, No;
  - `CalendarTitlesConsentDialog.kt`.
- Modify:
  - `presentation/settings/SettingsScreen.kt` — a "Calendars" `GroupLabel` in the Sync group, after
    Google Calendar, only when `calendarSharing` and the family has a co-parent;
  - `shared/.../domain/changerequests/RequestInbox.kt` — `Waiting.calendarShare: CalendarShare?`,
    counted in `count`;
  - `FamilyAgreements.kt` and `withAgreements` — `calendarShareRequest: CalendarShare?`, placed when
    its `ownerUid == me` and status `REQUESTED`;
  - `shared-data/.../data/requests/FamilyAgreementsSource.kt` — observe
    `CalendarShareStore.observe(familyId, me)`;
  - `presentation/changerequests/InboxItems.kt` — `InboxItem.CalendarShare`;
  - `AgreementRows.kt` — `CalendarShareRequestRow`;
  - drawn by `ChangeRequestsScreen` and Home's `RequestActionCard` the way `ProfessionalRequestRow` is.
- Settings row states and actions are those of spec § Asking and answering.
- The titles consent dialog explains that titles may reveal health, relationships and other people,
  and that the co-parent reads them. Agreeing calls `setCalendarTitlesConsent(1)` and then the
  answer.
- Strings in a new `calendar_sharing_strings.xml` (five locales).
- Tests:
  - `shared/src/commonTest/.../changerequests/RequestInboxCalendarShareTest.kt`:
    - `aRequestToMeIsCounted`
    - `myOwnRequestIsNotCounted`
    - `anotherFamilysRequestIsIgnored`
  - `shared-ui/src/androidHostTest/.../CalendarSharingViewModelTest.kt`:
    - `askWritesARequest`
    - `askAgainOnlyAfterTheHold`
    - `everythingNeedsTheConsentFirst`
    - `narrowRewritesTheShare`
    - `closeIsClosed`
  - Screenshots of the group in each state, the sheet and the dialog.

- [ ] **Step 1:** Write the failing tests.
- [ ] **Step 2:** Run
  `./gradlew :shared:testAndroidHostTest :shared-ui:testAndroidHostTest --tests '*CalendarShar*'`.
  Expected: FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** Run the same and `./gradlew testDebugUnitTest`. Expected: PASS.
- [ ] **Step 5:** Commit `feat(availability): ask, answer and manage calendar sharing in Settings and Home`.

### Task 13: Wire contracts and the two-parent e2e test

**Files:**
- Wire contracts:
  - create `shared-data/src/commonTest/.../wirecontracts/CalendarShareWireContract.kt` and
    `AvailabilityWireContract.kt`;
  - list them in both `WireContracts.kt`;
  - hand-written fixtures in `app/src/test/resources/wire/calendar_shares/` and `wire/availability/`
    (an older shape without `titlesConsentVersion`, a newer one with an unknown key);
  - regenerate `wire/current/` with the `UPDATE_WIRE_FIXTURES=1` command.
- Create `app/src/androidTest/.../e2e/TwoParentAvailabilityTest.kt`. It covers the spec's e2e
  sequence, reading pushes through `EmulatorEnvironment.awaitQueuedPush`:
  - Bob asks; Alice grants busy; Bob sees no titles;
  - Alice consents and widens; Bob sees titles;
  - Alice narrows; Bob is refused, then reads busy;
  - Alice's second-family event Bob did not create is busy, untitled or absent as the rule says;
  - unpair removes both documents.
- Modify `tools/e2e/coverage.json`:
  - entries for `calendar_shares`, `availability`, `calendar_share_requested` and
    `calendar_share_answered`;
  - checklist `"3.51"`.

- [ ] **Step 1:** Write the contracts and fixtures. Run
  `./gradlew :shared-data:testAndroidHostTest --tests '*WireContract*'`. Expected: PASS after the
  fixture regeneration.
- [ ] **Step 2:** Write the e2e test.
- [ ] **Step 3:** Run `node tools/check-e2e-coverage.js`. Expected: PASS. The e2e itself runs in CI's
  `e2e` job with `full-ci`.
- [ ] **Step 4:** Commit `test(availability): wire contracts and the two-parent run`.

### Task 14: Legal texts, the device check and the project docs

**Files:**
- `docs/legal/PRIVACY-POLICY.md`: the new purpose, data, recipient, consent basis (titles with
  Art. 9(2)(a)), withdrawal and retention. Regenerate `web/privacy/` (`web/README.md`). The Google
  paragraph is left as it is (spec § Release).
- `docs/legal/RECORDS-OF-PROCESSING.md`: a new entry. `docs/legal/DPIA.md`: a new risk.
  `docs/legal/DATA-SAFETY.md`: calendar events shared with another user, optional.
- `docs/DEVICE-CHECKLIST.md` §3.51 (the spec's device checks) and `tools/manual-test-plan.js`
  `RULES` for the new paths.
- `CLAUDE.md`: a new item 53 under "Things that are easy to get wrong", stating the anti-goals and
  the two flags. Its first line is in item 3's spirit: "a private event still never reaches
  `events`".
- `docs/ROADMAP.md`: a new id `MON-26` with its status.

- [ ] **Step 1:** Edit the documents.
- [ ] **Step 2:** Run `node tools/check-invariants.js && node --test tools/test/*.test.js`.
  Expected: PASS (checklist sections exist; Google scope unchanged).
- [ ] **Step 3:** Commit `docs: calendar sharing in the policy, ROPA, DPIA, checklist and CLAUDE.md`.

### Task 15: CI on the branch, a draft PR and the green run

- [ ] **Step 1:** Push the branch and open a draft PR with the `full-ci` label (the owner asks for
  the PR when ready).
- [ ] **Step 2:** Read every job. The Regenerate workflow commits `48.json` and the new screenshot
  baselines. Review that PNG diff like any other.
- [ ] **Step 3:** Fix anything red by systematic debugging; re-run an infrastructure failure once.

---

## Self-review notes

- **Spec coverage.** Spec § → task:
  - Goal 1 → 3, 5, 12;
  - Goal 2 → 1, 2, 6;
  - Goal 3 → 3, 5, 12;
  - Goal 4 → 1, 3, 6;
  - Goal 5 → 10;
  - Goal 6 → 8, 9, 12;
  - Goal 7 → 11;
  - Goal 8 → 5, 12;
  - Ending → 4, 8;
  - Legal → 14;
  - Release flags → 6;
  - Tests → each task and 13.
- **Names used across tasks:** `CalendarShare`, `ShareMode`, `ShareStatus`, `BusyInterval`,
  `AvailabilityCodec`, `AvailabilitySources`, `CalendarShareStore`, `AvailabilityPublisher`,
  `AvailabilityRefresh`, `AvailabilityFlags`, `CoParentCalendarSource`, `CoParentCalendarState`,
  `CoParentAvatar`, `CALENDAR_TITLES_CONSENT_VERSION`.
