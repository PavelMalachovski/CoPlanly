# Play Data Safety — draft answers

> **Derived from the code, not from memory.** Every row below was checked against the
> Firestore collections, the Storage rules and the SDKs the app actually initialises. Re-check
> it against the code before submitting: a wrong Data Safety declaration is a policy
> violation, not a typo, and Google compares it against what the binary does.
>
> Sources: `firestore.rules`, `storage.rules`, `data/local/entity/`, `di/FirebaseModule.kt`,
> `data/analytics/AnalyticsManager.kt`, `data/crashlytics/CrashlyticsManager.kt`,
> `data/mlkit/`, `data/dictation/`, `functions/index.js`.
>
> The web deletion route Play asks for in the data-deletion section is hosted (October 2026) at
> https://coparently-a39c9.web.app/delete-account/.

## Summary answers

| Question | Answer | Basis |
| --- | --- | --- |
| Does your app collect or share any of the required user data types? | **Yes** | |
| Is all data encrypted in transit? | **Yes** | Firebase SDKs use TLS throughout |
| Is data encrypted at rest on the device? | **Yes, for the app's database** | Room opens through SQLCipher; the passphrase is wrapped by an Android Keystore key (SEC-2). The Firebase SDK's offline cache and Coil's image cache are plaintext files under Android's file-based encryption only — the privacy policy says so (September 2026). Play does not ask this question — the row is here because the privacy policy makes the claim and something has to say what backs it |
| Do you provide a way for users to request that their data is deleted? | **Yes** | Settings → Account → Delete account, backed by the `deleteAccount` callable, which also removes the Storage files of every record it deletes (September 2026). The web route Play requires is `web/delete-account/`, at https://coparently-a39c9.web.app/delete-account/ |
| Is some data kept after a deletion request? | **Yes, for a bounded time** | A record deleted *individually* is a tombstone for 90 days (`TOMBSTONE_RETENTION_DAYS`) before the sweep removes it. An *account* deletion hard-deletes at once, tombstones included. Copies already downloaded to the co-parent's phone stay there — the privacy policy says so |
| Is data collection required, or can users choose? | **Required** for the account and shared content; **optional** for the medical profile, photos, Google Calendar, sharing one's calendar with the co-parent, and — since REL-5 — analytics and crash reporting |
| Have you committed to Play's Families policy? | **No.** Target audience **18+ only**, **not** in the Families programme, no child imagery or "kids" wording in the listing. Settled by the terms of service (adults only) and the sign-in screen's age line (`LEGAL-REVIEW-2026-09.md` L-12) |

## Data types

"Shared" in Play's sense means sent to a third party. The co-parent is not a third party for
this purpose — they are another user of the same account family — but transfers to Google as
our processor are declared.

