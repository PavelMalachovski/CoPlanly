# The family subscription — design (MON-11)

Status: **designed, not built.** Written on 3 December 2026 from the owner's answers of the same
day. It replaces the price in MON-1 (`docs/ROADMAP.md`), the "what is paid" lines of the 17 October
notes (`2026-10-17-agreements-and-billing-notes.md` §5) and builds on the cancelling design in
`docs/DESIGN-stickers-and-subscription.md` §2, which still holds where this document does not say
otherwise.

## 1. Intent

CoPlanly starts to earn. A family uses everything free for 14 days from the moment the second
parent joins. After that, a family keeps reading, talking and answering for free. What organises the
family needs a subscription: creating or changing events, the schedule, expenses, exports and the
rest. One subscription covers the family, and either parent may pay for it.

Why this shape, in the owner's earlier words and the market's:

- The product does nothing until both parents use it, so nothing may stand in the way of the second
  parent joining. While a parent is alone, nothing is counted and nothing is locked.
- In a separated pair one person pays. Charging both loses both, which is why the unit is the
  family.
- **No parent can cut the other off** (17 October). Reading, the chat and answering the other
  parent's requests stay free for ever. AppClose's read-only mode for a non-payer is its most-cited
  complaint, and lawyers warn about a paywall that can stall a court-ordered channel.
- The testers who helped build it never pay.

## 2. Decisions (owner, 3 December 2026)

| Question | Decision |
| --- | --- |
| Price | **149 CZK a month or 1,490 CZK a year** (the year costs ten months), one subscription per family |
| Who pays | Either parent; both get the paid features. A parent in two families pays for each family separately (MON-1) |
| Trial | **14 days from the moment the second parent joins** (the family is created). Not restarted by unpairing and pairing again |
| A parent alone | **Free, with nothing counted**, until a co-parent joins |
| After the trial, without a subscription | **Reading and communicating are free**: both parents see everything, use the whole chat, and answer whatever the other parent sent. Creating and changing need the subscription (§5) |
| A child's card | **Always free to edit**: allergies, medication, doctors and emergency contacts are never behind a paywall |
| Testers | **Free for ever, with their whole family**: the 14 addresses of the Play internal-testing list. The list lives on the server, never in this public repository, and only a **verified** e-mail address counts |
| How purchases are checked | **Our own server**: Google Play Billing on the phone, verification and store notifications in Cloud Functions (`europe-west3`). No RevenueCat (§4) |
| Platforms | **Android now.** The iPhone app shows the family's state and gates the same actions, but buys nothing until App Store purchases are built, before the iPhone app is submitted (§13) |

## 3. Goals, non-goals, anti-goals

**Goals**

- A family can start, see and manage a subscription from the phone, and both parents see who pays
  and until when.
- The trial counts from pairing, survives the app being reinstalled and the pair being re-made, and
  cannot be restarted by re-pairing the same two people.
- The server is the only writer of what a family is entitled to. A phone cannot grant itself
  anything by writing Firestore.
- Testers are recognised without their addresses ever entering the repository.
- Everything the owner must do in a console is listed (§12).

**Non-goals (now)**

- App Store purchases (§13), web billing under the EU DMA, a lifetime plan, promo codes, splitting
  one subscription between the two parents' cards (17 October idea).
