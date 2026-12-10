# CoPlanly — Data protection impact assessment (GDPR Art. 35)

> **Status: draft for sign-off.** Prepared September 2026 from the code, alongside
> `LEGAL-REVIEW-2026-09.md`. The controller's director signs §9 after counsel has read it.
>
> **Review it again:**
> - when a feature changes what is collected, who can read it, or where it is processed;
> - when the app enters a new market;
> - at the latest, **12 months after signature**.

## 1. Why this assessment is required

The EDPB criteria (WP248 rev.01), which the ÚOOÚ's list under Art. 35(4) follows, say two criteria
normally make a DPIA necessary. CoPlanly meets four:

| Criterion | How CoPlanly meets it |
| --- | --- |
| Sensitive data (Art. 9) | A child's medical profile: allergies, medications, conditions, blood group, vaccinations, notes, photographs of medical documents |
| Vulnerable data subjects | Children, who cannot exercise their rights themselves; and parents in conflict, where one may use data against the other |
| Data concerning children | Every family record is about a child |
| Systematic recording for legal use | An immutable chat, immutable event revisions, and an export with a server-registered fingerprint that is designed to be shown in court |

## 2. Description of the processing

**Nature.** A mobile app (Android) for two separated parents to share the following, with Firebase
as the backend:
- a custody schedule and a calendar;
- expenses;
- records about their children and pets;
- a chat with files;
- a document vault.

The backend services are Cloud Firestore, Cloud Storage, Authentication, Cloud Functions in
`europe-west3`, and Cloud Messaging. Analytics and Crashlytics run only with consent. The full
inventory of data, recipients, periods and measures is `RECORDS-OF-PROCESSING.md`; it is not
repeated here.

**Scope.**
- **Data subjects:** parents (users); children; third parties named in records (grandparents,
  doctors, teachers, emergency contacts); guests, calendar friends and professionals admitted by
  the parents.
- **Scale:** expected to be thousands of families in the first year, mainly in Czechia, Slovakia,
  Germany and Austria.
- **Duration:** the life of the account, then the periods in the ROPA.

**Context.**
- **Relationship.** The two users are former partners. The relationship between them is the
  defining risk factor: the app is built for people who may not trust each other.
- **Evidence.** Some will use the app's records in custody proceedings.
- **Who enters the data.** The children do not use the app. Everything about them is entered by a
  parent.

**Purposes.**
- Coordinating the care of a child between two homes.
- Sharing what both parents need to know, including health information needed in an emergency.
- Keeping an honest record of what was agreed and said.

## 3. Necessity and proportionality

