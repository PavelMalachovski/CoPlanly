# CoPlanly — device checklist

One script for the first session with a real phone. It covers everything the roadmap, CLAUDE.md
and `docs/AUDIT-2026-09.md` record as **written but never run on a device**. Written 2026-09-23
and brought up to date on 2026-09-25 against `main` @ `8ed7cb1` (PR #117 merged), which carries
everything this checklist describes: the integration branch `claude/charming-ritchie-d6uqz8` and
PR #99 are both on `main`, so their old markers are gone.

**How to use it.** Work top to bottom. The order matters: the checks that only work once (an
upgrade over old data, a first launch) come first, and the one that destroys an account comes
last. Tick the boxes as you go. When a check fails, write down what you saw and the logcat
lines, and go on to the next one. Do not fix things during the session.

**Per pull request.** You do not need the whole script for every PR. CI's sticky comment on each
pull request ("CI summary", posted by the `report` job) has a section **"Manual checks this PR
needs"**: `tools/manual-test-plan.js` maps the paths the PR changes to the sections below, with a
link to each. Run those; changed app files it cannot map are listed under it, so decide those by
hand. The same comment links the PR's debug APK — a **UI-only** build, because CI has no
`google-services.json`, so sign-in and sync do not work in it. For any check here that needs an
account, build locally as §1 describes. If you renumber a section, update `RULES` in that script
in the same commit; its test in the CI `invariants` job fails otherwise.

**To look at whole screens without a phone**, use the UI tour rather than this script: touch
`.github/ui-tour-request` on a branch and push, and `.github/workflows/ui-tour.yml` photographs
every main screen of the real app on an emulator — signed in, paired, with a family's worth of
data — in light, dark and Russian at font 1.3, and commits the PNGs and an `index.html` gallery to
the branch `ui-tour/<branch>` (`git fetch` it). It shows what is drawn; it proves nothing this
checklist asks for, and a skipped screen is listed in each variant's `manifest.json`.

**Markers**

| Marker | Means |
| --- | --- |
| **1P** | One phone, one account is enough. |
| **2P** | Needs two phones signed in to two paired accounts at the same time. A **fallback** is given where one phone can cover part of it. There is no emulator: a fallback means signing out and back in on the same phone. |
| **3A** | Needs three accounts: you plus two co-parents. |
| **iPhone** | Needs an iPhone (or a Mac) with Apple Calendar, as well as the Android phone. |
| **[CI]** | The `instrumented`, `e2e` or `upgrade` CI job already exercises the mechanism on an emulator (tables below). The phone still confirms it against real data and real services. |

**Warning: switching accounts wipes the phone's local data.** `AccountSwitchGuard` clears Room
when a *different* uid signs in. Records that already synced come back from the cloud. Records
that never synced, private events included, are gone. For that reason every one-phone fallback
that switches accounts comes after the checks that need local data.

**Logcat, used throughout.** Keep one terminal running this filter:

```bash
adb logcat -v time EncryptedDatabase:V DatabaseKey:V SyncService:V SyncWorker:V ChatMirror:V \
  MessageRepo:V ChatViewModel:V CoPlanlyMessaging:V PetsViewModel:V ChildInfoViewModel:V \
  CoPlanlyUpload:V CoPlanlyReceiptScan:V AccountDeletionService:V SelectedFamily:V \
  CustodyModelRepo:V HomeViewModel:V UserRepository:V HealthConsentManager:V \
  HealthConsentViewModel:V DepartedThreadSource:V AndroidOpenUrl:V AndroidRuntime:E *:S
```

`AndroidRuntime:E` is where a crash shows up, including a failed Room migration
(`IllegalStateException: A migration from N to M was required but not found` or
`Migration didn't properly handle`). A release build strips `Log.d/v/i` but keeps `Log.w/e`.

**Look at the screenshots before the phone.** Every pull request that touches Android uploads a
`screenshots` artefact from CI (the `screenshots` job: Roborazzi on Robolectric, no emulator).
Unzip it and open `index.html`; it filters by component, language, theme, font scale and palette.
It renders Home's cards (the Requests block and its Details sheet, the Money card in each
settle-up state, the week tiles and the handover card), the calendar's header, grid card and legend
sheet, the month grid with every layer, the calendar banners, a Settings group, an empty state,
the Expenses summary header, a chat thread, the event preview, the consent screen and the family
switcher chip — in light and dark, in all five languages, at 1.0× and 1.5× text, and in the
default and a purple/orange palette (`ScreenshotVariants` says which combinations). What those
images settle is marked **(screenshots)** below: the static look of a component. They cannot show
anything a device adds — the window before Compose's first frame, insets, the keyboard, motion,
TalkBack, AppCompat's per-app locale switching, or a screen assembled from real data — so those
checks stay. A check marked **(screenshots)** only needs a glance on the phone, or none.

**What CI now covers.** The `instrumented` job (API 26/30/35 emulators, debug build, Firebase mocked by
`fakeFirebaseModule`, Room real) runs these on every Android pull request, the `r8-runtime` job
(the minified `r8Test` build, API 30) runs the `R8JsonProbe` row, and the `web` job (no Android
at all: Chromium and Node against the Functions emulator) runs the `web-tests/` row. A check they cover is
marked **[CI]** below: CI saw the mechanism work, so on the phone it is a quick confirmation, and
a failure there points at something the emulator does not have — real Firebase, real data, a
Play install, a vendor skin.

| Test (`app/src/androidTest/...`) | Covers | What only the phone still adds |
| --- | --- | --- |
| `presentation/common/PickerDatesTest`, `LocalDatePickerDialogTest` | §3.1: every picker's conversion and both picker composables, tapped, in Prague, Kiritimati (+14), Los Angeles and Pago Pago (−11) | Each *screen* saving what its picker returned, and a stored date staying put across a zone change |
| `presentation/settings/PerAppLocaleTest` | §3.6: `setApplicationLocales` to cs/de/ru/uk renders Settings in that language | The Settings row itself, Android 13's system setting, and §4.2 (a Play install) — never CI |
| `data/export/ExportFileWriterTest` | §6: a CSV (RFC 4180, statement first, formula guard, both clocks, no private event) and a PDF that `PdfRenderer` opens, written through the real writer; the share intent's `FileProvider` URI and read-only grant | Real revisions from the server, the share sheet, and a spreadsheet or PDF app opening the file |
| `data/remote/firebase/PushNotificationTest` | §3.7 and every push's wording: real data payloads through `PushNotifier` (what `CoPlanlyMessagingService` hands each message to), read back from `NotificationManager.activeNotifications` — every worded type in English and German, composed in all five languages with its names shown; an unknown type (even with a `title`/`body`) and a push for another account post nothing; each tap's PendingIntent matched to its deep link, `familyId` extra and request code, two families kept apart; every type posted to its channel and naming its screen (D-13). Runs on all three legs, 16 KB included (not a Hilt test) | FCM delivering it, the shade as the phone's skin draws it, a tap actually switching family (§5.2), and the language on Android 12 or older when the app language differs from the phone's (a push follows the phone's there) |
| `presentation/navigation/MainNavigationSmokeTest` | A signed-in launch visiting Home, Calendar (month/week/day), Chat, Expenses and Settings without a crash; bottom bar on the tabs only; icon-only controls named and ≥ 48 dp | Everything that needs data, a co-parent or a server; TalkBack itself (§3.9) |
| `upgrade/UpgradeSeedTest` → `adb install -r` → `upgrade/UpgradeVerifyTest` (the **`upgrade` job**, API 30, not `instrumented`) | §2.1 and §3.9's SEC-5 box for **one release step**: the base build (the PR's base commit, or the previous `main`) writes a family's rows into eight tables through its own SQLCipher open path, plus a refresh token, settings and the telemetry answer into the sealed store; this build is installed over it keeping the data, and must open the database with the **recovered** passphrase (the wrapped value unchanged), run every migration to the newest exported schema, read every row back (six tables also through its own DAOs), leave the file ciphertext, and keep the preferences and the consent answer | An upgrade from a build older than the base (a longer migration chain), the plaintext → encrypted conversion of an install that predates SEC-2, a hardware-backed Keystore, a reboot between launches, and a real family's volume of data |
| `app/src/r8Test/.../R8JsonProbe` (`R8GsonProbe` until MON-24) — not an `androidTest`: the **`r8-runtime`** job runs it inside the *minified* `r8Test` build (`release` plus the probe) on API 30 | §4.1's stored-JSON half (Gson's until MON-24, `StoredJson`'s since, with the same bytes): a child's medical profile (blood type, intolerances, hereditary conditions, a dated vaccination), medications, activities, emergency contacts and school, and a pet, written through the real repositories into Room with the source key names and read back equal; custody swaps, the event draft, the chat and revision mappers (the Google Calendar `@Key` models had a case until google-api-client left in MON-24 phase 2; the import now reads Google's JSON by hand) | The Firestore document itself (the probe never signs in), the co-parent's phone reading it, a real Google Calendar import, and the telemetry check — a signed release build with a real `google-services.json` |
| `web-tests/verify-page.spec.js`, `calendar-feed.spec.js` — not an `androidTest`: the **`web`** job runs them with Playwright and Node against the Auth, Firestore and Functions emulators | §6's **verification page** in Chromium: receipts reserved and registered through the real callables, then the exported file (a match, with registered time, period, format and size), a copy with one byte changed (no match), the file against another record ID, the ID typed as people retype it, an unknown ID and a mere reservation (not found), a rate limit, a hostile server value shown as text; English and Czech, following the browser and switched by hand; 375 px wide with nothing scrolling sideways; only the fingerprint leaves the browser, and no uid, family id, e-mail or name is on the page or in the answer. The **calendar feed** (§3.11 and §3.13's feed boxes) through Mozilla's `ical.js` plus an octet-level RFC 5545 check — CRLF, 75-octet folding never inside a UTF-8 character, TEXT escaping, UID/DTSTAMP/DTSTART on every event, DTEND after DTSTART, UNTIL matching a floating DTSTART, unique and stable UIDs, every title round-tripping — for `buildFeed` in all five languages and for the real `calendarFeed` endpoint behind a link `createCalendarFeed` minted | The page **hosted** over https at its real address, and `EXPORT_VERIFY_URL` printed on a file; a file that travelled (e-mail, Drive, a USB stick) checked on a real computer in Safari or Firefox; a real calendar app (Apple Calendar on an iPhone, Google Calendar) subscribing to the link, refreshing, and drawing it |

**What the `e2e` job covers between two parents.** Two accounts in one emulator, each with the
production data layer, against the Auth, Firestore, Functions and Storage emulators and the real
`firestore.rules`/`storage.rules` (CLAUDE.md, "The `e2e` job"). Every shared collection, storage
path, push type and callable is either named by one of these tests or exempted with a reason in
`tools/e2e/coverage.json`, and CI fails when a new one is neither — so a two-phone feature arrives
here already exercised. A push is proved as far as the queue: the `notification_queue` document
addressed to the right parent with the right type and family. Its **delivery** is always the
phone's. A check below marked **[CI e2e]** is one of these, and the PR comment's manual plan says
so.

| Test (`app/src/androidTest/.../e2e/`) | Covers between the two parents | What only phones still add |
| --- | --- | --- |
| `TwoParentPairingTest` | Pairing on both phones, both slots, one conversation, `pairing_accepted` queued; a code naming its inviter before anything is linked, and refusing what the accept would (§5.7) | The QR scan, the pairing screens, the link opening the app |
| `TwoParentEventsTest`, `MultiFamilyTest` | Events through the sync's own query, a private event never on the server, tombstones; a second family's audience, the family learnt by the inviter's own pairing listener without taking over the screen (§5.2) | The grid as drawn |
| `MultiFamilyRecordsTest` | One parent in two families: with the second family on screen, an edit and a sync leave a child and a pet of the first family with that family's audience, marked synced on the writer's phone, and refused to the second family's parent (§5.2) | The forms; an older build on the writer's phone, which only the rules deploy refuses |
| `MultiFamilyCustodyTest` | One parent in two families keeps a custody schedule per family (schema 45): with the second family on screen it reads no schedule and a sync publishes none; its own schedule goes to its own document; switching back, the first family's document is untouched by the mirror and each family's schedule is in force on the phone (§5.2) | The calendar band and Home as drawn after a switch; the Today widget |
| `TwoParentChatTest`, `OneParentOnScreenTest` | Chat across the date line to unread, DELIVERED, READ; one parent's real screens (§5.1) | Two screens at once, displayed times, the push |
| `TwoParentAttachmentsTest` | Chat attachments and the vault, bytes and digests, a stranger refused (§5.5) | A viewer app opening the file |
| `TwoParentExpensesTest`, `TwoParentAgreementsTest` | A shared expense on the other parent's balance; the split ratio agreed, proposed, accepted, declined, withdrawn; the parenting plan's agreement lapsing on a reword, the other half unwritable | The Expenses and plan screens, the banners |
| `TwoParentFamilyRecordsTest` | Children and pets both ways with tombstones; records made before pairing shared and announced once | The forms |
| `TwoParentRecordPhotosTest` | Medical, pet, receipt and event photos (L-4): uploaded under the family's path, the co-parent's download matching its digest, a stranger refused, either parent deleting, no overwrite, the old flat paths closed; a photo taken before pairing moved into the family by `onFamilyCreated` and still opening for the co-parent after the uploader's phone writes its stale reference back (§3.10) | The thumbnails as drawn, a guest's screen without them, and the live bucket before `firebase deploy --only storage` |
| `TwoParentRequestsAndEventPushesTest` | Change requests accepted, declined, cancelled; no `event_created` from the sync; event revisions immutable, none for a private event | The request screens |
| `TwoParentCustodyTest` | A pattern proposed, accepted, declined in two zones; single-day and group swaps; a self-accepted swap refused | The grid's band, markers and banners |
| `OnScreenAgreementsTest` | A's **real app** answering B on screen: B's change request raises the calendar's inline banner, A opens the inbox from it and accepts, B holds it accepted and the event moved; B's custody proposal pops up on A's Home naming B, accepted then (a second one) declined; B's day swaps pop up on Home, one accepted, one declined; a seasonal layer A accepts makes today's month cell say "With B" (§3.11) | Two screens at once, the push that makes A look, the band's colours and motion, the plan citation line (§3.12), a child's own band (§3.13) |
| `OnScreenFamiliesTest` | A paired with B and C, B's family on screen: C's family reaching A's open app with no sync run by hand, B's staying on screen; C's message puts the dot on Home's switcher chip, named "New messages in another family"; C's row in the dialog says so; switching there makes the new-event form name C rather than B and brings C's thread onto the Chat tab, and A's reply reaches C (§5.2) | The push from the other family switching on tap, the chip on Expenses, TalkBack, change-request and schedule dots |
| `TwoParentAccessTest` | A calendar friend, a guest and a professional (two consents, never the chat, §5.4) redeemed and revoked; unpair on both phones with `pairing_removed`; a calendar feed serving shared events only until revoked; an export hash registered once and verified without an account; receipt photos; account deletion unpairing the co-parent (§7) | The invitation screens, a calendar app subscribing to the feed, the verification page |

---

## 0. Before the session: owner ops

> These steps are also in the release order of `docs/AUDIT-2026-09-play-final.md` §4 (phase B
> and C-5), which says which of them the closed test needs.

Without these, several checks below fail for reasons that have nothing to do with the app. Do
them the evening before, from the commit you will build the app from.

- [ ] **REL-1: `google-services.json` for `app.coplanly`.** Without it **a local build fails**
      ("No matching client found for package name 'app.coplanly'"). If the file is missing
      entirely, the build succeeds but the app crashes at launch in `FirebaseModule`.
  - [ ] Firebase console → project `coparently-a39c9` → Add app → Android → `app.coplanly`.
  - [ ] Download the new `google-services.json` into `app/`.
  - [ ] Google Cloud console → Credentials → the Android OAuth client: package `app.coplanly`,
        plus the **debug** SHA-1:
        `keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android`.
        If this is missing, Google sign-in fails with what looks like a generic error.