| Data type | Collected | Shared | Optional | Purpose |
| --- | --- | --- | --- | --- |
| Name | Yes | No | No | Account management, app functionality |
| Email address | Yes | No | No | Account management (email invitations were removed in August 2026) |
| Phone number | Yes | No | **Yes** | App functionality — `User.phone` on the profile and onboarding, and the phone numbers of emergency, school, activity and vet contacts (third parties' numbers, entered by a parent) |
| Address | Yes | No | **Yes** | App functionality — addresses on emergency and school contacts in the child's record |
| Other info | Yes | No | **Yes** | App functionality — a child's date of birth, school and activity details; how a parent's stickers address them (`users/{uid}.parentRole`: dad, mom or parent, October 2026), read by their co-parent and used only to word stickers; the phone's time zone (`users/{uid}.timeZone`, an IANA name, November 2026), see the note below |
| Device or other IDs | Yes | No | No | App functionality (the FCM push token stored on `users/{uid}`) and, with consent, analytics/crash reporting (Firebase installation ID) |
| User IDs | Yes | No | No | Account management |
| Photos | Yes | No | Yes | App functionality — receipts, event images, a photo of each child, medical and pet photos, photos in the document vault and sent in chat |
| Files and docs | Yes | No | Yes | App functionality — the family document vault and PDFs sent in chat (MON-23). Always shared with the co-parent by design; optional to use |
| Calendar events | Yes | No | No for shared events; **Yes** for a private event's time and name | App functionality — the family's shared events; and, since December 2026, **calendar events shared with another user, optional**: when a parent lets the co-parent see her calendar, the times of her private events (and their names, only with a separate explicit consent) for the next 60 days reach our servers for the co-parent alone (`availability`, see the note below) |
| Messages (in-app) | Yes | No | No | App functionality |
| Other user-generated content | Yes | No | **Yes** | App functionality — stickers between the parents (`stickers`, October 2026: one of seven fixed phrases, no free text, read by receiver and sender only); free text that is not a message or an event: each parent's parenting-plan answers (`parenting_plans`), the reason on a change request (`change_requests`), and notes on expenses, children's and pets' records. Added September 2026 (`docs/AUDIT-2026-09-play-final.md` F-7); the private journal is **not** in it — it never leaves the phone |
| Health info | Yes | No | Yes | App functionality — the **child's** medical profile, only after the parent's explicit consent (a dialog, recorded with its version and time; withdrawable in Settings). The parent's own medical profile was removed in September 2026 (`LEGAL-REVIEW-2026-09.md` L-1, L-2) |
| Purchase/financial info | Yes | No | Yes | App functionality — shared expenses; and, since December 2026, **purchase history**: the family subscription's Google Play purchase (token, order id, plan, state, dates, the purchaser's account) in `billing_purchases`, and the family's subscription state in `family_billing`, read by the family's two parents. Google Play takes the payment; the app never sees card or bank details. Optional: only a parent who subscribes |
| App interactions | Yes | No | **Yes** | Analytics — consent-gated since REL-5 |
| Crash logs | Yes | No | **Yes** | Diagnostics — consent-gated since REL-5 |
| Diagnostics | Yes | No | **Yes** | Diagnostics — consent-gated since REL-5 |
| Approximate/precise location | **No** | — | — | Re-checked: the manifest declares only INTERNET, ACCESS_NETWORK_STATE, POST_NOTIFICATIONS, CAMERA, RECORD_AUDIO, USE_EXACT_ALARM, SCHEDULE_EXACT_ALARM (API 31–32 only) and RECEIVE_BOOT_COMPLETED (the libraries add no location permission), and no location API is called. **Check before submitting:** Google Analytics derives a coarse region from the IP address on Google's side. Read Firebase's own "Data disclosure for Google Play's data safety section" page for the Analytics SDK version in the build and follow what it says for *Approximate location*; this row was written without access to that page |
| Voice or sound recordings | **No** | — | — | RECORD_AUDIO serves chat voice dictation only, through the phone's **on-device** recognizer (`data/dictation/OnDeviceSpeechDictation`); the audio is not recorded, stored or sent, and only text the parent chooses to send leaves the phone, as an ordinary message. See the note below |
| Contacts | **No** | — | — | Re-checked: `ContactsContract` appears nowhere; an emergency contact is typed by hand |
| Payment info | Yes | No | Yes | App functionality — the **IBAN** a parent types to be paid a month's settle-up (`users/{uid}.paymentIban`, October 2026). Read by their co-parent, whose phone draws a QR payment code from it; the app makes no payment, contacts no bank, and shares it with nobody else. Since 25 October 2026 also the **payments the parents record to each other** (`payments`: month, amount, currency, who paid, when it was said to have arrived) and a **child support agreement** (`support_agreements`), read by the two parents only — still no payment is made by the app. The subscription's purchase is **Purchase history**, the row above, not this one |

## Notes worth writing into the declaration

**Health data.** The child's medical profile is the most sensitive thing the app holds:
allergies, medications, conditions, blood group, vaccinations, notes, and photographs of
documents. It is optional, entered by a parent **after an explicit-consent dialog**, and readable
only by the two parents and by guests they explicitly invite for a limited time. Declare it as
**Health info → collected, optional**. The app collects no health information about the adult
users. **A photo of a child is not health info** (November 2026): it sits outside the consent,
stays when the consent is withdrawn, and is declared under *Photos*.

**Where it is processed.** Cloud Functions run in `europe-west3`; Firestore and Storage in the
project's location, which must be in the EU (`LEGAL-REVIEW-2026-09.md` L-3).

**Every photo and file is access-controlled by its family** (L-4, September 2026; MON-23 before
it). Receipts, event photos, photos of a child, medical and pet photos, vault documents and chat
attachments are stored under a path that names the family's two parents, and `storage.rules` lets
only those two download them — not a guest, a calendar friend or a professional. No public
download link is ever created. A photo taken before a parent linked a co-parent is readable by that parent alone until
the server moves it into the family. The one caveat `storage.rules` states: the path still names
an ex-partner after an unpair. This does not change the declaration (*Photos: collected, shared
with the co-parent*); it is what makes "shared" mean "with the other parent" and nobody else.

