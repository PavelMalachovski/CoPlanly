# CoPlanly — Record of processing activities (GDPR Art. 30(1))

> Mandatory from the first user: the Art. 30(5) exemption for organisations under 250 people does
> not apply to processing of special categories, and this app processes a child's health data.
> Kept up to date with the code: a change to what is collected, where it goes or how long it stays
> changes this record in the same pull request (`CLAUDE.md`, "Legal and GDPR"). The authority may
> ask for it at any time (Art. 30(4)).
>
> Written September 2026 from `firestore.rules`, `storage.rules`, `functions/index.js` and the
> app's data layer. See `LEGAL-REVIEW-2026-09.md` for the reasoning behind each period and basis.

## Controller

| | |
| --- | --- |
| Controller | Alamar P.M., s.r.o., Jaurisova 515/4, Michle, 140 00 Praha 4, Czech Republic, IČO 28391845 |
| Representative (Art. 27) | Not needed: established in the EU |
| Privacy contact | coplanly@gmail.com — read by {{NAMED_PERSON}} |
| DPO | Not appointed (LEGAL-REVIEW L-14); reassess at ~10,000 families |
| Joint controllers | None. Parents using the app for their own family are within the household exemption (Art. 2(2)(c)) for their own use; the company remains controller for the service (Recital 18). A professional admitted by both parents is an **independent** controller of what they read, under their own professional duties. |

## Processor