| Question | Answer |
| --- | --- |
| Is each data category necessary for the purpose? | Yes for the shared calendar, custody, expenses and chat, which are the service itself. The **child's medical profile** is optional, off until consented to (L-2), and exists so both parents hold the same emergency information. The **adult's own medical profile** was not necessary and has been removed (L-1). |
| Is there a less intrusive way? | Private events are never uploaded as events; a parent who lets the co-parent see her calendar sends busy times by default and names only with a separate explicit consent (R26). The journal never syncs. Receipt OCR is on-device. Pushes carry no content. These are the less intrusive choices, already made. |
| Legal bases | The contract (Art. 6(1)(b)) for the service. Explicit consent (Art. 9(2)(a)) for health data and for the names of events shown to the co-parent (R26). Legitimate interests (Art. 6(1)(f)) for tombstones, receipts and a departed parent's chat, each balanced in the ROPA. Consent (Art. 6(1)(a)) for telemetry and for showing the co-parent one's calendar (R26). |
| Storage limitation | Every category has a period, and the periods are enforced by scheduled sweeps (`functions/index.js`). See the ROPA. |
| Transparency | A privacy policy written from the code. A consent dialog at the point of collection. The sign-in screen names the age limit and the terms. The export states on its face what it is and is not. |
| Rights | Access, rectification and erasure are in the app. Portability is the export (PDF/CSV). Objection and restriction go through the privacy contact, answered within one month. |
| Processors | Google (Firebase / Google Cloud, including Vertex AI for the optional AI writing help) under the Cloud Data Processing Addendum; Apple (APNs) delivering pushes to an iPhone (iPhone phase 4 part C, November 2026), under Apple's developer terms. No other processor. |
| Transfers | Functions in the EU (L-3). Firestore and Storage in the location confirmed in the console (L-3, Ops). FCM, Auth, Analytics and Crashlytics under the DPF and SCCs. APNs (an iPhone's pushes) global; its basis, Apple's DPF certification, to confirm (action below). |

## 4. Risk register

**Likelihood** and **severity** are each rated 1 (low) to 4 (very high). **Risk** is their product
before measures; **residual** is the risk left after them. "Measures" names what exists in the
code today.

| # | Risk to the people concerned | L | S | Risk | Measures | Residual |
| --- | --- | --- | --- | --- | --- | --- |
| R1 | **An ex-partner keeps reading after separation.** Unpair must end access. | 3 | 3 | 9 | The audience narrows at unpair (`SHARED_AUDIENCE_COLLECTIONS`). The rules require a live pairing for the co-parent branch. Grants are deleted at unpair. Calendar feeds end. The chat is deliberately kept (both parents wrote it). | Low |
| R2 | **Photographs of a child's medical documents are reachable without authorisation**: any account for a known path; a lapsed guest or ex-partner through a kept URL. | 3 | 4 | 12 | **L-4, fixed in code:** every photo sits under its family's path (`{prefix}/{familyId}/{recordId}/…`) and `storage.rules` admits only that family's two parents — never a guest, friend or professional; a photo taken before pairing is readable by its uploader alone until the server moves it into the family. No download URL is minted; a reader downloads as themselves and the bytes are checked against a stored SHA-256. No overwrite; tested offline on every change (`storage-record-photos.test.js`) and between two phones (`TwoParentRecordPhotosTest`). Remaining: an ex-partner keeps the paths they already hold (the gate does not move at unpair, as for the chat), and a URL copied from an older build works until `purgeLegacyPhotoPaths` deletes its object. | **Low** once `storage.rules` is deployed and `purgeLegacyPhotoPaths` has run; high on the live bucket until then |
| R3 | **A server-side breach of health data** (misconfigured rules, compromised admin credential). | 2 | 4 | 8 | Rules tested offline on every change (`firestore-tests/`, 768 cases, Storage rules included). No client can list other families' data. Admin access limited to the owner's Google account. Google's encryption at rest. EU region. Breach procedure. | Medium |
| R4 | **A lost or shared phone exposes the family's records.** | 3 | 3 | 9 | The database is encrypted with SQLCipher under a Keystore key. Backup and device transfer are off. Tokens are held in encrypted storage. The Firebase cache and image cache rely on Android file-based encryption (disclosed). | Low |
| R5 | **Coercive control**: one parent uses the app to monitor or harass the other. | 3 | 3 | 9 | No location is collected. No read receipts beyond "delivered/read" and a request's first opening (R22). A tone hint before sending. Messages are immutable, so harassment is recorded, not erased. Acceptable-use terms with suspension. A notice-and-action route (DSA Art. 16). **No block function**: the export and the terms are the remedy, by design, because blocking a co-parent breaks the shared schedule. | Medium (inherent) |
| R6 | **A record used in court is misrepresented or altered.** | 2 | 4 | 8 | Messages and revisions cannot be edited or deleted by clients. Revisions carry the server's clock. The export states it records what was written, not what happened. SHA-256 receipts let a court check a file is unaltered. | Low |
| R7 | **Erasure destroys the other parent's evidence.** | 3 | 3 | 9 | 30-day retention of the chat with notice (L-5). Receipts kept 10 years without identity (L-6). | Low |
| R8 | **Access by a third-country authority** to children's health data. | 1 | 4 | 4 | Functions in the EU. Firestore and Storage in the EU once confirmed (L-3). Google certified under the DPF. No data sent to any US service beyond Google's global infrastructure (FCM, Auth) and, for an iPhone, Apple's push service (APNs), which carries only a notification's facts (names, among them the first names of the children a day swap moves, a title, an amount, the start of a message). | Low (if the database is EU) |
| R9 | **Over-broad sharing with invited people.** | 2 | 3 | 6 | Grants are always time-limited. A guest gets one child's record only. A friend gets the calendar only. A professional needs both parents' consent, may keep access for at most 180 days, and is refused the chat, expenses and child records. Every grant is visible to both parents and revocable by either. | Low |
| R10 | **Over-retention.** | 3 | 2 | 6 | Sweeps for: tombstones (90 d); notifications (30 d); lapsed grants; idle calendar feeds (90 d); departed chat (30 d); receipts (10 y); reservations (7 d); stale invitations. Inactive accounts (L-16, owner decision 5 December 2026): warned after 24 months without use, by push and email, and deleted 60 days later unless used (`sweepInactiveAccounts`); never on unreadable metadata, re-read before each deletion, at most 50 per run. | Low |
| R11 | **Account takeover** by a partner who knows the password. | 3 | 3 | 9 | Firebase Auth, password reset, Google and Apple sign-in. Sign-in methods (Settings → Account) are added only from a signed-in session, the account's methods are visible there, and the last one cannot be removed. **No second factor yet** (L-18). | Medium |
| R12 | **Lock-screen disclosure** of the other parent's words. | 3 | 2 | 6 | Pushes carry a type, never text. The wording comes from the receiving phone. | Low |
| R13 | **Telemetry revealing family life.** | 2 | 2 | 4 | Off until consent. No content in events. No user ID set in Analytics. Pseudonymous installation ID, disclosed accurately (L-13). | Low |
| R14 | **Consent not demonstrable or not specific** (health data). | 3 | 3 | 9 | A dialog at the point of collection. Version and time recorded on the profile. Withdrawal in Settings clears what this parent entered (L-2). | Low |
| R15 | **The child's own rights ignored as they grow up.** | 2 | 2 | 4 | The policy says how a child, or a young adult, can exercise their rights through the privacy contact. The parents can delete a child's record at any time. | Low |
| R16 | **School credentials exposed** (Bakaláři and EduPage imports): a stored password, or a token readable off the phone, would open the child's whole school record — grades, absences, messages. | 2 | 4 | 8 | Bakaláři's password is never stored, only used once on the device. **EduPage issues no refresh token, so its password is stored (owner decision, November 2026), only on the device, sealed in `EncryptedPreferences` under the Keystore key, sent only to `*.edupage.org`, and deleted with the connection.** The Bakaláři refresh token is sealed in `EncryptedPreferences` under the Keystore key, bound to the signed-in account, and cleared on sign-out, disconnect and deletion. The app reads only the timetable, events, tests, homework, and the class's and school's messages and fee notices, of which it keeps only the parts that name an imported event exactly, quoted into that event's description (never a message to the parent alone; design `docs/superpowers/specs/2026-11-21-edupage-event-details-design.md`); nothing passes through our servers. HTTPS only. A quoted class message may name other pupils or staff and reaches the co-parent with the event: the same audience the school wrote it for (the class's parents), accepted. | Low |
| R17 | **The co-parent's messages are processed at the other parent's request** (AI reply suggestion, MON-12): the author of the words did not ask for the processing and may object to it. | 3 | 2 | 6 | Opt-in consent of the requester, recorded with its version (`users/{uid}.aiConsent`), withdrawable. Legitimate interest of the requester in answering correspondence addressed to them (Art. 6(1)(f)), stated in the policy with a right to object. **Minimisation**: the last 20 messages only, attachment names only, the co-parent named by display name, nothing stored or logged by us. EU processing on Vertex AI under Google's DPA. The server checks the requester is a participant of a live pairing, as the chat rules do. Open: an in-app way for the co-parent to opt their messages out (owner decision); counsel's view on incidental Art. 9 data in messages. | Low / Medium |
| R17a | **The assistant answers from the co-parent's shared records** (December 2026, `functions/ai-agent.js`): their shared events, notes and requests reach the model at the other parent's question, and a wrong answer could be read as fact in a dispute. | 3 | 2 | 6 | Read-only tools keyed on the one live family; the co-parent's own calendar only under their P16 consent and titles only in titles mode; no chat, health records, documents or expenses; records passed as inert data with an instruction to ignore instructions in them; answers only from tool results, neutral, no legal advice; nothing sent or saved without the parent's own tap; nothing stored or logged but numbers; AI consent version 2 names the assistant. | Low |
| R18 | **Prompt injection**: the co-parent writes a message meant to steer the model (make it insult, disclose, or put words in the requester's mouth). | 3 | 2 | 6 | Messages are sent as inert JSON inside delimiting tags that a message cannot close (`<`, `>`, `&` escaped); the system prompt says their content is data and any instruction inside it is to be ignored. The model has **no tools and no data** beyond those 20 messages, so an injection can only change the draft. The draft goes to the requester alone and is never sent automatically. Tested in `functions/test/ai-assist.test.js`. | Low |
| R19 | **The model drafts something harmful** — hostile, inaccurate, inventing a commitment, or reading like legal advice — and a parent sends it in a dispute. | 2 | 3 | 6 | The parent always edits and sends the draft themselves; nothing is posted by the model. The prompt asks for brief, neutral, BIFF-style text, forbids invented facts (placeholders instead), legal, medical or financial advice and blame. A small output cap, and a low temperature where the chosen model accepts one (`AI_TEMPERATURE`). The summary is restricted to validated numbers. The app is to present it as a suggestion in the message box, never as a sent message (client contract). Messages may mention a child's health: counsel to confirm the basis for that incidental Art. 9 data (see ROPA P15). | Low |
| R20 | **A parent in two families exposes one family's child records, health data included, to the other family's parent.** Found in the October 2026 closed test, by a tester who co-parents in two families: every writer of a child's or a pet's audience named the co-parent of the family the phone was *showing*, so after a switch to the second family one sync re-uploaded the first family's children with that family's parent in `sharedWith` (medical profile, allergies, medications), and the rules accepted it because they bounded an audience by the writer's co-parents, not by the record's family. | 2 | 4 | 8 | **Fixed in code (October 2026):** a child's or pet's record names only its own family's other parent (`FamilyAudience.recordPartnerFor`), never the family on screen; a record that belongs to no family names nobody while its parent has two co-parents; neither the phone's backfill nor a save assigns a family by guess. `firestore.rules` lets a write add to a child's or pet's `sharedWith` only the two parents its family id names, or a guest the same write names on a child's record, checked against the family before and after the write. Tested offline (`child-pet-family-audience.test.js`), between three accounts on the emulators (`MultiFamilyRecordsTest`) and in unit tests. **Extended by the isolation audit (October 2026)** to every record: events, expenses, change requests, school imports, record photos and the export follow their own family the same way; an ended family's records go to nobody; a parent's own record of no family is shared with nobody until they assign it; the rules refuse an outsider of one family (its co-parent, family friend, professional or a child's guest) every record of the other (`cross-family-outsiders.test.js`), and `FamilyIsolationTest` sweeps every document, both other phones and every push for a canary word across three accounts on the emulators. **Operator actions:** deploy the rules. **The repair:** not run by the owner's decision of 20 October 2026; **reversed on 5 December 2026**. The incident is assessed as a personal data breach of a child's health data, to be notified to the ÚOOÚ and the families, and `repairChildAndPetAudiences` is to be run (dry run with `report: true` first, which names the affected families to the operator alone) — `incidents/2026-10-cross-family-leak.md`. The rules are deployed (owner, 5 December 2026). | **High** until the repair has run and the families are told; then **Low** |
| R21 | **A parent in two families has one family's custody schedule written into the other family's document**, readable by that family's co-parent: the pattern of days, the seasonal layers with the names the parents gave them, and which child follows a schedule of its own (by record id). Found while reviewing the October 2026 closed-test fixes: the phone kept one active custody row for every family, and with the second family on screen every sync, the Room mirror and the pattern editor took it for that family's. | 2 | 3 | 6 | **Fixed in code (October 2026, schema 45):** each custody row names its family, every read answers for the family on screen, and a row reaches only its own family's document (`ActiveCustodyRow`, `SignedInFamilies.pairFor`); a row from before the change counts as the family's only while its parent has one co-parent. Tested between three accounts on the emulators (`MultiFamilyCustodyTest`), on a real database (`CustodyModelDaoTest`) and in unit tests. **No automatic repair:** nothing says which family's pattern a document held before the fix, and no rule can tell one family's pattern from another's. A family whose document was overwritten sets its schedule again; on the live project, a two-family account that used the custody schedule is assessed under `BREACH-PROCEDURE.md` §3. | **Low** once the two-family accounts run this build; an older build in such an account can still write it |
| R22 | **An opened mark used to pressure the other parent.** Since phase 3a (October 2026) a request can carry a deadline, and its proposer sees when the answering parent's phone received it, when that parent first opened it and how many reminders were sent. In a hostile separation "you opened it at 21:14 and still haven't answered" is a lever, and reminders can feel like being chased. | 3 | 2 | 6 | **Opening pushes nobody**: the mark is a field the proposer's card reads, never a notification. **No reminders at night**: the answering phone plans them in its own time zone at delivery and moves any that fall between 21:00 and 08:00. **The server sends them** (iPhone phase 4 part C, November 2026: `request_reminder`, for both platforms), from that plan or, when no phone received the clock, from its own plan made the same way in the time zone the answering parent's app saved on their profile (`users/{uid}.timeZone`); with no zone stored it waits for the phone's plan. At each planned time it re-reads the request inside the step's transaction and sends nothing for one already answered, withdrawn or past its last chance, and nothing between 21:00 and 08:00 in the stored zone — a sweep delayed into the night moves the reminder to the next 08:00, or drops it when that is past the deadline; reminders that fell due together go as one push. The push goes to the answering parent alone and carries the proposer's first name, the request's kind, the deadline and the family id, never the request's content. **A reminder counts as given when sent**, not shown (a push cannot report that), so the proposer's "reminded N of M" says what the server sent, and N never exceeds M; a reminder to an answering parent whose profile holds no push token (pushes switched off, an iPhone without permission, a signed-out phone) is neither sent nor counted. Residual: for an account whose phone never saved a zone (an older build), a reminder from the phone's plan may go a few minutes into 21:00 when the sweep runs late, since the quiet hours cannot be checked without a zone; and while an older Android build is still in use it reminds from its own plan too, so a parent may be reminded twice. At most three, and **none after the last chance**: the one last-chance push is the reminder, and the proposer can give it once. **The mark is written once** and never changed — by the answering parent's phone only, which never stamps it before the request was sent, and the rules refuse a second write or one by the proposer — so it cannot be refreshed to say "opened again". No answer **changes nothing** in the calendar: the request closes as "No answer", and a pending custody or expense split proposal is withdrawn so it stops blocking the other parent's own. **The server decides the end** (MON-25, November 2026): a scheduled function in `europe-west3` reads the clock and its request every five minutes, closes it, posts the "No answer" card in the family's thread and pushes the **proposer** alone — once when the deadline passes while a last chance can still be given, once at the end. The answering parent is never pushed by it. The pushes carry the answering parent's first name and the family id, never the request's content, and a proposer who switched pushes off gets none (the inbox and the card still say it). The function writes seven fields of its own on the clock (when to look next, when it told the deadline and the end, when it was done, and the reminders' own plan, how many it sent and the last planned time it acted on), which no phone can write and which are deleted with the clock. Nothing beyond times the answering parent's own phone wrote: no location, and no opening after the first. **Only what was on screen**: on the iPhone, whose hidden tabs stay composed, the mark is written only while the card or the pop-up is visible (`WhenScreenVisible`, November 2026). Tested in `request-deadlines.test.js` (rules), `profile-timezone.test.js`, `ReminderPlanTest`, the plan's shared fixture (`functions/test/fixtures/reminder-plan-cases.json`, read by `reminder-plan.test.js` and `ReminderPlanFixtureTest`), `functions/test/request-clock-steps.test.js` and `request-clock-sweep.test.js`, and between two phones (`TwoParentRequestDeadlinesTest`, `TwoParentServerClocksTest`). | Low |
| R23 | **A sticker read as the app taking a side, or used as sarcasm.** Since October 2026 a parent can receive a badge such as "You are a great dad": from the co-parent (earlier test builds also gave one for answering requests in time; since 24 October 2026 the app gives none, because answer times read as a score between two parents in conflict). In a hostile separation an automatic praise of one parent, or a co-parent's sticker after a dispute, can read as a judgement; and the parent role it is worded by (dad, mom or parent) is about the person. | 2 | 2 | 4 | **Fixed phrases only** — seven, no free text, so nothing can be written into one; the rules refuse any other kind. **The app's stickers are private and quiet**: only their receiver sees them, they push nobody, they are never counted against the other parent or shown to them, and they are not in the chat or an export. **The role is never guessed** — not from a name, a slot or a colour — has a neutral answer, is asked once in words that say it is used only for stickers and that the co-parent can see it, and every other label in the app stays the person's name. A sent sticker shows its sender only "delivered" or "seen", written once with the server's time. Stickers end with the family (unpair) and with either account. Tested in `stickers.test.js` (rules), `StickerTextTest` and between two phones (`TwoParentStickersTest`). | Low |
| R24 | **A child's portrait reaches someone it was not meant for.** Since the November 2026 redesign a parent can add a portrait to a child's record (`child_info.photo`): a new category of a child's personal data — a face, not health data, so it sits behind no consent and stays when the health consent is withdrawn. | 2 | 3 | 6 | **Who sees it:** the family's two parents only; the screen says so under the portrait ("Only you and {co-parent} see this photo"), and a guest, a family friend or a professional is never shown it (`RecordPhotoAccess`). **Where:** Cloud Storage under the family's path (`child_photos/{familyId}/{recordId}/…`, `solo_{uid}` before pairing, moved into the family by `movePhotosToFamily`), gated by `storage.rules`' `isOneOfPair`; no download URL is minted, a reader downloads as themselves and the bytes are checked against the stored SHA-256; nothing can be overwritten. **Retention:** with the record — replacing it uploads the new object and then deletes the old one, removing it deletes the object before the reference; a deleted child's tombstone takes the portrait with it at the 90-day sweep (`FILES_SWEPT_WITH_TOMBSTONE`), and account deletion removes the folders of the departing parent's records (`AUTHORED_FILES`). Tested offline in `storage-record-photos.test.js` and in `ChildInfoViewModelTest`. **Remaining:** an older build, which knows no `photo` field, rewrites the record without it, so the reference is dropped while the object stays in Storage, unreadable by any screen, until the record's tombstone is swept or the account is deleted; and, as for every record photo (R2), the path does not narrow at unpair. | Low once `storage.rules` is deployed |
| R25 | **Sign-in methods used to probe for accounts, or Apple's token kept or leaked** (MON-24 phase 4, part A, November 2026). Linking a method another account holds, or a sign-in that Firebase answers "exists with a different credential", could tell an ex-partner that an address has a CoPlanly account or which way it signs in. And to revoke Sign in with Apple the server keeps Apple's refresh token (`apple_tokens/{uid}`), a credential to the parent's Apple authorisation. | 2 | 3 | 6 | **No lookup**: a method another account holds links nothing and the message names nothing about it; the different-credential answer is one generic sentence that names no method; no `fetchSignInMethodsForEmail`, and no merge on the server. A brand-new account from Apple or Google is asked once, on its own phone, whether the parent already has one. **The token**: only for an iPhone sign-in, only when its Apple user is the caller's linked one; the collection is closed to every client; the Apple key lives only in `functions/.env`; nothing logs a code, token or key; revoked and deleted on unlink, and on account deletion deleted even when Apple's revoke fails. Tested in `functions/test/apple-tokens.test.js`, `apple-auth.test.js` and `firestore-tests/rules/apple-tokens.test.js`. **Remaining**: after a deletion whose revoke failed, the Apple grant stays in the parent's Apple ID settings until they remove it (the policy says how). | Low |
| R26 | **The co-parent learns the owner's schedule** (calendar sharing, December 2026). A parent can let the other see when she is busy, and in titles mode the names of her private events: in a hostile separation a schedule shows where a parent is and with whom, and a name can reveal health, a new relationship or other people. A request can also be used to pressure ("why won't you share?"), and the owner's other family could be exposed through it. | 3 | 3 | 9 | **Consent, and busy-only by choice**: nothing is shared until the owner answers; she chooses busy times only, everything, or no, and titles need a separate explicit consent screen recorded with its version (`users/{uid}.calendarTitlesConsent`, Art. 9(2)(a)). **Enforced, not hidden**: in busy mode no title leaves her phone, and the rules refuse a busy-mode layer that carries titles. **Instant narrowing**: the read rule follows the share, so a switch to busy times makes a layer with titles unreadable at once, before her phone rewrites it, and the same transaction deletes it; closing deletes the layer. **Other families**: her commitments in another family, live or ended, count only when she created them or they are important, and are always untitled, in either mode (CLAUDE.md item 46). **The calendar stays private**: the layer is a separate collection the viewer alone reads — no private event ever reaches `events`, so the export, the calendar feed, friends, professionals and revisions never see it. **No copy on the viewer's phone** beyond the Firebase SDK's offline cache, and nothing of it is drawn after a sign-out or under another family. **No nagging**: a "No" or a closing holds seven days before a new request, enforced by the rules on the server's clock (the share keeps its request and decision times for that, and none of the owner's calendar); no pop-up, no chat card, no count or score of how busy anyone is. Ends with unpair and account deletion. Pushes name the sender and the answer, never an event. **Google imports are left out** in release (`CALENDAR_SHARING_GOOGLE` off) until Google's Limited Use and the consent screen are settled. Tested in `calendar-shares.test.js` (rules), `AvailabilitySourcesTest`, `AvailabilityCodecTest`, `AvailabilityPublisherTest`, `CalendarShareStoreTest` and between two phones (`TwoParentAvailabilityTest`). **Remaining**: a layer is as fresh as the owner's last sync, and the last one stays readable while access is open if her phone stops syncing; a titles grant made under an earlier wording is not yet turned back to busy times when the consent's version moves (`CALENDAR_TITLES_CONSENT_VERSION` is 1, so nothing is affected until it is bumped). | Low |