**The install referrer stays on the phone** (October 2026). A co-parent invitation's Google Play
link carries the invitation code as Play's install referrer; on its first launch the app reads the
referrer once through Google Play's Install Referrer API, takes the code from it to open the
invitation, and stores only the fact that it has read it. Nothing from the referrer is sent to our
servers or to anyone else, so it is not "collected" in Play's sense and adds no data type.

**The Bakaláři school import collects no credentials.** The parent signs in on the phone, which
talks to the school's server directly; the password is used once and never stored, and only a
refresh token stays on the device, encrypted. What it imports (school events, the day's first and
last lesson times, days without lessons) becomes ordinary *Calendar events*, already declared. Do
not declare the school login as collected: nothing about it reaches us.

**The EduPage school import stores the parent's EduPage password on the device only.** EduPage
issues no refresh token, so the password is kept, encrypted under the Keystore key in the app's
sealed preference store, and sent only to `*.edupage.org`. It is deleted on disconnect, sign-out
and account deletion. Nothing about it reaches us, so it is not "collected" in Play's sense; what
it imports (school events, tests and homework, the day's first and last lesson times when the
parent turns them on, days without lessons, and the parts of class messages and fee notices that
name an event, quoted into its description) becomes ordinary *Calendar events*, already declared.

**Receipt OCR is on-device.** ML Kit's bundled model recognises receipt text without the
photograph or the text leaving the device. On the iPhone, Apple's Vision does the same on the
phone (`VisionReceiptText`), with nothing sent anywhere. Nothing about it is collected or shared, and it is
worth saying so in the listing — it is a genuine differentiator in this category.

**Voice dictation in chat is on-device** (September 2026). The composer's microphone turns
speech into text through Android's on-device speech recognizer
(`SpeechRecognizer.createOnDeviceSpeechRecognizer`), shown only on Android 13 and later where the
phone reports one (`isOnDeviceRecognitionAvailable`); there is no fallback to the network
recognizer. The app never reads the audio buffers, writes no audio file and sends no audio
anywhere; the recognised text sits in the composer until the parent edits and sends it, and is
then an ordinary *Message*, already declared. Play's guidance treats data processed only on the
device as not collected, so *Audio → Voice or sound recordings* is **not** declared. The
RECORD_AUDIO permission is requested on the first tap of the microphone, never at start.

**Exact alarms collect nothing.** USE_EXACT_ALARM (SCHEDULE_EXACT_ALARM on Android 12 and 12L) and
RECEIVE_BOOT_COMPLETED serve event reminders only: an alarm on the phone fires at the reminder's
minute and the notification is built from the phone's own copy of the event; nothing is sent
anywhere. USE_EXACT_ALARM is not a data type in the form, but Play asks for a **permission
declaration** (Console → Policy → App content → *Exact alarm permission*): the app is a calendar that
shows notifications for the events in it.

**Pushes, server reminders and the time zone** (iPhone phase 4 part C, November 2026). The app
saves the phone's time zone (an IANA name such as `Europe/Prague`) with the profile, and the server
uses it for one thing: to plan the reminders about a request the parent has not answered and keep
them out of 21:00–08:00 on that clock. A zone is the region of a clock, not the phone's position,
and nothing reads a location to find it, so it is declared under *Other info* and **not** as
*Approximate location*; revisit if Play's form says otherwise. The request reminders are now pushes
from the server (`request_reminder`, carrying the proposer's first name, the request's kind and the
deadline), already covered by *Device or other IDs* (the token) and by the data types they name.
On an iPhone a push is delivered by Apple's push service as our processor; event and child support
reminders there are local notifications, with nothing sent. The Play listing concerns the Android
build, whose answers this does not change beyond the time zone.

**Private events are never uploaded as events — unless the parent shares her calendar.** Events
marked private are excluded from every sync path, and are not collected in Play's sense while the
parent shares nothing.