- Moving money between parents (MON-11's second half stays unbuilt, as ROADMAP says).
- Forcing older app versions to update. An older build gates nothing; it ages out.

**Anti-goals: it fails even if it technically works when**

- a parent cannot read the calendar, write in the chat or answer a request because nobody paid;
- data disappears or becomes unreadable when a subscription lapses (an export already made, the
  history, the revisions all stay);
- both parents are charged for one family, or one parent's payment silently unlocks a different
  family;
- the comp list, a purchase token or a tester's address appears in the repository, in a log or in a
  document the co-parent can read;
- the phone decides it is entitled on the strength of anything but the server's document;
- cancelling is harder than subscribing (Play's policy and Czech consumer law both require it to be
  easy).

## 4. Approaches considered

1. **Our own server — chosen.** Play Billing Library in the app (behind a platform capability, so
   the screens stay in `:shared-ui`); a callable verifies each purchase with the Google Play
   Developer API, acknowledges it and records it; Real-time developer notifications (Pub/Sub) wake a
   function that re-reads the purchase; the result is written to one server-only document per family
   that both phones read. Trade-offs: more code for the store's edge cases (grace period, account
   hold, upgrade from monthly to yearly, refunds), and the App Store half is a separate piece later.
   In return there is no third party and no fee beyond Google's, purchase data stays with Google and
   our Firebase project in the EU, and it reuses the patterns the backend already has (server-only
   documents, sweeps, operator callables, shared fixtures between Kotlin and the functions).
2. **RevenueCat — rejected by the owner.** It would verify both stores and send webhooks, and it has
   ready-made revenue charts, but the trial from pairing, the comp list and the per-family unit would
   still be ours. It adds a US processor of purchase data and identifiers (policy, DPA, the "data in
   the EU" story) and about 1% of revenue above its threshold.
3. **Checking the purchase on the phone only — dropped.** The other parent's phone (possibly an
   iPhone) never sees a purchase made on this one, so a per-family entitlement needs a server
   anyway, and a modified APK would skip the check.

## 5. The line: what is free and what is paid

"Paid" below means: free during the trial and for ever while a parent has no co-parent; after the
trial, only for a family that is subscribed or comped. Everything not paid is free in every state.

| Always free | Paid after the trial |
| --- | --- |
| **Reading**: the calendar in every view, the custody colours, events, revisions, expenses and the balance, settle-up and child-support status, documents (open and download), the parenting plan, school events already imported, an export file already made | |
| **The whole chat**: messages, photos and files, replies, search, stickers | |
| **Answering the other parent**: accept or decline a day swap (also day by day), a change request, an event waiting for an answer, a custody proposal, an expense split, a child-support proposal, a professional's access; "I paid" and "Money arrived" for a settle-up month or a support month; questioning an expense; ticking the co-parent's plan answer as agreed; **withdrawing one's own waiting request** | Sending any of those: offering a day swap, a change request, a custody or seasonal-layer or per-child schedule proposal, an expense split proposal, a child-support proposal, asking to settle a month |
| **Safety and privacy**: editing a child's card (medical profile, allergies, medication, school, contacts) and a pet's card; revoking a family friend's, a guest's or a professional's access; deleting one's own uploaded document or photo | Inviting a family friend, a professional or a child's guest |
| **The account**: sign-in, profile, colours, language, notifications, the widget, reminders already set, pairing and invitations to a co-parent, unpairing, deleting the account | |
| | **Events**: create, edit, delete, drag or resize, change a reminder |
| | **The schedule**: change the pattern, contact windows, seasonal layers, a child's own schedule |
| | **Money**: add, edit or delete an expense, scan a receipt |
| | **Records and integrations**: the court export (PDF/CSV with verification), the calendar link (ICS), Google Calendar import (the button and the automatic one), the school import (connect, update, the daily run), uploading to the document vault, writing in the private journal, writing one's own parenting-plan answers, the AI assist when it is switched on |

Rules behind the table, for the cases it does not list:

- **Answering is free, asking is paid.** Whatever the other parent sent can always be answered;
  starting something new that the other parent must answer is paid.
- **Shrinking access is always free.** Revoking, withdrawing and deleting one's own uploaded file
  are safety and privacy actions.
- **A form that is already open can always be saved.** The gate sits where an action starts (the
  "+", the menu entry, the long press), never on Save, so a trial that ends while a parent types loses
  nothing.