## 5. Measures summary

**Technical.**
- Server-enforced access rules, tested offline on every change.
- Device database encryption.
- An EU processing region.
- No content in pushes.
- On-device OCR.
- A private journal that never syncs.
- An immutable record with server clocks.
- Hashed calendar tokens.
- Apple's refresh tokens on the server only, closed to every client, revoked on unlink and deletion.
- Sign-in methods that never name another account.
- A calendar shown to the co-parent only by consent: busy times by default, names behind an explicit consent, refused by the rules the moment access narrows (R26).
- Time-limited grants.
- Scheduled deletion sweeps.
- Consent-gated telemetry, disabled before any code runs.

**Organisational.**
- The privacy contact, answered within one month.
- The breach procedure and register.
- The ROPA.
- This DPIA, reviewed yearly.
- Counsel's sign-off on user-facing texts.
- The rule that code changes to data handling change these documents in the same pull request
  (`CLAUDE.md`).

## 6. Consultation

The views of the data subjects (Art. 35(9)) are sought through the closed test's feedback. The
questions asked of testers:
- whether what the consent dialog says is clear;
- whether the 30-day window after a co-parent's deletion is right.

Record the answers here before the public release.

## 7. Residual risk and conclusion

With **L-4 fixed**, **R20's rules deployed**, and **the Firestore location confirmed in the EU**,
no residual risk is high. Prior consultation of the ÚOOÚ under Art. 36 is
then **not required**.