**Calendar sharing with the co-parent (December 2026, behind `CALENDAR_SHARING`, off in
release until switched on).** A parent may answer the co-parent's request with *Busy times only*
or *Everything*. Her phone then writes, for the next 60 days, the start and end of her private
events (and, with *Everything* and a separate explicit-consent screen, their names, at most 100
characters each) and her commitments in another family, live or ended (always without names), to
`availability/{familyId}__{ownerUid}`, which only the co-parent can read, and only while access
stands; the request and answer are in `calendar_shares`. That is **Calendar events → collected,
optional, purpose App functionality**. Declare it **not shared**: the co-parent is another user of
the same family, as for every shared record, not a third party. Google Calendar imports are left
out while `CALENDAR_SHARING_GOOGLE` is off (the release default); turning that flag on revisits the
Google note below. The titles consent (`users/{uid}.calendarTitlesConsent`, a version and a time)
adds no data type.

**Google Calendar is read, never written, and what is read stays on the phone** (October 2026).
Connecting it asks Google only to see the events on calendars the parent owns
(`calendar.events.owned.readonly`). An import stores the primary calendar's events for the next
twelve months on the phone as **private** events, which are not collected, as above; a parent who
switches one to shared makes it an ordinary *Calendar event*, already declared. The authorisation
passes through the `exchangeGoogleAuthCode`/`refreshGoogleAccessToken` functions, which keep only
SHA-256 fingerprints of the five most recent refresh tokens (`google_oauth/{uid}`); no Play data
type covers a credential's fingerprint, and nothing from the calendar reaches our servers.
Google's API Services User Data Policy (Limited Use) applies, and the privacy policy says so.

**Sign in with Apple adds no data type** (MON-24 phase 4, part A, November 2026). Apple shares a
*Name* (only at the first sign-in, if the parent allows it) and an *Email address* — possibly
Apple's private relay address — both already declared for account management. On the server,
`apple_tokens/{uid}` keeps Apple's refresh token for an iPhone sign-in, only to revoke it when Apple
is removed or the account deleted; like the Google fingerprints, no Play data type covers a
credential kept to end an authorisation, and it is closed to every client. Apple is the identity
provider the parent chose, not a recipient of collected data, so nothing is declared as shared. The
Play listing concerns the Android build, where an Apple sign-in goes through Firebase's web flow and
keeps no token. **Google Calendar on an iPhone** reads the same scope and keeps its events on the
phone as private events, exactly as on Android; it changes no answer here.

**Analytics and crash reporting are optional, and off until asked** (REL-5, shipped). Three
things now have to be true at once before either SDK collects anything, and this is what the
declaration should say:

1. Both auto-initialise **switched off**: `firebase_analytics_collection_enabled` and
   `firebase_crashlytics_collection_enabled` are `false` in the manifest, so nothing is collected
   in the window between process start and the app applying an answer.
2. The user has answered **yes** on the first-run screen, which is shown before sign-in and is
   changeable afterwards in Settings → App. An unanswered or declined state collects nothing.
3. The build allows it — release only, as of the August 2026 audit; debug builds never report
   whatever was answered.

**Declare both as optional, not required**, and declare the answer as changeable. The relevant
Play data types are *Crash logs* and *Diagnostics* / *App interactions* under App activity — all
"Collected, not shared", "Optional", purpose: Analytics and App functionality.

**No advertising, no ad IDs, no tracking.** The app declares no advertising SDK and does not
link data to third-party identifiers.

**AI writing help (MON-12).** The Gemini subsystem was deleted in August 2026 (MON-7). Its
replacement is server-side only: the `aiAssist` Cloud Function sends a chat thread's last 20
messages (a reply suggestion) or a month's figures (a summary) to Claude on Google Cloud Vertex AI
in an EU region, **only after the parent's opt-in consent and only when they tap for it**, and
keeps neither the prompt nor the answer. It is off on the server until configured and behind a
client flag until billing exists. **While the flag is off in the release build, nothing changes in
this declaration.** Once it is on, re-check two rows before submitting:

- **Messages (in-app)** — still *Collected*; add the purpose *App functionality* for the AI draft
  if it is not already covered, and keep it **Not shared**: Google Vertex AI processes the text
  as our processor, which Play does not count as sharing. Mark the AI use as *optional*.
- **Purchase/financial info** and **Name** — the month summary sends the parents' names and
  expense totals to the same processor; already *Collected*, still *Not shared*.

No new data type is collected: the only thing stored is a per-account daily request count
(`ai_usage/{uid}`), which is not a Play data type. If Google's Vertex AI retention for the project
turns out to include abuse-monitoring logs of prompts, say so in the privacy policy
(`{{AI_PROVIDER_RETENTION}}`); it does not change the Play answers, since Google acts as processor.