- **Pets follow children** (the builder's call, recorded here): their card is in the same section and
  carries vet details, and splitting the two would read as arbitrary.

## 6. The entitlement model

### 6.1 States

One pure function decides, `evaluate(billing, isPaired, now)`, in `:shared` (`domain/billing/`) and
ported to `functions/billing.js`, both driven by one JSON fixture
(`functions/test/fixtures/entitlement-cases.json`), the way the request clocks share theirs. The first
state that applies wins:

| State | When | Paid actions | What the screens say |
| --- | --- | --- | --- |
| `Solo` | the family on screen has no co-parent | open | nothing about money |
| `Unknown` | paired, and the family's billing document is missing, loading or unreadable | open | nothing (fail open: a missing document is our failure, and the daily sweep creates it) |
| `Comped` | the server marked the family comped | open | "Free for CoPlanly testers" in Settings |
| `Subscribed` | a subscription is entitled (§7.4) and its `expiresAt` is ahead | open | "Paid by {name} · renews on {date}" or "ends on {date}" |
| `Trial` | `now < trialEndsAt` | open | "Free until {date}" in Settings; a Home banner in the last three days |
| `Locked` | otherwise | closed: the action opens the paywall | Settings offers the plans |

`now` is the phone's clock. A parent who sets the date back extends the trial on their own phone;
that is accepted, because the server-side gates (§8.4) read the server's clock, and so do the export
and the calendar link, which are the paid features worth the trouble.

### 6.2 Server documents

All three are written only by Cloud Functions, as admin. None is in Room: the state is the server's,
as for the request clocks, and the Firestore SDK's cache serves it offline.

**`family_billing/{familyId}`** — what both parents read.

```
members:            [uidA, uidB]            # sorted; the read rule keys on it (the family doc is
                                             # deleted at unpair, this one is not)
familyHash:         sha256hex(familyId)     # binds a store purchase back to the family (§7.3)
trialStartedAt:     Timestamp
trialEndsAt:        Timestamp               # trialStartedAt + 14 × 24 h
comped:             bool                    # never which address made it so
subscription:       null | {
  store:            'play'
  plan:             'monthly' | 'yearly'
  state:            'active' | 'grace' | 'canceled' | 'on_hold' | 'paused' | 'pending' | 'expired'
  expiresAt:        Timestamp
  autoRenewing:     bool
  purchaserUid:     string
}
otherActiveSubscriptions: number            # > 0 when both parents bought (§7.5)
updatedAt:          Timestamp (server)
```

Rule: `allow get: if isAuthenticated() && request.auth.uid in resource.data.members;` and nothing
else — no `list`, no client write. The `subscription` summary is the best entitled purchase of the
family's purchases (§7.4).

**`billing_purchases/{sha256hex(purchaseToken)}`** — one per store purchase. Closed to every client.

```
store, purchaseToken, packageName, productId, basePlanId
familyId, purchaserUid
accountHash, profileHash                     # the obfuscated ids the store returned
state, expiresAt, autoRenewing, acknowledged, latestOrderId
linkedPurchaseToken, supersededBy            # monthly → yearly replaces a token
createdAt, updatedAt
```

**`billing_comps/{lowercased e-mail}`** — the comp list. Closed to every client.
`{ addedAt, note }`. The owner adds and removes documents in the Firebase console or with an
operator callable (`setBillingComp`, the `BACKFILL_ADMIN_UIDS` allow-list). The 14 addresses are
seeded once from the owner's machine (`tools/billing/seed-comps.js` reads them from a local file
passed on the command line; the script is committed, the file never is).

### 6.3 The trial

- **Created with the family.** `onFamilyCreated` (which already runs when `acceptPairingInvitation`
  writes `families/{id}`) creates `family_billing/{familyId}` if none exists:
  `trialStartedAt = now`, `trialEndsAt = now + 14 days`, `members`, `familyHash`, `comped` (§6.4).