| Processor | Services | Terms | Location |
| --- | --- | --- | --- |
| Google Ireland Ltd / Google LLC (Firebase, Google Cloud) | Firestore, Cloud Storage, Cloud Functions, Authentication, Cloud Messaging, Analytics, Crashlytics, Cloud Logging; **Vertex AI** (Anthropic's Claude model, served by Google) for P15 once enabled | Google Cloud Data Processing Addendum; Firebase Data Processing and Security Terms; SCCs incorporated; for Vertex AI also Google's Service Specific Terms for generative AI / partner models (**to verify**, see P15) | Functions: `europe-west3`. Vertex AI: `AI_VERTEX_REGION`, an EU region (default `europe-west1`). Firestore/Storage: the European Union. FCM, Auth, Analytics, Crashlytics: global |
| {{EMAIL_PROVIDER}}, through Firebase's "Trigger Email from Firestore" extension (December 2026) | Sends the inactivity warning (P1): the account address and the email's text, nothing else | The provider's DPA (**to sign** before `INACTIVE_ACCOUNTS_ENABLED` is switched on); SCCs if outside the EEA | **to confirm**: prefer an EU region |
| Apple Inc. (Apple Push Notification service, APNs), from iPhone phase 4 part C (November 2026) | Delivers each push to an iPhone: Firebase Cloud Messaging hands it over with the iPhone's APNs token | Apple Developer Program License Agreement (APNs used only to deliver the app's notifications); transfer basis **to confirm** with counsel (Apple's Data Privacy Framework certification, see "Transfers") | Global |

Google's sub-processors are listed by Google and accepted under the Addendum; whether Anthropic
appears among them for Claude on Vertex AI is for counsel to confirm (P15). No other processor
is used but Apple's push service for an iPhone and the email provider for the inactivity warning
(above): no other email service, no support desk, no
advertising or attribution SDK, and no AI service other than the one in P15, which the company
reaches only through Google Cloud.

**Apple is a processor only for delivering pushes to an iPhone (P10).** A parent who chooses Sign in
with Apple (P1a) uses Apple as an identity provider; there Apple is an independent controller of the
Apple ID under its own terms, and receives from us only the authorisation code to exchange and the
refresh token to revoke.

## Processing activities

Security measures (Art. 30(1)(g)) common to every activity are in the last section; each row names
only what is specific to it.

### P1. Accounts and linking

| | |
| --- | --- |
| Purpose | Provide an account; link two co-parents; decide who may read what |
| Data subjects | Parents |
| Data | Name, email (from an Apple sign-in, possibly Apple's private relay address; Apple shares the name only at the first sign-in, and it fills only a blank profile name), the linked sign-in methods (email and password, Google, Apple — Firebase Auth's providers; the last cannot be removed), optional profile photo (Google), optional date of birth and phone, auth identifier, parent slot (and, for a moment after a pairing that moved it, the time it moved, `slotMovedAt`, removed by the parent's phone at its next sync), partner uids, FCM token (one per account: the phone that registered last, Android or iPhone), the phone's time zone (`timeZone`, an IANA name of at most 64 characters, written by the app with the profile, iPhone phase 4 part C: the server plans a request's reminders and keeps their quiet hours in it, P2), country and region, onboarding state, whether the family cares for children, pets or both (`caresFor`), health-data consent record `{version, atMillis}`, AI-assist consent record `{version, grantedAt}` (P15), consent to showing event names to the co-parent `calendarTitlesConsent` `{version, grantedAt}` (P16), optional IBAN for being paid a settle-up (`paymentIban`, October 2026), how stickers address the parent (`parentRole`: dad, mom or parent — asked once, used only to word stickers, October 2026); the version of the terms of service accepted and when (`termsAccepted`, the record of the contract) |
| Legal basis | Art. 6(1)(b) contract; the consent record is kept under Art. 7(1) to demonstrate consent |
| Recipients | The linked co-parent (name, slot, photo, the sticker role, and the IBAN, from which their phone draws a QR payment code — nothing is sent to a bank); before linking, a signed-in person entering the inviter's code sees the inviter's **first name** only (`previewPairingInvitation`, rate-limited per account, writes nothing). An invitation's Google Play link carries the code as the install referrer, which the invited parent's app reads once on the phone to prefill it (Play Install Referrer API); nothing from it reaches the controller |
| Retention | Life of the account; deleted at once on account deletion. **An account unused for 24 months** (no sign-in and no token refresh, read from Firebase Authentication's metadata) is warned by push and email (`inactive_notices/{uid}`, `mail/{id}`) and deleted 60 days later through the account-deletion path, unless used meanwhile (`sweepInactiveAccounts`, `functions/inactive-accounts.js`; LEGAL-REVIEW L-16, owner decision 5 December 2026). Off until `INACTIVE_ACCOUNTS_ENABLED=true` |
| Where | `users/{uid}`, `families/{id}`, Firebase Auth, Room `users` |

### P1a. Sign in with Apple (MON-24 phase 4, part A, November 2026)

| | |
| --- | --- |
| Purpose | Let a parent sign in with their Apple ID, and revoke CoPlanly's access to it when they remove Apple or delete their account, as Apple requires (App Store guideline 5.1.1(v)) |
| Data subjects | Parents who choose Apple |
| Data | In Firebase Auth: the Apple provider (Apple's user id), the email Apple shares (own or relay) and, once, the name (P1). On the server: `apple_tokens/{uid}` = `{refreshToken, clientId, storedAtMillis}`, only for an Apple sign-in or link made **on an iPhone** — the iPhone sends Apple's one-time authorisation code to `exchangeAppleAuthCode`, which redeems it with a client secret signed by the Apple key in `functions/.env`, and keeps the token only when the token's Apple user is the caller's linked one. An Apple method added **on Android** (Firebase's web flow) hands the app no code, so nothing is kept |
| Legal basis | Art. 6(1)(b) contract: the sign-in the parent chose, and ending it with the account (Apple makes revoking the token a condition of offering it); counsel to confirm |
| Recipients | Apple (the code, the token to revoke); nobody else. The collection is closed to every client (`firestore.rules`) |
| Retention | While Apple is linked. `unlinkApple` revokes and deletes it (Apple's `invalid_grant` counts as already revoked; any other failure keeps it and the parent retries). `deleteAccount` revokes it and **deletes it even when the revoke fails** (least retention; the grant may then stay in the parent's Apple ID settings until they remove it) |
| Where | `apple_tokens/{uid}`, Firebase Auth; the nonce for the sheet is made on the phone and never stored |

### P2. Family records: calendar, custody, expenses, plan, change requests

| | |
| --- | --- |
| Purpose | The shared service |
| Data subjects | Parents; children (named in records); third parties named in event text |
| Data | Events (title, time, place, notes, photo), custody schedule, swaps, seasonal layers, contact windows, expenses (amount, currency, category, receipt photo), budgets written by earlier builds (this one no longer creates or reads them), parenting plan answers, change requests; the expense split agreement and a pending proposal to change it with the latest answer (each also posted as a chat note); for a request sent with a deadline (a change request, a day swap, a custody proposal, an expense split proposal, an event awaiting an answer), its clock: the deadline, the first affected moment, when the answering parent's phone received it and its reminder plan (up to three times), when that parent first opened it (shown to the proposer), a last chance's start and end, and a "no answer" outcome with its time; and, written by the server alone (MON-25, November 2026), when it next looks at the clock, when it told the proposer the deadline passed and that the request ended, and when it was done with it; and, since iPhone phase 4 part C (November 2026), the reminders' own plan when no phone received the clock (made in the answering parent's profile time zone, P1), how many reminders it sent and the last planned time it acted on. A scheduled function in `europe-west3` reads a clock and its request every five minutes to decide the reminders, the deadline notice and the end: it pushes the answering parent a reminder at each planned time while the request still waits and outside 21:00–08:00 on their clock (a reminder counts as given when sent, not shown), closes the clock, posts the "No answer" card in the family's thread, withdraws a custody or expense split proposal still waiting, and pushes the proposer (P10) |
| Legal basis | Art. 6(1)(b) |
| Recipients | The co-parent; a calendar friend (calendar only, time-limited); a professional with both parents' consent (calendar, custody, plan; ≤ 180 days); whoever holds a calendar-feed link a parent created. Request clocks: the two parents only |
| Retention | Life of the account. An individual deletion is a tombstone for **90 days** (so the other phone learns of it), then swept. On account deletion the departing parent's half of the parenting plan is also removed from the plans of families they had already left (found through accepted invitations); the former co-parent's half stays. At unpair a co-parent loses read access to the family's expenses and budgets at once (the family document is deleted). A request's clock is not deleted when the request is answered and stays readable to both parents after unpair; account deletion removes every clock naming the departing parent, for both of them |
| Where | `events`, `custody_models`, `expenses`, `budgets` (earlier builds only), `parenting_plans`, `change_requests`, `request_deadlines`, `family_settings`; Storage `event_images/{familyId}/…`, `receipts/{familyId}/…` (photos: the two parents only — not calendar friends or professionals; `solo_{uid}/…` for the uploader alone before pairing) |

### P2a. Stickers between the parents (October 2026)

| | |
| --- | --- |
| Purpose | Recognition between co-parents: a parent sends the other one of seven fixed phrases. Since 24 October 2026 the app gives none of its own (earlier test builds gave one for answering a request before its deadline); those already given are kept |
| Data subjects | Parents |
| Data | Receiver and sender uid (`app` for the app's own), the family id, the phrase's kind (no free text), the server's time of sending, and when the receiver first saw it |
| Legal basis | Art. 6(1)(b) — part of the service the parents use; nothing is inferred from it and nothing is counted against either parent |
| Recipients | The receiver and the sender only — never a guest, family friend or professional; never in an export. Since 25 October 2026 a sent sticker also posts a card in the pair's own thread, which pushes nobody. A parent's sticker pushes `sticker_received` (the sender's name only) to the receiver; the app's own push nobody |
| Retention | Until the family ends (unpair deletes the family's stickers) or either parent deletes their account (every sticker naming them, for both) |
| Where | `stickers/{id}`; `users/{uid}.parentRole` (P1) |

### P2b. Payments and child support between the parents (25 October 2026)

| | |
| --- | --- |
| Purpose | Recording that a month's settle-up or child support was paid, and that it arrived; agreeing a monthly child support amount |
| Data subjects | Parents |
| Data | Payments: family id, kind (settle-up or child support), month, currency, amount, payer and payee uids, the server's times of "paid" and "arrived". Child support: the agreed amount, currency, day of the month, payer and first month, and at most one proposal with its proposer and time. Each step also posts a chat note. On the payer's phone only: whether a reminder is on and how many days before the day (sealed preferences), and the month last reminded |
| Legal basis | Art. 6(1)(b) — part of the service the parents use; the controller moves no money and contacts no bank |
| Recipients | The two parents of the family only |
| Retention | Payments: until either parent deletes their account (kept after unpair as the family's history). Child support agreement: until unpair or either account's deletion. The reminder setting: until sign-out on that phone |
| Where | `payments/{id}`, `support_agreements/{familyId}`; the reminder in the phone's `EncryptedPreferences` |

### P2c. The family subscription (December 2026)

| | |
| --- | --- |
| Purpose | Giving a linked family its 30-day free period, then the access a subscription pays for; verifying Google Play purchases and following their renewals and cancellations |
| Data subjects | Parents |
| Data | `family_billing/{familyId}`: the two members' uids and their SHA-256 fingerprints, the trial's start and end, whether the family is comped, the paying subscription (plan, state, end of period, renewal, purchaser's uid) and how many other subscriptions were found. `billing_purchases/{token hash}`: the Play purchase token, order id, product and base plan, state, dates (when the purchase started, when the buyer ticked that it should start at once, when they withdrew within 14 days), acknowledgement and the purchaser's uid. Google Play receives a SHA-256 fingerprint of the purchaser's uid as the obfuscated account id |
| Legal basis | Art. 6(1)(b) — performing the subscription contract |
| Recipients | The family's two parents read `family_billing`; nobody but the server reads `billing_purchases`. Google Play is an independent controller for the sale and payment |
| Retention | `family_billing`: while both accounts exist, deleted with either. `billing_purchases`: until the purchaser deletes their account |
| Where | `functions/billing.js`, `functions/play-api.js`, `verifyPlaySubscription`, `onPlayBillingNotification` (Pub/Sub topic `play-billing`), `sweepFamilyBilling`; both collections closed to client writes |

### P2d. Free access for testers (December 2026)

| | |
| --- | --- |
| Purpose | Giving the families of people who tested CoPlanly before release free access |
| Data subjects | Testers |
| Data | `billing_comps/{email}`: a lowercased email address and when it was added. Matched only to an address the sign-in provider verified |
| Legal basis | Art. 6(1)(f) — the controller's interest in thanking its testers; the tester is told when the access is given |
| Recipients | Nobody; closed to every client, never in the app or the public repository (seeded by `tools/billing/seed-comps.js` from a file outside it) |
| Retention | Until the controller ends the access or the tester asks for removal |
| Where | `billing_comps`, `setBillingComp`, `onBillingCompWritten` |

### P3. Event revision history

| | |
| --- | --- |
| Purpose | An honest history of the shared calendar, for the parents' own record and export |
| Data | Each saved version of a shared event, editor uid, device time, server time |
| Legal basis | Art. 6(1)(b) — part of the service the parents use; immutable by design |
| Recipients | Both parents (not friends or professionals) |
| Retention | Life of the account of the parent who saved it; the departing parent's revisions are deleted at once on account deletion (LEGAL-REVIEW L-17: owner decision on aligning with P5) |
| Where | `event_versions` |

### P4. Children's records, including health data

| | |
| --- | --- |
| Purpose | Both parents holding the same information about their child, including what is needed in an emergency |
| Data subjects | Children; third parties (doctors, teachers, emergency contacts) |
| Data | Name, date of birth, an optional photo of the child (`child_info.photo`, schema 47, November 2026 — not health data: outside the consent below, and kept when it is withdrawn), school, activities, contacts; **medical profile**: allergies, medications, conditions, blood group, vaccinations, notes, medical document photos |
| Legal basis | Art. 6(1)(b) for the record; **Art. 9(2)(a) explicit consent** of the parent, as the child's legal representative, for the medical profile — recorded with version and time (P1) |
| Recipients | The other parent of the family the record belongs to — never a parent of another family when a parent co-parents in two (enforced in the app and by `firestore.rules` since October 2026; DPIA R20); a guest the parent admits to that one child's record, until the grant expires (a pet's record admits no guest). A record not assigned to a family is shared with no co-parent while its parent has two |
| Retention | Life of the record; tombstone 90 days after deletion, the child's photo and the medical photos swept with it; a replaced or removed photo deleted on save; on consent withdrawal the medical profile of records this parent created is cleared (the child's photo stays) |
| Where | `child_info`, `pets`; Storage `medical_photos/{familyId}/…`, `child_photos/{familyId}/…`, `pet_photos/{familyId}/…` (`solo_{uid}/…` before pairing) |
| Note | Photos (the child's photo included): readable by the family's two parents only, never by a guest; no download URL is minted; digest-checked; swept with the record's tombstone after 90 days (LEGAL-REVIEW L-4, fixed September 2026). Photos stored before L-4 are deleted by the operator-run `purgeLegacyPhotoPaths` |

### P5. Chat and files

| | |
| --- | --- |
| Purpose | Communication between the co-parents, kept as a reliable record |
| Data | Messages, read and delivery times, attachments (PDF, images) with SHA-256 |
| Legal basis | Art. 6(1)(b). After one parent deletes their account: **Art. 6(1)(f)** — the remaining parent's interest in their own correspondence, for **30 days**, with notice |
| Recipients | The two participants only (never friends or professionals) |
| Retention | Life of both accounts; when one is deleted, 30 days (`retainedUntilMillis`), then swept; when both are gone, at once |
| Where | `conversations`, `messages`; Storage `chat_attachments/` |

### P6. Family document vault

| | |
| --- | --- |
| Purpose | Documents both parents need (court orders, school letters) |
| Data | Files, their name, category, size, type, SHA-256 |
| Legal basis | Art. 6(1)(b) |
| Recipients | Both parents of the family |
| Retention | Life of the document; a deleted document's file is swept after 90 days; deleted with the uploader's account. Since 25 October 2026 an unpair no longer removes the co-parent from a document's audience: both parents keep reading the ended family's documents, read-only |
| Where | `family_documents`; Storage `family_documents/{familyId}/…` |

### P7. Exports and verification receipts

| | |
| --- | --- |
| Purpose | Let a court, lawyer or mediator verify that an exported record is unaltered |
| Data | Record ID, SHA-256 of the file, size, format, period, registration time; the generating uid and family id while the account exists |
| Legal basis | Art. 6(1)(b) while the account exists; **Art. 6(1)(f)** afterwards (scrubbed of uid and family), balanced in LEGAL-REVIEW L-6 |
| Recipients | Anyone holding the file or the record ID — they learn only the receipt, never who made it |
| Retention | **10 years** from registration; unregistered reservations **7 days** |
| Where | `export_receipts` (closed to every client) |
| Note | The export file itself is made on the phone and is never sent to the company |

### P8. Invited people: guests, calendar friends ("family friends" in the app), professionals

| | |
| --- | --- |
| Purpose | Time-limited access a parent grants |
| Data subjects | Guests, friends, professionals (each with their own account) |
| Data | Their profile (name, email, Google photo), the grant, its expiry, consents (professionals); a calendar friend's grant also carries the two parents' first names (never an e-mail address), copied by `acceptCalendarFriendInvitation` so the friend's own list and calendar can name the family and who added each event (October 2026) |
| Legal basis | Art. 6(1)(b) (the invited person's own account and the parent's instruction) |
| Retention | Until the grant expires or is revoked, then swept daily; a calendar friend's and a professional's grant also end when the family's two parents unpair; invitations never accepted are swept 30 days after expiry (90 days after creation if they have none); accepted co-parent invitations kept for the life of the account — they prevent records being assigned to the wrong household (Art. 5(1)(d)). When the person who *accepted* an invitation deletes their account, the invitation stays with its sender but its `toEmail` is blanked; when the person who *sent* an accepted co-parent invitation deletes theirs, it stays with the co-parent who accepted it, with `fromUserName`, `fromUserEmail` and `toEmail` blanked (audit F8, owner decision, October 2026), while every other invitation they sent is deleted; and a departing guest is removed from the child record's `guests` map as well as its audience |
| Where | `invitations`, `calendar_friends` (one grant per family, `{familyId}__{friendUid}`), `friend_profiles` (read by the parents of each family that admitted the friend), `professional_grants` |

### P9. Calendar-feed links

| | |
| --- | --- |
| Purpose | Show the family calendar in another calendar app |
| Data | SHA-256 of the token (never the token), family id, creator, created and last-fetched times |
| Legal basis | Art. 6(1)(b) |
| Recipients | Whoever holds the link — never private or deleted events, chat, expenses or child records |
| Retention | Until revoked; idle 90 days → swept; ends at unpair or account deletion |
| Where | `calendar_feeds` (closed to every client) |

### P10. Notifications

| | |
| --- | --- |
| Purpose | Tell a parent something changed |
| Data | Push type, addressee uid, family id, record id, the sender's name and the record's title; for a new shared expense also its amount, currency and the reader's share (21 October 2026); for a day swap offer also the first names of the children it moves, one a line, at most 200 characters, so the receiving phone says who would be with whom on which days (`childNames`, 25 November 2026); for a chat message, the **first 120 characters of its text** (`notifyOfChatMessage`, `CHAT_MESSAGE_PREVIEW_LENGTH`), which Firebase Cloud Messaging carries to the reader's phone; for a chat card, also the card's own facts (its kind, the record's id and title, a date, an amount and currency, each at most 120 characters — the same facts the card's text already held), so the receiving phone words it in its reader's language (9 November 2026); for a request's deadline passing or its "no answer" end (MON-25, November 2026), pushed by the server to the proposer alone, the answering parent's first name; for a request reminder (`request_reminder`, iPhone phase 4 part C), pushed by the server to the answering parent alone, the proposer's first name, the request's kind and its deadline; for a calendar share asked for or answered (`calendar_share_requested`, `calendar_share_answered`, December 2026, P16), the sender's name and the answer (`shareMode`: busy, titles or declined), never an event's name. Every other sentence is written on the receiving phone. To an iPhone every push also carries a fixed, neutral alert of the server's own (`CoPlanly` / "You have a new update in CoPlanly.", names nothing), which the phone's notification extension replaces with the worded text; the app shares the signed-in uid and the app's language with that extension through the App Group `group.app.coplanly`, and the Today widget's lines (worded text and colours only, no records), on the phone only, cleared at sign-out and deletion. Event and child support reminders on an iPhone are local notifications: nothing is sent for them |
| Legal basis | Art. 6(1)(b) |
| Recipients | Google (FCM); for an iPhone, Apple (APNs), as processors |
| Retention | Queue entries swept after **30 days**; the push token is deleted when notifications are switched off, at sign-out and with the account |
| Where | `notification_queue`; FCM; APNs for an iPhone |

### P11. Google Calendar integration (optional)

| | |
| --- | --- |
| Purpose | Copy the events of the parent's own primary Google Calendar into the app, read-only, at the parent's request. Nothing is written to Google (October 2026: the scope is `calendar.events.owned.readonly`, "See the events on Google calendars you own"). The same scope and server exchange on the iPhone since November 2026 (MON-24 phase 4, part A), which imports on the button and when the app opens, not in the background |
| Data | On the device: OAuth tokens (encrypted) and the imported events of the next twelve months — title, description, start, end — stored as **private** events, which no sync path uploads until the parent switches one to shared (then P2); since December 2026 also whether the parent marked an event free or declined it in Google (`events.availability`, schema 48, on the device only), so such an event is never counted as busy (P16). With the release build's Google flag off, imported events are left out of P16 entirely. On the server: SHA-256 fingerprints of the five most recent refresh tokens, to refuse a token that is not this account's |
| Legal basis | Art. 6(1)(b), at the parent's request |
| Recipients | Google Calendar API (read). The authorisation code and refresh token pass through the `exchangeGoogleAuthCode`/`refreshGoogleAccessToken` functions; no calendar content reaches our servers. Google's API Services User Data Policy (Limited Use) applies |
| Retention | Tokens and fingerprints: until disconnected (device tokens) or the account is deleted (fingerprints). Imported events: until the parent deletes them, as any event |
| Where | Device `EncryptedPreferences` (the Keychain-sealed store on the iPhone) and Room `events`; `google_oauth/{uid}`. Disconnect and sign-out clear the device tokens, then revoke the grant at Google, best effort |

### P11a. School import from Bakaláři (optional)

| | |
| --- | --- |
| Purpose | Put the school's events and the child's school hours into the family calendar, at the parent's request |
| Data subjects | The child; the parent (their Bakaláři username) |
| Data | On the device only: Bakaláři refresh/access token, school base URL, username, child's display name and class id. Imported into events: per school day the first-lesson start and last-lesson end, days without lessons, event titles/descriptions/times for the child's class or the whole school. **Not** collected: the password (used once, never stored), grades, homework, absences, messages, individual lessons |
| Legal basis | Art. 6(1)(b) — the parent asked for the import |
| Recipients | The co-parent (as ordinary events of the chosen family). The school's Bakaláři server is contacted by the parent's phone directly; the school is the controller of its own Bakaláři data. `sluzby.bakalari.cz` receives only a town name |
| Retention | Tokens and connection details: until disconnect, sign-out or account deletion (device only). Imported events: as any event (P2) |
| Where | Device `EncryptedPreferences`; imported events in `events` |
| Note | The integration uses the community-documented Bakaláři API v3 (`client_id=ANDR`, as other third-party apps do); Bakaláři has published no terms for third-party clients. Reassess if it does |

### P11b. School import from EduPage (optional)

| | |
| --- | --- |
| Purpose | Put the child's school hours, the school's events, tests and homework into the family calendar, at the parent's request |
| Data subjects | The child; the parent (their EduPage username) |
| Data | On the device only: **the parent's EduPage password**, the EduPage session cookie, the school's EduPage host, username, the child's EduPage id, name and class. Imported into events: per school day the first-lesson start and last-lesson end (only while the connection's "Lesson times" is on), titles and dates of events, tests and homework meant for the child, their class or the whole school, and days without lessons; **into an event's description, the part of a message or noticeboard post to the child's class or all the school's parents that names that event exactly and was sent before it, and a fee notice naming it** (a message to the parent alone is never used). **Not** collected: grades, absences, individual lessons; every other message is discarded on the phone, never kept or imported. A quoted message may name other pupils or staff, as the school wrote it to the class's parents |
| Legal basis | Art. 6(1)(b) — the parent asked for the import |
| Recipients | The co-parent (as ordinary events of the chosen family). EduPage's servers (`*.edupage.org`) are contacted by the parent's phone directly and receive the password, which is sent nowhere else; the school is the controller of its own EduPage data |
| Retention | Password, cookie and connection details: until disconnect, sign-out or account deletion (device only). Imported events: as any event (P2) |
| Where | Device `EncryptedPreferences` (sealed under the Keystore key); imported events in `events` |
| Note | Unlike Bakaláři (P11a), EduPage issues no refresh token, so the password is kept (owner decision, November 2026). The integration follows the protocol EduPage's web app uses; EduPage has published no terms for third-party clients. Reassess if it does |

### P12. Usage statistics and crash reports (optional)

| | |
| --- | --- |
| Purpose | Find slow screens and real crashes |
| Data | Screens opened, actions succeeding or failing, device model, OS, pseudonymous installation ID; no content, no user ID |
| Legal basis | **Art. 6(1)(a) consent**; § 89(3) Act No. 127/2005 Coll. for device access |
| Recipients | Google (Analytics, Crashlytics) |
| Retention | Analytics: 2 months (console setting — LEGAL-REVIEW §4); Crashlytics: 90 days |
| Transfers | Global, under the DPF and SCCs |

### P13. Server logs

| | |
| --- | --- |
| Purpose | Operating and securing the functions |
| Data | Uids, function names, errors — never names, emails, message text or tokens |
| Legal basis | Art. 6(1)(f) — security of the service (Recital 49) |
| Retention | 30 days (Cloud Logging `_Default`) |

### P13a. The limit on wrong invitation codes

| | |
| --- | --- |
| Purpose | Stopping anybody from trying invitation codes until one opens a family's data |
| Data | `redeem_attempts/{uid}`: when the current hour-long window began and how many unknown codes the account entered in it |
| Legal basis | Art. 6(1)(f) — security of the service (Recital 49) |
| Retention | Replaced when the next window opens; deleted with the account |
| Where | `functions/redeem-guard.js`, run by the four redeem callables and the pairing preview; closed to every client |

### P15. AI writing help (optional, MON-12)

| | |
| --- | --- |
| Purpose | Draft a neutral reply in the chat, or a short summary of a month, at the requesting parent's request; the parent reads, edits and sends (or discards) the draft |
| Data subjects | The requesting parent; the co-parent (their messages, in a reply suggestion); children and third parties only as far as the messages mention them |
| Data | **Reply:** the last **20** messages of the thread (text, sender as "me"/"co-parent", time), attachment **file names** (never their bytes, paths or digests), the two parents' display names, the requester's optional note (≤ 500 characters) and language. **Summary:** figures the phone computed — days with each parent (by name), handovers, swaps proposed/accepted, event count, expenses and balances per currency, optional holiday fairness — validated to that exact list; **no message text**. **Kept by us:** `ai_usage/{uid}` — a UTC date and a request count; the consent record on `users/{uid}` (P1) |
| Legal basis | **Art. 6(1)(a)** consent of the requesting parent (recorded with its version and time, withdrawable in Settings), for their own data and request. The co-parent's messages: **Art. 6(1)(f)** — the requester's interest in answering correspondence addressed to them, with minimisation to 20 messages, no storage, transparency in the policy and a right to object. **Art. 9:** messages may mention a child's health; whether 9(2)(a) consent of the requester suffices for incidental health data in the co-parent's words is **for counsel** (DPIA R19) |
| Recipients | Google Cloud Vertex AI (processor), running Claude by Anthropic in the configured EU region. Nothing is sent to the co-parent: the draft goes back to the requester only |
| Retention | Prompt and output: **not stored by the company** — held in the function's memory for one call; never logged (logs: uid, task, outcome, token counts, latency, HTTP status). `ai_usage/{uid}`: overwritten daily, deleted with the account. **Google's side — to verify and configure before enabling:** Vertex AI's prompt caching and abuse-monitoring logging for partner models, and whether the project qualifies for zero data retention; record the answer here and in the policy's `{{AI_PROVIDER_RETENTION}}` |
| Where | `functions/ai-assist.js` (`aiAssist` callable, `europe-west3`); Vertex AI `rawPredict` in `AI_VERTEX_REGION` (EU only — the code refuses any other region); `ai_usage` (closed to every client) |
| Note | Off until `AI_ENABLED=true` with a model and an EU region is configured, and behind a client feature flag until billing (MON-11). A per-account daily limit (`AI_DAILY_LIMIT`, default 10) bounds cost and misuse. Receipt OCR stays on-device and never reaches this processing |

### P15a. The CoPlanly assistant (optional, December 2026)

| | |
| --- | --- |
| Purpose | Answer a parent's question about their family's calendar and prepare a day swap or an event for the parent to check and send themselves (`functions/ai-agent.js`) |
| Data subjects | The requesting parent; the co-parent (their shared events, requests, and busy times only under their own P16 consent); the children (first names, custody days) |
| Data | The parent's question and the conversation so far (≤ 16 turns of ≤ 2,000 characters, held on the phone only); looked up by the server for the family on screen alone: the custody schedule with agreed swaps and seasonal layers, the family's shared events (title, time, type, note ≤ 200 characters, author by first name, agreement status, repeat rule), open day swaps, change requests and a schedule proposal, the children's first names, the parents' first names; the co-parent's busy intervals only while their `calendar_shares` grant names this parent, with titles only in titles mode. **Never** the chat, child health data, documents, expenses, private events (never in Firestore) or another family's records |
| Legal basis | **Art. 6(1)(a)** consent of the requesting parent (the AI consent, version 2, which names the assistant). The co-parent's shared events and requests: **Art. 6(1)(f)** — records the co-parent already shares with this parent for the purpose of co-parenting, read only in answer to that parent's question, not stored, with a right to object; their busy time and titles under their own consent (P16). **Art. 9:** an event title or note may reveal special-category data; minimised as for P15 (bounded text, no health records read) — for counsel to confirm with P15 |
| Recipients | Google Cloud Vertex AI (processor), running Claude by Anthropic in the configured EU region. Nothing reaches the co-parent: a prepared swap or event opens in the app for the requester to send |
| Retention | Question, tool results and answer: **not stored by the company**, held in the function's memory for one call and on the phone while the screen is open; never logged (logs: uid, outcome, rounds, action count, token counts, latency). `ai_usage/{uid}` as P15 (one count per question) |
| Where | `functions/ai-agent.js` (`aiAgent` callable, `europe-west3`); Vertex AI as P15; the app's `presentation/assistant/` |
| Note | Off with P15 (`AI_ENABLED`, the client's `AI_ASSIST_ENABLED`). Read-only by design: every tool reads, and a new tool is a new assessment (DPIA R17) |

### P16. A parent's calendar shown to the co-parent (optional, December 2026)

| | |
| --- | --- |
| Purpose | Let one parent see when the other is busy, at the viewer's request and only with the owner's consent, so an event both must attend can be planned without asking (design `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`) |
| Data subjects | The owner (the parent whose calendar it is); people named in the owner's event names, in titles mode |
| Data | **The share** (`calendar_shares/{familyId}__{ownerUid}`): family id, owner and viewer uids, the family's two uids, status (requested, granted, declined, closed), mode (busy or titles) while granted, the titles-consent version a titles grant was given under, request and decision times (server clock). **The layer** (`availability/{familyId}__{ownerUid}`): for `[start of today, +60 days)` in the owner's zone, a flat list of busy intervals as epoch millis (at most 1,000 intervals, merged where they overlap in busy mode) and, in titles mode only, one title per interval cut to 100 characters (`""` for an untitled one), the window, the write time. Counted: the owner's own private CoPlanly events (titled in titles mode); the owner's shared events in another family she created, and that family's important events — always untitled, and whether that family is live or has ended (its events stay in Room after an unpair). Left out: the viewer's family's shared events, school-hours imports, waiting, declined and deleted events, a Google import marked free or declined, and **every Google import while the release flag `CALENDAR_SHARING_GOOGLE` is off**. Never descriptions, places, attendees, photos or reminders. **The consent** for titles: `users/{uid}.calendarTitlesConsent` (P1). On the owner's phone, a SHA-256 fingerprint of the last layer per share (`availability_hash_<shareId>`, sealed preferences); on the viewer's phone, two switches per family (layer shown, avatar in the header) |
| Legal basis | **Art. 6(1)(a)** consent of the owner, given by her answer and withdrawable in Settings (narrow to busy times, or close). Titles: **Art. 9(2)(a)** explicit consent, because an event's name may reveal health or other special-category data — a screen at the point of choice, recorded with its version and time; asked again before the next "Everything" once the wording's version moves. Withdrawal does not affect prior processing (Art. 7(3)) |
| Recipients | The viewer, the family's other parent, alone: the rules let only the viewer read the layer, only while the share is granted and the family live, and refuse a layer carrying titles the moment the share says busy times. Not the owner herself, not a guest, family friend, professional, calendar feed or export (none reads `availability`), and never the `events` collection, the revisions or any other family. Pushes (P10) |
| Retention | **Layer:** rewritten in place on each change and at least daily while the owner's phone syncs; deleted in the same transaction when the owner narrows to busy times (rewritten busy-only at the next publish) or closes access, and when the viewer stops viewing; deleted by `unpairCoParent` for the ended family and by account deletion (both directions, by `familyParents`). If the owner's phone stops syncing, the last layer stays until one of those. **Share:** until the viewer withdraws a request or stops viewing, the family is unpaired or either account is deleted; a declined or closed share is kept with its uids, status, request time and decision time but without mode, intervals or titles, so the viewer can ask again only seven days after the decision time (Art. 5(1)(c): the minimum that enforces the hold) |
| Where | Firestore `calendar_shares`, `availability` (`firestore.rules`, tested in `firestore-tests/rules/calendar-shares.test.js`); written by the owner's phone (`AvailabilityPublisher`, `CalendarShareStore`), read by the viewer's phone as a live listener with no Room copy (`AvailabilitySource`) — only the Firebase SDK's offline cache, as for every read |
| Note | Off in release builds behind two flags (`CALENDAR_SHARING`, `CALENDAR_SHARING_GOOGLE`; on the iPhone `CoplanlyCalendarSharing`, `CoplanlyCalendarSharingGoogle`). Turning the Google flag on in release changes this record, the policy's Google paragraph and `web/index.html` in the same pull request, after the owner and counsel settle Google's Limited Use wording (DPIA R26) |

### P14. Privacy requests and breaches

| | |
| --- | --- |
| Purpose | Answer rights requests; keep the breach register (Art. 33(5)) |
| Data | Requester's email and request; breach facts |
| Legal basis | Art. 6(1)(c) legal obligation |
| Retention | Requests: 3 years after closure (limitation period, § 629(1) Civil Code); breach register: 5 years |

## Transfers to third countries (Art. 30(1)(e))

Functions run in the EU (`europe-west3`). AI writing help (P15) runs on Vertex AI in an EU region
the code enforces (`europe-…`). Firestore and Storage: the European Union — must be an
EU location (LEGAL-REVIEW L-3). FCM, Firebase Authentication, Analytics and Crashlytics are global
Google services: Google LLC is certified under the EU–US Data Privacy Framework, and the SCCs in
Google's data processing terms apply as a fallback. A push to an iPhone is delivered by Apple's APNs,
also global; its transfer basis (Apple Inc.'s Data Privacy Framework certification) is **to confirm**
before an iPhone build reaches users.

## Security measures (Art. 32; Art. 30(1)(g))

- **Access control on the server**: `firestore.rules` and `storage.rules`, tested offline on every
  change (`firestore-tests/`); every shared record gated on its family and live pairing; closed
  collections for receipts, feeds, OAuth fingerprints, Apple's refresh tokens, the AI-assist quota and the count of wrong
  invitation codes, which stops a sweep of codes at ten an hour per account.
- **Encryption**: TLS in transit; Google's encryption at rest; on the device, SQLCipher with a
  Keystore-wrapped key, sealed preferences, backup and device transfer disabled.
- **Minimisation by design**: private events are never uploaded as events and the journal never leaves the device (a private event's time, and with the owner's explicit consent its name, reach the co-parent only through P16, at the owner's choice); on-device OCR
  (ML Kit on Android, Apple Vision on the iPhone); pushes carry a type and names rather than sentences (a chat push alone carries the start of the
  message); telemetry off until consent; AI writing help off until consent, capped at
  20 messages or a fixed list of numbers, and never stored or logged.
- **Integrity**: immutable messages and revisions; server timestamps; SHA-256 on every shared file
  and export.
- **Deletion**: scheduled sweeps for every period in this record; server-side account teardown.
- **Organisational**: breach procedure (`BREACH-PROCEDURE.md`); this record; the DPIA; admin access
  to the Firebase project limited to named people with two-step verification on their Google
  accounts.