- [ ] **REL-3: the multi-family ops sequence, in this order** (`functions/README.md` → "Admin
      operations"):
  1. [ ] `firebase deploy --only functions`. Deploy from current `main` (it contains `6e4ec8e`,
         without which account deletion does not remove Storage files, §7).
  2. [ ] Invoke `backfillFamilyDocuments`.
  3. [ ] Invoke `backfillRecordFamilyIds`.
  4. [ ] `firebase deploy --only firestore:rules,firestore:indexes`.
  5. `repairChildAndPetAudiences` is **not** run: owner decision, 20 October 2026, recorded in
     `docs/legal/DPIA.md` R20. Records the October 2026 cross-family leak already wrote stay as
     they are until their own parent saves them again.

  If you run step 4 before step 3, each co-parent's expenses look empty on the other phone
  until step 3 has run.
- [ ] **REL-3 storage:** `firebase deploy --only storage`. Until this runs, **every photo upload
      is refused**, because the bucket still enforces the July rules, which know neither the
      family-keyed photo paths of L-4 nor `pet_photos/`/`medical_photos/` at all. That is a known
      failure, not a finding (§3.10). The same deploy is what lets the document vault and chat
      attachments upload at all (§5.5): they live under `family_documents/` and
      `chat_attachments/`, which the July rules refuse. Then run `purgeLegacyPhotoPaths` once
      (L-4; `functions/README.md`).
- [ ] **REL-3 accounts:** set `GOOGLE_OAUTH_CLIENT_ID` and `GOOGLE_OAUTH_CLIENT_SECRET` in
      `functions/.env` before the functions deploy. Without them, connecting Google Calendar
      cannot work.
- [ ] **MON-25 request clocks:** with the functions and rules deployed, invoke
      `backfillRequestClockSchedule` once (`functions/README.md`, "Request clocks on the server").
      Until the functions are deployed, a request that nobody answers is never told or ended on a
      build from MON-25 on (§5.9, §5.10).
- [ ] **iPhone phase 4 part C, pushes** (`functions/README.md`, "Pushes to an iPhone and the
      request reminders"; `iosApp/README.md`, "Pushes"), in this order:
  1. [ ] `firebase deploy --only firestore:rules` (the profile's bounded `timeZone`), then
         `firebase deploy --only functions` (the `apns` alert and the server's request reminders).
  2. [ ] Invoke `backfillRequestClockSchedule` again, so clocks already open get their reminders.
  3. [ ] **Apple Developer account:** the Push Notifications and App Groups capabilities on
         `app.coplanly`, App Groups on `app.coplanly.notifications` (the extension), the group
         `group.app.coplanly` on both, and an APNs authentication key.
  4. [ ] **Firebase console** → Project settings → Cloud Messaging → the iOS app: upload the APNs
         key. Without it no push reaches an iPhone, and nothing in the app says why (§3.43).
  5. [ ] **Apply for `com.apple.developer.usernotifications.filtering`** (Apple's request form).
         Until it is granted, a push the iPhone cannot word shows the neutral "You have a new update
         in CoPlanly." — expected, not a finding (§3.43).
- [ ] **Accounts:** at least two test accounts (A = you, B = co-parent). For the M-8 checks,
      add a third (C = a second co-parent). Also create one throwaway account for the deletion
      check in §7.
- [ ] **Tools on the PC:** `adb` (platform-tools); JDK 17+; `bundletool.jar` (from
      github.com/google/bundletool/releases, only for §4.2). On the phone: Developer options →
      USB debugging on.

---

## 1. Builds to prepare the evening before

All commands run from Git Bash in the repository root. Keep the resulting files side by side.

| # | Build | From | Command | File |
| --- | --- | --- | --- | --- |
| **A** | Last build **before SQLCipher** (plaintext DB, schema v33) | `f6bab3e` (PR #89 merge, the parent of SEC-2's `2dcc2ae`) | see below | `app-debug-OLD-v33.apk` |
| **A′** *(optional, stronger)* | Oldest build with the `app.coplanly` id (plaintext DB, schema **v24**) | `02be524` (REL-1) | same as A | `app-debug-OLD-v24.apk` |
| **B** | Current debug | `main` | `./gradlew clean assembleDebug` | `app/build/outputs/apk/debug/app-debug.apk` |
| **C** | Current **release**, signed with the debug key | same as B | see below | `app/build/outputs/apk/release/app-release.apk` |
| **D** | Current release **AAB** | same as B | see below | `app/build/outputs/bundle/release/app-release.aab` |

Why not older than `02be524`: before it, the applicationId was `com.coparently.app`, which
Android treats as a different app, so there is no upgrade path to test from it.

**A / A′: the old build, in its own worktree** so the main checkout is untouched:

```bash
git worktree add ../coplanly-old f6bab3e          # or 02be524 for A′
cp app/google-services.json ../coplanly-old/app/
(cd ../coplanly-old && ./gradlew assembleDebug)
cp ../coplanly-old/app/build/outputs/apk/debug/app-debug.apk ./app-debug-OLD-v33.apk
git worktree remove ../coplanly-old --force
```

It must be built **on the same PC** as B. Both builds are then signed with the same
`~/.android/debug.keystore`, and that is what lets `adb install -r` upgrade A to B in place.
All builds share `versionCode` 2, which Android accepts as an in-place update. If A′ does not
build under today's toolchain, skip it: A is the required run.

**C / D: release, signed with the debug key.** REL-2's upload keystore may not exist yet. The
debug key's SHA-1 is already registered (§0), so Google sign-in works on a release build signed
with it. The signing config reads four properties:

```bash
KS="$HOME/.android/debug.keystore"
./gradlew assembleRelease bundleRelease \
  -PCOPLANLY_RELEASE_STORE_FILE="$KS" -PCOPLANLY_RELEASE_STORE_PASSWORD=android \
  -PCOPLANLY_RELEASE_KEY_ALIAS=androiddebugkey -PCOPLANLY_RELEASE_KEY_PASSWORD=android
node tools/check-r8-mapping.js   # the same check CI runs; it must pass before C is worth installing
```

If the upload keystore from REL-2 already exists, use it instead, and register its SHA-1 as well.

---

## 2. First-launch and one-shot checks (in this order)

### 2.1 SEC-2 + Room migrations: upgrade over real plaintext data · 1P · **do this first**

These checks can be run only once per install. Room migrations 24→33 have never run on a device
either, and 33→36 have run only in CI.

**What CI now covers, and what it does not** (September 2026). `EncryptedDatabaseTest` runs in
the `instrumented` job on API 26, 30 and 35 with 16 KB pages, and converts a plaintext database
on every run. And the **`upgrade` job** ("Android — upgrade over main") does this section's
install-over for one release step on every pull request that reaches the database or the
preference store: it installs the **base build** (the PR's base commit, or the previous `main`),
has it write rows into events, a private event, expenses, a child, a pet, a message, a custody
model, the journal and the user through its own code — plus a Google refresh token, settings and
the telemetry answer into the sealed store — then `adb install -r`s this build over it and checks
from inside it that everything opens and is still there. Since `main` already ships SQLCipher,
what that job exercises is **encrypted → encrypted with the migrations between the two schema
versions**, not this section's plaintext conversion. The boxes below are marked **[CI]** where an
emulator already proves the same thing, so a failure there on a phone points at something the
emulator does not have. What CI does not cover is the reason this section still comes first:

- the plaintext file `EncryptedDatabaseTest` converts was written by the **current** Room schema,
  and the `upgrade` job's base build already encrypts — nothing in CI takes a file an older,
  pre-SEC-2 build wrote through the migration chain in the same launch as the conversion, and
  nothing upgrades across more than one release step;
- the emulator's Keystore is **software-backed**, not a phone's hardware (TEE/StrongBox) one;
- nothing reboots between two launches;
- the data is three rows in one table, not a family's real calendar, chat and medical profile.

Preconditions: a factory-fresh phone, or `adb uninstall app.coplanly`. Build A (or A′).

- [ ] Install the old build: `adb install app-debug-OLD-v33.apk`.
- [ ] Sign in as **A**. Go through onboarding and enter real-looking data:
  - [ ] a custody pattern;
  - [ ] 3+ events, including a **recurring** one and a **private** one;
  - [ ] a child with a medical profile (blood type, allergies, a vaccination);
  - [ ] a pet;
  - [ ] two expenses in two currencies;
  - [ ] if B is paired on another phone, a few chat messages both ways.

  Wait for one sync. Sync errors from the old build against the new rules are irrelevant here:
  what matters is the local rows.
- [ ] Confirm the file is **plaintext**:
      `adb exec-out run-as app.coplanly head -c 16 databases/coparently_database | od -c | head -1`
      prints `S Q L i t e   f o r m a t   3 \0`.
- [ ] Note the counts on screen: events this month, children, pets, expenses, messages.
- [ ] Install over it **without uninstalling**: `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
- [ ] Launch.
  - **Expected:** no crash. Every record from the old build is still there: the same counts,
    the private event, the medical profile, and the chat history. **[CI]** for one release step
    (the `upgrade` job: the base build's rows in eight tables, read back by SQL and through the
    new build's DAOs after its migrations); the older build and the real data are the phone's.
  - **If it fails:** a crash in `AndroidRuntime` naming a migration points to
    `DatabaseMigrations.kt`. `EncryptedDatabase: Could not open the database encrypted` means
    it fell back to plaintext and will retry next launch. That is safe, but it is a finding.
    `DatabaseKey: ... could not be unwrapped` is serious. The code is in
    `data/local/security/EncryptedDatabase.kt`, `SqlCipherMigration.kt` and `DatabaseKey.kt`.
- [ ] The file is now **ciphertext**: the same `head -c 16 | od -c` command prints random
      bytes, not `SQLite format 3`. **[CI]** for a current-schema file: the header check, plus
      the platform's SQLite refusing to read it.
- [ ] No leftover files: `adb shell run-as app.coplanly ls -la databases/` shows no
      `coparently_database.migrating*`, and `shared_prefs/` contains the `database_key` store.
      **[CI]**, including a killed conversion's leftovers (a stale export beside the original,
      an export whose rename never happened, a leftover beside an encrypted file).
- [ ] Run `adb shell am force-stop app.coplanly`, then relaunch twice. Everything still opens:
      the passphrase is **recovered** each time, never re-minted. **[CI]** within one process
      (recovered twice, by a second `DatabaseKey`, and on disk as soon as `mint` returns), and
      across a process death *and* an app replacement in the `upgrade` job (the wrapped value the
      base build stored is unchanged after the new build opened the database twice); the reboot
      below is the part left to the phone.
- [ ] **Reboot the phone**, then relaunch. It still opens: the Keystore key survives a reboot.
      *Not in CI* — phone only.
- [ ] Migrated rows get the new defaults:
  - [ ] Settings → Country shows **Czechia** (schema 33 default) and no state;
  - [ ] the custody pattern has **no** contact windows;
  - [ ] the parenting plan is empty but opens.
- [ ] **If this fails in any way:** `docs/legal/PRIVACY-POLICY.md` says the database is
      encrypted. That sentence comes out in the same commit as the fix (ROADMAP SEC-2).
- [ ] *(optional)* Repeat the whole section with **A′** (`02be524`, schema v24) to run
      migrations 24→36 on a device. Run `adb uninstall app.coplanly` first.

### 2.2 Fresh install: first run · 1P

Preconditions: `adb uninstall app.coplanly`, set the system to **dark** theme
(`adb shell cmd uimode night yes`), and install B. Android 13+ phone for the notification checks.

- [ ] **UX-13, dark cold start.** Record the screen:
      `adb shell screenrecord /sdcard/cold.mp4`, then in another terminal
      `adb shell monkey -p app.coplanly -c android.intent.category.LAUNCHER 1`. Stop after
      5 seconds and run `adb pull /sdcard/cold.mp4`. Step through frames.
  - **Expected:** no white frame between the launcher and the splash. The window is the dark
    background, then the brand-purple splash appears.
  - Repeat with `am force-stop` plus launch, three times.
  - Then set the **system** theme to light and the **in-app** theme to dark. A light window
    before the first frame is **expected**: the window follows the system theme, because the
    in-app choice is not known before Compose draws. Note it, but it is not a failure.
  - **If it fails:** look at `res/values/themes.xml` and `res/values-night/colors.xml`
    (`window_background`).
  - **(screenshots)** The *rest* of UX-13 — whether the light theme renders correctly once
    Compose draws — is in the artefact's `light` images; this device check is only about the
    window before the first frame.
- [ ] **REL-5, telemetry consent screen**, shown before sign-in on a fresh install. Its layout,
      in every language and at 1.5× text, is in the screenshots (`consent_screen`); on the phone
      check that it appears, and when.
  - **Expected:** the decline button comes first. It is outlined, **enabled**, and reads as a
    real choice rather than a disabled control. The default is off.
  - Decline. Later, Settings → App → **Usage statistics** shows the switch off.
  - In a debug build, collection stays off even if you grant consent (`ENABLE_ANALYTICS=false`),
    so the end-to-end check is in §4.1.
- [ ] **Privacy policy link hidden while the URL is blank.**
  - **Expected:** no "Privacy policy" link on the consent screen, and no such row in
    Settings → Account. `PRIVACY_POLICY_URL` is blank until REL-4 hosts the policy.
  - *(optional)* Build once with `-PCOPLANLY_PRIVACY_POLICY_URL=https://example.com`: both
    links appear and open the browser.
  - **If it fails:** `shared-ui/.../consent/TelemetryConsentScreen.kt` and
    `settings/SettingsScreen.kt`, which draw the link from `AppBuildValues.privacyPolicyUrl`
    (`androidBuildValues()` in `presentation/platform/AndroidPlatform.kt`); a link no app opens logs
    under the tag `AndroidOpenUrl`.
- [ ] **Notification permission is never requested on cold start.**
  - **Expected:** sign in and finish onboarding, and no system notification dialog appears.
  - **Expected:** the dialog appears the first time you (a) turn on Settings → App →
    Push notifications, or (b) pick a reminder chip in the event form.
  - To re-test, run `adb shell pm revoke app.coplanly android.permission.POST_NOTIFICATIONS`,
    then `adb shell pm clear-permission-flags app.coplanly android.permission.POST_NOTIFICATIONS user-set user-fixed`.
  - **If it fails:** `presentation/common/PermissionRequesters.kt` (`:shared-ui`),
    `presentation/common/AndroidPermissionChecks.kt` and `presentation/platform/AndroidPlatform.kt`
    (the app), `SettingsScreen.kt`, `AddEditEventScreen.kt`.
- [ ] **After the Firebase BoM 34 move (audit L-2)**: every Firebase SDK moved a major version
      at once (`-ktx` artifacts gone, BoM 33.7 → 34.4). CI compiles and runs the emulator suites
      against them, but not a real project, Google sign-in or FCM.
  - **Expected:** Google sign-in and email sign-in both complete; a sync brings the co-parent's
    events; a push arrives (a chat message from the second phone); a photo upload succeeds (a
    receipt or an event image — record photos need `firebase deploy --only storage` first).
  - **If it fails:** `app/build.gradle.kts`'s Firebase block, `di/FirebaseModule.kt`; logcat for
    `NoSuchMethodError`/`ClassNotFoundException` under `com.google.firebase`.
- [ ] **Onboarding, co-parent first** (CLAUDE.md item 22). The wizard opens on the co-parent
      step. "Next" and "Not now" behave the same, which is a known open item (AUDIT §4.2).
- [ ] **Four steps, and the schedule in place** (new-user review, October 2026). After the link
      come the notification question, a profile (name, colour, country — the phone's region
      preselected) and the custody schedule. Pick "Week on / week off": the month under the form
      shows the two colours, a handover mark and the legend; change the start date and the month
      follows. Finish opens Home on today. An unpaired account, or the first parent of a pair, sees
      the form; Settings → Custody then holds the same schedule.
- [ ] **The second parent confirms, never proposes** (2P). Bob pairs with Alice after she saved a
      schedule. His schedule step shows her schedule in the month, with **Looks right** and
      **Propose a change**. Looks right opens Home, and Alice's phone shows **no** proposal.
      Offline at that step: "Checking…" and then the form, whose Finish saves nothing over a
      document it could not read.

### 2.3 What signing in agrees to (L-12) · 1P

Preconditions: signed out (or the fresh install of §2.2, before signing in). Build B has
`PRIVACY_POLICY_URL` and `TERMS_URL` blank until REL-4 hosts the documents.

- [ ] **The age line is always there.** On the sign-in screen, in both modes (sign in and create
      an account), a line under the form says CoPlanly is for parents and guardians aged 18 or
      over and that continuing confirms it. It names **no** terms of service while `TERMS_URL` is
      blank, and no link sits under it.
- [ ] **The terms clause only comes with its link.** Build once with
      `-PCOPLANLY_TERMS_URL=https://example.com/terms -PCOPLANLY_PRIVACY_POLICY_URL=https://example.com/privacy`.
      The line now also says continuing accepts the terms of service, and two text buttons sit
      under it, **Terms of service** and **Privacy policy**; each opens the browser at its
      address. With only one URL set, only that button appears, and the terms clause only with
      the terms URL.
- [ ] **Settings follows the same URLs.** In that build, Settings → Account shows a **Privacy
      policy** row and a **Terms of service** row, each opening its address. In build B neither
      row exists.
- [ ] Check the line in German and Russian at 1.5× text: it wraps, nothing is cut off.
- **If it fails:** `shared-ui/.../auth/AuthLegalNotice.kt`, `consent/TelemetryConsentScreen.kt` and
  `settings/SettingsScreen.kt`, which read `AppBuildValues` (`androidBuildValues()` in
  `presentation/platform/AndroidPlatform.kt`; a link no app opens logs under the tag
  `AndroidOpenUrl`), the `publishedTermsUrl`/`publishedPrivacyPolicyUrl` values in
  `app/build.gradle.kts`.

---

## 3. Everyday checks: one phone

Signed in as A, with some data (the §2.2 install). Unless a check says otherwise, keep the system
language as it is.

### 3.1 Date pickers: the off-by-one fix · 1P [CI]

**[CI]** Every picker below now opens one of two composables (`LocalDatePickerDialog`, or the
child/pet `DatePickerDialog` that wraps it) and converts through `PickerDates`; CI taps both in a
UTC+1, +14, −8 and −11 zone and checks the highlighted and the returned day. What is left here is
each screen's own save and the stored date surviving a zone change, so one UTC+ and one UTC−
pass over the list is enough.

Material3 date pickers work in UTC-midnight millis. Before the fix, east of Greenwich the picker
highlighted the previous day, and west of it the app saved the previous day. Test in **one UTC+
zone and one UTC− zone**.

Preconditions: Settings → System → Date & time → automatic time zone **off**. Choose e.g.
**Tokyo (UTC+9)**. Then run `adb shell am force-stop app.coplanly` so the app starts in the new
zone.

For each picker, choose **the 15th of next month**. Check three things: the field shows the
15th; reopening the picker highlights the 15th; and after saving, the record shows the 15th in
its list or calendar.

- [ ] Event form: **start date**.
- [ ] Event form: **recurrence end date**.
- [ ] Change request: open an event **the co-parent created** → Request change → new date
      (`RequestChangeScreen.kt`). This needs B's event: do it on the paired phone, or come back
      to it after §5.
- [ ] Child: **date of birth** (the shared `childinfo/components/DatePickerDialog.kt`).
- [ ] Child → medical → **vaccination date** (`VaccinationListEditor.kt`).
- [ ] Pet: **date of birth**.
- [ ] Profile and onboarding date of birth (the same dialog).
- [ ] Expense date and custody start date (these were already right, so this is a regression
      check).

Then switch the zone to **New York (UTC−4)** or **Honolulu (UTC−10)**, force-stop, and:

- [ ] Reopen every record above. Each **still shows the 15th**: a stored date does not move
      when the zone changes.
- [ ] Repeat the pick-and-save on two of the pickers in this zone.

**If it fails:** look for `ZoneOffset.UTC` versus `systemDefault()` in the named file. Set the
zone back to automatic afterwards.

### 3.2 Motion · 1P

- [ ] **Tabs fade through** (Home ↔ Calendar ↔ Chat ↔ Expenses): a short fade and a slight scale,
      about 300 ms, with **no horizontal slide**.
- [ ] **Detail screens push:** the gear, an event and Friends slide in from the right, and Back
      slides out. Friends, Friend detail and Friend profile no longer use a slow 700 ms
      crossfade.
- [ ] Opening a tab from a detail screen, or returning to one, still slides.
- [ ] Month paging settles the same way in both swipe directions (a 500 ms tween).
- [ ] **Reduced motion.** Turn on Accessibility → Remove animations, or set Developer options →
      Animator duration scale to *off*, then cold-start the app.
  - Tweens become instant.
  - The Auth logo does **not** pulse, and a list waiting on the network shows still grey
    placeholders rather than a sweeping shimmer (`rememberReducedMotion` in
    `presentation/theme/Motion.kt`).
- [ ] **One splash** (October 2026 audit, D-25). Force-stop the app and launch it from the icon,
      signed in, three times.
  - The system splash (the icon on the brand indigo) goes straight to Home. No second screen with
    the "CoPlanly" wordmark and a tagline follows it, and the "Loading…" screen does not flash
    between them.
  - The splash never stays for more than about 1.5 s; on a slow first start the loading screen
    shows after that instead.
- [ ] **Forms push:** "+" on the calendar, an expense, a child and a pet form slide in from the
      right like any detail screen — none of them zooms in from the middle. The event form's
      "whose day" cards grow slightly when chosen, without a bounce.
- [ ] **Predictive back over edits** (Android 14+, gesture navigation). Open an expense, change the
      amount, and start a back swipe without letting go: the form shrinks a little under the
      finger. Let go early and nothing happens; finish the swipe and "Discard changes?" appears.
      With nothing changed, the same swipe goes straight back.
- [ ] **A rail on a wide window.** Turn the phone on its side, or open the app on a tablet or an
      unfolded foldable: Home, Calendar, Chat and Expenses sit in a rail down the left edge,
      with Chat's unread badge, instead of a bar along the bottom. A detail screen hides it as
      it hides the bar. Upright on a phone, the bar is back.
- [ ] **One column on a wide window** (week 6). On a tablet, or with the phone on its side, open
      Settings, an expense and the event form. Each is a column about 640 dp wide in the middle,
      its top bar included, with the window's background either side. Home, Calendar, Chat and
      Expenses still use the whole width beside the rail. Upright on a phone nothing changes.
- [ ] **Rotation keeps a child's or a pet's form.** Edit a child: type a name, add a medication and
      an allergy, then rotate the phone. Everything typed is still there, and Back still asks
      before dropping it. The same for a pet's breed and vaccination.
- [ ] Not a pass/fail check: write down anything in AUDIT §3.3 points 1–7 that still looks wrong
      on the phone. Of those points, forms scaling from 0.8 and the one bouncy spring are fixed;
      the three expand/collapse styles, the calendar's four ways of moving, the Settings chevron,
      the banners without enter/exit and the bottom sheets are what is left to look at.

### 3.3 Parent colour reaches every screen (UX-15) · 1P, full check 2P

Settings → App → **My colour** → choose a **non-default** colour (purple or orange), then
once more with **Custom**: the hue strip under it has no teal (that is the calendar friend's), and
the swatch beside "Custom" follows the slider. Since October 2026 the colours are brighter: the
custody wash is about 20 % in the light theme and 30 % in the dark one, and every event dot sits
in a ring of the day's own grey.

Since 24 October 2026 **My colour** is a grid of eighteen named colours, five to a row, then
**Custom**: TalkBack names each swatch and says which is selected; the chosen one carries a ring
and a check. Pick **Banana** — in the light theme the calendar draws it ochre, as the swatch shows
— and **Flamingo** with the co-parent on **Tomato**: the two are under 30° apart, so one of you is
drawn in another colour on both phones. On the co-parent's previous build a grid colour reads as
"not chosen" (the slot default). Onboarding still offers the four originals.

**(screenshots)** The `purpleorange` images already show the month grid (wash, dots, handover
triangle, contact-window corner), Home's today card, week timeline and handover hero, the event
preview, the Expenses split bar and the family switcher. A pink or blue in any of them is the
bug, found without a phone. Spend the device time on the surfaces the screenshots do not render:
Day/Week, the event form, Filters, Custody setup and the onboarding picker.

- [ ] Every surface below shows the new colour, not pink or blue:
  - [ ] Month grid: the custody wash (about 20 % light, 30 % dark), event dots in their ring,
        handover triangle. **Dark theme:** a day reads as clearly pink, blue, purple or orange —
        not maroon or brown — and a holiday's red number is still easy to read on it.
  - [ ] Day/Week: hour-cell wash, event blocks (fill, border, accent), and the **custody band**,
        whose label must be readable. The band uses the deep tone, with black or white text
        chosen by contrast.
  - [ ] Event form owner cards, and the event preview sheet.
  - [ ] Calendar → Filters: the parent labels.
  - [ ] Expenses: the split bar in the summary header.
  - [ ] Custody setup: the pattern grid, the 14-day preview, the legend.
  - [ ] Home: the today card and the week card.
  - [ ] The onboarding profile step's picker, if you pass through it.
- [ ] Known and not a failure: the white day numbers on Custody setup's 14-day preview sit on
      the hue at 70% and may be hard to read. Write down how it looks.
- [ ] **2P:** B picks a *different* non-default colour. Each phone then shows both parents'
      chosen colours. If both picked the same colour — or two custom hues less than 30° apart —
      one of them is drawn in a preset clear of the other (`ParentPalette.of`): the parent in
      slot 2, or, when only one of them ever chose, the one who did not. Both phones agree.
- [ ] **2P, live:** with both phones open on the calendar, B changes their colour (a preset, then
      a custom hue). A's calendar, Home and Settings → Expense split follow **within seconds,
      without reopening the app**. Then A changes theirs and B's phone follows the same way. It
      used to wait for the app to be reopened: the co-parent's profile was read once, not listened
      to.
  - **Fallback (1P, after §2 is done):** sign in as B on the same phone, pick a colour, sign
    back in as A. A's screens now show B's choice for B.
- **If it fails:** a raw `CoPlanlyColors.MomPink`/`DadBlue` in that screen is the bug
  (CLAUDE.md design item 12). `theme/ParentColors.kt`.

### 3.4 Holidays by country and Land (MON-13) · 1P

Settings → App → **Country** (and **State** when it appears). Open the calendar at
October–November 2026 and check the dates below.

- [ ] **Czechia:** 28 Sep, 28 Oct, 17 Nov drawn. The coverage note mentions school vacations.
      **29–30 Oct 2026** carry the school-vacation line (below).
- [ ] **Slovakia:** 1 Nov drawn. **15 Sep 2026 and 17 Nov 2026 not drawn** (both are working
      days by law in 2026). The note says school vacations are shown and the spring holidays need
      a region. **Day view on 29 Oct 2026** is labelled "Jesenné prázdniny" (app in Slovak or
      matching language) or "Autumn vacation"; **Day view on 17 Feb 2027** has no label (no kraj
      chosen, so no spring week).
  - A **Region (kraj)** row appears under Country (and region chips in the onboarding profile
    step), listing the eight kraje by their Slovak names after "Nationwide only".
  - **Banskobystrický kraj**: the note now says its spring holidays are shown; **17 Feb 2027**
    is labelled "Jarné prázdniny"/"Spring vacation" and 15–19 Feb 2027 carry the school-vacation
    line; **24 Feb 2027** has no label. **Košický kraj**: 22–26 Feb 2027 instead.
  - Change the country to Germany with a kraj chosen: the row turns into **State**, shows
    "Nationwide only", and no Slovak spring week stays on the grid.
- [ ] **Germany**, no state: 3 Oct drawn, and the note asks you to pick a state to add its
      school vacations and public holidays. **Day view on 2 Nov 2026 has no label.**
  - **Bavaria** adds 1 Nov and 6 Jan 2027, and the note now mentions school vacations.
    **Day view on 2–6 Nov 2026** is labelled "Herbstferien"/"Autumn vacation", and on
    **18 Nov 2026** "Buß- und Bettag" as a school-free day.
  - **Saxony** adds 31 Oct and **18 Nov 2026** (Buß- und Bettag, a public holiday there — the
    day's cell is tinted as a holiday, unlike Bavaria's).
  - **Berlin** adds 8 Mar 2027; **Day view on 19 Oct 2026** is labelled "Herbstferien".
  - Change the country to Austria: the state row disappears and Bavaria's days go.
- [ ] **Austria:** 26 Oct, 1 Nov, 8 Dec drawn. There is no state picker. The note says the
      nationwide school vacations are shown and the semester and summer breaks are not. **Day view
      on 28 Oct 2026** is labelled "Herbstferien"; **2 Nov 2026** "Allerseelen".
- [ ] **School-vacation line on the month grid, and how it looks.** Germany → Bavaria, month
      view, **November 2026**: 2–6 Nov and 18 Nov each carry a thin grey line along the cell's
      bottom edge; the days around them do not. Then Czechia, **December 2026**: 23–31 Dec carry
      it, **24–26 Dec included** (public holidays inside the break keep both the red tint and the
      line), and the January days the last row borrows (1–2 Jan 2027) carry it too, fainter, like
      the custody band there. Judge it in **light and dark theme**, on a custody-coloured cell, on
      a weekend and on a Wednesday with a contact-window corner: the line must read as a line
      under the cell — never as a colour of its own, a parent's hue or the friend's teal — and must
      not hide whose day it is. Swipe between October and November: **the grid does not change
      height** (the reason the old month banner was removed). Then **Czechia, July–August 2026**:
      every cell carries it; record whether that reads as calm texture or as noise — that is the
      owner call ROADMAP MON-13 names. With TalkBack, a vacation day reads its vacation's name,
      and 24 Dec reads "Christmas Eve" and "School vacation".
- [ ] **Settings → App → Data sources and licences** opens a screen with an up-arrow and no
      bottom bar; the OpenHolidays row names ODbL 1.0, and tapping the licence row opens
      opendatacommons.org in the browser. Check the screen in one non-English language.
- [ ] **Russia:** 4 Nov drawn.
- [ ] **Ukraine:** nothing drawn, and the note says holidays are suspended under martial law.
- [ ] **Other:** nothing drawn, and the note says so.
- [ ] Holiday names: with the app language matching the country (e.g. Deutsch with Germany),
      the local name shows; otherwise the English name.
- **If it fails:** the data is pinned by `HolidayReferenceTest` (public holidays) and
  `SchoolVacationReferenceTest` (school vacations), so suspect the rendering or the setting
  (`domain/holidays/HolidayCountry.kt`, `HolidayLocation`) rather than the tables — unless a
  ministry has changed a published date since the pinned dataset commit, in which case regenerate
  with `tools/generate-school-vacation-fixture.py`.

### 3.5 Contact windows (MON-6b) · 1P

Custody setup → **Contact windows** → add one on **today's weekday**, 15:00–19:00, for the parent
who does **not** have today.

- [ ] **Month:** today's cell has a small corner triangle in the window parent's full colour. The
      weekend grey, custody band and handover diagonal still read as before.
- [ ] **Day/Week:** a 15:00–19:00 band in the window parent's tint, with a full-colour edge. On
      a weekend day the grey shows through inside the band.
- [ ] Add a window naming the parent who **already has** that day. It is **not drawn**.
- [ ] **Home today card:** under "whose day it is", a line reads
      "15:00–19:00 · contact with <name>" in the window parent's colour. **(screenshots)** `home_today_card` and
      `calendar_month_grid` show the line and the Month corner from fixed data; on the phone,
      check that a window you *saved* reaches them.
- [ ] The existing MON-6 midweek toggle still behaves as before (a whole day with overnight).
      Its warning now points to contact windows.
- [ ] **2P, mixed versions:** one phone on build A (`f6bab3e`, which has no windows) and one on
      B. Try a swap and a proposal each way. Windows survive a write from the newer phone. A
      write from the old phone may drop them, and that is allowed. A proposal or swap from the
      new phone never *changes* them. There is no one-phone fallback: the rules suite
      (`custody-models.test.js`) is the substitute. **[CI]** the wire contracts
      (`WireContractTest`, `custody_models` fixtures) run both builds' mappers over each other's
      documents: an older build's document keeps its missing `contactWindows` key through a write,
      an unreadable window survives a swap write verbatim, and the `upgrade` job has the *previous*
      build read this one's pattern and swap writes. The phone still shows the grid each build draws
      and the real timing of two syncs.
- **If it fails:** `presentation/custody/ContactWindowsSection.kt`, `MonthView.kt`,
  `DayWeekView.kt`, `CustodyResolver.contactWindowsResolver`; tag `CustodyModelRepo`.

### 3.6 Per-app language picker, debug APK part · 1P [CI]

**[CI]** `PerAppLocaleTest` sets each of cs, de, ru and uk through
`AppCompatDelegate.setApplicationLocales` and sees Settings render in it on API 30 — so
`MainActivity` is still an `AppCompatActivity` and composition follows the choice — and that
Compose's own `Locale.current`, which the text read through Compose Multiplatform's resources
follows (MON-24 phase 2: the colour names, the confirm and cancel of a dialog, Retry, the offline
line), names the same language. It does not tap the Settings row, and it cannot see Android 13's
system setting or a Play install.

- [ ] Settings → App → **Language** → **Deutsch**, while the phone is in another language. The
      UI switches at once.
- [ ] Force-stop and relaunch: still German.
- [ ] On Android 13+, system Settings → Apps → CoPlanly → Language shows Deutsch. Change it there
      and the app follows.
- [ ] Go through Čeština, Русский, Українська and English, then back to **System default**.
- [ ] On Android 12 or older, with the app in Deutsch and the phone in another language: Settings →
      App → **My colour** names its colours in German, and a dialog's **Abbrechen** is German too
      (both are read through Compose Multiplatform since MON-24 phase 2).
- [ ] The owner's rule (4 November 2026, `AppLocale`): the phone's **first** language when the
      app ships it, otherwise English, and a per-app choice wins. With the app on **System
      default**:
  - [ ] Phone languages **Slovak then Czech**: the whole app is **English** — a dialog's confirm
        and cancel, Retry, the offline line, the colour names, the snackbars and the dates
        included. Note any line in Czech or Slovak.
  - [ ] Phone languages **Czech first** (then anything): the whole app is **Czech**, dates
        included.
  - [ ] With the phone in Slovak then Czech, a push (ask the co-parent to send a message or a
        swap), a request reminder and the Today widget are **English** too; with the phone in
        Czech first, they are Czech.
  - [ ] With the phone in Slovak, a new expense still offers euros (the phone's region is read
        from the phone, not from the app's English).
  - [ ] With the phone in Slovak then Czech and the system clock on its default ("Use locale
        default" on; 24-hour format not forced either way), the European English formats: every
        time is **24-hour** — Day and Week view's hour gutter ("09", "13"), an event's time, the
        event form's time picker, a push's "Answer by", a request reminder, an event reminder and
        the Today widget; dates put the day first ("Wed, 4 Nov", "4 Nov 2026") with English
        month names; an amount reads **"1,234.50 €"** (Android 11 and later) or **"1.234,50 €"**
        (Android 8–10), the symbol after the number. Note anything 12-hour ("6:00 PM") or
        month-first ("Nov 4").
  - [ ] The same phone with **24-hour format turned off** in system settings: every one of those
        times is 12-hour instead — the parent's own setting wins.
- [ ] A per-app choice wins: Settings → Language → **Deutsch** on a phone in Slovak then Czech, or
      in Czech: the app, a push and the widget are **German**. On Android 12 or older, force-stop
      the app, then have a push arrive before opening it: still German.
- [ ] **Android 12 or older**, phone in Slovak then Czech, app in **Deutsch**: Settings → Language →
      **System default**. The app closes and opens again on Home by itself, and then reads in the
      rule's language — **English** here (Czech on a phone in Czech first) — everywhere, dates and
      the dialogs' buttons included; nothing German or Slovak is left. Force-stop and relaunch:
      still English. Choosing **System default** again restarts nothing. On Android 13 or later the
      same steps switch the language without a restart.
- [ ] Known and not a failure (AUDIT §4.2): Home's dates may keep the old language until the
      process restarts.
- **(screenshots)** Whether each translation *fits* — clipping, ellipsis, wrapping at 1.5× text
  in German and Ukrainian — is in the artefact for the components it renders. This section is
  about the picker switching the language, which only a device shows.
- The install that matters is the Play-like one in §4.2. A sideloaded APK always contains every
  language, so this part cannot catch the split bug.

### 3.7 Push opt-out switch · 1P, full check 2P [CI]

**[CI]** The JVM test `FcmServicePushSwitchTest` pins this device's side of the first two boxes:
off deletes `fcmToken` from `users/{uid}` and the token itself, on writes a fresh token back,
and while off nothing re-registers one. `PushNotificationTest` (instrumented) pins what arrives:
a push for another account posts nothing and triggers no sync, every type is worded in the
reader's language, posts to its own channel (chat, schedule, money, family — D-13) and names the
screen its tap opens, and the tap carries the family. What only the phones add: the console
showing the field gone, the OS permission turning the switch off, a real push arriving or not, and
the tap actually landing on that screen.

- [ ] Settings → App → **Push notifications** off. In the Firebase console → Firestore →
      `users/{A's uid}`, `fcmToken` is removed or empty.
- [ ] Turn it on. The token is back. If the OS permission is denied, the switch shows off.
- [ ] **2P:** with push **on**, B creates an event and a push arrives on A. Turn A's push off,
      have B create another event, and no push arrives. Turn it on again and pushes arrive.
- [ ] **2P:** sign A out. B's next event must **not** arrive on A's phone
      (`FcmService.unregisterToken` runs on sign-out).
- [ ] **2P, D-13:** tap B's event push on A: the **calendar** opens, not Home. A day-swap offer
      opens Home (where it is answered), a change request the inbox, a split proposal Expenses.
      System Settings → Apps → CoPlanly → Notifications lists **Messages, Schedule, Expenses,
      Family** and no "CoPlanly notifications"; muting Expenses silences B's split proposal and
      not B's event.
- **If it fails:** tag `CoPlanlyMessaging` (it also logs when it drops a push addressed to
  another uid); `data/remote/firebase/FcmService.kt`.

### 3.8 Receipt OCR, on-device only · 1P

- [ ] Expenses → add → scan a real paper receipt. The camera permission is asked at this moment,
      not earlier.
- [ ] The amount (and the date or merchant, where the receipt has them) is prefilled.
- [ ] Put the phone in **airplane mode** and scan again. It still works: ML Kit's text model is
      bundled, and nothing leaves the phone (CLAUDE.md item 10).
- **If it fails:** tag `CoPlanlyReceiptScan`; `data/mlkit/MlKitReceiptTextRecognizer.kt`,
  `ExpenseViewModel.scanReceipt`.

### 3.9 Other things only a phone shows (AUDIT-2026-09 §5) · 1P

- [ ] **Insets**, in light and dark: on every tab, look for a doubled gap above the top bar or
      above the bottom bar.
- [ ] **Keyboard:** type in the chat composer, the event form, the expense form, the onboarding
      profile step and above the custody Save bar. Does the keyboard cover the field? Nothing
      uses `imePadding()` today.
- [ ] **Home → tap an event.** The preview sheet opens, Edit works from it, and there is no
      Delete (Home passes `onDelete = null`).
- [ ] **TalkBack:** delete an expense through the actions menu, and toggle "Private" on an event.
      Each switch announces its name. (**[CI]** checks only that icon-only controls on Home,
      Calendar, Chat, Expenses and Settings carry a label and are at least 48 dp — on empty
      screens. TalkBack's reading order and the controls that appear with data are still yours.)
- [ ] **Google Calendar** connect and import. This needs REL-3's OAuth env and a functions
      deploy. It also covers SEC-5 (tokens in `EncryptedPreferences`): relaunch the app and the
      account stays connected.
  - **If connecting fails, the message names the step** (October 2026, `GoogleSignInFailure`).
    "Google refused the sign-in (error N)": Google's own sign-in said no. Error 10 means the
    build's package (`app.coplanly`) and signing SHA-1 are not registered on an Android OAuth
    client of the project; a Play install is signed with the Play app-signing key, a sideloaded
    one with the upload or debug key, and each needs its own fingerprint. "Google signed you in,
    but CoPlanly could not finish connecting (…)": the `exchangeGoogleAuthCode` function failed,
    and the bracket says why. `oauth-not-configured`: the functions were deployed without
    `GOOGLE_OAUTH_CLIENT_ID`/`GOOGLE_OAUTH_CLIENT_SECRET` in `functions/.env` (a deploy from a
    checkout without that file drops them); deploy again from one that has it.
    `google-refused: unauthorized_client` or `invalid_client`: those two are not the web client
    `default_web_client_id` names, or the secret was rotated. `NOT_FOUND`: the function is not
    deployed in `europe-west3`. The function's log line "Google token endpoint failed" carries
    Google's full answer.
- [ ] **Google is asked to read, and nothing more** (October 2026, `GoogleCalendarAccess`). The
      OAuth consent screen's Data access must list `.../auth/calendar.events.owned.readonly` first
      (`docs/AUDIT-2026-09-play-final.md` A-7). Connect afresh: Google's consent lists one
      Calendar permission, "See the events on Google calendars you own", and nothing that edits or
      deletes. **Sync from Google Calendar** imports the primary calendar, including an event
      somebody else invited you to, which sits on your calendar too; each imported event opens
      with **Private** on, and the co-parent's phone never shows it. A connection made on the
      previous build (the full `calendar` scope) still imports after this build is installed over
      it, without reconnecting. Since MON-24 phase 2 the import calls `events.list` through Ktor
      (`shared-data/`, `GoogleCalendarApi`) instead of google-api-client, with the same request
      (`GoogleCalendarRequestShapeTest`); run this check once on that build: an all-day event and a
      weekly one land on their days, and an import past a page (over 250 events in the year) is
      whole.
  - **If it fails:** an import that ends the connection at once with "Access expired or was
    revoked" (Google's 403 `insufficient_scope`) means `events.list` refused the scope on this
    account. Revert `GoogleCalendarAccess.SCOPE` to `calendar.events.readonly`, with the privacy
    policy, `web/index.html` and the consent screen (`tools/check-invariants.js` check 6 holds the
    texts to it).
- [ ] **Google Calendar past the hour** (October 2026). Connect, wait **over an hour** (an
      access token lives one), force-stop and relaunch. Settings → Sync → **Google Calendar
      sync** still shows the address, and **Sync from Google Calendar** imports without a
      sign-in. Before the fix the row read "Not signed in" about 55 minutes after connecting, or
      kept the address and failed with "Not connected" and no button. The **Enable sync** switch
      survives the restart too. If a second phone is connected to the same Google account, it
      keeps working after this one connects (the server keeps each device's token, the five
      newest).
- [ ] **Reconnect when Google ends it.** With the OAuth consent screen in **Testing**, Google
      ends the connection 7 days after it was made (`docs/google-oauth-testing-mode.md`); removing
      CoPlanly's access under the Google account's third-party connections does the same at once.
      The phone learns it on the next import, so tap **Sync from Google Calendar**: it says access
      to Google Calendar expired or was revoked (never "Not connected"), and the row turns to
      **"Access expired or was revoked"** in the error colour and opens by itself on **Reconnect
      Google Calendar**. Relaunch: the row still says so. Reconnect → consent → the address is
      back and Sync works; the Enable sync switch is as it was.
- [ ] **"Sign out from Calendar sync" touches Google alone.** First turn the push switch off and,
      on an account with two families, switch to the second. Then **Sign out from Calendar sync**:
      the row reads "Not signed in", and the push switch, the family on screen, the calendar
      filters and the telemetry answer are unchanged (the disconnect used to reset them all).
      Reconnecting finds the Enable sync switch as it was left. "Sign out of app" still clears
      everything.
  - **If it fails:** tags `CredentialManager`, `CredentialProvider`, `CalendarSync`,
    `SyncViewModel`; `data/remote/google/CredentialManagerService.kt` (`connection()`,
    `accessToken()`), `CredentialProviderImpl.withCredential`, and `functions/index.js`'
    `refreshGoogleAccessTokenImpl` (`refreshTokenHashes`, the `reconnect` reason).
- [ ] **SEC-5 upgrade:** with Google Calendar connected on the *previous* build, install
      this one over it (no uninstall). Calendar is still connected, Settings keep their values,
      and the app does not ask the telemetry question again — the old store was copied into
      `no_backup/secure_prefs.bin` on the first launch. **[CI]** runs that copy on the emulators
      (`EncryptedPreferencesMigrationTest`), and the `upgrade` job carries a sealed store the base
      build wrote — refresh token, settings, telemetry answer — across `adb install -r`; only a
      phone has a store an older, pre-SEC-5 build wrote under a hardware-backed Keystore.

### 3.10 Record photos: medical, pet, receipt and event (L-4) · 2P, guest check 3 accounts

> **[CI e2e]** `TwoParentRecordPhotosTest` runs the mechanism for all four kinds through the production `FirebaseImageStorage` and `SharedFileCache` on the emulators under the repository's `storage.rules`: the family path, the co-parent's digest-checked download, a stranger refused, either parent deleting, the move of a photo taken before pairing. It cannot prove the live bucket has the deploy (first box), nor what a screen draws.

- [ ] **Before** `firebase deploy --only storage`: every photo upload fails. The logcat shows
      `PetsViewModel: Uploading a pet photo …`, `ChildInfoViewModel: Uploading a medical photo …`
      or `CoPlanlyUpload: … upload failed` with a permission error. That confirms the diagnosis;
      it is not a new bug.
- [ ] **After** the deploy, on A (paired with B): Pets → a pet → add a photo; Child → medical → add
      a photo; an expense with a receipt photo; an event with a photo. Each thumbnail appears on
      A **without a network round trip** (the upload keeps its own copy). In the console the
      files are under `pet_photos/<A__B>/<petId>/`, `medical_photos/<A__B>/<childId>/`,
      `receipts/<A__B>/<expenseId>/` and `event_images/<A__B>/<eventId>/`, each with custom
      metadata `uploader` and `sha256`. **No** file has a download token (Storage → the file →
      "Create new access token" is the only token, none pre-existing).
- [ ] On B after a sync: the four thumbnails appear; each opens full-screen and zooms. Airplane
      mode after one view: the same photo still opens (verified cache).
- [ ] B removes the pet photo and saves: it disappears on both phones, and the object is gone from
      the console. A replaces the receipt photo: the old object is gone, the new one shown on B.
- [ ] **Guest check (3 accounts):** A invites a guest (C) to the child's record. On C the record
      shows its medical notes **without** the photo strip — no empty frame, no broken image. A
      calendar friend of the family sees the event preview **without** the photo.
- [ ] **Before pairing:** a fresh account D, unpaired, adds a pet with a photo — the thumbnail
      shows on D, and the console has it under `pet_photos/solo_<D>/<petId>/`. D pairs with E.
      Within a minute the console shows the photo under `pet_photos/<D__E>/<petId>/`, the `solo_`
      folder is empty, and E sees the photo after a sync.
- [ ] **Legacy photos:** on a phone that still holds a record from a build before L-4, the record
      opens without its old photo (no broken image). After `purgeLegacyPhotoPaths`, the console
      holds nothing under the flat `receipts/<id>.jpg`, `event_images/<id>.jpg`,
      `medical_photos/<childId>/…` or `pet_photos/<petId>/…` paths.
- [ ] §7 needs the same four kinds of photo on the throwaway account.

- [ ] **A child's portrait (part 5b):** on one phone open a child's screen, "Add a photo", pick one
      (a 120 dp portrait appears, with "Only you and {co-parent} see this photo"). On the other
      phone it shows in the calendar and Home headers and on the child's filter chip. "Change
      photo" replaces it; "Remove photo" returns the initial. A guest of the child sees the
      initial only.

### 3.11 Seasonal schedules and holiday fairness (MON-14, MON-20) · 1P, proposal check 2P

> **[CI e2e]** `OnScreenAgreementsTest` runs the **2P proposal check's** mechanism on one real screen: B proposes a one-day layer, the proposal pops up on A's Home naming B, A accepts, and today's month cell then says "With B" on A's grid while B's phone holds the decision. The phone still adds the editor itself, the band's colour, B's grid, and everything above the 2P line.

Custody setup, below the preview: **Seasonal schedules**, then **Holiday fairness**. Needs a saved
base pattern; schema 38 (the Regenerate workflow must have exported `38.json` for CI to be green).

- [ ] With no base pattern saved, the section says to save one first and offers no editor.
- [ ] **Add a seasonal schedule** → name "Summer" → **Fill from school holidays** (Czech account):
      the chips list the next breaks, widened over weekends and public holidays — autumn
      28 Oct–1 Nov 2026, Christmas 23 Dec–3 Jan, Easter 25–29 Mar 2027, summer 1 Jul–31 Aug
      2027. No spring break (district-dependent, deliberately absent). Tap the summer chip: the
      range fills; the name is kept if you typed one.
- [ ] Shapes: **Split in half** with the other parent first → Save. On an **unpaired** account the
      month grid for July/August now shows the first half in that parent's band and the second in
      yours; June and September are the base pattern again. **No new colour** on the grid — the
      band is the ordinary custody band, the weekend grey still underneath.
- [ ] The row reads "1 Jul 2027 – 31 Aug 2027 · <name> 31 · <name> 31". Tap it → **Delete** →
      the summer grid returns to the base pattern.
- [ ] An overlapping "Christmas" (all with one parent) inside a longer "Winter" layer: Christmas
      wins on its days, Winter on the rest.
- [ ] A contact window on the base pattern does **not** appear inside a layer's dates.
- [ ] **Holiday fairness:** the year chips switch between this year and the next; "Nights" adds
      up to 365/366; Christmas Eve, Christmas Day, New Year's Day and Easter name a parent (or
      show both counts when split); a child's birthday row appears when a date of birth is set;
      school vacations show day counts per parent. "Show other public holidays" lists the rest.
      Names only, never Mom/Dad; each parent's colour is their chosen one (§3.3).
- [ ] **Propose a change** opens the seasonal editor; nothing changes until it is saved.
- [ ] **2P, paired, schedule already shared:** A adds a layer → "Sent to your co-parent for
      approval"; A's grid is unchanged; B gets the proposal (inbox banner), whose description
      says "The seasonal schedules change too" even when no day in the next weeks moves. B
      accepts → both grids change on the layer's dates. While B's own proposal is pending, A's
      seasonal change is refused with "Answer it first".
- [ ] **2P, mixed versions:** a swap or a proposal from a build without MON-14 keeps the layers on
      the newer phone (the rules allow the older build to drop the key; the mirror keeps its
      copy). No one-phone fallback: `custody-models.test.js` "seasonal layers" is the substitute.
      **[CI]** the wire contracts cover the document half: an `L2;…` layer and a `C2;…` child
      schedule are kept verbatim through a swap write *and* a pattern write, a `p2|…` citation
      survives, and the previous build reads this build's writes in the `upgrade` job. What is left
      here is the grid on each phone and the proposal banner.
- [ ] **2P, a change keeps the past (owner decision, 24 October 2026):** B proposes a different
      base pattern with a start date a week ago; A accepts. On both phones the days before today keep
      their old colours and today on follows the new pattern; with a start date next week, the days
      until then keep the old one. The seasonal editor lists no "Earlier schedule" entry. With B on
      the previous build, B's phone keeps the past too (it draws the history as a layer, listed as
      "Earlier schedule until …"); with A on the previous build accepting, the past repaints — an
      accepted loss. **[CI]** `CustodyHistoryTest`, `CustodyProposalTransitionTest` and the feed's
      "history layer" case cover the rule; what is left is the grid on each phone.
- [ ] **Calendar feed (MON-17), if deployed:** an iPhone subscribed to the feed shows the layer's
      custody bars on its dates after the next refresh. **[CI]** the `web` job parses the feed —
      layer, swap and contact windows included — as a calendar app would; what is left is the app.
- **If it fails:** tag `SeasonalScheduleVM` / `CustodyModelRepo`; `presentation/custody/Seasonal*`,
  `HolidayFairnessCard.kt`, `domain/custody/SeasonalLayer.kt`, `HolidayFairness.kt`,
  `firestore.rules` `seasonalLayersKeptOrDropped`.

### 3.12 From the parenting plan to the schedule (MON-21) · 2P, 1P fallback

Family tab → **Parenting plan**, then Custody setup. Needs two paired accounts that already
share a custody schedule, and **`firebase deploy --only firestore:rules`** with the
`proposalPlanCitation` clauses — until then the live rules refuse every proposal that cites the
plan (their `hasOnly` lists do not name the key), and the repository falls back to a local save.

- [ ] **An answer is saved at all** (October 2026). Force-stop the app, open it, go straight to
      the Parenting plan and type an answer **at once**; tick one of B's answers as agreed. Leave,
      force-stop, relaunch: both are still there, and they appear on **B's** phone. Every answer
      and agreement used to be dropped without a word: the save read the pairing state's first
      value, which is always "still loading" (tag `ParentingPlanVM`; `ParentingPlanViewModel.edit`).
- [ ] A and B each answer **"How will you divide weekdays, weekends and school holidays"** with the
      same words (e.g. "Week on, week off, changing on Monday") and each ticks the other's. The
      question reads **Agreed**, and a row **Propose as the schedule** appears under it. It does
      not appear under an agreed question that is not about the schedule (the doctor, the
      handover place), nor under one only one parent has ticked.
- [ ] A taps it: Custody setup opens with **From your parenting plan** at the top quoting the
      question and the agreed wording ("You both agreed"), and the form below is **not** filled in
      from it. A builds week-on-week-off and saves → "sent for approval"; A's grid is unchanged.
- [ ] B: the proposal card in the inbox (change requests) reads **"From the parenting plan: How
      will you divide weekdays, …"** under the description of what changes.
- [ ] B, the same proposal on the other two surfaces: **Home's pop-up** carries the same line under
      the description, in smaller grey text; the **calendar's** "review" banner above the grid is
      one line taller, with "From the parenting plan: …" (ellipsised, not wrapped) under it. After
      A edits the answer (next check) the banner reads **"Plan answer changed since proposed: …"**
      and the pop-up the long "changed since" sentence. A proposal made without the plan leaves
      both exactly as they were before MON-21 (a one-line banner).
- [ ] **Export:** B, Family tab → *Export the record*, a period covering the proposal, both
      formats. The chat's "proposed a new schedule" message carries **"Proposed from the parenting
      plan answer to: How will you divide weekdays, …"** — under the message text in the PDF, in
      the *Notes* column of that message's row in the CSV. It still names the question after the
      proposal was accepted, and after the answer was edited (it records what was cited, not the
      plan today). A proposal made before this build, or without the plan, prints no such line.
- [ ] **Changed since:** before B answers, A edits the answer (the agreement lapses). B's card now
      says the answer **has changed since this was proposed**, live, without reopening. B accepts
      or declines; the card disappears, and a later proposal A makes without the plan shows no
      plan line at all.
- [ ] A holiday answer ("How will you divide the school holidays") agreed the same way:
      **Propose as the schedule** opens Custody setup with the **seasonal-layer editor already
      open**, the answer quoted at the top of the dialog; saving the layer sends a proposal whose
      card on B cites the holiday question. Dismissing the dialog leaves the quote above the
      seasonal list; adding a layer from there does **not** cite the plan.
- [ ] While **B's own** schedule proposal waits for A, A's plan screen shows the row with
      "<B's name> has a schedule proposal waiting for your answer…" and it does nothing on tap.
- [ ] **Mixed versions:** B on a build without MON-21 accepts or declines a cited proposal
      normally (the key is simply dropped); a swap offered by B while A's cited proposal is
      pending keeps A's proposal.
- **1P fallback:** none that shows the citation — it is read on the other phone. On one phone
  check only that the row appears under an agreed schedule question and that the editor quotes it;
  `custody-models.test.js` "parenting-plan citation (MON-21)" and `PlanScheduleLinkTest` cover the
  rest.
- **If it fails:** tag `CustodySetupViewModel` / `SeasonalScheduleVM` / `ChangeRequestViewModel`;
  `domain/parentingplan/PlanScheduleLink.kt`, `PlanCitation.kt`,
  `presentation/parentingplan/PlanReferenceSource.kt`, `firestore.rules` `planCitationValid`; for
  the other surfaces `presentation/home/AwaitingDialogs.kt`, `ChangeRequestBanner`
  (`CalendarBanners.kt`), and for the export `RecordFormat.planCitation` and the
  `CUSTODY_PROPOSED` card's `activity.planCitation`.

### 3.13 A child's own schedule (FAM-4) · 1P, proposal check 2P

Custody setup with a saved family pattern and **two children** (Family tab → children).
Schema 42 (the Regenerate workflow must have exported `42.json` for CI to be green); the
`childOverridesKeptOrDropped` rule needs `firebase deploy --only firestore:rules` before a paired
family's proposal can carry an override.

- [ ] **With one child** there is no "Different schedule for a child" section at all, Home's hero
      is the one family sentence, and the calendar looks exactly as before. Add a second child:
      the section appears under the seasonal schedules, one row per child, each reading "Follows
      the family schedule". Pets are never listed.
- [ ] Tap a child: the same editor opens titled **"Schedule for <name>"**, with a line saying
      seasonal schedules and one-off swaps do not change it; it starts from the family pattern.
      The seasonal section and the child rows are gone. Back (arrow and system back) returns to
      the family editor, unchanged; it does not leave the screen.
- [ ] Unpaired: choose **Custom**, clear every day (the child is always with the other parent) →
      Save is enabled → Save. The row now reads "Own schedule". Reopen it: it opens as Custom with
      the same days.
- [ ] Calendar, month view: the band is still the family's. Filter to **that child alone** → the
      band becomes the child's (all one parent here), with **no new colour**; swap arrows are gone
      and a long press offers no swap. Filter to both children, or to the other child → the family
      band again.
- [ ] Home on a day the family schedule gives the children to the other parent: under the hero's
      chips, one line per child — "Ema is with <name> today", "Tomáš is with <name> today" — names
      only, no dot or tint. On a day they are all with the same parent the lines are absent.
- [ ] Reopen the child → **Follow the family schedule again** → the screen closes, the row reads
      "Follows the family schedule", and Home and the filtered grid are the family's again.
- [ ] **2P, paired, schedule already shared:** A gives a child their own schedule → "Sent to your
      co-parent for approval"; A's grid is unchanged. B's proposal description says "A child's own
      schedule changes too" even though no family day moves. B accepts → both phones' filtered
      grids and Home heroes follow it. A then changes the **family** pattern: B's proposal keeps
      the child's schedule (it is not proposed away).
- [ ] **2P, mixed versions:** a swap or proposal from a build without FAM-4 keeps the child's
      schedule on the newer phone (the key is dropped, the mirror keeps its copy). No one-phone
      fallback: `custody-models.test.js` "per-child overrides (FAM-4)" is the substitute.
- [ ] **Calendar feed (MON-17), if deployed:** the subscribed calendar still shows the **family**
      schedule only — no per-child bars. **[CI]** for the feed's validity (the `web` job); the
      absence of per-child bars is `functions/test/calendar-feed.test.js`'s.
- **If it fails:** tag `CustodySetupViewModel` / `CustodyModelRepo`; `presentation/custody/Child*`,
  `presentation/calendar/ChildCustodyBand.kt`, `presentation/home/ChildrenToday*.kt`,
  `domain/custody/ChildScheduleOverride.kt`, `ChildCustody.kt`, `firestore.rules`
  `childOverridesKeptOrDropped`.

### 3.14 Contrast levels (Android 14+) · 1P

The theme follows the system's contrast setting (October 2026 audit, D-25; CLAUDE.md design item
17). The schemes' arithmetic is `ContrastSchemesTest`'s job and three components are rendered at
high contrast by the `screenshots` job; what only a phone shows is the setting reaching the app,
and every other screen.

- [ ] On an Android 14+ phone open the app on Home, then Settings → Accessibility → Colour and
      motion → **Contrast** → Medium, and switch back to the app **without restarting it**.
  - Secondary text (a row's second line, captions) and outlines are visibly darker (lighter in
    dark theme); backgrounds, cards and the parent colours are unchanged.
- [ ] Set **High**. Body text is black (white in dark theme); nothing that was readable becomes
      harder to read — check Home, the calendar's month and week, Chat, Expenses and Settings.
  - The custody bands, the weekend grey and the holiday reds look exactly as at standard: they
    are the app's own colours and do not move with the level.
  - An event that belongs to neither parent is tinted green in week and day view, not pink.
- [ ] Set **Standard** again: the app returns to its usual colours, still without a restart.
- [ ] On Android 13 or older nothing changes, and there is no setting to try.
- **If it fails:** `presentation/theme/ContrastLevel.kt` (`rememberSystemContrastLevel`, the
  listener), `ContrastSchemes.kt` (generated by `tools/generate-contrast-schemes.py`), `Theme.kt`.

### 3.15 The "Today" widget · 1P, sync check 2P

The home-screen widget (October 2026 audit, week 6; CLAUDE.md design item 18). The layout and the
wording are tested (`TodayWidgetTextTest`, `TodayWidgetContentTest`), and the UI tour draws the
widget's own `RemoteViews` in each variant. What only a phone shows:
- the launcher placing and resizing it
- the redraws
- the system's night mode
- a tap

- [ ] Long-press the home screen → Widgets → CoPlanly. The picker shows **Today** with its
      preview. Place it at its default size.
  - It reads "Today · <date>", then whose day it is in that parent's colour ("Today with Alex").
    It shows a contact window if today has one, the next handover ("Handover to Sam in 5 days"),
    and a count ("3 events today").
  - Stretch it taller. The events appear with their times and owners' marks, and more than four
    end in "+N more".
- [ ] Compare it with Home at the same moment: the same parent, the same handover, the same events.
- [ ] Add an event for today in the app. Within a few seconds of saving, the widget lists it.
      Delete it, and it goes.
- [ ] **2P:** have the co-parent accept a swap for today or add an event today. After this phone
      syncs, the widget follows **without the app being opened**.
- [ ] Leave the phone past midnight, or move the date forward a day in the system settings.
      Within minutes the widget shows the new day.
- [ ] Switch the **system** to dark theme, and the widget follows it. Switch the app's own theme
      setting instead, and the widget does not: it follows the system's night mode.
- [ ] Tap the widget, and the app opens.
- [ ] Sign out. The widget says "Sign in to CoPlanly to see your day." and names nobody. Sign in
      as another account: until that account's app has been opened once, the widget names nobody
      from the first account.
- [ ] Set the app's language to Russian (Settings → Language): the widget speaks Russian within a
      few seconds, on any Android version. Back to **System default** (on Android 12 or older the
      app restarts): the widget speaks the rule's language again (§3.6).
- [ ] With the app on System default and its process stopped (force-stop it), change the
      **phone's** first language between Czech and German in system settings: the widget follows
      within a few seconds, without the app being opened. If it does not, note how long it took
      (the next sync tick, midnight or the hourly backstop redraws it at the latest).
- **If it fails:** `presentation/widget/` — `TodayWidget.kt` (loading, the redraw stamp),
  `TodayWidgetRefresher.kt` (Room observer, names, language, midnight), `TodayWidgetLines.kt` (`TodayWidgetText`, the wording);
  `res/xml/today_widget_info.xml`.

### 3.16 The tour's defects, fixed in week 7 · 1P, "Later" check 2P

Release audit R-1, R-2, R-5 and R-9 (`docs/AUDIT-2026-10-release.md`). Unit tests hold the logic:
`PutOffAsksViewModelTest`, `PreferencesRepositoryCurrencyTest` and `TodayWidgetTextTest`'s
12-hour case. What only a phone shows is the gesture, the device setting and a relaunch.

- [ ] **The Add button (R-1).** Open Expenses on a month with more expenses than fit on screen.
      Before any scroll, no amount sits under the "+" (list and Analytics alike): the content
      ends above it. Scroll down: the "+" leaves, and no amount sits under it. Scroll up a little, and it
      returns. Scroll to the very end: it returns, and the last row's amount is clear of it.
      With TalkBack on, the button stays where it is.
- [ ] **"Later" holds (R-2), 2P.** Have the co-parent offer a day swap. On Home, press **Later**.
      Go to Calendar and back to Home, then close the app from Recents and reopen it: the dialog
      does not return, and the calendar's banner still offers the swap. Have the co-parent change
      the offer (withdraw and offer another day): the dialog asks again.
- [ ] **Currency (R-5).** On a phone whose language and region are English (United States), with
      the account's country Czechia and no currency ever picked in Settings: Add expense opens
      on CZK, and Settings shows CZK. Pick EUR in Settings: new expenses open on EUR, and a later
      country change does not move it.
- [ ] **The reader's clock (R-9).** Turn *Use 24-hour format* off in the system settings, and
      reopen the app. Every time is 12-hour: Home's week and today card, the event preview, Day
      view's contact windows, the chat bubbles, the widget, a reminder. Turn it on again: every
      time is 24-hour, with no screen still saying "PM".
- **If it fails:** `presentation/common/FabScrollVisibility.kt`, `presentation/home/PutOffAsksViewModel.kt`,
  `data/money/CurrencyHints.kt` with `PreferencesRepositoryImpl`, and `utils/LocalizedDates.kt`
  (`shortTime`, `ClockFormat`).

### 3.17 Large screens and the scanner turned sideways · 1P

Release audit R-8 and §3.1, week 8. `TwoPaneTest` measures the panes, and the UI tour's
`light-en-100-wide` variant draws the tabs at 1280 dp. What only a device shows is a real tablet or
foldable, a fold and unfold, and a camera turning.

- [ ] On a tablet held sideways (or a foldable unfolded): Home shows two columns — contacts, the
      handover and today on one side, the week, the changes and the month on the other. Expenses
      shows the month's summary and chart beside its list, with no List/Analytics switch. Chat
      with one co-parent is one centred column; with two families' threads, the list sits beside
      the open thread and a tap changes the thread without leaving the tab.
- [ ] Fold the phone (or turn the tablet upright): every tab goes back to one column, nothing lost
      and nothing doubled.
- [ ] Open the QR scanner and turn the phone sideways, then back. The preview keeps running and a
      code scanned sideways pairs. Deny the camera with "don't ask again", turn the phone: the
      screen still offers Settings, not Allow.
- **If it fails:** `presentation/common/TwoPane.kt`, the tab's screen (`HomeScreen`,
  `ExpenseScreen`, `ConversationsScreen`), `presentation/pairing/QrScannerScreen.kt`.

---

### 3.18 The Bakaláři school import · 1P, sharing check 2P

MON-8. The parsers, the import planner and the token refresh are JVM-tested against the Bakaláři
API's published sample responses; **no real school account has ever been used**, so this section
is the first time the import meets a real server. Needs a parent (or student) Bakaláři login.

- [ ] Settings → Sync → the Bakaláři row → Connect a school. Type your town: the school appears.
      Pick it (or enter its address by hand, e.g. `https://skola.bakalari.cz`).
- [ ] Sign in with a **wrong** password: a plain "wrong username or password", nothing stored.
      Then the right one: the screen names the child and class as Bakaláři knows them.
- [ ] Choose the child (and, with two families, the family). Confirm. Within a minute the calendar
      shows, on each school day of the next four weeks, one event from the first lesson's start to
      the last lesson's end — **compare three days with the Bakaláři app**, including one with a
      substitution or a cancelled lesson.
- [ ] School events for the child's class appear on their days; another class's do not.
      A day off (ředitelské volno) appears as an all-day event; a public holiday or the
      Christmas/Easter/summer vacation is **not** duplicated (the calendar already draws it).
- [ ] Update now twice: no duplicates. Delete one imported event, Update now: it does not come
      back.
- [ ] On the co-parent's phone: the imported events are there, tagged with the child.
- [ ] Settings → Sync → the row: "last updated" shows today. Turn airplane mode on, Update now:
      an error line, nothing lost.
- [ ] Disconnect: the connection goes, the imported events stay. Sign out and back in: no school
      connection is remembered.
- [ ] Two children at the same school: connect each with its own Bakaláři login (Bakaláři issues
      one per child); each child's events carry that child.
- **Since MON-24 phase 2** the client talks to the school through Ktor's OkHttp engine (OkHttp
  5.3.2, from 4.12), from `shared-data/`. The requests, the timeouts and the redirects are pinned
  to what OkHttp 4.12 did (`BakalariRequestShapeTest`, `BakalariRedirectsTest`), but no real school has answered the new client yet: this section,
  run once on that build, is its acceptance.
- **If it fails:** `data/school/bakalari/` (parsers and the authorizer in the app, the client and
  the directory in `shared-data/`), `data/http/` (`shared-data/`: the Ktor client, the addresses as
  OkHttp wrote them), `domain/school/SchoolImportPlanner`, `presentation/school/`. Capture the
  failing JSON (with names and ids redacted) and add it to `app/src/test/resources/school/bakalari/`
  with a test.

### 3.19 A child's health details need a consent first (L-2) · 1P, withdrawal check 2P

Preconditions: an account that has **never** agreed (a fresh account, or one that withdrew), with
at least one child. Settings → Account → **Health details consent** reads "Not given".

- [ ] **The medical section is locked.** Family tab → **Child information**, open a child
      (or add one). Allergies, medications, the medical profile, medical notes and medical photos
      are replaced by one line — medical details are optional and need your consent first — and an
      **Add medical details** button. The rest of the form (name, date of birth, activities,
      contacts, school) works as before and saves.
- [ ] **The dialog says what it covers.** Tap **Add medical details**. The dialog "Your child's
      health details" lists what counts as health details, that the co-parent can read and edit
      them and a guest with access can read them, that they are stored on our servers, that they
      are optional, and that withdrawing in Settings deletes what you added. **Not now** closes it
      and the section stays locked; nothing is recorded.
- [ ] **"I agree" records the consent.** Open it again and tap **I agree**: the medical fields
      appear at once. Settings → Account → **Health details consent** now reads "Given on <today>".
      In the Firebase console, `users/<uid>.healthDataConsent` is `{version: 1, atMillis: <now>}`
      and nothing else. Onboarding's child step uses the same dialog: on a fresh account it asks
      there too, and one "I agree" unlocks both places.
- [ ] Add an allergy, a medication and a medical photo to the child, and save.
- [ ] **Withdrawal, one phone.** Settings → Account → Health details consent → **Withdraw**. The
      confirmation says the medical details you added are deleted, on the co-parent's phone too,
      and that records the co-parent created keep theirs. Confirm with **Withdraw and delete**.
  - **Expected:** a message says the consent was withdrawn and the details you added were
    deleted; the row reads "Not given"; the child's medical section is locked again and, once
    unlocked, empty — allergies, medications, the medical profile, notes and photos all gone.
    Name, activities, contacts and school are untouched. `healthDataConsent` is gone from
    `users/<uid>`, and the photo's object is gone from `medical_photos/<family>/<childId>/`.
- [ ] **All or nothing with photos.** Agree again, add a medical photo, save, then turn on airplane
      mode and withdraw (it gives up after about 20 seconds). **Expected:** "Some medical photos could not be deleted, so nothing was
      withdrawn"; the row still says "Given on …" and the child's other medical details are still
      there. Turn the network back on and withdraw again: it succeeds.
- [ ] **2P: only this parent's children are cleared.** With A and B paired, B (who has agreed)
      creates a child with an allergy; A agrees and creates another child with an allergy. A
      withdraws. **Expected:** on **both** phones A's child has no medical details any more, and
      B's child **keeps** its allergy — B's entries rest on B's own consent. B's Settings row still
      says "Given on …".
- **If it fails:** tags `HealthConsentManager`, `HealthConsentViewModel`, `UserRepository`;
  `domain/consent/HealthConsent.kt`, `data/consent/HealthConsentManager.kt`,
  `presentation/consent/HealthConsentUi.kt`, `firestore.rules` `healthConsentValid`.

### 3.20 The calendar feed on an iPhone (MON-17) · 1P, paired account, iPhone

Preconditions: functions deployed (§0), A paired with B, a custody schedule with at least one
contact window, a few shared events and one **private** event. An iPhone signed in to iCloud with
Apple Calendar. **[CI]** the `web` job already parses the feed the way a calendar app does (see
"What CI now covers"); what is left is the real app on a real iPhone.

- [ ] Settings → Sync → **Calendar feed for iPhone and other calendars**. The screen says what is
      included (custody days and contact times, each with the parent's name, and shared events)
      and what is not (private events, chat, expenses, children's records), and that anyone with
      the link can see the calendar. Unpaired, it says to link a co-parent first and offers no link.
- [ ] **Create a link**, then **Share link** and send it to the iPhone (a message or an e-mail to
      yourself). The screen says the link cannot be shown again, and the list gains one entry,
      "Not opened by a calendar yet".
- [ ] **Subscribe.** On the iPhone, tap the link. Apple Calendar offers to subscribe; accept.
      **Expected:** the custody days appear as all-day entries, one per run of days, reading
      "With <name>" (a name, never "Mom"/"Dad") and not marking you busy; each contact window at its hours with the parent's name, and the shared
      events at their times. The **private** event is nowhere. Czech, Cyrillic and emoji in titles
      read correctly.
- [ ] Back on the Android phone, the link's entry now says "Last opened by a calendar on <today>".
- [ ] **Refresh.** Add a shared event on the Android phone and wait for Apple Calendar's next
      refresh (Settings → Calendar → Accounts → Subscribed Calendars → Fetch sets how often; or
      pull to refresh in the Calendar app). **Expected:** the new event appears. Delete it on
      Android: after the next refresh it is gone.
- [ ] **Revoke.** Settings → Sync → the feed screen → the link → **Revoke link**, and confirm.
      **Expected:** after the next refresh Apple Calendar stops receiving updates (it keeps what it
      last fetched or reports that the subscription failed — either is acceptable; it must never
      show new events). Opening the old address in Safari answers "not found". A link nobody
      opens for 90 days stops working the same way (the `sweepIdleCalendarFeeds` job).
- **If it fails:** `presentation/settings/CalendarFeedScreen.kt`, `CalendarFeedViewModel.kt`,
  `data/repository/CalendarFeedRepositoryImpl.kt`; server side `functions/calendar-feed.js` and
  `firebase functions:log --only calendarFeed` (it never logs the token).

### 3.21 Voice dictation in chat, on-device only · 1P

Preconditions: a paired account with a chat thread. One phone on **Android 13 or later** whose
system reports on-device speech recognition (a Pixel 6 or later does; install the language pack
in the phone's speech settings if asked) and, if you have one, a phone on Android 12 or older. The
app's microphone appears **only** where recognition runs on the phone — there is no fallback to an
online recognizer (`OnDeviceSpeechDictation`'s KDoc says why).

- [ ] **Which phones.** On the Android 12 (or older) phone, and on any phone without on-device
      recognition, the composer has **no microphone** at all — the pill is the field alone. On the
      Android 13+ phone a microphone sits at the end of the pill, the send button beside it
      unchanged. TalkBack reads it "Type by voice".
- [ ] **Permission, in context.** On a fresh install nothing asks for the microphone at start or
      on opening chat. The first tap of the microphone asks. Deny: a short line under the chips says
      why the microphone is needed and that the audio is not recorded or sent, with **Open
      settings**, which opens this app's page in the phone's settings. Allow there and come back:
      the next tap starts listening without asking.
- [ ] **Dictate.** Tap the microphone and speak a sentence. The glyph becomes a stop square
      ("Stop voice typing"), the empty field says "Listening…", and the words appear in the field
      **as you speak**. It stops by itself when you pause, or tap stop. Edit the text, then send it:
      it arrives as an ordinary message on the co-parent's phone.
- [ ] **Appends, never replaces.** Type "Hi." first, then dictate: the result is "Hi. <your
      words>". Type while it listens: listening stops and what was heard stays.
- [ ] **Airplane mode.** Switch airplane mode on and dictate again. It still works — the proof that
      the audio does not leave the phone. (If the phone lacks the language pack offline, the line
      says the language is not installed; it must never fall back to working only online.)
- [ ] **Language.** Settings → App → Language → Čeština (or Deutsch/Русский/Українська). Dictate in
      that language: it is recognised in that language, not in the phone's.
- [ ] **Reduced motion.** With Remove animations on (Accessibility), the stop glyph stands still;
      with it off, it breathes slowly.
- [ ] **Leaving.** While listening, press Home, or switch tab: listening stops (the system's
      microphone indicator goes off).
- **If it fails:** `data/dictation/OnDeviceSpeechDictation.kt`, `presentation/chat/DictationViewModel.kt`,
  `presentation/chat/ChatDictation.kt`, `presentation/common/PermissionRequesters.kt` (`:shared-ui`),
  `presentation/common/AndroidPermissionChecks.kt` and `presentation/platform/AndroidPlatform.kt`.

### 3.22 AI reply suggestions and the month in review · 1P, paired account, debug build

Preconditions: a **debug** build (`BuildConfig.AI_ASSIST_ENABLED` is true there, false in release
unless built with `-PCOPLANLY_AI_ASSIST_ENABLED=true`), the `aiAssist` callable deployed to
`europe-west3` with its model configured (§0), an account paired with a co-parent, a thread with a
few messages from both, a custody schedule and a couple of expenses this month. Settings → App →
**AI drafts and summaries** reads "Off" — if it reads "Turned on", tap **Turn off** first.

- [ ] **Release shows nothing.** On a release build (or `-PCOPLANLY_AI_ASSIST_ENABLED=false`), the
      templates sheet has no "Suggest a reply" row, Month in review has no Summary group, and
      Settings → App has no AI row. The month's figures still show.
- [ ] **The consent comes first.** Chat → **Templates** → **Suggest a reply** (subtitle says the
      draft is AI-generated and for you to edit). The dialog says exactly what is sent (the last 20
      messages of this thread, the co-parent's included, and what you typed; a month's figures and
      both names), to Google Cloud in the EU, that nothing is kept, that nothing reaches the
      co-parent unless you send it, and where to turn it off. **Cancel**: nothing happens and in
      the Firebase console `users/<uid>` has no `aiConsent`.
- [ ] **A draft goes into the composer, never out.** Tap **Suggest a reply** again → **I agree**.
      The row says it is writing, then the sheet closes and the draft is in the message box with
      the keyboard up, in the app's language. Nothing is sent: the co-parent's phone shows no new
      message. `users/<uid>.aiConsent` is `{version: 1, grantedAt: <server time>}`. Edit and send
      it as an ordinary message.
- [ ] **The row words each refusal.** In airplane mode tap **Suggest a reply**: the row says the
      service could not be reached and can be tapped again. In a thread with no messages it says
      there is nothing to reply to yet.
- [ ] **Month in review.** Family tab → **Month in review**: this month, with days per
      parent **by name**, handovers, special days, swaps offered and agreed, shared events, and one
      block per currency with who paid what and the transfer that evens it out (or "Even"). The
      right arrow is disabled on the current month; the left arrow goes back a month and the
      figures change. At 200 % font no amount is cut off.
- [ ] **The summary is marked and checkable.** **Summarise this month**: a few sentences appear
      above the figures under "Written by AI from the figures below", in the app's language,
      naming parents, with no blame. Going to another month removes it. A month with no custody
      schedule offers no summary.
- [ ] **Turning it off.** Settings → App → AI drafts and summaries → **Turn off** → confirm. A
      message says it is off; the row reads "Off"; `aiConsent` is gone from `users/<uid>`. The next
      **Suggest a reply** asks for consent again.
- **If it fails:** tags `AiAssist`, `AiConsentManager`; `data/ai/FunctionsAiAssistRepository.kt`,
  `data/ai/AiAssistErrors.kt`, `presentation/ai/`, `presentation/chat/ReplySuggestion*`,
  `presentation/review/`; server side `firebase functions:log --only aiAssist`.

### 3.23 Event reminders · 1P, co-parent check 2P

Preconditions: notifications allowed for the app. Reminders are exact alarms since 9 November 2026
(a 30-minute reminder used to arrive 25 minutes before, on a WorkManager job Doze held back), so a
reminder is due **on the minute**, screen off and phone idle included.
Which occurrence a reminder is for, the instant it is armed for (a daylight-saving change
included), and what a re-arm restores are pinned on the JVM (`ReminderPlannerTest`,
`DueRemindersTest`, `EventReminderSchedulerTest`, `SyncServiceTest`); what is left is that the phone
fires the alarm and posts it.

- [ ] **On the minute, in Doze.** Create an event starting 40 minutes from now with a 30-minute
      reminder, lock the phone and leave it unplugged and untouched. The reminder arrives at the
      minute it is due, not minutes later. (Faster: `adb shell dumpsys deviceidle force-idle`
      after arming, then wait.) `adb shell dumpsys alarm | grep -A3 coparently` lists the alarm,
      `RTC_WAKEUP`, flagged exact and allow-while-idle.
- [ ] **A new event offers an hour.** Tap **+**: the Reminder row says **1 hour**. Set it to
      **None** and save: no reminder. Edit an older event with no reminder: the row still says
      **None**.
- [ ] **A weekly event reminds every week.** Create a **weekly** event whose first occurrence was
      last week, starting 15 minutes from now today, with a 10-minute reminder. It reminds in about
      5 minutes. Right after, `adb shell dumpsys alarm` shows the event's alarm again, for the same
      time next week. (For an end-to-end check, use a **daily** event and look again tomorrow.)
- [ ] **After a reboot.** Create an event 30 minutes ahead with a 10-minute reminder, restart the
      phone and unlock it: the reminder still arrives on time.
- [ ] **After a time-zone change.** Create an event 2 hours ahead with a 1-hour reminder, then
      move the phone's time zone one hour east (Settings → System → Date & time). The reminder
      comes an hour before the event's wall-clock time in the new zone.
- [ ] **The co-parent's event reminds here.** On the co-parent's phone, create an event starting
      30 minutes from now with a 10-minute reminder. On this phone, pull a sync (open the calendar,
      or wait for the tick) and wait: the reminder appears with the co-parent's title. Have them
      move it an hour later: the reminder comes an hour later, not at the old time. Have them
      delete another such event: no reminder for it.
- [ ] **The tap opens the calendar.** Tap a reminder: the app opens on the Calendar tab, on the
      event's family when the parent has two.
- [ ] **Sign-out clears, a reboot does not bring it back.** Create an event 20 minutes ahead with a
      10-minute reminder, then Settings → Account → **Sign out**, and restart the phone. Nothing
      appears at the reminder time. Sign in again with the same account: the event's reminder comes
      back once the next full sync has delivered it (at most a day; editing the event re-arms it at
      once).
- [ ] **Upgrade from a build before alarms.** On the previous build, create an event an hour ahead
      with a 30-minute reminder, then install this build over it without opening the app. The
      reminder arrives on the minute, once.
- **If it fails:** `data/notification/EventReminderScheduler.kt`, `ReminderAlarms.kt`,
  `ReminderReceivers.kt`, `ReminderRearm.kt`, `DueReminders.kt`, `ArmedReminders.kt`,
  `domain/notification/ReminderPlanner.kt`, `SyncService.rearmReminder`; tags `ReminderAlarms`,
  `ReminderAlarmReceiver`, `ReminderRearmReceiver`. `adb shell dumpsys alarm` lists the armed
  alarms; on Android 12 and 12L, Settings → Apps → CoPlanly → **Alarms & reminders** must be on for
  them to be exact.

### 3.24 Owner decisions of 30 September · 1P, banner check needs a custody schedule

Four small calls the owner made on 30 September 2026 (L-7, L-8, UX-8, FAM-5). The rules are
pinned on the JVM (`HourLabelTest`, `HolidayNamesTest`, `EventMemberMarkTest`); what is left is how
they read at their real size.

- [ ] **12-hour hour gutter (L-7).** Settings → System → Date & time → turn **Use 24-hour format**
      off, come back to the app, and open the calendar's Day and then Week view. The gutter reads
      "9 AM", "1 PM" (English), "1 odp." (Czech) — never "13" — on one line, not clipped, and the
      day columns and events still line up with their day headers. Turn 24-hour back on: the gutter
      is "09", "13" again and exactly as narrow as before. Repeat once at the largest font size.
- [ ] **Czech school breaks in the reader's language (L-8).** With the country set to Czechia,
      switch the app language (Settings → Language) to **Deutsch** and open Day view on
      24 December (or any day of the Christmas vacation), then on a July day: the label reads
      "Weihnachtsferien", "Sommerferien". In **Русский**: "Рождественские каникулы", "Летние
      каникулы". In Čeština the Czech names are unchanged ("Vánoční prázdniny"). With TalkBack
      on, a month cell in that range speaks the same translated name.
- [ ] **A chip's colour is whose event it is (UX-8).** With a custody schedule active, create an
      event owned by the co-parent on a day that is **yours**. On Home, the week row's node and the
      today card's bar are in the **co-parent's** colour, the same as the event's chip on the
      calendar; the week row's words still say whose day it is ("… · <your name>'s day"), and the
      grid's cell background still shows your day.
- [ ] **Who an event is about, on the chip (FAM-5).** With **two** children (or a child and a
      pet), create an event for one child and one for both. In Day and Week view the first chip
      starts with a small grey disc carrying the child's initial, the second with "E+"-style
      initial and plus; the title still ends in an ellipsis rather than wrapping, and the disc is
      not coloured. TalkBack on a chip reads the member names ("About: Emma, Leo"). Delete the
      second child: no chip carries a disc any more.
- **If it fails:** `utils/LocalizedDates.kt` (`hourLabel`), `theme/WindowSize.kt`
  (`hourGutterWidthFor`), `presentation/common/HolidayNames.kt`, `domain/holidays/CzechSchoolBreak.kt`,
  `presentation/home/HomeScreen.kt` (`TimelineRow`), `presentation/calendar/EventMemberMark.kt` and
  `DayWeekView.kt` (`MemberInitialDisc`).

### 3.25 Settle up: Money on Home and Expenses, and a payment code a bank reads · 2P, a Czech and a Slovak banking app

Settle up posts a card for the record instead of a sentence in the composer (tester report, October
2026), and the payer's phone draws a QR payment code from the receiving parent's IBAN: QR Platba for
a Czech account, PAY by square for a Slovak one, the EPC code for another euro account. Since
November 2026 the code, "I paid" and "Money arrived" are `SettleUpPanel`'s, under the balance on
Home's **Money** card and in the Expenses summary header — no longer under the card, which the chat
thread does not draw (CLAUDE.md items 45 and 48). The texts are pinned byte for byte on the JVM
(`PaymentQrTest`, PAY by square against liblzma's encoder) and the panel's five states by
`SettleUpPanelStateTest` and the `home_money_card_*` screenshots; whether a real bank's app reads the
code, and the two phones following each other, is only provable here.

- [ ] **The ask, not a draft.** On Expenses (or Home's Money card), in a month the co-parent owes
      you, tap **Settle up** / **Ask <name> to settle up**. A dialog says the co-parent will see it on
      their Home, under Money; type your IBAN (spaces are fine) and **Send**. Expenses stays on
      screen, and nothing lands in the composer or the thread. A mistyped IBAN (change one digit)
      keeps **Send** disabled and says why.
- [ ] **The code on the payer's phone.** On the co-parent's Home, the Money card's panel reads "Pay
      <your name> <amount> for <month>" with a QR code, the IBAN in groups of four, **Copy IBAN**,
      **Share QR code** and **I paid**; the same panel is in their Expenses header. Your own phone
      shows no code: your panel says the month is not settled yet, waiting for them.
- [ ] **End to end, two phones** (the whole round, live). Alice is owed, Bob owes:
  - Alice asks (above); Bob's Money card turns to **Pay** within a minute, without reopening the app.
  - Bob loads the code in his bank's app (below) — do not confirm a real payment unless you mean to —
    and taps **I paid**: his panel reads "You paid <amount> on <date>. Alice will confirm when it
    arrives." with a "Waiting for Alice" chip and **Show payment code again**; Alice's reads "Bob says
    they paid <amount> on <date>. Check your bank first." with a "Waiting for you" chip and **Money
    arrived**.
  - Alice taps **Money arrived**: both panels, on Home and in Expenses, read "<month> settled" with a
    "Settled" chip, and the balance sentence says you are all square. No expense changed.
  - At 200 % font, in German: every sentence and amount wraps, nothing is cut off, the buttons stack.
  - With two families, the panel follows the family on screen; a switch never shows the other
    family's payment.
- [ ] **A Czech bank reads it.** With a **CZ** IBAN, share the code to the gallery (or a second phone
      photographs it) and load it in a Czech banking app's QR payment: the account, the amount, CZK
      and the message "CoPlanly <yyyy-MM>" are filled in. Do not confirm the payment.
- [ ] **A Slovak bank reads it.** The same with an **SK** IBAN and a Slovak banking app (PAY by
      square): account, amount, EUR, the note and the beneficiary's name. Do not confirm it.
- [ ] **No account yet.** Remove the IBAN (clear the field and send again): the payer's phone says
      "<name> hasn't added a bank account for payments yet." instead of a code.
- **If it fails:** `domain/payment/PaymentQr.kt` (the three formats), `domain/payment/Iban.kt`,
  `presentation/payments/SettleUpPanel.kt`, `SettleUpPanelState.kt` and `SettleUpSource.kt` (the
  panel, its states, its reads), `presentation/home/MoneyCard.kt`,
  `presentation/expenses/ExpenseSummaryHeader.kt`, `presentation/expenses/SettleUpDialog.kt` and
  `data/payment/` (the IBAN on the profile, the card, the payment).

### 3.26 Events over several days, and all-day events · 1P, co-parent check 2P

The event form has an **End date** under the start date and an **All day** switch (October 2026,
owner request). An all-day event is saved from the start date's midnight to the end date's 23:59,
the shape the Google and school imports write. What is saved is pinned on the JVM
(`EventFormEndTest`, `EventViewModelTest` for the draft); what is left is how it reads and how the
other phone draws it.

- [ ] **Several days, all day.** Calendar → **+**, a title, turn **All day** on: the two time
      fields leave the form. Tap **End date** and pick the day after tomorrow, then **Save event**.
      The month grid has the event's dot on all three days, and Day view lists it on each of them
      as "All day", never "00:00". Tap it: the preview reads the date range and "All day".
- [ ] **A night away.** **+**, start today at 18:00, end time 10:00: the form says the end must be
      after the start. Pick tomorrow as the end date: the message goes, and Save stores an event
      that Day view draws from 18:00 today and on until 10:00 tomorrow.
- [ ] **The end follows the start.** In a new event with an end date two days after the start,
      change the start date to next week: the end date moves along and stays two days after it.
      Pick an end date before the start: the form refuses it until a later one is picked.
- [ ] **Edit keeps the days.** Open the three-day event, change only its title and save: it still
      covers the same three days, still all day. Turn **All day** off, set 9:00–17:00 and save: it
      runs 9:00 on the first day to 17:00 on the last.
- [ ] **The draft keeps them.** Start a new event, turn **All day** on and pick a later end date,
      then leave with Back. Tap **+** again: the draft comes back with the switch on and the same
      end date.
- [ ] **On the co-parent's phone** (2P). The co-parent syncs: the three-day event is on all three
      days there too, as "All day". An older build on their side shows it the same way (the
      schema did not change).
- **If it fails:** `presentation/event/AddEditEventScreen.kt` (`formStartDateTime`,
  `formEndDateTime`, `endDaySpanOf`, `EventDateCard`), `domain/events/AllDayEvent.kt`,
  `presentation/calendar/EventsByDay.kt` and `DayWeekView.kt` (`layoutDayEvents`).

### 3.27 Zuzana's test of 21 October · 1P, push and swap checks 2P

Five changes from the second tester session. What is decided is pinned on the JVM
(`OnboardingViewModelTest`, `EventOwnerViewModelTest`, `EventAcceptanceTransitionTest`,
`EventRepositoryImplTest`, `ExpenseRepositoryImplTest`, `SwapSelectionTest`, `SwapMiniMonthsTest`,
`DaySwapStripStateTest`, `RequestHistoryTest`, `ChangeRequestWithdrawTest`), and the two new pushes
reach the queue in the `e2e` job (`TwoParentExpensesTest`, `TwoParentRequestsAndEventPushesTest`).
What is left is what the phones draw and the pushes as they arrive.

- [ ] **Notifications in onboarding.** On Android 13 or later, a fresh account: right after the
      co-parent step the wizard asks for notifications. **Allow** shows the system dialog and then
      "Notifications are on"; **Later** goes on without asking. Settings → the push switch still
      asks again if it was declined.
- [ ] **The Calendar tab opens the month.** Open Day view on another month, go to Home, tap
      **Calendar**: it opens Month on today. Tap **Calendar** again while in Week view: the same.
- [ ] **A shared expense pushes its figures** (2P). Alice adds a shared expense of 1,000 CZK at a
      70 / 30 split: Bob's phone shows "Alice added "…": 1 000 Kč. Your share is 300 Kč." in his
      language and currency format, on the money channel, and a tap opens Expenses.
- [ ] **No "Assigned to".** The event form has no owner cards. A new event on Bob's custody day
      (from the month grid) is drawn in Bob's colour and waits for his answer; one on Alice's day is
      hers at once. An edited event keeps its colour when its date changes.
- [ ] **An important event is not asked about** (2P). Alice creates an event on Bob's day with
      **Important event** on (its line names Bob): it is on both calendars at once, Bob gets
      "Your presence is required", and its preview reads "Important: your presence is required" on
      his phone and "Important: Bob is expected" on hers.
- [ ] **Any days in one offer.** Long-press one of Alice's days, then tap one of Bob's days and a
      third day further on: three days, not the run between. Tap the middle one: it alone leaves.
      The sheet lists the days one by one and says who gives up how many.
- [ ] **Answer day by day** (2P). On Bob's phone the Home pop-up and the inbox card show the months
      with each offered day ringed in the colour of whom it would go to. Under **Or answer each
      day**, accept one and decline another, **Send these answers**: Alice gets one card per
      answer; the card still waits for the third day and lists the two answered. Once all are
      answered, History has an "agreed" row and a "declined" row.
- [ ] **Day view says where the swap stands** (2P). On a day Alice offered, her Day view says it
      waits and offers **Withdraw**; Bob's says Alice asks and offers **Accept** and **Decline**;
      once agreed, both say whose day it is and offer **Propose a change** while the day is ahead.
- **If it fails:** `presentation/onboarding/OnboardingScreen.kt` (`NotificationsStep`),
  `presentation/navigation/CalendarTabTaps.kt`, `data/repository/ExpenseRepositoryImpl.kt`
  (`pushNewExpense`), `data/remote/firebase/PushNotifier.kt` (`expenseBody`),
  `presentation/event/AddEditEventScreen.kt` (`autoEventOwner`), `EventOwnerViewModel.kt`,
  `data/repository/EventRepositoryImpl.kt` (`pushImportant`),
  `presentation/calendar/SwapSelection.kt`, `presentation/changerequests/SwapDayAnswers.kt`,
  `presentation/calendar/components/DaySwapStrip.kt`.

### 3.28 Stickers between the parents · 2P

Zuzana's notes of 21 October (items 6 and 8), built from the owner's answers of 23 October:
a parent says once how stickers address them (dad, mom or a neutral "parent"), the co-parent can
send one of seven fixed phrases. The app gives none of its own since the second audit (24 October:
answer times read as a score); stickers it gave before still show. What is decided is pinned on the
JVM (`StickerTextTest`, `StickersViewModelTest`, `StickerDocumentTest`), the rules in
`firestore-tests/rules/stickers.test.js`, and the sending, the push in the queue and the seen mark
in the `e2e` job (`TwoParentStickersTest`).
What is left is what the phones draw and the push as it arrives.

- [ ] **The question, once.** On a paired account that has never answered, Home asks "How should
      your stickers address you?" with Dad, Mom and Parent (neutral). Back and a tap outside do not
      close it; **Save** stays off until one is picked. After Save it never comes back, on this
      phone or after reinstalling. Offline, the question does not flash up and vanish.
- [ ] **Send one** (2P). Alice: the Family tab → **Send a sticker** → **You are a great parent**: the sheet
      says it is sent. Bob's phone gets "A sticker for you" — "Alice sent you a sticker" — on the
      family channel, and the tap opens Home.
- [ ] **Worded by the receiver.** Bob answered Dad: his card at the foot of the Family tab reads "You are a great dad",
      "From Alice". Change his answer in Family tab → **My stickers** → **Stickers call me**
      to Parent: the same sticker on the shelf reads "You are a great parent". In Czech, Russian and
      Ukrainian the sentence agrees with the answer.
- [ ] **Got it, and seen.** Bob taps **Got it**: the card leaves the Family tab. Alice's **My stickers** →
      **Sent** reads "Seen" (before, "Delivered").
- [ ] **No app stickers.** Bob answers a request before its deadline: no new card appears. The
      shelf's empty state speaks of the co-parent's thank-you only.
- [ ] **Nowhere else.** The stickers are not in the chat, not in the export, and a family friend or
      a professional sees none. In a second family (M-8) the first family's stickers wait until it
      is on screen. Unpair: the family's stickers are gone from both shelves.
- **If it fails:** `presentation/stickers/` (`StickersViewModel`, `StickerViews.kt`,
  `MyStickersScreen.kt`, `StickerText.kt`), `data/stickers/` (`StickerStore`, `ParentRoles`),
  `firestore.rules` (`stickerCreateValid`, `parentRoleValid`).


### 3.29 A new user's first week: Home, the Family tab, Expenses · 1P, requests check 2P

The new-user review of 24 October. What is decided is pinned on the JVM (`HomeAskQueueTest`,
`PutOffAsksViewModelTest`, `MonthMoneyTest`, `FamilyViewModelTest`, `CustodySetupViewModelTest`,
`OnboardingViewModelTest`) and the screens in the screenshots (`calendar_legend`,
`custody_schedule_preview`, the chat card); the navigation in `MainNavigationSmokeTest`.

- [ ] **Four tabs.** Home, Calendar, Chat, **Family**. The Family tab shows Money (this month's
      spend and who owes whom, by name), Agreements, Children and home, People and Only mine, with
      the stickers at its foot. Its money card opens Expenses with an up-arrow, and Back returns to
      the tab. Home's Money card opens Expenses too.
- [ ] **Named on the Family tab.** Linked, the money card's balance names the co-parent ("Bob owes
      you …", "Bob vám dluží …") and the Co-parent row reads "Linked: Bob"; unlinked, the row says
      what linking gives. With two families, a switch renames both.
- [ ] **What Home leads with** is §3.46's since November 2026 (the heading, Requests, Money, this
      week, the handover). Still true: no contacts, child or pet rows and no sticker card on Home.
- [ ] **A money push** (2P, Bob adds an expense): the tap opens Expenses over the Family tab, and
      Back lands on Family.
- [ ] **Requests ask once** (2P). Bob sends two change requests. Alice's Home asks once, naming
      Bob. Answer one from the inbox and go back: the pop-up does not return for the other. A third
      request, sent later, asks again.
- [ ] **The calendar legend** (behind the header's "?" since calendar K1, §3.46) names both parents,
      the handover mark and, when a window exists, the contact band.
- [ ] **A sticker reads as a card** in the thread: centred, no ticks, its first line naming who sent
      it. No other card is drawn there since November 2026 (§3.46).
- [ ] **No e-mail addresses** on the pairing screen, and the pause before sending is on for a new
      install (Settings → App).
- [ ] **Settings is Sync, App, Account.** My colour, Country and Region are in App; the family
      switcher's row is in Sync.
- **If it fails:** `presentation/family/` (`FamilyScreen`, `FamilyViewModel`), `home/HomeScreen.kt`,
  `home/HomeAskQueue.kt`, `home/MonthMoney.kt`, `navigation/NavGraph.kt`,
  `navigation/BottomNavDestination.kt`, `calendar/components/CustodyLegend.kt`,
  `chat/MessagesList.kt` (`MessageItem`), `settings/SettingsScreen.kt`.

### 3.30 The second audit's fixes · 1P, money and friend checks 2P

The three-persona audit of 24 October (CLAUDE.md design refresh item 21). Pinned on the JVM by
`HomeAskQueueTest`, `CustodySetupViewModelTest`, `OpeningHourTest`, `FamilyViewModelTest`,
`ExpenseViewModelSplitTest`, `ExpenseRepositoryImplTest` and `PushRoutingTest`, and the friend's
push in the `e2e` job (`TwoParentAccessTest`). What is left is what the phone draws.

- [ ] **One dialog per visit.** With a swap and a change request waiting, opening the app shows the
      swap; after **Later** no second dialog follows. Back to Home later shows the requests summary.
- [ ] **The swap says to whom.** "If you accept, Bob gets the day." under the offer.
- [ ] **The schedule's caption is dated.** Custody schedule, week on / week off: "From <date>: Alice
      for a week…", and the grid agrees with it. Pick 2-2-3 and a Thursday: the start moves to that
      week's Monday. A new account's onboarding preview starts on this week's Monday.
- [ ] **Send for approval.** Paired, the custody screen's button reads **Send for approval**.
- [ ] **Day view at four in the afternoon** with a 3:30 pickup opens with the pickup in view.
- [ ] **Who paid** (2P). Add an expense, **Who paid? → Bob**: the row says Bob paid, and the
      balance moves Alice's way by her share.
- [ ] **Question an expense** (2P). Alice taps Bob's expense: the dialog explains, **Question it**
      posts a card in the chat on both phones; the expense is unchanged.
- [ ] **A family friend** (2P). Alice invites a friend who redeems the code: Bob's phone gets "A
      family friend joined", and the tap opens Family friends, where he can end it.
- [ ] **130 % in Russian.** The calendar's month title is whole; Filters is a glyph.
- **If it fails:** `home/AwaitingDialogs.kt`, `home/HomeAskQueue.kt`, `custody/CustodySetupScreen.kt`,
  `custody/CustodySetupViewModel.kt` (`anchorFor`), `calendar/OpeningHour.kt`,
  `calendar/DayWeekView.kt`, `expenses/AddExpenseScreen.kt`, `expenses/ExpenseScreen.kt`,
  `data/repository/ExpenseRepositoryImpl.kt` (`questionExpense`), `data/remote/firebase/PushRouting.kt`.

### 3.31 The tester round of 25 October: earlier families, payments, child support, slots · 2P, 3P for slots

The owner's tester round (CLAUDE.md items 19, 31, 43, 47–50). Pinned by `FamilyViewTest`,
`EarlierFamiliesTest`, `ExportViewModelTest`, `PaymentTest`, `PaymentDocumentTest`,
`SupportTermsTest`, `SupportAgreementDocumentTest`, `ParentsSourceTest`, `KnownFamilySlotsTest`,
the rules suites (`payments`, `support-agreements`, `family-documents`), the functions' pairing,
unpair and account-deletion tests, and the `e2e` job (`TwoParentPaymentsTest`, the vault and
sticker cases). What is left is what the phones draw and a real pairing of four people.

- [ ] **An ended family leaves the screens** (2P, then a third parent). Alice unpairs from Bob and
      links with Carol: Bob's family's events, expenses, children and pets are on none of the
      Carol family's screens. Family → **Earlier families** lists "With Bob"; opening it shows them,
      read-only, with Documents and Export.
- [ ] **The vault after the unpair.** A document Alice filed while linked with Bob still opens on
      Bob's phone under Earlier families; neither can add one there.
- [ ] **A sticker in the chat.** Alice sends Bob a sticker: a card "Sticker: …" appears in both
      threads, and Bob's phone rings once, not twice.
- [ ] **Settle up, paid and confirmed.** Bob owes October: **I paid** on Bob's Money card (or in the
      Expenses header; no longer under the chat card, §3.25), then on Alice's phone **Money
      arrived**; both panels then read "October settled".
- [ ] **Child support.** Alice proposes 5 000 Kč on the 5th, Bob pays; Bob accepts. The months list
      October; Bob taps **I paid**, Alice **Money arrived**. Bob's reminder 3 days before posts one
      notification on the money channel, none at night, none once paid.
- [ ] **Two parents who both have a family link** (4 accounts). Alice (with Bob) and Dan (with
      Erin), both in the first slot, link: no refusal. In the new family their colours differ and
      each draws the other's days in the other's colour, while Alice's family with Bob and Dan's with
      Erin look as before.
- **If it fails:** `data/family/FamilyView.kt`, `presentation/family/EarlierFamilies*.kt`,
  `functions/index.js` (`SHARED_AUDIENCE_COLLECTIONS`, `slotsForPairing`, `SILENT_CARD_KINDS`),
  `data/payment/PaymentStore.kt`, `presentation/expenses/ExpenseSummaryHeader.kt`,
  `presentation/chat/SettleUpPayment.kt`, `presentation/support/`, `data/support/`,
  `data/family/KnownFamilies.kt`, `presentation/common/ParentsSource.kt`.

### 3.32 Day swaps understood the first time · 2P, 1P for the grid

The owner's day-swap design (CLAUDE.md design refresh item 23). Pinned by `SwapSidesTest`,
`SwapTapTest`, `SwapMarkTest`, `SwapPushTest`, `SwapPushWordingTest`, `DaySwapGroupWaitingTest`,
`CalendarViewModelTest`, `ParentColorsTest`'s hatch case, the rules suite's swap-dates bounds,
`TwoParentCustodyTest` (the push's fields read back) and `PushNotificationTest` (each direction's
words, English and German). What is left is the gesture on glass and a real push on a locked screen.

- [ ] **The way in.** Month view, paired: the "⇄" at the end of the legend row; a long press on it
      says "Swap days". Tapping it opens "Choose days to swap" with nothing chosen.
- [ ] **Choosing across months.** Pick the 30th, tap the arrow to the next month, pick the 2nd: both
      stay chosen; a tap on a greyed day of the next month at the end of the grid pages there and
      chooses it, and never opens Day view. Rotate the phone: the days stay chosen.
- [ ] **Which way, before sending.** Each chosen day shows stripes in the colour of whom it goes to
      and "→ {initial}" or "→ you"; the bar lists one line per way; **Next** opens "Swap with {name}"
      with "You give {name}", "You take" and the month as it would look. **Change days** goes back
      with the days kept.
- [ ] **After sending** (2P). "Sent to {name}…" with **Withdraw**; the days on both phones carry the
      dashed mark and the legend says "Waiting for an answer"; Day view says "You offered this day
      to {name}" or "You asked {name} for this day".
- [ ] **The push** (2P, locked screen, English and Russian). An offer of two of your days reads
      "{name} offers you 2 days" with the dates; asking for one reads "{name} asks for 1 of your days";
      both ways reads "{name} proposes a day swap — You: … {name}: …". A co-parent on an older build
      still gets "Your co-parent proposes swapping …".
- [ ] **The push names the children** (2P, meeting of 25 November 2026). In a family with children,
      the offer's push reads "{name} proposes a day swap" over "Lenička with you on …, with {name}
      on …" (CS "Lenička u vás: …; {name} má …", names never declined), a child with a schedule of
      their own left out, and so is a child of yours placed "Only me" (with two families: a child not
      yet given a family). Home's pop-up, its Requests card and the inbox card lead with "Lenička
      with you on …?" (CS/RU/UK without the question mark) and the same sentence, then "{name}
      proposes this swap" — on Home's pop-up followed by "· answer by …"; the two cards say the
      deadline in their own clock or status row. An offer from an older build still reads as above.
- [ ] **Answering** (2P). The card and Home's pop-up say who offers which way, quote the note, and
      answer with **Decline** / **Accept swap**; **Answer day by day** shows Yes/No per day; send one
      day only: the card then shows only the days still waiting.
- [ ] **Home says "you".** A handover to you reads "Handover to you today" (RU "Передача сегодня,
      дальше — у вас"); with two children apart, the one with you reads "… is with you today".
- **If it fails:** `presentation/calendar/CalendarScreen.kt`, `SwapTap.kt`, `SwapMark*.kt`,
  `SwapSelectionChrome.kt`, `components/DaySwapSelectionBar.kt`, `components/DaySwapSheet.kt`,
  `components/SwapDayChips.kt`, `changerequests/DaySwapCard.kt`, `changerequests/SwapOfferContent.kt`,
  `changerequests/SwapDayAnswers.kt`, `home/AwaitingDialogs.kt`, `data/repository/SwapPush.kt`,
  `:push-wording`'s `SwapPushWording.kt` and `PushWording.kt` (`childNames`), `shared`'s
  `domain/custody/SwapSentence.kt`, `firestore.rules` (`datesToYou`, `datesToSender`, `childNames`).

---

### 3.33 Requests gather child support, professional access and the plan · 2P, 3P for the dot

Board SW-7 (CLAUDE.md item 40). Pinned by `RequestInboxAgreementsTest`, `ParentingPlanComparisonTest`,
`InboxItemsTest`, `RequestsSourceTest`, `FamilyAgreementsSourceTest`, `ChangeRequestWithdrawTest`,
`OtherFamiliesSignalsTest` and the rules suite's per-family grant query. What is left is the two
phones and the deployed index.

- [ ] **Child support** (2P). Bob proposes child support: on Alice's phone Home's **Requests** count
      goes up by one (the calendar counts no requests since calendar K1); the inbox lists "Child support — Bob proposes …"
      under *Waiting for your answer*, and a tap opens Child support. Bob's own inbox lists his
      proposal under *Waiting for Alice* with **Withdraw request**; withdrawing removes it on both.
- [ ] **Professional access** (2P). Bob invites a mediator, who redeems the code: Alice's inbox lists
      "Professional access — Mediator {name} — your consent is needed", opening Professionals; Bob's
      lists it under *Waiting for Alice* with **Withdraw request**, which ends the grant.
- [ ] **The parenting plan** (2P). Bob answers two questions Alice has not: one row "Bob answered 2
      questions — compare and agree", opening the plan; it goes once she answers or ticks both. Bob
      edits an answer she had ticked: the row comes back.
- [ ] **The dot** (3P, after `firebase deploy --only firestore:indexes`). With Alice in two families,
      each of the three arriving in the family not on screen lights the switcher's dot, and its dialog
      row names it.
- **If it fails:** `domain/changerequests/FamilyAgreements.kt`, `data/requests/FamilyAgreementsSource.kt`,
  `data/requests/AgreementWithdrawals.kt`, `presentation/changerequests/AgreementRows.kt`,
  `presentation/changerequests/InboxItems.kt`, `data/family/OtherFamiliesSignals.kt`,
  `data/repository/ProfessionalRepositoryImpl.kt` (`observeFamilyGrants(familyId)`), `firestore.indexes.json`.

### 3.34 Camera buttons on a phone with a camera · 1P

Since MON-24 phase 2 (slices 11e and 11g) a camera button is drawn only where
`CameraCapture.available` says the phone has a camera. Every CI and UI-tour emulator boots with
`-camera-back none`, so no automated run shows these buttons.

- [ ] **Receipt** (1P). On a phone with a camera, Expenses → **+** offers to photograph a receipt; the
      photo is taken, attached and scanned as before.
- [ ] **Vault** (1P). Family → Documents → add offers the camera beside the file picker; a photo is
      filed as a document.
- **If it fails:** `presentation/platform/CameraCapture.kt` (`:shared-ui`) and its Android half in
  `app/…/presentation/platform/AndroidPlatform.kt`.

---

## 4. Release-build checks

### 4.1 REL-7: R8 and Gson on a device · 2P, fallback 1P

A green `assembleRelease` proves R8 ran. It does not prove that the stored JSON still carries its
field names. That defect has shipped once before, under Gson. Since MON-24 the app's JSON is
`StoredJson` (kotlinx.serialization, writing the bytes Gson wrote), whose keys are literals R8
cannot rename; the checks below are unchanged, because they test the result, not the library.

**[CI] since September 2026, as far as one process can go.** The `r8-runtime` job runs the
minified `r8Test` build (`release` plus the probe in `app/src/r8Test/`) on an emulator and writes
this section's child — the same medical profile, activity and emergency contact — through
`ChildInfoRepositoryImpl` into Room, then checks the stored JSON carries `bloodType`,
`intolerances`, `hereditaryConditions` and `vaccinations` and reads back complete; a pet, custody
swaps, the event draft and the chat mappers the same way (CLAUDE.md, the `r8-runtime` job). The
Firestore map is built from the same `StoredJson` text as the Room column, so a green job makes the
console check below a confirmation. What the job cannot do is below: it never signs in, so the
document itself, the co-parent's phone and the telemetry check are still the phone's.

Preconditions: install build C: `adb uninstall app.coplanly && adb install app-release.apk`. Do
the same on B's phone if you have one.

- [ ] Sign in as A. Save a child's **medical profile**: blood type, two allergies, an
      intolerance, a hereditary condition, a vaccination with a date. Also add an activity and an
      emergency contact. **[CI]** for the Room half (`r8-runtime`).
- [ ] Firebase console → `child_info/{id}`: `medicalProfile` has **readable keys**
      (`bloodType`, `intolerances`, `hereditaryConditions`, `vaccinations`), not `a`, `b`, `c`.
      Each list is non-empty. **[CI]** for the keys `StoredJson` writes; the document itself is
      the phone's.
- [ ] **2P:** on B's phone (also on build C), the same child's medical profile is **complete and
      non-empty**.
- [ ] **Fallback (1P):** run `adb shell pm clear app.coplanly`, sign in as A again, and let it
      sync. The medical profile comes back from Firestore complete. That covers both directions
      of the JSON mapping on a release build.
- [ ] A Google Calendar import on the release build works. It used google-api-client's `@Key`
      models, which R8 could break, until MON-24 phase 2; it now reads Google's JSON by hand on Ktor
      (`shared-data/`), with nothing R8 can rename, and Ktor ships its own R8 rules. **[CI]** for the
      client and the parser on a recorded page in the minified build (`HttpImportProbe`,
      `r8-runtime`); the OkHttp engine is the phone's. The release
      build is still where R8 would refuse a class Ktor references (`app/proguard-rules.pro`), so
      the import on it is worth one run; the OAuth sign-in and the network are the phone's.
- [ ] **Telemetry end to end** (a release build has `ENABLE_ANALYTICS=true`):
  - Run `adb shell setprop debug.firebase.analytics.app app.coplanly` and open Firebase
    console → Analytics → DebugView.
  - While consent is **declined**, no events arrive.
  - Grant consent in Settings → Usage statistics, and events start.
  - Decline again, and they stop.
- [ ] While on the release build, glance at the palette, the switcher and the second-co-parent
      invite (M-4, shipped but never seen).
- **If it fails:** `app/proguard-rules.pro` (the `-keepclassmembers ... { <fields>; }` rules) and
  `tools/check-r8-mapping.js`. A new Gson type without a rule is the likely cause. If the
  `r8-runtime` job was green on the same commit, the fault is past Gson — the Firestore mapping
  or the sync — and its `r8-probe` artefact holds the JSON the minified build wrote.

### 4.2 Language picker after a Play-like install · 1P

An AAB is split by language, and Play installs only the phone's languages. The fix is
`bundle { language { enableSplit = false } }`, and only an install from the **bundle** can prove
it. Until the Play Console exists (REL-6), `bundletool` stands in for internal app sharing:

```bash
adb uninstall app.coplanly
java -jar bundletool.jar build-apks --bundle app/build/outputs/bundle/release/app-release.aab \
  --output coplanly.apks --connected-device \
  --ks "$HOME/.android/debug.keystore" --ks-pass pass:android --ks-key-alias androiddebugkey --key-pass pass:android
java -jar bundletool.jar install-apks --apks coplanly.apks
```

- [ ] With the phone in (say) English, pick **Deutsch** in Settings → Language. The UI switches
      to German, not partly and not after a restart only.
- [ ] Repeat with Čeština and Русский.
- [ ] Once REL-6 exists, repeat through **internal app sharing** from the Play Console. That is
      the real test; bundletool is the closest stand-in.

---

## 5. Two phones, or three accounts

Preconditions: A and B are paired, and each phone has its own account signed in.

### 5.1 Cross-time-zone chat (CQ-18) · 2P, no real fallback

> **[CI e2e]** `TwoParentChatTest` (the `e2e` job, two accounts on the Firebase emulators, UTC+14 vs UTC−11) proves the unread count, DELIVERED and READ agree across zones. `OneParentOnScreenTest` adds one screen: A's real app draws B's message in the thread, and what A types into the composer reaches B. The phones are still needed for two screens at once in two zones — the badge, the ticks, displayed times, on-screen order — and for push delivery.

- [ ] Set B's phone **2–3 hours** away from A's (e.g. A on Prague, B on Dubai or on
      Reykjavík). Force-stop both apps.
- [ ] B sends a message. On A it arrives **unread**, the badge counts it, and the time shown is
      correct *in A's zone*.
- [ ] A opens the thread. The badge clears. On B the message's ticks reach **READ**.
- [ ] Reverse the roles.
- [ ] Order: messages sent alternately from both phones sort by real time, not by wall clock.
- [ ] **Partial fallback (1P):** send a few messages, change the phone's zone by 3 hours, and
      force-stop. The times shift by 3 hours and the order is unchanged. This checks display
      only, not the read or unread logic.
- [ ] **Report and block (play-final audit F-10)**, on a build with `COPLANLY_SUPPORT_EMAIL` set
      (without it the menu has no *Report message* entry — check that too, once):
  - Long-press one of **B's** messages: the bubble's menu offers *Reply*, *Copy text* and *Report
    message* (§3.47). Your own messages offer *Reply* and *Copy text* but not *Report message*, and
    the app's cards (an event, a change request) are not drawn. With TalkBack on, the bubble's
    actions include *Report message*.
  - Choose it: the email app opens to the support address, with the subject and a body naming
    the message ID, conversation ID and time in UTC — **not** the message's text — in the app's
    language. With no email app installed, a snackbar names the address instead.
  - The thread's **⋮** menu offers *Block and stop sharing* in red; it opens the pairing screen
    with the first unpair confirmation already up, whose text says messaging ends. **Cancel**
    both dialogs unless this is the end of the session. The menu is absent over a thread kept
    after the co-parent deleted their account (§7.1).
- **If it fails:** tags `ChatMirror`, `MessageRepo`, `ChatViewModel`, `ChatReport`. `ChatReadState` holds the
  logic, and `ChatReadStateTimeZoneTest` is the unit-level pin.

### 5.2 Family switcher and chat following the selected family (M-8) · 3A, 2P or 1P fallback

> **[CI e2e]** `MultiFamilyTest` proves the data side: A's own pairing listener brings C's family in without taking over the screen, with a second co-parent selected a new event gets that family's audience and `familyId` and its announcement goes to that thread, and none of it reaches the first co-parent. `MultiFamilyRecordsTest` pins the October 2026 leak: with C's family on screen, A's edit and sync leave a child and a pet of B's family with B's audience, and C is refused both. `MultiFamilyCustodyTest` pins its custody twin: each family keeps its own schedule, and neither reaches the other's document. `OnScreenFamiliesTest` drives the switcher on A's real screens: C's family reaches the open app by itself, with B's family on screen C's chat message puts the dot on Home's chip (its description names "New messages"), C's row in the dialog says the same, choosing it makes the new-event form name C rather than B and brings C's thread onto the Chat tab, and A's reply reaches C. `FamilyIsolationTest` sweeps every document in the emulator, both other phones' databases and every push for a canary word written in each family, with C's family also admitting a friend, a professional and a child's guest; `OnScreenIsolationTest` walks Home, the Day view, Expenses, Child information and Pets with C's family on screen and finds none of B's records. Still manual: the marks, totals and colours below, the ask-once dialog, the push from the other family, the chip on Expenses, the change-request and schedule kinds of the dot, TalkBack, and live arrival on several screens at once.

Preconditions: A is paired with **both** B and C (two families). Invite C from the Family tab.

- [ ] **Inviting the second co-parent.** On A, paired with B only: Family tab → the pairing
      screen → **Add another co-parent**.
  - Opening the row shows A's own code and its **QR**, and a toggle to **Enter a code** for
    somebody else's (October 2026).
  - Closing and reopening the row shows the **same** code, not a new one. Offline, opening it
    says so instead of spinning silently.
  - If A has a calendar-friend or professional invitation outstanding, the code shown is
    **not** that one, and **New code** leaves it working.
  - C enters the code (or scans the QR) and A ends up with two families. A keeps **the same
    colour** in B's family, and B's calendar and custody band look as they did.
  - The other way round (October 2026, tester report): C (new) shares a code and A enters it on
    **Add another co-parent** → **Enter a code** (or opens it as a `coplanly://pair` link). It
    links: A keeps **the same colour** in B's family, C takes the other slot, and an event C made
    before linking is drawn in C's colour on both phones after C's next sync.

- [ ] **The second family reaches A at once** (October 2026, tester report #4). With A's app
      **open** on B's family, C redeems A's code: within seconds, with no pull to refresh and no
      relaunch, the switcher chip appears on A's Home and its dialog lists C's family — and A
      **stays on B's family**. C's thread exists when A switches to it. (Before the fix A's phone
      learnt of C only from the next sync tick or the push.)
- [ ] **The push lands on the new family.** Repeat the pairing — with a fourth account, or after
      unpairing C — while A's app is **closed** (swiped away), and tap the **"Invitation
      accepted"** notification on A. Within a few seconds of opening, the app is on the **new
      family** — Home's chip names its co-parent — although the phone had not learnt of the family
      before the tap (a switch it does not know yet waits up to a minute for it).
- [ ] **Names and colours follow the family on screen** (tester report #11). On A, switch to C's
      family: the new-event form's owner cards name **C**, in C's colour, never B; Home's changes
      line and the calendar name C; the parenting plan is C's family's; an export of C's thread is
      signed with C's name. Switch back to B: everything names B again.
- [ ] **A child stays in its family** (October 2026, the cross-family leak). A has a child (and a
      pet) entered for B's family, with a medical note. On A, switch to **C's family**, edit that
      child (add an allergy), and pull to refresh — or wait for a sync. On **C's** phone the child
      and the pet never appear, under any family; on **B's** phone the edit arrives. This checks
      this build's client; an older build on A still writes the leak until the `firestore.rules`
      deploy with the `child_info`/`pets` family bound refuses it.
  - **If it fails:** tags `SyncService`, `PairingRepositoryImpl`, `SelectedFamily`;
    `domain/family/FamilyAudience.kt` (`recordPartnerFor`), `PairingRepositoryImpl.
    onPairingStateObserved`, `presentation/common/CoParentOnScreen.kt`.
- [ ] **Nothing of one family appears in the other** (isolation audit, October 2026). **[CI e2e]**
      for the data and the five main screens. On A, with **C's family** on screen:
  - B's events, expenses, children, pets, requests, chat cards and documents appear on **no**
    screen: Home (today, the week, the co-parent's changes, the month's figures), the calendar in
    all three views, Expenses and its totals, Child information, Pets, the Requests inbox, the
    journal and the export.
  - A record A wrote **before pairing with anyone** shows in both families marked **"Only me"**;
    an event of a family A **left** shows marked **"From an earlier family"**, in grey, without a
    person line. Neither changes a total or the balance on Expenses or Home.
  - Open the chat's event picker and ask to change one of **B's** events from **C's** thread: the
    form says the event is not in a family you are linked with; nothing reaches C.
  - **Asked once.** With an event, an expense and a child A wrote before pairing with anyone,
    Home asks once, when C's family arrives, where they belong. **Later** closes it, and it does
    not come back on the next launch. Family tab → **Records without a family** lists the
    three. Give the event to C's family: it appears on **C's** phone after a pull to refresh, and
    nowhere on B's. Give the expense to B's family: B gets a "new expense" card, and it is split
    between A and B. Choose **Keep it only mine** for the child: it leaves the list and keeps its
    "Only me" mark.
  - On **C's** phone, after a pull to refresh, none of B's records is listed anywhere, and no
    notification about B's family arrived.
  - **If it fails:** tags `FamilyView`, `SyncService`, `EventRepository`;
    `data/family/FamilyView.kt`, `domain/family/FamilyAudience.kt`,
    `presentation/common/RecordPlaceMark.kt`.
- [ ] **Each family keeps its own schedule** (October 2026, schema 45). **[CI e2e]** On A, with B's
      family on screen, B's family has a custody schedule. Switch to **C's family**:
  - the calendar shows **no custody band** (or C's family's own, if it has one), never B's
    pattern; Home's hero and the Today widget on the home screen follow within a few seconds;
  - pull to refresh: **C's** phone still shows no schedule from A (before the fix every sync gave
    C's family B's schedule);
  - set a schedule in C's family: it reaches **C's** phone and **not B's**; switch back to B's
    family and B's band, seasonal layers and swaps are as they were, on A and on B.
  - A phone upgraded from an older build may show C's family **B's old schedule** if the old
    build had already written it into C's document: the fix stops new writes, it cannot tell
    which family a stored pattern was. Set the schedule again in that family.
  - **An ended family's schedule stays behind.** Unpair A from C and pull to refresh: A's calendar
    still shows C's schedule. Then pair A with a new account, with A **accepting** the code once
    and **inviting** once: the new family starts without C's schedule both times. Pairing A with C
    again brings C's schedule back.
  - **If it fails:** tag `CustodyModelRepo`; `data/repository/CustodyModelRepository.kt`,
    `ActiveCustodyRow.kt`, `SignedInFamilies.kt`.

- [ ] Home and Expenses show a **switcher chip** beside the gear.
  - It names the family on screen by its co-parent.
  - It is absent on Calendar and Chat.
  - For an account with one co-parent it is absent everywhere.
- [ ] The chip and the Settings row open the same dialog. Switching families changes Home,
      Calendar and Expenses to that family's records.
- [ ] **Chat follows the selected family.** After switching to C's family, the Chat tab
      opens **C's** thread and the badge counts C's unread messages.
  - Switch back to B: B's thread and B's badge.
  - Messages B sent while you were on C's family arrive once you switch back.
- [ ] A **push** from the family *not* on screen, tapped, switches to that family first and then
      opens the target.
- [ ] **The cross-family dot.** With B's family on screen, have **C**:
  - send a chat message — a dot appears on the chip and on C's row in the dialog, whose line
    says "New messages";
  - file a change request on one of C's events — C's row also says "A change request is
    waiting";
  - propose a new custody schedule, or offer a day swap — C's row also says "A schedule
    proposal is waiting".
  - With TalkBack on, the chip reads those kinds, not only "new".
  - Each kind goes once it is answered (or the thread is read) on C's family; the dot goes with
    the last.
  - Never a number. News in the family **on screen** (B) never raises it. A one-family account
    shows no chip at all.
  - logcat (`OtherFamiliesSignals`) shows no "gave up" and no missing-index error.
- **Fallback (1P):**
  - Generate the invite codes as A.
  - Sign out, sign in as B, redeem, send a chat message.
  - Do the same as C.
  - Sign back in as A and check the chip, the switch and the Chat tab.

  This cannot show live arrival or pushes. Each sign-in as a different account wipes local
  data, so do it only after §2–§4.
- **If it fails:** tags `SelectedFamily`, `ChatMirror`, `ChatViewModel`;
  `presentation/common/FamilySwitcher.kt`, `data/chat/ChatPartnerSource.kt`,
  `data/family/OtherFamiliesSignals.kt` (tag `OtherFamiliesSignals`).

### 5.3 Also worth doing while two phones are paired · 2P

> Real FCM delivery cannot be emulated: the e2e job sees the `notification_queue` document written, never the push arrive.
>
> **[CI e2e]** `OnScreenAgreementsTest` answers the co-parent on one real screen: a change request's calendar banner and the inbox's Accept, Home's pop-ups for a custody proposal (accept and decline) and for day swaps (accept and decline), each confirmed on the other phone's data. What two phones add here is both screens at once and the push that brings the second parent to the screen.

- [ ] UX-15 with both parents on non-default colours (§3.3).
- [ ] MON-6b with mixed versions (§3.5).
- [ ] REL-7 on both phones (§4.1).
- [ ] The push opt-out end to end (§3.7).
- [ ] MON-4's event time (schema 39) with **one phone on the previous build**: events the
      upgraded phone creates or edits still arrive on the older one, and the older phone's
      still arrive on the upgraded one — `events.updatedAt` stays offset-free text both can
      parse. A missing event here means the wire form broke; tags `SyncService`,
      `EventRepository`. The conflict rule itself (`ConflictResolverTest`, two zones) is hard to
      reach by hand: the sync uploads a phone's own edits before it downloads, so it only
      decides when an upload failed and the download that follows succeeded.
      **[CI]** "one phone on the previous build" is now a wire contract first (CLAUDE.md, the rule
      under item 5 of "Things that are easy to get wrong"): `WireContractTest` reads older and newer
      builds' `events`, `messages` (legacy ISO `timestamp` included), `child_info`, `pets`,
      `expenses` and `event_versions` documents through this build's mappers and writes
      them back, and the `upgrade` job runs the *previous* build's copy of it over what this build
      writes. A PR that changes `app/src/test/resources/wire/current/` is the one to do this check
      for; otherwise it confirms what CI saw. The phone adds the real sync timing, both builds'
      screens, and the conflict rule under a failed upload.
- [ ] **Chat cards about an event open the event** (October 2026; `ChatCardTarget`). B creates an
      event with a description on B's own day; on A, tap its **"New event: …"** card in the
      thread at once, before any sync: the event's preview opens over the thread, description
      included, with Edit and **no** Delete, and Edit opens the event form. Same for "Event
      changed: …", "Event accepted: …" and "Event declined: …". With TalkBack, the card reads
      "Open the event", not "Open the change request".
- [ ] B creates an event on **A's** day (it waits for A's answer): its card on A opens the
      **Requests** inbox, where it is listed under **Waiting for your answer**.
- [ ] B deletes an event, then A taps that event's earlier "New event" card: a snackbar says
      **"That event no longer exists."** and nothing opens. The "Event removed: …" card itself,
      and expense and custody-proposal cards, open nothing and show no chevron.
- [ ] A change-request card still opens the inbox with that request highlighted, and a day-swap
      card the inbox with nothing highlighted, as before.
  - **If it fails:** tag `ChatEventCardViewModel`; `presentation/chat/ChatCardTarget.kt`,
    `ChatEventCards.kt` (`ChatEventCardHost`, `LocalChatEventCard`),
    `AwaitingAnswers.eventAwaitsAnswerFrom`.

### 5.4 Professional access (MON-18) · 3A, 2P or 1P fallback

Needs the REL-3 functions **and** rules deploys: without the functions the code does not redeem,
without the rules the grant opens nothing. Accounts: A and B paired, P a third account (the
professional), signed in on its own phone or after A/B on the fallback phone.

- [ ] A: Family tab → **Professionals** → Invite. Role and length are chosen first; the
      sheet says what is and is not shared. The code shares through the share sheet.
- [ ] P: Settings → Professionals → enter the code. It says the code was accepted and that
      reading starts once both parents consent. The family appears with Calendar and Parenting
      plan **disabled** and "waiting for both parents' consent".
- [ ] A and B each get the push "Professional access requested", in each phone's language.
- [ ] A's row reads "waiting for your co-parent's consent"; B's reads "waiting for your consent".
      B opens it → **I consent**. Both rows turn to "can read until {date}".
- [ ] P: Calendar opens, four weeks per page, each day names whose day it is and lists the
      shared events. No private event of A or B appears. Nothing can be tapped to edit.
- [ ] P: Parenting plan shows both parents' answers side by side, "Agreed" where both ticked,
      and the disclaimer. Nothing is editable.
- [ ] P has no way to chat, see expenses or child records (there is no route to them at all).
- [ ] A (not B) → the row → **End access** → confirm. P's calendar and plan show "nothing to
      show" at once, and the row leaves both parents' lists.
- [ ] Unpair A and B while a grant is active: the grant disappears from P's list.
- **Fallback (1P):** do the steps as A, then B, then P by signing in and out. This cannot show
  pushes arriving or P's view emptying live.
- **If it fails:** tag `ProfessionalRepository`; `presentation/professionals/`,
  `firestore.rules` `isProfessionalOf`, `functions/index.js` `acceptProfessionalInvitationImpl`.

---

### 5.5 Document vault and chat attachments (MON-23) · 2P, 1P fallback

Needs `firebase deploy --only storage` **and** the rules and indexes deploy (§0): before the
storage deploy every upload is refused; before the rules deploy the vault list is refused.
A and B paired.

**[CI]** The `e2e` job runs the mechanism on the Storage emulator against the real rules
(`TwoParentAttachmentsTest`): a vault document opens for B, who cannot delete it, and A's delete is
a tombstone; a chat file stays off the server while its upload fails and arrives after the retry,
with B's download matching its SHA-256; a stranger's download is refused. What is left here is
the screens, the pickers, the camera, a viewer app and a real network.

- [ ] A: Family tab → **Documents**. The first line says everything here is shared and
      nothing is private. **Add a file** → pick a PDF → name it, choose *Court orders* → **Upload
      and share**. "Uploading…" shows, then the row appears under *Court orders* with size, "added
      by" A's name and the date.
- [ ] A: **Take a photo** (grant the camera) of a paper → *School* → it appears under *School*.
- [ ] A: try a `.zip` or a video from the picker if the provider offers one → refused with the
      "Only PDF, JPEG, PNG, HEIC and WebP" sentence; a file over 20 MB → the size sentence.
- [ ] B: the vault shows both within seconds, without a refresh. Tapping each opens it in a
      viewer (PDF viewer, gallery). B has **no** delete button on A's rows.
- [ ] A: delete the school photo → confirm → it leaves both phones' lists.
- [ ] A, in Chat: the **paperclip** left of the composer → pick a photo → the dialog names the
      file and size and says it cannot be deleted later → **Send**. The thumbnail appears above a
      bubble carrying the file name; it ticks once it is sent.
- [ ] Same for a PDF: a chip with the name and size. B sees the thumbnail and the chip; tapping
      opens each. Image and PDF are also listed in an export (§6) as name + SHA-256.
- [ ] A in **flight mode** → send a photo: "Not uploaded yet" under it, the clock tick, never a
      check. Leave flight mode, pull to refresh: "Uploading…", then the tick. B receives it once.
- [ ] Open the same attachment twice: the second time it opens without a download (cache).
- [ ] **Vault offline (schema 43 cache).** A: open Documents online once, go back, switch on
      **flight mode**, reopen Documents. The list A last saw is shown under the line "Can't reach
      the server — showing the list this phone saw last. It may be out of date"; a document
      already opened once still opens (file cache), one never opened does not open until the
      network returns (note how long it takes to say so — Storage retries).
      Meanwhile B files a new document; A leaves flight mode: the line goes and B's document
      appears without reopening the screen. With two families (M-8), switch family offline:
      the other family's list is never shown under this one.
- [ ] **On a release (minified) build** (MON-24 phase 2, Task 8j: the first files the shipped app
      writes through kotlinx-io, which the R8 probe does not touch): A uploads a vault PDF and sends
      a chat photo; B opens both, and opens each again from the cache.
- **Fallback (1P):** do A's steps, sign in as B on the same phone and look.
- **If it fails:** tag `FamilyDocuments` / `ChatAttachments` / `MessageRepo`; `storage.rules`
  (`isOneOfPair`, `isAcceptableSharedFile`), `firestore.rules` `family_documents`,
  `data/files/`, `data/chat/ChatAttachmentOutbox.kt`.

---

### 5.6 A calendar friend of two families (L-5) · 5A, 2P or 1P fallback

Needs the rules **and** functions deploys, then `backfillRecordFamilyIds` once (it re-keys grants
from before L-5 to `calendar_friends/{familyId}__{friendUid}`; until it runs, an old grant admits
nothing). Accounts: A and B paired, D and E paired (a second, unrelated family), F the friend.

> **[CI e2e]** `TwoParentAccessTest#aCalendarFriendOfTwoFamiliesReadsBothAndLosesOnlyTheOneThatRevokes`
> runs the mechanism: two grants, both families' events read, both families listing F and reading
> her profile, one revoke leaving the other family standing. `#aFamilyFriendSeesTheFamilysCalendarThroughTheApp`
> (phase 2) reads the calendar through the app's own source: the parents' first names on the grant,
> no private event and no event of the inviter's other family, and "access ended" after a revoke.
> What a phone adds is the screens.

- [ ] A: Family tab → **Family friends**. Above the list: one line on who a family friend
      is, and the table (Calendar, Custody schedule, Expenses, Chat, Children's records, How long)
      with a check or a cross beside each yes and no, and "1 week, 30 days or 90 days" as the
      friend's how long. At 150 % and 200 % text the two columns become lines under each row, and
      nothing is cut off. TalkBack reads each row as one sentence.
- [ ] A → **Invite a family friend**: above the lengths the sheet says what F **will see** (the
      family's events, except private ones; view only) and **won't see** (the custody schedule,
      expenses, chat, children's records). After **Invite a family friend**: the code, where F types
      it, **Share code** and **Done**. Share code opens the share sheet with one message naming A,
      the code, the path "Family tab → Family friends → I have a code from the parents" and the Play
      Store link — in A's language.
- [ ] F: Settings → **Family friends** → **I have a code from the parents** opens a field in place;
      **Open the family calendar** redeems the code and opens the calendar at once. F's list then
      shows **Family calendar** "A and B · access until {date}", and **My profile** reads "Access
      until {date}", exactly as before.
- [ ] F's calendar: four weeks of the family's events, paged with the arrows, each with its time and
      "Added by {first name}"; no private event; nothing about whose day it is. An event B created
      with F taking part carries **You take part**; tapping an event shows its details with no
      action.
- [ ] D invites F too; F redeems. F's row now reads "Families: 2 · the first access ends {date}",
      the earlier of the two ends. Nothing about the first family changed.
- [ ] F opens her profile and saves it. A **and** D each open Friends → F: her name, role and
      phone show on both.
- [ ] B lists F under the A–B family only; E under the D–E family only. On a parent in two
      families (M-8), switching family shows each family's friends under that family.
- [ ] B → F → **Remove access**. F's row returns to "Access until {date}" for the D–E family; D and
      E still list her.
- [ ] With the A–B calendar open on F's phone when B removes her, it says **Your access to this
      calendar has ended** rather than the events it last showed; the D–E calendar still opens.
- **Fallback (1P, 2P):** do the steps signing in and out as each account; the rows update on the
  next open rather than live.
- **If it fails:** tag `FriendRepository`; `presentation/friends/`, `firestore.rules`
  `isCalendarFriendOf`, `functions/index.js` `acceptCalendarFriendInvitationImpl`
  (`grantParentNames` for the names).

### 5.7 The pairing link and the inviter's name · 2P, 1P + a second account fallback

Needs the functions deploy (`previewPairingInvitation`). The web link needs `firebase deploy --only
hosting` **and** a build with `PAIRING_WEB_LINK` on (`publishedPairingWebLink`, on since October
2026); the direct opening of the app needs
`web/.well-known/assetlinks.json` with the installed build's signing key (`web/README.md`).
A is signed in and not paired; B is signed in on another phone, with no family.

> **[CI e2e]** `TwoParentPairingTest#aCodeNamesItsInviterBeforeAnythingIsLinked` and
> `#aPreviewRefusesWhatTheAcceptWouldRefuse` run the callable against the real rules: a third
> account reads the inviter's first name and the code stays pending; a co-parent already paired is
> refused. `web-tests/pair-page.spec.js` drives the page in Chromium (Android, iPhone, computer,
> five languages, a bad link, no request leaving the page). What a phone adds is the dialog as
> drawn, the messenger and the hand-over from the browser to the app.

- [ ] **The invitation.** B, not linked yet, types A's code (or scans A's QR): before anything is
      linked, a full screen says "{A's first name} invites you to CoPlanly", the one-line lede and
      the four rules (one shared calendar, private entries stay private, schedule changes wait for B's yes, messages can't be edited or
      deleted, unlink in Settings). **Not now** and Back leave the code in the field and A unpaired;
      **Accept the invitation** pairs them as before. A parent already linked who enters a second
      co-parent's code still sees the short "Link with {name}?" dialog.
- [ ] **The code through a Play install** (needs the listing on an internal-testing track). A shares
      the invitation; B, without the app, taps its **Install** link, installs from Google Play,
      opens the app and signs up: the invitation screen opens with A's name and B never types the
      code — also when B rotates the phone, or leaves to fetch a password and the app is killed,
      before signing in. B signs out and in again (or another account signs in): the invitation does **not**
      open a second time. An install from the plain store listing opens nothing.
- [ ] **The short path.** Right after B accepts, once "Already entered by A" lists what A set up,
      **Looks right — open the calendar** asks only for notifications (unless already allowed) and
      a short "About you" with the name and the country — the country preselected from the phone's
      region when it is one the app has holidays for — then opens the calendar on A's schedule.
      While the summary is still loading, or found nothing, the button is not there.
- [ ] B types A's code **while already paired with A**, or A types A's own code: the field shows
      the refusal at once, with no dialog in front of it.
- [ ] An account whose name is an e-mail address shares a code: the dialog on the other phone asks
      "Link with this invite code?" — no address is ever shown.
- [ ] **The web link.** A shares the invitation to WhatsApp (or any messenger). The message carries
      `https://coparently-a39c9.web.app/pair/CODE`, and it is **clickable**.
- [ ] B, with the app installed and before `assetlinks.json` exists: the link opens the page in the
      browser; **Open in CoPlanly** opens the app on the pairing screen and the same named dialog
      appears. With `assetlinks.json` in place (a reinstall re-verifies): the link opens the app
      directly, with no page.
- [ ] B without the app: the page shows the code, **Open in CoPlanly** goes to Google Play.
      On an iPhone the page says the app is Android-only; on a computer, to open it on the phone.
- [ ] The page in the phone's language (cs, de, ru, uk, en), and in dark mode.
- **Fallback (1P):** sign in as B on the same phone after A has shared; open the link from the
  messenger there. The dialog and the page are the same; only the two screens at once are lost.
- **If it fails:** tag `PairingViewModel`, `PairingFunctions`, `InstallReferrer`; `presentation/pairing/`
  (`InvitationView.kt`), `domain/pairing/PairingUri.kt`, `domain/pairing/InstallReferrer.kt`,
  `data/pairing/PlayInstallReferrerSource.kt`, `presentation/onboarding/` (the short path),
  `functions/index.js` `previewPairingInvitationImpl`,
  `web/pair/index.html`, the App Link filter in `AndroidManifest.xml`.

### 5.8 Requests on Home and the inbox's history · 2P, 1P fallback

A and B paired, with a custody schedule. The phase 2 tester feedback: a parent wanted to see which
requests they had already accepted or declined, and the co-parent's words on an event that waits
for an answer.

> **[CI]** The rules are unit tests — `RequestHistoryTest`, `RequestInboxTest`, `InboxItemsTest`,
> `HomeFeedTest`, `RequestsSourceTest` and `ChangeRequestWithdrawTest` — and
> the screens render in the screenshot matrix (`requests_*`). A withdrawn swap and a withdrawn custody
> proposal run between two phones against the real rules in `TwoParentCustodyTest`. What a phone adds
> is the two phones answering each other live, the cards and the buttons as drawn.

> **Since November 2026 Home's Requests is one block** (CLAUDE.md design item 5, board HomeG1): the
> heading's counts, an action card per request waiting on A, "Waiting for B" rows, and **Details**.
> `HomeRequestsTest`, `HomeOrderTest`, `ScheduleChangesTest` and the `home_requests_block`,
> `home_request_details_*` screenshots pin what is decided; the calendar draws no request banner.

- [ ] Home's **Requests** block, on A, in each state: nothing waiting — "Nothing waits for an
      answer."; B sends a change request — an action card "Waiting for you" (with "Answer by …" when
      B set a deadline), "B asks to move <title>", B's note as a quote, **Details**, **Decline** and
      **Accept**, and a "1 for you" chip on the heading equal to the Home tab's badge; A sends one — a
      row under **Waiting for B** with **Withdraw**. All of it arrives and leaves live, without
      reopening Home.
- [ ] **"See all · N new"** (A's look, per family). B accepts one of A's requests: "See all" carries
      "1 new". Tap **See all**: the inbox opens (on History while nothing waits); back on Home the
      chip is gone. With two families, a look in one leaves the other family's "N new" as it was.
- [ ] **Answer from the action card** (2P). B offers a day swap and sends a change request. On A's
      Home tap **Accept** on one card and **Decline** on the other: each card leaves at once, B's
      phone shows the answers in its inbox and History within a minute, and the calendars follow. B
      answering or withdrawing on B's phone while A looks removes A's card without a reload. Past a
      custody or split proposal's deadline the card keeps only **Decline**; past any other request's,
      no answer (§5.9).
- [ ] **Answer from Details.** On a waiting card tap **Details**: a sheet (on an iPhone the system's
      page sheet) shows the request on a mini month of A's own calendar — a swap's days striped in the
      colour of whom they go to, a change request or a waiting event on its day — then B's note and
      **Decline** / **Accept** again. Answer there: the sheet closes and the card leaves. Close it
      without answering: nothing changes.
- [ ] **A schedule proposal, Proposed | Now** (B proposes a custody pattern change with a deadline).
      A's Home pops up once with the proposal drawn on a mini month: a **Proposed | Now** switch
      (the system's segmented control on an iPhone), the proposed pattern with each day that would
      change ringed in the colour of whom it goes to and a legend line saying so, **Now** drawing
      today's pattern with no rings; an accepted day swap reads the same on both sides, never as a
      change. B's note, a plan citation (when the proposal came from the plan) and "Answer by …"
      follow. No count of days or nights per parent anywhere. **Later**, then **Details** on its
      action card: the same preview. Accept from either: the grid takes the new pattern from its
      start, the past keeps its colours.
- [ ] B answers A's requests on B's phone — accepts one, declines one; A withdraws a third. A's inbox
      (**Requests**) shows each under **History** with its outcome on a neutral chip and who decided
      when; an answer A gave while offline reads **Queued** until it leaves. Home has no feed of them
      any more: its "See all" counts B's answers as "N new" and opens this History.
- [ ] B creates an event on A's days with a description: A's card under **Waiting for your answer** shows
      B's words beside B's initial, the time on A's clock, and the month with that day ringed and the
      custody colours. On B's phone the same card reads "Waiting for A" with **Withdraw request** and
      no answer. In B's event form, while the event would wait for A, the description says "A will see
      this when answering".
- [ ] **Every request can be withdrawn by the one who sent it** (October 2026, owner request). On B's
      phone, under **Waiting for A**, tap **Withdraw request** on each in turn, with no confirmation:
  - **A day swap** (one day, then a run of days): the card leaves B's waiting list and A's, both
    Histories show it as withdrawn by B, A's chat shows "Day swap withdrawn: <first day>", and the
    calendar's swap arrows go from those days on both phones. Offer a change to a day the two already
    agreed to swap (History → **Propose a change**) and withdraw it: the day stays where it was agreed.
  - **A custody proposal**: the preview leaves B's calendar, A's Home pop-up and action card go, A's
    chat shows "Custody proposal withdrawn", and the pattern in force does not move.
  - **An event waiting for A**: it leaves both phones' calendars and inboxes, and A's chat shows
    "Event removed".
  - With A answering at the same moment, whichever lands first wins and the other phone says "This
    offer has already been answered." or shows the answer — never both.
  - An A phone on an older build (if one is at hand): after a withdrawn swap it cannot offer or
    answer a swap until it is updated (CLAUDE.md item 44).
- [ ] A parent in two families: Home's Requests block, the inbox and the History hold only the family
      on screen; switching families switches them, the "N for you" chip and the badge included.
- [ ] **A split proposal is a request** (October 2026, owner request). B proposes a new expense split in
      Settings → Expense split, with an "Answer by" of tomorrow. On A's phone: the push; Home's
      **Requests** block counts it and draws its action card; Home pops up "B proposes: A pays …, B pays …" once (Later keeps it
      away until it changes); the inbox lists it under **Waiting for your answer** with Accept and
      Decline; the chat shows B's note with the shares. On B's phone: the inbox lists it under
      **Waiting for A** with **Withdraw**, the note in the chat reaches ✓✓ and then read, and the card
      says when A opened it. A accepts: both phones' Expenses use the new split, the History shows
      "Accepted", and the chat shows A's note. Repeat with Decline, and with B withdrawing (a note
      "Withdrew the expense split proposal"). With a deadline that passes unanswered (§5.9's short
      clock), the proposal is withdrawn and both see "No answer".
- **Fallback (1P):** sign in as B on the same phone to send and answer, then back as A; the states
  arrive on the next open rather than live.
- **If it fails:** tag `ChangeRequestViewModel`, `HomeViewModel`, `CustodyModelRepository`;
  `presentation/changerequests/`, `domain/changerequests/`, `domain/custody/DayOverrideTransition.kt`,
  `presentation/home/RequestsBlock.kt`, `RequestActionCard.kt`, `RequestDetailsSheet.kt`,
  `HomeRequests.kt` and `RequestsSeenViewModel.kt`, `presentation/changerequests/SchedulePreviewWithChanges.kt`,
  `presentation/home/HomeFeed.kt`.


### 5.9 Deadlines, reminders and the last chance (phase 3a) · 2P, 1P + a second account fallback

A and B paired, with a custody schedule and an event of B's on a day A can ask to move. Phase 3a, "no
request is left hanging": every request carries a deadline the proposer picks, the answering phone
reminds before it, the proposer can give a last chance, and a request nobody answers ends as "No
answer" instead of waiting for ever. Needs two phones, and for the quiet-hours step one of them set
to another time zone.

> **[CI]** `TwoParentRequestDeadlinesTest` runs the clocks between two parents against the real
> `firestore.rules` and the real callables and keepers: the clock written with an offer, its `answerBy`
> in the `day_swap_offered` push, the delivery with the reminders the answering phone planned, the
> opened mark, the last chance given only after the deadline and read back as the
> `request_last_chance` push, and an answer under it (the server's sweep closes nothing, History says
> Accepted). The end is the server's since MON-25: `TwoParentServerClocksTest` runs the scheduled
> sweep on the emulators and covers a change request, a day swap, a custody proposal and a split
> proposal ending as "No answer" — closed, the proposals withdrawn, the card posted to the thread,
> listed in the co-parent's History — and the proposer's `request_deadline_passed` and
> `request_no_answer` pushes read back from `notification_queue`. How those two pushes look is
> §5.10. Since iPhone phase 4 part C the answering parent's reminders are the server's too:
> `TwoParentServerClocksTest.theAnsweringParentIsRemindedByTheServer` has the sweep plan one from
> the answering parent's profile zone and queue the `request_reminder` push to that parent alone,
> and none for a request already answered. The pure rules are unit tests (`RequestClockTest`, `ReminderPlanTest`,
> `RequestCapTest`, `AnswerByTest`) and the cards render in the screenshot matrix. What only phones show
> is below; a step marked **[CI]** has its mechanism covered, so run it only for what is drawn, posted
> or timed.

- [ ] **A deadline on every request.** A sends a day swap, a change request and a custody proposal, each
      with the default (3 days), then one with "Tomorrow" and one with a date. The form shows the chosen
      time in the phone's clock (12/24 hour); a date past the allowed range is clamped, not refused.
      The card of each reads "Sent · Answer by <time>" on A's phone and "Answer by <time> · <relative>" on B's; a date too close reads "Too soon for a deadline" and goes out as a plain request. **[CI]** for the clock and the push's `answerBy`.
- [ ] **Reminders arrive at their planned times, from the server.** B's phone is online, then idle,
      with a request whose deadline is 3 days out: one to three reminders arrive within five minutes
      of the times the card's plan shows ("Waiting for your answer", "<A> is waiting for your answer
      until <time>."), each
      on the **schedule** channel, and each opens the Requests inbox on the request's family. Answer
      the request and the later reminders do not come. A's card counts them ("reminded N of M") and
      never shows more sent than planned. **[CI]** for the plan and the push; **not** a phone
      drawing it.
- [ ] **A reminder before B ever opened the app.** With B's phone off from before A sends the
      request, the server plans the reminders itself in B's profile zone (`users/{B}.timeZone`, in the
      Firebase console): B still gets them once the phone is on. A profile with no `timeZone` (a
      build before part C) gets none until B's phone has received the request.
- [ ] **Quiet hours follow the profile's zone.** Set B's phone to a zone six hours away, open the app
      (the profile's `timeZone` changes on the next start) and again send a request: no reminder
      comes between 21:00 and 08:00 in that zone, whatever the time is for A; one due in the night
      comes at 08:00, or not at all when 08:00 is past the deadline.
- [ ] **The opened mark.** B opens the request. A's card changes from "<B> hasn't opened it yet" to "<B> opened it · <time>"
      within a minute, on its own. **[CI]** for the write; the card as drawn is the check.
- [ ] **The last chance.** The deadline passes unanswered. A's card says "Deadline passed <time>" and offers
      "Give a last chance"; the button reads "— 24 hours" only when 24 hours fit before the cap, otherwise "— until <time>". A
      taps it once (a second tap says nothing and does not send a second push). B gets the
      `request_last_chance` push, which names the person and the time, and the card on B's phone shows
      the attention banner "Last chance · <time left>". **[CI]** for the clock, the single push and `answerBy`;
      the push as drawn and the banner are the check.
- [ ] **A proposal past its deadline can still be declined.** With A's custody proposal past its deadline and no last chance given, B's card offers **Decline** alone (no Accept, unlike a swap or a change request, which show no answer); B declines, A's History says Declined, and B can save a schedule change at once.
- [ ] **An answer under the last chance wins.** B accepts before the new time: A's History says
      Accepted, never "No answer", and nothing closes it afterwards. **[CI]**
- [ ] **The end.** Within five minutes of the end, with neither phone open, the card goes to History
      on an outlined, neutral chip (not the red of "Declined"), the thread has one "No answer" card,
      and a "No answer" proposal is withdrawn, so B can propose again. **[CI]** for the end, the
      withdrawn proposal, the chat card and History; the two pushes A gets are §5.10. **Timing:** with
      no cap close by, the request ends a day after its deadline unless a last chance is given, so a
      "Tomorrow" deadline ends about 48 hours after sending; §5.10's timing note gives a day swap
      that ends the same evening.
- [ ] **An older build answering after "No answer".** With B on the build before this one (a day swap
      cannot be refused by a clock): B answers A's swap after it ended as "No answer". The answer is
      kept, the swap is agreed, and A's phone shows it as accepted, with no error on either phone.
- [ ] **The pop-up does not return.** A request that has ended as "No answer" does not open Home's
      requests pop-up again after a restart, a sync or a family switch, and the switcher's dot goes
      out for it.
- **Fallback (1P):** sign in as B on the same phone to open and answer, then back as A. The reminders
  need the phone to stay B's, so only the cards, the last chance and the end can be
  seen; run the time zone and older-build steps with a second device if there is one.
- **If it fails:** tag `RequestClockKeeper`, `RequestClockActions`; `data/requests/`,
  `domain/changerequests/` (`RequestClock*`, `RequestDeadline*`, `ReminderPlan*`, `RequestCap*`),
  `presentation/changerequests/CardClock*`, `request_deadlines` in `firestore.rules`; for the end,
  the functions' log of `sweepRequestClocks` ("Stepped N request clocks, M left due") and
  `functions/request-clock-steps.js`; for the reminders `functions/reminder-plan.js` and the clock's
  `serverReminderTimesMillis`, `serverRemindersSent` and `serverLastReminderAt` in the console.

### 5.10 The server's two request pushes, as drawn (MON-25) · 2P, Android, two languages

A and B paired, A on an Android phone with notifications allowed, the functions and rules of MON-25
deployed and `backfillRequestClockSchedule` run once (`functions/README.md`). Since MON-25 a
scheduled function, not A's phone, tells A that B did not answer: `request_deadline_passed` when the
deadline passes while a last chance can still be given, `request_no_answer` when the request ends.
Both are pushed to A alone, at any hour, within five minutes of the moment (the sweep's period).

**Timing: what the form can give.** "Answer by" offers +1, +3 or +7 days, or a date read at 20:00;
there is no time field. A request whose first affected moment (its cap) is under 2 hours away gets
no deadline; one whose cap is 2–48 hours away gets one fixed deadline, halfway to the cap (rounded
down to a quarter hour). The deadline push needs a last chance still to be possible after the
deadline, which ends 2 hours before the cap, so it needs a cap more than about 4 hours away: with
a cap 2–4 hours away the request goes straight to "No answer" at the end, with no deadline push.
The quickest session: **at about 18:00, A offers a day swap of tomorrow** (its cap is midnight, 6
hours away). The form shows a fixed deadline of about **21:00** (+3 h): the deadline push comes then.
Without a last chance the request ends at **22:00** (the cap − 2 h, +4 h): the end push comes then.
Started earlier, the deadline is halfway to midnight and the end is still at 22:00 (the cap
− 2 h), as long as the swap is sent **before about 20:00**. Sent between about 20:00 and 22:00 (cap
2–4 hours away) there is no deadline push, and the end, which is then the deadline itself, comes
halfway to midnight; sent after 22:00 (cap under 2 hours away) there is no deadline and no clock at
all. So start every step below before about 20:00, and for the others whenever the cap is more than
about 4 hours away. The mechanism itself is [CI] (below); this section is about the notification as a phone draws it.

> **[CI]** `TwoParentServerClocksTest` runs the sweep on the emulators and reads each push back from
> `notification_queue`: addressed to A only, once each, with the family id and B's first name. The
> wording is `PushNotificationTest` (every leg) and the routing `PushRoutingTest`. What is left is
> the notification as a phone draws it, and the real FCM delivery.

- [ ] **The deadline push.** A sends a day swap of tomorrow at about 18:00 (above); B does not answer. After the
      deadline A's phone shows "<B> didn't answer by the deadline", "Nothing has changed in the
      calendar. You can give more time.", on the **schedule** channel, with B's first name and never
      an address. A tap opens the Requests inbox on the swap's family, where "Give a last chance" is
      offered. B's phone shows nothing.
- [ ] **The end push.** A does not give a last chance. At the end A's phone shows "No answer from
      <B>", "The request is closed as “No answer”. Nothing has changed in the calendar.", once; a tap
      opens the Requests inbox, where the request is in History as "No answer". The thread shows one
      "No answer" card and it pushed nobody.
- [ ] **In a second language** (start before about 20:00, so the cap is more than 4 hours away). Set A's app language to Czech (Settings → App → Language) and repeat with a
      custody proposal whose first changed day is tomorrow (its cap is midnight too): "<B>: bez odpovědi do termínu" and "<B>: bez odpovědi", worded on A's phone
      in Czech whatever B's phone speaks; the proposal is withdrawn at the end.
- [ ] **Pushes switched off.** A turns pushes off in Settings and repeats with a change request to an event that starts about 6 hours later (its cap is the
      event's start, which must be more than about 4 hours away): no
      notification appears, and the inbox and the thread still say "No answer".
- [ ] **A second family.** With A in two families and the other family on screen, the end push of the
      first family's request opens the inbox on the first family (the push names its family).
- **If it fails:** the pushes in `PushNotifier.kt` and `PushRouting.kt`, the strings in
  `push_strings.xml`; on the server `functions/request-clock-steps.js` and the functions' log of
  `sweepRequestClocks`; a push that never arrives with the queue document written is FCM or the
  token (§0).

---

## 6. Export (MON-3) · 1P

Expected: event versions, plus a PDF and CSV export started from Family tab → **Export the
record**.

**[CI]** `ExportFileWriterTest` writes both files on the emulator from a fixture (two revisions
with both clocks, a private event, a formula-looking message, an expense) and checks the CSV
parses as RFC 4180 with the statement first, the formula guard and no private event, that the
PDF opens in `PdfRenderer`, and that the share intent carries the `FileProvider` URI with a
read-only grant. Still yours: revisions that came from the server, the share sheet, and a real
spreadsheet and PDF app.

Preconditions:
- several events, including one **private** event;
- one shared event **edited twice**, changing the time and then the title.

- [ ] Settings → Export. Choose a date range that covers those events.
- [ ] **Generate the CSV.** It opens in a spreadsheet app, and the columns are readable.
- [ ] **Generate the PDF.** It opens in a PDF viewer.
- [ ] Both have a **header** saying they are a **communication record**, and not a certified or
      court-verified document.
- [ ] **Both clocks** are shown and **labelled**: the device time and the server time. They are
      not merged into one unlabelled timestamp.
- [ ] The event edited twice appears **as versions**: the original plus two edits, each with
      its own times.
- [ ] The **private** event appears **nowhere**, in either file.
- [ ] With **Also include → The parenting plan** ticked (the default) and a plan both parents
      have answered, both files end with a **Parenting plan** section: the "not the Ministry of
      Justice form" sentence, "as it stood when this record was generated", each question with
      **both parents' answers under their names** (never "Mom"/"Dad") and **Agreed** only where
      each ticked the other's current answer. Edit one answer on the other phone, export again:
      that question now reads **Not agreed**. Untick the box: the section is gone.
- [ ] In **airplane mode**, the plan section says it is **this phone's copy** and the record's face
      carries the incomplete line.
- [ ] **Private journal (MON-22, schema 41).** Family tab → **Private journal**: the screen
      says the entries stay on this phone and are never shared. Add two entries (one dated inside
      the export range, one outside it), edit one, swipe one away and tap **Undo** — it comes back
      with its text and day. On the **co-parent's phone** nothing of the journal appears anywhere.
      Export with **My private journal** unticked (the default): no journal section. Tick it: both
      files carry a **Private journal** section, after the expenses and before the plan, that
      starts with "one parent's own private notes … the other parent has not seen them", lists only
      the entry inside the range under your **name**, and shows **Last edited** for the edited one.
- [ ] The **share sheet** opens from both, and sending to e-mail or Drive delivers a file that
      opens.
- [ ] **Verification page (MON-16), once hosted · [CI]:** the `web` job already drives
      `web/verify/` in Chromium against the emulator — match, one-byte change, wrong ID, unknown ID,
      both languages, 375 px, nothing identifying on the page (see "What CI now covers"). Still
      yours: on a **computer**, open the hosted page over **https** (it refuses to fingerprint over
      plain http), choose the PDF **as it arrived by e-mail** — not a copy re-saved from a viewer —
      and see **Match** with the registration time and the period you exported; open the PDF in a
      viewer, print it to PDF again, and check the re-printed file: **No match**. Type the record ID
      printed in the PDF footer: **Registered**. Once in Safari or Firefox as well as Chrome.
- **If it fails:** `presentation/export/`, `domain/export/`, `data/export/ExportFileWriter.kt`,
  `data/versions/`; for the page, `web/verify/index.html` and `functions/export-receipts.js`.

---

## 7. Last: account deletion · 1P · **destructive**

Use the **throwaway account**, never A or B. If it is paired with A, §7.1 runs at the same time:
read it before you delete anything.

Preconditions:
- functions deployed from current `main` (it contains `6e4ec8e`);
- storage rules deployed;
- the throwaway account has authored an event with a photo, an expense with a receipt, a child
  with a medical photo and a pet with a photo (§3.10) — and, if it is paired, a vault document
  and a chat attachment (§5.5).

In the Firebase console → Storage, note the folders `event_images/<family>/<eventId>/`,
`receipts/<family>/<expenseId>/`, `medical_photos/<family>/<childId>/` and
`pet_photos/<family>/<petId>/` (`<family>` is `solo_<uid>` for an unpaired throwaway account).

- [ ] Settings → Account → **Delete account**, and confirm. It is a red confirming row, not a
      filled button.
- [ ] The app returns to sign-in, and the local data is wiped.
- [ ] In the Firebase console, the account's documents are gone from `events`, `expenses`,
      `child_info`, `pets` and `budgets`, and the Auth user is gone.
- [ ] **Storage:** all four folders are **gone**, and so is every `solo_<uid>/` folder of the
      throwaway account (L-4). Without `6e4ec8e` deployed, they stay behind,
      which is the defect that commit fixed. So are `family_documents/<familyId>/<docId>/` for
      the throwaway's own filings (the co-parent's stay). A conversation is deleted whole, with
      its `chat_attachments/<conversationId>/` folder, **only when nobody else in it still has an
      account**; a thread with a co-parent is kept for 30 days instead (L-5, §7.1).
- [ ] If the throwaway was paired, the co-parent's phone **keeps** records it had already
      downloaded (by design: nothing reconciles by absence). The web deletion page and the
      privacy policy say so.
- **If it fails:** tag `AccountDeletionService`; `firebase functions:log --only deleteAccount`;
  `deleteAuthoredFiles` and `deleteAccountDataImpl` in `functions/index.js`.

### 7.1 The departed parent's thread is kept for the one who remains (L-5) · 2P · **destructive**

Preconditions: the throwaway account **paired with A**, with a few chat messages both ways and
one attachment, on a second phone (or the same phone after §7's deletion, signing A back in —
the check reads A's side). Push notifications on for A.

- [ ] Delete the throwaway account as in §7.
- [ ] **One push, the specific one.** A's phone gets **one** notification, "Co-parent account
      deleted", naming the throwaway's name and a date 30 days from today, and saying to export
      the conversation before then. There is **no** "pairing removed" notification as well. The
      Firebase console's `notification_queue` holds one `coparent_account_deleted` entry for A and
      no `pairing_removed` one.
- [ ] **The thread stays, dated and read-only.** A's Chat tab still shows the thread with every
      message and the attachment (it still opens). Above it an attention banner reads "<name>
      deleted their account. This conversation will be deleted on <date>. Export it before
      then." with an **Export** button, and where the composer was, one line says messages can no
      longer be sent. The conversation document in the console carries `retainedUntilMillis`,
      `departedUid` and `departedName`.
- [ ] **Export it.** Tap **Export** on the banner. The export screen opens for **that** thread
      (route `export?thread=<conversationId>`), names the departed parent by name, and a CSV or PDF
      of the period contains the thread's messages under both names.
- [ ] A is unpaired (the Family tab names no co-parent), yet the kept thread is still there.
- [ ] *(optional, operator)* **The sweep.** In the console, set the conversation's
      `retainedUntilMillis` to a time in the past and wait for the next 07:00 UTC run of
      `sweepRetentionLimits` (or check back after 30 days). **Expected:** the conversation, its
      messages and its `chat_attachments/<conversationId>/` folder are gone, and the banner and
      thread disappear from A's Chat tab.
- **If it fails:** tags `DepartedThreadSource`, `ChatViewModel`, `CoPlanlyMessaging`;
  `data/chat/DepartedThreadSource.kt`, `presentation/chat/DepartedThreadNotice.kt`,
  `retainOrDeleteConversations` and `sweepRetainedConversationsImpl` in `functions/index.js`,
  `firebase functions:log --only deleteAccount,sweepRetentionLimits`.

### 3.35 The app opens on the Calendar; Home carries a badge · 1P, badge check 2P

Redesign part 2a (CLAUDE.md "UX overhaul" item 1). Pinned by `StartDestinationTest` and
`RequestsBadgeViewModelTest`; `MainNavigationSmokeTest` walks the cold start and Back. What is left is
the real launch and the badge as drawn.

- [ ] **Cold start lands on Calendar.** Kill the app and open it from the launcher: the Calendar tab
      is selected and the month shows. A push or an invitation link still opens its own screen
      over it.
- [ ] **Back exits.** From Calendar press Back: the app closes. From Home or Chat or Family press
      Back once: Calendar; once more: the app closes.
- [ ] **Home badge matches the Requests block** (2P). Bob sends Alice a change request: the Home tab
      shows a badge with the number in the "N for you" chip of Home's **Requests** heading (a proposed
      expense split counts too); TalkBack reads "1 request waiting for your answer"; answering
      it clears the badge. On a tablet the rail shows the same badge.
- [ ] **Back from a day opened on Home returns to Month.** On Home tap a day of the week tiles: the
      Calendar opens that day in Day view. Press Back: the Calendar shows Month (not the app
      closing); Back once more closes the app. The same from a month cell. A Day view chosen in
      the title's picker keeps the default Back.
- **If it fails:** `startDestinationFor` and `navigateToTab` in `presentation/navigation/`,
  `RequestsBadgeViewModel`, `rememberHomeRequestsCount` in `NavGraph.kt`; for Back from a day,
  `CalendarDayRequests` and `dayOpenedFromMonth` in `CalendarScreen.kt`.

### 3.36 The EduPage school import · 1P, sharing check 2P

EduPage import (design `docs/superpowers/specs/2026-11-12-edupage-import-design.md`). The client, the
three parsers and the store are JVM-tested against **inferred** answers (the open-source
`edupage-api` 0.13.3's description of the protocol, `EdupageFixtures`) and, since 21 November 2026,
against the shapes one live Czech school answered a parent's account (sign-in, child switch, the
class timetable a parent is given, the timeline; `EdupageParsersTest`'s `live…` cases). What is left
for a phone is everything drawn, the stored connection and the co-parent's side. Needs a parent's EduPage login (Zuzana's
school) and a build with the row switched on: a debug build, or release with
`-PCOPLANLY_EDUPAGE_IMPORT=true` (`BuildConfig.EDUPAGE_IMPORT`; the row is hidden in release otherwise).

- [ ] Settings → Sync → Connect a school → EduPage. Type the school's EduPage address (`<school>.edupage.org`,
      or the full `https://` form). It is required, and an address that is not an EduPage one is refused.
- [ ] A **wrong** password: a plain "wrong username or password", nothing stored. Then the right one:
      the screen names the school and each child with class.
- [ ] Choose the child (and, with two families, the family). Confirm. Within a minute the calendar
      shows, on each school day of the next four weeks, one event from the first lesson's start to
      the last lesson's end: **compare three days with the EduPage app**, one with a substitution.
- [ ] School events for the child's class and for the whole school appear; another class's do not.
- [ ] An event a teacher wrote about (by its exact name, before its day) carries that message, or
      its paragraph, in its description, headed by the day it was sent, and a published fee's
      sentence; an event whose message names it inflected ("na Sofijském náměstí") carries none.
      The co-parent sees the same description. A message to you alone is never quoted.
- [ ] Turn "Lesson times" off on the import screen: the coming school-hours events go, the events
      stay; turn it on: they come back.
      A test (písomka) and a homework with a date appear as all-day events titled "Subject: title".
- [ ] Update now twice: no duplicates. Delete one imported event, Update now: it does not come back.
- [ ] On the co-parent's phone: the imported events (hours, events, tests, homework) are there,
      tagged with the child.
- [ ] Two children on one EduPage login: connect both; each child's events carry that child and a
      second parent's own login for the same child makes no duplicate (the ids name the child).
- [ ] **Record the real answers.** With a debug build and a proxy or `adb logcat` that shows
      responses, save the sign-in page, the `userhome(...)` object, `curentttGetData` and the
      timeline answer (names, ids and school redacted) and replace the inferred ones in
      `EdupageFixtures` and `EdupageParsersTest`; list the timeline item types seen
      (`typ`) and fix `EdupageTimelineParser`'s three sets if they differ.
- [ ] **Change the password on EduPage**, then Update now: the row says it needs the password again;
      entering the new one resumes the import, nothing duplicated.
- [ ] **A second-factor account** (approval in the EduPage app or an e-mailed code): the app says
      to approve the sign-in in EduPage and try again; after approving, the retry connects. Note
      whether EduPage asks again on every new session.
- [ ] Disconnect: the connection and the stored password go, the imported events stay. Sign out and
      back in, and delete an account: no EduPage connection or password is remembered.
- [ ] Airplane mode, Update now: an error line, nothing lost. The password is sent only to
      `*.edupage.org` (a proxy log shows no other host).
- **If it fails:** `data/school/edupage/` (`shared-data/`: client, parsers, source),
  `data/school/SchoolConnectionStore`, `domain/school/`, `presentation/school/`. Capture the failing
  answer (redacted) as a fixture with a test.

### 3.37 The calendar's bar on an iPhone · 1P, iPhone, swap check needs a custody schedule

> **Replaced by part C** (MON-24 phase 3, part C, Task 8): the Calendar and Home now show no system
> bar, and the redesign's header leads them in content. Check §3.40's first group instead; what
> follows describes part B's bar and is kept for its history.

MON-24 phase 3, part B, Task 8. `CalendarBarsTest` holds what the bar is handed and that Android
draws every header row as before; the `ios-app` job's walk opens the Calendar tab and finds the month
as the bar's title with Today, Filters, Settings and "+" (artifact `ios-shell`, `17-calendar-bar`).
The walk's family has no custody schedule, so the swap selection's bar is not walked. What is left:

- [ ] **The bar reads as the board.** Calendar tab: the month ("November", or "November 2027"
      outside this year) is the bar's inline title; Today, Filters, the gear and "+" are its buttons,
      "+" at the edge; no "coplanly." wordmark and no "Your family calendar" lines; Month/Week/Day
      sits under the bar, above the grid card, and nothing is drawn under the bar's glass.
- [ ] **Each button.** Page to another month, tap Today: this month. Filters opens the sheet; with a
      filter on, its symbol is filled. The gear opens Settings. "+" opens New event on the selected
      day. The card's own title still opens "Jump to date…"; its arrows page, and the card draws no
      Today chip and no "+".
- [ ] **Week and Day view.** The bar's title follows the week's or the day's month.
- [ ] **Swap selection** (a family with a schedule). Tap "⇄" on the card: the bar becomes "Choose
      days to swap" with a close button and the two chevrons, which page the month; the close button
      ends the selection and the month bar returns. VoiceOver reads "Stop choosing
      days", "Previous month", "Next month".
- **If it fails:** `presentation/calendar/components/CalendarTopBar.kt`, `CalendarHeader.kt`,
  `CalendarMonthBar.kt`, `calendar/SwapSelectionChrome.kt` (`:shared-ui`), and the shell's
  `NO_BAR_ROUTES` (`ios/shell/StackHost.kt`).

### 3.38 Every iPhone screen under its system bar, and the keyboard · 1P, iPhone, onboarding needs a new account

MON-24 phase 3, part B, Task 9. `NativeBarRoutesTest` holds that the navigation bar shows over every
route but the loading screen, the telemetry question and sign-in; the `ios-app` job's walk types into
New event's description and the Chat tab's composer and checks each stays above the keys (artifact
`ios-shell`, `18-event-description-keyboard`, `19-chat-composer-keyboard`). What is left:

- [ ] **Onboarding.** Sign up with a new account: the wizard's title is the system bar's, the progress
      line and "Step 1 of 4" sit under it, and nothing is drawn under the bar's glass. From step 2 the
      bar's back button returns to the previous step, and the edge swipe does not leave the wizard.
- [ ] **The keyboard, once.** In a chat thread, tap the composer: the field and the send button rise
      just above the keys, with no gap between them and the keyboard, and the thread's bar stays where
      it was. In New event, open the description and type: the field stays in view above the keys,
      and Save stays in the sheet's bar. Close the keyboard: the screen returns to its height.
- **If it fails:** `ios/shell/ScreenController.kt` (`ScreenFrame`'s `imePadding()`, the view
  controller's `onFocusBehavior`), `onboarding/OnboardingScreen.kt` (`:shared-ui`), and the shell's
  `NO_BAR_ROUTES` (`ios/shell/StackHost.kt`).

### 3.39 What part B left to an iPhone · 1P, iPhone, the chat check needs the co-parent's phone

MON-24 phase 3, part B (Tasks 3, 4, 6, 7, 8, 11 and 12). The `ios-app` job's walk proves most of the
shell's mechanics on the emulators (artifact `ios-shell`), and its tour saves a screenshot of each
screen it reaches (artifact `ios-tour`). What only a person can judge, or what the walk does not
reach:

- [ ] **A hidden Chat tab reads nothing** (Task 3). Open the thread with the co-parent, then go to
      another tab. Have the co-parent send a message from their phone. Their phone keeps it
      unticked as read until you open the Chat tab again; then it turns read. Go to another tab and
      back: the thread keeps the messages it showed, not only the newest page.
- [ ] **Every form asks before it drops an edit** (Task 4). The walk asks on Add expense only. On
      Edit expense, Edit event, a child's and a pet's editor and a journal entry (each form that
      keeps an edit, design item 16), change something and swipe the sheet down: each asks "Discard changes?", "Keep editing" keeps the
      edit and Discard closes the sheet. A new event closes without asking (design item 16).
- [ ] **Save beside the back button** (Task 6). On a pushed screen with a primary action (the
      custody schedule's parts, My details, Connect school), the action sits at the bar's trailing edge with
      the system back chevron at the leading edge. It is disabled while the form is invalid or
      saving.
- [ ] **Chat search in the title view** (Task 7). In the thread, tap the magnifying glass: the
      search field takes the bar's title. Type: results appear and step with the arrows. Cancel
      returns the co-parent's name. With a co-parent whose name is long ("Alexandra-Margarethe"),
      the title is cut with an ellipsis and does not push the bar's buttons off.
- [ ] **A day swap from the iPhone** (Task 8; a family with a custody schedule, the co-parent's
      phone to receive it). Tap "⇄" on the calendar card and choose two days, one of yours and one
      of the co-parent's: each chosen day shows the stripes and "→ L"/"→ you" of whom it would go
      to, and a tap on a chosen day unchooses it. Open the review: the sheet opens partly expanded
      over the grid, with one row per way ("… → Lana", "… → you"), "Add a note" and "Answer by"
      opening in place, and "Send to Lana" pinned at its bottom above the keyboard while the note
      is typed. Send: a snackbar says it went and offers Withdraw, the days show the dashed waiting
      mark, and the co-parent's phone gets the swap. §3.37 covers the selection's bar.
- [ ] **No hang** (Task 8). The walk once saw the app's main thread stop answering for 30 seconds,
      and that was not reproduced. While you check the rest, note any moment the app stops
      responding, with what was on screen.
- [ ] **Sign out, delete, sign in again** (Tasks 11 and 12). Settings → Sign out of app, then sign in
      again: the tabs open at their first screens. Then, with a **test account**, Settings → Delete
      account and both confirmations: the sign-in screen, no tabs. Sign up with a fresh account: no
      trace of the deleted one, and "Continue with Google" (with a real project) asks for an account
      rather than offering the deleted one's.
- **If it fails:** `ios/shell/ShellVisibility.kt` and `common/ScreenVisibility.kt` (the hidden tab),
  `ios/shell/FormSheet.kt` and `common/DiscardGuard.kt` (the sheets), `ios/shell/NativeBars.kt` (the
  bar's buttons and title view), `ios/shell/StackHost.kt`, and `data/session/IosAccountDeletion.kt`
  with `SignInProviderSession.kt` (`shared-data`'s `iosMain`).

### 3.40 The iPhone's own controls, photos, files and the export · 1P, iPhone, the photo and share checks need the co-parent's phone

MON-24 phase 3, part C. The board for each control is on the canvas (third row,
https://claude.ai/artifact/732JJxDHeHtUp8zLFAdUTH); the owner's walk of the same boards is
`docs/superpowers/plans/2026-11-15-iphone-phase-3c-owner-check.md`. `NativeControlsTest` (the app's
Robolectric tests) holds that every adaptive control reaches the iPhone branch and that Android's is
the Material call it was, and the 470 screenshots that Android did not move; `NativeControlsIosTest`
and the walk prove the mechanics on the simulator (artifact `ios-shell`), and the tour shows six
controls in use (artifact `ios-tour`, `tour-control-…`). The simulator has no camera, no banking app
and no real receipt. What is left:

- [ ] **Calendar and Home lead with their own header.** No system bar over either, under the status
      bar, nothing under it cut off. Home: the "coplanly." wordmark, the children's avatars, the
      family switcher's chip and the gear, then "Your family calendar". The Calendar, since calendar
      K1: the month title with its year, "?", the avatars and the gear in one row, and the grid
      card's bar holds M | W | D, Today, "⇄" and "+" (§3.46). Push Settings: its system bar returns,
      and its back button reads "Calendar" (or "Home").
- [ ] **A switch** (New event → All day; Settings → Pause before sending): the system's
      switch in its green, on the card's white with no dark corners around it. Flip it from the
      switch and from the row itself; each flip is one change, and the switch never jumps back on
      its own.
- [ ] **A segmented choice** (Add expense's "Who paid?"; the Calendar's M | W | D, which is a letter
      wide per segment, not full width — §3.46): the system's control, full width. A tap selects and the screen follows. VoiceOver reads each segment.
- [ ] **Dates and times** (New event): Starts' date is the system's compact pill, which opens its
      calendar; the time opens wheels on your phone's 12- or 24-hour clock. The card's month title
      → "Jump to date" opens a half-height sheet with the inline calendar: pick a day and Done, and
      the grid goes there; swipe it down, and nothing moves. **In another time zone** (Settings →
      General → Date & Time, set it by hand to Kiritimati, UTC+14, then to Pago Pago, UTC−11): the
      day you pick is the day saved, in both.
- [ ] **Option menus** (New event → Repeat and Reminder; Add expense → Category; a pet's species; a
      child's blood type; the chat's "+"): each row ends in the system's pop-up button with its
      up-and-down chevron, the chosen value in grey and a checkmark in the menu. The chat's "+" is
      easy to hit with a thumb. VoiceOver: note whether it reads the row's name twice.
- [ ] **Questions** (an event's Delete; a document's Delete; unlinking; a dirty form swiped down):
      a destructive action asks in the action sheet from the bottom, red over a separate Cancel;
      "Discard changes?" is an alert. Cancel does nothing; a tap outside the action sheet is a
      cancel; the question opens again. Long-press a chat message: "Reply", "Copy text" and, on the
      co-parent's, "Report message" in an action sheet (§3.47).
- [ ] **In-screen sheets** (an event's preview from the grid; Filters; the day swap's review; a
      guest or friend invitation; the message templates): the system's sheet with the grabber.
      Under the event's preview and the day swap the grid stays usable; under the others it is
      dimmed. Switch tab while a sheet is up and come back: it has closed, and opens again.
- [ ] **Grouped rows** (Settings, Family): inset-grouped, small grey headers, a hairline that
      starts 16 points in, one chevron per row that opens something (Google Calendar's row keeps
      its expand arrow instead).
- [ ] **A photo picked and a photo taken.** Pick a pet's, a child's and an event's photo from
      Photos (the system's picker, no library permission asked): each is saved and appears on the
      co-parent's phone (Android or iPhone) the same way up; a HEIC photo arrives as a JPEG. Take
      one with the camera (Add expense's receipt; Documents → Take a photo): the camera is asked
      for once, in your language, and the photo is stored the same way up. Turn the camera off in
      Settings → CoPlanly: the receipt's camera says it is not allowed; nothing hangs.
- [ ] **A vault file** (Family → Documents → Add a file): a PDF from Files whose name has spaces
      and accents ("Rozsudek září 2026.pdf") uploads, keeps its name, and opens on the co-parent's
      phone; Cancel in the picker adds nothing.
- [ ] **A share** (an invitation's Share; Settle up's Share QR code; the export): the system's share
      sheet opens with the text or the file, Messages or Mail receives it intact, and closing the
      sheet leaves the screen as it was.
- [ ] **A receipt read** (Add expense → scan a receipt): photograph a real Czech shop receipt held
      straight. The amount and the date fill in. Then one **held at an angle** (about 20°) and one
      photographed sideways: the total is still found, or the form says it could not read the
      receipt and keeps the photo — never a wrong amount from two printed rows joined into one. With
      the phone in airplane mode it reads the same: nothing leaves the phone. This is the only proof
      that Vision recognises text: a CI simulator may recognise nothing, and `VisionReceiptTextTest`
      then skips its recognition checks and says so.
- [ ] **An export** (Family → Export the record): CSV and PDF. The PDF opens in Files with the
      statement first, every page's footer, and the period you chose; the CSV opens in Numbers with
      Czech and Cyrillic text intact. Sign out and back in: no exported file is left in the app.
- [ ] **The payment code** read by a banking app from the iPhone: §3.25, with the payer on the
      iPhone. A Slovak account shows no code on the iPhone (PAY by square waits for phase 4); a Czech
      one and another euro account do.
- [ ] **A Google account's picture** is drawn as its initial on the iPhone (a web address is not
      fetched); a record photo is drawn.
- [ ] **VoiceOver while scrolling the Family tab.** Turn VoiceOver on (Settings → Accessibility),
      open the Family tab and scroll it quickly from top to bottom and back, three-finger swipes and
      flicks alike, while VoiceOver reads the rows. The app must not close. In CI run 11 the tour's
      app crashed while XCUITest read the accessibility tree during that scroll: the crash is inside
      Compose Multiplatform 1.9.3 (`AccessibilityElement.accessibilityValue` reading a disposed
      element), which VoiceOver reads the same way. A crash here goes to the owner with the crash
      report; it is not ours to work around. **CI treats that crash as a warning, not a failure**
      (run 13 met it again, on the journal entry): when every crash the tour met has
      `AccessibilityElement.<get-cachedProperties>` among its faulting thread's top frames and an
      `XCTAutomationSession` frame below (`tools/ios/known-tour-crash.py`), `simulator.sh` writes a
      `::warning::` naming the visits instead of failing the job — it is XCUITest's snapshot racing a
      recomposition. Any other crash, or a failed launch, still fails it. So this check, with a real
      VoiceOver user, is the only place the race is judged. Scroll the journal and open an entry
      the same way.
- **If it fails:** the control's adaptive composable in `presentation/common/` (`AdaptiveSwitch`,
  `AdaptiveSegmented`, `AdaptiveMenu`, `AdaptiveSheet`, `ConfirmationDialog`, `PickerDates`,
  `DatePickerField`, `DesignSystem`) and its iPhone half in `ios/controls/` (`:shared-ui`'s
  `iosMain`); the header in `ios/shell/StackHost.kt` (`HIDDEN_BAR_ROUTES`); photos and files in
  `data/files/IosPickedFiles.kt`, `IosRecordPhotoStorage.kt`, `IosStorageBucket.kt`
  (`shared-data`'s `iosMain`) and `presentation/platform/IosFilePicker.kt`, `IosCameraCapture.kt`,
  `IosShareSheet.kt`, `IosImages.kt`; the receipt in `data/receipts/VisionReceiptText.kt`; the
  export in `data/export/IosRecordFileWriter.kt`.

### 3.41 The iPhone's theme: dark mode, contrast, text size and icons · 1P, iPhone

MON-24 phase 3, part D. The boards are the canvas's fourth row
(https://claude.ai/artifact/732JJxDHeHtUp8zLFAdUTH); the owner's walk of them is
`docs/superpowers/plans/2026-11-16-iphone-phase-3d-owner-check.md`. `WindowAppearanceTest`,
`IosContrastLevelTest`, `IosTypographyTest` and `SfSymbolIconTest` prove the mechanics on the
simulator, and the tour shoots the seven board screens in dark, with Increase Contrast and at the
accessibility-extra-large text size (artifact `ios-tour`, `appearance/`). What only a phone shows:

- [ ] **Dark mode switched while the app runs.** With Settings → Theme on System, open an event's
      preview sheet, then switch the phone to dark in Control Centre. The sheet, the screen under it,
      the tab bar, the navigation bar and the status bar all turn dark at once, with no relaunch;
      none stays light. Switch back: all turn light. Open an alert ("Discard changes?") and do the
      same.
- [ ] **The app's choice over the phone's.** Phone in dark, Settings → Theme → Light: every screen,
      bar, menu, picker and sheet is light, and the status bar's text is dark. Then Dark over a
      light phone: the reverse. The tint of buttons and chevrons is the indigo in light and the pale
      lavender in dark, never the indigo on a black bar.
- [ ] **Increase Contrast** (Settings → Accessibility → Display & Text Size). Turned on while the
      app is open, the text and outlines darken at once (the medium level, not the high one); the
      lavender ground and the white cards stay; the parent colours do not change. Turn it off: as
      before.
- [ ] **The largest text size** (Settings → Accessibility → Display & Text Size → Larger Text, the
      largest Accessibility size). On Home, Expenses and the event form nothing is cut: an amount
      wraps rather than ends in "…" (design item 15), side-by-side pairs stack, the form's Save is
      reachable, and the native bars and the date pill still fit. Compose stops growing the text at
      1.8 times; note whether that reads too small next to the system's own screens.
- [ ] **VoiceOver reads the icons as before.** With VoiceOver on, the icon buttons of the tab bar,
      the calendar's card (Today, "⇄", "+"), the chat composer and Settings' rows read the same
      names they read on Android; no icon reads as "image" alone, and a decorative icon reads
      nothing.
- [ ] **SF Pro draws every language.** Set the phone to Ukrainian, then Russian, Czech and German:
      no letter falls back to another font mid-line (і ї є ґ ʼ, ř ů, ß). An amount in hryvnias shows
      ₴, and a document number with № draws the sign. The "coplanly." wordmark stays in its own
      typeface, not SF Pro.
- **If it fails:** the window's style and tint in `ios/shell/WindowAppearance.kt` and `NativeShell.kt`;
  the contrast level in `presentation/theme/ContrastLevel.ios.kt`; the type in
  `presentation/theme/AppFontFamily.ios.kt` and `Type.kt`; an icon's symbol in
  `presentation/common/SfSymbolTable.kt` (change the approved JSON first) and its drawing in
  `AppIcon.ios.kt` and `SfSymbolBitmaps.kt` (`:shared-ui`'s `iosMain`).

### 3.42 Accounts: Apple, sign-in methods, the new-account question and Google Calendar on an iPhone · 1P, an iPhone and an Android phone, a debug build (the Apple flag is off in release)

MON-24 phase 4, part A. The boards are the canvas's fifth row
(https://claude.ai/artifact/732JJxDHeHtUp8zLFAdUTH). The rules are CLAUDE.md item 51. Unit and
functions tests prove the linking rules, the generic messages and the token's exchange, revoke and
deletion with Apple's endpoints stubbed; `IosFirebaseAuthEmulatorTest` links on the Auth emulator,
and the iPhone walk opens Sign-in methods. Apple's real sheet and Google's real grant run only on a
phone. **First:** the owner's console steps 1–3 (`functions/README.md`, "Sign in with Apple") are
done and the functions deployed; a device build will not sign before step 1.

- [ ] **Apple on an iPhone.** On the sign-in screen, Apple's black button sits above Google, at
      least as large. Sign in with a fresh Apple ID, sharing the name: the account's profile name is
      that name. Sign out, sign in again: the same account, and the name is not asked or changed.
      Repeat with "Hide My Email" and no name: the profile name is empty (the Profile step asks for
      one) and never the relay address's random part.
- [ ] **Apple on Android.** The same button opens Apple's page in a Custom Tab; signing in with the
      Apple ID used on the iPhone lands in **the same account** (same family, same name). Closing the
      tab shows no error.
- [ ] **Linking each way.** Settings → Account → Sign-in methods: from an e-mail account add Google,
      then Apple (each Linked at once, and the Settings row's value lists them). Sign out and sign in
      with each one: the same account. Do it the other way from an Apple account: add e-mail, then
      Google. On both platforms.
- [ ] **A method another account holds.** Add a Google or Apple account that already signs in to
      another CoPlanly account: nothing is linked, the banner says it belongs to another account and
      names nothing about it (no address, no name), and you stay signed in as before.
- [ ] **The last method.** With one method linked, it carries no Remove button, and the note under
      the group says any method can be removed except the last. With two, remove one (an action sheet on the iPhone asks first): the
      other has no Remove left.
- [ ] **The new-account question.** Sign in with a Google or Apple account that has no CoPlanly
      account: before onboarding, "Already use CoPlanly?" asks once. "This is a new account" goes on
      to the wizard and never asks again on this phone. Repeat with another new account and choose
      "Sign out and try again": you are signed out, and the empty account is gone (signing in with
      the same method asks again, as a new account). An account made with "Create account" by e-mail
      is never asked.
- [ ] **Apple's token is revoked.** On the iPhone, signed in with Apple, delete the account
      (Settings → Account → Delete account). On the iPhone's Settings → your name → Sign-In &
      Security → Sign in with Apple ("Apps using Apple ID"), CoPlanly is gone within a minute. Then,
      on a second account, remove Apple in Sign-in methods: the same. (An Apple method added on
      Android keeps no token, so it is not on this list's account until the iPhone signed in with
      it.)
- [ ] **Google Calendar on an iPhone.** With `COPLANLY_GOOGLE_WEB_CLIENT_ID` set and a bundled
      `GoogleService-Info.plist`, Settings shows the Google Calendar row. Connect: Google asks only to
      "See the events on Google calendars you own"; the primary calendar's events appear in the
      calendar as private events, and again after the app returns to the foreground. Disconnect:
      the row reads not connected and CoPlanly leaves the Google account's "Third-party apps with
      account access" list. Reconnect at once: Google asks for consent again and the import works an
      hour later too.
- [ ] **A reconnect after a revoke that failed.** Connect, go offline (Airplane mode), disconnect,
      come back online and reconnect. Note whether the row still imports after about an hour, or
      falls to "Access expired or was revoked" with Reconnect: GoogleSignIn-iOS cannot force a
      refresh token, so a grant the phone could not revoke may answer without one. Either result is
      known; record which, and remove CoPlanly in the Google account's list once to recover.
- **If it fails:** Apple on the iPhone in `AppleSignInBridge.swift`, `ios/IosCredentialSignIn.kt`,
  `ios/AppleAccount.kt` and `ios/AppleNonce.kt`; on Android in `AndroidCredentialSignIn.kt`; the
  methods in `FirebaseAccountLinking.kt`, `IosAccountLinking.kt` and `SignInMethodsViewModel.kt`;
  the question in `NewAccountAsk.kt` and `NewAccountAskViewModel.kt`; the token in
  `functions/apple-auth.js` and `exchangeAppleAuthCode`/`unlinkApple`/`deleteAccount` in
  `functions/index.js` (the functions' log names the step and Apple's status, never a token); the
  calendar in `IosGoogleCalendarAccount.kt`, `GoogleGrantRevocation.kt`,
  `IosGoogleCalendarSignIn.kt` and `GoogleSignInBridge.swift`.

### 3.43 Pushes and reminders on an iPhone · 2P, an iPhone and the co-parent's phone, a development and a TestFlight build

MON-24 phase 4, part C. The rules are CLAUDE.md items 9, 15 and 42 and "Phase 4's part C". The
wording is held to Android's byte for byte on the JVM (`PushWordingGoldenTest`) and run on the
simulator (`PushWordingIosTest`, `ExtensionEntryTest`); the `ios-app` job pushes with `simctl push`
(`PushUITests`: the banners delivered, one for another uid never worded, a chat push tapped into
its thread). The simulator does not run the Notification Service Extension for a `simctl push`, so
**a worded banner and the extension's memory are checked only here**; the local reminders run against a fake center
(`IosEventRemindersTest`, `IosSupportRemindersTest`); the server's reminders run on the emulators
(`TwoParentServerClocksTest`). **APNs works only on a device**, so the delivery, the lock screen,
the extension's real memory and a reminder firing are checked here. **First:** §0's part C steps
(the rules and functions deployed, the capabilities, the APNs key in Firebase; the filtering
entitlement applied for) and a `GoogleService-Info.plist` in the build — without one the app runs on
the emulators and never registers.

- [ ] **The permission is asked in context.** A fresh install asks nothing at launch. Onboarding's
      Notifications step asks once; an event's Reminder row and Settings' push switch ask when
      nothing was asked yet. Denied: the switch reads off. Revoke the permission in iOS Settings and
      come back: the switch reads off. Allowed and on: `users/{A}.fcmToken` holds a token
      (Firebase console); switch off: the field is gone.
- [ ] **A push arrives, worded.** On a development build, then on a TestFlight build (APNs'
      production environment), have B add an expense and send a message: the iPhone shows "New
      expense" with B's name and the amount, and the message's start, in the app's language — never
      "You have a new update in CoPlanly.". Change the iPhone's language to Czech and repeat: the
      text follows. Locked phone and app closed included.
- [ ] **The same text as Android.** Send the same push types to the Android phone in the same
      language (a day swap of two days, a change request with a deadline, an expense with a share):
      title and body read alike on both, plurals included ("2 dny", "5 dnů" in Czech).
- [ ] **A tap opens its screen, on its family.** With the app closed (a cold start), tap B's day
      swap push: the Requests inbox opens on the swap's family. With A in two families and the other
      on screen, tap the first family's push: the family switches first. A chat push opens its
      thread. A push while the app is open shows a banner with sound.
- [ ] **The previous account's push names nobody.** Sign out, sign in as another account, and have B
      send a message to the first one: at most the neutral "You have a new update in CoPlanly."
      appears, never B's name or words (the extension's filtering entitlement, once granted, shows
      nothing at all — note which you saw). Sign-out deleted the first account's `fcmToken`.
- [ ] **The extension's memory on a phone.** Connect the iPhone to a Mac, open Console, filter on
      `COPLANLY_NSE_MEMORY`, and receive a few pushes (an expense, a long message, a swap): each line's
      `footprint=` and `peak=` stay under 20 MB (20 971 520 bytes). Record the highest.
- [ ] **A token refresh.** Delete the app, reinstall it and sign in: `fcmToken` is the new token,
      and B's next push arrives on the reinstalled app.
- [ ] **A request reminder from the server.** B sends A a request with a deadline 3 days out; A does
      not answer. The reminders arrive on the iPhone at the planned times (§5.9), worded "Waiting for
      your answer", none between 21:00 and 08:00 on the iPhone's clock, and a tap opens the Requests
      inbox. Answer it: no further reminder comes.
- [ ] **An event reminder, on time, on a locked iPhone.** Create an event 40 minutes ahead with a
      30-minute reminder, lock the phone: the reminder comes on the minute, titled with the event and
      "Starts at <time>" in the app's language; a tap opens the Calendar on the event's family.
- [ ] **A deleted event stops reminding — after a sync.** Arm a reminder on the iPhone, delete the
      event on the Android phone, open the iPhone app (a sync runs): its reminder no longer comes.
      Then repeat but leave the iPhone app closed: it can still remind once. That is the known limit
      (a local notification runs no code when it fires); record it, it is not a finding.
- [ ] **A weekly event's next week.** A weekly event reminds this week; the next week's reminder is
      armed at the next app start or sync (not the moment this one fires), so open the app once
      between the two.
- [ ] **The child support reminder.** As the payer, turn on child support reminders 3 days before:
      the reminder comes at 09:00 on that day, names the due day, the amount and the payee, and opens
      Family → Child support. Record "I paid" before the reminder's day: no reminder comes, and next
      month's does. A reminder whose time has passed by the next start comes about a minute later,
      or at the next 09:00 when that minute is at night; a month already reminded is not reminded
      again (on the iPhone a month counts as reminded once its time passes, even with notifications
      off — the known difference from Android).
- [ ] **Sign-out and deletion end it.** Sign out (or delete a throwaway account): no reminder of that
      account comes afterwards, its `fcmToken` is gone, and B's pushes to it no longer arrive.
- **If it fails:** registration in `IosPushRegistration.kt`, `NotificationPermission.kt`,
  `PushTokenBridge.swift` and `AppDelegate.swift`; the extension in
  `iosApp/CoPlanlyNotifications/NotificationService.swift` and `push-wording`'s `ExtensionEntry.kt`
  (its `PushStrings` files come from `tools/ios/generate-push-strings.js` at build time); the App
  Group in `ios/AppGroupShare.kt`; a tap in `IosApp.openPush` and `LaunchLinks.forPush`; the local
  reminders in `data/notification/IosLocalReminders.kt`, `IosEventReminders.kt` and
  `IosSupportReminders.kt`; on the server `buildFcmMessage`'s `apns` block and
  `functions/reminder-plan.js`. A push that never arrives with its queue document written is APNs:
  the key in the Firebase console, the capability, or `aps-environment` (§0).

### 3.44 The Today widget and background refresh on an iPhone · 1P, an iPhone, a development build (Xcode on a Mac), the co-parent's phone for the last check

MON-24 phase 4, part D. The rules are CLAUDE.md item 18's iPhone half and "Phase 4's part D". The
model, the wording and the snapshot's shape are held on the JVM and the simulator
(`TodayWidgetTextTest`, `WidgetSnapshotVectorsTest`, `WidgetSnapshotWriterTest`,
`BackgroundRefreshTest`, `DailySchoolImportTest`); CI builds the extension. **What the widget draws
on a home screen, WidgetKit's reload and timeline, and the system running a background refresh are
checked only here.** **First:** the owner's steps: the App Groups capability with
`group.app.coplanly` on the `app.coplanly.widget` App ID (as for the notification extension), and
Background App Refresh on in iOS Settings → General.

- [ ] **Both sizes.** Add the Today widget small and medium to the home screen. Small: whose day it
      is and the day's lines; medium: two columns, the title, custody, contact windows and handover
      on the left, today's events (each with a mark in its owner's colour) and the footer on the
      right. Both are readable at the default text size and the medium one's two columns do not
      clip a typical day. Tap each: the app opens on the Calendar, on today.
- [ ] **Locked phone, refresh fires: nothing happens, nothing fails.** Lock the phone and let a
      refresh fire (on a development build, pause in the debugger and run `e -l objc -- (void)
      [[BGTaskScheduler sharedScheduler] _simulateLaunchForTaskWithIdentifier:@"app.coplanly.refresh"]`,
      with the phone locked after being unlocked once; Xcode's Debug → Simulate Background Fetch
      launches no `BGAppRefreshTask` and checks nothing here). The run ends at once, no sync
      starts, no crash or error appears in the console, and the widget still shows what it last
      drew.
- [ ] **Locked phone, cold launch.** Lock the phone, kill the app, wait for a background refresh (or
      reboot and leave it locked): no crash in the device log (Xcode → Devices and Simulators →
      View Device Logs, no CoPlanly report and no "CoPlanly uncaught exception" line). Unlock and
      open the app: the session starts (the sync runs, the chat follows) and the widget updates.
- [ ] **Signed out.** Sign out in the app: the widget shows "Sign in to CoPlanly to see your day."
      (the app's own sentence, in the app's language) and nothing of the account (no name, no
      event). Sign in again as the same account: the widget shows that account's day. Then as
      another account: the widget shows the signed-out line until that account's first sync, then
      only that account's day.
- [ ] **Language.** Change the app's language (iOS Settings → CoPlanly → Language, or the phone's
      first language, Czech then German): open the app once and the widget's lines, its custody
      sentence, times and the gallery's name read in the new language.
- [ ] **A night passes.** Leave the phone overnight without opening the app: in the morning the
      widget shows the new day (its title, its events), not yesterday's; after seven days without
      the app it shows the "open the app" line.
- [ ] **A refresh brings a co-parent's new event.** B adds an event for today on the Android phone;
      leave the iPhone unlocked on the home screen (app in the background) and simulate a refresh
      as above (a development build; a real one comes when iOS decides): the event appears on the
      widget without opening the app. A private event of B's never appears.
- [ ] **The daily school import.** With a school connected, open the app twice on one day: the
      import ran after the first launch's sync and not after the second (the "last imported" time
      is unchanged); the next day it runs again. Offline, it does not run and the day stays free.
- [ ] **Background App Refresh off.** Turn it off in iOS Settings: the app still syncs and writes
      the widget when opened; nothing breaks.
- **If it fails:** the snapshot in `ios/WidgetSnapshotWriter.kt`, `IosWidgetSources.kt` and
  `presentation/widget/WidgetSnapshotBuilder.kt`; the drawing in
  `iosApp/CoPlanlyWidget/TodayWidget.swift` and `TodayWidgetViews.swift`; the reload in
  `WidgetReloadBridge.swift`; the refresh in `ios/BackgroundRefresh.kt`, `ios/IosApp.kt` and
  `BackgroundRefreshBridge.swift`; the school import in `data/school/DailySchoolImport.kt`. A widget
  that shows the signed-out line while signed in: the App Group capability on the widget's App ID,
  or the account check that has not run yet. One that never updates: the App Group, or WidgetKit's
  own reload budget.

### 3.45 The iPhone's platform halves · 1P, an iPhone, an Android phone, a development build

MON-24 phase 4, part E1. The rules are CLAUDE.md's "Phase 4's part E1". The LZMA1 port is held byte
for byte to xz-java on the JVM (`Lzma1EncoderParityTest`), the links in `MailtoTest` and
`TelUriTest`, the invitation's matrix in `IosInviteQrCodesTest` and dictation's rules over a fake
recognizer; **what a camera, Quick Look, the pasteboard, the speech recognizer and a bank's app do
is checked only here.**

- [ ] **Scan a real invitation QR.** On the Android phone show an invitation's QR; on the iPhone scan
      it from the pairing form. The code fills in and the "Link with …?" question names the
      inviter. A QR of anything else (a web address) does nothing.
- [ ] **Show one's own QR.** On the iPhone open the invitation; scan its QR with the Android phone:
      the same code and link arrive.
- [ ] **Paste a code.** Copy a code in Messages; on the pairing form, "Add another co-parent" and
      the guest code field, tap the system paste button: the code fills in with no "pasted from"
      prompt beyond the system's own.
- [ ] **Copy an IBAN.** On the payer's phone copy the IBAN from a settle-up card; on a Mac signed
      in to the same Apple account, paste: nothing arrives (the copy is local-only).
- [ ] **A vault PDF in Quick Look.** Open a document in Family → Documents: Quick Look shows it and
      sharing from it works.
- [ ] **Dial a contact.** Tap a contact's number: the dialler opens with it.
- [ ] **A report mail draft.** Report a chat message: the mail composer opens with the support
      address, the subject and the body, including Cyrillic and line breaks, intact.
- [ ] **Dictate in flight mode.** Turn on flight mode and dictate a message: the words arrive, so
      recognition ran on the phone. Repeat in each of the five languages (English, Czech, German,
      Russian, Ukrainian), and **record which of them show no microphone** (no on-device model):
      ______. Send the app to the background while dictating: it stops and keeps what was heard.
- [ ] **Before granting speech recognition** on a fresh install, note whether the chat's microphone appears
      at all (`supportsOnDeviceRecognition` is read before authorization); if it does not, record it: ______.
- [ ] **PAY by square.** For a Slovak account's payment, a Slovak bank's app reads the code on the
      iPhone and the payment matches; the same payment's code on an Android phone is identical.
- **If it fails:** the halves in `presentation/platform/Ios*.kt`, `ios/controls/QrScannerController.kt`,
  `PasteButton.kt`, `presentation/chat/IosSpeechDictation.kt` and `AppleSpeechRecognizerSource.kt`;
  the code in `domain/platform/Lzma1Encoder.kt`. A missing microphone: the language's on-device
  model; a prompt that names the pasteboard: the paste control's host.

### 3.46 Home's Requests, the calendar K1 and a chat of people · 1P on Android and an iPhone, push and thread checks 2P

The November 2026 redesign (spec `docs/superpowers/specs/2026-11-22-home-requests-calendar-concepts-design.md`;
CLAUDE.md design items 5 and 8, "Things that are easy to get wrong" 40 and 45). What is decided is
pinned in `commonTest` (`HomeOrderTest`, `HomeRequestsTest`, `MonthCellPillsTest`, `ThreadMessagesTest`,
`BuildThreadTest`, `ChatReadStateTest`, `LaunchLinksTest`), the card push's tap in `PushRoutingTest`
and `PushNotificationTest` (every emulator leg), and the screens in the screenshot matrix
(`calendar_header`, `calendar_grid_card`, `calendar_legend_sheet`, `home_requests_block`,
`home_money_card_*`); the e2e, UI tour and XCUITest walks follow the new controls. Answering on Home
and Details are §5.8's, settle-up end to end §3.25's. What is left is the screens as drawn, the
system's controls and hyphenation on a phone, VoiceOver and the push that arrives.

- [ ] **Home's order** (Android and iPhone). The wordmark row (children's avatars, the switcher chip
      with two families, the gear), "Your family calendar" over "Together, for <children>", then
      **Requests**, **Money** ("Spent in <month>" and who owes whom; a tap opens Expenses), **This
      week**, the next handover. No Updates card, no "Open requests" card, no stat tiles and no
      chat tile. At 200 % font the heading's second line stays and the money figures wrap. On a
      tablet held sideways: heading and Requests on the left, Money, the week and the handover on the
      right.
- [ ] **The Calendar's header** (Android). One row: "November 2026 ▾" with the year lighter — this
      year's too — then "?", the children's (and pets') avatars from two members and the gear; no
      wordmark, no "Your family calendar", no "Show for" strip, no legend row, no Today card under
      the grid and no request banner over it. Tap the title: "Jump to date". At 130 % in Russian the
      avatars and the gear go to a line of their own and the title stays whole.
- [ ] **"?" and Filters.** "?" opens "What the colours mean": the legend with both parents' names
      and, under it, **Filters**, which opens the filter sheet as before. Hide an event type: "?"
      wears a dot; show it again: the dot goes.
- [ ] **The avatars filter.** Tap Emma's avatar: it is ringed and the grid keeps only the events
      naming Emma (an event naming nobody shows only unfiltered); tap Leo's too: both; tap both
      again: everyone. A family with one
      child shows no avatars. TalkBack names each avatar and says whether it is chosen.
- [ ] **The card's bar.** M | W | D on the left, then **Today** (a word), "⇄" and "+"; no arrows.
      Swipe for the next and previous month (and week and day); Today returns. TalkBack reads the
      segments as "Month", "Week", "Day".
- [ ] **Pills** (Android). A day with three events shows two pills and "+1"; a long Czech or German
      title ("Rodičovské sdružení", "Parent meeting") breaks over two lines at a space, never inside a
      word; one with a word wider than the pill ("Elternsprechtag") takes one line and ellipsises. At 200 % font a cell too short for a line
      draws the coloured bar, never half a title.
- [ ] **The Calendar on an iPhone.** No system bar over it; the same header under the status bar,
      the M | W | D control the system's `UISegmentedControl`, a letter wide per segment, with
      Today, "⇄" and "+" on its row. **VoiceOver reads each segment as its letter** ("M", "W", "D";
      only the control as a whole carries "Month, Week, Day") — record what it says:
      ______. Pills: a long title breaks over two lines at a space as on Android, or takes one line
      with an ellipsis when a word is wider than the pill; note any title broken inside a word:
      ______. Push Settings from
      the gear: its system bar returns, its back button reads "Calendar".
- [ ] **The thread holds the parents' words** (2P). Bob adds an event, sends a day swap and a
      message with a photo, then a sticker. Alice's thread shows the message, the photo and the
      sticker only — no "added an event" or swap card, no day separator over a day of cards alone,
      and an empty thread's empty state when only cards were posted. The Chat badge and the
      conversation's unread count go up for the message and the sticker, not for the cards, and the
      conversations list orders by the last message, not the last card. The export of that week
      still lists every card.
- [ ] **A card's push opens Home** (2P, Android and iPhone). With Alice's app closed, Bob edits a
      shared event or withdraws a day swap, and Alice gets that card's chat push (a card with a push
      type of its own, such as a new swap, sends that push instead): the tap opens Home on that
      family, not the thread. A plain message's push opens the thread.
- **If it fails:** `presentation/home/HomeSection.kt`, `HomeScreen.kt`, `RequestsBlock.kt`,
  `MoneyCard.kt`, `common/HeadingLines.kt`; `presentation/calendar/components/CalendarHeader.kt`,
  `CalendarMonthBar.kt`, `CalendarLegendSheet.kt`, `presentation/calendar/MonthCellPills.kt` and
  `CellPills.kt` (`pillLines`); `domain/chat/ThreadMessages.kt` (`isShownInThread`),
  `presentation/chat/MessagesList.kt` (`buildThread`), `MessageDao.observeUnreadCount`;
  `PushDestination.forChatCard`, `PushNotifier` (Android), `LaunchLinks.forPush` (iPhone).

### 3.47 The newest message in view, and replies · 2P, 1P for the thread, Android and an iPhone, an older build for the plain-message check

The 25 November 2026 chat work (spec `docs/superpowers/specs/2026-11-25-chat-newest-and-replies-design.md`;
CLAUDE.md design items 8 and 14, "Things that are easy to get wrong" 26 and 47). What is decided is
pinned in `commonTest` and the JVM tests (`ReplyQuoteTest`, `NewestButtonTest`, `ChatViewModelReplyTest`,
`ChatSearchViewModelTest`, `CommunicationRecordBuilderTest`, `CommunicationRecordCsvTest`,
`RecordLayoutTest`, `SecurePreferencesContractTest`, `SfSymbolTableTest`) and the thread in the
screenshot matrix. What is left is the gestures and the keyboard on a real screen, the push that
arrives, an older build, and the file a court reads.

- [ ] **The thread opens on its newest message** (Android and iPhone). With 60 or more messages, open
      the Chat tab: the newest sits just above the composer, with "Load earlier" at the very top. Go
      to another tab and back, rotate, open the thread from a message push, come back from
      Settings: the newest is in view each time.
- [ ] **The keyboard and the reply bar** (Android and iPhone). Tap the composer: the newest message
      stays above the keyboard, not under it. Type four lines, then start a reply: the composer
      grows and the reply bar appears and the newest message is still fully in view, never behind
      them. Dismiss the keyboard: the thread does not jump.
- [ ] **"↓" and its count** (2P). Scroll up a few screens. Bob sends two messages: the list does not
      move, "↓" shows with 2. A third from Bob makes it 3. Send one from Alice's *other* phone or
      send your own message: your own are not counted, and your own message brings the newest into
      view. Scroll up again: "↓" shows without a count. Tap it: the newest, the button gone.
      Scroll to the newest by hand: the count resets. A message found by search sits clear of the
      button, not under it.
- [ ] **Swipe to reply** (Android and iPhone). Drag Bob's message to the right: past a short
      distance (about 56 dp) an arrow shows and the phone gives a light tick; letting go there
      starts the reply (the reply bar names Bob and shows the message's first line); letting go
      before it starts nothing. The drag is horizontal only: the list does not scroll sideways,
      and a vertical scroll that starts on a bubble still scrolls. Your own message works too
      ("Reply to your message"). **On the iPhone a rightward swipe on Bob's bubble, which sits at
      the left edge, in a thread pushed over the conversation list, must not also trigger the
      system's back gesture**: note what happens from the very edge and from 30 pt in:
      ______.
- [ ] **Long press** (Android and iPhone). Long-press Bob's text message: a light tick, the pressed
      bubble is washed and every other bubble is dimmed, and one menu offers **Reply**, **Copy
      text** and **Report message** (the last only on a build with a support address); Android draws
      a menu on the bubble, the iPhone an action sheet. Your own message: Reply and Copy text. A
      photo or a sticker: Reply, no Copy text. Close the menu: the thread returns to normal. Copy
      text, then paste in another app: the text arrived, and on an iPhone with a Mac nearby it is not
      offered to the Mac. TalkBack and VoiceOver: each message has Reply (and Copy text, Report
      message) among its custom actions.
- [ ] **A reply between two phones** (2P). Alice replies to Bob's "ok, 3": the reply bar over the
      composer, its ✕ cancels (the draft stays), then send. Bob's phone shows the bubble with a
      quote over its text, "Alice" and "ok, 3" — and on Alice's own phone the quote reads "You" when
      she quoted herself. Bob taps the quote: the thread scrolls to the original and washes it for a
      moment, also when the original is old enough to need "Load earlier". Reply to a photo (the
      quote names the file) and to a sticker (the sticker's phrase). Bob gets one push for the
      reply, worded like any message.
- [ ] **The reply survives leaving** (1P). Start a reply and type half a sentence, switch to Home and
      back, then force-stop the app and reopen: the reply bar and the draft are both there. Send:
      the bar is gone and the next message is not a reply. With the pause before sending on, send a
      reply and tap Undo: the reply bar returns with the text.
- [ ] **An original that is not on the phone** (2P). On a freshly installed Alice, with only the
      newest page loaded, a reply to a very old message she never downloaded shows "Message
      unavailable", and a tap on that quote does nothing. A reply whose quote is shown but whose
      original is older than the loaded messages opens that original in one step on a tap, washed
      for a moment, rather than by paging "Load earlier".
- [ ] **An older build draws a reply plainly** (2P, Bob on the build before this one). Alice's reply
      reaches Bob as an ordinary message with no quote and nothing broken; Bob's messages show on
      Alice as before. A reply Bob's older build sends has no quote on Alice.
- [ ] **The export names the original** (2P, §6). Export the week as PDF and CSV: under the reply's
      sender line, "In reply to Bob's message of <date and time>: “ok, 3”" in the record's language;
      the CSV's last column, "In reply to", holds the same text and is empty on every other row. A
      reply to a sticker reads "a sticker" and the sticker is not listed as a message; a reply
      whose original is older than the exported period still names it. On the freshly installed
      Alice of the check above, export the period holding the reply to the old message: the PDF
      and the CSV column read "In reply to an earlier message not in this record", never an
      ordinary message. A reply to a multi-line message quotes its lines joined by spaces, cut at
      80 characters with "…". Open the CSV in a spreadsheet: no column shifted.
- **If it fails:** `presentation/chat/MessagesList.kt` (the reversed list, `NewestButton`),
  `BubbleActions.kt` (swipe, long press, menu), `ReplyViews.kt` (quote, reply bar), `ChatScreen.kt`,
  `ChatViewModel.kt` (`replyTarget`, `quotes`), `ChatSearchViewModel.kt` (`jumpTo`), `SendHold.kt`;
  `domain/chat/ReplyQuote.kt`, `NewestButton.kt`; the draft in `SecurePreferences`
  (`chat_reply_draft_<conversationId>`); `domain/export/RecordReplyText.kt`,
  `CommunicationRecordBuilder.kt` (`replyOf`), `data/export/CommunicationRecordSource.kt`;
  on the iPhone `ios/controls/IosNativeControls.kt` (the action sheet) and the shell's back swipe.

---

## After the session

- File every failure against its roadmap id (SEC-2, UX-13, REL-7, CQ-18, M-8, MON-6b, UX-15,
  MON-3, MON-17), or its legal-review id (L-2, L-5, L-12), with the logcat lines.
- Tick the boxes this session closes in `docs/ROADMAP.md`: SEC-2's caveat, UX-13, REL-7, CQ-18,
  MON-6b's mixed-version note, M-8's acceptance note, "M-4 (shipped, unseen)".
- Also correct the matching "never run on a device" lines in CLAUDE.md (items 20 and 24, and the
  cross-time-zone known issue), in the same commit.

### 3.48 Bars across days, type icons, waiting events and Android's "+" · 2P, Android and an iPhone

From the tester notes of 2 December 2026. CI renders the month grid's screenshots; what is checked
here is the real grid, two phones and a real finger.

- [ ] **A trip of several days is one bar** (1P). Create an all-day event from a Thursday to the next
      Tuesday. In Month view it is one bar from Thursday to Sunday, with the title (and its icon)
      once, at its start, and a second bar Monday–Tuesday with the title again; the segments meet
      at the tiles' gap and are square there, rounded only at the trip's own ends. The title runs
      along the bar's days in the row (3 December 2026), passing under the tiles' gaps without the
      word coming apart, and ends in "…" only where the row's days are too short for it. An event
      that ends at midnight is not drawn on the day it ends. Two overlapping trips keep their order
      from day to day. At 200 % font a cell too short for a pill still draws its bar.
- [ ] **Icons** (1P). A school, a doctor's, a sports and a birthday event show 🏫 🩺 ⚽ 🎂 in front
      of the title in Month, Week and Day view; a general one shows none. In the event form tap
      **New type**, name it "Práce", pick 💼 and add it: it is selected, saved with the event, and
      the event shows 💼. The same type appears in the calendar's filter sheet (the funnel beside
      "Month ▾"), whose **New type** opens the same dialog. On the co-parent's phone the event shows its title
      without the icon (the type is this phone's).
- [ ] **Filters sit beside the view's button** (1P, 3 December 2026). The funnel right of
      "Month ▾" opens the filter sheet; hiding a type puts a dot on the funnel (TalkBack: "Some
      events are hidden"), and showing it again takes the dot away. "?" opens the colour legend
      alone. While days are chosen for a swap, neither the view button nor the funnel is shown.
- [ ] **Required presence is not a request** (2P). Alice creates an event on Bob's day: it waits
      for him (his Home shows it under Requests). Alice edits it and turns on "Presence required":
      it leaves Bob's Requests, is drawn on both calendars unhatched, and Home's badge drops. An
      event created with the switch already on never appears under Requests.
- [ ] **A waiting event is hatched on both phones** (2P). Alice creates an event on Bob's day: it
      is drawn hatched in her calendar at once and in his after the sync, in Month, Week and Day
      view, and its preview says "Waiting for Bob" on hers and "Waiting for you" on his. Neither can
      drag or resize it. Bob accepts: the hatch goes on both phones. Bob declines another: it
      leaves both calendars. Home's week tiles, the Today widget and reminders show the waiting
      event nowhere. TalkBack reads "Waiting for an answer" on the cell and the block.
- [ ] **"+" on Android** (1P, Android). In Month view the round "+" sits at the bottom right over
      the last row's last cells, opens the new-event form on the selected day, gives way to the red
      delete button while an event is held, and is gone while days are chosen for a swap; the grid
      card's bar has no "+". **On the iPhone** nothing changed: "+" is in the card's bar and nothing
      floats.

### 3.49 Security hardening of December 2026 · 1P on Android and an iPhone, the pairing check 2P

From the security audit of December 2026 (`docs/SECURITY-AUDIT-2026-12.md`). CI builds both apps
and runs the rules on the emulators; what is checked here is how the hardened apps behave on a
phone.

- [ ] **One task on Android** (1P, Android). The activity now names no task affinity. Open the app
      from the launcher, leave it with Home, open it again: the same screen returns, no second
      CoPlanly in Recents. Open a `coplanly://` pairing link and a push's tap while the app runs:
      each lands in the running app, Back leaves to where it came from, and the splash shows once.
      Scan an invitation's QR code: the scanner returns to the pairing screen, not to a second task.
- [ ] **The iPhone's widget hides its lines while the phone is locked** (1P, iPhone). Add the Today
      widget to the home screen and to the lock screen's Today view (and StandBy, where the phone
      has it). Locked, the lines are redacted (grey bars); unlocked, they read as before.
- [ ] **The app switcher shows a cover** (1P, iPhone). Open a child's medical details, then swipe
      up to the app switcher: CoPlanly's card is a plain background, not the screen. Come back:
      the screen is as it was. An alert or Control Center pulled over the running app hides
      nothing.
- [ ] **A Release iPhone build talks to the real project** (1P, iPhone, a Release build with
      `GoogleService-Info.plist`). Sign in works against production; there is no emulator
      fallback in Release, and a Release build without the file does not build.
- [ ] **Invitations carry no e-mail address** (2P). Alice creates a co-parent invitation and shares
      the code; Bob redeems it as before (typed, scanned, by link). The pairing screen shows no
      list of e-mailed invitations on either phone, and a guest, a family friend's or a
      professional's invitation still redeems.

### 3.50 The family subscription · 2P on Android, a build with `-PCOPLANLY_BILLING=true`, a Play license tester

From the family subscription (`docs/superpowers/specs/2026-12-03-family-subscription-design.md`).
CI runs the server against a fake Play API and the trial on the emulators (`FamilyBillingTest`);
what only a phone and Google Play show is checked here. Needs the console steps in
`functions/README.md` ("Family subscription"), the app installed from the Play internal or closed
track (a sideloaded build cannot buy), and `BILLING_ENABLED=true` on the project under test.

- [ ] **The trial** (2P). Pair two fresh accounts: both phones open everything; Settings → Account →
      Subscription says the free period ends on the date 30 days on. A solo account's screen says
      it is free until a co-parent joins.
- [ ] **The trial's end** (2P). In the Firebase console set the family's `family_billing` document's
      `trialEndsAt` to yesterday (or to two days ahead, for the banner). Within a minute: Home shows
      the banner (two days ahead) or the "not subscribed" line (past); "+" on the calendar, Add
      expense, a swap and an invitation open the paywall instead; reading, the chat, answering a
      request, a child's card and deleting the account still work.
- [ ] **The trial notices** (2P, both phones with pushes on). Set `trialEndsAt` (a Firestore
      **timestamp**, not a number, or the sweep never finds it) to 2.5 days ahead and run
      `sweepTrialNotices` from the Cloud Scheduler page ("Force run"): each phone shows "Free period
      ends in a few days" with the end's weekday, date and time on its own clock and in its own
      language, on the Expenses (money) channel; a tap opens the subscription screen on that family,
      from another family too. Force run again: nothing new. Set `trialEndsAt` to 6 hours ahead and
      force run: "Free period ends within a day" on both. A comped family gets neither. On an iPhone
      the banner reads the same, worded by the extension.
- [ ] **Buy monthly** (2P, Alice a license tester). From the paywall Alice buys monthly; the sheet
      says "Thank you" and closes; Bob's phone opens within a minute without doing anything. Both
      Subscription screens say who pays; only Alice's offers "Manage or cancel", which opens Google
      Play's subscription page.
- [ ] **Both pay** (2P). Bob also buys: both screens show the notice that the family is paid twice;
      Bob cancels his in Google Play and the notice goes.
- [ ] **Switch to yearly, then cancel** (1P). Alice upgrades in Google Play; the screen shows the
      yearly plan after the renewal notification arrives. She cancels: the screen says it ends on
      the period's end, and everything stays open until then.
- [ ] **Restore** (1P). Alice uninstalls and reinstalls, signs in: Subscription → Restore purchases
      brings the family back to paid without a new charge.
- [ ] **A tester's family** (2P). With an address on the comp list (seeded from a file outside the
      repository), the family reads "free access" and never sees the paywall; removing the address
      returns it to the trial or the lock within a minute.
- [ ] **Exports stay free** (1P). With the family locked, Family → Earlier families → export, and the
      departed co-parent's thread, still export.
- **If it fails:** `functions/billing.js`, `functions/play-api.js` and the billing functions in
  `functions/index.js`; on the phone `presentation/billing/` and `app/…/presentation/platform/
  AndroidStoreBilling.kt`.

### 3.51 Sharing a co-parent's calendar · 2P, Android and an iPhone, a debug build (both flags are off in release), Google Calendar connected on Alice's phone

Sharing a co-parent's calendar (`docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`).
CI runs the asking, the answers, the layer's reads and refusals and the unpair between two parents
on the emulators (`TwoParentAvailabilityTest`); the checks of what only phones show follow. Alice
is the owner, Bob the viewer; both phones paired, pushes on. A debug build has
`CALENDAR_SHARING` and `CALENDAR_SHARING_GOOGLE` on (on the iPhone `CoplanlyCalendarSharing` and
`CoplanlyCalendarSharingGoogle`, YES in Debug); for the release check build with
`-PCOPLANLY_CALENDAR_SHARING=true` alone.

- [ ] **Asking and answering on two phones** (2P). Bob: Settings → Sync → Calendars → "Alice's
      calendar" → **Ask for access**; the row reads "Waiting for Alice". Alice gets "Calendar
      request — Bob asks to see your calendar" (schedule channel); a tap opens Home, where the
      Requests block counts it in "N for you", the Home tab's badge rises, and the compact row
      "Calendar request" opens the answer sheet with Everything, Busy times only and No. No pop-up
      and no chat card appear. With Alice's second family on screen, the switcher's dot says a
      calendar request waits in the other family. Alice picks **Busy times only**: Bob is told
      "Alice shares their busy times with you, without event names", and his row reads "Busy times
      only".
- [ ] **Busy times as drawn** (2P). Alice creates a private event tomorrow 14:00–16:00 titled
      "Doctor". Within a sync (pull to refresh on Alice's phone, then on Bob's): Bob's Day view shows
      a neutral dashed block at the day's trailing edge reading "Busy", Week view a narrow strip, and
      the month tile a short dashed mark along its **top** edge (the school-vacation line, if any,
      stays at the bottom); never pink, blue or teal. A tap on the block shows the time and nothing
      opens; it cannot be dragged. Under the month bar: "Alice's calendar · updated … ago". No
      "Doctor" anywhere on Bob's phone.
- [ ] **Google imports show as busy** (2P, the debug build, Google Calendar connected on Alice's
      phone). In Google Calendar Alice adds three events: an ordinary one, one marked "Free" and one
      invitation she declines. After her import and a sync, Bob sees the ordinary one as busy and
      neither of the other two. Built with `-PCOPLANLY_CALENDAR_SHARING_GOOGLE=false` (the release
      default), none of the three shows — nor an imported event Alice has made a shared event of
      her other family — and the answer sheet does not mention Google Calendar.
- [ ] **Widening needs the consent** (2P). Alice: Settings → "My calendar for Bob" → Everything.
      The consent screen comes first ("Share the names of your events?"); cancel writes nothing and
      the mode stays busy. Agree: Bob is not pushed for a widening; after the next sync his Day block
      reads "Doctor". A second widening later does not ask again.
- [ ] **A narrowing seen on the other phone** (2P). With Bob's Day view open on tomorrow, Alice
      switches to **Busy times only** — and, for the sharper case, does it with her phone offline
      after the switch has been sent. Bob's titles go at once (the layer reads as unavailable, then
      "Busy" after Alice's next publish), never "Doctor" for a moment after the switch reached the
      server. Alice closes access: Bob's blocks, mark and line go, his row reads "Closed by Alice",
      and "Ask again" stays disabled with the date a week on. No push either way.
- [ ] **Another family's events stay busy and untitled** (3A, or 2P with Alice in two families).
      An event of Alice's other family that she created, and one marked important there, show on
      Bob's phone as "Busy" even in Everything mode; an event that family's other parent created
      (not important) and a school-hours import do not show at all.
- [ ] **The co-parent's avatar in both headers** (2P). While access is granted Alice's avatar sits
      first in Bob's header on Home and on the Calendar, with a small clock badge, and the row does
      not move between the two tabs. On the Calendar a tap toggles the layer (ringed while on); on
      Home a tap does nothing. A long press asks "Remove Alice from the top bar?" (the system alert
      on the iPhone); confirming removes it from both headers and turns the layer off; Settings'
      "Show in the top bar" brings it back. A long press on a child's avatar does nothing new.
- [ ] **TalkBack and VoiceOver** (1P, Bob's phone, Android with TalkBack and the iPhone with
      VoiceOver). A Day block reads "Alice: busy 14:00–16:00" (with the title in Everything mode);
      the month cell's description adds that Alice is busy; the header avatar reads "Alice's
      calendar, on" (or off) on the Calendar, and offers the removal as an action on both tabs.
- [ ] **The important-event warning** (2P). Bob creates an event tomorrow 15:00–15:30 and turns on
      the important switch: the form says "Alice is busy 14:00–16:00" (with the title in
      Everything mode); Save stays enabled and saves. An event past the 60-day window says Alice's
      calendar is not shared after its last day; one that overlaps nothing says nothing.
- [ ] **Unpair and deletion end it** (2P, destructive — last). Alice unpairs: Bob's layer, avatar
      and Settings rows go at once and do not come back after a sync; in the Firestore console no
      `calendar_shares` or `availability` document names the ended family. (Account deletion is
      §7.)
- **If it fails:** `firestore.rules` (`calendar_shares`, `availability`), `functions/index.js`
  (unpair, `deleteAccountDataImpl`); on the phones `data/availability/` (`AvailabilityPublisher`,
  `CalendarShareStore`, `AvailabilitySource`), `domain/availability/`, `presentation/availability/`,
  `presentation/common/CoParentCalendar.kt` and `FamilyAvatars.kt`, `presentation/calendar/
  CoParentBusy*.kt` and `presentation/event/CoParentConflict.kt`.

### 3.52 Accepting the terms, the consent to start at once and the withdrawal · 1P on Android, a build with `-PCOPLANLY_BILLING=true`, a Play license tester

From the legal review of December 2026 (terms §1, §3a and §12). The server's half runs in CI
against a fake Play API (`functions/test/billing-play.test.js`); what only a phone, Google Play and
a real refund show is checked here.

- [ ] **The terms are asked once** (1P). With the terms hosted (`COPLANLY_TERMS_URL`), sign in with
      an account whose profile has no `termsAccepted`: one dialog, "Terms of service", that Back and
      a tap outside do not close; "Read the terms" opens the hosted page and the dialog is still
      there on return; "I accept" closes it, and `users/{uid}.termsAccepted` holds `{version: 1,
      acceptedAt}`. Reopening the app asks nothing. Offline, "I accept" says it could not be saved.
      On an iPhone with the terms hosted, the same as the system's alert, over every tab.
- [ ] **No plan without the tick** (1P). On the paywall and on Settings → Account → Subscription
      both plan buttons stay disabled until the "start at once" box is ticked; after a purchase the
      purchase's `billing_purchases` document holds `immediateStartConsentAt` and `startedAt`.
- [ ] **Withdraw within 14 days** (1P, the license tester). Settings → Account → Subscription →
      Withdraw from the subscription → confirm: the screen says it was withdrawn, the family returns
      to its trial or lock within a minute, Google Play shows the subscription ended and a refund
      of the unused part, and the document holds `withdrawnAt`. A second tap says there is nothing
      to withdraw from.
- [ ] **After 14 days** (1P). With a purchase older than 14 days (a license tester's monthly test
      subscription renews every five minutes, so set the document's `startedAt` back 15 days in the
      console): the button answers that the 14 days have passed, and nothing is revoked.
- **If it fails:** `withdrawPlaySubscription` and `recordPurchase` in `functions/index.js`,
  `functions/play-api.js`; on the phone `presentation/billing/` and `presentation/legal/`.