- **Never reset by re-pairing.** Unpair deletes `families/{id}` and keeps `family_billing/{id}`; the
  id is the same two uids, so pairing again finds the document and starts nothing. A new co-parent is a
  new family and a new trial, which is the product working as intended.
- **Every family gets at least 14 days from the billing launch.** Families that exist at launch get a
  document from an operator backfill (`backfillFamilyBilling`) with `trialStartedAt` set to the
  launch moment, not to their pairing date. Until `BILLING_ENABLED=true` in `functions/.env`, the
  trigger creates nothing, so no clock runs before the app can show it (§12).
- **The daily sweep** (`sweepFamilyBilling`, 04:00 UTC) creates a missing document for every live
  family, recomputes `comped`, and re-reads any purchase whose `expiresAt` has passed without a store
  notification (§7.3).
- **Account deletion** deletes every `family_billing` document naming the uid and every
  `billing_purchases` document with `purchaserUid` equal to it. The deletion screen says that a Google
  Play subscription is billed to the Google account and links to Play's page (DESIGN-stickers §2.3).

### 6.4 The comp list

- **A family is comped when either member's verified e-mail address is on the list.** The address
  comes from Firebase Auth (`admin.auth().getUser(uid)`: `email` and `emailVerified`), never from a
  client. Google sign-in addresses are verified; an e-mail/password account counts once its address
  is verified; a "Hide my e-mail" Apple relay address never matches.