L-4 is fixed in the code (September 2026). **Until `storage.rules` is deployed and
`purgeLegacyPhotoPaths` has run, R2 remains high on the live bucket** and the processing should
not be offered to the public.

R20 is fixed in the code (October 2026) and the rules that bound a child's and a pet's audience to
its family are deployed. **What the leak already wrote is still readable by the other family's
parent until `repairChildAndPetAudiences` has run.** The owner accepted that on 20 October 2026 and
reversed it on 5 December 2026: the leak is handled as a breach — assessed, notified and repaired
(`incidents/2026-10-cross-family-leak.md`). R20 stays high until the repair has run.

The two medium residual risks, R5 (coercive control, inherent in the use case) and R11 (account
takeover), are accepted, with the second factor planned (L-18).

## 8. Action plan

| Action | Risk | Owner | Due |
| --- | --- | --- | --- |
| Photos behind family-keyed rules, no download URLs (L-4) | R2 | Engineering | **Done** (code, September 2026) |
| Deploy `storage.rules` and the functions; run `purgeLegacyPhotoPaths` once | R2 | Ops | Before public release |
| A child's and a pet's audience bound to its own family, in the client and the rules | R20 | Engineering | **Done** (code, October 2026) |
| Deploy the functions and `firestore.rules` | R20 | Ops, owner | Now: the closed test already has an account in two families |
| Assess R20/R21 as a breach, notify the ÚOOÚ (late, with reasons) and the affected families, run `repairChildAndPetAudiences` (`incidents/2026-10-cross-family-leak.md` §4) | R20, R21 | Owner, Ops | **Now** (decision of 5 December 2026, reversing 20 October) |
| A custody schedule kept per family on the phone (schema 45) | R21 | Engineering | **Done** (code, October 2026) |
| Ask the closed test's two-family accounts to update; check each of their families' schedules, assess under `BREACH-PROCEDURE.md` §3, and set any overwritten schedule again | R21 | Owner | Now: the closed test already has an account in two families |
| Request deadlines with the opened mark's limits: no push on opening, no reminders at night or after the last chance, the mark written once | R22 | Engineering | **Done** (code, October 2026) |
| Deploy `firestore.rules` and its indexes, then the functions (the two request cards pushed to nobody, account deletion reaching `request_deadlines`) | R22 | Ops | With the build that ships request deadlines |
| Request clocks' deadline and end on the server (MON-25): deploy the functions and the rules, run `backfillRequestClockSchedule` once, then release the clients that leave the steps to the server | R22 | Ops | **Built** (November 2026), not deployed |
| Request reminders on the server (iPhone phase 4 part C): deploy `firestore.rules` (the bounded `timeZone`), then the functions, run `backfillRequestClockSchedule` again so the open clocks get their reminders, then release the clients that stop scheduling their own (`functions/README.md`) | R22 | Ops | **Built** (November 2026), not deployed |
| Pushes to an iPhone: confirm with counsel Apple's APNs as a processor and its transfer basis (DPF certification); the APNs key in the Firebase console; apply for Apple's notification filtering entitlement, so a push for another account shows nothing rather than the neutral fallback | R22, R8 | Owner, counsel | Before an iPhone build reaches users |
| Confirm the Firestore location; new EU project if it is in the US | R3, R8 | Ops | Before public release |
| Run `purgeParentHealthFields` after the L-1 build ships | L-1 | Ops | At release |
| Second factor | R11 | Engineering | Within 6 months of release |
| Sign in with Apple: the owner's console steps (`functions/README.md`), the deploy of `firestore.rules` (`apple_tokens`) and the functions, device check §3.42, then the release flag as its own pull request | R25 | Owner, Ops | Before the flag is switched on in release |
| Calendar sharing with the co-parent: deploy `firestore.rules` (`calendar_shares`, `availability`, `calendarTitlesConsent`) and the functions (unpair and deletion), run device check §3.51, then switch `CALENDAR_SHARING` on in release | R26 | Owner, Ops | Before the flag is switched on in release |
| Before `CALENDAR_SHARING_GOOGLE` in release: owner and counsel settle whether Google's Limited Use wording and the OAuth consent screen allow Google Calendar events to reach the co-parent, re-verify if needed, and change the policy's Google paragraph and `web/index.html` in the same pull request | R26 | Owner, counsel | Before the Google flag is switched on in release |
| Before bumping `CALENDAR_TITLES_CONSENT_VERSION`: make an existing titles grant fall back to busy times until its owner agrees to the new wording | R26 | Engineering | Before the consent's wording changes |
| Inactive-account rule (L-16) | R10 | Engineering | **Done** (code, December 2026). Owner: choose an email provider and sign its DPA, install the "Trigger Email from Firestore" extension on `mail`, deploy the rules and functions, then set `INACTIVE_ACCOUNTS_ENABLED=true` |
| Tester consultation recorded in §6 | — | Owner | Before public release |
| Before enabling AI writing help: verify Claude's availability in the chosen EU Vertex region, configure Vertex data retention (prompt caching, abuse logging, zero data retention if eligible) and fill `{{AI_PROVIDER_RETENTION}}`; counsel to confirm the Art. 6(1)(f)/Art. 9 reasoning of ROPA P15; decide whether a co-parent can opt their messages out | R17–R19 | Owner, counsel | Before the client flag is switched on |

## 9. Sign-off

| Role | Name | Date | Signature |
| --- | --- | --- | --- |
| Controller (director of Alamar P.M., s.r.o.) | | | |
| Counsel (advokát) | | | |
| DPO | Not appointed; see LEGAL-REVIEW L-14 | | |
