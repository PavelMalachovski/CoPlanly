# CoPlanly — roadmap and backlog

One document. It replaces `docs/BACKLOG.md` (everything known to be missing, broken or worth
improving) and `docs/CoPlanly/MVP_phases.md` (the original three-phase feature plan), which were
merged here on 2026-08-25 and deleted. Audits written before that date cite them by their old
names; the content is all below.

It answers three questions, in this order:

1. **Where can each remaining piece of work actually be done** — a Claude session in the cloud, or
   your own computer and phone? §1.
2. **What did the three MVP phases ask for, and what is actually built?** §2.
3. **What is left, item by item, and why** — §3 through §9, with the dependency order in §10.

Last updated: 2026-08-25, after PR #76 (multi-family, M-1 … M-4). The reasoning behind most items
lives in `docs/AUDIT-2026-08.md` under the § numbers cited; `docs/DESIGN-multi-family.md` is the
plan of record for the `M-*` items.

> **Companion document:** `docs/LAUNCH-PLAYBOOK.md` takes the release blockers (§3), MVP 3 (§2) and
> monetisation (§7) and turns them into an order — the Google Play publication runbook, the store
> listing and professional-channel drafts, the free/paid line, and a 90-day sequence. This document
> stays the plan of record for *what* is open; that one is *in what order, by whom, and in whose
> words*.

## How to read this

**Every item has a stable id** (`REL-3`, `SEC-2`, `CQ-7`, `UX-11`, `MON-5`, `FAM-4`, `M-6`). Use it
in commit messages and PR titles, so an item can be traced from the plan to the diff without
matching prose. Ids are never reused: an item that turns out to be done keeps its number and gains
**DONE**, so a reader who finds it cited somewhere else can still find out what it was.

| Priority | Means |
| --- | --- |
| **P0** | Ships broken, loses data, or blocks the release outright. Do before anything else. |
| **P1** | A user hits it in normal use and cannot work around it. |
| **P2** | Real, but survivable and not on the launch path. |
| **P3** | Hygiene. Do it while touching the area anyway. |

Sizes are **S** (a day or less), **M** (a few days), **L** (a week or more).

Every open item also carries a **Where** line:

| Mark | Means |
| --- | --- |
| ☁️ **Cloud** | A Claude session does it end to end — Kotlin, rules, Cloud Functions, docs, tests. CI is the Android compiler and the unit-test runner. |
| ⚙️ **Cloud + a CI job that does not exist yet** | The work itself is code, but proving it needs a Gradle task or an emulator no workflow runs today. Add the job once, and it becomes ordinary cloud work. |
| 👁 **Cloud writes it, a device answers it** | It can be written and compiled here; whether it is *right* is only visible on a phone, in a console, or against a real Firebase project. |
| 💻 **Yours only** | A keystore, a console, a deploy, a second phone, a lawyer, a phone call. No session can do it. |

**Why the line exists.** The Claude sessions that do most of this work run in a container with **no
Android SDK**: Gradle cannot be invoked here at all, so nothing Android is compiled, run or seen
locally. What *is* verifiable in the session is the Firestore rules suite against the emulator
(`firestore-tests/`, needs a JDK 21+) and the Cloud Functions suite (`functions/`, mocha + eslint).
Everything Kotlin is proved by **CI** — `assembleDebug`, `testDebugUnitTest`, `lint`, `detekt`
(a gate again since **CQ-12**), `assembleRelease` so R8 runs, and — since September 2026 — the
`instrumented` job, an API 30 emulator running `connectedDebugAndroidTest` with Firebase replaced
in the graph and Room left real (this sentence used to say no emulator job existed). Besides the
migration tests it now runs a first set of device checks (September 2026): the date pickers in four
time zones, the per-app language switch, the export's files and share intent, a signed-in walk of
the main screens with a basic accessibility sweep — `docs/DEVICE-CHECKLIST.md` marks what they cover
**[CI]**. And no session holds
Firebase or Play credentials: every `firebase deploy`, every console change and every callable
invocation is yours.

---

## 1. Where the remaining work can be done

> **Device session:** every 👁 and 💻 item below that a phone can answer — SEC-2's conversion of an
> existing database, UX-13, REL-7, CQ-18, M-8, MON-6b, UX-15, the date-picker fix, the language
> split — is scripted as one ordered pass in `docs/DEVICE-CHECKLIST.md`, with the ops that must run
> first (REL-1, REL-3) and a one-phone fallback where one exists.

### ☁️ Cloud — a session can take these now

| Id | What | Pri | Size |
| --- | --- | --- | --- |
| **M-5** | Multi-family cleanup: delete `partnerId`, `User.role`, `Event.sharedWith`, `isPartnerOf` — **after** the ops steps in REL-3 | P2 | M |
| **CQ-17** | WorkManager moved; the Calendar client pair was tried in PR #101 and reverted (it splits Firestore's gRPC family under R8). Pinning gRPC to what the Firebase BoM resolves needs Google Maven (`dl.google.com`), which cloud sessions cannot reach — so the next attempt is a machine with an SDK (`./gradlew :app:dependencies`), then a device | P3 | S |
| **CQ-21** | Notification audit leftovers (§5): a push token per device, private events' reminders after sign-in, the sign-out race, an FCM time-to-live, `guest_accepted`'s wording, `onDeletedMessages` | P2 | M |
| **MON-2** | Market facts checked (23 and 24 Sep 2026): **app2us has an Android build**, ~309 registered mediators (half in Prague), ~12.5k divorces a year with children, 27.4% alternating care; left: the family-mediator subset, ARPU, closed Facebook groups, app2us price on a phone | P0 | S |
| **MON-3** | The export ships, ungated; left: a PDF read on a device, and the paywall with MON-11 | P2 | S |
| **MON-4** | **Built**, `Event.updatedAt`'s compared instant included (schema 39, `39.json` committed); left: the deploy in 💻 | P1 | — |
| **MON-5** | The plan ships; swapping in the Ministry's own wording needs the form itself | P1 | S |
| **MON-6b** | Contact windows ship (schema 36), on the grid and in the Today widget (on a today card until the November 2026 redesign removed it); left: verifying the mixed-version path on two phones | P2 | S |
| **MON-8** | Bakaláři import **built**; EduPage **built behind a release flag**, waits for one real run (`DEVICE-CHECKLIST.md` §3.36) | P2 | L |
| **MON-11** | Payments — **built, off** (December 2026): the family subscription on Android, 149 CZK / 1,490 CZK, 14-day trial from pairing, one subscription per payer covering all their families (`docs/superpowers/specs/2026-12-03-family-subscription-design.md`); both parents are pushed three days before the trial ends and on its last day (`2026-12-04-trial-ending-notifications-design.md`). Left: the Play Console product and RTDN, the comp list, then `BILLING_ENABLED` and `-PCOPLANLY_BILLING=true` with the first public release; the iPhone's purchases later | P2 | L |
| **MON-12** | **Server half built** (September 2026): the `aiAssist` callable — reply suggestion and month summary, Claude on Vertex AI in an EU region, consent-gated, quota'd, off until configured; left: the Android client behind its flag, the owner's Vertex set-up and retention check, counsel on ROPA P15 | P3 | M |
| **MON-13** | The tables, Germany's Länder, Slovakia's kraje and sourced school vacations (Slovakia nationwide and per kraj, Austria nationwide, Germany per Land) are done — left: Austria's per-Land breaks (not final in the source), Slovakia's half-year day (not in the dataset), and whether Austria's patron-saint days are drawn at all | P2 | M |
| **UX-20** | Stickers between parents ("you are a great dad / mom"): **built** (October 2026) from the owner's answers of 23 October — a role asked once on Home (dad, mom or a neutral parent; `users/{uid}.parentRole`), seven fixed phrases between the parents with a `sticker_received` push, the app's on-time sticker once a week and a regularity sticker after four weeks in a row, a Home card and Settings → Family → My stickers; receiver and sender only, gone at unpair. Left: the device check `docs/DEVICE-CHECKLIST.md` §3.28, and the rules deploy. See `docs/DESIGN-stickers-and-subscription.md` §1 | P3 | M |
| **FAM-4** | **Built** (schema 42, PR #101: per-child overrides in the one custody document, rules and rules tests, grid band behind the one-child filter, Home hero, custody-setup section; feed stays family); left: the rules deploy and a look on one and two phones — see DEVICE-CHECKLIST §3.13 | P2 | — |
| **MON-14** | **Built** (schema 38, `38.json` committed; rules, feed port, custody screen); left: the rules deploy and a look at the grid — see the 👁 table | P1 | — |
| **MON-15 (FTS)** | **Measured and not adopted** (PR #101): token-prefix matching and `unicode61`'s narrower fold would drop messages the search accepts; chat search stays on `LIKE` plus the Kotlin fold. No action | P3 | — |
| **MON-16** | **Built** (callables, closed rules, record ID on every export, `web/verify/`); functions and hosting deployed and `publishedExportVerifyUrl` set (October 2026); left: the rules deploy | P1 | — |
| **MON-17** | **Built** (functions, rules, Settings screen); left: the deploy and a subscription from a real iPhone — see the 👁 table | P1 | — |
| **MON-18** | **Built** (fourth callable, two-consent rules, screens); left: the functions and rules deploys and a three-account run — see the 👁 table | P1 | — |
| **MON-20** | **Built** (read-only card in custody settings, pure calculator); left: a look on a phone | P2 | — |
| **MON-21** | **Built** (a proposal from an agreed plan answer, citing it; rules and rules tests); left: the rules deploy and a look on two phones — see the 👁 table | P2 | — |
| **MON-22** | **Built** (schema 41, PR #101): a local-only journal and an opt-in export section; left: the device check (DEVICE-CHECKLIST §6) | P2 | — |
| **MON-24** | The iPhone app: one Kotlin codebase (Compose Multiplatform), iOS-adapted on the iPhone, full parity. **Phases 1 and 2 built** (the domain in `:shared`; the data layer in `:shared-data`, the UI in `:shared-ui` and a thin Android shell; wire and stored bytes unchanged; on one branch, merged after the Android release). **Phase 3's part A built and CI-proven** (the Xcode project, the native shell, sign-in by e-mail and Google, the foreground sync, the write gate), awaiting the owner's check on their Mac. **Phase 3's part B built** (every destination under a system bar, forms as sheets, inner back steps, `coplanly://` links, account deletion on the iPhone, the iPhone tour), its branch-wide CI run and the owner's check pending. **Phase 3's part C built** (the system's controls behind `LocalNativeControls`, Calendar and Home led by the redesign's header, photos, files, the camera, sharing, payment codes, receipt reading and the export on the iPhone), its branch-wide CI run and the owner's check pending. **Phase 3's part D built** (the theme: SF Pro with the Onest wordmark, SF Symbols through `AppIcon`, the app's theme choice and tint in the window, Increase Contrast as the medium scheme), its branch-wide CI run and the owner's check pending. **Phase 4's part A built** (accounts: Sign in with Apple on both platforms behind a flag, Sign-in methods in Settings, Apple's tokens revoked on the server, Google Calendar on the iPhone), its branch-wide CI run, the owner's console steps and the device check pending. **Phase 4's part B built** (MON-25: request clocks' deadline notice and end on the server), not deployed. **Phase 4's part C built** (pushes on the iPhone worded by one shared `:push-wording` module and a Notification Service Extension, the request reminders sent by the server for both platforms, event and child support reminders as the iPhone's local notifications), not deployed, its branch-wide CI run, the owner's console steps and the device check pending; **Phase 4's part D built** (background refresh with a once-a-day school import on the iPhone, and the Today widget on WidgetKit over a snapshot of the shared model and wording), its branch-wide CI run, the owner's App Group step and the device check (§3.44) pending; **Phase 4's part E1 built** (the iPhone's platform halves: Quick Look, the dialler and mail drafts, the clipboard with the system paste control, the QR scanner, the invitation's QR, on-device dictation and PAY by square through a port of xz-java's LZMA1 encoder), its branch-wide CI run and the device check (§3.45) pending; the rest of part E remains. Design: `docs/superpowers/specs/2026-10-27-iphone-app-design.md` | P1 | L |
| **MON-25** | Request clocks' on-time steps (deadline notice, end, and since iPhone phase 4 part C the answering parent's reminders) move to a scheduled Cloud Function, for both platforms; needed by MON-24 before an iPhone build reaches a user. **Built** (November 2026, iPhone phase 4 parts B and C), not deployed: rules, then functions, then `backfillRequestClockSchedule`, then the clients | P1 | L |
| **REL-4 (drafting)** | Done as far as the code can answer: every placeholder left is a fact only the owner has, listed at the top of each document. The deletion page and the privacy link in the app are written | P0 | S |
| **L-4 (photos)** | **Built** (family-keyed Storage paths, no download URLs, pre-pairing photos moved by the server, legacy purge callable; rules, functions, unit and e2e tests); left: `firebase deploy --only storage`, the functions deploy, `purgeLegacyPhotoPaths` once, and DEVICE-CHECKLIST §3.10 on two phones | P0 | S |

### ⚙️ Cloud, but a CI job has to be built first

*Empty.* **CQ-1**, the only item that stood here, has its job (September 2026): the
`instrumented` job runs every migration test that has schemas, plus SEC-2's
`EncryptedDatabaseTest`, on API 26 (minSdk), 30 and 35 with 16 KB pages.

### 👁 Cloud writes it, only a device or a console can say whether it is right

| Id | What | What has to be seen |
| --- | --- | --- |
| **SEC-1 §1 (superseded by L-4)** | Storage rules keyed on Firestore state were the plan; L-4 (PR #117) made the path the gate instead — every photo prefix is family-keyed and checked by `isOneOfPair`, which the Storage emulator runs (`storage-record-photos.test.js`), so no cross-service rule and no staging bucket are needed | Only the deploy: `firebase deploy --only storage`, then `purgeLegacyPhotoPaths` once, and a photo attached on a device (DEVICE-CHECKLIST). The cost is written down: a path does not narrow at unpair. |
| **SEC-5 (built, unseen)** | `EncryptedPreferences` seals its own file with the Keystore key; the alpha `security-crypto` only reads the old store once | `EncryptedPreferencesMigrationTest` copies an old store on the emulators; only a phone upgraded over a previous build shows Calendar still connected (DEVICE-CHECKLIST, "SEC-5 upgrade"). |
| **UX-13** | Light theme is no longer unverifiable: CI's `screenshots` job renders the main screens' pieces in light and dark on every Android PR (night window background and previews done before it) | Whether a dark cold start still flashes: only a device shows the window before Compose's first frame. |
| **FAM-5 (built, unseen)** | Day and Week chips carry the initial of the member an event is about, on a neutral disc, at two members | Whether the disc reads at chip height in a ~50 dp week column, and TalkBack naming the members (DEVICE-CHECKLIST §3.24). |
| **MON-16 (shipped, unseen)** | A registered export: the record ID on the PDF's face and footer, the offline "not registered" dialog, and `web/verify/` answering for a real file | Export once online and once in flight mode; open the PDF (every page's footer names the record, or says "not registered"); upload the online one to the hosted `web/verify/` and see a match, then re-save it from a PDF viewer and see it fail. Only a device renders the footer, and only a deploy answers the page. |
| **MON-3 (shipped, unseen)** | The PDF export and the share sheet | `PdfDocument` drawing, Cyrillic and Czech glyphs in the default typeface, page breaks, and whether the share sheet hands the file to a mail app — the layout is unit-tested, the drawing is not. |
| **M-4 (shipped, unseen)** | The colour palette, the family switcher, the second-co-parent invite | Kotlin compiled in CI; nobody has looked at it. |
| **MON-15 (shipped, unseen)** | Search in the chat thread: header action, results with the match marked, a tap scrolls to the message | Kotlin compiled in CI and the matching is unit-tested; nobody has typed "cas" on a phone holding "čas", tapped a result three hundred messages back and watched the thread land on it, or timed a search over a years-long thread. |
| **MON-19 (shipped, unseen)** | Settings → App → "Pause before sending": a five-second hold with Undo, and the lexical hint over the composer | Unit tests pin the hold and the three rules; only a phone shows whether the countdown line and the hint sit well above the keyboard, and whether the word lists read as mild in each language to a native speaker. |
| **M-8 (chat, shipped, unseen)** | Chat, its badge and `ChatMirror` follow the selected family | Unit tests pin the re-key; only an account with two co-parents on real phones shows a switch landing the Chat tab on the other thread, the badge moving with it, and messages from the family *left* arriving again after switching back. |
| **M-8 (dot, shipped, unseen)** | The switcher chip and dialog show a dot when a family not on screen has chat news, a change request or a schedule proposal / day swap waiting on this parent; the dialog row names which | Three accounts (a parent and two co-parents) on at least two phones: the co-parent of the family *not* on screen sends a message, then files a change request, then proposes a schedule — each raises the dot on the chip and on that row within seconds, the row's line names it, and TalkBack reads the kind; answering it (or opening the thread) clears that kind; news in the family on screen never raises it; a one-family account shows exactly what it did. Also: the first change-request dot must not fail with a missing-index error in logcat (`OtherFamiliesSignals`) — the query is equality-only and should need none. |
| **MON-17 (built, unseen)** | The iCalendar feed: `calendarFeed` + three callables, the Settings → Sync row | The RFC 5545 text and the custody port are pinned by `functions/test/calendar-feed.test.js`; only Apple Calendar shows whether it *subscribes* (`webcal://` from the share sheet), draws the all-day custody bars and the contact windows at the right local times, refreshes within the hour, and stops updating after a revoke. Checklist in MON-17. |
| **MON-14 (built, unseen)** | Seasonal layers over the base pattern, "Fill from school holidays", layer changes through the proposal flow | `DEVICE-CHECKLIST.md` §3.11: the grid on a layer's dates (no new colour), the proposal reaching the co-parent with "the seasonal schedules change too", and the mixed-version path. Needs `firebase deploy --only firestore:rules` for the `seasonalLayersKeptOrDropped` guard (without it the live rules refuse every proposal and swap write that carries the new key). |
| **MON-20 (built, unseen)** | The holiday-fairness card | §3.11: nights add up to the year, names and colours are the parents' own, the year switch. |
| **MON-21 (built, unseen)** | "Propose as the schedule" under an agreed custody or holiday answer, the quoted answer in the editor, and "From the parenting plan" / "changed since" on the co-parent's proposal card | `DEVICE-CHECKLIST.md` §3.12, two paired phones. The logic is unit-tested (`PlanScheduleLinkTest`, the ViewModel tests) and the rules offline (`custody-models.test.js`); only phones show the row, the quote, the auto-opened layer editor and the live "changed since". **Needs `firebase deploy --only firestore:rules` first** — until then the live rules' `hasOnly` lists refuse a proposal carrying `proposalPlanCitation`, and the repository falls back to a local save. |
| **MON-23 (shipped, unseen)** | The document vault (Settings → Family → Documents) and chat attachments (the paperclip beside the composer) | Rules proved offline (`family-documents.test.js`, `storage-shared-files.test.js`), deletion and sweep in mocha, and since PR #103 the client and the rules together on the Storage emulator (`TwoParentAttachmentsTest`: upload-before-message, the co-parent's verified download, a stranger refused, no delete for the co-parent, a tombstone for the uploader) — the screens seen by nobody. Two paired phones: A files a PDF and a camera photo, B sees both and opens them, B cannot delete A's; A sends an image and a PDF in chat, B sees the thumbnail and the chip and opens both; with A in flight mode the bubble says "Not uploaded yet" and never ticks, and delivers when the network returns. Offline, the vault shows the last server-confirmed list under "Can't reach the server — showing the list this phone saw last" (schema 43 cache), and the line goes once the server answers. `docs/DEVICE-CHECKLIST.md` §5.5. **Needs `firebase deploy --only storage` first** — until then every upload is refused. |
| **MON-18 (shipped, unseen)** | Professional access: invite, the co-parent's consent, the professional's read-only calendar and plan, revoke | The rules and the callable are proved offline (emulator suite, mocha); the Kotlin is compiled by CI and seen by nobody. Three accounts (A, B, a professional P): A invites, P redeems, P sees "waiting"; B consents from Settings → Family → Professionals; P reads the calendar and plan and nothing else; either parent revokes and P's views empty at once. `docs/DEVICE-CHECKLIST.md` §5.4. Needs the functions **and** rules deploy first. |
| **MON-26 (built, off)** | A parent's calendar shown to the co-parent by consent: asking and answering (Settings → Sync → Calendars, Home's Requests), busy times or titles behind a recorded consent, the busy column, month mark and freshness line, the co-parent's avatar in both headers, the important-event warning; behind `CALENDAR_SHARING` and `CALENDAR_SHARING_GOOGLE`, both off in release | `docs/DEVICE-CHECKLIST.md` §3.51 on two phones (Google imports as busy, a narrowing seen on the other phone, TalkBack and VoiceOver on a block); then the owner turns the flags on |

### 💻 Yours only — no session can do these

| Id | What | Note |
| --- | --- | --- |
| **REL-3 ops** | `firebase deploy --only functions` → invoke `backfillFamilyDocuments` → invoke `backfillRecordFamilyIds` → `firebase deploy --only firestore:rules` | **The order matters.** PR #76's isolation is inert until this runs, and running the rules deploy before the record backfill leaves each co-parent's expenses looking empty on the other phone. The functions deploy also ships the `onFamilyCreated` re-stamp trigger and the `sweepLapsedCalendarFriends` schedule. `functions/README.md` has the runbook. |
| **MON-4 deploy** | `firebase deploy --only firestore:rules` (the `event_versions` block) and `firebase deploy --only functions` (account deletion reaches revisions); (the schema exports `37.json`–`42.json` are all committed now) | Until the rules are deployed every revision upload is refused and stays queued on the phone — nothing is lost, but nothing is recorded server-side either. Fold the rules deploy into REL-3's order: after the record backfill, like every rules deploy. |
| **MON-16 deploy** | `firebase deploy --only functions` (`reserveExportRecordId`, `registerExportReceipt`, `verifyExport`, and account deletion scrubbing receipts), `firebase deploy --only firestore:rules` (the closed `export_receipts` block), `firebase deploy --only hosting` (`web/verify/`); then set `publishedExportVerifyUrl` in `app/build.gradle.kts` | Until the functions are deployed every export says "not registered" — honestly, and nothing is lost. Until the page is hosted and the URL set, a registered file prints its record ID without an address. `verifyExport` must be publicly invokable (a callable is by default); check `allUsers` has the Cloud Functions Invoker role after the first deploy. Rules order as for MON-4: after REL-3's record backfill. |
| **MON-21 deploy** | `firebase deploy --only firestore:rules` (`planCitationValid`, `planCitationKeptOrDropped`, the key in both `hasOnly` lists) | Without it a cited proposal is refused outright and saved locally instead — the one failure in this item that changes what a parent sees. Rules order as for MON-4: after REL-3's record backfill. |
| **REL-3 storage** | `firebase deploy --only storage` | One command that fixes a live bug: every pet and medical photo upload is refused today because the bucket still runs the July rules. **MON-23 needs the same deploy**: the vault and chat attachments live under `family_documents/` and `chat_attachments/`, which the live bucket refuses outright until it runs. |
| **MON-23 deploy** | `firebase deploy --only storage`, `firebase deploy --only firestore:rules,firestore:indexes` (the `family_documents` block and its index, the `messages` attachment cap), `firebase deploy --only functions` (the vault in account deletion and the tombstone sweep, chat files erased with the chat) | Rules order as for MON-4: after REL-3's record backfill. Without the storage deploy nothing can be uploaded; without the rules the vault list and every filing are refused; without the functions an erased account leaves its vault files and chat files in the bucket. |
| **Cross-family leak** (October 2026) | `firebase deploy --only functions` → `firebase deploy --only firestore:rules` (the `child_info`/`pets` family bound) | Until the rules are deployed an older build in a two-family account can still write the leak. **The repair (`repairChildAndPetAudiences`) is not run** — owner decision, 20 October 2026, recorded in DPIA R20: what the leak already wrote stays until its own parent saves the record again. `functions/README.md` keeps the runbook in case that decision changes. See §11, October 2026. |
| **Phase 3a deploy** (October 2026, request deadlines) | `firebase deploy --only firestore:rules,firestore:indexes --project coparently-a39c9` (the `request_deadlines` block and its two indexes, the `request_last_chance` push type, the `answerBy` push field), then `firebase deploy --only functions --project coparently-a39c9` (`notifyOfChatMessage` skips the "Last chance" and "No answer" cards; account deletion removes `request_deadlines`) | Until the rules are deployed every clock write is refused and each request goes out as a plain request without a deadline — nothing breaks. Until the functions are deployed, the two new chat cards are pushed like any message (spec §7), and an erased account leaves its clocks behind. Rules order as for MON-4: after REL-3's record backfill. |
| **Google verification** (October 2026) | Consent screen → Data access: replace `.../auth/calendar` by `.../auth/calendar.events.owned.readonly`; verify the host in Search Console (the meta tag goes into `web/index.html`), set the home page `/` and the privacy and terms links, `firebase deploy --only hosting`; decide whether to verify on `coparently-a39c9.web.app` or a domain of your own | The app has asked for the narrower scope alone since this change (`GoogleCalendarAccess`, CLAUDE.md Legal item 10), and the reviewer compares it against the consent screen. While the screen is in *Testing*, Google expires refresh tokens after 7 days. Steps: `web/README.md`, `AUDIT-2026-09-play-final.md` A-7. |
| **REL-1** | Firebase console, Google Cloud console, a fresh `google-services.json`, the debug and release SHA-1 | A local build fails until this is done — deliberately, since `applicationId` changed to `app.coplanly`. |
| **REL-2** | Generate the release keystore and back it up in two places | The single most irreversible item in this document. |
| **REL-4 (legal)** | Fill the "Owner must fill" tables (identity, contact, Firestore region, dates, liability, law); a lawyer reads the drafts; the three pages get hosted; the URL goes into `publishedPrivacyPolicyUrl` | This app processes a child's health data. No template survives that unread. |
| **REL-6** | Play Console: Data Safety, listing, screenshots, content rating, a closed track with **real co-parent pairs** | This product cannot be tested by one person. |
| **REL-7** | Install a release build and confirm a child's medical profile reaches the co-parent non-empty | The one test CI cannot run: a green `assembleRelease` proves R8 ran, not that Gson still finds its field names. |
| **CQ-16** | Digital Asset Links | The pairing link's App Link is declared on the Firebase Hosting domain (October 2026); left is `web/.well-known/assetlinks.json` with the release key's fingerprint (REL-1), and Credential Manager's half, which wants the same file. |
| **CQ-18** | Cross-time-zone chat on two phones — **what is drawn only** | The logic now runs end to end in CI (`e2e` job, `TwoParentChatTest`: UTC+14 and UTC−11, unread → DELIVERED → READ). Left for the phones: the badge and ticks as rendered, the displayed times, and the push. |
| **MON-1** | ~~Price, unit and free tier~~ **Decided 2026-09-30** — see MON-1 | Left: the Play merchant account and the tax set-up before MON-11 ships. |
| **MON-9** | Distribution: mediators, Cochem courts, OSPOD, NGOs | Phone calls and meetings. A session can draft the material; it cannot make the call. |
| **MON-8 (input)** | A Bakaláři login to run `DEVICE-CHECKLIST.md` §3.18; an EduPage parent login to run §3.36 and record the real answers | Bakaláři was built from published samples; EduPage has none anywhere. |

### If you want a shortlist of what to hand a session next

In this order, and each is genuinely finishable in the cloud:

1. ~~**MON-21**~~ — **built** (September 2026): an agreed custody or holiday answer opens the
   editor and the proposal cites it; left is the rules deploy and a two-phone look (§3.12).
2. ~~**MON-4's last item**~~ — **done** (September 2026): event edits compare by instant (schema 39).
3. ~~**MON-3's next slice**~~ — **done** (September 2026): the parenting plan is in the record, an
   optional section on by default; see MON-3.
*(Everything that headed this list — **MON-4** and **MON-3**'s first version, **M-6**, **CQ-19**, **CQ-12**, **CQ-1**'s bleeding half,
**CQ-5**, **CQ-6 + CQ-8**, **SEC-2**, the three honesty gaps **CQ-20**, **UX-17**, **UX-18**, and
**UX-15**, which un-hid the colour picker, the **MON-13** holiday tables, and **CQ-13**'s ViewModel
tests — is done. **SEC-2**
carries one caveat that is not a cloud task: see its entry.)*

---

## 2. The three MVP phases, re-baselined against the code

This is the original `MVP_phases.md` matrix with two columns added: what is actually built, and
the item id that now carries whatever is left. Checked against the tree on 2026-08-25, not
remembered. **This closes MON-10** — the roadmap said "MVP 2 is next" for months after MVP 2 had
shipped, and a plan that describes work already done is worse than no plan.

### MVP 1 — Foundation and core calendar · **complete**

| Feature | Original detail | Diff | Pri | Status |
| --- | --- | --- | --- | --- |
| Setup custody model at start | Clear. Also %-wise | M | High | **Done.** `CustodyModel` with four presets (`EVERY_OTHER_WEEKEND` added by MON-6), and the %-wise half is the agreed split ratio in `family_settings/{pairId}` |
| Month first, week next, day third | No 3-day view | S | High | **Done.** `MONTH, WEEK, DAY`; there is no 3-day view and there should not be |
| Switch between "You" and "Him" view | In Day view, besides Week/Month | — | High | **Done.** `ParentFilter` in the calendar filter sheet |
| Have mom and dad selected at once | Show mutual views at the same time | M | High | **Done.** `ParentFilter.BOTH` is the default |
| Event type — default + add your own | Predefined and manual filters | L | High | **Done.** Five defaults plus user-defined types created in the filter sheet |
| Reoccurrence | Clear | S | High | **Done.** `RecurrenceExpander`; CQ-4 removed the two-year cliff |
| Confirm pickup | Other side sees it is picked up | S | High | **Done.** `pickupConfirmedBy` / `pickupConfirmedAt` |
| Notifications | 30 min or 1 h before pickup | M | High | **Done.** `ReminderScheduler` + WorkManager; the permission is asked contextually, never on cold start |
| Holidays and vacations by country | Clear | S | High | **Done for holidays, partly for vacations.** The country is asked for and stored (MON-13), and Czechia, Slovakia, Germany (with a Land setting for its state holidays), Austria and Russia each have a computed table verified against the Python `holidays` library; Ukraine's holidays are suspended under martial law and the picker says so. School vacations: Czechia (computed), Slovakia and Austria (nationwide periods) and each German Land, from the OpenHolidays dataset for 2025/26 onward; regional parts (Slovak spring, Austrian semester/summer) are left out |
| Add events only you can see | Related to switching views | S | High | **Done.** `isPrivate`, filtered out of every sync path |
| Sat/Sun a different colour | Clear | S | High | **Done.** `DayCellFills` draws the weekend as a base layer under custody, never instead of it |

### MVP 2 — Communication, receipts and dashboards · **complete**

| Feature | Original detail | Diff | Pri | Status |
| --- | --- | --- | --- | --- |
| Receipts | Extra section | L | High | **Done.** On-device OCR (ML Kit → `ReceiptParser`); no receipt text or photo leaves the device |
| Change requests | Shown as notification and in the dashboard | M | High | **Done**, and the honesty gap that outlived it is closed too — a request that has not left the phone says Queued (**CQ-20**) |
| Weekly summary | Dashboard of next week's mutual activities | M | High | **Removed** (commit `340af30`). Home's seven-day card is what survives of it; whether that satisfies this row or the row reopens is an owner call |
| First screen updates | Last 5 changes both parents can see | L | Medium | **Done.** The recent-changes feed on Home |
| Structured chat → change request | Button, new date, notification | M | Medium | **Done** |
| Attach image to the event | Clear | L | Medium | **Done.** `Event.imageUrl` into `event_images/` — which is one of the two Storage prefixes the **live** bucket still covers; `pet_photos/` and `medical_photos/` are refused until REL-3's storage deploy runs |

### MVP 3 — Automation and integrations · **not started, and repriced**

Every line here was **Low** priority. Two of them are the strongest items in the whole plan, and
one of them should probably not be built at all.

| Feature | Original detail | Diff | Pri | Now |
| --- | --- | --- | --- | --- |
| Import (Bakaláři / EduPage) | From a PDF export, broken into events | XL | Low | **MON-8, P2 · L.** Mispriced at Low: every Czech parent's school schedule lives in one of those two systems, it solves cold-start, and no US competitor will build it. Document understanding makes XL smaller than when the line was written |
| Payments | Clear | XL | Low | **MON-11, P2 · L.** Gated on MON-1's pricing decision — and **Onward closed on 8 October 2024** built entirely on expense splitting and payments. Expense reimbursement does not carry a product on its own |
| Exports to PDF/CSV | Summary / punctuality. CSV preferred | M | Low | **MON-3, shipped (ungated).** Backwards at Low: this is the **first paid feature**. Willingness to pay concentrates on documentation you can hand to a lawyer. Built after **MON-4** was decided; the paywall waits on MON-1 and MON-11 |
| Intelligent suggestions | Based on past schedules | M-L | Low | **MON-12, P3 · M.** Only behind SEC-1's proxy — the AI subsystem was deleted with its key (MON-7), and it comes back as *one* feature, never eight |
| Time setting by dragging | Whole event by 15 min, corners by the minute | S | Low | **UX-16, done.** Move by 15 minutes and resize were already in `DayWeekView`; the corners now move by the minute. Needs a thumb to judge |

### What none of the three phases contains

The MVP plan is a feature plan. It has no line for the release blockers (§3), the security work
(§4), or the multi-family model (§9) — and **none of MVP 3 is worth starting before §3 is done**,
because an unpublished app earns nothing from any of it.

---

## 3. [REL] Release blockers — the app cannot be published until these are done

None of these is engineering. They are decisions, accounts, deploys, and a lawyer.

### REL-1 · **decided, half done** · `applicationId` is now `app.coplanly`

**Where:** 💻 yours only — the code half is committed.

Decided and changed in code while it still could be. After the first Play upload an
`applicationId` can never change — a different one is a different app, with no upgrade path for
anyone who installed the first. The old id said `com.coparently.app` while the product is CoPlanly
and the deep-link scheme is `coplanly://`.

`namespace` stays `com.coparently.app` on purpose: it is the Kotlin package and therefore where `R`
and `BuildConfig` are generated. Renaming it would touch every file in the tree for no user-visible
gain, and the two are allowed to differ.

- [x] Change `applicationId` in `app/build.gradle.kts`.

**The rest needs the consoles, and until it is done a local build fails.** That is deliberate: the
Google Services plugin matches `google-services.json` on the package name and will report *"No
matching client found for package name 'app.coplanly'"*. CI is unaffected — `google-services.json`
is gitignored, so the plugin is not applied there.

- [ ] **Firebase console** → project `coparently-a39c9` → Add app → Android → package name
      `app.coplanly`. Register it alongside the existing app rather than deleting that one.
- [ ] Download the new `google-services.json` and replace `app/google-services.json`. One file can
      hold both clients, so one download covers it.
- [ ] **Google Cloud console** → Credentials → the Android OAuth client used for Calendar: set the
      package name to `app.coplanly` and re-enter the debug SHA-1 (`keytool -list -v -keystore
      ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android`).
      Google Sign-In and the Calendar scope both stop working otherwise, and the failure looks like
      a generic sign-in error rather than a config one.
- [ ] Add the **release** SHA-1 once **REL-2** produces a keystore.
- [ ] Re-check that pairing, guest and chat deep links still open the app. They use a custom scheme
      rather than the applicationId, so they should be unaffected — confirm rather than assume.
- [ ] Uninstall the old build from any test device first: to Android these are two different apps.

### REL-2 · **PARTLY DONE** · P0 · Signing configuration and the keystore

**Where:** 💻 yours only. The ~20-line `signingConfig` block can be prepared in the cloud; nothing
else here can.

**A correction to what this item used to say.** It described the keystore as "the single most
irreversible item in this document", on the reasoning that losing it means the app can never be
updated again. That is true of the **legacy self-signing** model and not of the one a new app is
placed in: a new Play app is enrolled in **Play App Signing** and uploads an AAB, so Google holds
the app signing key and you hold only an *upload* key — which can be reset through Play support if
lost. Back it up anyway (a reset costs days), but the genuinely irreversible decisions are the
`applicationId`, the Firestore region, and the first published price tier's currency set. Verify the
enrolment rule in the console rather than on this sentence; Play's requirements move.

- [x] The `signingConfig` block is written and merged. It reads `COPLANLY_RELEASE_STORE_FILE`,
      `COPLANLY_RELEASE_STORE_PASSWORD`, `COPLANLY_RELEASE_KEY_ALIAS` and
      `COPLANLY_RELEASE_KEY_PASSWORD` from `~/.gradle/gradle.properties` or the environment, never
      from a tracked file. **All four or none**, and with none the release build still succeeds
      and comes out unsigned — CI runs `assembleRelease` on every pull request and must keep doing
      so without a key. `docs/LAUNCH-PLAYBOOK.md` §2.3 has the `keytool` line.
- [ ] Generate the upload keystore, set those four properties, and back it up in two places.
- [x] `./gradlew bundleRelease` is scripted: `.github/workflows/release.yml` (September 2026) is a
      manual `workflow_dispatch` that decodes the keystore and `google-services.json` from
      repository secrets (`COPLANLY_UPLOAD_KEYSTORE_BASE64`, the three `COPLANLY_RELEASE_*`
      passwords, `GOOGLE_SERVICES_JSON_BASE64`), builds the AAB, runs `check-r8-mapping.js`, and
      uploads the bundle and R8's `mapping.txt` as artifacts — the mapping kept, or Crashlytics
      stack traces from that build are unreadable. It says in its summary whether the bundle came
      out signed. **Never run**: the secrets do not exist until the keystore does.
- [ ] Put the five secrets in the repository, run the workflow once, and install what it built on
      a phone before anything is uploaded (REL-7).

### REL-3 · P0 · Deploy the rules, the functions, and the storage rules

**Where:** 💻 yours only. Everything being deployed was written and tested in the cloud; none of it
does anything until this runs.

Everything server-side from both audits is **inert until this runs** — including the fix for a live
full-calendar disclosure (audit §2.1) and the whole of PR #76's family isolation.

**The multi-family ops sequence, in this order** (`functions/README.md` has the detail):

1. [ ] `firebase deploy --only functions`
2. [ ] Invoke `backfillFamilyDocuments` — every live pair gets `members`, `slots`, `caresFor`
3. [ ] Invoke `backfillRecordFamilyIds` — every record gets its `familyId`
4. [ ] `firebase deploy --only firestore:rules,firestore:indexes`

Step 1 also ships the MON-17 calendar feed (`calendarFeed`, `createCalendarFeed`,
`listCalendarFeeds`, `revokeCalendarFeed`, `sweepIdleCalendarFeeds`); step 4 closes
`calendar_feeds` to clients explicitly. Until step 1 the app's "Create a link" fails with the
generic connection message.

Both callables are idempotent and report per-reason counts. Step 1 also deploys `onFamilyCreated`,
which stamps a pair's pre-pairing records as their family document is created — including the ones
step 2 creates, so step 3's `stamped` may come out smaller than expected; run it anyway. Step 3 is
safe to re-run at any time afterwards and is the repair for anything the trigger missed; read its
`skippedReasons` and `unresolved` (`functions/README.md` says what each one means). **Running 4 before 3** leaves each
co-parent's expense and budget history looking empty on the other phone until 3 completes — nothing
is lost, since Room is the source of truth, but it is alarming to watch.

**Separately, and it fixes a live bug:**

- [ ] `firebase deploy --only storage`. The bucket still runs its July 2026 rules, which cover
      `receipts/` and `event_images/` only, so `pet_photos/**` and `medical_photos/**` fall through
      to the catch-all `allow read, write: if false` and **every pet and medical photo upload is
      refused today**. The client path is sound and was ruled out end to end. The ruleset *in the
      repository* is covered by `firestore-tests/rules/storage-record-photos.test.js` and
      `storage-shared-files.test.js` (this line used to say Storage had no coverage); only the
      deploy settles what the bucket enforces. This also closes the unchecked box at
      `docs/REVIEW-2026-07-23.md:65`. Since L-4 a build uploads photos only under the family-keyed
      paths, so **nothing uploads until this deploy**; after it, run `purgeLegacyPhotoPaths` once.

**And the accounts:**

- [ ] Set `GOOGLE_OAUTH_CLIENT_ID` and `GOOGLE_OAUTH_CLIENT_SECRET` in `functions/.env` (SEC-1 §2).
      **Google Calendar sign-in does not work until these are set and the functions deployed** —
      the client secret is no longer in the APK, so the app has no other way to redeem a code.
      *(The SendGrid bullets that used to sit here are gone with email invitations — owner
      decision, August 2026; sharing a code is the whole invitation story.)*
- [ ] **Decide the Firestore region.** An EU region makes the whole GDPR story simpler and cannot
      be changed once data exists. Check what `coparently-a39c9` uses today.
- [ ] Sign a DPA with Google covering Firebase.

### REL-4 · P0 · Legal documents: review, host, link

**Where:** ☁️ the drafting and the deletion page; 💻 the review and the hosting.

Drafts are in `docs/legal/`. **The legal and GDPR review is done** (September 2026,
`docs/legal/LEGAL-REVIEW-2026-09.md`): 18 findings, the ones in code fixed in the same change, the
policy and terms rewritten, and a DPIA (`DPIA.md`), an Art. 30 record (`RECORDS-OF-PROCESSING.md`)
and a breach runbook (`BREACH-PROCEDURE.md`) added. Its §3 is the list of what still blocks
publication; its §4 is the console checklist. What is left for a lawyer is the Czech counsel's
sign-off, not a first reading.

- [x] The review (owner answers of 25 September 2026: s.r.o. controller, EU market on Czech law,
      the parent's own medical profile removed, a departed parent's chat kept 30 days for the
      co-parent, export receipts 10 years, a consent dialog before a child's health data, Cloud
      Functions in `europe-west3`).
- [x] **L-4 — photos behind rules, not unguessable URLs** (medical, pet, receipt and event photos;
      September 2026). Family-keyed paths (`{prefix}/{familyId}/{recordId}/…`, `isOneOfPair`),
      `solo_{uid}` for a photo taken before pairing — moved into the family by `onFamilyCreated`
      and `backfillRecordFamilyIds` — no download URLs (a `ph1|path|type|size|sha256` reference,
      downloaded as the reader through the digest-checked cache), guests, friends and
      professionals never see a photo, both parents may delete, nothing is overwritten. Tests:
      `storage-record-photos.test.js`, `functions/test/record-photos.test.js`, `RecordPhotoTest`,
      `TwoParentRecordPhotosTest`. **Still Ops, and still blocking:** `firebase deploy --only
      storage`, the functions deploy, then `purgeLegacyPhotoPaths` once (`LEGAL-REVIEW-2026-09.md`
      §4).
- [ ] Confirm the Firestore/Storage location is in the EU; a new EU project if not (L-3).
- [ ] Counsel's sign-off on the policy, the terms and the DPIA; the director signs the DPIA.
- [ ] Owner decisions the review left open: an inactive-account rule (L-16), keeping a departed
      parent's event revisions 30 days like the chat (L-17), a second factor (L-18).

- [x] Fill every placeholder the code can answer (September 2026, release-tails pass). The
      functions' region is stated (`europe-west3` since the September 2026 review), retention says what the code does (90-day
      tombstones, the daily guest sweep, no sweep for lapsed friend grants), the pricing section
      and the invitation paragraph are written, and the terms no longer point at the EU ODR
      platform, which closed in July 2025.
- [ ] Fill what only you can: each of `PRIVACY-POLICY.md`, `TERMS-OF-SERVICE.md` and
      `DATA-SAFETY.md` opens with an **"Owner must fill"** table — controller identity, address,
      IČO, contact addresses, the Firestore/Storage location (`{{FIRESTORE_REGION}}`), the dates,
      whether a DPO is appointed, the liability cap, governing law and courts, and the Families
      answer. *(yours; then regenerate the pages)*
- [ ] Legal review. *(yours)*
- [x] Both are **pages already**: `web/privacy/index.html` and `web/terms/index.html`, generated
      from the markdown by `tools/wrap-legal-page.js` in the deletion page's self-contained style
      (September 2026), each with a draft banner that lists the placeholders still in it and
      disappears only when the last one is filled. `firebase.json` carries the `hosting` block that
      serves `web/`. Regenerate the pages in the same commit as any edit to the markdown —
      `web/README.md` has the two commands.
- [ ] `firebase deploy --only hosting`, once the banner is gone. Play requires the privacy-policy
      URL in the listing. *(yours)*
- [x] The **web account-deletion page** is written: `web/delete-account/index.html`, one
      self-contained file in Czech and English, with `web/README.md` covering the placeholders,
      the hosting, and the two sentences that are the lawyer's to confirm rather than a
      developer's. Every claim on it mirrors `deleteAccountDataImpl` and the privacy policy's
      "Deleting your account" section — including the one that surprises people, that records you
      entered vanish from your co-parent's calendar too.
- [ ] Host it, and put the URL in **two** places: the Play Console's data-deletion field and
      `{{WEB_DELETION_URL}}` in the privacy policy. *(yours)*
- [x] The deletion page now matches the code again. It had listed the photographs as deleted
      while `deleteAccountDataImpl` left every Storage object in the bucket — fixed in the function
      (`deleteAuthoredFiles`, before the documents that name the files), not in the text — and it
      implied the co-parent's phone forgets, which it does not: nothing reconciles by absence, so
      a record already downloaded there stays. The page, the policy and the terms say so now.
- [x] The privacy policy is linked from Settings → Account and from the consent screen, through
      `BuildConfig.PRIVACY_POLICY_URL` and `PrivacyPolicyLink` — and **neither renders while the
      value is blank**, which it is until the policy is hosted (design rule #8).
- [ ] Set `publishedPrivacyPolicyUrl` in `app/build.gradle.kts` once the policy is hosted. That
      single line is what makes both links appear. *(yours, or a session once you give the URL)*

This unblocks **CQ-16** too — both want the same domain.

### REL-5 · **DONE** · Analytics consent for the EU

**Where:** ☁️ cloud, 👁 still worth a look on a device.

- [x] First-run consent screen, defaulting to **off**, persisted, reachable again from Settings.
- [x] Wired to `setAnalyticsCollectionEnabled` / `setCrashlyticsCollectionEnabled` at **runtime**,
      not only at injection time.
- [x] `docs/legal/DATA-SAFETY.md` updated — both are now *optional* and changeable, not required.

Three things this turned up that the item did not anticipate:

**The build flags were already being defeated.** `CoPlanlyApplication.onCreate` called
`FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(true)` unconditionally, a
moment after `FirebaseModule` had applied `BuildConfig.ENABLE_CRASHLYTICS` — so debug builds
reported into the production project regardless of the flag the August 2026 audit added. That
line is gone; the setters now have exactly one caller, `TelemetryConsentApplier`.

**The real fix was in the manifest, not in Kotlin.** Both SDKs auto-initialise before any app
code runs, so a release build collected an `app_open` before anybody could be asked. They now
carry `firebase_analytics_collection_enabled=false` and
`firebase_crashlytics_collection_enabled=false`, which are the *resumable* knobs —
`firebase_analytics_collection_deactivated` is a different one and must stay `false`, because
setting it true disables Analytics permanently and a granted consent would silently do nothing.

**Consent is a route before sign-in, not a step in the wizard.** The onboarding questionnaire
belongs to an account; this question is older than the account, and asking it after
authentication would already have cost a `screen_view`.

Still worth a device pass: the screen has never been rendered, and the decline button is
deliberately first and quieter — confirm that reads as intended rather than as a disabled
control.

### REL-6 · P0 · Play Console

**Where:** 💻 yours only. The Data Safety answers can be re-derived from the schema in the cloud.

- [ ] Data Safety declaration — answers derived from the real schema are drafted in
      `docs/legal/DATA-SAFETY.md`. Check them against the code before submitting; a wrong
      declaration is a policy violation, not a typo.
- [ ] Store listing, screenshots, feature graphic. Czech first, English second.
- [ ] Content rating questionnaire — declare user-to-user communication (chat).
- [ ] **Google OAuth consent screen** (September 2026 audit, not tracked before): the app asks
      for the sensitive `calendar` scope, so until the screen is verified every closed-test
      tester must be added as an OAuth test user or sees "unverified app" (100-user cap).
      Consider `calendar.events` instead.
- [ ] Target audience 18+ only, not in the Families programme (`DATA-SAFETY.md`).
- [ ] Closed testing track with **real co-parent pairs** — this product cannot be tested by one
      person, and the failure modes only appear across two devices.

### REL-7 · P0 · Prove R8 on a device — the one test CI cannot run

**Where:** 💻 yours only, by definition.

- [ ] Install a **release** build, save a child's medical profile, confirm it reaches the co-parent
      non-empty.

A green `assembleRelease` proves the build survives shrinking. It does **not** prove Gson still
finds its field names afterwards, which is the defect (audit §2.8) the keep rules in
`proguard-rules.pro` were written for, and which had already shipped once. Nothing but a real APK
answers this. While you are there, the same run is the cheapest moment to eyeball what M-4 shipped
unseen: the colour picker, the family switcher, and the second-co-parent invite.

---

## 4. [SEC] Security

The August audit closed fifteen findings, four of them critical, and PR #76 closed the
cross-family expense leak. What follows is what neither closed. Full reasoning in audit §3.

### SEC-1 · P0 · Two independent pieces, not one build

**Where:** ☁️ the OAuth callable; 👁 the Storage rules — they cannot be covered by
`firestore-tests/`, so settle the verification story first.

The item used to read "one Cloud Function proxy closes three holes". Two of the three do not need
a proxy, and one of them does not need one for a reason that was a **factual error** in the
original.

1. **Cloud Storage** — *superseded (September 2026): L-4 fixed this without a cross-service rule,
   by making the path the gate — see SEC-6's Cloud Storage line. What follows is the original
   analysis, kept for the reasoning.* Every rule was `request.auth != null`. Any signed-in
   CoPlanly user who learns an object path can **overwrite or delete** it: a receipt, an event photo, a photograph attached
   to a child's medical record. Paths are not secrets — they are built from ids a co-parent has
   held, and an ex-partner's local Room copy survives both sign-out and the unpair sweep. Not
   patched with a plain owner check on purpose: **both** parents legitimately manage the same
   files, so a uid check would deny the co-parent a deletion the app itself offers them.

   **This does not need the proxy.** Both this item and `storage.rules` asserted that Storage rules
   cannot read Firestore. They can: cross-service Security Rules (September 2022) give Storage
   rules `firestore.get()` and `firestore.exists()`, two document reads per evaluation. So the fix
   is a rules change keyed on the state `firestore.rules` already gates on — **S, not L**.

   Two traps, both found by looking rather than by reasoning:
   - A receipt is **uploaded before its expense document exists** (`ExpenseViewModel.addExpense`
     mints a UUID, uploads, then writes the expense). A rule requiring the document would reject
     every first upload. Gate *overwrite and delete*, which is the harm; a create at a fresh UUID
     path is an orphan blob.
   - **The Storage emulator does not resolve cross-service calls.** Verified with both emulators
     running and the document confirmed present (firebase-js-sdk#6803, firebase-tools#5251). This
     project has already shipped one broken delete rule by testing a rule some other way. **Settle
     how it will be verified before writing it** — a staging bucket against a real project is the
     likely answer.
2. ~~**OAuth token exchange** — the Google client secret ships in every APK.~~ **Done.**
   `exchangeGoogleAuthCode` and `refreshGoogleAccessToken` hold the secret in the functions'
   environment; the client sends its authorization code and gets tokens back, and still stores
   them where it always did — moving their storage server-side is a separate, larger decision.

   The part worth knowing is what the move would have opened if done naively. A refresh callable
   that refreshed whatever it was handed is an **oracle**: it turns any stolen refresh token into
   an access token for any signed-in caller, which is precisely the capability that taking the
   secret out of the APK removes. So the exchange records a SHA-256 of the refresh token against
   the caller's uid (`google_oauth/{uid}`, denied to every client in both directions) and the
   refresh grant refuses a token that is not one this account was issued — any of the five newest
   since October 2026 (`refreshTokenHashes`; a single fingerprint let every new connection end the
   previous device's). An unknown token is refused rather than trusted on first use, because
   trust-on-first-use hands the account to whoever presents a stolen token first; the cost is one
   re-consent for anybody whose Calendar was connected before this shipped, surfacing as Settings'
   **Reconnect** button. (This line used to call it "the reconnect prompt the app already has";
   until October 2026 a failed refresh surfaced only as "Not connected", or as "Not signed in"
   after a relaunch, and never as a reconnect.)

   PKCE is untouched and still absent. It is the *other* half of this line and it is not the half
   that was leaking a credential.
3. **Model calls, if AI ever returns.** The Gemini key used to ship in the APK too; the subsystem
   and the key are gone (**MON-7**), so this is a precondition rather than a live hole — nothing
   goes to a model again without the proxy in front of it.

### SEC-2 · **DONE, with one step nobody has taken** · P1 · M · Room is not encrypted at rest

**Where:** ☁️ written; 👁 **the first launch on a phone that already holds data is an acceptance
step, and it has not been run.** See the caveat at the end — it is the honest state of this item.

Room opens through SQLCipher. The passphrase is 256 random bits, wrapped by the existing
`EncryptionManager` under an Android Keystore key and kept in a preferences file of its own; the
database file, header included, is ciphertext. `allowBackup="false"` and `data_extraction_rules.xml`
had already closed cloud backup and device transfer, so what this closes is the residual case: a
rooted or physically held device, where a child's medical profile, the whole chat history and the
`isPrivate` events that never leave the phone were readable by any SQLite viewer.

**The audit's "smaller first step" was not smaller, it was broken, and the reasoning is worth
keeping.** Field-level encryption of the medical profile only sounds cheaper until you notice that
`child_info` syncs and the key is device-bound: the co-parent's phone would receive ciphertext its
own Keystore cannot open. Making that work means decrypting on every way out and re-encrypting on
every way in, forever, to cover one table instead of eleven. `SensitiveMedicalData`, the unused
half-implementation of exactly that idea, is deleted with this change rather than left as an
invitation.

**Three decisions worth not re-litigating.**

- **The passphrase does not live in `EncryptedPreferences`,** although that class is also
  Keystore-backed. When it cannot open its store it clears the file and mints a fresh keyset —
  right for the Google refresh token it was written for, where the cost is one re-authorisation,
  and catastrophic here: it would hand out a *different* key on the next launch and leave the
  database unopenable with nothing to say why.
- **Where a half-finished conversion got to is read from the files, not from a flag.**
  `SqlCipherMigration.next` is a total function of four booleans and `SqlCipherMigrationTest` walks
  all sixteen states, because four of them are ones where the wrong answer deletes the only copy of
  a family's calendar. A flag in preferences can be cleared, restored, or written out of order with
  the thing it describes; the SQLite header in the file cannot disagree with the file it is in.
- **The plaintext database is deleted only after a verified encrypted copy exists beside it under
  a different name.** That ordering is the whole safety argument; nothing may reorder it. A failure
  that leaves the plaintext file intact falls back to opening it unencrypted and retries next
  launch — deliberately, because crashing makes the app unusable and wiping trades data the user
  has for a property they did not have a moment ago.

**The caveat, restated (September 2026): the conversion now runs in CI, and a phone is still the
acceptance step.** The `instrumented` job keeps Room real and passed on `main` on 2026-09-01, and
since then `EncryptedDatabaseTest` builds every on-disk state `SqlCipherMigration` names — fresh
install, plaintext upgrade with and without a stored passphrase, a stale export beside the
original, an export whose rename never happened, a leftover beside an encrypted file, a lost
passphrase — and opens each through `buildCoPlanlyDatabase`, the builder `DatabaseModule` calls,
on three emulators: API 26 (minSdk, 32-bit x86), 30, and 35 with 16 KB memory pages. Each case
checks the rows, the schema version, that the file is ciphertext by its own header *and* by the
platform's SQLite refusing it, and that no export or sidecar is left; a last case checks that the
passphrase is stable across recoveries and on disk the moment `mint` returns. What the emulators
cannot stand in for: a database written by an **older build** and taken through the migration
chain in the same launch, a **hardware-backed** Keystore, and a reboot between launches. Nothing is
published, so no install but the developer's own is at stake — but *the first launch on a device
that already has data is an acceptance step somebody has to perform*: `docs/DEVICE-CHECKLIST.md`
§2.1, and **REL-7**'s list. What to
watch for: the app opens, the calendar and chat are still there, and
`adb shell run-as app.coplanly` shows the database file no longer starting with `SQLite format 3`.

**One thing rides on that check.** `docs/legal/PRIVACY-POLICY.md` now tells the user their database
is encrypted on the device, and `DATA-SAFETY.md` records what backs the claim. Neither document is
hosted yet (**REL-4**), so nothing false is published — but if the acceptance run fails, the
sentence comes out of the policy in the same commit as whatever fixes it. A privacy policy is the
last place to leave a claim the code does not keep.

### SEC-6 · **PARTLY DONE** · P1 · What the September 2026 audit closed, and what it left

**Where:** ☁️ the closed half is on `claude/parent-sync-onboarding-p1e84p`; the open half is
listed so it is not lost. Full evidence in that branch's commit messages and CLAUDE.md items 22–23.

Closed, each with a regression test on the emulator or in `functions/test`:

- [x] Any signed-in account could write an expense, budget, event, child or pet *into* somebody
      else's family (`familyId`/`sharedWith` were unbound on create) — and a malformed one crashed
      both parents' Expenses screen on every open. Bound to the writer (`isMyAudience`,
      `familyIsMineOrBlank`); the expense and budget readers skip a document that does not parse.
- [x] A parent could forge a split-ratio proposal in the co-parent's name and accept it alone.
- [x] An ex-partner could keep posting chat after unpair, and the server pushed it under any name.
- [x] `unpairCoParent` did not revoke when the caller was the second co-parent of a multi-family
      parent; `deleteAccount` skipped every pairing of such a parent, the parenting plan and the
      OAuth fingerprint.
- [x] A co-parent could strip the creator out of a child's record or hand it to a stranger.
- [x] A change request could be rewritten while being "accepted", or re-addressed.
- [x] Client writes could move `role`/`partnerId`/`partnerIds`; an invitation could be minted that
      never expired; two accounts could redeem one code at once.
- [x] Client: an encrypted database was handed to the framework helper on a SQLCipher failure,
      which deletes it; a transient Keystore refusal read as "key lost"; pushes were shown to
      whoever was signed in on the device, and the token never detached on sign-out; an offline
      sign-out kept the previous account's Google Calendar credential; the advertising-id
      permission was merged in; cleartext was allowed on API 26–27; a chat deep link with a `/`
      crashed the exported activity; the invite code went to the clipboard unmarked.

Open, in the order they matter:

- [x] **Expenses and budgets recorded before pairing never reached the co-parent under the
      family-keyed rules** (September 2026). They upload with `familyId: ""` and the client never
      re-stamps the remote copy (`FamilyIdBackfill` is Room-only, CLAUDE.md item 18). Fixed
      server-side rather than by a client re-queue: `stampOwnBlankFamilyIds` in
      `functions/index.js` stamps an author's blank records in all six collections, run by the
      new `onFamilyCreated` trigger the moment a pair forms and by `backfillRecordFamilyIds` as
      the re-runnable backstop. It stamps only when the family is not a guess — exactly one live,
      mutual co-parent and no trace of an earlier one — and counts the rest as `unresolved`.
      `backfillRecordFamilyIds` itself used to guess: it read the singular `partnerId`, so a
      two-family author's blanks were stamped with whichever family that field named. Inert until
      REL-3 step 1 deploys.
- [ ] **What the re-stamp deliberately leaves**: blank records of an author with two co-parents
      (`ambiguous`) or with evidence of an earlier one (`priorRelationship`) stay readable by their
      author only, and no client path reliably stamps them later: a budget edit echoes the stored
      `""` (the budgets update rule pins `familyId`), and an expense's download maps `""` back to a
      null Room value that `FamilyIdBackfill`, having already run for that co-parent, does not
      revisit. Deciding these needs a person — a
      per-record "which family is this" prompt — not a server heuristic. Count them first:
      `backfillRecordFamilyIds` reports `unresolved`, and today it is expected to be near zero.
- [x] Cloud Storage: any signed-in user could overwrite or delete any object (audit §3.1,
      SEC-1 §1; `LEGAL-REVIEW-2026-09.md` L-4). **Fixed in code (September 2026)** with MON-23's
      shape: every photo prefix is family-keyed and gated by `isOneOfPair`, read as the reader,
      with no download URLs and no overwrite — no cross-service rule needed. What remains is the
      deploy below, and the documented cost that a path does not narrow at unpair.
- [ ] Invite-code redemption has no rate limit and no App Check. Space is 31⁶ and codes expire in
      24 h, so this is a growing risk, not a live one; `enforceAppCheck` needs the client wired
      to Play Integrity first.
- [ ] ~~`onEventCreated`/`onChildInfoUpdated` still compose English `title`/`body` server-side and
      notify only the first co-parent~~ — **removed (September 2026)**; the deployed copies still
      have to be deleted by hand (`functions/README.md`, "Removed functions"). Still open:
      `guest_accepted`/`calendar_friend_accepted` have no client wording and are dropped on
      arrival (item 15's four-way rule).
- [ ] The Firebase SDK's offline cache, WorkManager's input data (reminder titles) and Coil's
      image cache are plaintext files under Android's file-based encryption only; the privacy
      policy now says so rather than claiming otherwise.
- [ ] Messages accept any `timestamp`; a bound would break the offline outbox, so a back-dated
      message stays possible. Bound it server-side in `onChatMessageCreated` if it ever matters.

### SEC-5 · **BUILT (September 2026, PR #103)** · P3 · S · `androidx.security:security-crypto` is on an alpha

**Where:** 👁 CI runs the migration on the emulators; a phone upgraded over the previous build is
the acceptance.

`1.1.0-alpha06`, holding OAuth tokens in production, on a branch that is effectively frozen.
**Decided: move off it** rather than pin — a newer release of the same line would not have been a
move to anything maintained. `EncryptedPreferences` is now one file, `no_backup/secure_prefs.bin`:
the whole map, encoded by `PreferenceBlobCodec` and sealed with AES-256-GCM under the Keystore key
`EncryptionManager` already holds for the database passphrase (SEC-2), written through a temporary
file and a rename. The first launch of that build copies the old store (tokens, telemetry answer,
the parent-slot markers `clear()` protects) and deletes it only after the new file is written.
**Left:** the library stays for that one read; remove it with `readLegacyStore` once no install
older than PR #103 can remain — for an app not yet published, that is the first Play release.

---

## 5. [CQ] Code quality, correctness and platform

### CQ-1 · **PARTLY DONE** · P1 · S · Restore the Room schemas (v15 → v33)

**Where:** ☁️ the gap is closed and fenced; ⚙️ what is left needs an emulator job, and only pays
off from v34 onward.

`CoPlanlyDatabase` reached `version = 33` while `app/schemas/` stopped at `14.json`, and nothing
noticed for nineteen versions. `MigrationTestHelper` builds a database at a past version *from
those files*, so every migration since v14 shipped with no fixture to test it against — and
`DatabaseModule` deliberately refuses destructive migration above v4, which makes a broken one a
**crash on launch** for somebody with real data rather than a wipe.

**Done, and it is the half that stops the bleeding:**

- **Schema 33 is exported and committed**, by `.github/workflows/regenerate.yml` — the answer to
  why this sat still so long, which was never the decision but the mechanics: exporting needs an
  Android SDK that the sessions writing this repository do not have.
- **A bumped version with no schema beside it fails the build**, with a message naming the
  workflow that produces one. That check is a step in `ci.yml` — `git status --porcelain --
  app/schemas` after the build — and **not** `DatabaseSchemaExportTest`, which this line credited
  until MON-5 tripped over it. The test reads the schema directory off disk, and kapt *writes*
  that directory during the build immediately before it, so the file it looks for has just been
  created whether or not anybody committed it: it passed on a tree missing the export it exists
  to demand. The test is kept for its second assertion, which no build regenerates away — a file
  whose name and contents disagree would have `MigrationTestHelper` build a database at the wrong
  version and validate against it.

**Accepted, deliberately: v15 → v32 are gone.** They were never committed and a build of today's
code cannot produce them; rebuilding each historical commit was considered and rejected, since old
commits may not build at all under today's Kotlin and AGP and the result would be a partial set
that looks complete. The consequence is stated rather than hidden: those nineteen migrations, plus
**SEC-4**'s timestamp conversion and **FAM-2**'s dead `childId` columns, stay unprovable.

**Left:** nothing on the CI side — the `instrumented` job exists (September 2026) and runs the
six migration tests that have schemas plus 33→34, 34→35 and 35→36, as a matrix over API 26
(minSdk), 30 and 35 with 16 KB pages, beside SEC-2's `EncryptedDatabaseTest`; the eight tests for the missing schemas stay
`@Ignore`d, as `CLAUDE.md` explains, until somebody restores a schema. The old **CQ-2** id, the
untested migrations that shipped in `versionCode 2`, is folded in here and dies with the same
reasoning.

### CQ-5 · **DONE** · P1 · M · Sync downloads the entire event collection every 15 minutes

**Where:** ☁️ cloud. The two design questions below are settled; the answers are recorded under
them.

`observeEventsSharedWith` has no date window and no limit. Re-measured on 2026-08-25: a bound
appears **twice** in all of `app/src/main` — a `limit(1)` on a user lookup and the chat's
`limitToLast` from CQ-6 — so nothing the calendar reads is bounded at all. (The backlog used to say
"exactly once"; CQ-6 added the second.) A couple with ~4 events a day reaches 4–5 thousand
documents in three years,
and `SyncWorker` runs every 15 minutes on both devices. A Firestore bill that scales with tenure
rather than usage, landing first on the users who stayed longest.

**It is not "a rolling window plus a `lastSyncAt` delta"**, as the backlog used to say:

* a delta on `updatedAt` would miss every deletion, because tombstones deliberately do not move it
  (and `updatedAt` carries SEC-4's ordering defect anyway);
* a date window on `startDateTime` cuts off the master row of a recurring series that began before
  it.

**Both are answered by the same decision, and the second dissolves into the first: the bound is a
change cursor, not a date window.**

**`serverUpdatedAt`**, a `FieldValue.serverTimestamp()`, is written on every create, update and
tombstone — stamped inside `FirestoreEventDataSource` rather than in the four maps that reach it,
so no caller can forget. `SyncService` keeps a per-uid high-water mark and asks only for documents
written after it.

- *A date window cuts off a recurring master.* A change cursor has no such edge: a document is
  fetched because it **changed**, wherever its dates fall. The question stops existing.
- *An `updatedAt` delta misses deletions.* A tombstone deliberately does not move `updatedAt`, but
  it does move `serverUpdatedAt`, because the stamp is on the write and not on the meaning.
- *Why the server's clock.* Stamping from the device would let a co-parent whose clock runs a few
  minutes slow write a document below the reader's cursor, which the reader would then never
  fetch. Same hole SEC-4 closed for the custody schedule, closed the same way.

**A full sweep every 24 hours is what makes the delta safe, not a precaution.** A document written
before `serverUpdatedAt` existed has no such field, and Firestore excludes a document lacking the
field from a `whereGreaterThan` outright rather than treating it as zero — the silent exclusion
that dropped pre-fix `budgets` from their `whereIn`. Without the sweep, a delta would never deliver
a single event created before this shipped. With it, they arrive within a day and their first edit
gives them the field for good, so **this needed no backfill and no ops step** — which mattered,
because the last ops step is still undone. A sweep only ever adds and updates, never reconciles by
absence, so it cannot delete anything (item 14).

96 full collection reads a day become 1 sweep and 95 deltas that on a quiet day return nothing.

`EventSyncWindow` holds the rule, out of Firestore so it is unit tested; the composite index
(`sharedWith` CONTAINS + `serverUpdatedAt` ASC) is in `firestore.indexes.json` and **must be
deployed with the rules** or the delta query fails at runtime.

**Still open, and deliberately not bundled here:** `HomeViewModel` holds three subscriptions to the
whole events table plus one to all expenses and filters the current month **in memory**, while
`EventDao.getEventsForParentPaginated` sits written and never called. That is a Room-side cost, not
a Firestore bill, and it wants its own change. Audit §8.6.

### CQ-6 + CQ-8 · **DONE** · P2 · M · The chat's last unbounded query, and a listener that gives up

**Where:** ☁️ cloud.

**CQ-8 is fixed structurally.** `data/chat/ChatMirror` owns both Firestore listeners from the
process — started in `CoPlanlyApplication.onCreate` beside `SessionProfileSynchronizer` and
`TelemetryConsentApplier` — and restarts either one when it ends. Both structural answers this item
named are in it: it **awaits `ensureConversation` before subscribing**, which is the direct fix for
what was seen in production, and it **drops the Activity-scoped collector's role** as the thing
keeping the mirrors alive.

`ChatViewModel.unreadCount` is now `MessageRepository.observeUnreadCount` — a Room `COUNT(*)`,
with the conversation id *derived* from the two uids rather than read from the conversation
document, so the badge subscribes to neither listener. That was the other half of CQ-6's cost and
it is gone: a badge is no longer materialising every message a pair ever exchanged, forever, to
produce one integer.

**Two layers of recovery, and the item's caution still stands.** `reconnecting()` is unchanged —
fast, bounded, eight attempts. `ChatMirror` is the slow outer supervisor at five minutes, for an
outage that outlives the inner retry. The warning against an unbounded retry was about the inner
one and still holds; the outer loop is bounded in *rate* rather than in count, and its delay is
injected so the give-up path is testable instead of spinning the virtual clock — which is exactly
what `ChatMirrorTest` does.

**CQ-6's last half is done too.** `MessageDao.getMessages` takes a limit, and `ChatWindow` decides
it: 50 on open, +50 per "load earlier". The bound is written as an inner `ORDER BY … DESC LIMIT n`
flipped back to ascending by the outer query — a plain `ASC LIMIT n` takes the *oldest* n, which is
the same trap `limitToLast` exists to avoid on the Firestore side of this feature.

The affordance is a button at **index 0 of the list**, not pinned above it. That is what makes it
need no scroll anchor: a reader has to be at the top to press it, so after the window grows they
are still at the top and the newly loaded messages appear directly below. Growing rather than
paging is the other half of that — a window that slid would take the messages they were reading off
the bottom.

`ChatWindow.hasMore` is `loaded >= limit`, derived from what came back rather than from a second
count query. It is wrong in exactly one case, deliberately: a thread of exactly 50 messages offers
the button once and it disappears after a grow that finds nothing. A button that does nothing once
beats history that is silently unreachable.

**The background, kept because it explains the shape.** The home screen already answered its badge
with a Room `COUNT(*)`, and the remote listener was already bounded to the newest 200 messages
(`limitToLast`, not `limit` — the order is ascending, so `limit` would pin the window to the oldest
messages and a live thread would stop updating at the bound).

**CQ-8 was the reason CQ-6 could not be done alone.** Both mirror branches in `MessageRepositoryImpl` now
go through `reconnecting()` (`retryWhen`, exponential backoff, eight attempts, capped at a minute)
before reaching the `.catch` that ends the mirror — which covers what was seen in production: on
the first launch after install both listeners were denied ~0.5 s before `ensureConversation`
created the document, and that whole session ran on local data while looking entirely healthy. An
outage longer than the backoff still ends in that state and still lasts until the process restarts,
because `.catch` *completes* the flow and `SharingStarted.WhileSubscribed` cannot restart it:
`NavGraph.rememberChatUnreadCount()` holds an Activity-scoped `ChatViewModel` collecting
`unreadCount` for the whole process lifetime, so the subscriber count never reaches zero. That same
collector is what keeps the mirror alive at all, which is why the cheap count cannot replace it
until something else does.

Structural fixes: await `ensureConversation` before subscribing, or drop the Activity-scoped
collector. **Do not** "fix" it by removing the `.catch` — an uncaught failure in
`viewModelScope.launch` terminates the process — and do not make the retry unbounded: a genuinely
broken rule would then reconnect for the life of the process, and any test of the give-up path
spins on the virtual clock instead of finishing.

### CQ-11 · **DONE** · P3 · S · Error handling is declared but not wired

**Where:** ☁️ cloud.

**Done:** all ten `printStackTrace()` calls now record to Crashlytics; `SyncWorker` logs and reports
both its failure paths and gained the `NetworkType.CONNECTED` constraint it was missing.

**Decided (September 2026): the error model is two shapes, and `AppError` is the smaller one.**
Measured against the code rather than the audit, `ErrorHandler` was not unwired — `EventViewModel`
routes all twelve of its failure paths through it, and since CQ-14 `AppError.toUiText()` words the
result. What was dead was the part that read as coverage: `getRetryAction` (it returned `null` on
every branch and had no caller), `shouldRetry` and `userMessage` (read by nothing — the latter was
"logs-only" with no log reading it), and the `SyncError` variant (never constructed) with its
string. All of it is deleted, and `ErrorHandlerTest` pins what is left: each failure is recorded
and classified, an I/O failure says whether the device was offline, a classified error passes
through.

The model in use, which is the rule for new code:

- **A ViewModel that knows which operation failed says so with its own resource** —
  `UiText.Res(Res.string.change_request_error_apply_failed)`, `custody_setup_save_failed`,
  `pets_delete_failed` — and logs the exception. This is most of the app, and it is more useful to a
  parent than a sentence chosen by exception type, so it is **not** to be routed through
  `ErrorHandler`.
- **A ViewModel whose failures arrive as an arbitrary `Throwable` from a use case** — today only
  `EventViewModel` — classifies them with `ErrorHandler.handleError` and words the `AppError` with
  `toUiText()`, mapping a `ValidationError.field` to something more specific where it can.
- **A screen that branches on an outcome gets a typed code** (`EventOperation`, `SyncFailure`,
  `SwapError`, `PetSaveOutcome`), never text (CQ-14).

The 228 `catch` blocks are not a defect of this model; each is a local decision about what a failure
means at that call site. The ones that matter to a user are the ones whose outcome reaches a screen,
and those are the ViewModel tests CQ-13 added.

### CQ-12 · **DONE** · detekt gates again

CI's first run found **194 weighted issues**, essentially all pre-existing: `AddEditEventScreen` at
1,246 lines, `AnalyticsManager` with 22 functions, and every screen added since the baseline was
last generated. Refactoring those to get a first CI run green would have buried the change that
introduced CI in an unrelated rewrite, so detekt ran with `continue-on-error: true` — a report,
not a gate.

What kept it there was not the decision but the *mechanics*: regenerating a baseline needs
`./gradlew detektBaseline`, which needs an Android SDK, which the sessions writing this repository
do not have. `.github/workflows/regenerate.yml` is the answer — it runs the task and commits the
result back to the branch. The baseline is regenerated, `continue-on-error` is gone, and a new
violation fails the build.

**The regeneration is deliberately manual**, and that matters more than it looks: `detektBaseline`
overwrites the file with everything detekt currently finds, so a job doing it automatically would
absolve every new violation silently — the exact opposite of a gate. Asking for it is a commit,
and accepting debt is therefore visible in the history.

Do not put `continue-on-error` back to turn a red build green. Fix the finding, or regenerate the
baseline through the workflow so the acceptance is somebody's decision rather than a side effect.
The debt the baseline records is still there to work down; the baseline is what stops it growing.

### CQ-13 · **DONE** · P2 · M · Test coverage is concentrated in pure domain logic

**Where:** ☁️ cloud — JVM unit tests are exactly what CI runs.

**Every one of the twenty-five ViewModels now has a test file** (September 2026). The thirteen that
had none — ChangeRequest, RequestChange, TelemetryConsent, Contacts, CustodySetup, Budget, Friend,
GuestAccept, CustodyConflict, ParentingPlan, Pets, AuthState and Sync — got two to six tests each,
aimed at behaviour a regression would hurt rather than at construction: the custom-pattern week
shortcut and the every-other-weekend form reopening on a Monday midweek (`CustodySetupViewModelTest`),
a friend profile saved from a route that never collected the grant (item 17,
`FriendViewModelTest`) and a revoke's result reaching the screen, telemetry's `DENIED` stored as an
answer rather than left unanswered, accepting a change request whose event has not synced, the
onboarding decision counting only this account's own records (`AuthStateViewModelTest`), a pet
photo whose delete failed staying on the record, a conflict choice that archives a same-id rejected
pattern and can be retried after a failure, and each save path's localised error. `SettingsViewModel`
has its push-switch tests from earlier in the month.

They were written in a session with no Android SDK, so CI's `build-test` job is their first run.

The first four CI runs are the argument: 30 unit tests were failing because their mocks had gone
stale against collaborators added months earlier, and nobody knew. Tests that do not run are not
coverage.

**Still thin, and worth a line when touching them:** the rest of `SettingsViewModel` (account
deletion, the family dialogs), `SyncViewModel.handleSignInResult` (it takes a Play-services `Task`),
and the Compose screens themselves, which only the instrumented job reaches. It reaches the main
screens now, as a signed-in smoke walk (`MainNavigationSmokeTest`) — a crash check with Firebase
mocked, not a behavioural test of any one screen.

### CQ-14 · **DONE** · P2 · M · User-facing strings produced inside ViewModels and services

**Where:** ☁️ cloud.

`GoogleCalendarSyncState.message`, sync/status errors, `NavGraph`'s "Checking authentication…" —
hardcoded English, unreachable by `stringResource`. Extracting them needs a resource-provider
abstraction. **Do not** inject `Context` into a ViewModel ad hoc to fix one. Blocks **UX-12**.

**Done (September 2026), and the abstraction is a type rather than a provider.**
`presentation/common/UiText.kt` holds *which* string — a resource with arguments, a plural, a date,
or text that is already the user's own (a name) — and composition resolves it (`asString()`), or the
Activity's `Context` does inside a snackbar or Toast lambda (since MON-24 phase 2's slice 9c a
`rememberUiTextResolver()` taken in composition, the type being in `:shared-ui` on Compose
Multiplatform's resources). A provider injected into the ViewModel
was the rejected alternative: it resolves against the application's configuration, which under
AppCompat's per-app locales can still be the previous language on older APIs, while composition
follows the Activity. Where a screen *branches* on an outcome, the answer is still a typed code
(`EventOperation`, `SyncFailure`, the existing `SwapError`), never a `UiText`.

What moved, every one of them checked against a composable that actually renders it:
`GoogleCalendarSyncState` (and `CalendarSyncRepository`'s `SyncResult`, which now reports facts —
counts, the window as dates, a `SyncFailure` — instead of sentences), `EventUiState.Error`
(`AppError` is mapped by type in `presentation/common/ErrorText.kt`; its `userMessage` has since
been deleted — CQ-11), `ChangeRequestViewModel.errorMessage` (inbox Toast and Home snackbar),
`RequestChangeUiState.Error`,
the child and pet list errors, the expense save error and receipt warnings, the custody-setup save
error, the Co-parent sync row's error line, the event form's title/description validation, and the
FCM notification channel's name and description (system Settings shows them). Every place on that
list that used to print `e.message` — raw exception text, in English, sometimes a class name — now
prints a localised sentence and logs the exception instead.

Deliberately left, each for a stated reason: `UiError.message` and the `UiState.Loading/Success`
messages (no screen renders them; Settings, the only collector, reads the state's type — the
literals it passed were dropped), `SettingsUiState.successMessage` (never rendered; removed),
`AppError.userMessage` (logs; since deleted by CQ-11, when nothing turned out to log it),
`CredentialManagerService`'s error strings (logged, no longer shown), the unused validators in `utils/ValidationUtils.kt` (no caller), and three **stored** fallbacks —
`"Untitled Event"` on a Google import, `"Unknown"` as a chat `senderName`, `"Co-parent"` as a
conversation's partner name. Those are data written to Room and Firestore, not text drawn from a
ViewModel; localising them would bake the writer's language into a record the other parent reads.

It used to be recorded as blocking **SEC-3** too. It did not: push text moved to the *receiving*
device, which has a `Context` and all five translations. Worth remembering when the next item
claims to be blocked behind this one — the question to ask is which side of the wire the string is
finally read on.

### CQ-15 · **DONE** · P3 · S · Dead code

**Where:** ☁️ cloud.

**Most of the original list was wrong, and it was measured rather than re-read** — three entries had
consumers all along and two more had since been wired. 1,264 lines were deleted; the rest stays.

**Closed in the September 2026 audit.** `ErrorDisplay` and `CoPlanlySnackbarHost` were deleted
rather than wired: UX-2 had already decided a failed list read stays a loaded empty value, and both
carried hardcoded English and literal colours. `LoadingSkeleton.kt`, the unused skeletons,
`AnimatedTheme`/`CoPlanlyDynamicTheme` (no caller) and the Glance dependencies (no widget) went
with them.

**Not to be deleted**: the five `EventDao` methods including `getEventsForParentPaginated`, which is
the thing CQ-5's Home-screen half would use. Deleting it now would be deleting the answer.

**Closed again after the 30 September 2026 audit (its L-4, and F-21 of the Play audit).** Each
was checked for a caller first, and had none:
- **The budgets client** — `BudgetScreen`, `BudgetViewModel`, `BudgetSheet`/`BudgetItem`/
  `BudgetChips`/`BudgetStatus`, the `budgets` route, `BudgetRepository(Impl)`,
  `FirestoreBudgetDataSource`, the `Budget` domain model, their Hilt binding, the budget strings in
  all five locales and the `BudgetWarning*` colours, the unit tests, the `budgets` wire contract and
  fixtures, the e2e case and the UI tour's two seeded budgets. Nothing had navigated to the screen
  since `85f1afb`. **Kept:** `BudgetEntity`, `BudgetDao` and the `budgets` table (removing a table
  is a schema bump and a migration), `FamilyIdBackfill`'s stamp of it, and the `budgets` rule
  block with its `firestore-tests` and the functions' sweeps and account deletion — an older build
  may still write one. `tools/e2e/coverage.json` exempts the collection for that reason.
- `EventRepository.pullOnce` and `UserRepository.pullOnce` (and their implementations);
  `ExpenseRepository.getExpenseSummary`, `ExpenseSummary` and `ExpenseViewModel`'s
  `expenseSummary`/`loadSummaryForMonth`, which nothing collected; `GetEventsUseCase.getByParent`
  → `EventRepository.getEventsByParent` → `EventDao.getEventsByParent`; `EventDao.upsertEvent`.
  `getEventsForParentPaginated` and `getEventsCountForParent` stay, for the reason above.
- `FeatureManager`, `di/FeatureModule.kt` and the `firebase-config-ktx` dependency: injected
  nowhere, so Remote Config never fetched. This also takes one `-ktx` artifact off the list the
  BoM 34 move (audit L-2) has to rename.
- `EventListScreen` and the `event_list` route, which nothing navigated to, with its strings (the
  creator's "waiting on your co-parent" strip lived only there). The swipe-to-delete-with-Undo
  pattern CLAUDE.md cited it for lives in Expenses (`ExpenseList.SwipeToDeleteRow`).

### CQ-16 · P3 · S · No Digital Asset Links

**Where:** 💻 yours — it needs a domain and the release fingerprint.

`CredManMissingDal` is disabled in `app/build.gradle.kts` with that rationale. Credential Manager's
password sign-in cannot share a credential with a website. Both halves need a domain, and the
project already has one: the Firebase Hosting site, `coparently-a39c9.web.app`.

**The pairing half is built** (October 2026): invitations can be shared as
`https://coparently-a39c9.web.app/pair/CODE` (`web/pair/`, behind `publishedPairingWebLink`), and
the manifest declares that address with `autoVerify`. What is left is a file and a key:
`web/.well-known/assetlinks.json` with the Play App Signing fingerprint, once REL-1 has made one
(`web/README.md` has the template). Until then the link opens the page, whose button hands the
code to the app. The Credential Manager half needs the same file with a `get_login_creds` relation,
and the lint check switched back on.

### CQ-17 · P3 · S · Dependencies worth moving

**Where:** ☁️ cloud for the bumps; 👁 the sign-in ones want a device.

**September 2026 (release-tails pass): one moved, four stay, each for a stated reason.** The
session had no Android SDK and could not reach Maven Central, so "safe to make blind" meant a
version whose existence could be confirmed and whose API the code demonstrably does not depend on
changing.

| Dependency | Now | State |
| --- | --- | --- |
| `androidx.work` | **2.10.5** (was 2.9.0) | **Done.** 2.10.x fixes the Doze/foreground bugs that hit a 15-minute sync; same API, `hilt-work` 1.2.0 unchanged. 2.11 raises minSdk and changes more — a separate step. |
| `androidx.security:security-crypto` | 1.1.0-alpha06 | **Read-only since SEC-5** — it opens the pre-SEC-5 store once to migrate it and writes nothing. Remove, don't bump. |
| `play-services-auth` | 21.2.0, deprecated | **Left.** Not a version bump: `CredentialManagerService` still calls `GoogleSignIn`/`GoogleSignInClient` for the Calendar scope, so dropping it means moving that flow to `AuthorizationClient` — a sign-in change only a device can judge. Both it and Credential Manager stay in the graph until then. |
| `google-api-services-calendar` | removed (was `v3-rev20220715`) | **Removed** with `google-api-client-android` in MON-24 phase 2 (Task 5): the one call, `events.list`, is made on Ktor from `:shared-data`. Before that: **Tried and reverted** (September 2026, PR #101). Maven Central was reachable: the current revision (`v3-rev20260708-2.0.0`) needs `google-api-client` **2.7.2**, and moving `google-api-client-android` there with it compiled — but the 2.7 line brings `google-auth-library` (two JARs with the same `META-INF/INDEX.LIST`), full `protobuf-java` and `google-http-client` 1.45, and R8 then failed on `io.grpc.InternalGlobalInterceptors`, referenced from `grpc-core`: the Calendar client's dependencies had moved part of the gRPC family Firestore runs on. A `-dontwarn` would turn that into a runtime failure in Firestore's channel. The bump needs the gRPC and protobuf families pinned to what the Firebase BoM resolves (or the Calendar client's transitive auth/protobuf excluded) and a device run of sync *and* one Calendar import and export — not a blind move. |
| Firebase Android BoM | **34.4.0** (was 33.7.0 with `-ktx` artifacts) | **Done** (September 2026, audit L-2). 34.0.0 removed the `-ktx` modules; the seven artifacts now name the main modules, whose packages every import already used. `kotlinx-coroutines-play-services` (`Task.await()`) is declared rather than inherited. A version contemporary with the rest of the toolchain, not the newest 34.x — move it with `./gradlew :app:dependencies` on a machine that reaches Google Maven. Sign-in, sync, a push and a photo upload are a device check (`DEVICE-CHECKLIST.md` §2.2). |
| `firebase-functions` / `firebase-admin` (Node) | firebase-functions **^6.6.0** (was ^4.5.0, lockfile 4.9.0), firebase-admin **^13.10.0** (was ^12.0.0, lockfile 12.7.0); gen-1 API through `firebase-functions/v1` | **Done** (September 2026, audit L-3). 4.x's peer range stopped at firebase-admin 12; 6.1.1 is the first to admit 13. `index.js` now requires `firebase-functions/v1`, the same gen-1 API — no function changed how it is declared. Functions (459), rules (807) and web (22) suites and the e2e pairing smoke pass on the emulators; a `firebase deploy --only functions` is still what proves it live. Left: the 9 moderate `uuid` advisories under `google-gax`/`gaxios`/`teeny-request`, which only firebase-admin 14 clears; firebase-functions 7 / the v2 API (redeploys every function as gen 2); ESLint 8 → 9 (flat config). |

*(`retrofit` left the graph with the AI subsystem — MON-7.)*

### CQ-18 · P3 · S · Cross-time-zone chat was implemented but never verified on two devices

**Where:** 💻 yours — two phones, two zones — **for the rendered half only** (September 2026).

Epoch-millis message times are covered by unit tests that drive two zones explicitly
(`ChatReadStateTimeZoneTest`) plus a 12→13 migration test. The **two-phone acceptance run** — set
one phone 2–3 hours apart, send, confirm unread counts, badge clearing and READ ticks — was
deferred, not run. Everything else in that acceptance round passed on real devices.

**Partly covered by CI since September 2026.** The `e2e` job ("Android — two parents on the
Firebase emulators") runs two accounts in one Android process against the Auth, Firestore and
Functions emulators, with the real rules and the production `MessageRepositoryImpl` on each side.
`TwoParentChatTest` puts one parent at UTC+14 and the other at UTC−11 — further apart than the
checklist asks — and asserts that the message arrives unread, that the Room count the badge reads
is 1 and drops to 0 on `markRead`, and that the sender's `ChatReadState.statusFor` reaches DELIVERED
and then READ. What remains for two phones: the badge and ticks **as drawn**, the time **as
displayed** in each zone, the order of alternately sent messages on screen, and the push that makes
the other phone look — FCM has no emulator.

### CQ-19 · **DONE** · Deleting a child or a pet removed the document outright

`ChildInfoRepositoryImpl.deleteChildInfo` and `PetRepositoryImpl.deletePet` both called the data
source's `.delete()` and both discarded the `Result` — exactly what **CQ-3**'s tombstone rule exists
to prevent. Two consequences: the co-parent's phone never learned of the deletion (nothing
reconciles by absence, correctly), so the record stayed on their device forever; and a refused or
offline remote delete left the local row gone and the document alive, so the next download
re-inserted it.

Pre-existing and systemic across both record types — the multi-child work only made the child half
*reachable*, by putting a Delete action on the editor where before there was none.

Fixed with the treatment `data/sync/Tombstone.kt` already defined, Room schema 32, and no rule
widened: tombstoning turns a `delete` into an `update`, and both collections already admitted the
creator and their co-parent as writers (pinned in `deletion-tombstones.test.js`, including that a
tombstoned record stays *readable* — a deletion nobody may read is a deletion nobody is told
about). Three things that were not obvious going in:

- **`child_info` is synced in two places** — the repository's `pullOnce` *and* `SyncService` — so
  the outbox split had to be made twice. Sending a pending tombstone through `upsertChildInfo`,
  which is a `set()`, would rewrite the document from a row that exists only to record its own
  deletion, wiping the tombstone and resurrecting the child on both phones.
- **`getChildInfoById`/`getPetById` deliberately still return a tombstoned row**, mirroring
  `EventDao.getEventById`. The sync path needs "there is a row this device has deleted" and "there
  is no such row" to be opposite answers; a user's question is filtered at the repository boundary.
- **The hard-delete methods on both Firestore data sources were removed**, not left beside the
  tombstone writers. Neither had a caller left, and a `.delete()` sitting next to a `tombstone()`
  is a trap — unlike `FirestoreEventDataSource.deleteEvent`, which keeps exactly one legitimate
  caller (an event turned private has to leave Firestore with no trace).

The 90-day server sweep now covers all four collections. `budgets` and `change_requests` still
delete by other means, and the two halves must be added together: a collection in the sweep list
with no client writing tombstones sweeps nothing, and a client writing them into an unlisted
collection keeps them for ever.

### CQ-20 · **DONE** · A change request said "Sent" whether or not it left the phone

`ChangeRequestRepositoryImpl.publish` catches everything and returns, leaving
`syncedToFirestore = false` for the outbox to retry, and `RequestChangeViewModel` set `Sent`
either way. The flag reached the domain model and **no** screen read it, so there was no way to
tell a request the co-parent has from one sitting in Room.

The request card's status chip now says **Queued**, with the clock icon `MessagesList` already
uses for a message that has not left, so the two surfaces say "not delivered" the same way. The
rule is `!syncedToFirestore` alone, and it is unambiguous: a request mirrored down from the
co-parent is always written back marked synced, so only this device's own writes can be unsynced.
That also covers a *reply* made offline — accepting an incoming request while disconnected shows
Queued rather than "Accepted", which is the honest report of what the co-parent knows.

The state that lied is renamed `Saved`: the screen pops on it whether or not the write landed, so
the honest report of what happened is the chip, not the state's name.

### CQ-21 · **PARTLY DONE** · P2 · M · The notification audit of 9 November 2026

The owner's 30-minute event reminder arrived 25 minutes before the event. The cause was the
mechanism, not the arithmetic: a reminder was WorkManager work, a JobScheduler job that Doze and app
standby hold back. Reminders are exact alarms now (`USE_EXACT_ALARM`, CLAUDE.md item 9), re-armed
after a reboot, an update and a clock or zone change; the alarm's instant is resolved for the
reminder's own date, which also fixes an hour's error across a daylight-saving change. A new event
opens with a one-hour reminder (owner decision). The same pass fixed four push defects (CLAUDE.md
item 15): chat cards were pushed in English, cards with a push type of their own reached the reader
twice, every chat push shared one tray id, and the sync pushed "created" for every row it carried
up, edits and answers included; a request or child support reminder counted as given while
notifications were off.

**Open, found by the audit and not fixed here:**

- **One push token per account.** `users/{uid}.fcmToken` holds one device. With a phone and a
  tablet only the device last opened gets pushes, and signing out on one deletes the field even
  when it holds the other's token (`FcmService.unregisterToken`). Fix: a map of tokens, deleted by
  the device's own token, compared with the server's value rather than Room's. Server and client.
- **A private event's reminder does not come back after sign-out and sign-in.** Sign-out cancels
  every reminder; shared events are re-armed when the next full sync downloads them, private ones
  never are. Fix: re-arm every own event with a reminder from Room after sign-in.
- **Sign-out race.** `AuthStateViewModel.signOut` awaits `unregisterToken` (network) before
  `cancelAll`; a sync running in that window can re-arm reminders after it. Fix: cancel first,
  or stop the sync before.
- **No FCM time-to-live.** The default is 28 days, so a request's push delivered days late shows an
  "Answer by" already past. Fix: a TTL per type in `buildFcmMessage`.
- **`guest_accepted` has no wording on the phone**, so a high-priority push ends in no notification,
  which Android may count against the app. Fix: word it, or stop sending it.
- **No `onDeletedMessages`.** When FCM drops a device's backlog, no sync is triggered. Fix: override
  it in `CoPlanlyMessagingService` to request a sync.
- **The device half.** `docs/DEVICE-CHECKLIST.md` §3.23 (exact, after a reboot, after a zone change,
  the upgrade from WorkManager) and the Play Console's exact-alarm declaration (`DATA-SAFETY.md`).

---

## 6. [UX] Design and usability

The theme layer is genuinely good: contrast documented pair by pair, `ParentColors` solving the
fill-versus-text problem properly, Settings and the month grid exemplary. The gap is between that
layer and the screens.

### UX-8 · **DONE** · P3 · S · Two surfaces colour a chip from two different sources

**Where:** ☁️ cloud.

The loud half was fixed first: "whose day is it" is its own line at `titleMedium` in that parent's
colour through `ParentColors.text`, rather than a 12sp grey suffix on the date.

**Done (owner decision 2026-09-30: colour = whose event).** An event's colour means whose event it
is (`Event.parentOwner`) on every surface: the calendar's chips, the today card's bar
(`DayAgendaCard`) and Home's week, whose node used to colour from `entry.dayParent ?:
event.parentOwner`. Whose day it is is shown by the cell background on the grid and as words
elsewhere (the today card's line, the week row's "… · Alex's day"), never by an event's colour.

### UX-9 · **DONE** · P2 · M · Five different empty-state anatomies

**Where:** ☁️ cloud.

**Done (September 2026).** One composable, `EmptyState` in `presentation/common/DesignSystem.kt`:
an icon on a tonal disc, a title, an optional description and an optional primary action. It takes
a `modifier` (every caller now passes its Scaffold padding), and it scrolls when its height is
bounded and it does not fit, so it no longer clips at large font scales; inside a parent that
already scrolls it wraps instead. Every variant below renders through it — Contacts, ChildInfo
(and the child-detail "record no longer exists" state, which now has its own sentence), Pets,
Friends, Home's week and recent-changes cards, Conversations, the message thread, Budgets,
Expenses and EventList. `AnimatedEmptyState` is deleted, and with it the only use of
`lottie-compose` and `res/raw/empty_state_animation.json` — whose Lottie file had **no layers**,
so the "animation" was a 200 dp blank square above every empty state. **Contacts** now offers "Add
a contact", which opens the children's list (a contact lives on a child's record, and
`ContactsViewModel` never writes); **Home's empty week** offers "Add event". Not yet seen on a
device, including the pets-only family, for whom Contacts' action lands on an empty child list.

What it replaced:

`AnimatedEmptyState` in five places, plus bespoke variants in Contacts, ChildInfo, Pets, Friends and
Home — Home's being the `Card { Text }` pattern the August refresh explicitly outlawed. The previous
design review asked for consolidation to one; the count went from two to five.

**Contacts matters most**: an emergency surface, first on Home, and empty it offers two grey
sentences and no action. Separately, `AnimatedEmptyState` takes no `modifier` and hardcodes
`fillMaxSize().padding(32)`, so `Scaffold` padding does not apply and content renders under the top
bar in `ConversationsScreen` and `BudgetScreen`; it also does not scroll, so it clips at large font
scales. Audit §9.12.

### UX-12 · **DONE** · P2 · S · Clerical English success messages

**Where:** ☁️ cloud. Blocked behind **CQ-14** for the ViewModel-side strings.

**Done with CQ-14.** `EventUiState.OperationSuccess` carries an `EventOperation`, not a sentence, and
`CalendarScreen` offers Undo on `EventOperation.RESCHEDULED` (`EventViewModelTest` pins it). None of
the seven "… successfully" literals was ever rendered — they existed only to be compared — so no
string replaced them.

"Event created successfully", "Event rescheduled" and friends are still English literals — and
`CalendarScreen` **branches on the literal** `"Event rescheduled"`, so localising that string
silently removes the undo snackbar. Fix the branch first, then the strings.

### UX-13 · P3 · M · Light theme is unverifiable rather than incomplete

**Where:** 👁 cloud writes the previews and the theme fix; only a device shows the flash.

**Reviewable from CI (September 2026).** The `screenshots` job (Roborazzi on Robolectric's native
graphics, `app/src/test/java/com/coparently/app/screenshots`) records Home's four cards, the month
grid with every `DayCellFills` layer, the calendar banners, a Settings group, `EmptyState`, the
Expenses summary header, a chat thread, the event preview, the consent screen and the family
switcher chip — each in light **and** dark, across the five languages, at 1.0× and 1.5× text, and
in the default and a purple/orange palette (112 images; `ScreenshotVariants` documents which
combinations). The artefact carries an `index.html` gallery. So "does the light theme render
right" is answered on every Android pull request without a phone, and so are two neighbours:
translations that clip at large text, and a surface the chosen palette does not reach (UX-15).
**It verifies (September 2026).** Baselines are committed in `app/src/test/screenshots/` and are
recorded only by the Regenerate workflow (`recordRoborazziDebug`, same runner image as CI, because
Robolectric's native renderer is pixel-stable per platform and font set, not across them). The
job runs `verifyRoborazziDebug` whenever that directory holds images — falling back to record,
with a notice, until the first Regenerate run has committed them — and on a mismatch uploads
`screenshot-diffs` (Roborazzi's `_compare.png` per image), marks those cards "changed" in the
gallery, and lists them in the PR comment. An intended UI change is accepted by re-running
Regenerate on the branch, which commits the new baselines as a visible diff. What stays on the
device is the window before Compose's first frame.

**Cloud half done (September 2026).** `Theme.CoPlanly` is now `Theme.AppCompat.DayNight.NoActionBar`
(still AppCompat, as per-app locales require) with `android:windowBackground` =
`@color/window_background`, which `values-night/colors.xml` overrides with `DarkBackground`. It
follows the *system* night mode: the in-app choice lives in Compose and is not known before the
first frame. Previews: `PreviewWrapper` defaulted `darkTheme` to `false`, so **every "Dark Mode"
preview in the project rendered the light theme** — it now follows the preview's `uiMode`.
New `@LightDarkPreviews` cover a piece of each main screen that previews without a ViewModel:
`SectionGroup`/`SectionRow`/`PillChip` and `EmptyState` (Settings, Home, Chat, Expenses),
`DayAgendaCard` (Calendar and Home), `HandoverHero` and `StatTiles` (Home), `ChatThreadHeader`
(Chat), beside the existing `ExpenseSummaryHeader` and `CalendarHeader`. detekt's
`UnusedPrivateMember` now ignores `@Preview`/`@LightDarkPreviews` functions, which it used to
report as unused. **Left for a device:** whether the dark cold start still flashes.

`LightColorScheme` is complete and correct and the setting works — but there are six
`LightDarkPreviews` across 148 UI files, two of them on dead components, and **none on any of the
six main screens**. There is no `values-night/`, and `themes.xml` uses an AppCompat *Light* parent
regardless of theme, so a cold start in dark mode flashes a white window before Compose draws.
Audit §9.15.

### UX-14 · **DONE** · P3 · S · Four different brand purples

**Where:** ☁️ cloud; the launcher icon wants a glance on a device.

**Done (September 2026).** `CoPlanlyColors.BrandPrimary` `#4F46E5` — the light theme's `primary` —
is the one brand colour and its source of truth. `@color/brand_primary` (system splash) now holds
the same value, `@color/ic_launcher_background` aliases it, the launcher background drawable is a
flat fill of it instead of the `#6750A4 → #4F46E5` gradient, and the Compose splash draws it flat
instead of the same gradient. XML cannot read a Kotlin constant, so `Color.kt` and `colors.xml`
each say the other must match. The dark theme's `#C2C1FF` primary is the same hue at a light tone,
not a second brand colour. Not seen on a device: the launcher icon and the splash hand-off.

`brand_primary` `#6750A4` (system splash), `BrandPrimary` `#4F46E5` (Compose), launcher background
`#6200EE`, and a splash gradient between the first two. Icon, system splash, Compose splash and app
do not agree. Audit §9.16.

### UX-15 · **DONE** · Thread the chosen palette into `ParentColors` (was P1 · M)

**Where:** ☁️ cloud wrote it; 👁 a device with two parents who picked two non-default colours is
the acceptance check — nothing has seen it rendered yet.

**What shipped (September 2026).** One `CompositionLocal`, provided once:

- `LocalParentPalette` (`theme/ParentColors.kt`, `staticCompositionLocalOf`, default
  `ParentPalette.Default`) is provided in `MainActivity` beside `LocalGoogleSignInCallback`, from
  a new Activity-scoped `ParentPaletteViewModel` that maps `ParentsSource.observe()` to
  `Parents.palette`. It is collected with `collectAsStateWithLifecycle`, so the shared
  `ParentsSource` upstream still stops in the background. No new Firestore listener: it is the
  same shared flow every `parents`-exposing ViewModel already subscribes to.
- `ParentColors.fill`, `container` and `text` became `@Composable @ReadOnlyComposable` and take
  `palette = LocalParentPalette.current` as their default, so the existing calls picked the
  palette up with no change and no screen threads a parameter (no detekt `LongParameterList`
  churn either). Every call site was already in composable scope.
- Every raw `CoPlanlyColors.MomPink`/`DadBlue` outside `theme/` is gone: `MonthView` (custody
  wash, handover triangle, proposal preview, event dots), `DayWeekView` (hour-cell wash, proposal
  preview, event block fill/border/accent, the custody band), `AddEditEventScreen` (owner cards),
  `EventPreviewSheet`, `EventListScreen` (the parent line was raw pink *as text* — now
  `ParentColors.text`), `CalendarFilters`, `ExpenseSummaryHeader`'s split bar and
  `CustodySetupScreen` (pattern grid, 14-day preview, legend, first-parent dot).
- **The week view's custody band label now clears AA.** It was white `labelSmall` on the full
  hue — 4.35:1 on pink. The band is drawn in the new `ParentColors.chipFill` (each choice's deep
  tone, ≥ 5.6:1 under white for all four) and the label colour comes from
  `ParentColors.onFill`, which picks black or white by WCAG contrast ratio so a future palette
  entry cannot silently fail. `ParentColorsTest` pins both, per choice.
- `PARENT_COLOUR_PICKER_ENABLED` and its two `if`s (Settings → Family, onboarding profile step)
  were removed; the picker shows.

Deliberately unchanged: the slot ids, the saturation rule (washes still go through `container`
at the custody alpha, dots and bars through `fill` at full strength), the weekend/holiday/friend
colours, and `DynamicTheme`'s use of the blue family as a *theme* colour. The Settings swatch
shows the parent's own stored choice rather than the collision-resolved palette, which is what
`ParentPalette.of` documents. Not done here: the white day numbers on `CustodySetupScreen`'s
14-day preview sit on the hue at 70% alpha and have the same AA question the band had.

*History:*

**September 2026 audit:** worse than this item said. No composable reads `ParentsSource.palette`,
so even the `ParentColors` calls take the default palette — the "My colour" picker changed nothing
anywhere. It is now **hidden** behind `PARENT_COLOUR_PICKER_ENABLED` (Settings and onboarding);
turn it on in the same change that threads the palette through. `docs/AUDIT-2026-09.md` §4.2
lists the sites.

*Original text:*

**Where:** ☁️ cloud.

Thirteen `ParentColors.*` calls against forty-four direct `MomPink`/`DadBlue` uses outside `theme/`.
Most are legitimate fills — but the rule exists so the decision lives in one place, and the place it
broke (parent hues as 8sp text on Custody Setup) is exactly where it was bypassed. Audit §9.17.
**Now larger than it was**: M-4 made the parent colour a *chosen* value rather than a slot-derived
one, so a direct `MomPink` reference is no longer merely a style violation — it draws the wrong
person's colour for anyone who picked purple or orange.

### UX-16 · **DONE** · Drag an event to reschedule it

**Where:** 👁 what is left is acceptance — nobody can tell whether a drag feels right without a thumb.

MVP 3's "time setting by dragging corners": drag the whole event by 15-minute steps, drag a corner
by single minutes. This line said it was open long after most of it had shipped; checked against
`presentation/calendar/DayWeekView.kt` (September 2026):

- **Move — was already there.** `EventChip` runs `detectDragGesturesAfterLongPress`: a long press
  lifts the block (haptic), the drag's vertical travel snaps to `MOVE_SNAP_MINUTES` (15) and its
  horizontal travel to whole day columns in week view, and the drop calls
  `EventViewModel.moveEvent` with a minute-of-day, which keeps the duration and offers Undo
  (`EventOperation.RESCHEDULED`). Dropping on the delete target deletes instead.
- **Nested in the pager — was already solved,** by the long press itself: until it fires, a
  horizontal swipe belongs to the `HorizontalPager` and pages the day or week; after it, the chip's
  handler consumes every change, so the pager never sees the drag. The resize handles consume from
  the first touch, and they are small pills at the block's top and bottom edges, so a swipe that
  starts anywhere else still pages.
- **Resize by the minute — the gap, now closed.** Both handles existed, with a live `HH:mm – HH:mm`
  badge over the block, but snapped to the same 15-minute grid as the move. They now step by
  `RESIZE_STEP_MINUTES` (1) — the precise gesture is the one for "pickup is at 15:40" — and never
  make an event shorter than `MIN_EVENT_MINUTES` (15): a corner dragged past the other one leaves a
  quarter-hour block instead of refusing the drop, as it used to. The badge shows exactly what the
  drop writes (`resizedStart`/`resizedEnd` serve both), and a drop that changes nothing writes
  nothing.

Left, deliberately: **Month view has no drag** — its cells carry dots, not blocks, and a dot has no
duration to move. Continuation slices of a multi-day or overnight event stay fixed, since which end
a drag on the middle day means is ambiguous. Acceptance on a device: whether one minute per dp (an hour
row is about 60 dp) is controllable under a thumb, or wants a coarser step on compact screens.

### UX-17 · **DONE** · A proposed split ratio could not be withdrawn, and the proposer was told nothing

`SplitRatioTransition.withdraw` existed and was unit-tested from the day the feature landed, and
**nothing called it** — so a parent who proposed 70/30 by mistake could only wait for the co-parent
to answer it. `ExpenseViewModel.pendingRatioProposal` even documented the missing half: "the
proposer sees theirs as a waiting state instead", which was not true of any state that existed.

Now it does. `FamilySettingsRepository.withdrawProposal()`, a `myPendingRatioProposal` mirror of
the existing flow, and a quieter waiting banner with one action.

Three decisions worth keeping. It lives on **Expenses, next to the co-parent's banner**, rather
than in Settings as this item first said — both halves of one conversation belong where the money
is. It is **not dismissible**: "Later" is meaningful for a question somebody else asked, but this
is the parent's own open question and the way out of it is an answer or a withdrawal. And it sends
**no push**: the other three answers announce a decision, a withdrawal decides nothing, and the
co-parent's banner is derived from the document — a type for it would cost the four places SEC-3
requires to agree, to announce that something stopped existing.

### UX-18 · **DONE** · A ratio agreed before pairing reached the pair silently

`publishCachedRatioIfMissing` wrote `family_settings/{pairId}` with no `notifyPartner`, so a parent
who set 70/30 in the wizard had it become the pair's agreement of record — priced onto every
expense from that moment — while the co-parent learned of it only by opening Settings.

`PushPayload.SPLIT_RATIO_AGREED`, the four places CLAUDE.md item 15 requires to agree, and ten
strings across five locales. Two things it does not do, both deliberate:

- **It does not route through `propose`**, which is the tempting one-line fix. An unanswered
  proposal leaves the pair splitting evenly, which is the exact bug `publishCachedRatioIfMissing`
  was written to end.
- **It carries no figure.** This item first proposed the wording "the split is now X/Y" — but the
  three sibling types state the rule already, and it holds here: a push naming a number a reader
  may act on puts it on a lock screen, written by the other side and unverifiable until the app is
  opened. The app is where the number, and the setting that changes it, actually are.

---

## 7. [MON] Monetisation and product

**There is no billing layer at all** — no Play Billing dependency, no purchase code, no entitlement
model, no paywall. Everything below assumes that gets built; **MON-1** is the decision that shapes
it, and it should be made before the code.

### MON-1 · **DECIDED 2026-09-30** · P0 · decision · Pricing, and who pays

**Where:** 💻 yours — it is a decision. Everything after it is cloud work.

**Revised (owner, 3 December 2026)**, superseding the price, the unit and the paid line below:
**149 CZK a month or 1,490 CZK a year**; one subscription is bought by a parent and covers **every
family that parent is in**; after the 14-day trial **reading, the chat and answering stay free and
creating or changing is paid** (a solo parent, a child's card and pets, and exporting an ended
family stay free); testers' families are free for as long as the owner keeps them on the comp list.
The design is `docs/superpowers/specs/2026-12-03-family-subscription-design.md`; MON-11 built it.

**Decided (owner, 30 September 2026):**

- **The unit is the family.** One subscription per `familyId`; both parents of that family get the
  paid features, whoever pays. A parent with a second family pays for it separately — the
  entitlement does not follow the payer across families.
- **129 CZK a month or 1,190 CZK a year**, one family subscription, the second parent free.
- **A 14-day trial that starts when both parents are linked**, not at install: a fortnightly
  pattern needs one full cycle before it is worth paying for.
- **Free for ever:** the calendar, custody schedule, swaps and proposals, chat, expenses with
  receipts and the balance, children, pets and contacts, a read-only calendar friend, all five
  languages, offline. **Paid:** the export and its verification, event history, the document vault,
  the Bakaláři import, professional access, and expense export with receipts.
- The closed test and its testers stay free; testers get the first year free after launch.

The analysis that led there follows; MON-11 builds it.

The audit's recommendation (§10.4), for a Czech-first launch:

- **99–149 CZK/month**, or **990–1,490 CZK/year.** 149 is the top of the "without thinking about
  it" band; 1,200 CZK/year is about 2.4% of one average monthly wage.
- **One subscription per family, the second parent free.** This is what the winning European
  products do (CoParently.de, 2houses, ParentDocket) and the opposite of the American per-parent
  model — which correlates with OurFamilyWizard's 2.5★ on Trustpilot (MON-2; the audit said 1.4) against 4.6★ in the stores,
  the signature of court-mandated use plus per-seat billing. There is a product reason as well as a
  market one: in a conflicted pair, **one** person will pay. Charging both loses both.
- **A free tier is not optional.** The product does nothing until *both* parents install it, so a
  paywall at the door kills the network effect that makes it work. Free should cover calendar and
  custody **completely**; charge for documentation and export.

**A wrinkle M-4 introduced:** a subscription is per *family*, and a person can now have two. Decide
whether an entitlement follows the payer across their families or is bought per relationship —
`familyId` makes either expressible, and getting it wrong after launch is a refund queue.

- [ ] Decide the price, the unit (family, not seat), and what free contains.
- [ ] Then build: Play Billing, an entitlement model, a paywall, restore-purchases, and the
      server-side check that a second parent inherits the family's entitlement. *(→ MON-11)*

### MON-2 · **CHECKED, FOUR LEFT** · P0 · S · Verify the market facts before acting on any of this

**Where:** ☁️ done as far as a cloud session can; 💻 what is left needs a phone, the justice.cz
register or a paid data source.

**Done 23 September 2026 — audit §10.10 is the record,** 29 rows, each with its source and what kind
of source it is, and §10 marks every fact inline. The pages themselves still could not be opened —
the egress policy refuses the Play Store, the App Store, app2us, the vendors and justice.cz alike —
so a "confirmed" means the primary page is in the search index saying so.

**The answer to §1 changes the Czech plan: app2us has an Android build.** It is on Google Play as
"app2us Family" (`com.app2us.family`), the vendor states iOS 15+ and Android 12+, and the App Store
"Rodina" listing the audit leaned on is an unrelated app with the same name. It is reported at
**149 CZK/month or 1,490 CZK/year** — exactly the top of MON-1's band — with a one-month trial and
no free tier, and its calendar splits care "with hourly precision". So "an Android-first Czech
product has a clear run" is gone; what is left of the gap is **the free tier**, five locales against
two, and the parenting plan (MON-5). That bears directly on MON-1.

Also corrected: OurFamilyWizard is 2.5★ on Trustpilot, not 1.4★ (MON-1's line below keeps its
shape, with the right number); AppClose is 4.6★ on Play, so "Android is underserved" holds for
TalkingParents and 2houses, not for the category; Custody X Change Bronze is $72/year ($144 is
Gold); alternating care reached 27.4% in 2024.

**Left:** confirm the app2us price on a phone (the index summary did not name its page); the
mediator count against the register; Czech ARPU (paywalled); the Facebook groups.

The original list, in order of how much each answer moves the plan (audit §10.7):

1. **app2us "Rodina": is there an Android build, and what does it cost in CZK?** This single answer
   changes the Czech strategy more than anything else found.
2. Custody X Change's price (sources disagreed: $72 vs $144/year for Bronze).
3. Fayr Premium's price; AppClose and 2houses Play ratings.
4. The registered family-mediator count, against the justice.cz register.
5. Czech mobile ARPU by country (only a global Android figure was available).
6. Current single-parent household numbers — the figure found (~175,700) is from 2015.
7. Czech Facebook groups: closed groups are not indexed and need manual search. *(yours)*

**Checked again 24 September 2026** (cloud session; every primary page still refused by the egress
policy — csu.gov.cz, mediace.justice.cz, amcr.cz, ceska-justice.cz, facebook.com — so "index" means
the page is in the search index stating the figure, not that it was opened).

**1. Family mediators.** The register reports **about 309 active registered mediators, 153 of them
seated in Prague** (next: Brno-město, 27) — mediace.justice.cz/mapa-sidel-zapsanych-mediatoru/
(index; the snapshot date is not shown). Česká justice (Aug 2025) puts the profession at "roughly
three hundred", with about a tenth suspended or ended in three years; older articles say ~400
(ceska-justice.cz/2025/08/prvni-setkani-u-mediatora-zdrazi-na-1000-korun-za-hodinu/, index). From
1 Jan 2026 the court-ordered first meeting pays 1,000 CZK/hour (was 400). **How many carry the
family-mediation specialisation is still not found.** The register has that field (a separate
exam, 5,000 CZK fee), but no index snippet counts it; the audit's "~25" stays unverified. No member
count was found for the Asociace mediátorů ČR. *So the mediator channel (MON-9) is roughly 300
people in total, half in Prague; the family subset needs the register's filter, opened on a machine.*

**2. Co-parenting app pricing** (§10.10 of `AUDIT-2026-08.md` already has AppClose, TalkingParents,
OFW, CXC, Fayr, Cozi; additions only):
- **app2us: 149 CZK/month, 1,490 CZK/year ("12 months for the price of 11")**, now attributed by
  the index to the app2us.cz home page — which resolves §10.10 row 4's missing attribution. Still
  worth one look on a phone before quoting it publicly.
- **2houses:** $169.99/year per family, one subscription covers both parents, 14-day trial
  (2houses.com/en/pricing, index); one secondary source (a competitor's blog) gives €5.99/month for
  Europe — the European price is still conflicting.
- **OurFamilyWizard Essentials:** $149.99/year **per parent** ($299.98 per family), agreeing with
  §10.10 row 17 (secondary).
- **Czech ARPU: still not found** — Statista's and Sensor Tower's country data are paywalled.

**3. Czech and Slovak Facebook communities.** No *group* on střídavá péče is indexed (closed groups
are not crawled — still manual). Public pages: "Klub svobodných matek" ~20,900 followers; "Unie
otců" ~2,400 likes; SK "Iniciatíva za vymazaných rodičov" 26,000+ likes; SK "Striedavá
starostlivosť" and "Otcovia.sk" with no count shown (all index). They are advocacy pages, and the
fathers' and mothers' camps are split — worth knowing before choosing where to announce.

**4. Czech demographics.**
- **2025: 21.2k divorces (+2%); 59.0% with at least one minor child (≈12.5k); at least 20.3k
  children affected** (csu.gov.cz/rychle-informace/pohyb-obyvatelstva-rok-2025, index).
- 2024: 20,796 divorces, **12,030 with minor children** (57.8%), 19.3k children, 1.60 children per
  divorce with children (csu.gov.cz, index).
- These count **marriages only**; unmarried parents (roughly half of Czech births) separate through
  the custody courts and are not in this figure, so the real yearly inflow is larger.
- **Care decisions (Ministry of Justice yearbook 2024, via secondary sites):** both parents
  (alternating/joint) **5.2% (2012) → 27.4% (2024)**; mother alone **86.6% → 64.5%**; 2022 was 71.4%
  mother, 20.2% alternating — which resolves §10.10 row 25 ("20.2%" is the 2022 figure). Since
  1 Jan 2026 (zákon 268/2025 Sb.) courts no longer name custody categories, so this series may stop
  being comparable after 2025.

**Still left (not doable from the cloud):** the family-mediator count via the register's filter;
app2us's price seen on a phone; Czech app ARPU (paid data); closed Facebook groups by manual search;
the unmarried-parents custody figure (likely in the justice yearbook's opatrovnické statistics).

### MON-3 · **SHIPPED, UNGATED** · P1 · M · Export to PDF/CSV — the first paid feature

**Where:** ☁️ built in the cloud after MON-4 was decided; 👁 the PDF has to be looked at on a device.

Willingness to pay concentrates on **documentation you can hand to a lawyer or a court**: an
immutable log of who changed what and when, handover punctuality, an expense ledger with receipts.
Audit §7.2.

**What ships.** Settings → Family → *Export the record*: a period, then a CSV or an A4 PDF, made on
the phone with no network (`android.graphics.pdf.PdfDocument`, no new dependency) and handed to the
share sheet through the existing `FileProvider`. It holds every saved revision of every calendar
entry that touches the period — its whole history, with the device time and the server's
`recordedAt`, both labelled — the chat thread, and the expenses. It says on its face what the owner
decided it is: *a record of what the parents recorded and wrote, not of what happened*. CLAUDE.md
item 26 has the invariants; `domain/export` is pure Kotlin and unit-tested, down to RFC 4180 and the
formula-injection guard.

**Ungated, on purpose.** MON-1 has not set a price, so there is no entitlement to check, and a
flag standing in for one would be the kind of gate this project has learned not to trust (REL-5).
**The paywall arrives with MON-11's entitlement layer**, and the export is the first thing it gates.
Until then the feature is free, which is also the honest way to learn whether anyone uses it.

**The parenting plan (MON-5) is in it** (September 2026, the slice this entry used to list first).
A checkbox on the export screen, on by default, adds a last section: every catalogue question in
catalogue order, each parent's answer under their name, and whether the two agree — derived by
`ParentingPlanComparison.statusOf`, the plan screen's own rule, so each parent must have ticked the
other's answer *as it reads now*. It is read from `parenting_plans/{familyId}` with `Source.SERVER`;
when that fails the section prints this phone's copy and says so, and the record's face carries the
incomplete line. A family with no plan gets "no parenting plan recorded". The section prints
`parenting_plan_disclaimer` (the wording is this project's, not the Ministry's form) and says it is
the plan as it stood at export time, not for the period, with each parent's last change. **Answers
under retired question ids are listed after the catalogue under a "no longer asked" heading**, by
id — the app keeps them (CLAUDE.md item 21), so the record does not quietly drop them.
`domain/export/RecordPlan.kt` builds it, `RecordPlanLayout` and `CommunicationRecordCsv` lay it out,
`data/export/ParentingPlanRecordSource` reads it; `RecordPlanTest` pins all three.

**Not in this version, and worth doing next:**

- **Handover punctuality** — `HandoverCalculator` knows the schedule; nothing records whether a
  handover happened, and inventing it would break the record's own claim. Needs a product decision
  about what "on time" is recorded as, and by whom.
- **Receipt photos** — the expense rows carry no image. Embedding them makes the PDF large and puts
  a third party's document in a file meant for a court; a link that only the pair can open is the
  likelier shape.
- **Change requests** — their before-image is already stored (design §2) and would read well beside
  the revision it led to.

### MON-4 · **DECIDED 2026-09-23** · P1 · M · Decide what a court-facing record guarantees — **prerequisite for MON-3**

**Where:** ☁️ cloud. The owner's three answers are in; what is left is one cloud item (below).

**`docs/DESIGN-court-record.md` is the paper, and §9 now carries the owner's answers:**

1. **A communication record, not a truth record.** The export lists what the two parents recorded
   and wrote in the app and when, and says on its face that it does not say whether any of it is
   true.
2. **Append-only: chat (already) and full event versioning.** The owner chose versions over the
   recommended edit trail — every saved revision of an event is kept whole, in its own immutable
   document. §4 records both shapes and why the trail lost.
3. **Clock: epoch millis on every compared field, plus a server-stamped `recordedAt` beside the
   device time on each revision.** The export prints both, labelled.

Two findings from writing the paper still stand and are worth keeping in view:

**The chat is already an unalterable record.** `firestore.rules` sets `allow delete: if false` on
`messages`, and update is two disjoint `hasOnly` branches — `isRead` alone, or a constrained
`conversationId` re-point. Content, sender, timestamp and attachments cannot be changed by either
parent. The activity feed rides the same collection. That guarantee is now **pinned** in
`firestore-tests/rules/event-versions.test.js`, so a rule edit that widens the `hasOnly` fails a
test instead of passing silently.

**Events were the weak half, and are now versioned.** `event_versions/{versionId}` holds one
document per create, update and delete of a non-private event — the event in its wire format,
`editorUid`, `deviceTimeMillis` and a `recordedAt` the rule pins to `request.time` — and the rule
allows `create` only. See CLAUDE.md item 25 for the invariants and the design doc §4 for why the
collection is top-level, why there is no stored revision number, and why a missing event does not
refuse a revision.

**Answer 3's last compared field — done (September 2026, schema 39).** `ConflictResolver` decided a
sync conflict on `Event.updatedAt`, a naive `LocalDateTime`; it now compares
`EventEntity.updatedAtMillis`, epoch millis, the way SEC-4 moved custody. `domain/events/EventTimestamp.kt`
is the one definition and says why, and four decisions are worth knowing before touching it:

- **The wire form is `CustodyTimestamp`'s**: `events.updatedAt` keeps its name and its ISO-string
  type, and only the zone it expresses changed, to UTC — **with no offset suffix**. An older build
  parses the field with `ISO_LOCAL_DATE_TIME`, which rejects `Z`, and its sync skips a document it
  cannot parse; an offset would have hidden every new event from a co-parent who has not updated. A
  legacy value is read as UTC, wrong by its writer's offset — irreducible, as for custody.
- **The instant is derived at the mapping boundary, not set at each save site.** Every save path
  already stamps `updatedAt = LocalDateTime.now()`; `EventRepositoryImpl.toEntity` and
  `toFirestoreMap` turn that into the instant in the phone's zone, so a new save path cannot forget
  it. The cost is the repeated hour when clocks go back (the earlier instant is chosen). The one
  path that builds a row without the domain model, the Google import, stamps `System.currentTimeMillis()`.
- **The domain model keeps its `LocalDateTime`**, now the *display* value: a downloaded event shows
  the instant in the viewer's zone. A legacy document therefore shows shifted by its writer's
  offset until it is next saved — once, and only on events nobody has edited since the upgrade.
- **`MIGRATION_38_39` reads the stored wall clock in the device's zone** (28→29's choice): the only
  rows ever compared are this device's unsynced edits, written here. Downloaded rows are read in
  the wrong zone, are never compared while synced, and are replaced on the next download.

**Children and pets followed (schema 40).** The finding this entry used to end on —
`ChildInfoEntity.updatedAt` naive and still compared by `resolveChildInfoConflict`, pets carrying
the same field — is closed the same way: `ChildInfoEntity`/`PetEntity.updatedAtMillis` (no default),
derived in `ChildInfoRepositoryImpl`/`PetRepositoryImpl.toEntity` from the wall clock each save
stamps, compared by `resolveChildInfoConflict`, and written as the same offset-free UTC text
through `EventTimestamp` by both repositories and by `SyncService`'s two child maps.
`MIGRATION_39_40` backfills both tables from the stored wall clock in the device's zone, as 38→39
did. Pets have no conflict comparison at all today (the pull overwrites after the upload); their
column exists so the two collections keep one wire form and any future comparison starts from the
instant. Needs `40.json` from the Regenerate workflow before its migration test can run.

**Older builds' edits — recorded by the server (September 2026).** The events rule still does not
*require* a revision beside each write — demanding it (`existsAfter`) would refuse every edit from a
co-parent on an older build. Instead `recordServerEventRevision` (`functions/event-revisions.js`)
runs on every `events/{eventId}` write and, when no phone recorded that write, records one from the
saved document: `srv_<eventId>_<commit time>`, `recordedBy: 'server'`, no device time, the editor
the document names. Writes are matched on a **write key** (`saved|<updatedAt>`,
`deleted|<deletedAtMillis>`) defined in `EventVersionDocument.writeKey` and the function alike; a
write that leaves the key unchanged (sweeps, backfills, re-uploads) is not recorded, nor is a
removed or private document. A phone's revision that lands after the server's wins in the export,
which prints a server revision labelled as the server's (`export_action_server_recorded`, five
locales). Clients may neither write `recordedBy` nor create a `srv_` id (rules tests). Design §11.

**What stays a limit:** a server revision proves that the document changed, to what, and when the
server saw it — not who changed it: `lastModifiedBy` is not pinned by the rule and not reliably set
on an edit, so an older build's edit can be attributed to the event's creator, and account deletion
erases it with whoever the document named. Closing that needs the app to be able to require an
update (design §8).

### MON-5 · **BUILT; THE OFFICIAL WORDING IS STILL OWED** · P1 · M · Digitise the official Rodičovský plán

**Where:** ☁️ the machinery is written; 💻 **one thing only you can supply — see the end.**

The Ministry of Justice publishes an official parenting-plan template
(`vyzivne.justice.cz/rodicovsky-plan`). In practice each parent fills it in separately and a mediator
or OSPOD compares the two to surface agreement and disagreement.

**What ships.** A parenting-plan screen off Settings: seven sections, fourteen questions, each
parent answering their own half, the two shown side by side, and a tick that turns two answers into
an agreement. `parenting_plans/{familyId}` holds both halves in maps keyed by uid, and
`firestore.rules` lets each parent write **their own key and nothing else** — the security model is
the feature, because a parent who could edit the other's half could put words in their mouth in a
document the two of them may hand to a court. Thirteen rules tests pin that, including the two ways
of getting it wrong that look like it works: writing into the other key, and smuggling your own key
in beside theirs.

**The one idea worth not undoing.** An agreement records **the wording** the other parent had, not
a flag on the question. A flag would go stale the moment either answer was edited, and neither
phone can clear the other's — a parent may only write their own half — so an agreement would keep
claiming two people had settled text that no longer exists. Comparing the stored text makes it
lapse by itself, on both devices, with no cross-write and nothing to clean up.

**What is still owed, and it is the half that makes this a moat.** The **official** wording could
not be obtained: `vyzivne.justice.cz`, `msp.gov.cz` and `edukace.cochem.cz` are all refused by the
egress policy the cloud sessions run under, and search results paraphrase the form rather than
reproduce it. So the fourteen questions are *this project's*, covering the areas § 858 of the
občanský zákoník names as parental responsibility plus the practical headings the Ministry's own
page lists — and the screen says so to the user, because a document that claims to be the Ministry's
form and is not would be design rule 8's forbidden promise in the one place it does real damage.

**To finish it:** put the form's text in front of a session — the PDF, or its sections pasted in.
Replacing the catalogue is a data edit: `ParentingPlanCatalogue` holds ids, the five
`parenting_plan_strings.xml` hold wording, `PlanStringsTest` fails the build if the two drift, and
stored answers keyed by an id that survives are untouched. Then, and only then, the disclaimer
comes out. Audit §10.6.

### MON-6b · **CONTACT WINDOWS DONE** · P2 · S · Contact afternoons on top of the whole days

**Where:** ☁️ done in a cloud session; 📱 the mixed-version check below needs two phones.

`CustodyModel` assigns each day of the cycle to exactly one parent (`momDayIndices`), so an
arrangement of the form "every second weekend **plus Wednesday afternoon**" — which is most Czech
contact orders, not an edge case — could only be entered by rounding the afternoon up to a whole
day or dropping it.

**Owner decision (September 2026): keep one parent per day, and overlay "contact windows".** A
window is `{cycle day, from, to, parent slot}` (`domain/custody/ContactWindow.kt`), repeating
with the cycle exactly like `momDayIndices`. `getCustodyFor` is **unchanged** — whose *day* it is
does not move for an afternoon, so the grid's colour, the handover walk, swaps and every build
already shipped keep their answer — and `CustodyModel.contactWindowsOn(date)` is the new question.
What it took, and the choices worth knowing:

- **Storage.** Room `custody_models.contactWindowsJson` (schema 36, `MIGRATION_35_36`, null =
  none) and the document's `contactWindows`, both as lists of `ContactWindowCodec` strings
  (`"9|15:00|19:00|dad"`) — never a Gson serialisation of the data class. The proposal sub-map
  carries its own list.
- **Older builds, and why a missing key is not "none".** An older build rewrites the whole
  document with `set()` and cannot carry a key it has never heard of. So: this build always writes
  the key on a pattern write (`[]` for none); a document *without* it is read as "written by an
  older build" and the mirror keeps this device's copy; and proposal/swap writes send the stored
  list back **verbatim** (`SharedCustody.contactWindowsWire`), because `firestore.rules` now
  refuses a proposal-only or swap write that *changes* `contactWindows` — a pattern change riding
  on a write whose banner is suppressed — while allowing one that **drops** it, which is exactly
  what an older co-parent's swap or proposal does. Cases in `custody-models.test.js`. A proposal
  sub-map with no list (an older proposer) keeps the agreed windows rather than removing them.
- **Equivalence and the diff see windows.** `isEquivalentTo` compares each date's windows by
  content, so a pairing conflict that differs only in the afternoons is shown, not silently
  settled; `CustodyPatternDiff.contactWindowsChanged` stops a windows-only proposal being described
  as "nothing on the calendar would change". `complemented` flips each window's slot with the days.
- **Setup.** A "Contact windows" section under every pattern type (weekday, every week or one
  week of the cycle, from/to via the existing `TimePickerDialog`, which parent). **The MON-6
  midweek toggle is left exactly as it was** — it is the whole-day-with-overnight shape, and no
  saved schedule is converted — and its warning now points to a contact window for the
  afternoon-only case instead of to `CUSTOM`, which could never express one.
- **Calendar.** Day and Week draw an hour band in the window parent's custody tint over the cell's
  own base (weekend grey survives inside it), with a full-hue edge — the saturation rule's two
  strengths of one hue. Month marks the day with a small corner triangle in the window parent's
  full hue, laid over everything else, so the weekend base, the band and the handover diagonal
  read as before; the hours are in the cell's description and one tap away in Day view. A window
  naming the parent who already has the day (the pattern's, or an accepted swap's) is not drawn.

- **Home's today card** (September 2026) lists the day's windows under the line that says whose
  day it is — "15:00–19:00 · contact with Alex", marker in the window parent's hue, name through
  `ParentNames`. The filter moved out of `CalendarScreen` into
  `CustodyResolver.contactWindowsResolver`, which the grid and `HomeViewModel` both call with their
  own custody lookup, so a window naming the day's own parent (or a parent an accepted swap gave the
  day to) is dropped in both places by one rule. `TodayAgenda.contactWindows` carries it; tests in
  `CustodyResolverTest`, `HomeWeekTest` and `HomeViewModelTest`.

**Left.** The mixed-version path — one phone on this build, one on an older one, a swap and a
proposal each way — is covered by the rules suite and the unit tests but has not been run on two
devices.

### MON-8 · **Bakaláři BUILT (September 2026), EduPage built behind a flag (November 2026)** · P2 · L · Bakaláři / EduPage school import

**Bakaláři is built** (owner decisions of 25 September 2026): the parent signs in on the phone,
which talks to the school's Bakaláři API v3 directly; the password is used once and never stored,
only the rotating refresh token, encrypted on the device. One connection is one child (Bakaláři
issues one login per child), and the parent chooses **explicitly** which child and which family it
feeds — which settles the "where does an import land" question below. It imports the school's
events for the child's class and the whole school, and for each school day of the next four weeks
one event from the first lesson's start to the last lesson's end, plus days without lessons the
calendar does not already draw; daily in the background and on "Update now"; never deleting by
absence (Bakaláři empties last year's events over the summer). Grades, homework and single lessons
are deliberately not imported. It was written against the API's published sample responses — **no
real account has been tried**; `DEVICE-CHECKLIST.md` §3.18 is the first contact. The research is
summarised in the PR; the legal side is in `docs/legal/` (privacy policy, P11a, DPIA R16).

**EduPage is built (November 2026) behind the `COPLANLY_EDUPAGE_IMPORT` release flag**, as the
second source behind a `SchoolSource` seam: owner decisions were to store the password encrypted on
the phone (EduPage has no refresh token), ids per child (`edupage|host|studentId|kind|key`), a
separate key prefix and a `task` kind for tests and homework; a second factor is "approve in EduPage,
try again". It was written against `edupage-api` 0.13.3's protocol description, so **nothing has been
recorded live**: `DEVICE-CHECKLIST.md` §3.36 is the first contact and replaces the inferred fixtures
with real ones; only then is the flag turned on in release. CLAUDE.md item 35 and `docs/legal/`
(P11b, DPIA R16) hold the rules. What follows is why it was open.

**EduPage was open until then**, deliberately. It has no API: every client reverse-engineers the web app
(an RPC login with a form fallback, captcha, two-factor, a `PHPSESSID` session with no refresh
token, `curentttGetData` for the timetable, timeline items for events, and a server-side
"switch child" for parents), and **not one captured response exists in any public source**. It is
built when someone supplies **one capture from a real parent account** — a timetable response, the
login's list of children, and one event timeline item, names redacted. EduPage's help also warns
users not to type their password into unofficial apps; decide, before building, whether to store
only the session (and ask for the password when it expires) — the recommended answer.

The original text of this item follows.


**Where:** ☁️ cloud for the parser and the mapping — but 💻 you have to supply one real export
file, or it is written blind.

MVP 3 listed it as **XL, Low**. It is the highest strategic item in the roadmap and mispriced. Every
Czech parent's school schedule lives in one of those two systems; an import that fills the calendar
on day one solves cold-start, is a local moat no US competitor will build, and is the most credible
reason to choose CoPlanly over a generic shared calendar. Document understanding makes the XL
estimate smaller than when the line was written. Audit §6.4, §7.3.

**And decide where an import lands**, which M-4 sharpened: Google Calendar imports became private
precisely to dissolve that question, but a *school* import is the opposite — it is about the child,
so it belongs to a family and must be shared. With two families on one account, "the selected one at
import time" is a footgun the first time somebody imports while looking at the wrong family.

**Settings already announces it, and that announcement has an expiry.** The Sync group carries an
inert row — muted, not tappable, captioned "not built yet", badged *Planned* — so that a Czech
parent opening Settings learns the app means to read their school's system, which is the first
question this product will be asked. It is not the affordance design rule 8 forbids, because it
promises nothing it cannot do and says so in words rather than by being greyed out.

**But it is a promise with a clock on it.** Whoever finishes this item turns that row into the real
import; whoever abandons the item deletes the row and its three strings in all five locales
(`settings_school_import_*`). A *Planned* badge still sitting in Settings a year from now is rule 8's
lie arriving slowly instead of at once, and it will be nobody's job unless it is written here.

### MON-9 · P2 · ongoing · Distribution: the channel is professional, not search

**Where:** 💻 yours — phone calls and meetings. A session can draft the material.

This audience does not search for the category — it is handed to them at a specific moment, by a
professional, during the worst month of their year. Audit §10.5.

- **Mediators.** A Czech court can order a first meeting with a registered mediator, up to three
  hours (§ 100(3) o.s.ř.) — a guaranteed moment with **both parents present at once**, the hardest
  thing to arrange in this market. One source puts registered *family* mediators at ~25, about half
  active; if that holds, the entire channel is coverable personally in a week.
- **Courts running Cochem practice** (Nový Jičín since 2016, Most since 2017).
- **OSPOD** offices at municipalities with extended competence.
- **NGOs and portals**: stridavka.cz (which already publishes a co-parenting tools roundup — a
  directly reachable placement), zustavamerodici.cz, APERIO, sancedetem.cz, Unie otců, Liga
  otevřených mužů.
- **The OFW playbook, localised**: free professional accounts with unlimited clients, plus promo
  codes to hand to families. Revenue-sharing with courts is neither available nor legally plausible
  in Czechia; free professional accounts are.

### MON-10 · **DONE** · Re-baseline the roadmap

This document is it. §2 is the re-baseline, and `MVP_phases.md` and `BACKLOG.md` were merged here so
there is one place to be behind rather than two.

### MON-11 · P2 · L · Payments (MVP 3)

**Where:** ☁️ cloud for the code; 💻 the Play merchant and tax setup is yours. Gated on **MON-1**.

Two different things travel under this word in the MVP plan, and they should not be built together:

- **The entitlement layer** — Play Billing, a paywall, restore-purchases, and the server-side check
  that the second parent inherits the family's entitlement. This is what MON-1 decides the shape of.
- **Parent-to-parent reimbursement** — actually moving money between two parents. **Onward closed on
  8 October 2024** built entirely on this. The balance is already computed per currency; the honest
  first version is an export and a payment link, not a payment rail.

**The first thing the entitlement layer gates is MON-3's export**, which ships ungated until then
(September 2026). Decide with MON-1 whether an export already made keeps working after a
subscription lapses — it should: the file is the parent's, and a record that vanished on
non-payment is the opposite of what it sells — and gate the *making* of a new one, in
`ExportViewModel.export`, behind a server-checked entitlement rather than a client flag.

### MON-12 · **SERVER HALF BUILT** · P3 · M · Intelligent suggestions (MVP 3)

**Where:** ☁️ cloud, and only behind **SEC-1**'s proxy — done for the server (September 2026);
📱 the client; 🔑 the owner's Google Cloud steps.

**Built (server, September 2026, owner decisions).** One callable, `aiAssist`
(`functions/ai-assist.js`, `europe-west3`), two tasks: a **reply suggestion** in the chat (the
thread's last 20 messages, attachment names only, one short neutral BIFF-style reply in the
caller's language, from the caller's side) and a **month summary** (3–5 sentences restating
figures the phone computed; no message text). The model is **Claude on Google Cloud Vertex AI in an
EU region** — the functions' service account, no key anywhere — chosen so the text stays in the EU
under the Google Cloud DPA the project already has. Gates: `AI_ENABLED` plus a configured model and
an `europe-…` region (`ai-disabled` otherwise), the caller's recorded consent
(`users/{uid}.aiConsent`, `AI_CONSENT_VERSION` 1), participant of a live pairing for a reply, a
daily quota in the closed `ai_usage/{uid}` (30 by default). Messages go in as inert, delimited data
(prompt injection from the other parent); nothing is stored or logged but uid, task, token counts
and latency. `CLAUDE.md` item 36 holds the invariants; `docs/legal/` P15 and DPIA R17–R19 the
reasoning.

**Left, in order:**
1. 📱 The Android client (the chat's template chip and a month card), behind a feature flag that
   is **off in release** until billing (MON-11) exists; the consent dialog writes `aiConsent`.
2. 🔑 The owner: enable Vertex AI and the Claude model in Model Garden in an EU region (check
   availability per region), grant `roles/aiplatform.user`, decide Vertex's data retention
   (prompt caching, abuse logging, zero data retention) and fill the policy's
   `{{AI_PROVIDER_RETENTION}}`, set `AI_ENABLED`/`AI_MODEL`/`AI_VERTEX_REGION`, deploy the function
   and the rules (`functions/README.md`, "AI assist").
3. ⚖️ Counsel: the Art. 6(1)(f) reading of the co-parent's messages and incidental Art. 9 data in
   them (ROPA P15, DPIA R17); whether the co-parent gets an in-app opt-out.
4. The tone check below is **not** part of this; it is still a separate decision.

MVP 3's "suggestions based on past schedules". Two roads, and only one needs a model at all:
patterns in the existing custody and event data are ordinary computation on-device, while anything
generative goes through the proxy with no key in the client.

If a model does return, the ranking from MON-7 stands: **tone check before sending** is what
competitors charge for everywhere (OFW's ToneMeter, TalkingParents' Sentiment Scanner,
CoParently.de's tone detector at €4.99). Two hard constraints, both non-negotiable: it must **never
block** sending, and the analysis must **never be stored** — a saved "your message was aggressive"
verdict is discoverable material in a custody dispute, which makes it a liability to the user rather
than a feature. Anything resembling emotion inference deserves a legal read under the EU AI Act
before launch.

### MON-13 · **TABLES, REGIONS AND SOURCED SCHOOL VACATIONS DONE** · P2 · M · Holidays by country — regional school breaks are left

**Where:** ☁️ done: the setting, the registry, five tables verified against a maintained dataset,
Germany's sixteen Länder, Slovakia's eight kraje, and school vacations for Slovakia (nationwide and
per kraj), Austria and every German Land from a second, pinned dataset. What remains is either data
nobody publishes in final form yet (Austria's per-Land breaks), data the dataset does not carry
(Slovakia's half-year day), or a product decision (Austria's patron-saint days). The grid marker for school vacations and the ODbL attribution
screen are done (September 2026, below).

MVP 1 asked for "holidays and vacations by country" and shipped one country. There was **no country
setting anywhere in the app** — no field, no picker, not even a constant — so `CalendarScreen`
called `CzechHolidays` directly and a German, Russian or Ukrainian family got Czech public holidays
on their grid, in an app that ships in five languages.

**Done: the country is now a stored, chosen fact.** `User.countryCode` (Room schema 33,
`NOT NULL DEFAULT 'CZ'`, so every existing account becomes Czechia and nobody's calendar changes),
a picker on the wizard's profile step beside the parent colour, a Settings row, and
`HolidayProvider` + `HolidayCountry` where the hardcoded call used to be. A country is stored
rather than "which holidays to show" because other features will want it — currency defaults,
which legal text applies, whether a school import is even available (MON-8).

**Deliberately per parent, not per family.** Two separated parents can live in two countries, and a
public holiday is a fact about where *you* are. This reverses what an earlier draft of this
document said, and the reversal has a cost worth stating: the school-vacation strips, which are
genuinely about the child's school, follow the viewer too. A per-family school calendar is the
honest fix and is part of what is left.

**Done (September 2026): the tables, from verified data.** In August the owner, offered a choice
between authoring the five tables from memory with a "needs a native check" marker and waiting
for verified data, chose to wait — a holiday table is a set of user-visible facts and a wrong date
is worse than no date. That decision is **superseded, not overruled**: its condition was met. An
independent, maintained dataset became obtainable — the Python `holidays` library (v0.105,
MIT, community-maintained, citing the legislation behind each rule) — and the tables were written
against it rather than from memory.

- **How it is verified.** The providers (`SlovakHolidays`, `GermanHolidays`, `AustrianHolidays`,
  `RussianHolidays`) are plain computed Kotlin with no runtime dependency, written as rule tables
  (`HolidayRule.kt`: ISO month-days and named Easter offsets from the shared
  `gregorianEasterSunday`). `tools/generate-holiday-fixture.py` writes the library's output for
  2020–2035 into `HolidayReferenceFixture.kt`, and `HolidayReferenceTest` compares every year —
  dates and both names — with what the providers produce. Re-run the script when bumping the
  library; a changed line is a law that changed or a library correction, and either way the
  provider changes with it.
- **Slovakia** — public holidays by year, which is exactly what memory would have got wrong:
  1 September off until 2023 (Act 530/2023), 17 November until 2024, and 8 May and 15 September
  working days in 2026 only (Act 261/2025). Only days off are drawn.
- **Germany** — the nine **nationwide** holidays, plus the chosen Land's own (below). A parent who
  has not named a state sees the nine; said in the KDoc, the same trade Czechia's
  district-dependent spring break makes.
- **Austria** — the thirteen nationwide holidays. Good Friday (Protestant-only until 2019), 24
  and 31 December and the Länder patron-saint days are bank holidays in the reference data and
  are not drawn.
- **Russia** — the fourteen statutory days of Labour Code art. 112. The annual transfer decree
  (bridge days, and the day in lieu of a holiday that fell on a weekend) is **not computable for a
  future year** and is not drawn; the library lists it per decreed year only, and the generator
  filters those rows out of the comparison with the reason written beside the filter.
- **Ukraine** — deliberately **no provider**. Under martial law (since 24 Feb 2022) public
  holidays are not days off, and the library returns none from 2023. Computing the pre-war list
  would draw days off nobody has; the picker now says *why* nothing is drawn
  (`HolidayCountry.holidaysSuspended` → `country_holidays_suspended`) instead of "not in the app
  yet", which was true of the app and false of the country. When martial law ends, add the table
  the law then describes.
- **The picker states coverage per country** (`HolidayCountry.coverage`, and `coverageIn(region)`
  since the school vacations below): holidays and school vacations (Czechia, Slovakia, Austria,
  and Germany *with* a Land), public holidays only (Germany without a Land, Russia), suspended
  (Ukraine), none (Other). It is derived from the calendar the grid would draw, so it cannot
  promise school vacations a provider does not return.
  The calendar filter's "Czech holidays" title became "Holidays" in all five locales.

**Done (September 2026): the region, for Germany.** `User.regionCode` (Room schema 35, nullable
with no default, so every existing account is "nationwide" and nobody's calendar changes) is an
ISO 3166-2 suffix, synced to `users/{uid}.regionCode` beside `countryCode` (`""` for none, so a
cleared region is cleared by the merge). `HolidayProvider.regions`/`forRegion` and
`HolidayLocation` carry it to the grid; `HolidayCountry.regionOrNull` drops a code that is not
the country's, and changing country clears it. The picker is a second chip row under the country
chips on the wizard's profile step, and a second Settings row ("State") with its own dialog —
both **only when the chosen country has regions**. The coverage note says which it draws:
nationwide only with a nudge to pick a state, or the state's days as well.
- **The data.** `GermanState` holds each Land's additions; `generate-holiday-fixture.py --regions`
  writes `HolidayRegionReferenceFixture.kt` (only the days each state *adds*, and the script
  refuses to write it if a state's list is not a superset of the nationwide one), and
  `HolidayReferenceTest` rebuilds every state's list 2020–2035 as nationwide + those days.
- **Left out on purpose**, and said in `GermanState`'s KDoc and the generator: the library's
  `catholic` category (Assumption Day in Bavaria, Corpus Christi in parts of Saxony and Thuringia
  — holidays only in Catholic-majority *municipalities*, which a state cannot identify), and
  **Augsburg**, which the library models as a pseudo-subdivision for a city holiday. Kept: Berlin's
  one-off anniversaries (2020, 2025, 2028) and Brandenburg's statutory Easter and Whit Sundays.
- **Austria has no region picker, deliberately.** The library returns **no** regional *public*
  holiday for any of its nine Länder; the patron-saint days (St. Leopold, St. Joseph, St. Florian,
  …) are in its `bank` category — school-free and many offices close, but not statutory days off.
  A state setting that changed nothing on the grid would be design rule 8's promise. **Owner call
  if wanted:** draw the patron day as a separate, labelled kind of day, which needs its own name on
  the grid rather than passing as a public holiday.

**Done (September 2026): school vacations outside Czechia, from a sourced dataset.** Not
computable — each ministry publishes them per school year — so they are dated tables
(`SchoolVacation.kt`: ISO dates and a `SchoolBreak` enum of names), and nothing was typed from
memory.
- **Source.** The official publishers (kmk.org, bmbwf.gv.at / bmb.gv.at, minedu.sk) and the
  aggregating APIs (ferien-api.de, openholidaysapi.org) are all blocked by the cloud session's
  egress policy. The OpenHolidays project's **data repository** on GitHub
  (`openpotato/openholidaysapi.data`, the source openholidaysapi.org serves; ODbL 1.0) is
  reachable, and is read at a pinned commit. A sample was cross-checked against the official
  pages through search-result excerpts before the tables were written: Bavaria 2025/26 (KMK
  Ferienkalender, km.bayern.de), Austria's 2025/26 semester and summer breaks (bmb.gv.at), and
  Slovakia's 2025/26 and 2026/27 periods (minedu.sk). All matched.
- **How it is verified.** `tools/generate-school-vacation-fixture.py` reads the pinned CSVs,
  applies the rules below, and writes `SchoolVacationReferenceFixture.kt`;
  `SchoolVacationReferenceTest` compares every period and both names of every calendar (Slovakia,
  Austria, the sixteen Länder) with it. The script exits on anything its rules did not
  anticipate — an unknown name, a regional row of an unknown kind, two overlapping periods — so
  a regeneration surfaces a decision instead of drawing it. Change a table by regenerating and
  reading the diff.
- **What is drawn.** Every period starting on or after 1 Sep 2025, up to whatever the dataset
  publishes — no extrapolation, so a later year simply has none:
  - **Germany, per Land only** (to summer 2030; Schleswig-Holstein to spring 2031). A parent who
    has not named a Land sees none, and the note now asks for a Land "to add its school vacations
    and its own public holidays". Each Land's own list, including its Land-wide single days
    (Buß- und Bettag in Bavaria, the day after Ascension, …). Mecklenburg-Western Pomerania's
    general schools only (not `MV-BBS`); Schleswig-Holstein's island exceptions dropped.
  - **Austria, the nationwide periods** (autumn 27–31 Oct, All Souls' Day, Christmas, Easter,
    Whitsun; to Christmas 2028/29).
  - **Slovakia, the nationwide periods** (autumn, Christmas, Easter, summer; to summer 2028),
    and **each kraj's spring week** once a kraj is chosen (below).
- **Where they show.** Day view's header label, and — since the marker below — the month grid.
  Week view still shows none.

**Done (September 2026): Slovakia's kraje.** The spring holidays (jarné prázdniny) are the one
part of the Slovak school calendar that is not nationwide: the ministry staggers them across the
eight kraje in three consecutive weeks (west: Bratislava, Nitra, Trnava; central: Banská Bystrica,
Žilina, Trenčín; east: Košice, Prešov), rotating the order each year. They are now drawn the way a
German Land's school vacations are — `SlovakHolidays.regions`/`forRegion`, no schema change
(`users.regionCode` already carries any country's ISO 3166-2 suffix).
- **The data.** The same OpenHolidays commit the other tables are pinned to (`a42b397`, which is
  still the dataset's `HEAD`, so no other fixture moved) carries every kraj's spring week for
  2025/26, 2026/27 and 2027/28, none of them `Provisional`, matching minedu.sk's 2025/26 dates
  (16 Feb–6 Mar 2026) that the generator's docstring already recorded. `SlovakRegion.kt` holds the
  eight kraje (the dataset's `sk/subdivisions.csv` codes: BC, BL, KI, NI, PV, TA, TC, ZI) and the
  nine weeks, written per week as the ministry publishes them; `SchoolBreak.JARNE_PRAZDNINY` is
  the name. No extrapolation: spring 2029 draws nothing until the ministry publishes it.
- **Verified.** `generate-school-vacation-fixture.py` now writes an `SK-<kraj>` key per kraj
  (nationwide periods plus that kraj's spring weeks) beside `SK`, and exits on a spring row naming
  a region it does not know; `SchoolVacationReferenceTest` holds all eight period by period and
  checks each kraj keeps every nationwide period and gains exactly one week a year. Public holidays
  do not vary by kraj (Act 241/1993 is national, and the `holidays` library has no Slovak
  subdivision), so the kraje have no `--regions` fixture; `HolidayReferenceTest` checks every
  kraj's public holidays equal the nationwide ones instead.
- **The picker.** The region row and chips now appear for **any** country with regions: the
  wording is per country (`CountryPicker.kt`'s `RegionWording` — "Region (kraj)"/"Kraj"/"Край"
  for Slovakia, "State"/"Bundesland" for Germany, a generic "Region" for a future third), and a
  region's name is looked up by country *and* code, because `NI` is Lower Saxony in Germany and
  Nitra in Slovakia. The kraje are named in Slovak (`translatable="false"`), the form a Slovak
  school letter uses. Slovakia without a kraj still says "public holidays and school vacations"
  (the nationwide periods are real) and now asks for a region to add the spring week; with one,
  it names the kraj whose spring holidays are shown.

**Done (September 2026): a school-vacation marker on the month grid.** The grid had none since the
month banner was removed for changing the grid's height mid-swipe, and before the banner the July
2026 design had removed a per-day **teal** strip for washing every cell of August. The marker
answers both: a **2 dp line along the bottom edge** of each vacation day, in the theme's `outline`
role, drawn over every fill and taking no height (`DayCellFill.schoolVacation`,
`DayCellFills.monthCell(isSchoolVacation)`, drawn in `MonthView`). Four decisions.
- **Neutral, not a hue.** Pink and blue are the parents, teal is now the calendar friend, grey is
  the weekend base, red the public holiday; the line adds no colour channel, and a line is not a
  tint, so the custody band keeps its full meaning underneath.
- **It crosses into the borrowed days**, at `ADJACENT_MONTH_TINT_SCALE`, like the custody band: a
  vacation is a run of days with nothing on it to act on, so it has none of the reasons the holiday
  tint has to stop at the month's edge.
- **A public holiday inside a break is still a vacation day.** `HolidayProvider.holidaysInRange`
  keys one entry per date with the holiday first, which would have broken the line on 24–26
  December; `HolidayProvider.schoolVacationDaysInRange` answers the question separately
  (`SchoolVacationDaysTest`).
- **The cell's spoken description** adds "School vacation" when the holiday's own name does not
  already say it (Christmas Eve inside the break), in all five locales.
  The Roborazzi month grid now shows it across the end of May into the borrowed June days.
  **Owner call on the look:** in Czechia every cell of July and August carries the line, which is
  the "per-day noise for a month-level fact" the teal strip was criticised for — at 2 dp in a
  neutral grey it should read as texture, and it is what lets the German and Austrian single days
  (Buß- und Bettag, All Souls') show at all, which a month banner could not. The device checklist
  (§3.4) asks for that judgement in light and dark.

**Done (September 2026): the ODbL attribution.** Settings → App → **Data sources and licences**
(`presentation/settings/DataSourcesScreen.kt`, a detail route) says the holiday data is built into
the app, attributes the school vacations as "Contains information from OpenHolidays API data,
which is made available under the Open Database License (ODbL) 1.0" with a row that opens the
licence, and names the Python `holidays` library (© Vacanza Team and contributors, MIT) that the
public-holiday tables are checked against — a courtesy rather than an obligation, since none of its
code or data ships. The notice list is data (`DataSources.notices`) held by `DataSourcesTest`. The
calendar and the country picker's coverage note do **not** repeat the source: ODbL asks for the
notice where a person would look for one, and a licence line under every country chip would be
noise on the one screen where a parent decides what their calendar shows. There is no general
open-source-licences screen in the app (no `oss-licenses` plugin); if one is added, this screen's
rows belong in it.

**Left.**
- **Austria's semester and summer breaks, per Land.** The dataset has final Land dates only for
  2025/26 and marks every later one `Provisional`; at least one provisional grouping (the 2027
  semester break) disagrees with bmb.gv.at's published 2026/27 list. So there is **no Austrian Land
  picker** — it would add only a past school year (design rule 8). When a source with final Land
  dates is reachable, add a regional table and the picker together.
- **Slovakia's half-year holiday.** The ministry's one-day **polročné prázdniny** is **not in the
  dataset** and is therefore missing, nationwide and in every kraj. (The spring holidays are done,
  per kraj — above.)
- **Austria's patron-saint days** — school-free in their Land, bank holidays for employees — are
  still not drawn at all; **owner call** above.
- **Russia** — school vacations are set per region or per school; none.
- **The data ends.** Each table runs out where its publisher stopped (SK 2028, AT early 2029,
  DE 2030/31). Regenerate the fixture from a newer commit before then; nothing warns the user
  when a year has no data.
- **ODbL share-alike.** Attribution is done (above). The licence's share-alike applies to a
  derived *database* made public, not to the app that displays one; the tables in the source tree
  are such a derivative only if the repository is published, and then they must stay under ODbL
  (`GermanSchoolVacations.kt` and the generator name the source and the licence).
- **Per viewer, not per child.** School vacations still follow the viewer's country (and Land),
  as the public holidays do. A per-family school calendar remains the honest fix for a child whose
  school is not where the viewing parent lives.

---

### Where to be stronger than the competition (September 2026)

`docs/COMPETITORS-2026-09.md` compares the app with AppClose feature by feature. Two gaps are
worth closing outright (**MON-14**, **MON-15**). The rest of this block is a bet: build where
AppClose is structurally weak rather than copy it. Its weak points:
- **per-parent billing** that turns a non-payer's account read-only;
- **US data residency**;
- **English and Spanish only**;
- **iOS/web reach we cannot match soon**;
- **an export whose trust rests on the vendor's affidavit**.

Each item below says which of those it answers.

**A principle for MON-1, not a feature: communication never goes read-only.** AppClose's
"Read-Only Mode" for a parent who does not pay is its most-cited complaint, and lawyers have
written advisories about it: a paywall that can stall a court-ordered channel is a liability. Whatever
MON-1 decides, messaging, the calendar and the custody schedule stay usable by both parents
regardless of who pays. The paid tier is documentation (export, verification, versions),
never the ability to talk.

### MON-14 · **BUILT, UNSEEN** · P1 · M · Seasonal schedule layers (summer, school holidays)

**Where:** ☁️ cloud; 📱 a look at the grid (`DEVICE-CHECKLIST.md` §3.11).

A base pattern plus **layers with a date range that override it**. AppClose's precedence is
holiday > summer > regular. In CZ/DE, summer care is routinely split differently from term time
(e.g. two blocks of two weeks each), and until this shipped the only way to enter that was day
overrides, one day at a time.

**What shipped (September 2026, schema 38).**

- **Domain** — `domain/custody/SeasonalLayer.kt`: `{id, name, fromDate, toDate (inclusive),
  patternDays, momDayIndices, startDate (the layer's own cycle anchor), contactWindows, priority}`,
  three presets (all with one parent, alternating weeks, split in half) and `SeasonalLayerCodec`.
  A layer is **not a second model**: it lives on `CustodyModel.seasonalLayers`, and
  `getCustodyFor(date)` answers from the highest-precedence layer covering the date, then the base
  pattern (`baseCustodyFor`). Precedence is `SeasonalLayer.PRECEDENCE`: priority, then the later
  start (the inner of two nested layers), then the id. Accepted swaps stay above everything —
  `CustodyResolver` is unchanged and still the one lookup. `contactWindowsOn(date)` answers from
  the deciding layer too (a layer replaces the whole pattern for its dates, afternoons included),
  and item 24's rule holds inside it. `complemented()` flips layers with the slots;
  `isEquivalentTo` compares them by outcome over their dates.
- **Wire form** — one string per layer,
  `L1;<id>;<priority>;<from>;<to>;<anchor>;<patternDays>;<slot-1 days>;<windows>;<name>`, the name
  percent-encoded, windows as `ContactWindowCodec` strings; `encodeAll` is canonical (sorted,
  de-duplicated). **An entry this build cannot read is kept verbatim** (`DecodedLayers.unreadable`,
  `CustodyModel.unreadableLayers`), decides nothing, and is written back unchanged — the
  `FamilyMemberRef.Unknown` rule, so an older build never erases a newer one's layer.
- **Room** — `custody_models.seasonalLayersJson` (nullable, null = none), `MIGRATION_37_38`, and
  `migration37To38_keepsThePatternAndAddsNoLayers`, which passes once the Regenerate workflow has
  exported `38.json` (requested in `.github/regenerate-request`; **not** hand-written).
- **Firestore** — `seasonalLayers` on the document and in the proposal sub-map, under item 24's
  three rules exactly: a missing key is an older build's write (the mirror keeps its copy), a
  pattern write always writes the key (`[]` for none), and proposal/swap writes carry the stored
  list verbatim (`SharedCustody.seasonalLayersWire`, `CustodyProposal.seasonalLayersWire`).
  `firestore.rules`' `seasonalLayersKeptOrDropped` refuses a proposal-only or swap write that
  changes the list and allows one that drops it; pinned by `custody-models.test.js`
  "seasonal layers (MON-14)". Saving the base pattern carries the agreed layers
  (`withActiveLayers`), so editing the fortnight never proposes deleting the summer.
- **Calendar feed** — `functions/calendar-feed.js` ports the codec and the precedence
  (`decodeSeasonalLayer`, `layerOn`); `functions/test/calendar-feed.test.js` and
  `SeasonalLayerTest` share the same fixture strings.
- **UI** — Custody setup → **Seasonal schedules** (`SeasonalScheduleSection`, a `SectionGroup`):
  each layer with its range and each parent's day count, an editor with name, range
  (`LocalDatePickerDialog`), the three presets or "keep as it is", and **Fill from school
  holidays** (`SchoolVacationSuggestions`: the parent's own calendar's upcoming breaks, widened
  over adjacent weekends and public holidays, single school-free days left out). Every change goes
  through `CustodyModelRepository.submitSeasonalLayers` → `submitPattern`: applied on an unpaired
  account or before the pair shares a schedule, otherwise **a proposal** the co-parent accepts —
  and refused while the co-parent's own proposal waits, rather than falling back to a local save.
  The proposal's description says "the seasonal schedules change too"
  (`CustodyPatternDiff.seasonalLayersChanged`), because a summer proposed in September moves no
  day in the compared weeks.

**Left, deliberately.**

- **No banner over the grid.** A per-month "Summer schedule" banner is the variable-height strip
  the calendar removed for school vacations (the note in `CalendarScreen` says why); the grid
  shows the layer through the custody band it already draws, with no new colour channel.
- The editor offers presets, not a second day grid; an unusual shape is several layers. A layer's
  own contact windows exist in the model, codec, rules and feed, but the editor does not yet add
  them.
- `priority` is stored and honoured but not exposed: nested layers resolve by the later start.
  MON-21 can set it when a plan proposes a holiday over a summer.
- School vacations outside Czechia come from MON-13's tables as they are, so suggestions follow
  what each country's table holds (Germany only with a Land).

### MON-15 · **SHIPPED ON `LIKE`; FTS MEASURED AND NOT ADOPTED** · P1 · S · Search in chat

**Where:** ☁️ cloud (done, September 2026); 📱 a look on a phone (§1).

Search over this device's Room copy of the thread. Results jump to the message in context. It
never queries Firestore: the mirror already holds the thread, and a server-side search would need
an index that exposes message text to a service. Local-only is also the privacy answer.

**What shipped, and why not FTS yet.** No schema change: another change held schema v37 at the
time, and an FTS table is a schema bump and a migration. So:
- `MessageDao.searchCandidates` is a `LIKE … ESCAPE '\'` over the existing `messages` table,
  bounded by the one conversation and by `messageType = 'TEXT'`. `ChatSearch.candidatePattern`
  escapes `%`, `_` and the escape character, and narrows the pattern only for a query of digits
  and punctuation ("15:00", "50%"). For anything with a letter in it the pattern is `%`, because
  SQLite's `LIKE` folds ASCII case and nothing else — it cannot find "čas" from "cas" or
  "Привет" from "привет", which is four of the five languages the app ships in.
- The decision is made in Kotlin (`domain/chat/ChatSearch`, over `TextFold`): lower-case with
  `Locale.ROOT`, NFD, combining marks dropped, so case and diacritics do not matter; the match is
  mapped back to the original text for the highlight. Pure, and pinned by `ChatSearchTest`.
- UI: a search action in the thread header (`ChatTopBar`), results in place of the thread
  (sender by name via `ParentNames`, time, a snippet with the match marked, at most 100 newest
  with a line saying so), empty and no-result states through `EmptyState`, a 300 ms debounce
  (`ChatSearchViewModel.SEARCH_DEBOUNCE_MS`). A tap widens the thread's window
  (`ChatWindow.reaching`, from a `COUNT(*)`) until the message is loaded, scrolls to it and
  highlights it for `Motion.HIGHLIGHT_HOLD_MS`.
- It searches **the selected family's conversation only** — the thread on screen, which follows
  `ChatPartnerSource` (M-8) — and closes itself if the thread changes under it.

**Known limits.** It searches what this phone holds: messages older than anything the mirror
ever brought down (a fresh install receives the newest 200) are not there to be found. Folding a
very long thread is linear work per query, off the main thread; see below for what to do if a
device shows that to be slow — it is not FTS.

**FTS4, measured and not adopted (September 2026).** The step this entry used to promise was a
`messages_fts` table as a faster prefilter in front of `ChatSearch`. It was tried against the one
property a prefilter must have — never drop a message the search would accept — and fails it
twice, measured on SQLite 3.45 with `unicode61`, `remove_diacritics` 1 and 2 alike:
- **FTS matches tokens and token prefixes; the search matches substrings.** "ick*" does not find
  "pickup", and a single-word query — the common case — can sit anywhere inside a word. Only the
  *last* word of a query that has a separator before it is guaranteed to start a token.
- **`unicode61` folds less than `TextFold`.** It removes Latin diacritics ("cas*" finds "čas") and
  folds Cyrillic case, but not "й"→"и", "ё"→"е" or "ї"→"і", which NFD-and-drop-marks does. Russian
  and Ukrainian queries typed without those marks — which is how many people type them — would lose
  messages. Passing the unfolded query instead fails the other direction.
So FTS could narrow the candidates only for a multi-word query whose last word is plain ASCII —
a sliver of the searches, in one of the five languages — at the cost of a schema bump, sync
triggers on every message write, and a second plaintext copy of every message in the database.
Not worth it: **no FTS table was added and no schema version was spent** (the version this was
planned as, v42, was not created). `ChatSearchTest` now pins the two behaviours a future
prefilter would have to keep (an infix match; "иогурт" finding "йогурт"). If a long thread is ever
measured to be slow, the correct shape is a column of `TextFold`ed text written with each message
(and backfilled by a migration) under the same `LIKE` — exact rather than a superset, still a full
scan of one conversation, and still a schema bump with its own Regenerate run. FTS5's `trigram`
tokenizer would handle infixes but shares `unicode61`'s fold, and Room cannot declare an FTS5
entity. Search in the export (MON-3) stays out of scope.

### MON-16 · **SHIPPED** · P1 · S · A verifiable export, without anybody's affidavit

**Where:** ☁️ built (functions + rules + client + `web/verify/`); 💻 three deploys; 👁 a PDF on a
device and a file through the hosted page. `docs/DESIGN-court-record.md` §10 is the design.

**Answers:** AppClose's "certified records" rest on the vendor's affidavit. This does the same job
with arithmetic.

**What ships.**
- `functions/export-receipts.js` behind three callables. `reserveExportRecordId` mints a 16-character
  Crockford base-32 record ID (80 random bits, nothing identifying in it) bound to the caller, the
  family, the period and the format **before the file is rendered** — the hash has to cover the ID
  it prints. `registerExportReceipt` records the SHA-256 of the file's exact bytes under it, once,
  at the server's time (MON-4's clock decision). `verifyExport` needs **no account**, is rate-limited
  per address with an instance cap, and answers by hash or by record ID with the receipt alone:
  registered at, period, format, size, and "one of the family's parents" — never a name, a uid or a
  family id. §10 gives the reasoning field by field.
- `export_receipts/{recordId}` is closed to every client in `firestore.rules`, pinned by
  `firestore-tests/rules/export-receipts.test.js`.
- The app reserves, renders with the ID, hashes, registers, and saves the bytes it hashed. The PDF
  prints the record ID and the verification address under the statement and in **every page's
  footer**; the CSV in its preamble. Offline — or if registration fails after a reservation — the
  file is rendered as **"Not registered — verification unavailable"** on its face and the screen
  says the same before the share sheet opens. No file ever names an ID the server holds no hash for
  (design item 8). The address is `BuildConfig.EXPORT_VERIFY_URL`, blank until hosted; blank omits
  the line.
- `web/verify/`: a self-contained page that hashes the file **in the browser** with `crypto.subtle`
  and calls `verifyExport` over plain HTTPS; the file never leaves the verifier's machine. A record
  ID can be looked up on its own, and entered beside a file to check the two belong together.
- Account deletion **scrubs** receipts rather than deleting them — `generatorUid` and `familyId`
  blanked, the hash kept — so erasing one parent does not un-verify the other's evidence; unused
  reservations are deleted. The privacy policy and the deletion page say so.
- The chat immutability pin DESIGN §4 called missing now covers both parents, every field, a
  smuggled rewrite, `set()`, delete and a stranger (`firestore-tests/rules/event-versions.test.js`).

**Not built:** a signature over the hash (a verifier trusts CoPlanly's register, as they would a
notary's; signing with a published key is the next step if a court asks), a sweep of reservations
that never received a hash (harmless, deleted with the account), and registering an offline export
after the fact (it would print a server time that is not when the file was made).

### MON-17 · **BUILT, UNSEEN ON AN IPHONE** · P1 · M · A calendar feed for a co-parent on an iPhone

**Where:** ☁️ cloud (functions); 📱 subscribing from an iPhone.

**Answers:** the iOS gap, the one that outweighs any single feature. An iPhone app was not planned
when this was written; it is now (MON-24, owner decision of 27 October 2026), after the Android
release, and this feed stays for Apple Calendar. A read-only **ICS subscription** lets an iPhone parent see the custody
days and shared events in Apple Calendar today. It is not a substitute for the app (no chat, no
changes), and the settings text must say exactly that (design item 8).

- An HTTPS function serves `text/calendar` for a **secret, revocable token** (random ≥128 bits,
  stored hashed, one per subscriber, revoked from Settings). The token is the whole
  authorisation, so it names one family and one subscriber and expires if unused.
- Content: custody days as all-day events titled with the parent's *name* (never Mom/Dad),
  contact windows as timed events, and non-private shared events. **Private events never**
  (item 3), tombstoned events never.
- Rate-limit it and cache per token. Calendar clients poll hourly, and the function must not fan
  out to Firestore per poll.

**What shipped (September 2026).**

- **Server** — `functions/index.js` (`createCalendarFeed`, `listCalendarFeeds`,
  `revokeCalendarFeed`, the `calendarFeed` HTTPS function, the daily `sweepIdleCalendarFeeds`)
  over `functions/calendar-feed.js`, which holds everything pure: the token, the RFC 5545 text
  (CRLF, folding at 75 octets without splitting a UTF-8 character, TEXT escaping, floating local
  times, all-day `VALUE=DATE` with an exclusive `DTEND`, stable UIDs) and the custody port.
  `calendar_feeds/{sha256(token)}` holds `feedId`, `familyId`, `familyMembers`, `ownerUid`,
  `locale`, `createdAtMillis`, `lastUsedAtMillis` — never the token. A separate random `feedId` is
  what the app lists and revokes by. Up to 10 live links per parent.
- **Serving** — `GET …/calendarFeed/<token>.ics`. A per-token rate limit (30 per 10 minutes, per
  instance) runs before any read; the record is read on every request so a revoke is immediate;
  the render (family, custody, events) is cached per token for 15 minutes per instance and sent
  with `Cache-Control: private, max-age=900`. Unknown, revoked, idle for 90 days and
  family-ended links all answer the same 404, and the last three are deleted. A family is live
  only while both profiles exist and name each other, so an unpair or an account deletion ends
  every link into it; `deleteAccountDataImpl` also deletes them outright.
- **Content** — 30 days back, 365 ahead. Custody as one all-day event per *run* of days with one
  parent (`TRANSP:TRANSPARENT`), titled with that parent's name from `users/{uid}.name` and the
  slot from `families/{id}.slots` (falling back to the profile's `role`); a pair still sharing a
  slot gets no custody layer and a calendar description saying why. Contact windows as timed
  events, decoded from the `ContactWindowCodec` strings and dropped when they name the day's own
  parent. Events: `familyId ==` the feed's family, created by one of its two parents, readable
  by the owner (creator or in `sharedWith`), **never `isPrivate`, never tombstoned**. Recurrence
  maps to `RRULE` (`daily`, `weekly`, `biweekly` → `INTERVAL=2`, `monthly`) with a floating
  `UNTIL`; an unknown pattern is its first occurrence, which is what the app shows. The few words
  the feed writes itself are in the creating parent's app language (five locales).
- **Rules** — `calendar_feeds` is `allow read, write: if false`, proved by
  `firestore-tests/rules/calendar-feeds.test.js` (owner, co-parent, stranger, list, update,
  delete, unauthenticated).
- **App** — Settings → Sync → "Calendar feed for iPhone and other calendars", shown only while the
  account is in a family. `CalendarFeedScreen` says what is included and what never is, creates a
  link and offers it **once** (share sheet with the `webcal://` form and the https one; copy puts
  the https form on the clipboard marked sensitive), lists the family's links with when a
  calendar last fetched them, and revokes with a confirmation. `CalendarFeedViewModelTest`.

**Known limits, deliberately not papered over.**

- Only events stamped with the family's `familyId` are served — the M-6 rule. An event uploaded
  before pairing carries `familyId: ""` until `backfillRecordFamilyIds` has run (REL-3), and is
  absent from the feed until then, exactly as it is from a calendar friend's view.
- A monthly event on the 29th–31st: RFC 5545 skips a month without that day, the app clamps it to
  the month's last day. Rare, and an iPhone reader sees one fewer occurrence rather than a wrong one.
- The cache and the rate limit are per function instance, not global: a brake on a runaway client
  and a saving on hourly polls, not a quota. After an unpair a warm instance can serve its cached
  render for up to 15 minutes before the next miss deletes the link.
- The default URL is `https://us-central1-<project>.cloudfunctions.net/calendarFeed/…`. Set
  `CALENDAR_FEED_BASE_URL` in `functions/.env` if the functions move region or a Hosting rewrite
  gives the feed a nicer address.

**The iPhone acceptance run** (📱, nobody has done it):

1. Deploy the functions and the rules (REL-3).
2. On the Android phone: Settings → Sync → Calendar feed → Create a link → Share → send it to the
   iPhone (Messages or Mail).
3. On the iPhone: tap the `webcal://` link → Subscribe. The calendar is named CoPlanly.
4. Check: custody bars span the right days and end on the day *before* the next handover; titles
   use names, never Mom/Dad; a contact window sits at its local time; a private event and a
   deleted event are absent; a weekly event with an end date stops on that date; Czech/German/
   Russian/Ukrainian titles appear when the link was made in that language.
5. Change an event on Android, wait for the iPhone to refresh (Settings → Calendar → Accounts →
   Subscribed Calendars → Fetch, or up to an hour): the change arrives.
6. Revoke the link on Android: the iPhone stops receiving updates (its next fetch gets a 404).

### MON-18 · **DONE (unseen on a device)** · P1 · M · Free, expiring access for a mediator or lawyer

**Where:** 👁 shipped; the device pass is `docs/DEVICE-CHECKLIST.md` §5.4, after the REL-3 deploys.

**What shipped (September 2026).** `professional_grants/{familyId}__{proUid}`, written only by a
fourth callable, `acceptProfessionalInvitation`; CLAUDE.md item 29 has the invariants.
In short:
- **Two consents to open, one to close.** The grant is born carrying the inviting parent's consent
  (`consents: {uid: epochMillis}`); the co-parent adds their own key from Settings → Family →
  Professionals, and `firestore.rules` lets each parent write **only their own key** (the nested
  `hasOnly` shape of item 21). Nothing is readable until the map holds both parents. Either parent
  deletes the grant alone.
- **Always expiring.** The invitation names the end; the rules refuse one more than 180 days out
  and the callable clamps to 180 days from redemption. The rule compares against `request.time`;
  `sweepLapsedProfessionalGrants` (06:00 UTC) removes the row afterwards. Unpair deletes the
  family's grants; account deletion deletes both directions.
- **One family, read-only, never chat.** `isProfessionalOf(familyId)` opens `events` (last
  disjunct, with the creator checked against `familyParents`, as for a friend),
  `parenting_plans/{familyId}` and `custody_models/{familyId}` — `get` only for the last two.
  Chat, messages, expenses, budgets, child and pet records, family settings, families and user
  profiles admit no professional; `professional-access.test.js` pins each one.
- **The professional's view is new, not the friend's.** The brief assumed a calendar friend
  already had a read-only calendar to reuse. It does not — a friend's app shows their grant and
  their profile, nothing else — so the professional gets a list-shaped agenda (four weeks at a
  time, whose day it is **named** rather than coloured, the family's shared events) and a
  read-only parenting plan with both halves side by side. Both read Firestore live and write
  nothing to Room: a professional's phone holds no copy of the family. *(October 2026: the friend's
  view was then built on the same pieces — `FriendCalendarScreen`, phase 2 of the tester feedback,
  §11 — and since then neither reader is shown an event still waiting for an answer or declined.)*
- **A push, server-only**: `professional_access_requested` to both parents when a code is
  redeemed. It says consent is being asked for, never that access began.

**Left, deliberately.** Exports "the parents choose to share" wait for MON-3/MON-16. A web
read-only view is still a later step. There is no in-app notice to the professional when the
second consent lands — their list updates live; a push would need a fifth server type. The grant's
copy of the parents' names and slots is taken at redemption and not refreshed.

The original brief:

**Answers:** AppClose Pro. Mediators are this product's distribution channel (MON-9), and a free
portal is how AppClose earns their recommendation.

A **professional grant** beside the calendar friend (item 16):
- central, family-scoped, **always expiring**, and granted by **both** parents: each parent's
  consent is a separate key, the same own-key-only shape as the parenting plan;
- read-only access to the calendar, the parenting plan and the exports the parents choose to
  share. **Never** the chat by default: a parent may attach an export instead.

No new portal app. The professional uses the same Android app, or the web export verification
(MON-16). A web read-only view is a later step.

### MON-19 · **SHIPPED** · P2 · S · A pause before sending

**Where:** ☁️ cloud (done, September 2026); 📱 a look on a phone (§1).

**Answers:** tone checks (Co-Parent Assist, ToneMeter) **without** a model, a key or a data
flow. A tone model remains MON-12, behind SEC-1's proxy and an EU AI Act review.

What shipped:
- **Settings → App → "Pause before sending"**, off by default, stored through
  `PreferencesRepository` (`PreferenceKeys.CHAT_PAUSE_BEFORE_SENDING`).
- **The hold** (`presentation/chat/SendHold`): a text message is held for
  `SendHold.PAUSE_SECONDS` (5) with a "Sending in N s…" line and Undo above the composer. The
  message exists nowhere else meanwhile — not in Room, not in the outbox — so Undo is real and
  returns the text to the composer (followed by anything typed since). A second send releases the
  first at once, keeping the order. `sendMessage` reads the setting afresh on each send (CLAUDE.md
  item 17). If the ViewModel is cleared mid-pause (a tab switch), the held text goes back to the
  draft store: it is found unsent in the composer rather than sent after it could no longer be
  undone.
- **The lexical hint** (`domain/chat/ToneCheck`): two or more all-caps words of four letters or
  more (one is as often an acronym — OSPOD), three or more `!`/`?` in a row, and words from a short,
  mild per-locale `chat_nudge_words` string array (an entry ending in `*` matches every ending,
  for the inflected languages). It is part of the same opt-in, shown as a quiet line over the
  composer while typing, computed during composition and dropped with the frame: **it never
  blocks the send button and nothing is stored, logged or sent.** The wording says what it
  counted, never a verdict, and nowhere calls itself "AI".

Left: a native speaker's read of each word list, and a look on a phone (§1).

### MON-20 · **BUILT, UNSEEN** · P2 · S · Holiday fairness at a glance

**Where:** ☁️ cloud; 📱 a look (`DEVICE-CHECKLIST.md` §3.11).

**Answers:** nothing a competitor ships. Over this year and the next: who has Christmas Eve,
Christmas Day, New Year's Day, Easter, the children's birthdays, each school break and each other
public holiday, and how many nights each parent has in total.

**What shipped (September 2026).** `domain/custody/HolidayFairness.kt` — a pure calculator over
`CustodyResolver.resolver`, so accepted swaps and MON-14 layers count exactly as the grid shows
them, and **contact windows are not nights** (item 24). Public holidays and school vacations come
from the parent's own `HolidayLocation`; birthdays from `child_info` dates of birth (29 February
falls on the 28th in a common year). Custody setup → **Holiday fairness**
(`HolidayFairnessCard`): a year switch, the nights line, one row per occasion naming the parent
(or each parent's day count for a range) through `ParentNames` and `ParentColors`, other public
holidays behind a toggle. **Read-only**: "Propose a change" opens the seasonal-schedule editor,
whose result is an ordinary proposal. Tests: `HolidayFairnessTest`, `SeasonalScheduleViewModelTest`.

Not done: Orthodox Christmas is not one of the fixed rows (Russia's table carries 7 January as a
public holiday, which the card lists), and the card reads this viewer's country — the same
per-viewer rule as the school-vacation strips (MON-13).

### MON-21 · **BUILT, UNSEEN; LIVE ONLY AFTER THE RULES DEPLOY** · P2 · M · From the parenting plan to the schedule

**Where:** ☁️ cloud (done) → 👁 two phones → 💻 `firebase deploy --only firestore:rules`.

**Answers:** the Czech parenting plan (MON-5) is a document today. When both parents have agreed
the plan's custody and holiday sections, offer to **propose** the matching schedule: a base
pattern and MON-14 layers, through the normal proposal and accept flow. The agreement already
records the exact wording (item 21), so the proposal can cite the answer it came from. Unique in
CZ, and a reason for a mediator to recommend the app.

**What shipped** (owner-approved design, September 2026; CLAUDE.md item 32 holds the invariants):

- **Which questions.** `PlanScheduleLink.SCHEDULE_QUESTIONS`: `care_weekday` opens the base-pattern
  editor; `holidays_school` and `holidays_special` open the seasonal-layer editor (MON-14).
  Not `care_handover` (a place and a driver, not whose day it is) nor `residence_*` (an address) —
  a schedule editor for an answer no schedule expresses would be design rule 8's empty promise.
- **When.** A **Propose as the schedule** row under the question, only when
  `ParentingPlanComparison.statusOf` says `AGREED`, only when paired, and not while the
  co-parent's own custody proposal waits for this parent — then the row stays, untappable, and
  says why (`CustodyProposalTransition.pendingFromCoParent`, the rule the seasonal section already
  applied, now shared).
- **The editor quotes, the parent builds.** The row navigates to Custody setup with the question
  id (`custody_setup?planQuestion=…`). A read-only **From your parenting plan** card quotes the
  question and the agreed wording (both wordings, labelled, when the two parents' texts differ);
  a holiday answer opens the seasonal-layer dialog by itself with the same card on top. **No free
  text is parsed into a pattern** — the answer is two people's words, not a format.
- **The proposal cites, and nothing else changes.** Saving goes through `submitPattern` /
  `submitSeasonalLayers` unchanged, so a paired family gets a proposal, never an overwrite. The
  only addition is the top-level `proposalPlanCitation` beside `proposal`:
  `"p1|<questionId>|<first 16 hex of SHA-256 of the agreed text>"` (`PlanCitationCodec`). The
  agreed text is both answers, sorted and joined — so either phone derives the same hash — and
  a single text when the two are identical.
- **The co-parent sees the source.** The proposal card in the inbox reads **From the parenting
  plan: <question>** while the plan still hashes to the citation, and **… which has changed since
  this was proposed** once either parent edits the answer (or the agreement lapses) — live. A
  missing key (an older build's proposal), an unreadable one, or an unknown question id shows
  nothing, never an error.
- **Rules** (`custody_models`): the key is in the proposal-only and swap `hasOnly` lists;
  `planCitationValid` bounds it (a string of at most 128 characters, only beside a `proposal`,
  put or changed only by that proposal's author) and `planCitationKeptOrDropped` keeps a swap from
  changing it while letting an older build drop it. Accept, decline and withdraw clear it with the
  proposal. 14 new cases in `firestore-tests/rules/custody-models.test.js`, all green.
- **Not affected:** the calendar feed (MON-17). `functions/calendar-feed.js` ports only the agreed
  pattern, layers and swaps — it never reads `proposal`, so it never reads the citation either.

- **Every surface that asks about the proposal names its source** (the second pass). Home's
  pop-up and the calendar's "review" banner show the line the inbox card shows, from the same
  `ChangeRequestViewModel.pendingProposalCitation` — nothing re-derives the hash. Home's dialogs
  moved to `presentation/home/AwaitingDialogs.kt` and take the proposal as one `ProposalAsk`
  (proposal, diff, citation) and their answers as one `AwaitingActions`, so the signature the
  detekt baseline pinned is gone rather than widened: four parameters, no finding, and the two
  old baseline entries simply match nothing. The banner takes one optional `detail` line
  (`ChangeRequestBanner`, still one banner, a line taller) worded by `planCitationShortLine`,
  whose "changed" form leads with the change (`plan_citation_changed_short`) so an ellipsis on a
  narrow screen cuts the question, not the fact.
- **The export names the question a proposal cited** (MON-3). The record has no custody-schedule
  rows — the schedule is one mutable document (`docs/DESIGN-court-record.md` §4 leaves it so), and
  the custody document forgets `proposalPlanCitation` the moment the proposal is answered. What the
  record *does* print is the chat's `CUSTODY_PROPOSED` card, which nobody can edit; so that card
  now carries the same codec string as an optional `planCitation` key in its `activity` sub-map
  (`ActivityAnnouncement`; an older build ignores it, the Room copy is the existing
  `activityJson`, no schema change, no rules change — `messages` create does not constrain the
  sub-map). The record prints it beside that message — the CSV's *Notes* column, a small line
  under the text in the PDF — as **"Proposed from the parenting plan answer to: <question>"**
  (`RecordFormat.planCitation`, `export_plan_cited`). It records what was cited **when the
  proposal was made**; it does not re-hash against today's plan, because the record is of what the
  parents wrote, and a later edit to the answer must not rewrite what a past proposal said. A
  question the plan no longer asks prints by its id; an unreadable citation prints nothing.
  Tests: `RecordPlanCitationTest` (builder, CSV, PDF), `ChatMappersWireFormatTest` (both round
  trips), `ActivityAnnouncementTest`, `CustodyModelRepositoryTest` (the card carries it).

**Not done, recorded rather than hidden:**

- **Proposals made before this build have no citation in the record.** Their cards were written
  without the key and messages are immutable, so nothing can add it; the record prints them as it
  always did.
- **The chat bubble itself does not show the citation.** The card's sentence is rendered from its
  kind alone (`ActivityFallbackText` / the chat's string mapping); the co-parent sees the source on
  the inbox card, Home's pop-up and the banner, which are where the proposal is answered.
- **Not on a device yet** — `docs/DEVICE-CHECKLIST.md` §3.12 (now also Home, the banner and the
  export), and the rules deploy in §1's 💻 table.

### MON-23 · **SHIPPED, UNSEEN; LIVE ONLY AFTER `firebase deploy --only storage`** · P1 · M · A document vault and files in chat

**Where:** ☁️ cloud (done) → 👁 a device → 💻 the storage deploy.

**Answers:** AppClose's unlimited document storage and documents in chat
(`docs/COMPETITORS-2026-09.md`). A court order, a school letter or a passport scan belongs where
both parents can find it, and a photo of a prescription is a message, not an email.

**What shipped** (CLAUDE.md item 31 holds the invariants):

- **The vault**, Settings → Family → Documents. `family_documents/{docId}` is the index — family,
  uploader, audience (both parents), title, one of five categories, file name, path, type, size,
  SHA-256, time, and a tombstone — and the bytes live at
  `family_documents/{familyId}/{docId}/{fileName}`. Shared by definition: there is no private
  document, and the screen says so first. Only the uploader renames or deletes; a delete is a
  tombstone, and `sweepDeletedDocuments` removes the document **and its file** after 90 days.
- **Chat attachments**, a paperclip beside the composer: images and PDFs at
  `chat_attachments/{conversationId}/{messageId}/{fileName}`, referenced from the message as an
  `att1|…` string in the `attachments` list messages already carried. A message is written to
  Firestore only after its file is stored (`AttachmentUploadGate`), so it stays "Not uploaded yet"
  and unticked until then, and the ordinary outbox retries it.
- **Storage rules that know who a parent is**, keyed on the family id in the path (the two uids),
  so the emulator runs every case; a 20 MB cap; PDF, JPEG, PNG, HEIC/HEIF, WebP only; uploader and
  digest stamped; no listing, no overwrite; chat files never deletable by a client.
- **The export** lists each attachment by name and SHA-256; **account deletion** removes the
  departing parent's vault files and the whole thread's chat files.
- **A Room cache of the vault index** (September 2026, schema 43, `family_documents_cache`) —
  the follow-up this entry used to list as not done, taken as its own schema version on purpose
  rather than quietly. `data/documents/FamilyDocumentIndexCache` stores every **server-confirmed**
  snapshot of the vault query (the listener runs with `MetadataChanges.INCLUDE`; an answer from
  Firestore's own cache or one with pending writes is not one) as the family's whole set of rows,
  tombstones kept with their `deletedAtMillis` and never listed; a row the server stops returning
  (an unpair narrowing the audience, the 90-day sweep) leaves the cache with it. When the listener
  fails, or Firestore answers from its offline cache, the screen gets those rows under
  `documents_possibly_outdated` ("Can't reach the server — showing the list this phone saw last").
  Four limits, deliberate. **The index only** — the bytes stay in Storage and `SharedFileCache`,
  checked by SHA-256, and still never through a download URL. **No outbox, no upload**: every
  add and delete goes to Firestore first and reaches the cache only through the next server
  answer. **Scoped to one family**: every read and write names the `familyId`, a server row naming
  another family is neither cached nor listed, the repository refuses a family the signed-in uid
  is not one of the two parents of, and an account switch wipes the table with the rest of Room
  (`AccountSwitchGuard` → `clearAllTables`; sign-out keeps it, as it keeps every table). **An empty
  cache is not an empty vault**: with nothing stored a failed listener still says "unavailable",
  and an answer from Firestore's own cache with nothing stored says nothing, rather than flashing
  "unavailable" over the server's answer a beat later — so a phone that has never seen the vault
  and is offline shows only the shared notice until the network returns.
  `FamilyDocumentIndexCacheTest`, `FamilyDocumentRepositoryImplTest`, the 42→43 migration test
  (needs `43.json` from the Regenerate workflow) and `docs/DEVICE-CHECKLIST.md` §5.5.

**Not done, recorded rather than hidden:**

- **The path gate outlives unpair.** An ex-partner who kept a path can still fetch that file;
  the index narrows at unpair, the bytes do not. The stronger rule is cross-service
  (`firestore.get` on the live pairing) and is untestable in the emulator (SEC-1 §1's problem).
- **No caption on a file, one file per message.** The composer sends the file alone; the rule
  admits up to ten references, the UI sends one.
- **Staged chat files are app-private but not SQLCipher-encrypted** (item 20 covers the database
  only), and live only until their upload lands.
- **Not on a device yet** — see §1 and `docs/DEVICE-CHECKLIST.md` §5.5.

### MON-22 · **BUILT** · P2 · M · A private journal

**Where:** ☁️ cloud, built; 📱 the device check is `docs/DEVICE-CHECKLIST.md` §6.

**Answers:** AppClose's journal and notes. Entries are **local-only** (Room, under SQLCipher, never
synced), and a parent may put their entries into an export (MON-3/MON-16). They are not shared with
the co-parent: a journal about the other parent that syncs to them is a different, worse product.

**What shipped (schema 41).**
- `journal_entries` (`JournalEntryEntity`, `MIGRATION_40_41`): id, author uid, optional
  `familyId` stamped at create and never re-derived (CLAUDE.md item 18), the day the entry is
  *about* (`entryDate`, chosen by the parent), the text, and first-written / last-edited epoch
  millis. **No `syncedToFirestore` column, no Firestore data source, no rule, no push** —
  `JournalRepositoryImpl` depends on the DAO alone, so nothing can route an entry off the phone.
  Every query is scoped to the author, belt and braces beside `AccountSwitchGuard`'s
  `clearAllTables`, which wipes the table on an account switch and on account deletion like every
  other table. Sign-out keeps it, as it keeps the rest of Room.
- Settings → Family → **Private journal** (`presentation/journal`): the list says first, in plain
  words, that entries stay on this phone, are not synced or backed up, are never shared, and go
  with an uninstall or a different account signing in here. `EmptyState` when empty; swipe to
  delete with Undo (the same entry, id and times intact); the editor has the day, the text and a
  sticky Save. An edit is a `copy()` of the loaded entry.
- **The export (MON-3):** an **Also include → My private journal** checkbox, **off by default**
  (the plan's is on). The simpler honest design was chosen over per-entry picking: ticked, the
  record carries *this parent's* entries about days in the period (and in the family the export
  is for, or written while unpaired). Both formats label the section before any entry as one
  parent's own private notes that the other parent never saw, say the times are that phone's
  clock with no server behind them, show "last edited" where an entry changed, and say "no journal
  entries" rather than dropping a section the parent asked for. It follows the expenses and
  precedes the parenting plan (`RecordJournal.kt`). Being read from this phone, it can never make
  the record incomplete.

**Not done, deliberately.** No per-entry picker (a parent who wants fewer entries narrows the
period or deletes them); no attachment of files to an entry; no backup — an encrypted export of the
journal alone would be the way to add one, and it is a product decision, not a default. Needs
`41.json` from the Regenerate workflow before its migration test can run.

### MON-24 · **PHASES 1–2 BUILT; PHASE 3 BUILT AND PHASE 4 PARTS A–C BUILT, AWAITING THE OWNER'S CHECK** · P1 · L · CoPlanly for iPhone

**Where:** ☁️ cloud for the shared Kotlin and the job definitions; ⚙️ the iOS build and simulator
jobs on a GitHub-hosted macOS runner; 💻 the iPhone, TestFlight and App Store review.

**Answers:** the iPhone parent, until now served only by the read-only feed (MON-17). Owner
decisions of 27 October 2026: one Kotlin codebase on Compose Multiplatform; on the iPhone, Apple's
navigation, tab bar, sheets, pickers, SF Symbols and SF type through a small set of adaptive
controls; full parity in the first iPhone release; work starts **after the Android release**.
The plan of record is `docs/superpowers/specs/2026-10-27-iphone-app-design.md`: the migration of
the Android app into `shared` without behaviour change (the wire fixtures are the gate), the
iPhone shell, the platform substitutes (APNs with a Notification Service Extension, WidgetKit,
iOS Data Protection instead of SQLCipher, Sign in with Apple on both platforms), and the order of
work. Depended on MON-25 before its phase 2; phase 2 went ahead without it (owner, 1 November
2026), so MON-25 is now needed before an iPhone build reaches a user (phase 3's start conditions,
below).

**Phase 1 — the domain in a shared module: built** (November 2026, owner decision to build it now on
an isolated branch and merge only after the Android release; plan
`docs/superpowers/plans/2026-11-01-iphone-phase-1-shared-domain.md`). What it did:

- **Toolchain** (Task 1): Kotlin 2.3.21, KSP 2.3.11, Roborazzi 1.76.0, coroutines 1.11.0; no
  screenshot moved.
- **The `:shared` module and its CI** (Task 2): Android, `iosArm64` and `iosSimulatorArm64`
  targets, the `shared` job on Linux (JVM tests and the iOS klib and test klib) and `shared-ios` on
  a GitHub-hosted `macos-latest` runner (simulator tests and the framework). `shared-ios` was first
  written for the owner's Mac as a self-hosted runner; on 1 November 2026 the owner chose GitHub's
  macOS runners instead, free for a public repository and with no fork code on a private machine.
  `docs/IOS-RUNNER.md` keeps the self-hosted setup as the fallback.
- **The domain moved** (Tasks 3–8), every package unchanged, by `git mv`: all but the 40 files
  of the stay list below (the app had 186 domain files on 1 November); CLAUDE.md's architecture
  map says where a `domain/…` path now lives. JVM-only calls became small seams (`Sha256`, `secureRandomBytes`, `canonicalDecomposition`, `Lzma1Raw`)
  or pure Kotlin (`PercentCodec`, `Crc32`, `mod97`, `DecimalText`), each held to the JVM original
  by a parity test; `java.time` became kotlinx-datetime in the moved code and in the app code that
  touches it, with `java.time` left at Android edges (Room entities and converters, display
  formatting, pickers, WorkManager, the calendar library's `YearMonth`). The holiday tables moved
  with every date and name pinned by the same reference fixtures, now in `commonTest`.
- **The wire did not move**: `CurrentWireFixturesTest` passed without a regeneration at every
  step, and the `upgrade` job read and wrote each step's documents with the previous build.

**Phase 2 — the whole Android app on Kotlin Multiplatform: built** (November 2026; plan
`docs/superpowers/plans/2026-11-01-iphone-phase-2-multiplatform-app.md`, spec §5.1 steps 3–6). The
Android app is a thin shell over three multiplatform modules, and it does what it did: the wire
fixtures never moved (`CurrentWireFixturesTest` without a regeneration, the `upgrade` job's base
build reading this branch's documents), the stored bytes never moved (the `upgrade` job and the R8
probe), and the screenshots verified with no baseline change at every task. The last code commit,
`a881fdaa`, was green on every job: 3,170 shared JVM tests, 1,321 on the iOS simulator, the app's
unit tests, 73 e2e, the three emulator legs, the R8 probe and the upgrade; the UI tour of Task 12
matched `main`'s screen for screen (334). Built before the Android release on phase 1's branch
(draft pull request #158), task by task with the full CI at each task's end, by the owner's waiver
of the plan's start gate (1 November 2026). What each task did:

- **Task 1, Firebase on two platforms:** GitLive, after a spike on both platforms ("Firebase on two
  platforms", below).
- **Task 2, Hilt becomes Koin** (4.1.1; 4.2 lifts Compose past the BOM). `KoinGraphTest` runs
  `verify()` over every module, `ViewModelScopeTest` holds the activity-scoped ViewModels to one
  instance, and every instrumented test that starts the graph carries `@UsesFakeFirebase`.
- **Task 3, Gson becomes kotlinx.serialization** through `StoredJson`, byte for byte, including the
  key order Gson wrote on ART (by field name; `GsonDeviceParityTest` on the emulators).
- **Task 4, Room generates Kotlin.** **Task 5, `:shared-data` and HTTP on Ktor.** **Task 6, the
  platform services behind interfaces.** **Task 7, Room KMP in `:shared-data`.** **Task 8, the data
  layer to `commonMain`** (slices 8a–8j). Each is a bullet of "Carried into phase 2", below.
- **Task 9, `:shared-ui`, Compose Multiplatform and the resources** (slices 9a–9d): the strings,
  the fonts, the theme and the design system, `UiText`, and the owner's language rule.
- **Task 10, the ViewModels** (slices 10a–10f). **Task 11, the screens** (slices 11a–11g), behind
  the platform interfaces and the date, money and image seams. **Task 12, the navigation and the
  thin shell** (slices 12a–12c), with `ShellBoundaryTest`.
- **Task 13, AGP 9.3.3 and Kotlin 2.4.21** (Gradle 9.5.1, KSP 2.3.13, kotlinx-serialization 1.12.0,
  Ktor 3.6.1 with compileSdk 37), which phase 3 needs (toolchain, below).

**What moved** — everything the iPhone needs that is not a platform's own:
- **`:shared`**: the domain (phase 1, and the stay list's files in Tasks 8e–8i), with
  `StoredJson`.
- **`:shared-data`**: the Room database (entities, DAOs, converters; the legacy migrations and
  SQLCipher in `androidMain`), the Firestore data sources and callables on GitLive, the HTTP clients
  on Ktor, every repository but the AI assist's, the sync, the request clocks, the families, the
  chat mirror, the shared files and the chat outbox, the school import, the export's sources and
  receipts, the session's profile synchronizer, the event use cases with `EventValidator` and
  `ErrorHandler`, `ActivityAnnouncer`, the two consent managers, and the seams the platform answers
  (`data/platform/`, `SignedInUser`, `PushQueue`/`PushDevice`/`PushRegistration`, `AuthSession`,
  `AccountSignIn`, `AccountConsistency`, `AccountDeletion`, `AccountTraces`,
  `SchoolImportWordings`/`SchoolImportScheduler`, `GoogleCalendarConnectionSource`,
  `GoogleCalendarAccount`, `StorageBucket`, `PickedFiles`, `ExportVerifyAddress`,
  `RecordFileWriter`, `DeviceRegion`).
- **`:shared-ui`**: every string (five locales), the fonts, the theme, the design system, the shared
  state, every ViewModel, every screen, the platform interfaces (`presentation/platform/`), the date,
  money and image seams, the navigation graph and `CoPlanlyApp`. It makes the iPhone's one framework,
  `Shared`.

**What stayed in the app, and why** (CLAUDE.md's architecture map and its "Where a … path lives"
notes list each file):
- **Android only, by its nature:** `MainActivity` (the splash, the launch intent, the two
  activity-bound sign-ins, the theme preference), `QRScannerActivity`, the Glance widget, the
  previews, every `Worker` and WorkManager scheduler, the notifications and the reminder alarms,
  `CoPlanlyMessagingService` and `PushNotifier` (with `PushRouting` and the card's push wording).
- **The Android halves of the seams** — today's code, so nothing a parent sees changed: `FcmService`,
  `FirebaseAuthService`, the Credential Manager classes, `FirebaseStorageBucket`,
  `AndroidPickedFiles`, `AccountSwitchGuard`, `AccountDeletionService`, `DeviceTraces`, the
  string-resource wordings, `ExportFileWriter` (`PdfDocument`), ML Kit's receipt text, on-device
  dictation, `FirebaseImageStorage` (a `Bitmap`'s re-encoding), `RecordPhotoFetcher` (Coil 2), and
  the platform interfaces' Android halves (`ProvideAndroidPlatform` and its siblings).
- **Held by the `upgrade` job:** `EncryptedPreferences` with `InMemorySharedPreferences`, whose
  constructors the seed calls in the base build (the database builder moved to `shared-data`'s
  `androidMain` with its JVM class name for the same reason).
- **Not needed on the iPhone yet:** `TelemetryConsentApplier` and `AnalyticsManager` (the iPhone
  collects nothing until phase 4), the install referrer (Google Play's), `MinorUnits` (one Android
  caller, `SupportReminderWorker`), `AppLocale` (Android's half of the language rule) and
  `NetworkMonitor`, and the AI assist's repository (on the Functions SDK, off until configured).

**Where phase 2 departed from the plan or the spec** (each recorded in the spec's §5.1):
- Three modules, not one `shared`: `:shared-data` and `:shared-ui` beside phase 1's `:shared`.
- The 41 legacy migrations stay Android-only; from 47 on a migration is written in `commonMain`
  against `SQLiteConnection` (`ConnectionMigrationOnSqlCipherTest`). The schema goes out through
  KSP's `room.schemaLocation`, not the Room Gradle plugin.
- The strings are generated back into Android resources (`stringsToAndroidRes`), so `R.string`
  keeps Android's reading wherever Android code reads them.
- Coil 2 stays, behind `AppImage`; Coil 3 is not part of phase 2.
- One Android behaviour changed, by the owner's decision of 4 November 2026: the language rule (the
  phone's first language when shipped, otherwise European English, `en-150`; a per-app choice
  wins).
- Built before the Android release and before MON-25, on one branch (above). So the request
  clocks' on-time steps moved into `commonMain`, their WorkManager scheduler staying in the app;
  MON-25 has since moved them to the server (phase 4 part B, November 2026; spec §9.2).
- Task 13 (AGP 9 and Kotlin 2.4) joined the plan, because phase 3 needs Kotlin 2.4.

**Carried to phase 3** (nothing here changes what an Android parent sees):
- ~~**The export's ways in on the iPhone.** The Family tab's, Earlier families' and the chat's entries
  to the export are still drawn where `RecordFileWriter` or `ShareSheet` is unavailable (the iPhone
  for now); the export screen itself offers no format there. Hide them, design item 8.~~ Moot since
  part C: the iPhone writes the record (`IosRecordFileWriter`) and shares it (`IosShareSheet`), so
  every way in leads somewhere.
- **About 25 symbols made public for app callers that have since moved** to `:shared-ui` (CLAUDE.md's
  screenshots paragraph gives each one's original reason): `eventTimeLine`; `splitSharesText`,
  `formatMoney` and `balanceCaption`; `SwapDayAnswers`, `SwapOfferSides`, `SwapNoteQuote`,
  `sidesAsked`, `swapOfferHeading`, `swapAcceptLabel` and `swapDatesText`; `roleOrNull` and
  `senderLine`; `CustodyPatternForm`, `CustodyPatternActions`, `createTempModel` and
  `custodyPreviewText`; `DaySwapSheet`, `isConsecutive`, `SwapMonths` and `SwapSideGroup` (named in
  two app KDoc comments only); `ChildFields`, `PetFields`, `childForm` and `petForm`; and
  `rememberAccessDate`. No app source or test names them at `edff7f71`. Return each to `internal`,
  in one sweep; none has a detekt baseline entry. (`PLAY_STORE_URL` and `playStoreUrlFor` stay
  public for the app's `PairingLinkTest`.)
- ~~**`IosSignInStandInsTest`** (`shared-ui`'s `iosTest`) is compiled by the `shared` job but never
  run.~~ Runs since phase 3's Task 5: the `ios-app` job runs `:shared-ui:iosSimulatorArm64Test`, its
  test executable linking the Firebase frameworks `shared-data`'s pods build
  (`gatherFirebaseFrameworksForTests` in `shared-ui/build.gradle.kts`).
- **Kover's gap under AGP 9**: the coverage figure counts the app's unit tests alone, because Kover
  0.9.x does not recognise AGP 9.3's Android KMP library target; the `unit` variant is wired for the
  shared modules (CI hygiene, below).
- **The iPhone's stand-ins, which phase 3 and 4 replace.** In `:shared-data`'s
  `di/koin/NoRequestClockJobs.kt` (`IosUnavailable.kt` until phase 4 part D) and `platformDataModule`: ~~`NoAccountDeletion`~~ (replaced in part
  B's Task 11 by `IosAccountDeletion`: the `deleteAccount` callable, then the wipe Android's
  `AccountDeletionService` does and the session's end; Settings' row now deletes the account on the
  iPhone, held by `IosAccountDeletionTest` on the emulators and the walk's last step), ~~`NoPush`~~ (replaced in phase 4's part C by `IosPushRegistration`: the push switch, the FCM
  token on the profile and its detach at sign-out and deletion), ~~`NoGoogleCalendar`~~ (replaced in phase 4's part A by
  `IosGoogleCalendarAccount`), ~~`NoStorageBucket`~~ (replaced in
  part C's Task 10 by `IosStorageBucket`, the iOS SDK's Storage by path, never by download URL),
  ~~`NoPickedFiles`, `NoRecordPhotoStorage`~~ (part C's Task 11: `IosPickedFiles`,
  `IosRecordPhotoStorage`), ~~`NoReceiptText`, `NoRecordFiles`~~ (Task 12: `VisionReceiptText`,
  `IosRecordFileWriter`),
  ~~`NoEventReminders`~~ (phase 4's part C: `IosEventReminders`, local notifications),
  `NoRequestClockJobs` (kept: `RequestClockScheduler` has only `cancelAll` since part C, for an older
  Android build's queued jobs, and the iPhone never queued one), ~~`NoRequestClockNotices`~~ (deleted
  in part C with the phones' request reminders, which the server sends), ~~`NoSchoolImportJob`~~ (replaced in part D: `IosSchoolImportJob`),
  ~~`NoSupportReminderJob`~~ (part C: `IosSupportReminders`) and ~~`NoExportVerifyAddress`~~ (Task 12: `InfoPlistExportVerifyAddress`). In
  `:shared-ui`: `NoAiAssist` with `AiAssistAvailability(false)`
  (`di/koin/NoAiAssist.kt`; ~~`NoSpeechDictation`, `NoInviteQrCodes`~~ replaced in phase 4's part E1:
  `IosSpeechDictation`, `IosInviteQrCodes`), and in
  `presentation/platform/IosPlatform.kt` the platform interfaces' (~~`NoShareSheet`, `NoFilePicker`,
  `NoCameraCapture`~~ (part C's Task 11: `IosShareSheet`, `IosFilePicker`, `IosCameraCapture`),
  ~~`NoQrScanner`, `NoDictation`~~ (part E1: `IosQrScanner`, `IosSpeechDictation`), ~~`NoPermissions`~~ (phase 4's part C: `IosPermissions`, the
  notification permission), ~~`NoOpenUrl`, `NoClipboard`~~ (part E1: `IosOpenUrl`, `IosClipboard`),
  ~~`NoImages`, `NoQrCodes`~~ (Task 9: `IosImages`, `IosQrCodes`), `NoAppLanguages`) with
  ~~`NoGoogleCalendarSignIn`~~ (phase 4's part A: `IosGoogleCalendarSignIn`),
  which `ProvideIosShell` provides. Each says it is unavailable, and the screens hide what it
  stands for. The sign-in's (`NoSignedInUser`, `NoAuthSession`, `NoAccountSignIn`,
  `NoAccountSwitch`, `NoAccountTraces`, `NoAuthErrors`) were replaced in phase 3's Task 5 by
  `IosFirebaseAuth`, `IosAccountSwitch`, `IosAccountTraces` and `IosAuthErrors`; in Task 6
  `NoSyncRequests` by `ForegroundSyncRunner` (a sync while the app is open), `NoWording` by
  `IosPairingWording` and `IosSchoolImportWordings` (the shared strings, in `:shared-ui`), and
  `NoPush`'s queue half by `FirestorePushQueue` (`PushDevice` and `PushQueue`: the co-parent is
  told, as on Android); in Task 9 `NoCredentialSignIn` by `IosCredentialSignIn` (Google's sheet).
- **Still owed from part A** (the final review of part A, November 2026; each is part B's):
  - ~~`EdgeSwipeBack` pops past a screen's own `BackHandler` steps (ConnectSchool, CustodySetup's
    sections, Chat search): refuse the swipe while an enabled `BackHandler` exists.~~ Done in part
    B's Task 2 (`BackSteps`).
  - Commit `Package.resolved` from the owner's Mac.
  - The recurring `LocalDatePickerDialogTest` `DeadSystemException` on the API 35 16 KB leg
    deserves its own investigation.
  - Android autofill now reads the sign-in fields' `ContentType` hints (Task 9); the owner may veto.
  - `CFBundleLocalizations` now lists exactly `AppLanguageRule.SHIPPED` (part B, Task 12), but iOS
    matches the phone's whole language list against it: with Slovak then Czech the screens are in
    English and the system chrome in Czech. Only a per-app language choice on iOS can align them.
  - ~~After a deletion whose local wipe throws, the phone stays signed in as a deleted account
    (Android has the same shape)~~: the iPhone ends the session in a `finally` once the server has
    succeeded, and ends Google Sign-In's session with the wipe (part B's final review; Android
    keeps its shape). A new sign-in after a deletion is not yet verified on the iPhone.
- **From the data-layer move** (Task 8, and "Carried into the data-layer move" below): the sign-in's
  ID-token-only path through GitLive (Android passes no access token; GitLive's iOS side needs
  both); `getToken()` of the FCM and APNs token on a phone with a real project; GitLive's iOS
  `FirebaseApp.options`, which reads `databaseURL` as non-null; the iOS test that signs in on the
  Auth emulator and reads an event written from the JVM; and the school data tests, which still run
  in the app over `EncryptedPreferences`.
- **For the shell itself:** the iPhone's view controller composes `CoPlanlyApp` inside
  `ProvideIosShell`, and, since `AppLaunch` carries no family, switches the family before it arms
  any link, as `MainActivity.readLaunchIntent` does (CLAUDE.md item 15).
- The lists of tests to add, edge cases and CI hygiene below stay open as written.

**The final review of phases 1–2** (10 November 2026, five reviewers, each on one risk: the Android
wiring, stored and sent bytes, screens and ViewModels, the build and CI, the iPhone half). Nothing
critical. No write, codec, key, derived id or audience differs from `main`; no test was lost (3,414
test methods at the base, each accounted for); no screen or ViewModel changed for an Android user
beyond the documented camera-button gating. Fixed on the branch before the merge:
- **Android lint analysed none of the shared modules' main code** after Task 13: under AGP 9's KMP
  library target `./gradlew lint` ran only their host tests' analysis, and the target has no main
  lint task of its own. The app's lint now analyses them as its dependencies (`checkDependencies`).
- **The Koin graph had never been checked against a minified build.** `tools/check-koin-aliases.js`
  reads R8's mapping in the `release` job and in `release.yml` (CLAUDE.md, the CI section).
- **The school client's `User-Agent`** was Ktor's; it is OkHttp 4.12's again (CLAUDE.md item 35).
- A comment in `IosPlatform.kt` that said the owner's language rule held on the iPhone.

Still owed before the first beta build from this code goes to testers, and not something CI can do:
**`release.yml` has not run on AGP 9.** The Google Services and Crashlytics Gradle plugins apply
only where `google-services.json` exists, which is that workflow alone. Run it on the merged
commit and install its APK over the current beta (`docs/DEVICE-CHECKLIST.md` §2.1); that is also the
first launch of the Koin graph under R8 on a phone, and the first Google account picture loaded by
Coil 2.7 over OkHttp 5.5.

Carried from the review to phase 3's first part (design
`docs/superpowers/specs/2026-11-10-iphone-phase-3-native-shell-design.md` §5.6): the Keychain store
outliving a deleted app while the database does not; the iPhone's date seam building an instant in
one zone and printing it in another; the owner's language rule having no iPhone half; no check that
protected data is readable before the database or the sealed store is opened; no shared list of
migrations from 47 on (`IosDatabase.kt` registers none); the shared modules' iOS deployment target
(15.0 against the design's 17). Small and recorded, not fixed: `Utf8.encode` on ART for an unpaired
surrogate has no device test; `MessageWireContract` runs on the JVM alone; the wrapper has no
`distributionSha256Sum`; the app still declares `androidx.sqlite` 2.4.0 and lifecycle 2.8.7, which
resolve higher.

**Phase 3's start conditions:**
1. **Phases 1 and 2 merged** (draft pull request #158), after the Android release and its first
   feedback round (spec §2 and §6, phase 0), with the full CI green on the merge.
2. **The toolchain:** Kotlin 2.4 is done (Task 13; Xcode up to 26.4). A **stable Kotlin 2.5** is
   needed before the App Store submission (phase 6), for Xcode 27 and the SDK App Store Connect will
   require (toolchain, below).
3. **Once the iPhone app's test host exists:** ~~`KeychainSecurePreferencesTest` app-hosted~~
   (runs since phase 3's Task 5 on the simulator `ios-app` boots, with simulated Keychain
   entitlements), `IosDatabaseTest` on a real iPhone and the device checks of the toolchain list below.
4. **Before any iPhone build reaches a user:** the privacy documents describe the iPhone's storage
   (toolchain, below), and MON-25 has moved the request clocks' on-time steps to the server (spec
   §9.2), since the iPhone schedules none of them. **Built** in phase 4 part B (November 2026);
   it counts once deployed.
5. **Phase 3's own first step is the spike of spec §5.2** (native or Compose navigation bars inside
   a tab), then the shell, the adaptive controls and the theme (spec §6).

**Phase 3, part A — proof and skeleton: built and CI-proven, awaiting the owner's device check**
(November 2026; spec `docs/superpowers/specs/2026-11-10-iphone-phase-3-native-shell-design.md`,
plan `docs/superpowers/plans/2026-11-10-iphone-phase-3a-proof-and-skeleton.md`). The owner chose
"everything native" without the spike (spec §2), so start condition 5's spike was not run. What it
built, task by task:

- **The final review's three iPhone fixes** (Task 1): a reinstall starts clean (a first-launch
  marker outside the Keychain clears the sealed store and signs Firebase out), wall-clock dates are
  built and printed on UTC, and the owner's language rule has an iPhone half.
- **Destinations as data and bars as descriptions** (Tasks 2 and 3): `AppDestination` and its
  catalogue, `ScreenBar` and `LocalBarHost`; Android draws exactly what it drew (470 screenshots,
  0 changed).
- **The Xcode project and the `ios-app` CI job** (Task 4): `iosApp/`, XcodeGen, Firebase iOS 11.8.0
  through Swift Package Manager, the static `Shared` framework built by Xcode's build phase.
- **Signing in by e-mail** (Task 5) through GitLive's Firebase Auth, with the account switch's wipe;
  **what a signed-in iPhone needs** (Task 6): the chat mirror, the profile synchronizer, the
  foreground sync (`ForegroundSyncRunner`), the wordings and the push queue.
- **The write gate** (Task 7): on the emulators with the real rules, the iPhone data layer writes
  every kind of shared record and push, and `tools/ios/check-ios-writes.js` compares each document
  with what Android writes — green, 37 documents, 0 differences.
- **The native shell** (Task 8): a `UITabBarController` with four tabs, a `UINavigationController`
  per tab mirroring the shared back stack (`StackMirror`), native bars on Home, Family, Expenses,
  Add expense and Settings, form routes as page sheets that ask "Discard changes?" over edits, and
  an XCUITest walk in CI. The palette's, the family view's and the Chat badge's ViewModels are scoped
  to the signed-in session and cleared at sign-out, stricter than Android.
- **Google sign-in** (Task 9): Google Sign-In for iOS 9.2.0 behind a Kotlin interface, offered only
  with a bundled `GoogleService-Info.plist` and its URL scheme.

Last green run: 43316189630 (`0dbc7ed9`): every job, the walk's 15 steps, 619 iPhone emulator tests
and the write gate. **The spec's §7 is not answered yet.** For each open point the spec records
what CI proved (§7, "Where part A stands"), and the rest comes from the owner's run of
`docs/superpowers/plans/2026-11-10-iphone-phase-3a-owner-check.md`: the stack host's feel (§7.1);
whether the large title, which part A shows always and does not collapse, is acceptable or part B
builds the first try or the fallback (§7.2); whether content must run under the bars (§7.3, nothing
of it built); the keyboard in a sheet and in the chat thread (§7.4); the sheet with edits (§7.5);
memory and speed (§7.6); the real Google sheet, Keychain autofill, a reinstall, a time-zone change
and a second account. Part B is planned from those answers.

**Phase 3, part B — every screen: built, awaiting the branch-wide CI run and the owner's check**
(November 2026; plan `docs/superpowers/plans/2026-11-13-iphone-phase-3b-every-screen.md`, owner's
check `docs/superpowers/plans/2026-11-13-iphone-phase-3b-owner-check.md`). Planned before the
owner's answers to part A's check were in, so large titles stay fixed and content stays padded
below the bars (the plan's rulings); §7.2 and §7.3 are still the owner's to answer. Android draws
and does what it did. What it built, task by task:

- **The bar vocabulary** (Task 1): a title composable, a menu, a primary action; `FormTopBar`,
  `PushedTopBar`; every iPhone-only branch is `shellDrawsBars()`.
- **Inner back steps** (Task 2): `BackSteps`, `LocalBackSteps` and `ScreenBackStep`. The bar's back
  button undoes CustodySetup's open part, a child's schedule, Chat search, ConnectSchool's steps,
  Onboarding's later steps and the swap selection first, and the edge swipe is refused while a
  step is open. This closes part A's `EdgeSwipeBack` finding.
- **A hidden tab stops reading the chat** (Task 3): `LocalScreenVisible`. This closes part A's
  known wrong read marks. The final review extended it (`WhenScreenVisible`) to stickers' "seen"
  and a request clock's first opening, from the inbox's cards and Home's pop-ups.
- **Every form is a sheet with its Save in the bar** (Task 4): the six remaining form routes.
- **The family's, agreements', people's, sign-in links' and Settings' pushed screens** (Tasks 5
  and 6), **Chat** (Task 7: the co-parent's name as the title view, search in the bar, the overflow
  menu) and **the calendar** (Task 8: the month as the bar's title, Today, Filters, the gear and
  "+").
- **Root flows, every route native, and the keyboard taken once** (Task 9): `NO_BAR_ROUTES` is the
  loading screen, the telemetry question and sign-in alone; the shell's screen frame takes the
  keyboard.
- **`coplanly://` links** (Task 10): `LaunchLinks`, the same three hosts as Android's manifest.
- **Account deletion** (Task 11): `IosAccountDeletion`, which replaced `NoAccountDeletion`.
- **Part A's small carried findings** (Task 12): `SignInProviderSession` (Google's own session ends
  with ours), `StartOnce`, `CFBundleLocalizations`, and `StackHost` ending a disposed stack's
  entries a second after its screens.
- **The iPhone tour** (Task 13): `ShellUITests.testTour` in the `ios-app` job, on a family seeded
  with `seed-shell-family.js --tour`. It saves a screenshot per destination it reaches (artifact
  `ios-tour`) and gives a reason for each it skips. The spec's §8 asked for a tour run by request;
  the plan put it in every `ios-app` run instead, and the final review kept that, because the owner
  check reads the `ios-tour` artifact of the branch's own run. It runs last, after the emulator
  tests and the write gate, so a slow run loses the tour and never the write gate, and the job's
  limit is 240 minutes for a cold pods build, the walk, the emulator tests and the tour's 50.

**Still stand-ins on the iPhone after part B** (each hides what it stands for):
- **Phase 4** (pushes, reminders and background jobs): ~~`NoPush` as `PushRegistration`,
  `NoEventReminders`, `NoRequestClockNotices`, `NoSupportReminderJob`~~ (replaced or deleted in
  phase 4's part C, below), `NoRequestClockJobs` (kept with `cancelAll` alone) and
  `NoSchoolImportJob` (part D's).
- ~~**Part C** (files, photos and the export): `NoStorageBucket`, `NoPickedFiles`,
  `NoRecordPhotoStorage`, `NoReceiptText`, `NoRecordFiles`, `NoExportVerifyAddress`, and the
  platform's `NoShareSheet`, `NoFilePicker`, `NoCameraCapture`, `NoImages` and `NoQrCodes`.~~ All
  replaced in part C (below).
- **Not in parts B or C** (the parent design's later phases decide): `NoGoogleCalendar` with `NoGoogleCalendarSignIn`, `NoSpeechDictation`,
  `NoAiAssist`, `NoInviteQrCodes`, `NoQrScanner`, `NoDictation`, `NoPermissions`, `NoOpenUrl`,
  `NoClipboard` and `NoAppLanguages` (iOS's own Settings sets the language).

**Open after part B:**
- **The branch-wide CI run.** The owner ruled on 14 November 2026 that CI is not awaited per task.
  The first run on the branch head, and its `ios-tour` artifact, settle Task 12's second fix and
  the tour.
- **Read `tour.txt` against `AppDestinationCatalog.all`**, and name every route the tour did not
  reach in the owner's check. The check lists what the code is written to reach.
- **The deferred review minors** go to the final review: StackHost's one-second grace is
  time-based, the walk's typed-text clearing, the detekt and test-tightness minors.

**Phase 3, part C — the system's controls, files and photos: built, awaiting the branch-wide CI
run and the owner's check** (November 2026; plan
`docs/superpowers/plans/2026-11-15-iphone-phase-3c-controls-files-photos.md`, owner's check
`docs/superpowers/plans/2026-11-15-iphone-phase-3c-owner-check.md`). The owner approved the canvas's
eight control boards and the seven iPhone boards redrawn on the November redesign on 15 November
2026, and ruled that the iPhone keeps the redesign's look (the lavender ground, white cards with a
hairline, the indigo tint, the wordmark header on Calendar and Home): only the controls are the
system's. Android draws and does what it did; every adaptive control's null branch is the site's
previous Material call. What it built, task by task:

- **The seam and the switch** (Task 1): `NativeControls`, `LocalNativeControls` (provided by the
  shell's `ScreenController` alone) and `AdaptiveSwitch`, a `UISwitch` in the system's green; a
  grouped row with a switch toggles from the whole row.
- **Segmented choices** (Task 2): the nine `SingleChoiceSegmentedButtonRow`s are
  `UISegmentedControl`s; a choice of more than five stays chips.
- **Dates and times** (Task 3): a date asked for is a sheet with the inline calendar, a time the
  wheels on the phone's own clock, a date in place the compact pill. A date crosses through the
  Gregorian calendar in the phone's zone (ruling: a Buddhist or Japanese current calendar would
  shift the year). Every presented controller goes through `presentWhenSettled`.
- **Option menus** (Task 4): the event's Repeat and Reminder, Settings' currency, an expense's
  category and currency, a pet's species, a blood type and the chat's "+" are a self-drawing `UIButton` pop-up beside the Compose title, never laid over it
  (ruling: Compose Multiplatform 1.9.3 draws a native view under a cleared hole in its canvas, so
  the first overlay erased its row). Every in-place native control takes a `background` for the
  same reason.
- **Alerts and action sheets** (Task 5): `ConfirmationDialog`, "Discard changes?" and the deletes
  are the system's alert or action sheet; a long press on a chat message offers "Report message"
  in an action sheet. The seasonal layer dialog has no delete question, and none was added (ruling: a
  product decision with new strings).
- **In-screen sheets** (Task 6): `AdaptiveSheet` is a page sheet with the grabber. It closes when
  its screen is covered or its tab left (ruling), and only the event preview and the day swap leave
  the grid above them usable.
- **Grouped rows** (Task 7): inset-grouped under native controls, a hairline 16 dp in, the row's
  own chevron (ruling: the sites' chevrons draw nothing there; Settings' Google Calendar row keeps
  its expand arrow).
- **The redesign's header on Calendar and Home** (Task 8): `ScreenBar.hidden` and
  `StackHost.HIDDEN_BAR_ROUTES`; the brand row, the heading, Month/Week/Day and Filters, and the
  card's Today and "+", in content. This replaces part B's month-titled bar; Home no longer shows
  the date subtitle part A's bar had.
- **Images and payment codes** (Task 9): `IosImages` (record photos as the signed-in parent,
  digest-checked, a byte-bounded memory cache) and `IosQrCodes` (Core Image's generator).
- **Storage** (Task 10): `IosStorageBucket` on the pod's `FIRStorageReference`; the write gate
  stores and reads back a vault document.
- **Pickers, the camera, sharing and record photos** (Task 11): `IosFilePicker` (PHPicker, the
  document picker), `IosCameraCapture`, `IosShareSheet`, `IosPickedFiles` and
  `IosRecordPhotoStorage`; every file the phone makes is under `AppDirectories.cache`, wiped with
  the account, and a photo is re-encoded by Android's 1600 px power-of-two rule (ruling: the plan's
  2048 px rested on a wrong premise). The write gate stores a pet's photo.
- **Receipts and the export** (Task 12): `VisionReceiptText` (Apple's Vision on the phone),
  `IosRecordFileWriter` (the common CSV, a PDF through `UIGraphicsPDFRenderer`) and
  `InfoPlistExportVerifyAddress`.
- **The record** (Task 13): the tour shows six controls in use; CLAUDE.md, this entry, the spec's
  decisions, the device checklist (§3.40) and the privacy documents (Vision named beside ML Kit).

**Still stand-ins on the iPhone after part C** (superseded by part E1: see the MON-24 row) (each hides what it stands for):
- **Phase 4** (pushes, reminders and background jobs): ~~`NoPush` as `PushRegistration`,
  `NoEventReminders`, `NoRequestClockNotices`, `NoSupportReminderJob`~~ (replaced or deleted in
  phase 4's part C, below), `NoRequestClockJobs` (kept with `cancelAll` alone) and
  `NoSchoolImportJob` (part D's).
- **Not in parts B or C** (the parent design's later phases decide): `NoGoogleCalendar` with
  `NoGoogleCalendarSignIn`, `NoSpeechDictation`, `NoAiAssist`, `NoInviteQrCodes`, `NoQrScanner`,
  `NoDictation`, `NoPermissions`, `NoOpenUrl`, `NoClipboard` and `NoAppLanguages` (iOS's own
  Settings sets the language).
- **Drawn differently, not stood in for**: a Google account's picture is a web address, which
  `IosImages` never fetches, so the iPhone draws the initial; a Slovak account's PAY by square has
  no code on the iPhone until part E1's `Lzma1Encoder` (now drawn); and the payer could not copy the
  IBAN until part E1's `IosClipboard`.

**Open after part C:**
- **The branch-wide CI run**, which also settles part B's: nothing of part C has run on a
  simulator. Vision on CI's simulator, PDFKit's text in `IosRecordFileWriterTest`, the XCUITest
  selectors of the out-of-process document picker and share sheet, and the Storage emulator's REST
  shape in `check-ios-writes.js` are each the first to know.
- **The owner's check** (`docs/superpowers/plans/2026-11-15-iphone-phase-3c-owner-check.md`) and
  device check §3.40, among them a real receipt read by Vision (a tilted one too) and §3.25's
  payment code read by a banking app from an iPhone.
- **Known iPhone-only differences the check should judge**: VoiceOver reads an option row twice
  ("Repeat", then "Repeat, Weekly"); the chat's "+" is under 44 pt; Home has no date subtitle;
  `SwapDayAnswers` cannot un-pick a day once picked; Settings' currency reads "CZK  Kč".
- **The deferred review minors** go to the final review: the switch's and segmented control's
  VoiceOver labels, a sheet's edits lost when its screen is covered (`PlanQuestionSheet`), the
  undimmed sheet's and alert's teardown edges, the menu button's size on a Dynamic Type change,
  the ground callers' background matching only the gradient's top, `storage.rules`' "at most 1600
  px" comment (Android's rule reaches 3199 px; no rules change was in scope), and the test-tightness
  minors.

**Phase 3, part D — the theme: built, awaiting the branch-wide CI run and the owner's check**
(November 2026; spec `docs/superpowers/specs/2026-11-16-iphone-phase-3d-theme-design.md`, plan
`docs/superpowers/plans/2026-11-16-iphone-phase-3d-theme.md`, owner's check
`docs/superpowers/plans/2026-11-16-iphone-phase-3d-owner-check.md`). The owner approved the canvas's
fourth row on 16 November 2026: the seven boards in dark, the type, the icon table with its twelve
keep-Material rows, and Increase Contrast. The iPhone keeps the redesign's look; Android draws what it
drew. What it built, task by task:

- **The theme choice in the window** (Task 1): `WindowAppearance` sets the window's interface style
  from Settings' System, Dark or Light (unspecified for System), so the native bars, alerts, menus,
  pickers, sheets and status bar follow it, and its tint is a dynamic colour resolving to the
  active scheme's `primary` (ruling: `#C2C1FF` in dark, where `#4F46E5` on a black bar is about
  2.6:1). The shell passes the choice to every `AppProviders`.
- **Increase Contrast** (Task 2): `ContrastLevel.MEDIUM` while it is on, followed while the app runs
  (owner: medium, not high).
- **SF Pro** (Task 3): `appFontFamily()`, Onest on Android and the system font on the iPhone; the
  wordmark keeps Onest.
- **One icon entry point** (Task 4): every shared icon through `AppIcon`, Material's own `Icon` on
  Android; `AppIconGuardTest` refuses a direct call in `commonMain`.
- **SF Symbols** (Task 5): `SF_SYMBOLS`, 117 symbols (120 mapped rows of the approved table's 132;
  `Default` and `Filled` share a key), rasterised inside Compose in the regular weight only (ruling),
  with the Material vector as the fallback; 12 keep Material, each with its reason.
- **Dynamic Type** (Task 6): already followed by Compose Multiplatform 1.9.3 (`fontScale` from the
  content size category, at most 1.8); ruling: kept, with no mapping of ours on top.
- **The tour in dark, Increase Contrast and large text** (Task 7): `testTourAppearance`, the seven
  board screens per variant, in the `ios-tour` artifact's `appearance/`.
- **The record** (Task 8): CLAUDE.md, this entry, the phase-3 spec's decisions, device check §3.41
  and the owner's check.

**Open after part D:**
- **The branch-wide CI run.** Each task's iOS code was compiled only by early CI runs on the branch;
  the iOS tests (`WindowAppearanceTest`, `IosContrastLevelTest`, `IosTypographyTest`,
  `SfSymbolIconTest`, `DynamicTypeTest`) and the appearance tour have not run on a simulator yet.
- **The owner's check** and device check §3.41: dark mode switched live, Increase Contrast and the
  largest text size on a phone, VoiceOver on the icons, and ₴ and № in SF Pro.
- **Known iPhone-only differences the check should judge**: at the largest accessibility sizes the
  text stops at 1.8 times (Compose Multiplatform's cap), smaller than the system's own screens; and
  `AutoMirrored` icons are not mirrored right to left (no such language ships).

The stand-ins listed after part C are unchanged: what remains is phase 4 and the parent design's
later phases.

**Phase 4, part A — accounts: built, awaiting the branch-wide CI run, the owner's console steps and
the device check** (November 2026; spec `docs/superpowers/specs/2026-11-16-iphone-phase-4-design.md`
§3, plan `docs/superpowers/plans/2026-11-16-iphone-phase-4a-accounts.md`; the boards are the canvas's
fifth row, approved 16 November 2026). CLAUDE.md item 51 holds the rules. What it built, task by task:

- **Apple's refresh token on the server** (Task 1): `exchangeAppleAuthCode`, `unlinkApple` and
  `deleteAccount`'s revoke (`functions/apple-auth.js`), `apple_tokens/{uid}` closed to every client.
  Rulings: the exchange sends no `redirect_uri` (the iPhone sheet's code has none; a Services-ID
  code would need one); a token is kept only when the caller's linked Apple ID is its own; Apple's
  `invalid_grant` counts as already revoked; deletion deletes the document even when the revoke
  fails (least retention — the grant may then stay in the parent's Apple ID settings until they
  remove it).
- **The linking seam** (Task 2): `AccountLinking` (`FirebaseAccountLinking`, `IosAccountLinking`),
  `SignInMethod`, `LinkFailure`, `unlinkRefusal`. Ruling: a phone number or another provider is not
  counted as a sign-in method (the app offers none), so such an account sees e-mail as its last.
- **Apple on Android** (Task 3): Firebase's web flow behind `BuildConfig.APPLE_SIGN_IN`
  (`-PCOPLANLY_APPLE_SIGN_IN`, on in debug, off in release); a closed sheet is a cancel. Ruling: a
  failed pending link restarts the sheet, so a rare in-use error may show only after a second sheet.
- **Apple on the iPhone** (Task 4): the system sheet (`AppleSignInBridge.swift`), Firebase through
  GitLive, the code exchanged after Firebase signs in. Ruling: the nonce is made in Kotlin and Swift
  gets only its SHA-256. `CoplanlyAppleSignIn` in Info.plist (YES in Debug, NO in Release) and the
  `com.apple.developer.applesignin` entitlement.
- **The sign-in screen and the new-account question** (Task 5): the Apple button (the system's on
  the iPhone, Apple's artwork on Android); "Already use CoPlanly?" once per uid after an Apple or
  Google sign-in Firebase reports as new, whose "Sign out and try again" deletes the empty account
  first; the generic "signs in another way" sentence. Apple's name seeds a blank profile name and
  never overwrites one.
- **Sign-in methods** (Task 6): Settings → Account's row and screen. Ruling: with the flag off, an
  Apple already linked stays listed and removable; the flag gates only adding Apple.
- **Google Calendar on the iPhone** (Task 7): `IosGoogleCalendarAccount` and
  `IosGoogleCalendarSignIn` in place of `NoGoogleCalendar` and `NoGoogleCalendarSignIn`;
  `GIDServerClientID` from `COPLANLY_GOOGLE_WEB_CLIENT_ID` (blank draws no row). Disconnect and
  sign-out revoke at Google's endpoint and call `GIDSignIn.disconnect`, best effort, after the local
  clear. GoogleSignIn-iOS cannot force a refresh token, so a reconnect after a revoke that failed may
  get none and lapse to "reconnect" after about an hour.
- **The record** (Task 8): CLAUDE.md, this entry, the legal documents, the console steps in
  `iosApp/README.md` and `functions/README.md`, and device check §3.42.

**Open after part A:**
- **The owner's console steps** (`functions/README.md`, "Sign in with Apple"): the capability, a
  Services ID with Firebase's return URL and a key in the Apple Developer account; Apple enabled in
  Firebase Auth; the five `APPLE_*` values in `functions/.env`; then the flag on in release as its
  own pull request. The App ID needs the capability before any device or Release build signs.
- **The branch-wide CI run** and **device check §3.42** (Apple on a phone, linking each way, the
  token gone from "Apps using Apple ID", Google Calendar on an iPhone).
- **The deploy**: `firestore.rules` (`apple_tokens`) and the functions.

Still owed from part A, beyond the stand-ins listed above: ~~in-app account deletion on the iPhone
before the App Store~~ (done in part B's Task 11, `IosAccountDeletion`), and the minor findings the
task reviews deferred to the final review of part A.

**Phase 4, part B — request clocks on the server: built, not deployed** (November 2026; MON-25, spec
`docs/superpowers/specs/2026-11-17-iphone-phase-4b-server-clocks-design.md`, plan
`docs/superpowers/plans/2026-11-17-iphone-phase-4b-server-clocks.md`). A request's deadline notice
and its "No answer" end run in the scheduled `sweepRequestClocks` for both platforms, so the iPhone
needs no job at a set time for them; MON-25's entry says what was built and the deploy order. The
stand-ins `NoRequestClockJobs` and `NoRequestClockNotices` then stood for the answering parent's
reminders alone, and the server's two pushes reached an iPhone only once it registered a push token:
both came in part C.

**Phase 4, part C — pushes and local notifications: built, not deployed, awaiting the branch-wide CI
run, the owner's console steps and the device check** (November 2026; spec
`docs/superpowers/specs/2026-11-17-iphone-phase-4c-pushes-design.md`, plan
`docs/superpowers/plans/2026-11-17-iphone-phase-4c-pushes.md`). CLAUDE.md items 9, 15 and 42 and
"Phase 4's part C" hold the rules. Owner decisions of 17 November 2026: one push token per account;
the request reminders move to the server for both platforms; one shared Kotlin wording; the neutral
fallback is accepted until Apple grants the filtering entitlement. What it built, task by task:

- **`:push-wording`** (Tasks 1–2): a Kotlin Multiplatform module that depends on nothing of ours,
  holding every notification's wording — `PushWording` (the push types), `CardWording` (a chat
  card's push text; `ActivityCardText` reads the same decisions), `ReminderWording` (event, child
  support and request reminders) — over `WordingStrings` and `ReaderClock`. Android reads its own
  resources (`AndroidWordingStrings`, the app's `AndroidReaderClock`); the iPhone the `PushStrings`
  `.strings`/`.stringsdict` files `tools/ios/generate-push-strings.js` writes from the same XML for
  the keys in `push-keys.txt`. Android's text is unchanged byte for byte (`PushWordingGoldenTest`
  against `LegacyPushText`, the old code kept in the app's tests as the oracle). Rulings: the
  oracle stays for this part, as Gson stayed for `StoredJson`; the iPhone's plural quantity is picked
  in Kotlin (`PluralQuantity`, CLDR's integer rules) and its text read from the `.stringsdict`;
  `ActivityAnnouncement` moved to the module, `:shared` exposing it as `api`; `AndroidReaderClock`
  stays in the app (moving it would make the module depend on `:shared-ui`).
- **The server** (Task 3): every FCM message carries an `apns` alert with a fixed neutral text
  (`CoPlanly` / "You have a new update in CoPlanly."), `mutable-content`, a thread and a collapse
  id; `data` and `android` unchanged. The server-only type `request_reminder` (item 15's four
  places; its strings are the former local reminder's `request_notice_reminder_*`). The profile's
  `users/{uid}.timeZone` (an IANA name, at most 64 characters, the owner's), written once per
  account per process.
- **The request reminders on the server** (Task 4): `functions/reminder-plan.js` ports
  `ReminderPlan` (a shared fixture with `ReminderPlanFixtureTest`); the sweep sends a
  `request_reminder` at each planned time from the phone's plan, else its own made in the profile's
  zone, never at night (a late one waits for 08:00 or is dropped past the deadline), never for a
  request that no longer waits. Rulings: a third server field, `serverLastReminderAt`, says which
  planned times were acted on, so a reminder is never sent twice whichever plan named it; with no
  zone nothing is planned; overdue reminders go as one push; "N of M" is clamped so it never reads
  more sent than planned; with no zone stored a reminder from a phone's plan may go a few minutes
  into 21:00 when the sweep is late (accepted). The phones' reminder path is deleted
  (`RequestClockNotices`, `RequestClockSteps`, the app's `RequestNotices`); `RequestClockScheduler`
  keeps `cancelAll` and `RequestClockWorker` stays, so an older build's queued jobs finish without
  acting and are cleared at sign-out.
- **Registration on the iPhone** (Task 5): `IosPushRegistration` (in place of `NoPush`) over
  `PushTokenBridge.swift`; `IosPermissions` (in place of `NoPermissions`) asks for the
  notification permission in context; `LaunchLinks.forPush` and `IosApp.openPush` open a tapped
  push on its family (`PushDestination.forType`, now the one table Android's `PushRouting` reads);
  `AppGroupShare` writes the signed-in uid and the app's language to `group.app.coplanly`
  (`coplanly.push.uid`, `coplanly.push.language`), cleared at sign-out. Rulings: the Swift token
  bridge takes callbacks, not `suspend`; a token refreshed during a sign-out is never written to the
  departing uid (`detachedUid`); the emulator build never touches Firebase Messaging.
- **The Notification Service Extension** (Task 6): `iosApp/CoPlanlyNotifications/`, linking only the
  `PushWording` framework, words each push in the shared language, and leaves the neutral fallback
  for another uid, a type it cannot word, or no time left. The XCUITest `PushUITests` drives it with
  `simctl push`. Rulings: the memory gate (20 MB) reads the physical footprint and its peak, not the
  resident size, and warns when no log line came; a Debug-only launch hook asks for the permission
  for the UI test alone.
- **Local reminders on the iPhone** (Task 7): `IosEventReminders` and `IosSupportReminders` (in
  place of `NoEventReminders` and `NoSupportReminderJob`) over one book, `IosLocalReminders`, at most
  60 pending. Rulings: the child support reminder fires at 09:00 local on its day (Android: the
  worker's first run after 08:00); a month counts as reminded once its time passes, even with
  notifications off (iOS gives no hook when one is shown); nothing is planned for an account the
  account check has not run for; a late reminder on a month's last evening is dropped for the next
  month.
- **The record** (Task 8): CLAUDE.md, this entry and MON-25's, the legal documents (APNs as a
  processor, the profile's time zone, reminders sent by the server), `functions/README.md`'s deploy
  order and device check §3.43.

**Open after part C:**
- **The owner's console steps** (`iosApp/README.md`, "Pushes"): the Push Notifications and App
  Groups capabilities, the APNs key in the Firebase console, and the application for
  `com.apple.developer.usernotifications.filtering`.
- **The deploy**, in order (`functions/README.md`): `firestore.rules` (the bounded `timeZone`), then
  the functions, then `backfillRequestClockSchedule` again so the clocks already open get their
  reminders, then the client builds.
- **The branch-wide CI run** (the push test and the extension's memory on the simulator) and
  **device check §3.43** (APNs works only on a device).
- **Counsel**: Apple's APNs as a processor and its transfer basis (`DPIA.md`'s actions).
- **Deferred minors**: the iPhone ignores the phone's own 12/24-hour switch (screens, extension and
  reminders follow the language's default); a recurring event's next occurrence is armed only at
  the next re-arm; the language rule is repeated in `appReminderWording` and `readerLanguageTag`;
  the zone is written once per process, so a traveller's zone moves on the next start.

**Phase 1's stay list** — the domain files still under `app/src/main/java/com/coparently/app/domain/`,
each with what keeps it there. Phase 2 moves them with Hilt's replacement and the data layer, or
converts their dates.

| File | Why it stays |
| --- | --- |
| ~~`usecase/CreateEventUseCase.kt`, `UpdateEventUseCase.kt`, `DeleteEventUseCase.kt`~~ | moved to `shared-data/src/commonMain/` in phase 2's Task 8f (the data layer's `Analytics`, `CrashReporter` and `logger`; `kotlin.uuid.Uuid` for the new id) |
| ~~`usecase/GetEventsUseCase.kt`, `EventValidator.kt`~~ | moved to `shared-data` in Task 8f with the use cases |
| ~~`usecase/EventUseCases.kt`~~ | moved to `shared-data` in Task 8f |
| ~~`error/ErrorHandler.kt`~~ | moved to `shared-data` in Task 8f: `Connectivity.isOnline()` (which `NetworkMonitor` answers from the system, as before), `kotlinx.io.IOException` (`java.io.IOException` on Android) and an `expect`/`actual` `isPermissionFailure` (`SecurityException` on Android) |
| ~~`activity/ActivityAnnouncer.kt`~~ | moved to `shared-data/src/commonMain/` in phase 2's Task 8c (Koin, the common `logger`, `kotlin.uuid.Uuid`) |
| ~~`model/MessageTemplate.kt`~~ | moved to `shared-ui/src/commonMain/` in phase 2's Task 11 (slice 11b), with the chat's templates sheet: its resources Compose Multiplatform's `StringResource`s, which `shared/` cannot name. The list is empty |
| ~~`repository/FamilyDocumentRepository.kt`~~ | moved to `shared-data/src/commonMain/` in phase 2's Task 8j (not `shared/`, which has no kotlinx-io): a local copy is a kotlinx-io `Path` where it was a `java.io.File` |
| ~~`review/MonthStatsWire.kt`~~ | moved to `shared/` in phase 2's Task 8i; the month is `IsoText.yearMonth`, `java.time.YearMonth`'s text for every year |
| ~~`export/CommunicationRecord.kt`, `CommunicationRecordBuilder.kt`, `CommunicationRecordCsv.kt`, `PlanCsvRows.kt`, `RecordFormat.kt`, `RecordJournal.kt`, `RecordPlanLayout.kt`~~ | moved to `shared/` in Task 8i on kotlinx-datetime: the printed times were `RecordTimeText` already, an event document is read by `IsoText.parseDateTime`/`parseDate` (`ISO_LOCAL_DATE_TIME`, `LocalDate.parse`), and the message window is `RecordWindow`, held on the iOS simulator by `RecordWindowVectorsTest`'s literal `java.time` instants for midnight-gap days (on the JVM kotlinx-datetime is `java.time` itself) |
| ~~`export/RecordLayout.kt`, `RecordVerificationLayout.kt`~~ | moved to `shared/` in Task 8i with the record |
| ~~`school/SchoolEvents.kt`, `SchoolTimetable.kt`, `SchoolImportPlanner.kt`, `SchoolImportItems.kt`~~ | moved to `shared/` in Task 8i; the event ids hash `Utf8.encode` and a fingerprint's times are `IsoText.dateTimeShortest` (`SchoolImportParityTest` against `MessageDigest` and `java.time`), and the Bakaláři parsers followed to `shared-data` |
| ~~`payments/Payment.kt`~~ | moved to `shared/` in phase 2's Task 8e on kotlinx-datetime's `YearMonth`; the month's text is `IsoText.yearMonth`, `java.time.YearMonth.toString`'s byte for byte (no `+` above 9999) |
| ~~`support/SupportAgreement.kt`, `SupportReminderRule.kt`~~ | moved to `shared/` in Task 8e on kotlinx-datetime (`onDay`, `minusMonth`, `yearMonth`) |
| ~~`changerequests/RequestInbox.kt`, `FamilyAgreements.kt`~~ | moved to `shared/` in Task 8e, with `SupportProposal` |
| ~~`guests/GuestGrantPolicy.kt`, `GuestAccessDuration.kt`, `friends/FriendAccessDuration.kt`~~ | moved to `shared/` in Task 8e on `kotlin.time`'s `Instant` and `Duration`; an expiry is `toEpochMillisExact`, which throws where `Instant.toEpochMilli` threw |
| ~~`journal/JournalEntry.kt`, `repository/JournalRepository.kt`~~ | moved to `shared/` in Task 8f on kotlinx-datetime's `LocalDate`, the type the journal's Room row already held |
| ~~`receipts/ReceiptScan.kt`, `ReceiptParser.kt`~~ | moved to `shared/` in Task 8i on kotlinx-datetime's `LocalDate`, NFD through `canonicalDecomposition` |
| ~~`chat/MessageReport.kt`~~ | moved to `shared/` in Task 8i; the time is `IsoText.dateTime` of the whole second plus `Z`, `Instant.truncatedTo(SECONDS).toString()`'s text (`MessageReportTest`) |
| ~~`ai/AiAssist.kt`~~ | moved to `shared/` in Task 8i on kotlinx-datetime's `YearMonth`; the callable's month is `IsoText.yearMonth` |
| ~~`repository/FriendRepository.kt`, `repository/ProfessionalRepository.kt`~~ | moved to `shared/` in Task 8e with kotlinx-datetime's `LocalDate` windows |

**Two decisions the code cites** (phase 1, recorded here because the working ledger is not in
the repository):
- **The seasonal layer's name codec keeps its own percent-encoding.** `SeasonalLayerCodec` writes a
  name the way `encodeURIComponent` does (a space is `%20`), not as `URLEncoder` (a space is `+`),
  so it does not use the shared `PercentCodec`; its functions were ported unchanged, and its decoder
  is strict — malformed UTF-8, an overlong form, an encoded surrogate or an escape cut short leaves
  the entry unreadable and kept verbatim (CLAUDE.md item 30). The wire is byte for byte what it was.
- **A surrogate written as UTF-8 follows Unicode.** `PercentCodec.decode` (the install referrer and
  the message report only) equals `URLDecoder` on every input but one class: bytes `ED A0..BF …`,
  for which the JDK writes one U+FFFD and `Utf8Decoder` writes one per maximal subpart, as the
  Unicode Standard (§3.9) prescribes. The parity tests compare with the desktop JDK the unit
  tests run on, and nobody has measured what Android's own class library answers for this class,
  so the JDK's count is not a known Android contract; neither caller can tell the difference in
  practice. `PercentCodecParityTest` compares every other input with the JDK and holds this class
  to Unicode's count. An on-device parity check is carried into phase 2.

`UnansweredRows` and `ClocksAt.governing` are public in `:shared` only for `RequestInbox` and
`OtherFamiliesSignals`, and carry `@InternalSharedApi` (an error-level opt-in) until those move;
then they become `internal` again and the marker goes. `UnansweredRows` did when `RequestInbox`
moved (phase 2, Task 8e). `governing` lost its marker when `OtherFamiliesSignals` moved to
`:shared-data` (phase 2, Task 8h), and stays public, because that is another module.

**Carried into phase 2** (found in phase 1's reviews; none changes what a parent sees, and the
bytes are identical on Android). Kept as the record of each step; what phase 2 left open is in
"Carried to phase 3", above:
- **`java.time` beyond the edges** in app code, converting losslessly with kotlinx's own
  converters: ~~the calendar's day model (`EventsByDay`, `OpeningHour`, `MiniMonthModel`,
  `DayWeekView`, `queryRangeFor`) and the holiday lookups it converts at~~ (kotlinx-datetime since
  phase 2, slice 11c); the ~~event, expense and change-request~~ forms (the change request's
  since slice 11d, the expense form's since slice 11e), whose `rememberSaveable`
  state is Java-serialised (give each saved date a `Saver` over its text, never a raw kotlinx value —
  the event form's are `common/DateTimeSavers.kt`'s since phase 2, slice 11c); `AnswerByField`'s picker,
  `VaccinationListEditor` and the child-info `DatePickerDialog`; ~~`RequestTime.zone()` (`ZoneId`)~~
  (a kotlinx-datetime `TimeZone` since phase 2, Task 8h), `RequestsRowText` and `answerByText`; ~~`ExpenseViewModel.selectedMonth` (java `YearMonth`, shared
  with the calendar's paging)~~ (kotlinx-datetime since phase 2, slice 10d; the paging's direction since
  slice 11e); ~~`UnassignedRecord.date`~~ (kotlinx-datetime since phase 2, Task 8i).
- **One idiom for "now"**: `java.time.LocalDateTime.now().toKotlinLocalDateTime()` in
  `AddEditEventScreen`, `ChatViewModel`, `HomeViewModel` and `ChangeRequestViewModel`, beside
  `wallClockNow()` elsewhere. They are equal; use `wallClockNow()`.
- ~~**Gson to kotlinx.serialization**~~ **Done (phase 2, Task 3, November 2026)**: `StoredJson`
  (`shared/…/domain/serialization/`) writes every stored and sent JSON text byte for byte as Gson
  did and reads what Gson read; `GsonParityTest` and `StoredJsonVectorsTest` hold it to Gson's
  output. Gson stays only as a test oracle; Google's calendar client, which brought one, left in
  Task 5.
- ~~**HTTP on Ktor**~~ **Done (phase 2, Task 5, November 2026)**: the `:shared-data` module holds
  the Bakaláři client and school directory and Google Calendar's `events.list` on Ktor 3.5.1
  (OkHttp engine on Android, which brings OkHttp 5.3.2; Darwin on iOS — Ktor 3.6's OkHttp 5.5 needs
  compileSdk 37, so Ktor moved with AGP 9: 3.6.1 and OkHttp 5.5.1 since Task 13). OkHttp's own declaration,
  MockWebServer, google-api-client and google-api-services-calendar left the app, with the Calendar
  models' keep rules and their R8 probe case. Each request is pinned to the bytes the old clients
  sent (`BakalariRequestShapeTest`, `GoogleCalendarRequestShapeTest`), and school addresses to
  OkHttp 4.12's reading of them (`WebAddressVectorsTest`), because event ids hash them. The
  Bakaláři parsers stay in the app with the `java.time` school domain they build. Still to run on a
  phone: `docs/DEVICE-CHECKLIST.md` §3.18 and §3.9's Google Calendar import, once, on this build.
- ~~**Platform services behind interfaces**~~ **Done (phase 2, Task 6, November 2026)**:
  `shared-data/…/data/platform/` declares `Logger`, `AppDirectories`, `SecurePreferences`,
  `CrashReporter`, `Analytics` and `Connectivity`. On Android each is the class that already did
  the work — `android.util.Log` behind the ambient `logger`, the `Context`'s directories,
  `EncryptedPreferences` (still in the app, unchanged in package, name and constructors, because
  the `upgrade` seed builds it), `CrashlyticsManager`, `AnalyticsManager` and `NetworkMonitor` —
  so nothing stored or sent moved; `TelemetryConsentApplier` stays the one switch. On the iPhone:
  one Keychain item (`SealedSecurePreferences` over `KeychainTextStore`, readable after first
  unlock, this device only), the app container with `no_backup` excluded from backup,
  `NWPathMonitor`, and no-ops that collect nothing until phase 4. `SecurePreferencesContractTest`
  holds both stores to one contract (the Android copy, `EncryptedPreferencesContractTest`, repeats
  it under Robolectric). `PreferenceKeys` and `PreferenceBlobCodec` moved to `commonMain`, the
  codec on `kotlin.io.encoding.Base64` with the same bytes. The data layer's `Log` calls, its
  preference, crash and analytics users and its three directory readers now go through the
  interfaces, and so do the event use cases, `ActivityAnnouncer` and `ErrorHandler`: what keeps
  them in the app now is `java.util.UUID` (`CreateEventUseCase`, `ActivityAnnouncer`) and
  `ErrorHandler`'s `NetworkMonitor.isOnline()`, a synchronous question `Connectivity`'s
  `StateFlow` answers only while collected, and they move into `shared-data` with Task 8. What still imports `android.*` in `data/` is Task 7's (SQLCipher,
  the passphrase) and Task 8's: string resources, notifications, `Uri` and the content resolver,
  plain `SharedPreferences` (the account-switch guard, the install referrer), `Base64` and the
  Keystore in `EncryptionManager`, the PDF writer, ML Kit, dictation and the Credential Manager.
  The contract and the store run under Kotlin/Native on the simulator over an in-memory store;
  `KeychainSecurePreferencesTest` runs over the real Keychain since phase 3's Task 5, in `ios-app` on
  a booted simulator (a standalone test binary has no Keychain: every call answers
  `errSecNotAvailable`, −25291, so `shared-ios` leaves it out of its run).
- ~~**Room on Kotlin Multiplatform**~~ **Done (phase 2, Task 7, November 2026)**: the database is
  in `:shared-data` on Room 2.7.2 for Kotlin Multiplatform — the entities, DAOs, `Converters` and
  `CoPlanlyDatabase` (with `@ConstructedBy`) in `commonMain`, Room's processor run there for
  Android and both iPhone targets, the app running none. The schema is unchanged: no version bump,
  no migration, and Room still writes `app/schemas/…/46.json`, which `build-test` and now the
  `shared` job's iOS export must leave untouched. The entities' date columns are `kotlinx.datetime`
  and `Converters` writes them through `IsoText`, the text `java.time`'s ISO formatters wrote
  (`ConvertersParityTest` against the old converter, both directions); the mappers lost their
  bridging calls. On Android, `DatabaseMigrations`, SQLCipher's `security/`, `EncryptionManager`,
  `CrashlyticsManager` and `buildCoPlanlyDatabase` moved to `androidMain` with their packages,
  names, constructors and `@file:JvmName("DatabaseModuleKt")`, so the `upgrade` seed still calls the
  base build's; the 41 legacy migrations stay Android's, and one written from 47 on goes in
  `commonMain` against `SQLiteConnection` (`ConnectionMigrationOnSqlCipherTest` runs that shape
  over SQLCipher's open helper). On the iPhone, `buildCoPlanlyDatabase(AppDirectories)` opens it on
  the bundled SQLite driver in `no_backup/databases/`, with `NSFileProtectionComplete` on the file
  and its `-wal` and `-shm` siblings and no SQLCipher (owner answer 1, design §9.1);
  `IosDatabaseTest` round-trips a row in every table there. The schema is exported through the
  `room.schemaLocation` KSP argument, as the app did; the Room Gradle plugin was not tried, since
  Google's Maven repository is unreachable from the cloud sessions. Still to run on a phone: an install
  over the previous build (`docs/DEVICE-CHECKLIST.md` §2.1), and on an iPhone, that the database
  is unreadable while the phone is locked.
- ~~**The data layer to `shared-data`**~~ **Done (phase 2, Task 8, slices 8a–8j, November 2026)**:
  every data-layer class both apps need is in `:shared-data` with its package, name and constructor
  parameter names, on seams the platform answers (`FirestoreClient`, `CallableFunctions`,
  `SignedInUser`, `PushQueue`/`PushDevice`, `AccountConsistency`, `RequestClockNotices` (deleted in
  phase 4's part C), `SchoolImportWordings`/`SchoolImportScheduler`, `GoogleCalendarConnectionSource`, and in Task 8j
  `StorageBucket`, `PickedFiles` and `ExportVerifyAddress`), and the wire contracts ran with no
  fixture diff at every slice (all but the messages' contract now in both modules' lists). Task 8j,
  the last: the shared files (`data/files/` on kotlinx-io, hashed a buffer at a time through
  `Sha256.digestOf`), the chat outbox and the vault's repository, the session's profile
  synchronizer and account source, `ExportReceipts` on `CallableFunctions`, the events and
  revisions wire contracts, and the iPhone's `platformDataModule`, which binds every seam (stand-ins
  where the iPhone has nothing yet; a Koin `verify()` of `dataModules` with those types resolves).
  **What stays in the app, on purpose**: every `Worker` and WorkManager scheduler, the notification
  managers and `PushNotifier`, `CoPlanlyMessagingService`, `FcmService` and `FirebaseAuthService`
  (they implement the seams), the Credential Manager classes, `FirebaseImageStorage` (a `Bitmap`'s
  re-encoding), `RecordPhotoFetcher` (Coil), the two Android halves of the file seams,
  `ExportFileWriter` (`PdfDocument`), `data/mlkit/`, `data/dictation/`, the string-resource wordings,
  `EncryptedPreferences` (the `upgrade` seed builds it), `AccountSwitchGuard`,
  `AccountDeletionService` and `DeviceTraces` (a plain `SharedPreferences` file, the Functions SDK,
  the push token, a `Context` and the notification manager), the AI assist's repository, the install
  referrer and `MinorUnits` (`BigDecimal` for the screens). Not done in Task 8, and carried: the
  school data tests still run in the app over `EncryptedPreferences` (a `SecurePreferences` fake would
  let them move and `BakalariAuthorizer.on`/`SchoolImporter.on` become `internal`, but their
  Bakaláři samples are the app's test resources, shared with the parser tests); `EventDocument` keeps
  `@InternalSharedApi`, because the app's tests compile `wire/` and `ChatEventCardViewModelTest`
  uses it; and the iOS test that signs in on the Auth emulator and reads an event written from the
  JVM (Task 8 Step 4) waits for the iPhone app's sign-in in phase 3.
- **`:shared-ui` and the strings** — **slice 9a done (phase 2, Task 9, November 2026)**: a new
  module on Compose Multiplatform 1.9.3 (not 1.10, which lifts Compose past the BOM; 1.9.3's Android
  artifacts already lift androidx Compose runtime and foundation one patch, to 1.9.4) holds every
  string, plural and string array in `composeResources/values*/` — the 63 files of each locale moved
  from `app/src/main/res/` with `git mv` — and generates `Res` (`com.coparently.app.resources`). The
  app's `stringsToAndroidRes` task copies the same files byte for byte into a generated resource
  directory of every variant, so `R.string` and every Android-only reader keep Android's reading.
  `:shared-ui` makes the iPhone's one framework, `Shared` (static, exporting `:shared` and
  `:shared-data`); `:shared`'s own is gone. Reading CMP 1.9.3's resource plugin (and running its
  conversion over the real files on a scratch build) showed it unescapes only `\n`, `\t`,
  `\uXXXX` and `\\`, keeps whitespace and an unescaped `"`, and formats only `%<n>$s`/`%<n>$d`:
  the 126 apostrophes written `\'` and two quotes written `\"` are now `\u0027`/`\u0022` (the
  same text to aapt2), and an English line whose straight quotes aapt2 silently dropped
  (`settings_language_description`, unused) now shows them on both. `StringsParityTest` and
  `PluralsParityTest` (Robolectric) compare both readings of every key in five languages, plural
  counts 0–200, and check 7 of `check-invariants.js` refuses the differences offline. **One stands**:
  `%%` beside arguments in the three `expenses_split_shares_*` keys, which `String.format` prints as
  `%` and CMP as `%%`, and which no spelling fixes; they stay `R.string`-only and need a wording both
  read alike before `SplitShares.kt` moves (Task 11). *(Slice 11e: they take the percent sign as an
  argument, `expenses_percent_sign`, and read alike; the exception is gone from check 7 and the
  parity test.)* (The branch's full CI run passed with it; the
  parity tests read Compose Multiplatform's strings through their own context fallback, because
  Robolectric installs no content provider from the manifest — see slice 9b.)
- **The theme and the design system's components** — **slice 9b done (phase 2, Task 9, November
  2026; CI green, the screenshots unchanged)**: `presentation/theme/` moved whole to `:shared-ui`'s
  `commonMain`, packages unchanged, with an `expect` and its Android code for each thing only
  Android answers (the system bars, the system contrast level, reduced motion, the adaptive
  dimensions) and an iPhone `actual` for each (nothing, standard contrast, Reduce Motion, the
  window and VoiceOver). The four Onest files are Compose Multiplatform resources
  (`composeResources/font/`, `Font(Res.font.…)`): on Android the same bytes from the APK's assets
  through the same `Font.Builder` with the same weights, so the screenshot baselines should not
  move, which the `screenshots` job's verify is the check of. `Typography` is the scale without a
  typeface (the widget reads it), set in Onest in composition. The theme's six JVM tests moved with
  it (`androidUnitTest`, `androidHostTest` since Task 13, run by the `shared` job). From
  `presentation/common/`, the primitives
  CLAUDE.md's design refresh names and their helpers (`DesignSystem`, `StickyActionBar`,
  `InlineBanner`, `ErrorState`, `ConfirmationDialog`, `ExpandableDetails`, `ConnectivityBanner`, …,
  seventeen files) moved, their labels read with Compose Multiplatform's `stringResource`; what
  stays and why is CLAUDE.md's "Where a `presentation/theme/…` … path lives". Every Robolectric test
  now runs `RobolectricTestApplication`, which hands Compose Multiplatform's reader the context its
  content provider would. `PerAppLocaleTest` checks that Compose's `Locale.current`, which those
  labels' language follows, follows the app's language too; on Android 12 and older that rests on
  AppCompat setting the default locale, unproven until the API 26 and 30 legs run. **Then slice
  9c** (below): `UiText` in its Compose Multiplatform form, with `ErrorText` and `UiState`.
  **Decided, the owner's language rule** (owner, 4 November 2026, slice 9d; it replaces option
  (a), which was built as `ResolvedAppLocale`, corrected after 9c's review and then removed): the
  app speaks **the phone's first language when it ships it, otherwise English, and a per-app
  choice wins**; the phone's later languages are never used. **The English fallback is European
  English, `en-150`** (owner decision of the same day, after slice 9d's review, finding I1): the
  fallback first kept the phone's region (`sk-SK` read `en-SK`), but CLDR had no `en_SK` (nor
  `en_PL`, `en_ES`, `en_HU`, …) before release 47, so every Android the app runs on fell back to US
  English there — a 12-hour clock, the month before the day. `en-150` has data on all of them:
  English words, `HH:mm`, `d MMM y` ("4 Nov 2026"), `dd/MM/y`, Monday first, and an amount with the
  symbol after it ("1.234,50 €" on Android 8–10, "1,234.50 €" from Android 11, whose CLDR 36
  dropped en_150's own decimal comma). The phone's region, which the currency hint and the
  onboarding's country guess need, is read from the phone (`DeviceRegion`: the first system
  locale's on Android, `NSLocale`'s on the iPhone), never from the locale the app speaks. Request
  notices and event reminders decide 12 or 24 hours in the context they are worded in, as pushes,
  the widget and the activity do, so a Slovak phone on "use locale default" reads 24 hours
  everywhere. `AppLanguageRule` (`shared/`, pure, tested on the JVM and
  iOS) decides it; on Android `AppLocale` puts each activity's base context in that locale before
  AppCompat, hands every reader outside an activity (pushes, request notices, the reminders, the
  widget, the school import's titles, the pairing thread's name) a configuration context made for
  that use, sets the process's default locale to it (so Compose Multiplatform, `java.time` and
  number formats agree with `R.string`), and mirrors a below-13 per-app choice so a push in a cold
  process follows it too. No `localeFilters`: the activity's one-locale configuration already
  decides, and the system-drawn surfaces stay the system's. A phone in Slovak then Czech now reads
  English throughout, dates included; one in Irish then Czech reads English too, where Android
  alone read Czech. CI's first run, `AppLocaleTest`, `ShippedLanguagesTest` and `PerAppLocaleTest`
  are the checks, and `DEVICE-CHECKLIST.md` §3.6 the device's — the question was: the two readers fall back differently when the phone's first language is one the
  app does not translate. Android takes the first translated locale of the list; Compose
  Multiplatform 1.9.3 takes the first locale's language or `values/`. A phone in Slovak then Czech
  shows the app in Czech but the moved labels in English. Ways out: (a) set the process's default
  locale on Android to the locale Android's resources resolved (also moves `java.time`'s formatting
  language from the device's first to that one); (b) read the moved labels through `R.string` on
  Android behind an `expect`/`actual` until Compose Multiplatform falls back the same way; (c) leave
  it as a known gap until Task 11.
- **`UiText` in its Compose Multiplatform form** — **slice 9c done (phase 2, Task 9, November
  2026; CI green)**: `UiText`, `ErrorText` and `UiState` moved to `:shared-ui`'s
  `commonMain`, package unchanged. `UiText.Res` and `UiText.Plural` hold Compose Multiplatform's
  `StringResource` and `PluralStringResource`, so the 25 ViewModels, state helpers and screens that
  build one name `Res.string`/`Res.plurals` with the same keys and arguments; `Date` and `Weekday`
  carry kotlinx-datetime's `LocalDate` and `DayOfWeek` and are worded by an `expect`
  (`rememberReaderDates`: on Android `java.time`'s medium date and full day name in the
  configuration's first locale, exactly as before; on the iPhone Foundation's in the current
  locale). `asString()` reads through Compose Multiplatform; the fourteen snackbar and message
  lambdas (thirteen screens) that resolved with the Activity's `Context` now resolve through
  `rememberUiTextResolver()`, Compose Multiplatform's suspending readers in the composition's own
  resource environment, so a lambda speaks the language the screen does. Every argument that
  reaches a `%<n>$d` is an `Int`, no key read through `Res` holds a `%` other than
  `%<n>$s`/`%<n>$d`, and the three `%%` keys
  (`expenses_split_shares_*`) are read by `SplitShares.kt` through `R.string`, never through a
  `UiText` *(until slice 11e, which made the sign an argument)*. `UiTextParityTest` (Robolectric, five languages) compares both resolutions with what
  Android's resources and `java.time` made of the same samples; the screenshot baselines should not
  move. Task 9's Steps 5 and 6 are what remains of it.
- **The ViewModels to `:shared-ui`** — **done (phase 2, Task 10, November 2026; slices 10a–10f,
  each reviewed and built in CI; the two sign-in ViewModels followed with their screens in slice
  11f)**. Slice 10a: the infrastructure (JetBrains' multiplatform `lifecycle-viewmodel` 2.9.6,
  which is androidx's 2.9.4 on Android and lifts the app's lifecycle artifacts there;
  `koin-core-viewmodel` 4.1.1 for `viewModelOf` in common code; coroutines-test and Turbine in
  `commonTest`, MockK in `androidUnitTest`, `androidHostTest` since Task 13), `:shared-ui`'s
  `uiModules` and `platformUiModule` (included in the app's `appModules`), and the shared state
  every ViewModel reads:
  `ParentsSource`, `FamilyKindSource`, `FamilyMembersSource`, `CoParentOnScreen`, `Loadable`,
  `FormDraft`, `NamedParent`, `ParentNames`, `ParentLabels` and `PhotoOwner`, packages unchanged,
  with their tests (on `kotlin.test` in `commonTest` where nothing is mocked); then `common/`'s four
  tree-wide ViewModels (the offline banner's on the data layer's `Connectivity`, the family
  switcher's, the family view's and the palette's); then chat — the thread's ViewModel (its drafts
  in `SecurePreferences`, ids from `kotlin.uuid`), the attachment's (on `SignedInUser`, its files
  kotlinx-io `Path`s the screens open as `File`s), the event card's, the search's, dictation's, the
  suggested reply's with `AiAssistSession`, and the settle-up payment's — with `AiConsentManager`
  moved to `:shared-data`. On the iPhone, `platformUiModule` stands in for dictation and the AI
  assist (neither offered). **Slice 10b done**: the calendar's ViewModel (its filters
  and the dismissed custody change in `SecurePreferences`; its months, selection and custody lookup
  on kotlinx-datetime, which the calendar screen converts at its edge) with `CalendarViewMode`,
  `ParentFilter`, `CalendarSelection` and `CustodyHelper`; and the events' (the new-event draft and
  the custom types in `SecurePreferences`, the draft a stored model, so `:shared-ui` applies the
  serialization plugin) with the form's owner lookup. On the iPhone, `platformDataModule` now also
  stands in for a record's photo storage (nothing stored). **Slice 10c done**: custody
  — the schedule editor (which onboarding shares) with its form helpers, the seasonal layers with
  the holiday-fairness card, and the choice between two patterns that pairing can leave, with the
  parenting plan's source they quote and cite (`custodyUiModule`; JetBrains'
  `lifecycle-viewmodel-savedstate` 2.9.6, androidx's 2.9.4, for the plan question they are opened
  with). Then requests (`requestsUiModule`): the inbox's ViewModel, the change-request form's and
  the one source Home's row, the calendar's banner and the inbox count from, with the mini month's
  model and the day index it reads, both now on kotlinx-datetime, which the screens convert at their
  edge. **Slice 10d done**: the family (`familyUiModule`) — the Family tab's hub with
  the month's money it shares with Home (`MonthMoney` and the bundle it is computed from, split out
  of Home's ViewModel), Earlier families (its last day now a kotlinx-datetime date) and "Records
  without a family"; then expenses (`expensesUiModule`) — the Expenses screen's and form's ViewModel
  (its months now kotlinx-datetime, which the screen converts at its edge) and the settle-up
  dialog's, split out of the dialog. On the iPhone, `platformDataModule` now also stands in for the
  receipt's on-device text recognition (nothing read, nothing sent). Then payments and child support
  (`paymentsUiModule`, `supportUiModule`), on the signed-in account's seam; the support reminder's
  scheduler interface moved to `:shared-data` (the iPhone schedules nothing yet), and a typed amount
  is read by the new `DecimalText.parsePositiveAmount`, held to `BigDecimal`'s answers. **Slice 10e
  done**: settings (`settingsUiModule`) — Settings' ViewModel, on two new seams in
  `:shared-data` (`PushRegistration` for the push switch, `AccountDeletion` for the account's erasure,
  which the app's `FcmService` and `AccountDeletionService` answer; the iPhone offers neither yet)
  and its product events through `Analytics`, and the calendar-feed screen's. Then pairing
  (`pairingUiModule`), its error messages now Compose Multiplatform resources (the friend and
  professional screens read the same ones) and its QR code through a new `InviteQrCodes` seam the
  app answers with ZXing over the share sheet's link (the iPhone draws none yet), and onboarding
  (`onboardingUiModule`) with its steps. Then the session (`sessionUiModule`: the start destination's
  source and sign-out, on new `AuthSession` and `AccountTraces` seams beside `PushRegistration`, in
  sign-out's unchanged order) and the profile (`profileUiModule`). The login screen's and Google
  Calendar's connection ViewModels stay in the app until Task 11, because their sign-ins run on an
  Android activity (Credential Manager's sheet; Google Sign-In's intent and result). **Slice 10f**:
  the rest, in groups. First Home (`homeUiModule`: the dashboard's ViewModel, now on
  kotlinx-datetime, with its feed, the children's day and the Requests row's words, and "Later",
  kept in the sealed store), the month in review (`reviewUiModule`), stickers (`stickersUiModule`),
  the consents (`consentUiModule`; the child-health consent's manager moved to `:shared-data`) and
  the AI consent (`aiUiModule`). The 10e review's four notes came with it: on the iPhone one push
  stand-in for `PushDevice` and `PushRegistration`, as `FcmService` is one class on Android. Then
  the family's records: the child's and pet's records (`childInfoUiModule`, `petsUiModule`, on the
  signed-in account's, the analytics and the crash report's seams; a crash report keeps its
  identifiers through a new `CrashReporter.recordWithContext`), the contacts, the documents and the
  private journal (its day now kotlinx-datetime). Then the people outside the pair and the plan:
  family friends (`friendsUiModule`), a child's guest (`guestsUiModule`), professionals
  (`professionalsUiModule`, with the agenda both read-only calendars build, now on kotlinx-datetime)
  and the parenting plan (`parentingPlanUiModule`); with the last ViewModel in the app that read the
  co-parent on screen gone, those three helpers are `internal` to `:shared-ui` again. Then the
  export (`exportUiModule`; its file rendered and saved through a new `RecordFileWriter` seam the
  app's PDF writer answers, its range now kotlinx-datetime; the iPhone has no record file yet) and
  the school import (`schoolUiModule`). **Task 10 is done** but for the login screen's and Google
  Calendar's connection ViewModels, which move with their screens in Task 11.
- **The screens to `:shared-ui`** — **done (phase 2, Task 11, November 2026; slices 11a–11g, each
  reviewed and green in CI)**. Every "the iPhone for now" below is phase 2's: phase 3's part C gave
  the iPhone the share sheet, the pickers, the camera, images, payment codes, receipt reading and
  the export (above).
  Slice 11a, the foundation: the screens' three libraries in common code (`koin-compose-viewmodel`
  4.1.1, JetBrains' `lifecycle-runtime-compose` 2.9.6, Compose Multiplatform's `ui-backhandler`
  1.9.3, none moving an Android version), and `presentation/platform/`: one interface per thing a
  screen asks of the phone (share, pick, photograph, scan, dictate, ask a permission, hand a link or
  a file to another app, copy a credential, read the build's values), each saying whether it is
  available, provided by the shell through composition locals that throw when nobody provided them.
  Android's are today's code (`ProvideAndroidPlatform`, in `MainActivity`, `QRScannerActivity` and the
  screenshot frame); the iPhone's are stand-ins until phase 3 and 4. Then the date seam:
  `utils/ReaderDateText`, the app's date and time rules over kotlinx-datetime values for common
  code, whose Android half is `LocalizedDates.kt`'s `java.time` code itself (moved to `:shared-ui`'s
  `androidMain` with its names), so a moved screen prints exactly what it printed; the iPhone's is
  Foundation's. Then the image seam: `AppImage`, through which every image a screen loads is drawn,
  Coil 2 on Android exactly as each screen called it (the record photo fetcher and the image loader
  factory unchanged; no Coil 3), a placeholder on the iPhone for now.
  Then the rest of `presentation/common/` and `presentation/components/` those seams allow:
  the avatar, the photo strip and viewer, the signed-in row, the discard guard (Compose
  Multiplatform's predictive back, androidx.activity's on Android), the family switcher, the two
  panes, the list skeleton, the record-place mark and the notification and microphone requesters.
  What carries `java.time` or `@StringRes` to its callers moves with their screens. **Slice 11a
  done.** Slice 11b, chat: first the seams it needs beyond 11a's — a file's name and
  size (`FileDetails`), a QR code from text and shared as a picture (`QrCodes`, the settle-up
  payment code's ZXing and PNG on Android), money in the reader's conventions
  (`utils/ReaderMoneyText`, Android's `currencyFormat`, which moved with it) and a medium date for
  the day separators; then every chat screen and composable, with the event preview a card opens,
  the AI consent's rows, the stickers' wording and the message templates (the last file on phase
  1's stay list). Each Android call went behind a platform interface, the date seam or the money
  seam; the iPhone hides the attachment picker, the report, the IBAN's copy, the payment code and
  the thumbnails, as it has none of them yet. The previews and the dictation language's Android
  half stay in the app. **Slice 11b done.** Slice 11c, the calendar and the event
  form: first the helpers they read, onto kotlinx-datetime and Compose Multiplatform's resources —
  today's date, the date and time pickers, the "Answer by" block, holiday and event-type names, the
  member chips and the month-paging tween — each with a `java.time` twin in the app for the screens
  not yet moved; then the event form, onto kotlinx-datetime, its photo through the platform's picker
  (none on the iPhone yet, so no attach button there), its saved dates and times as ISO text (a
  kotlinx-datetime value Java-serialised into the Bundle goes through a proxy no R8 rule keeps). The
  calendar's screens are next, in one
  round: kizitonwose's multiplatform `HorizontalCalendar` 2.9.1 fits (kotlinx-datetime's months and
  days, Compose Multiplatform 1.9) and replaces the Android artifact in the same commit.
  The calendar's screens followed in a second round: the month grid on kizitonwose's multiplatform
  `HorizontalCalendar`, Day and Week view, the banners, the legend and the swap selection and sheet,
  on kotlinx-datetime and Compose Multiplatform's resources, with what they read from custody, the
  requests and the parenting plan, and the pull to refresh through the data layer's sync request.
  **Slice 11c done (both rounds).**
  Slice 11d, custody and the requests: first custody's screens — the setup screen with its
  overview and parts, the pattern form, contact windows, seasonal layers, the children's schedules,
  the holiday fairness card — with the custody-conflict screen and the plan's reference card, every
  day's name, date and time through the date seam, Back through Compose Multiplatform's handler.
  Then the requests: the inbox with its three sections, every card, the clocks' lines and the
  change request form (its saved proposal now kotlinx-datetime, kept as text), with child support's
  amount and month and a profession's name, which the inbox's rows read. The expense split's
  wording stays in the app until 11e rewords its `%%` strings; the inbox takes it as a parameter.
  **Slice 11d done.**
  Slice 11e, the family and the money: first the split's shares, which take the percent sign as an
  argument and so read alike in both string readers (the last exception check 7 made); then the
  Family tab, its earlier families and the records of no family, with the split's wording, the
  stickers' views, the family's two dialogs and Home's money text moved beside them, every amount
  through the money seam's `Double` overload, which is the `NumberFormat` call they made. Then
  Expenses: the month's list with swipe to delete, the summary header and its folded line, the
  analytics, the settle-up question and the expense form, its date a kotlinx-datetime day kept as
  text and its receipt's photo through the shell's picker and camera; on a phone with no picker,
  image loader or text recognition (the iPhone for now) the form offers no receipt and scans nothing.
  Then child support's screen, whose payer's reminder is offered only where the phone runs its job.
  **Slice 11e done.**
  Slice 11f, Settings, pairing, onboarding, the sign-in and the sync: first Settings — its five
  groups, the colour picker, the calendar links, the data sources, the region and country pickers
  and the consent screens — with the Google Calendar connection's ViewModel. Google's sign-in screen
  is the shell's (on Android the activity result it always was), the connection the data layer's;
  the language card, the links, the notification permission, the share and the clipboard go through
  the platform interfaces. On a phone with no push registration, no Google sign-in or no language
  picker of its own (the iPhone for now) Settings offers no push switch, no Google Calendar row and
  no language row — the Google sign-in through an unavailable stand-in the iPhone's shell provides
  (`ProvideIosShell`, added after the 11f review). (Since phase 4 the iPhone has both: the Google
  Calendar row from part A, the push switch from part C.)
  Then pairing and onboarding: the pairing screen, the invitation, the code card and the code field,
  and the four-step wizard, the invitation's share, copy and scan through the platform interfaces; on
  a phone with no QR drawing, share sheet, clipboard or scanner (the iPhone for now) the card draws no
  QR frame and offers no Share or copy, and the form no scan.
  Then the sign-in and the profile, with their ViewModel: the credential sheets are the shell's (on
  Android Credential Manager on the activity, as before), the account's calls and the wording of
  their failures the data layer's and the app's, every ordering rule unchanged; on a phone with no
  credential sheets (the iPhone for now) the sign-in offers neither Google nor a saved password, the
  shell (`ProvideIosShell`) providing an unavailable stand-in for them.
  **Slice 11f done.** Task 10's last two ViewModels moved with it.
  Slice 11g, everything else: first Home, the month in review and the stickers' shelf, their dates
  and amounts through the date and money seams (the same text on Android).
  Then the family's records — the child and pet records, the contacts and the guest's screen: their
  photo pickers, dialler and share sheet through the platform interfaces, with no add, dial or share
  affordance where the phone has none.
  Then the vault, the export and the journal: the vault's picker, camera and viewer and the export's
  share sheet through the platform interfaces; on a phone that cannot draw or share the record (the
  iPhone for now) the export offers no format. The app's `java.time` picker overloads are gone.
  Then family friends, professionals and the parenting plan: their codes shared through the share
  sheet, no Share button where there is none.
  Then the school import. **Slice 11g done: every screen is in `:shared-ui`** — the app
  keeps `MainActivity`, the widget, navigation (Task 12), the previews and the Android halves of the
  platform interfaces.
- **The navigation to `:shared-ui`, and a thin Android shell** — **done (phase 2, Task 12, November
  2026; slices 12a–12c; CI green on `ab97310a`, every job and the API 35 16 KB leg included)**. The navigation graph, its routes, the bar and the rail and the
  readable pane are in `:shared-ui`'s `commonMain` on JetBrains' multiplatform navigation-compose
  2.9.2 (androidx's 2.9.7 on Android, up from 2.9.3), the same code with its strings on `Res`, its
  route arguments read from the multiplatform `SavedState` as `Bundle` read them, and its
  `Uri.encode` replaced by `UriComponent`, held to `Uri.encode` byte for byte. `CoPlanlyApp(launch,
  darkTheme)` is the one composable a shell sets as its content, with the launch state (`AppLaunch`)
  beside the platform's capabilities; `MainActivity` keeps the splash, the launch intent (the family
  switch before any link, as before), the two activity-bound sign-ins and the theme preference, and
  calls it. `ShellBoundaryTest` keeps it that way: no `@Composable` in the app beyond the platform's
  Android halves, the QR scanner's screen, the widget and the previews, and no `ViewModel`. Proven on
  `ab97310a`: the screenshots verified unchanged, the emulator legs passed, and the UI tour matched
  `main`'s gallery at `d45b249` (334 screens, the same skips; the differences only clocks, codes,
  uids and timing). That androidx navigation-compose 2.9.7 leaves the app's Compose at the BOM's
  rests on that run; its module metadata was never read (Google's Maven repository is unreachable
  here). Still owed from 11g's review, now carried to phase 3 (above): hiding the export's ways in
  (Family, Earlier families, the chat) where the phone cannot draw or share the record, and
  narrowing the symbols Task 11 made public for app callers that have since moved. **For phase 3**: the
  iPhone's view controller composes `CoPlanlyApp` inside `ProvideIosShell` (nothing does yet), and,
  since `AppLaunch` carries no family, it must switch the family before it arms any link, as
  `MainActivity.readLaunchIntent` does (CLAUDE.md item 15).
- **Firebase on GitLive, first slice** — **done (phase 2, Task 8a, November 2026)**: the
  Firestore data sources, `PairingFunctions`, `GoogleOAuthFunctions`, `PushPayload` and the Google
  access types moved to `:shared-data`'s `commonMain` with their packages. They call
  `FirestoreClient`, a seam of plain values that names each operation (an update is never a set, a
  server read never answers from the cache, a snapshot says whether it holds this phone's
  unconfirmed write, the server's clock is a sentinel), answered by `GitLiveFirestoreClient` over
  GitLive 2.7.0 on both platforms; callables go through `CallableFunctions`, on the Android SDK on
  Android because GitLive cannot wrap a region-bound `FirebaseFunctions`. Platform halves cover
  what GitLive's common API cannot say: a snapshot as the SDK's own map with its metadata, and an
  integer increment (GitLive's Android `increment(Int)` is the SDK's double one). The Firebase BoM
  moved to 34.18.0 with GitLive; the iPhone links the Firebase 11.8.0 pods through the Kotlin
  CocoaPods plugin (`linkOnly`), cached in `shared-ios`. The wire harness runs from `shared-data`'s
  commonTest and the app's unit tests alike (CLAUDE.md item 5), `FirestoreSemanticsTest` pins the
  four semantics, and the R8 probe's `FirestoreWriteProbe` runs GitLive's encoder minified. Not yet
  checked here: that every Firebase AAR of BoM 34.18.0 has `minCompileSdk` ≤ 36 and Kotlin metadata
  ≤ 2.3 (Google's Maven repository is unreachable from the cloud sessions; CI's
  `checkDebugAarMetadata` is the check; the first CI run's `checkReleaseAarMetadata` passed at
  compileSdk 36), the first cold pod build against `shared-ios`' 45 minutes, and an iOS test
  against the emulators. **GitLive 2.7.0 is built on kotlinx-serialization 1.9.0 and coroutines
  1.10.2, and resolves to the project's 1.11.0 of both here**, a combination the spike never ran
  (it pinned serialization 1.9.0); GitLive implements `SerialDescriptor` itself. The R8 probe's
  `FirestoreWriteProbe`, the `e2e` job and `shared-ios` are what prove it, on the minified Android
  encoder, against the emulators and in the iOS link. Left for the next slices: `FcmService`,
  `FirebaseAuthService`, `FirebaseImageStorage` and the Credential Manager classes, then
  `data/repository/` and the rest of Task 8's list — done in slices 8b–8j (above), the four classes
  named staying in the app behind the interfaces they implement.
- ~~**Before `SchoolImportItems` moves**~~ (done in phase 2's Task 8i): its derived event ids hashed `text.encodeToByteArray()`,
  which writes `?` for a lone surrogate on the JVM and U+FFFD's bytes on Kotlin/Native, so the two
  platforms would derive different `school-…` ids from the same school data. They hash
  `Utf8.encode` now (the JVM's bytes on every platform), as `PlanCitation` and `PaymentQr` do.
- **Tests to add**: a literal for the `conversations.createdAt` text (`ChatMappers`); commonTest
  vectors for a preset landing in a DST gap and for the quiet hours' exact edges (the request-clock
  parity test reaches them only by chance), including Havana's midnight gap with `TOMORROW` and an
  autumn overlap with `WEEK` in `AnswerByTest`, and generator branches that draw moments next to a
  transition; an `isOccurrence` probe one minute off; a committed end-to-end parity test of the
  custody codecs (`ContactWindowCodec`, `SeasonalLayerCodec`, `ChildOverrideCodec`) against the
  `java.time` code they replaced, which so far ran only in a scratch harness; and a real check of
  the device zone in `ZoneRulesParityTest`, whose "the default zone is the device's" case compares
  the default with itself — nothing holds iOS yet to the days custody and recurrence derive from
  instants; and an instrumented parity test, so the API 26/30/35 legs run it on Android itself
  rather than the desktop JDK, comparing `PercentCodec.decode`/`encode` with `URLDecoder`/
  `URLEncoder` (UTF-8), `Utf8.encode` with `toByteArray(UTF_8)`, and the plan-citation hash with
  `MessageDigest` over those bytes, over a corpus with lone surrogates and the bytes `ED A0 80`.
- **Edge cases recorded, not changed**: `WallClock`'s arithmetic is exact within about ±146 years
  (kotlin `Duration`); `AnswerBy`, `ReminderPlan` and `RequestCap` use `toEpochMilliseconds()`,
  which saturates where `toEpochMilli()` threw; kotlinx's clock gives `createdAt`/`respondedAt`
  more fraction digits than before, which every reader accepts; the custody codecs' `\d` became
  `[0-9]`, so a layer or override whose numbers are written in non-ASCII digits, which Android's
  ICU-backed `\d` used to read and no build writes, is now kept as unreadable (item 30's safe
  direction); a seasonal layer's name decoding relies on each platform's strict UTF-8 decoder,
  which `SeasonalLayerTest` holds iOS to once `shared-ios` runs; `CustodyHistory`'s layer id
  throws `IllegalArgumentException` where `java.time` threw `DateTimeException`, for a year
  outside 0..9999 — unreachable, and no caller catches the old type.
- **CI hygiene**: the `shared` job repeats the shared tests `build-test` already runs (for Kover);
  since AGP 9 (Task 13) Kover counts the app's unit tests alone, because Kover 0.9.x does not
  recognise AGP 9.3's Android KMP library target, so the coverage figure leaves out the three
  shared modules until a Kover release does (the `unit` variant is wired for it);
  a manual run skips `shared-ios`; androidTest runs kotlin-reflect 2.0.0 over 2.3-compiled classes
  (raise it after merge); `ParentsSourceTest` can race a leaked `shareIn` collector (give
  `ParentsSource` an injectable scope); cache Robolectric's `android-all` against Maven Central's
  rate limit; the emulator jobs' crash-buffer step should time out when the device is gone.

**Toolchain ahead of the iPhone.** Kotlin/Native pins Xcode: Kotlin 2.3.21 supports Xcode up to
26.0, 2.4.21 up to 26.4, and Xcode 27 only from Kotlin 2.5.0, not stable yet. The owner's Mac has
Xcode 27.2 (build 27B52), and on 1 November 2026 it ran the whole phase-1 check with Kotlin 2.3.21:
`:shared:iosSimulatorArm64Test` (818 tests, 0 failures, on an iOS 27.2 simulator) and
`:shared:linkDebugFrameworkIosSimulatorArm64`. The only noise is eight linker warnings, `could not
open …/klib/cache/ios_simulator_arm64-gSTATIC-system/…-cache.a`, from Kotlin/Native's prebuilt
platform caches; they do not fail the link. So:
1. **Now (💻):** the runner uses Xcode 27.2, the Mac's default. Xcode 26.4 (26.0.1 while the project
   was on Kotlin 2.3.21) beside it, through
   `DEVELOPER_DIR` in the runner's `.env` (`docs/IOS-RUNNER.md`, step 1), is the fallback for the
   day a Kotlin/Native build stops working on the newer Xcode, not a step to take now.
2. **Before phase 3** (the iPhone shell, built in Xcode day to day): ~~AGP 9, then Kotlin 2.4
   (Xcode up to 26.4)~~ **done in phase 2's Task 13 (November 2026)**: AGP 9.3.3 on Gradle 9.5.1,
   Kotlin 2.4.21, KSP 2.3.13, kotlinx-serialization 1.12.0, and Ktor 3.6.1, whose OkHttp 5.5 needed
   compileSdk 37 (CLAUDE.md, toolchain). The shared modules' Android target is AGP's Android KMP
   library plugin, their JVM tests `androidHostTest`. And once the iPhone app's XCTest host
   exists: ~~run `KeychainSecurePreferencesTest` app-hosted (un-`@Ignore` it)~~ (runs since phase 3's
   Task 5, on a booted simulator in `ios-app`), and check on a phone that
   the preference item survives a relaunch and is readable after the first unlock.
   On the same host, run `IosDatabaseTest` on a real iPhone, where its read-back of the
   protection class runs (the simulator reports none), and check on a phone that the database file
   and its `-wal` and `-shm` siblings (`no_backup/databases/coparently_database`) report
   `NSFileProtectionComplete`, and that the database cannot be opened while the phone is locked
   (a background task that tries fails until the next unlock). `docs/DEVICE-CHECKLIST.md` has no
   iPhone-app section yet; this joins it when it gets one.
   And before any iPhone build reaches a user: `PRIVACY-POLICY.md`, `DPIA.md` and
   `DATA-SAFETY.md` describe the iPhone's local storage — the database under iOS Data Protection
   (`NSFileProtectionComplete`), with no SQLCipher, beside Android's SQLCipher (design §9.1, owner
   answer 1) — and `web/privacy/` is regenerated (CLAUDE.md, Legal item 1).
3. **Before the App Store submission** (phase 6): a stable Kotlin 2.5, for Xcode 27 and the SDK
   App Store Connect will require by then.

**Firebase on two platforms: GitLive** (phase 2's first decision, 1 November 2026; spec §5.1
step 4 and §7). The shared data layer reaches Firebase through GitLive's `firebase-kotlin-sdk`
(Apache 2.0), not through `expect`/`actual` wrappers of our own.

`FIREBASE_CHOICE = gitlive`

A throwaway spike ran every criterion as one commonTest test, on an Android emulator and on an iOS
simulator, each against the Auth, Firestore, Functions and Storage emulators. Of the thirteen
rows, eleven pass on both platforms through GitLive alone, the sign-in row only in the form the
test used (below). The Storage row passes with a small platform half beside GitLive. The FCM token
cannot be run on emulators at all. Four reasons:
- **Nothing failed.** Offline persistence, `Source.SERVER` without a cache fallback,
  `hasPendingWrites`, `ESTIMATE`, server timestamps, two-field updates, transactions, the two
  query shapes, named apps, the regional callable with its `details`, Storage metadata, and the
  Google credential on the Auth emulator all behave the same through one common API.
- **Android cannot move.** GitLive's Android half calls the same Android SDK the app calls today.
- **Its gaps are small.** Each gap closes with a few lines beside it, through the native handles
  GitLive exposes (`StorageReference.android`, `.ios`).
- **Less of our own code.** A wrapper of our own would be one interface per product with two
  implementations, all of it written, tested and kept up to date here.

| Criterion (used by) | Android, API 30 emulator | iOS simulator |
| --- | --- | --- |
| Offline persistence: an offline write reads back, then lands after reconnecting (every outbox) | Pass | Pass |
| `get(Source.SERVER)` fails offline (`UNAVAILABLE`) and does not answer from the cache (export, request clocks) | Pass | Pass |
| `hasPendingWrites` on a local echo, then false once acknowledged (change-request mirror) | Pass | Pass |
| `ServerTimestampBehavior.ESTIMATE`: null under `NONE`, the local clock under `ESTIMATE` (request clocks) | Pass | Pass |
| `FieldValue.serverTimestamp()` inside `set()` (`event_versions`) | Pass | Pass |
| `update()` of two fields leaves the rest of the document alone (tombstones) | Pass | Pass |
| A transaction that reads, then writes (custody and split withdrawals) | Pass | Pass |
| `array-contains` and `whereIn` queries, answered by the server (sync) | Pass | Pass |
| A named `FirebaseApp` initialised with its own options, with its own cache (the e2e parents) | Pass | Pass |
| A callable in `europe-west3`: the reply, `FAILED_PRECONDITION` with its `details` map, and nothing served in another region (pairing, AI) | Pass | Pass |
| Storage: an upload with custom metadata, a download to a file, no download URL (MON-23, L-4) | Pass, with a platform half: GitLive has no download-to-file, so the test calls the SDK's `getFile` through `StorageReference.android` | Pass, with a platform half: `writeToFile` through `StorageReference.ios` |
| Auth with a Google ID token credential, on the Auth emulator (sign-in) | Pass with an ID token and an access token. Not run: the ID token alone (`accessToken = null`), which the app uses today (below). | Pass with an ID token and an access token, the only form GitLive's iOS side accepts (below). |
| The FCM registration token (`FcmService`) | Not testable on emulators: there is no FCM emulator, and a token needs Google Play services and a real project. Judged from the API: `getToken()` and `deleteToken()` exist. | Not testable on emulators: it needs APNs and a real project. Judged from the API, as on Android. |

**What the sign-in row did not cover.** The test passed an ID token *and* an access token on both
platforms. The app's Android sign-in passes the ID token alone
(`FirebaseAuthService`: `GoogleAuthProvider.getCredential(idToken, null)`), and that path was not
run. GitLive's API, read at tag v2.7.0 (commit `71a3940`):
- **Common:** `GoogleAuthProvider.credential(idToken: String?, accessToken: String?)`
  (`firebase-auth/src/commonMain/kotlin/dev/gitlive/firebase/auth/credentials.kt`).
- **Android:** it requires only that one of the two is present, then passes both to the Android
  SDK's `getCredential(idToken, accessToken)` unchanged
  (`firebase-auth/src/androidMain/.../credentials.kt`). So `accessToken = null` reaches the same
  SDK call the app makes today.
- **iOS:** it `requireNotNull`s both, then calls `FIRGoogleAuthProvider.credentialWithIDToken`
  (`firebase-auth/src/appleMain/.../credentials.kt`). A null access token throws before Firebase is
  called. Google Sign-In on iOS supplies both.

Phase 2's task 8, which moves sign-in to the shared data layer, must test the ID-token-only path on
Android against the Auth emulator before
`FirebaseAuthService` goes through GitLive.

Evidence: Android passed in runs 41318121538 and 41318558085 of the spike workflow; iOS passed in
run 41318558085 (iPhone 17 Pro simulator, Xcode 26.6). The spike and its workflow were removed
once this was recorded; their history is on draft pull request #158.

**Versions the spike ran.** GitLive 2.7.0, the newest stable release, built with Kotlin 2.2.21
and readable by this project's 2.3.21. 3.0.0-alpha02 is built with Kotlin 2.4, so it waits for
the Kotlin 2.4 step above. The spike used the app's toolchain: Kotlin 2.3.21, AGP 8.10.1, minSdk 26.
- **Android:** GitLive 2.7.0 imports Firebase BoM 34.18.0, so the app's Firebase libraries rise
  from 34.4.0 when GitLive arrives (Firestore 26.6.0, Auth 24.2.0, Functions 22.1.1, Storage
  22.0.1, Messaging 25.1.2). That is a version bump of the same SDK, not a new one. It lands with
  the data-layer move and is checked by the e2e job like any upgrade.
- **iOS:** Firebase iOS SDK 11.8.0, the version GitLive's bindings were generated against, through
  the Kotlin CocoaPods plugin. The pods are linked only (`linkOnly`), because GitLive publishes
  its own cinterop. A cold pod build took about 20 minutes on a hosted macOS runner, so the iOS
  jobs will cache it.

**Carried into the data-layer move.**
- **The Storage download to a file** is a platform half beside GitLive, a few lines on each side,
  as in the spike.
- **The FCM token is judged from the API only.** Before `FcmService` moves, a phone with a real
  project checks `getToken()` on each platform; on iOS the token also needs APNs (spec §5.4).
- **GitLive's iOS `FirebaseApp.options`** reads `databaseURL` as non-null. So either every app
  sets a `databaseUrl`, or no iOS code reads `options` back.

**Left for phase 1:**
1. ~~Register the Mac as a self-hosted runner~~ — not needed: `shared-ios` runs on GitHub's macOS
   runners (owner decision, 1 November 2026).
2. ~~Run `shared-ios` green once~~ — done in CI during phase 2: green on the hosted macOS runner
   from Task 6 on (run 41535337665 on `3608f9da` among the first), and on
   every full run since. "Shared tests (iOS simulator)" runs every `commonTest`, and
   `:shared:linkDebugFrameworkIosSimulatorArm64` produces `Shared.framework`. Both ran green by hand
   on the owner's Mac (Xcode 27.2, 818 tests, 0 failures) on 1 November 2026, after commonTest's
   names were made legal for Kotlin/Native (it refuses a comma or parentheses in a backticked name,
   which the JVM accepts); the Linux `shared` job now compiles commonTest for iOS too. What is left
   is the same run in CI on the hosted macOS runner, so the check is CI's and not a hand's.
3. Merge after the Android release and its first feedback round (spec §2), and only once step 2
   is green.

### MON-25 · **BUILT** · P1 · L · Request clocks decided on the server

**Where:** ☁️ **Built** (November 2026, iPhone phase 4 part B; spec
`docs/superpowers/specs/2026-11-17-iphone-phase-4b-server-clocks-design.md`, plan
`docs/superpowers/plans/2026-11-17-iphone-phase-4b-server-clocks.md`), not deployed; 👁 two phones
for the pushes as drawn (`docs/DEVICE-CHECKLIST.md` §5.10).

**Answers:** iOS does not run background work at a given time, so a request's deadline notice and
its "No answer" end (CLAUDE.md item 42) could not stay on the proposer's phone once there is an
iPhone. Owner decision of 27 October 2026: a scheduled Cloud Function decides them for both
platforms; of 17 November 2026: the proposer is told by a push from the server, and the check runs
every five minutes.

**Built.**
- **Server.** `functions/request-clocks.js` ports `RequestClock`'s arithmetic (a shared fixture,
  `functions/test/fixtures/request-clock-cases.json`, is read by `RequestClockFixtureTest` too);
  `functions/request-clock-steps.js` ports the deadline and end steps, one transaction per step:
  the closure, the `REQUEST_UNANSWERED` card, the push and a custody or split proposal's
  withdrawal, in the clock's own family, deciding on the record read in the same transaction. In
  `functions/index.js`: `onRequestClockWritten` keeps `serverNextStepAt`, `sweepRequestClocks`
  (every five minutes, UTC) steps what is due, `backfillRequestClockSchedule` (operator-only)
  schedules the clocks open at deploy, and `sweepRequestClocksOnEmulator` runs a sweep for the
  two-parent tests. Four server-only fields: `serverNextStepAt`, `serverToldDeadlineAt`,
  `serverToldNoAnswerAt`, `serverSettledAt` (no client write may carry one,
  `request-deadlines.test.js`).
- **Pushes.** `request_deadline_passed` and `request_no_answer`, server-only, to the proposer
  alone, carrying `familyId` and the answering parent's first name, worded on the phone and opening
  the Requests inbox on the schedule channel. A proposer with pushes off gets neither.
- **Phones.** `RequestClockScheduler` kept `scheduleReminder` and `cancelAll`,
  `RequestClockNotices` kept `remind`; the steps' deadline and end, the phone's closure and
  withdrawal and the proposer's two local notices (and their strings) are gone. A deadline or end
  job an older build left queued finishes without acting.
- **The reminders followed** (iPhone phase 4 part C, November 2026; owner decision of 17 November):
  the sweep sends the answering parent's reminders as `request_reminder` pushes, from the phone's
  plan or, when no phone received the clock, its own made in the profile's `timeZone`, never at
  night and never for a request that no longer waits; a reminder counts when sent
  (`serverRemindersSent`, with `serverReminderTimesMillis` and `serverLastReminderAt`, server-only).
  `RequestClockNotices`, `RequestClockSteps` and the app's `RequestNotices` are deleted;
  `RequestClockScheduler` keeps `cancelAll` alone, and an older build's queued reminder job finishes
  without acting. `TwoParentServerClocksTest.theAnsweringParentIsRemindedByTheServer` (e2e) and the
  sweep's tests in `functions/test/` cover it.
- **Tests.** `functions/test/request-clocks.test.js`, `request-clock-steps.test.js` and
  `request-clock-sweep.test.js`; `TwoParentServerClocksTest` (e2e) runs the sweep on the emulators
  for a change request, a day swap, a custody and a split proposal, and the two pushes.

**Deploy, in this order** (spec §5.7; `functions/README.md`, "Request clocks on the server", and,
for part C's reminders, "Pushes to an iPhone and the request reminders"):
1. `firebase deploy --only firestore:rules`, then `firebase deploy --only functions`.
2. Invoke `backfillRequestClockSchedule` once as an operator (`BACKFILL_ADMIN_UIDS`); safe to run
   again.
3. Release the client builds that leave the steps to the server. Until then an older Android build
   runs its own steps beside the server: one closure, but possibly a second "No answer" card on a
   slow network and a proposer told twice (spec §5.5, accepted for the transition).

**Left:** the device checks §5.9, §5.10 and §3.43 (an iPhone receives the server's pushes since
phase 4 part C registers its token).

### MON-26 · **BUILT BEHIND TWO FLAGS, OFF IN RELEASE** · P2 · L · A co-parent's calendar, shared by consent

**Where:** ☁️ built (December 2026; design
`docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`, approach A); 👁 the device
check is `docs/DEVICE-CHECKLIST.md` §3.51; 💻 the flags and the Google question are the owner's.

**Answers:** a parent adding an event both parents must attend cannot see whether the other is free,
because everything that fills a parent's day — their private events and every Google Calendar import
— stays on their phone (CLAUDE.md item 3).

**Built** (CLAUDE.md item 53 states the rules).
- **The consent.** `calendar_shares/{familyId}__{ownerUid}`: the viewer asks, the owner answers
  busy times, everything (titles) or no, and may narrow, widen or close; a "No" or a closing holds
  seven days before a new request. Titles need `users/{uid}.calendarTitlesConsent`, recorded with its
  version. `CalendarShareStore`; rules in `firestore.rules`, tested in
  `firestore-tests/rules/calendar-shares.test.js`.
- **The layer.** `availability/{familyId}__{ownerUid}`: 60 days of the owner's busy intervals (titles
  only in titles mode), written by her phone after each sync, a Google import and a save
  (`AvailabilityPublisher`, `AvailabilitySources`, `AvailabilityCodec`), read by the viewer alone
  while the share is granted, with no Room copy (`AvailabilitySource`). Another family's events are
  busy and untitled; a Google event marked free or declined is never busy (`events.availability`,
  schema 48).
- **The screens.** Settings → Sync → Calendars (`CalendarSharingRows`), the answer sheet and the
  titles consent, a request as an agreement row on Home, the co-parent's avatar first in both
  headers (a long press removes it), the busy column in Day and Week, the dashed mark on a month
  tile, the freshness line, and the important-event warning on the form (`CoParentConflict`).
- **Ending, pushes, wire.** Unpair and account deletion delete both collections; two client pushes,
  `calendar_share_requested` and `calendar_share_answered`; wire contracts for both collections and
  `TwoParentAvailabilityTest` on the emulators.
- **The record.** The privacy policy, ROPA P16, DPIA R26, `DATA-SAFETY.md` and the deletion page.

**Left.**
1. Deploy `firestore.rules` and the functions (unpair, account deletion).
2. Device check §3.51 on two phones, Android and an iPhone.
3. The owner turns `CALENDAR_SHARING` on in release (`-PCOPLANLY_CALENDAR_SHARING=true`, the iPhone's
   `COPLANLY_CALENDAR_SHARING` in `iosApp/project.yml`), now that the legal texts are in.
4. `CALENDAR_SHARING_GOOGLE` stays off until the owner, with counsel, settles whether Google's
   Limited Use wording and the OAuth consent screen allow a Google event's time and title to reach
   the co-parent, and re-verifies if needed; that pull request changes the policy's Google paragraph,
   `web/index.html` and the ROPA together.
5. Before `CALENDAR_TITLES_CONSENT_VERSION` is ever bumped: make an existing titles grant fall back
   to busy times until its owner agrees again (design Goal 3; today a new version only asks again
   before the next "Everything").

## 8. [FAM] More than one child, more than one pet

Found in August 2026 by asking a question nobody had asked: what happens when a pair is raising two
children, or two children and a dog. Three of the five items are done — the wizard, the "who is this
about" reference, and events knowing who they are about. Two remain.

### FAM-4 · P2 · L · Custody per child

**Where:** 👁 **Built** (September 2026, schema 42, `42.json` committed); what is left is the rules deploy and a look on one and two phones (`docs/DEVICE-CHECKLIST.md` §3.13).
`docs/DESIGN-custody-per-child.md` is the design.

One schedule per pair stays the default; a per-child schedule is an override. It drags Home's
handover hero (singular until now), the calendar banners and `getCustody` with it. The reason it
waited was SEC-4: `lastModifiedAt` was a naive local date-time that already decided which phone's
schedule survived, and multiplying the documents would have multiplied that defect before fixing
it. That is fixed, so the blocker was gone.

Genuinely rarer than FAM-2 and FAM-3 — a teenager who negotiated their own arrangement, an infant
who stays with one parent — which is why it came last rather than never.

**Built.**
- **Wire.** An override lives inside the one custody document under `childOverrides`, as
  `ChildOverrideCodec` strings (`C1;child:<id>;<anchor>;<cycle>;<slot-1 days>;<windows>`,
  `domain/custody/ChildScheduleOverride.kt`): pattern, anchor and contact windows, nothing else —
  **the family's seasonal layers and accepted swaps do not move an overridden child** (design §3).
  Unreadable entries are kept verbatim. `firestore.rules` has `childOverridesKeptOrDropped` in both
  `hasOnly` lists (item 24's rules, `custody-models.test.js` "per-child overrides (FAM-4)").
- **Room and sync (schema 42).** `custody_models.childOverridesJson` (null = none), `MIGRATION_41_42`
  and its migration test. `CustodyModel.childOverrides`, `SharedCustody.childOverridesWire` and
  `CustodyProposal.childOverridesWire` carry the list exactly as `seasonalLayers` is carried: a
  missing key keeps the mirror's copy (`ChildOverrideJson.mirrored`), a pattern write always writes
  the key, proposal and swap writes carry the stored list verbatim, and a proposal from an older
  build keeps the agreed overrides. Saving the base pattern carries them
  (`CustodyModelRepository.withActiveLayers`), and `submitChildOverride` sends a change through
  `submitPattern` — a proposal for a paired family, never an overwrite. `CustodyPatternDiff` says
  "A child's own schedule changes too" when that is all a proposal moves.
- **Three surfaces, each appearing at two children and one override only.** The calendar band
  follows a child's schedule only when FAM-3's member filter is exactly that child
  (`presentation/calendar/ChildCustodyBand.kt`); the swap long-press and swap markers step aside
  while it does, because a swap is about the family schedule. Home's handover hero adds
  "<child> is with <parent> today" per child on a day they are apart (`ChildrenToday`, names
  only). Custody setup has **Different schedule for a child**, which opens the same editor scoped
  to that child (`CustodySetupViewModel.editSchedule`), with "Follow the family schedule again".
- **Calendar feed:** deliberately stays the family schedule and ignores the key (a test pins it).

**Left.**
1. ~~The Regenerate run for `42.json`~~ — done in PR #101.
2. `firebase deploy --only firestore:rules`, without which the live rules refuse every proposal or
   swap write that carries `childOverrides` and the repository falls back to a local save.
3. A look on a phone, and the two-phone proposal round (§3.13).
4. Not built, on purpose: per-child seasonal layers and per-child swaps (design §3). The marker on
   an individual event chip shipped separately as FAM-5.

### FAM-5 · **DONE** · P2 · S · The event chip does not say who it is about

**Where:** ☁️ cloud (built); 👁 how it reads at chip height is the device check §3.24.

**Done (owner decision 2026-09-30: an initial on a neutral disc).** In Day and Week view a chip
whose event names members (`Event.forMembers`) starts with a small disc carrying the first named
member's initial, and "+" when it names more than one ("E", "E+"): `EventMemberMark` decides it,
`MemberInitialDisc` draws it on `surfaceVariant` under `onSurfaceVariant` at `IconSizes.Inline`.
It appears at two members and never at one, and never for an event naming nobody (the whole
family) or only references this family does not hold. It is a name, never a colour — every hue on
the grid is already spent. The chip's description names every member ("About: Emma, Leo"), and
the disc itself is hidden from TalkBack. The members come from the list the filter strip already
reads (`EventViewModel.familyMembers`), so no listener was added. The title keeps its ellipsis.
Not done: month-view chips, whose single-line cells have no room to spare; the filter strip
answers the question there.

---

## 9. [M] More than one co-parent

`docs/DESIGN-multi-family.md` is the plan of record. M-1 … M-4 shipped in PR #76: `families/{id}` as
a first-class document, `familyId` on the six shared collections, the slot and `caresFor` moved onto
the family, and the switcher — plus the isolation the whole thing exists for, a chosen parent colour
and a second co-parent you can actually invite.

**None of it is live until REL-3's ops sequence runs.** The rules are deployed last, on purpose.

### M-5 · P2 · M · Cleanup

**Where:** ☁️ cloud — but only after REL-3's ops sequence has run and settled.

Delete `partnerId`, `User.role`, `Event.sharedWith`, `isPartnerOf`. Each is written today so that a
co-parent on an older build keeps working; each is a second source of truth until it goes. Do not
start this while any device might still be on a pre-#76 build.

### M-6 · **DONE** · A calendar friend was granted per person, not per family

The defect PR #76 existed to close, in the one collection it did not reach.
`calendar_friends/{friendUid}` stored `familyParents: [uidA, uidB]`, and `isCalendarFriendOf(owner)`
asked only whether `owner` was in that array — while the `events` read rule reached it with the
event's **creator**. So a grandmother admitted by Alice-and-Bob read every event **Alice** created,
including the ones belonging to Alice's family with Carol, whom she has never met. Same shape as the
expenses leak: the rule asked "am I a friend of this author", never "is this record mine to see".

The grant now carries the `familyId` it was issued for, and the rule requires the record's own
`familyId` to match **and** its creator to be one of that family's two parents. Four things worth
keeping:

- **The second check is not redundant.** An event's `familyId` is client-written and the create
  rule does not pin it (M-2), so without `ownerUid in familyParents` any account could stamp a
  foreign family's id onto its own event and have it appear in that family's friend view.
- **Narrowing a widening disjunct is safe to deploy early.** The friend branch only ever *adds*
  access, so the condition can deny a friend but can never deny the app its own writes — unlike
  pinning `familyId` on a create rule. An unstamped record is simply invisible to a friend until
  `backfillRecordFamilyIds` has run, which now stamps the grants too (one pass, no fifth ops step).
- **The client query shape changed, and the old one is now rejected outright** rather than
  serving a subset — measured in the emulator, not reasoned. `whereIn("createdByFirebaseUid",
  [a, b])` cannot satisfy a rule keyed on the record's own family; `whereEqualTo("familyId", …)`
  plus the creator clause can. Nothing in the app issues either yet — the friend's calendar view
  is still unbuilt — so this cost nothing today and is pinned by a test for whoever builds it.
- **The family is chosen when the code is generated, not when it is redeemed.** Those can be days
  apart, and a parent with two families may be looking at the other one by then. The callable
  never trusts the id it is sent: it checks it against the inviter's live co-parents and falls
  back to the family they are showing, which is also what an invitation from an older build gets.

**One grant per family** (L-5, September 2026, `docs/AUDIT-2026-09-30.md` §3). M-6 scoped the
grant to one family but still stored it at `calendar_friends/{friendUid}`, one per person, so a
grandmother admitted by a second family silently lost the first. Grants now live at
`calendar_friends/{familyId}__{friendUid}` and repeat both halves, the professional-grant shape:
the rule builds the path from the event's family and the reader, the friend lists their grants
with `where('friendUid', '==', uid)`, a parent revokes only the family on screen, and the friend's
profile gate gains each admitting family's parents. The rule keeps no fallback to the per-person
id; `backfillRecordFamilyIds` re-keys those, and the callable re-keys the redeemer's own. Device
check §5.6.

**Lapsed grants are swept** (September 2026): `sweepLapsedCalendarFriends` deletes a grant
daily at 05:00 UTC once `expiresAtMillis` has passed. Nothing leaked
before it — the rule refuses an expired read at `request.time` — but the row lingered in the
parents' list. A grant with no positive numeric expiry is never swept: the callable does not write
one, and the rule admits nothing through it.

### M-7 · P3 · S · Which family does an imported calendar belong to

**Where:** ☁️ cloud, once decided.

M-4 dissolved the urgent half by making Google Calendar imports `isPrivate` — a personal calendar's
contents are exactly what a co-parenting app has no business forwarding, and a private event belongs
to nobody but its owner. What is left is only the question of whether a *shared* import should ever
exist. If it should, the honest answer is a per-calendar mapping, which is a screen of its own; the
cheap answer, "the selected family at import time", is a footgun the first time somebody imports
while looking at the wrong family. `CalendarSyncRepository` says so at the call site, and that line
is where the answer goes. Related: **MON-8**, where a school import is the opposite case — it *is*
about the child and must be shared.

### M-8 · P2 · S · What M-4 deliberately left — done (chip, pushes, chat, and the cross-family dot)

**Where:** closed in the cloud; a phone with two paired accounts for acceptance (§1's "👁" table).

- **Done — a switcher chip in the top bar** of Home and Expenses (`presentation/common/
  FamilySwitcher.kt`, `FamilySwitcherChip`), beside the gear, naming the family on screen by its
  co-parent. It **appears at two, not at one**: a parent with one co-parent sees the top bar they
  always saw. It opens the dialog the Settings row opens — the dialog moved out of `SettingsScreen`
  into the same file, and both entry points share `FamilySwitcherViewModel`, which replaced
  `SettingsViewModel`'s own family state. The list is now *observed* off the signed-in Room row
  (`SelectedFamilySource.observeFamilies`) rather than reloaded when Settings opens, because a chip
  has no "opens" moment; the co-parents' names stay the one remote read, one per family, only at
  two or more, cached per ViewModel. Not on the Calendar header, deliberately: design item 5 gave
  that row a fixed four (title, Today, Filters, gear) and a person's name would squeeze the
  Month/Week/Day title first. Not on Chat either, for the reason in the badges bullet below.
- **Done — pushes carry `familyId`** (`PushPayload.FAMILY_ID`, a field, not a type, so item 15's
  four-place rule does not apply). `FcmService.queueNotificationForUser` stamps every client push
  with `FamilyKey.orNull(sender, addressee)` — one place, because a push goes to one co-parent and a
  pair *is* a family — and the Cloud Functions stamp `chat_message` (its conversation id, which is
  the family id) and `pairing_accepted` (the new family, so the inviter lands on it).
  `pairing_removed` names none: that family is gone. The rule's new `isPushFamily` bounds the key
  at 258 characters (two 128-character uids and the separator) **and** requires both the sender and
  the addressee to be in it, read off the id itself with no document read; `firestore-tests`
  `notification-payload.test.js` pins accept/foreign-to-sender/foreign-to-addressee/overlong/
  non-string. On the phone, `CoPlanlyMessagingService` puts the id on the tap intent as an extra
  *and* into the PendingIntent request code (extras are not part of a PendingIntent's identity, so
  two same-typed pushes from two families would otherwise share one and the older notification
  would switch to the newer one's family), and `MainActivity.readLaunchIntent` switches through
  `SelectedFamilySource.select` **before** it arms any deep link, since `NavGraph` navigates the
  moment one appears. `select` refuses a family the account is not in, so a stale notification
  opens on whatever is showing — and since October 2026 a family this device has not learnt of
  yet (a second family's `pairing_accepted`, tapped before the listener or a sync brought it in)
  is switched to by the reconcile that brings it, within a minute (CLAUDE.md item 39).
- **Done (September 2026) — chat follows the selected family.** This was step (1) of the order
  the badges bullet used to give, and a defect in its own right: `ChatViewModel.unreadCount`,
  `coParentLink` and `ChatMirror` keyed on `PairingRepository.observePairingState()`, which reads
  the **server's** `users/{uid}.partnerId` — `partnersOf(...)[0]`, the *first* co-parent — so the
  Chat tab, its badge and the process-wide mirror followed the first family whatever the switcher
  said. They now read `data/chat/ChatPartnerSource`, which joins the pairing state with
  `SelectedFamilySource.observe`: the server decides **whether** there is a co-parent (`Loading`
  → resolving, `NotPaired` → nobody, whatever a stale Room row says), the projection decides
  **which**, and the server's partner is the fallback for the moment after a first pairing before
  the row has caught up. A one-family account resolves to the same uid either way and does not
  re-emit, so it sees exactly what it saw before. `ChatMirror` keeps every CQ-8 guarantee —
  `ensureConversation` awaited before either listener, the outer five-minute restart loop, the
  bounded eight-attempt inner retry, the `.catch` — and its `collectLatest` now cancels the old
  thread's two listeners on a switch before the new thread's conversation is ensured, so the
  mirror holds one family's listeners at a time, never an accumulating set. `ChatMirrorTest`
  pins the re-key and the released listener; `ChatViewModelTest` pins the link, the thread, the
  badge and the co-parent action moving with the selection, and a one-family account not
  flickering; `ChatPartnerSourceTest` pins the rule. **Not seen on a device**: see §1's
  "👁" table. The Chat tab still carries no switcher chip — the original reason is gone, but the
  tab renders the thread in place (design item 7) and `ChatThreadHeader` already names the
  co-parent, so adding one is a layout decision rather than a fix.
- **Not done, by design — badges that *count* across families.** `ChatMirror` mirrors **only**
  the selected family (a switch cancels the previous one's listeners — the alternative is N
  listener pairs for the process lifetime), and a thread's own `observeMessages` runs only while
  it is open. So a non-selected family's messages reach Room only when that family is selected
  again, and a Room `COUNT(*)` across conversations would **undercount every family not on
  screen**, silently; a badge that says 0 when it is not is worse than none (design item 8). The
  bottom-bar and Home badges count the **selected** family only (Home through the Room
  `partnerId`, Chat through `ChatPartnerSource`).
- **Done (September 2026) — a dot for the other families' chat.** Step (2) of the order this
  bullet used to give. `data/family/OtherFamiliesSignals` (it began as
  `data/chat/OtherFamiliesUnreadSource`; the next bullet generalised it) holds one
  **conversation-document** listener per family *not* on screen — the messages collection is never read — and derives "has
  unread" from `lastMessageAt > lastReadAt[me]` (`ChatReadState.hasUnread`, strictly newer, so a
  mark written at the newest message covers it). It is a yes/no, so the switcher chip carries a
  Material `Badge` dot and each dialog row its own, **never a number**, each with a content
  description (`family_switcher_unread_other`, `family_switcher_unread_row`). Properties the code
  holds and the tests pin (`OtherFamiliesSignalsTest`, `FamilySwitcherViewModelTest`,
  `ChatReadStateTest`): **no listener at all at one family**, and the state refuses a dot at one
  family or for the family on screen even if the source says otherwise; the listeners are one
  `shareIn(WhileSubscribed)` for the process, so Home's chip, Expenses' chip and the Settings
  dialog share them and nothing listens while no switcher is on screen; `flatMapLatest`
  re-derives and **cancels** them on a switch, an unpair, a new pairing or a sign-out; and a
  failing listener retries with `reconnecting()`'s bound (eight attempts, exponential, capped at a
  minute) and then gives up to "no dot" rather than retrying for the process's life — the next
  subscription starts it again. **No rule change**: `conversations` already allows a participant
  to read (`get`/listen to) their own document. A conversation that does not exist yet reads as
  *denied* (the rule keys on `resource.data.participants`), which is why the give-up path matters:
  the source never creates a conversation, it only reads one. Two known limits, both small:
  `lastMessageAt` does not name its sender, so a message **I** sent could raise my own dot if my
  read mark never reached the server (sent offline, then switched away) — the open thread
  re-asserts the mark on every change to its messages, own sends included, so the normal path is
  covered. Cost: N−1 single-document listeners while a switcher is on screen, zero for a
  one-family account. **Not seen on a device** — see §1's "👁" table.
- **Done (September 2026) — the same dot for change requests and custody proposals.** The source
  is now `data/family/OtherFamiliesSignals`, which reports `Map<familyId, Set<FamilySignal>>`
  (`CHAT`, `CHANGE_REQUEST`, `SCHEDULE`) with every property of the chat bullet above unchanged —
  one `shareIn(WhileSubscribed)`, none at one family, re-derived and cancelled by `flatMapLatest`,
  and the bound applied **per listener**, so a family's custody listener that gives up does not
  take its chat dot with it. Per family *not* on screen it adds two listeners:
  - **Change requests**: `FirestoreChangeRequestDataSource.observeHasPendingFrom` —
    `requestedTo == me`, `requestedBy == that co-parent`, `status == "PENDING"`, `limit(1)`. The
    `requestedTo` equality is what satisfies the rule (CLAUDE.md item 12); the requester names the
    family, rather than `familyId`, because a request written before the stamp carries none.
    Equality-only with no `orderBy`, so Firestore serves it by merging single-field indexes and
    **no composite index** was added. `firestore-tests` pins the query and its refusal without
    the addressee filter.
  - **Schedule**: `custody_models/{familyId}` read by id (`FirestoreCustodyDataSource.
    observeCustody`) — the rule grants `allow get` only, so this is a document listener, never a
    query. A dot when the stored `proposal` was made by the co-parent, **or** a day swap is waiting
    on this parent, through `DaySwapInbox.visible`/`awaitsAnswerFrom` so the dot agrees with the
    inbox it leads to (pending, offered by the other parent, not a day already lived). A proposal
    of this parent's own raises nothing: it waits on the co-parent, not here.
  The chip's content description names each kind (`family_switcher_unread_other`,
  `family_switcher_request_other`, `family_switcher_schedule_other`), and each dialog row gains a
  visible line with the matching phrases (`…_row`), so the row — not the dot — carries the
  description. **No rule change.** Cost: up to three listeners per other family while a switcher
  is on screen, zero at one family. One thing found on the way and **not** changed: the
  change-request *inbox* and Home's request count are not family-scoped at all —
  `observeChangeRequestsForUser` mirrors every request naming this parent into Room while the
  Change Requests screen is open, and `getPendingIncomingCount` counts them all — so a request
  from another family can show in both the dot and the selected family's count. Scoping the
  inbox is its own decision (a request is about an event, and events follow the family); the
  paragraph that sat here claimed those queries "see only the selected family by construction",
  which was true of custody and never of change requests.

---

## 10. The order to actually do it in

Not a wish-list ordering — a dependency ordering. Each block assumes the one above it.

**This week, and none of it is code**

1. **REL-3's ops sequence** — deploy functions, run the two backfills, deploy the rules. Everything
   from both audits *and* all of PR #76 is inert until this runs, and one of the fixes closes a live
   full-calendar disclosure. The same rules deploy carries MON-4's `event_versions` block; until it
   lands, every event revision waits on the phone that saved it. Trigger the Regenerate workflow
   for `app/schemas/.../37.json` on the same day — CI's schema guard is red until it is committed.
2. **REL-3's storage deploy** — one command; without it every pet and medical photo upload is
   refused on a live device today.
3. **REL-1's console half** — a local build fails until it is done.
4. ~~**MON-2 §1** — find out whether app2us "Rodina" has an Android build.~~ **Done 23 September
   2026: it does** (Google Play, `com.app2us.family`). MON-1 is now priced against a Czech
   incumbent on both platforms at 149 CZK/month.

**Then the two CI jobs** — cloud work, and the pair everything later leans on

5. ~~**M-6** — the calendar-friend grant is still per person.~~ **Done.**
6. ~~**CQ-19** — a deleted child or pet never reaches the other phone.~~ **Done**, and it added the
   third migration `app/schemas/` cannot describe.
7. ~~**CQ-12** then **CQ-1** — make detekt gate again, then restore the schemas.~~ **Done**, both
   through `.github/workflows/regenerate.yml`, which does what only a machine with an Android SDK
   can and commits the result back. What is left of CQ-1 is the emulator job, and it is worth
   adding at v34 — with one exported schema there is nothing to migrate *from*.

**Before any launch**

8. **REL-2, REL-4, REL-5, REL-6, REL-7** — keystore, legal, consent, Play Console, and the one
   device test CI cannot run.
9. **SEC-1** — the OAuth callable, and the Storage rules once their verification story is settled.

**Then the product bets, in descending confidence**

10. ~~**MON-4 then MON-3**~~ — **done in that order** (September 2026): the owner decided what the
    record guarantees, events became versioned, the export shipped ungated, and
    `Event.updatedAt`'s compared instant moved to epoch millis. Left: the deploy in §1 ("MON-4
    deploy").
11. **MON-5** — the Rodičovský plán. The cheapest local moat and the reason a mediator recommends
    you.
12. **MON-1** then **MON-11** — decide the price before writing the entitlement layer, and decide
    what a subscription means now that a person can have two families. MON-3's export is the first
    thing it gates.
13. **MON-8** — the school import.

**Structural, whenever it fits**

14. **CQ-5**, and **CQ-6 + CQ-8** together. All three grow worse with tenure, so they land on your
    longest-standing users first.
15. **M-5**. (**CQ-14**, **UX-12**, **CQ-13** and **UX-9**, which used to open this line, are done.)

**One thread runs through this document.** The security holes, the release-only Gson corruption, the
plaintext refresh token, the two-year recurrence bug, thirty unit tests failing against a
constructor that changed months ago — none of it was carelessness. They are the failure modes of a
codebase with careful reasoning and, until recently, no automation to check it. CI is not low on the
list because it was urgent; it was built first because everything above it is a symptom. The two
last of that automation — the baseline that lets detekt gate and the schema export that makes a
migration provable — is **CQ-12** and **CQ-1**, and both landed the same way: by giving the cloud a
job that runs the one thing it cannot.

---

## 11. Done — so it is not re-litigated

Kept rather than deleted, because the reasoning is what stops each one coming back. Full arguments
in `docs/AUDIT-2026-08.md` under the § numbers cited.

### October 2026

**Tester feedback, phases 0 and 1** (PR #130). A tester who co-parents in two families walked
through the app with the owner and left eleven notes; these are the defects among them. Phase 2 is
`docs/superpowers/specs/2026-10-14-zuzana-feedback-phase-2-design.md`.

- **A child's or a pet's record stays in its own family** (phase 0). Every writer of a
  `child_info` or `pets` audience named the co-parent of the family on screen, so a parent in two
  families who switched and synced handed the first family's children — medical details included —
  to the second family's parent, and the rules accepted it. Fixed in the client
  (`FamilyAudience.recordPartnerFor`, audience-backfill markers keyed on the co-parent set,
  `FamilyIdBackfill` and saves never stamping a family by guess) and in `firestore.rules` (a write
  adds to a stamped record's `sharedWith` only that family's two parents, or a guest it names);
  `repairChildAndPetAudiences` could undo what was written, and is not run (owner decision,
  20 October 2026; DPIA R20). CLAUDE.md items 16, 18, 23 and 38. Left: the deploy (§1, 💻).
- **A second family reaches the inviter's open phone at once** (#4): the pairing mirror keys on
  the co-parent set, not `partnerId`, and the tap on a new family's `pairing_accepted` push waits up
  to a minute for the family to arrive. CLAUDE.md item 39.
- **Names and colours follow the family on screen** (#11): `ParentsSource`, `FamilyKindSource`,
  Home, the export and the parenting plan follow `CoParentOnScreen`'s rule, never the pairing
  state's partner (the first co-parent). CLAUDE.md design refresh item 12.
- **Google Calendar stays connected** (#9): "connected" is a stored refresh token, a 401 renews
  once, Google's `invalid_grant` and an unknown token become a **Reconnect** button, the server
  keeps five refresh-token fingerprints per account, the sync switch is stored, and "Sign out from
  Calendar sync" removes Google's keys only. `functions/README.md` "Google OAuth";
  `docs/google-oauth-testing-mode.md` for Testing's 7-day expiry.
- **Parenting plan answers and agreements are saved.** Every save read the pairing state's first
  value, which is always `Loading`, and returned. CLAUDE.md item 17.
- **A chat card about an event opens that event** — its preview, the inbox while it waits on the
  reader, or "That event no longer exists." — rather than the change-request inbox. UX/UI item 5.

**Tester feedback, phase 2** (PR #130; spec `docs/superpowers/specs/2026-10-14-zuzana-feedback-phase-2-design.md`,
plan `docs/superpowers/plans/2026-10-14-zuzana-feedback-phase-2.md`). Three of the notes, built
after the owner's answers:

- **Family friends, and what they see** (item 1). Settings → Family names the two roles ("Co-parent",
  "Family friends", each with a line saying what it is); the Friends screen says who a family
  friend is and tabulates what each role can do, cell by cell from the rules; the invite sheet says
  what the friend will and won't see and shares the code with the path to type it in. A family
  friend now has a **calendar of her own** — four weeks of the family's agreed events, who added
  each, "You take part" — read live from Firestore and never stored (`FriendCalendarScreen`), named
  by the parents' first names the callable puts on her grant; a redeemed code opens it, a revoke
  ends it. CLAUDE.md's calendar-friend rule; checklist §5.6.
- **What the co-parent wrote, and on which day** (item 2). The card of an event waiting for an
  answer shows the creator's words beside their initial, the time on the reader's clock and a
  `MiniMonth` with the day ringed; the event form tells the creator their description will be read
  there. Design item 1, CLAUDE.md item 40.
- **Requests and their history** (item 3). One source for the family on screen feeds the inbox
  (now **Requests**: waiting for your answer, waiting for the co-parent, History), Home's
  always-present **Requests** row, its swap pop-up and the co-parent's answers in Home's feed, and
  the calendar banner — all counted from one inbox (the banner leaves out a custody proposal, which
  has a banner of its own), with swaps from the family's own custody document, and a History
  derived from the records rather than stored. CLAUDE.md item 40; checklist §5.8.

**A custody schedule per family** (schema 45, found in phase 2's final review). The phone kept one
active custody row for every family. With a second family on screen, the mirror, every sync and the
pattern editor could write the first family's schedule, seasonal layers and children's overrides
into the second family's document. Each row now names its family, and every read answers for the
family on screen. CLAUDE.md item 41; checklist §5.2. Left: the device look, and one manual repair.
On the live project, a family whose document an older build already overwrote sets its schedule
again, because nothing says which pattern was which family's.

Left: the device runs (§5.6, §5.8), the functions deploy (`parentNames` on new grants; existing
grants name nobody until re-invited — no backfill, spec §4.4, the feature has only closed-test
users), and phase 3 (day swaps, which
reuse `MiniMonth`).

**Tester feedback, phase 3a: no request is left hanging** (PR #133; spec
`docs/superpowers/specs/2026-10-15-zuzana-feedback-phase-3a-requests-never-hang-design.md`, plan
`docs/superpowers/plans/2026-10-15-zuzana-feedback-phase-3a-requests-never-hang.md`). A change
request, a day swap, an event awaiting an answer and a custody proposal used to wait for ever; a
pending proposal even blocked the other parent's own. Now the proposer picks when to be answered by
(`AnswerByField`, capped by the first moment the request would change anything); the answering
phone records when it received and first opened the request and reminds up to three times, never
at night; at the deadline the proposer is told and may give one last chance of up to 24 hours,
pushed as `request_last_chance`; and a request nobody answers ends as "No answer" — in History, as
a chat card that pushes nobody, with the calendar unchanged and a proposal withdrawn so it stops
blocking. Each request's clock is one `request_deadlines` document beside it, states derived and
only the end stored; an older build sees and answers requests as before, and its late answer
counts. CLAUDE.md item 42; DPIA R22; checklist §5.9. Left: the deploy (§1, 💻), the screenshot
baselines (the Regenerate workflow), and the device run of §5.9.

**Still open**, found on the way and older than these fixes:

- An **event** with no `familyId` on a two-family account still takes the family on screen
  (`FamilyAudience.partnerFor`'s fallback) — the rule children and pets now follow is not applied
  to events.
- A **pet with no family** can still let anybody into `sharedWith` as a "guest" under the rules
  (`isMyGuestlessAudience` subtracts a `guests` map's keys; the family bound starts once a pet names
  a family).
- The `child_info` update rule's **non-creator branch does not pin `familyId`** (the creator's
  requires `familyIsMineOrBlank`); what it adds is still bounded by the family named before the
  write.
- **Unpair with two families** answers `ambiguous-partner`: `PairingFunctions` calls
  `unpairCoParent` naming nobody.
- `ProfileViewModel`'s co-parent card and the pairing screen's `PairedPartnerCard` still show the
  **first** co-parent (`PairingState.Paired.partner`).
- **Google import semantics** (M-7's neighbour): an event deleted in Google stays in CoPlanly, one
  deleted in CoPlanly comes back on the next import, and a CoPlanly edit is overwritten by it — the
  import writes by Google's event id with `REPLACE` and never reconciles by absence.

### September 2026

- **Onboarding links the co-parent first.** The wizard used to end with the invitation, so the
  second parent retyped everything the first had entered. `CoParent` is now the first step; the
  steps after it open on what the link brought back (children, pets, the agreed split, the shared
  schedule), the pairing transition asks for a sync on both phones (`SyncRequester`), the
  backfill announces itself once (`RECORDS_SHARED`), and a schedule saved before pairing is
  published to a pair that has none. CLAUDE.md item 22 has the six rules that hold it up.
- **SEC-6's closed half** — see that entry.

### Security

- **SEC-3 · Notification text is composed on the client.** A push could claim to be anything: the
  sending device wrote `title` and `body`, and the other phone rendered them verbatim with the app's
  own icon, on a lock screen, from someone the reader may be trying to keep at a distance. Composed
  on the **receiving** device now — a payload carries a `type` and the few names it needs
  (`PushPayload`), the app writes the sentence from its own string resources, and **drops a type it
  has no wording for**. That fallback *is* the forgery, so never reintroduce it. Two rules hold it:
  a client payload carrying `title` or `body` **at all** is refused (presence, not size — a length
  bound lets an empty one through), and `data.type` must be in an allow-list that excludes
  `pairing_accepted`, `pairing_removed` and `chat_message`, which only Cloud Functions can produce.
  Adding a type means four places agreeing, and one missing means a push that silently never
  appears.
- **SEC-4 · The custody schedule was ordered by a naive local date-time.** Two phones 2–3 zones
  apart could have the wrong side win **and overwrite**. Now epoch millis (schema 29) and a `>`.
  The interesting half is the wire form — read `domain/custody/CustodyTimestamp.kt` before touching
  it: the field keeps its name *and* its ISO-string type and only the zone changed, because changing
  the type leaves an older build reading a blank (and a blank compares equal to their last
  dismissal, so every future change goes silently un-announced), while adding a numeric field beside
  it puts a new key in `affectedKeys()` and `hasOnly` denies the first such write outright.
- **PR #68/#69** closed: the `calendar_friends` self-issued grant that disclosed a whole family's
  calendar; the `users.partnerId` self-reference revocation bypass; invitations accepting an
  unverified email; `change_requests` forgery; `events` update rewriting the audience; membership
  reads against absent fields; R8 destroying a child's medical profile in release;
  `EncryptedPreferences` falling back to plaintext permanently; personal data in diagnostics;
  telemetry flags nothing read; the Gemini key bound as a bare `String`; unfiltered collection
  queries. Plus **account deletion** (server-side teardown and local wipe — Play's requirement and
  GDPR Art. 17) and **invitation email that actually sends**.

### Correctness

- **CQ-2** — the untested migrations that shipped in `versionCode 2`. Folded into **CQ-1**, which is
  the only place they can be tested from.
- **CQ-3 · Deletions never reached the other parent.** Parent A deleted an event and parent B kept
  it forever; a failed remote delete meant the next sync **restored it locally**. Fixed with
  tombstones (`data/sync/Tombstone.kt`): `update()` with `deletedAtMillis`/`deletedBy` — never
  `set()`, which would replace the fields the read rules are keyed on — plus a Room outbox that
  retries and a 90-day server sweep. Three things not to undo: **do not reconcile by absence** (it
  takes the whole calendar the first time an audience narrows or a snapshot comes back partial),
  **do not decide a deletion by timestamp** (`updatedAt` carries SEC-4's defect; a tombstone wins by
  rule, deliberately), and **do not shorten the sweep** — it is the deadline for the other phone to
  come back and collect the deletion.
- **CQ-4 · Daily recurring events vanished after ~2 years.** `count++` ran per loop iteration rather
  than per occurrence emitted, and the walk always started at the event's start, so a daily event
  stopped 730 days in regardless of the window queried — an empty month three years out, with the
  master row intact. Occurrences are indexed now, so a distant range costs the same as a near one;
  the month-end drift (the 31st becoming the 28th permanently after one February) went with it.
- **CQ-7 · The Google Calendar import silently truncated at 50 events.** `maxResults = 50` and no
  `pageToken` — and "Found 50 events" is also what a complete import reports, so the user believed
  it had finished. Every page is followed now, within a stated window, with a *different* message
  when the cap is reached.
- **CQ-9 · `ChildInfoViewModel` could overwrite the wrong child's record.** `init` collected the
  whole list for the ViewModel's lifetime and set `_currentChildInfo = list.first()` on every
  emission, so a background sync tick while editing child B reset the state to child A — and the
  save then landed on **child A's real row**, id and `createdAt` included. The editor observes one
  child by id now. Keep the split: a list screen reads the list, an editor observes its one record.
- **CQ-10 · `syncWithFirestore()` meant two incompatible things.** A one-shot in three repositories
  and an endless `callbackFlow` in three others — adding the wrong one to `performFullSync()` by
  analogy would have made it never return, WorkManager would have killed it at ten minutes, and sync
  would have stopped entirely with no exception and no log. Renamed by shape: `pullOnce()` versus
  `observeRemote()`, seven repositories. The danger was never in any implementation; it was that the
  two had one word between them.

### Design

- **UX-1 · A paired parent was told they had no co-parent, on every cold start.** `Loading` is its
  own state now and the page asserts nothing while it holds — with a settle window, because a page
  that waits for ever is worse than one that offers something to do.
- **UX-2 · No main screen had a loading state.** Every list started at `emptyList()` and branched on
  `isEmpty()`, so "nothing yet" and "nothing at all" were the same value: Home asserted "$0.00" and
  "All settled" before it knew, and Contacts told a parent opening the emergency surface in a hurry
  that there were none, a frame before showing them. One type rather than six flags: `Loadable<T>`
  plus `stateInLoadable`. **The calendar is deliberately excluded** — its grid is structurally
  present either way, and `Loading` on every re-anchor would flash.
- **UX-3 · Budgets could not be edited or deleted** — a typo in a limit was permanent — plus a
  keyless `remember` inside `items{}` that showed another budget's figure on a recycled row.
- **UX-4 · There was no way to jump to a date.** The dialog was built and never opened.
- **UX-5 · "Today" did not survive midnight.** `remember { LocalDate.now() }` with no key. Reading
  it inline was no better: correct whenever it ran, but nothing made it run. `rememberToday()` makes
  midnight a recomposition trigger.
- **UX-6 · Adaptive sizing and font scale were switched off at the entry point.** The window size
  class never reached the theme, so `adaptiveDimensions()` — the only code reading `fontScale` and
  `isTouchExplorationEnabled` — was dead.
- **UX-7 · Touch targets.** The calendar header's month title *is* the Month/Week/Day switcher and
  was a bare ~28dp `clickable`, which TalkBack did not announce as a control either.
- **UX-10 · Budget status was carried by colour alone.** Now a word and a shape first, colour third
  — a circle and a triangle rather than two tints of one shape, because the point is to survive the
  colour being discarded. Two things fell out that were not in the item: the two screens decided the
  same three states in a *third* palette, and the percentage was painted in the status colour, which
  put amber at ~1.7:1 as text.
- **UX-11 · The Google Calendar row had a switch *and* a chevron.** The switch moved into the
  expanded block, not the chevron out of the row: expanding is what that row *is*.
- **MON-6 · The Czech custody preset.** `EVERY_OTHER_WEEKEND` (výhradní péče se stykem), listed
  second because the enum's order is the picker's order. Its switch asks "who does the child live
  with" rather than "who starts first" — this pattern does not alternate blocks, so a parent asked
  who starts would answer about the first weekend and set it inverted. What it exposed is
  **MON-6b**, since done as contact windows.
- **MON-7 · The AI subsystem is deleted.** 23 files, ~3,200 lines, reachable from no navigation
  graph, while the Gemini key shipped in every APK. `generativeai`, `retrofit`, `converter-gson`,
  `okhttp` and `logging-interceptor` went with it. It is in git history. See **MON-12** for the
  terms on which it returns. Boundaries that outlive the deletion: receipt OCR stays on-device; AI
  never acts on the co-parent's behalf; AI never adjudicates who is right or who is late more often;
  chat content reaches a model only on an explicit user action.

### Family shape

- **FAM-1 · The wizard could only ever create one child and one pet** — and its relatives step wrote
  emergency contacts onto whichever child was saved first, so with two children they were silently
  mis-filed. Both steps are repeatable lists now, and **nobody is asked how many children they
  have**: the steps collect names and the count falls out of them. A family with one child sees the
  form they saw before.
- **FAM-2 · One reference for "who this is about".** `Expense.childId`/`Budget.childId` — which
  nothing wrote and nothing read — became `forMembers`, a list of `domain/family/FamilyMemberRef`
  (`"child:abc"` / `"pet:xyz"` on the wire, never a Gson serialisation of the type). Covering pets is
  what makes a vet's bill expressible at all. Two rules with an obvious wrong answer one keystroke
  away: **naming nobody is not naming everybody**, and **an unrecognised reference survives a round
  trip** as `Unknown`.
- **FAM-3 · Events know who they are about.** `Event.forMembers`, empty meaning "the whole family",
  and a filter strip that appears at two members and not at one. `firestore.rules` needed no change
  — the `events` block validates with `keys().hasAll([...])`, presence-based. What it left,
  **FAM-5**, is done too (September 2026).
- **M-1 … M-4 · A parent can co-parent with more than one other adult.** `families/{id}` keyed by
  `FamilyKey.of(a, b)`; `familyId` on the six shared collections, stamped at create and never
  re-derived, with null meaning "mine alone"; the slot and `caresFor` moved onto the family (`slots`
  admin-only, `caresFor` member-writable — the asymmetry is the whole security surface); and the
  isolation itself. The lesson worth carrying: **a softening fallback for unstamped documents
  re-opened the leak**, because Firestore validates a query by its *structure*, not by running the
  rule over results — while any branch mentioned `isPartnerOf(createdByFirebaseUid)`, the old
  `whereIn` query was served. Measured in the emulator, not reasoned. Which is why
  `backfillRecordFamilyIds` must finish before the rules deploy.