- **Recomputed** when a family is created, when a `billing_comps` document is written (a trigger looks
  the address up with `getUserByEmail`, then follows that account's `partnerIds` to its families), and
  by the daily sweep.
- **Never exposed.** `family_billing.comped` is a boolean. No log line carries an address: a log names
  the family id and the outcome.
- Removing an address turns `comped` off at the next recomputation; the family then falls to whatever
  else applies (its trial is long over, so usually `Locked`).

### 6.5 Several families, unpair, re-binding

- A subscription is bought **for the family on screen**, and the paywall names it when the parent has
  more than one ("For you and Bob").
- Unpair does not cancel a Play subscription (Play bills the Google account). Both the unpair and the
  deletion screens say so and link to Play's subscription page.
- **Re-binding**: if the family a purchase is bound to is no longer live (no `families/{id}`), its
  purchaser may move it to a live family of theirs from Settings → Subscription. The verify callable
  accepts a new `familyId` for an already-bound token only in that case and only from the purchaser.
  This keeps a paying parent who re-partnered out of the refund queue.

## 7. Buying on Android

### 7.1 The product in Play Console

One auto-renewing subscription, `family`, with two base plans: `monthly` (P1M, 149 CZK) and `yearly`
(P1Y, 1,490 CZK), regional prices set by the owner for other currencies. **No Play free-trial offer**:
the trial is ours and has already happened by the time anyone buys. Grace period and account hold
on, at Play's defaults.

### 7.2 On the phone

- A new platform capability `StoreBilling` in `presentation/platform/` (one interface,
  `available`, the plans with Play's formatted prices, `purchase(plan, accountHash, profileHash)`,
  owned purchases, the manage-subscription link), provided like `CredentialSignIn` because Play's
  flow needs the Activity. The Android half lives in the app over the Play Billing Library (the
  newest major Google requires for updates in 2026; the builder confirms which); the iPhone half is a
  stand-in with `available = false`. `ShellBoundaryTest`, `PlatformServicesTest` and
  `AndroidPlatformTest` grow accordingly.
- `launchBillingFlow` carries `obfuscatedAccountId = sha256hex(uid)` and
  `obfuscatedProfileId = sha256hex(familyId)`: no uid or family id in Google's systems, and enough
  for the server to bind a purchase whose app died before it reported it.
- After a successful purchase the phone calls `verifyPlaySubscription({purchaseToken, familyId})` and
  then simply waits for `family_billing` to change. It never acknowledges a purchase itself.
- **Restore**: at start and from Settings → "Restore purchases", the phone reads its owned
  subscriptions from Play and verifies each one the server has not confirmed (the call is idempotent).

### 7.3 On the server

**`verifyPlaySubscription`** (callable):

1. The caller is signed in and a member of a **live** `families/{familyId}`.
2. Reads `purchases.subscriptionsv2.get` for `app.coplanly` with the functions' service account
   (`google-auth-library`, scope `androidpublisher`; no new npm dependency).
3. Refuses a product other than `family`, an `obfuscatedExternalAccountId` other than
   `sha256hex(caller)`, and an `obfuscatedExternalProfileId` other than `sha256hex(familyId)`
   (except for the re-binding of §6.5).
4. Refuses a token already bound to another live family.
5. Records `billing_purchases/{hash}`; marks a `linkedPurchaseToken`'s purchase superseded.
6. Acknowledges the purchase if Play says it is not acknowledged (Play refunds an unacknowledged
   purchase after three days).
7. Recomputes the family's summary (§7.4) in a transaction with the purchase write.

Errors carry a `reason` the phone words (`not-in-family`, `wrong-account`, `already-bound`,
`store-unavailable`), as the pairing callables do.

**`onPlayBillingNotification`** (Pub/Sub topic `play-billing`, the RTDN topic the owner connects in
Play Console): the message is only a wake-up. The function re-reads the purchase from the API and
updates it, whatever the notification type says, then recomputes the family. A token it has never
seen is bound through `familyHash` (the purchase's profile hash) and the members' account hashes; one
it cannot bind is stored unbound and bound later by the phone's verify. A `testNotification` is logged
and ignored.

### 7.4 Which purchase counts

A purchase entitles while its state is `ACTIVE`, `IN_GRACE_PERIOD` or `CANCELED` and its
`expiryTime` is ahead. `PENDING`, `ON_HOLD`, `PAUSED`, `EXPIRED` and a superseded token do not. The
family's `subscription` is the entitled purchase with the latest `expiresAt`, else the most recent
one for display ("Expired on…").

### 7.5 Both parents bought

The paywall is not offered while the family is `Subscribed`, so this takes a race or two phones
offline. The server records both and sets `otherActiveSubscriptions`. Settings tells the later
purchaser that the family already has a subscription and offers Play's manage page to cancel theirs.
No automatic refund.

## 8. Gating in the app

### 8.1 One source

`data/billing/FamilyBillingSource` (`:shared-data`) listens to `family_billing/{id}` for the family on
screen (`FamilyViewSource`), re-keyed on a switch like the other family-scoped sources (design item
13's rules: no listener per composable, `WhileSubscribed`, nothing at one family that needs nothing).
`presentation/billing/` (`:shared-ui`) exposes the `EntitlementState` for the screens. The feature flag
`AppBuildValues.billing` (`BuildConfig.BILLING`, `-PCOPLANLY_BILLING`, off in release until launch, on
in debug) forces `Solo`-like openness when off: no paywall, no Subscription row.

### 8.2 The gate

A paid action asks a gate before it starts: `gate.guard(PaidFeature.EVENTS) { open the form }`. When
the state is `Locked` the gate opens the paywall sheet instead and logs `paywall_shown{feature}`. The
builder lists every entry point; at least: the calendar's "+" (Android's floating button, the
iPhone's bar), an empty hour slot in Day and Week view, a drag or resize start, event edit and delete
in the preview, the swap button and the long press, the change-request entry in the chat composer's
menu and on an event, the custody screen's parts and the parenting plan's "Propose as the schedule",
Expenses' "+" and receipt scan, Settle up's ask, child support's propose, the export's "Make the
record", the calendar link's "Create", Google Calendar's import (Settings) and its automatic import,
the school screens' connect and update, the vault's add, the journal's new entry, the plan's own
answer, the friend/professional/guest invitation sheets, and the AI assist.

### 8.3 Background work

The automatic Google Calendar import (`GoogleCalendarAutoImport.importIfDue`) and the daily school
import (`DailySchoolImport`, `SchoolImportWorker`) skip a family whose state is `Locked`, log it and
leave the day unused; Settings and the school screen say "Imports are paused until the family
subscribes".

### 8.4 On the server

The callables a paid action already goes through check the same evaluation with the server's clock,
through one helper (`assertFamilyEntitled`), only while `BILLING_ENABLED` is true, and refuse with
`failed-precondition` / `reason: 'subscription-required'`: `reserveExportRecordId`,
`createCalendarFeed`, `aiAssist`, and the three redeem callables for a family friend, a professional
and a guest (the family being joined must be entitled). **Firestore rules are deliberately not used
to gate writes**: the app is offline-first, and an event saved offline on the trial's last day would
reach the server after it ended and be refused for ever. Existing calendar links keep serving and
existing exports stay valid (reading is free).

## 9. Screens and words

All strings in the five locales, in sentence case, through the design system (`AdaptiveSheet`,
`SectionGroup`, `InlineBanner`, `StickyActionBar`, `AnswerButtons`-style buttons). Prices come from
Play (`formattedPrice`), never from a literal.

- **The paywall sheet** (`PaywallSheet`): what the action needs ("Adding events is part of CoPlanly
  for families"), the three things that stay free (reading, the chat, answering), the two plans with
  the yearly one marked as about two months free when Play's prices make that true, "One subscription
  for both of you", the legal line (renews automatically, cancel any time in Google Play, the price
  includes VAT), and "Restore purchases". On a phone without a store: "Subscribing is not available
  in this app yet." with no link elsewhere.
- **Settings → Account → Subscription** (`SubscriptionScreen`, a `pane()` destination): the state in
  words (trial until, paid by and renews or ends on, free for testers, not subscribed), the plans when
  locked or in the trial, **Manage or cancel** for the purchaser only (Play's page for the product
  and package), the re-binding row of §6.5, the double-purchase notice of §7.5, and Restore purchases.
- **Home**: one `InlineBanner` (INFO) in the last three days of the trial ("Your free period ends on
  {date}. Reading, the chat and answering stay free."), and while `Locked` a quiet line under the
  heading that opens Subscription. No pop-up and no push: Home asks one thing per visit (item 21),
  and a push about money in a separated family reads as pressure.
- **What the co-parent sees** when the other parent pays: Settings says "Paid by {name}"; nothing
  else changes on their phone. Cancelling notices stay on the purchaser's phone (DESIGN-stickers §2.4,
  the proposal there).

## 10. Legal and store

- `docs/legal/TERMS-OF-SERVICE.md`: the subscription clause — price including VAT, the trial counted
  from pairing, automatic renewal, cancelling in Google Play, refunds by Google Play's policy, what
  stays free, that nothing is deleted when a subscription ends, and that the testers' free access is a
  gift that can end.
- `PRIVACY-POLICY.md`, `RECORDS-OF-PROCESSING.md`: a new processing — purchase records (token,
  order id, plan, state, dates, the purchaser's uid) for performing the contract (Art. 6(1)(b));
  retention while the family's billing exists and until account deletion; Google as an independent
  controller for the payment itself; the comp list (testers' addresses) for granting free access,
  legitimate interest, deleted when the owner removes an address. `DATA-SAFETY.md`: Financial info →
  Purchase history, collected, not shared, for app functionality. Regenerate `web/privacy/` and
  `web/terms/`.
- Play policy: the paywall states the price, the period, automatic renewal and how to cancel before
  the purchase button; the Subscription screen deep-links to Play's management page.

## 11. Analytics

Through the `Analytics` seam, so only with telemetry consent: `paywall_shown{feature}`,
`purchase_started{plan}`, `purchase_completed{plan}`, `purchase_failed{reason}`. Server logs count
outcomes only (no address, no token).

## 12. Rollout and the owner's console steps

1. Payments profile and merchant account in Play Console (MON-1's "left" item), Czech tax set-up.
2. The `family` subscription with its two base plans (§7.1); license testers for test purchases.
3. Google Cloud: create the Pub/Sub topic `play-billing` in the Firebase project; grant
   `google-play-developer-notifications@system.gserviceaccount.com` the Publisher role; set the topic
   in Play Console (Monetization setup) and send a test notification.
4. Play Console → API access: link the project and give the functions' service account "View
   financial data" and "Manage orders and subscriptions".
5. Deploy functions and rules with `BILLING_ENABLED=false`; seed the comp list
   (`tools/billing/seed-comps.js`); check each tester's family reads `comped: true`.
6. On launch day: `BILLING_ENABLED=true`, run `backfillFamilyBilling`, release the app built with
   `-PCOPLANLY_BILLING=true`.
7. A device session (`DEVICE-CHECKLIST.md`, new section): buy monthly with a license tester, see the
   co-parent's phone unlock, switch to yearly, cancel, restore after a reinstall, the trial's end (an
   operator callable moves a test family's `trialEndsAt` into the past).

## 13. Later: the iPhone

Before the iPhone app is submitted: StoreKit 2 behind the same `StoreBilling` capability (Swift
bridge), a `verifyAppStoreTransaction` callable with the App Store Server API, App Store Server
Notifications v2 on an HTTPS function, the same `billing_purchases` with `store: 'app_store'`.
Guideline 3.1.3(b) lets an iPhone parent use a subscription bought on Android only if the iPhone app
also sells it, which is why this cannot be skipped for the App Store. Until then the iPhone build
gates the same actions and sells nothing.

## 14. Testing

- `functions/test/billing.test.js`: the shared fixture; trial creation and re-pairing; the backfill's
  launch rule; comp matching (verified only, relay addresses, removal); the verify callable against a
  mocked Play API (valid, wrong account, wrong profile, wrong product, replay into another family,
  re-binding after unpair, acknowledgement, upgrade with `linkedPurchaseToken`); the RTDN handler
  (every state, an unknown token bound by hash, a test notification); the sweep; account deletion;
  each server-side gate.
- `firestore-tests`: `family_billing` readable by its members only, never listed, never written by a
  client; `billing_purchases` and `billing_comps` closed.
- `:shared` commonTest: `evaluate` over the same fixture.
- `:shared-ui`: the gate (locked opens the paywall, open runs the action), the Subscription screen's
  state mapping, the background imports skipping a locked family.
- Screenshots: the paywall sheet and the Subscription screen in the usual matrix (Regenerate records
  the baselines).
- e2e: a two-parent test that pairs on the emulators and reads a 14-day trial from both phones
  (`onFamilyCreated` runs in the Functions emulator with `BILLING_ENABLED=true`).
  `tools/e2e/coverage.json` gets entries for the three collections and the new functions; the Play
  callable and the Pub/Sub handler are exempt with their reason (they need Google Play).
- `docs/DEVICE-CHECKLIST.md`: §12 step 7.

## 15. Left to the builder

- Class and file names beyond those fixed above, the order of the work, and how the plan splits it
  into pull requests.
- The exact Play Billing Library version and its Kotlin API calls.
- The copy, within §9's content and the design system.
- Whether the paywall shows the yearly plan first.
- Whether an unverified e-mail/password tester gets a "verify your address" row on the Subscription
  screen (the main path is Google sign-in).

## 16. After this

- App Store purchases (§13), before the iPhone app is submitted.
- Whether the co-parent is told when the payer cancels (DESIGN-stickers §2.4).
- Web billing in the EEA under the DMA, once there is volume to justify it.
- Prices in EUR and PLN for Slovakia, Germany, Austria and Poland (set in Play Console; the app needs
  no change).
