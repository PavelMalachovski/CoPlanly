# The family subscription Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A 14-day trial from pairing, then a 149 CZK/month or 1,490 CZK/year Google Play subscription that one parent buys and that opens the paid actions in every family that parent is in, with testers comped by verified address and reading, chat and answering always free.

**Architecture:** Cloud Functions are the only writer of `family_billing/{familyId}` (trial, comp flag, the best subscription held by a member) and of the closed `billing_purchases` and `billing_comps`. One pure evaluation (`evaluate`) is shared by Kotlin and the functions through a JSON fixture. The app listens to the family on screen's billing document, gates the paid actions where they start, and buys through a new `StoreBilling` platform capability whose Android half is the Play Billing Library.

**Tech Stack:** Firebase Cloud Functions (Node 22, firebase-functions v1 `regional`, google-auth-library), Firestore rules + `firestore-tests`, Kotlin Multiplatform (`:shared`, `:shared-data`, `:shared-ui`, Compose Multiplatform), Koin, Google Play Billing Library, mocha.

**Spec:** `docs/superpowers/specs/2026-12-03-family-subscription-design.md`

## Global Constraints

- Prices: `monthly` base plan 149 CZK (P1M), `yearly` base plan 1,490 CZK (P1Y), one Play subscription product `family`, package `app.coplanly`; no Play free-trial offer. Prices on screen come from Play's `formattedPrice`, never a literal.
- Trial: exactly `14 × 24 h` = `1209600000` ms from the creation of `family_billing/{familyId}`; families existing at launch get `trialStartedAt` = the backfill's moment.
- A parent alone (no co-parent on screen) is never gated. A missing/unreadable billing document never gates.
- One subscription covers every live family its payer is in.
- The comp list is never committed; only `emailVerified == true` addresses match, compared lowercased.
- No log line carries an e-mail address, a purchase token or a uid list; logs name ids and outcomes.
- Every function is declared through `regional` (`europe-west3`).
- `BILLING_ENABLED` (functions env, default false) switches the server's trial creation and gates; `BuildConfig.BILLING` (`-PCOPLANLY_BILLING`, default on in debug, off in release) and the iPhone's `CoplanlyBilling` Info.plist key switch the app's gate.
- Firestore rules never gate a write on billing (offline-first).
- New user-facing strings in all five locales (`values`, `-cs`, `-de`, `-ru`, `-uk`) in `shared-ui/src/commonMain/composeResources/values*/billing_strings.xml`, sentence case, apostrophes as `'`, no `%s`/`%d`/`%%` (check 7 of `tools/check-invariants.js`).
- Screens and ViewModels in `:shared-ui`; only the Play Billing half in `app/` (`ShellBoundaryTest`). KDoc on public declarations.
- Conventional Commits; each commit ends with the session's attribution lines.
- This session has no Android SDK: Kotlin is verified by CI. Run `cd functions && npm test && npm run lint`, `cd firestore-tests && npm test` and `node tools/check-invariants.js` locally.

## Review Focus

1. **Trial ends while a parent is mid-form or offline.** The form saves; only starting a new paid action opens the paywall. → Task 9 test `aFormOpenedBeforeTheTrialEndedStillSaves`.
2. **A payer in two families, switching between them.** Both read `Subscribed`; the state follows the switch without a restart. → Task 3 test `a payer's subscription reaches both of their families`, Task 8 test `stateFollowsTheFamilyOnScreen`.
3. **The same two parents unpair and pair again.** No new trial; a new co-parent gets a new one. → Task 2 tests `re-pairing keeps the old trial` and `a new co-parent starts a new trial`.
4. **A tester signs in with an unverified e-mail/password account or with different letter case.** Case is ignored; unverified never matches. → Task 2 tests `matches case-insensitively` and `an unverified address is not comped`.
5. **The purchase succeeds but the app dies before `verifyPlaySubscription`.** The RTDN binds it through `memberHashes`; the next start's restore re-verifies idempotently. → Task 3 tests `an unknown token is bound by its account hash` and `verifying twice is harmless`.

---

### Task 1: The shared entitlement evaluation

**Files:**
- Create: `functions/test/fixtures/entitlement-cases.json`
- Create: `functions/billing.js`
- Create: `functions/test/billing-evaluate.test.js`
- Create: `shared/src/commonMain/kotlin/com/coparently/app/domain/billing/FamilyBilling.kt`
- Create: `shared/src/commonMain/kotlin/com/coparently/app/domain/billing/EntitlementRule.kt`
- Create: `shared/src/androidHostTest/kotlin/com/coparently/app/domain/billing/EntitlementFixtureTest.kt`

**Interfaces:**
- Produces (JS, `functions/billing.js`): `TRIAL_MILLIS = 1209600000`; `subscriptionEntitles(sub, nowMillis): boolean` (state in `active|grace|canceled` and `expiresAtMillis > nowMillis`); `evaluate(billing, paired, nowMillis): 'solo'|'unknown'|'comped'|'subscribed'|'trial'|'locked'` where `billing` is `null` or `{trialEndsAtMillis, comped, subscription: null|{state, expiresAtMillis}}`; `isOpen(state): boolean` (everything but `locked`); `stateFromPlay(v2State): string` mapping `SUBSCRIPTION_STATE_ACTIVE→active, IN_GRACE_PERIOD→grace, CANCELED→canceled, ON_HOLD→on_hold, PAUSED→paused, PENDING→pending, EXPIRED→expired, PENDING_PURCHASE_CANCELED→expired`, anything else `expired`; `sha256hex(text): string`.
- Produces (Kotlin, package `com.coparently.app.domain.billing`): `enum class SubscriptionState(val wire: String) { ACTIVE("active"), GRACE("grace"), CANCELED("canceled"), ON_HOLD("on_hold"), PAUSED("paused"), PENDING("pending"), EXPIRED("expired"); companion fun fromWire(s: String?): SubscriptionState }` (unknown → EXPIRED); `data class FamilySubscription(val plan: String, val state: SubscriptionState, val expiresAtMillis: Long, val autoRenewing: Boolean, val purchaserUid: String)`; `data class FamilyBilling(val members: List<String>, val trialEndsAtMillis: Long, val comped: Boolean, val subscription: FamilySubscription?, val otherActiveSubscriptions: Int)`; `sealed interface Entitlement { val open: Boolean }` with `Solo`, `Unknown`, `Comped`, `data class Subscribed(val subscription: FamilySubscription)`, `data class Trial(val endsAtMillis: Long)`, `data class Locked(val lastSubscription: FamilySubscription?)`; `object EntitlementRule { const val TRIAL_MILLIS = 1_209_600_000L; fun entitles(sub: FamilySubscription, nowMillis: Long): Boolean; fun evaluate(billing: FamilyBilling?, paired: Boolean, nowMillis: Long): Entitlement }`.

Order of `evaluate` (first that applies): not paired → solo; billing null → unknown; comped → comped; subscription entitles → subscribed; `nowMillis < trialEndsAtMillis` → trial; else locked.

- [ ] **Step 1: Write the fixture** — `{"cases":[{name, paired, billing, nowMillis, state}]}`, at least 16 cases: solo with and without billing, unknown, comped over a lapsed trial, comped while subscribed, each of the seven subscription states before and after `expiresAtMillis`, trial one millisecond before and exactly at `trialEndsAtMillis` (the latter `locked`), canceled-but-not-expired is `subscribed`.
- [ ] **Step 2: Write `functions/test/billing-evaluate.test.js`** iterating the fixture (`assert.strictEqual(billing.evaluate(c.billing, c.paired, c.nowMillis), c.state)`), plus `TRIAL_MILLIS === 1209600000`, `stateFromPlay` for all eight Play states and one unknown, `sha256hex('a')` equals `'ca978112ca1bbdcafac231b39a23dc4da786eff8147c4e72b9807785afee48bb'`, and `fixture.cases.length >= 16`.
- [ ] **Step 3: Run** `cd functions && npx mocha test/billing-evaluate.test.js` — Expected: FAIL (`Cannot find module '../billing'`).
- [ ] **Step 4: Implement `functions/billing.js`** with the exports above (`crypto.createHash('sha256')`).
- [ ] **Step 5: Run** the same command — Expected: PASS.
- [ ] **Step 6: Write `EntitlementFixtureTest`** the way `RequestClockFixtureTest` reads its fixture (`File("../functions/test/fixtures/entitlement-cases.json")`, kotlinx-serialization `JsonElement`), asserting each case's state name (`Solo→solo`, …) from `EntitlementRule.evaluate`; then implement `FamilyBilling.kt` and `EntitlementRule.kt`. CI runs it in `:shared:testAndroidHostTest`.
- [ ] **Step 7: Commit** `feat(billing): one entitlement rule for the phone and the server`.

### Task 2: Trial, comp list and the family's billing document on the server

**Files:**
- Modify: `functions/billing.js` (recompute helpers)
- Modify: `functions/index.js` (`onFamilyCreated`, new exports, `deleteAccountDataImpl`)
- Create: `functions/test/billing-family.test.js` (with a fake db in the style of `test/support/clock-fake-db.js`)
- Create: `tools/billing/seed-comps.js`

**Interfaces:**
- Consumes: Task 1's `TRIAL_MILLIS`, `sha256hex`.
- Produces (index.js exports, each `Impl` takes `(db, …, deps)` with `deps = {nowMillis, getUser(uid) → {email, emailVerified}|null, getUserByEmail(email) → {uid, emailVerified}|null}`):
  - `billingEnabled(): boolean` — `process.env.BILLING_ENABLED === 'true'`.
  - `ensureFamilyBillingImpl(db, familyId, members, deps)` — creates `family_billing/{familyId}` only if absent: `{members (sorted), memberHashes, trialStartedAt, trialEndsAt (Timestamps), comped:false, subscription:null, otherActiveSubscriptions:0, updatedAt}`, then calls `recomputeFamilyBillingImpl`. Returns `'created'|'existed'`.
  - `recomputeFamilyBillingImpl(db, familyId, deps)` — reads the members' verified addresses, `billing_comps/{lowercased}` for each, and `billing_purchases where purchaserUid in members`; writes `comped`, `subscription` (best entitled purchase by latest `expiresAt`, else the most recent purchase, else null) as `{store, plan, state, expiresAt, autoRenewing, purchaserUid}`, `otherActiveSubscriptions` (entitled purchases − 1, floor 0), `updatedAt`.
  - `livePayerFamiliesImpl(db, uid): Promise<string[]>` — the caller's `partnerIds ∪ partnerId` mapped through `custodyModelKey`, kept where `families/{id}` exists.
  - `recomputePayerFamiliesImpl(db, uid, deps)`.
  - Exports: `backfillFamilyBilling` (operator callable, `isBackfillOperator`; every `families` doc gets `ensureFamilyBillingImpl` with `nowMillis` = now), `sweepFamilyBilling` (`regional.pubsub.schedule('0 4 * * *').timeZone('UTC')`: ensure + recompute every live family; returns counts), `onBillingCompWritten` (`regional.firestore.document('billing_comps/{email}').onWrite`: `getUserByEmail`, then `recomputePayerFamiliesImpl`), `setBillingComp` (operator callable `{email, comped: boolean}` writing/deleting `billing_comps/{lowercased}` with `addedAt`).
- `onFamilyCreated` calls `ensureFamilyBillingImpl` after its existing stamping, only when `billingEnabled()`, inside its own try/catch.
- `deleteAccountDataImpl` deletes `family_billing where members array-contains uid` and `billing_purchases where purchaserUid == uid`, adding both counts to its summary.

- [ ] **Step 1: Write tests** in `billing-family.test.js`: `creates a 14-day trial` (trialEndsAt − trialStartedAt === 1209600000), `re-pairing keeps the old trial` (second ensure returns `'existed'`, dates unchanged), `a new co-parent starts a new trial` (other id, new dates), `matches case-insensitively` (`Tester@Gmail.com` verified, comp doc `tester@gmail.com` → `comped:true`), `an unverified address is not comped`, `a comp removal turns comped off`, `a member's entitled purchase makes the family subscribed`, `an expired purchase is shown but not entitled`, `two entitled purchases count one other`, `onFamilyCreated creates nothing while BILLING_ENABLED is not true`, `the backfill starts every existing family's trial now`, `account deletion removes the member's billing documents and purchases`.
- [ ] **Step 2: Run** `cd functions && npx mocha test/billing-family.test.js` — Expected: FAIL.
- [ ] **Step 3: Implement** the helpers and exports above.
- [ ] **Step 4: Run** the file, then `npm test && npm run lint` — Expected: all pass (the account-deletion suite still passes).
- [ ] **Step 5: Write `tools/billing/seed-comps.js`**: `node tools/billing/seed-comps.js --project <id> --file <local path>` reads one address per line, writes `billing_comps/{lowercased}` with firebase-admin under application default credentials, prints only a count; `--dry-run` prints the count without writing. It refuses a file inside the repository (`path.resolve(file).startsWith(repoRoot)`).
- [ ] **Step 6: Commit** `feat(billing): a family's trial and the comp list on the server`.

### Task 3: Verifying Play purchases and store notifications

**Files:**
- Create: `functions/play-api.js`
- Modify: `functions/index.js`
- Create: `functions/test/billing-play.test.js`

**Interfaces:**
- Consumes: Task 1 `stateFromPlay`, `sha256hex`; Task 2 `recomputePayerFamiliesImpl`.
- Produces: `play-api.js` exports `createPlayApi({packageName})` → `{getSubscription(token) → v2 resource, acknowledge(productId, token)}` using `google-auth-library` `GoogleAuth({scopes:['https://www.googleapis.com/auth/androidpublisher']})` against `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{pkg}/purchases/subscriptionsv2/tokens/{token}` and `…/purchases/subscriptions/{productId}/tokens/{token}:acknowledge`.
- `verifyPlaySubscriptionImpl(db, uid, {purchaseToken}, deps)` with `deps.play` injectable; constants `PLAY_PACKAGE = 'app.coplanly'`, `PLAY_PRODUCT = 'family'`. Steps exactly as spec §7.3. Throws `HttpsError` with `details.reason` in `wrong-account | already-bound | store-unavailable | invalid-argument`. Writes `billing_purchases/{sha256hex(token)}`: `{store:'play', purchaseToken, packageName, productId, basePlanId, purchaserUid, accountHash, state, expiresAt, autoRenewing, acknowledged, latestOrderId, linkedPurchaseToken, supersededBy:null, createdAt, updatedAt}`; marks the linked token's doc `supersededBy`. Returns `{state}`.
- `onPlayBillingNotificationImpl(db, message, deps)`: decodes `{subscriptionNotification:{purchaseToken}}` or `{testNotification}`; re-reads via `deps.play.getSubscription`; known token → update + recompute payer families; unknown → `family_billing where memberHashes array-contains accountHash` → payer = the member whose hash matches → record + recompute; unbound → store with `purchaserUid: ''`.
- Exports `verifyPlaySubscription` (`regional.https.onCall`) and `onPlayBillingNotification` (`regional.pubsub.topic('play-billing').onPublish`).
- A superseded purchase never entitles (Task 2's `recomputeFamilyBillingImpl` skips `supersededBy`).
- `sweepFamilyBilling` (Task 2) also re-reads from Play every recorded purchase whose stored state entitles but whose `expiresAt` has passed (a missed notification), then recomputes its payer's families.

- [ ] **Step 1: Write tests** in `billing-play.test.js` with a fake Play API: `records and acknowledges a valid purchase`, `refuses another account's token` (`wrong-account`), `refuses another product`, `refuses a token recorded for another payer` (`already-bound`), `verifying twice is harmless`, `an upgrade supersedes the linked purchase`, `a payer's subscription reaches both of their families`, `a family the payer pairs into later is subscribed at creation`, `an RTDN re-reads the purchase whatever its type says`, `an unknown token is bound by its account hash`, `a token nobody can be found for is stored unbound`, `a test notification changes nothing`, `a Play outage is store-unavailable and records nothing`, `the sweep re-reads a purchase whose expiry passed without a notification`.
- [ ] **Step 2: Run** `npx mocha test/billing-play.test.js` — Expected: FAIL.
- [ ] **Step 3: Implement** `play-api.js` and the two functions.
- [ ] **Step 4: Run** `npm test && npm run lint` — Expected: PASS.
- [ ] **Step 5: Commit** `feat(billing): verify Play subscriptions and follow store notifications`.

### Task 4: Server-side gates

**Files:**
- Modify: `functions/index.js` (`reserveExportRecordId`, `createCalendarFeed`, `aiAssist`, `acceptCalendarFriendInvitation`, `acceptProfessionalInvitation`, `acceptGuestInvitation`)
- Modify: `functions/ai-assist.js` (month-summary request carries `familyId`)
- Create: `functions/test/billing-gates.test.js`

**Interfaces:**
- Produces: `assertFamilyEntitledImpl(db, familyId, nowMillis)` — no-op unless `billingEnabled()`; no-op when `families/{familyId}` does not exist (ended family) or `family_billing/{familyId}` is missing; otherwise `evaluate(billing, true, nowMillis)` and throws `HttpsError('failed-precondition', 'Subscription required', {reason:'subscription-required'})` when `locked`.
- `reserveExportRecordId` calls it only for a family that is live; a departed thread's export passes.
- `aiAssist`'s summary task requires `familyId` (string ≤ 128) and gates it; the reply task gates the conversation's family (`ConversationKey` id = family id).

- [ ] **Step 1: Write tests**: `a locked live family cannot reserve an export`, `an ended family's export passes`, `a trial family passes`, `nothing is gated while BILLING_ENABLED is not true`, `a locked family cannot create a calendar link`, `an invitation into a locked family is refused for friend, professional and guest`, `the AI summary without a familyId is invalid-argument`.
- [ ] **Step 2: Run** `npx mocha test/billing-gates.test.js` — FAIL. **Step 3:** implement. **Step 4:** `npm test && npm run lint` — PASS (existing export, feed, invite and AI suites stay green with `BILLING_ENABLED` unset).
- [ ] **Step 5: Commit** `feat(billing): the callables behind paid actions check the family`.

### Task 5: Rules

**Files:**
- Modify: `firestore.rules`
- Create: `firestore-tests/rules/family-billing.test.js`

- [ ] **Step 1: Write tests**: a member `get`s `family_billing/{id}`; a stranger and an ex-member not in `members` cannot; nobody lists `family_billing`; no client creates, updates or deletes it; `billing_purchases` and `billing_comps` refuse every client read and write, including their own purchaser.
- [ ] **Step 2: Run** `cd firestore-tests && npx mocha rules/family-billing.test.js` (with the emulator, per its README) — FAIL on the member read.
- [ ] **Step 3: Add** `match /family_billing/{familyId} { allow get: if isAuthenticated() && request.auth.uid in resource.data.members; allow list, create, update, delete: if false; }` and closed blocks for `billing_purchases/{id}` and `billing_comps/{id}`, each with a comment saying who writes it.
- [ ] **Step 4: Run** `npm test` in `firestore-tests` — PASS.
- [ ] **Step 5: Commit** `feat(billing): rules for the billing documents`.

### Task 6: The app's data layer

**Files:**
- Create: `shared-data/src/commonMain/kotlin/com/coparently/app/data/billing/FamilyBillingDocument.kt`
- Create: `shared-data/src/commonMain/kotlin/com/coparently/app/data/billing/FamilyEntitlementSource.kt`
- Create: `shared-data/src/commonMain/kotlin/com/coparently/app/data/billing/BillingRepository.kt`
- Create: `shared-data/src/commonMain/kotlin/com/coparently/app/data/billing/BillingSwitch.kt`
- Modify: `shared-data/src/commonMain/kotlin/com/coparently/app/di/koin/DataModules.kt` (`billingDataModule`), `shared-data/src/iosMain/kotlin/com/coparently/app/di/koin/PlatformDataModule.ios.kt`, the app's Koin module that binds platform seams
- Test: `shared-data/src/commonTest/kotlin/com/coparently/app/data/billing/FamilyBillingDocumentTest.kt`, `shared-data/src/androidHostTest/kotlin/com/coparently/app/data/billing/FamilyEntitlementSourceTest.kt`

**Interfaces:**
- Consumes: Task 1 types.
- Produces: `object FamilyBillingDocument { fun read(doc: StoredDocument): FamilyBilling? }` (null when the document does not exist; timestamps via `StoredDocument.timestamp`); `fun interface BillingSwitch { fun enabled(): Boolean }`; `class FamilyEntitlementSource(firestore: FirestoreClient, familyView: FamilyViewSource, switch: BillingSwitch, clock: Clock = Clock.System)` with `fun onScreen(): Flow<Entitlement>` (switch off → `Solo`; `FamilyView.onScreen == null` → `Solo`; listener error or absent doc → `Unknown`; re-evaluates every minute so a trial ends on screen), `suspend fun of(familyId: String?): Entitlement` (one read), `suspend fun everyFamilyLocked(): Boolean` (true only when the parent has ≥1 family and every one reads `Locked`); `class BillingRepository(callables: CallableFunctions) { suspend fun verifyPlay(token: String): VerifyOutcome }` with `sealed interface VerifyOutcome { data class Verified(val state: SubscriptionState); data class Refused(val reason: String); data object Unavailable }`.
- Android binds `BillingSwitch { BuildConfig.BILLING }`; iPhone binds from the `CoplanlyBilling` Info.plist boolean (absent → false).

- [ ] **Step 1: Write tests**: `FamilyBillingDocumentTest` (a full document, a document without `subscription`, a missing document → null, an unknown state → EXPIRED); `FamilyEntitlementSourceTest` (`switch off is solo`, `no family on screen is solo`, `a missing document is unknown`, `stateFollowsTheFamilyOnScreen` across a switch, `a trial turns locked when the minute passes the end`, `everyFamilyLocked is false while one family is in trial`).
- [ ] **Step 2–4:** implement until `./gradlew :shared-data:testAndroidHostTest` passes in CI (locally: compile is CI-only).
- [ ] **Step 5: Commit** `feat(billing): the family on screen's entitlement in the data layer`.

### Task 7: `StoreBilling`, and its Android half over Play Billing

**Files:**
- Create: `shared-ui/src/commonMain/kotlin/com/coparently/app/presentation/platform/StoreBilling.kt`
- Modify: `shared-ui/src/iosMain/kotlin/com/coparently/app/presentation/platform/IosPlatform.kt` (`NoStoreBilling` in `ProvideIosShell`)
- Create: `app/src/main/java/com/coparently/app/presentation/platform/AndroidStoreBilling.kt`
- Modify: `app/src/main/java/com/coparently/app/presentation/MainActivity.kt` (provide `LocalStoreBilling` beside `LocalCredentialSignIn`), `app/build.gradle.kts` (`com.android.billingclient:billing-ktx`, the newest 8.x; `BILLING` BuildConfig field via a `billingFlag(default)` helper like `appleSignInFlag`: debug true, release false), the app's `ShellBoundaryTest` allow-list, `AndroidPlatformTest`
- Modify: `shared-ui/src/commonMain/kotlin/com/coparently/app/presentation/platform/AppBuildValues.kt` (`val billing: Boolean`) and its two builders

**Interfaces:**
- Produces: `interface StoreBilling : PlatformCapability { suspend fun plans(): List<StorePlan>; suspend fun purchase(plan: StorePlanId, accountHash: String): PurchaseResult; suspend fun ownedPurchaseTokens(): List<String>; fun manageUrl(): String? }`; `enum class StorePlanId(val basePlanId: String) { MONTHLY("monthly"), YEARLY("yearly") }`; `data class StorePlan(val id: StorePlanId, val formattedPrice: String, val priceMicros: Long, val currencyCode: String)`; `sealed interface PurchaseResult { data class Purchased(val purchaseToken: String); data object Cancelled; data object AlreadyOwned; data class Failed(val code: Int) }`; `val LocalStoreBilling = staticCompositionLocalOf<StoreBilling> { error(...) }`; `object NoStoreBilling : StoreBilling` (`available = false`, empty plans, `Failed(-1)`, null url). Product id constant `STORE_PRODUCT_ID = "family"`.
- Android: `manageUrl()` = `https://play.google.com/store/account/subscriptions?sku=family&package=app.coplanly`; `purchase` sets `setObfuscatedAccountId(accountHash)`, picks the base plan's offer token from `ProductDetails`, never acknowledges.

- [ ] **Step 1: Tests**: extend `AndroidPlatformTest` to read `LocalStoreBilling` through `MainActivity`'s provision path (or a test provider) and `PlatformServicesTest` unchanged list rule; a commonTest `NoStoreBillingTest` (`available` false, `plans()` empty).
- [ ] **Step 2: Implement**; CI compiles the billing library (Google Maven is unreachable here).
- [ ] **Step 3: Commit** `feat(billing): Google Play Billing behind a platform capability`.

### Task 8: The gate, the paywall and the purchase flow

**Files:**
- Create in `shared-ui/src/commonMain/kotlin/com/coparently/app/presentation/billing/`: `PaidFeature.kt`, `BillingViewModel.kt`, `PaidActionGate.kt`, `PaywallSheet.kt` (`PaywallContent` public for screenshots), `BillingRestoreEffect.kt`
- Create: `shared-ui/src/commonMain/composeResources/values{,-cs,-de,-ru,-uk}/billing_strings.xml`
- Modify: `shared-ui/src/commonMain/kotlin/com/coparently/app/presentation/CoPlanlyApp.kt` (provide `LocalPaidActionGate`, host the sheet, run `BillingRestoreEffect`), `shared-ui/.../di/koin/UiModules.kt` (`billingUiModule`)
- Test: `shared-ui/src/androidHostTest/kotlin/com/coparently/app/presentation/billing/BillingViewModelTest.kt`, `app/src/test/java/com/coparently/app/screenshots/PaywallScreenshots.kt`

**Interfaces:**
- Consumes: Task 6 `FamilyEntitlementSource`, `BillingRepository`; Task 7 `StoreBilling`.
- Produces: `enum class PaidFeature { EVENTS, SCHEDULE, SWAPS, REQUESTS, EXPENSES, SETTLE_UP, SUPPORT, EXPORT, CALENDAR_LINK, GOOGLE_IMPORT, SCHOOL_IMPORT, DOCUMENTS, JOURNAL, PARENTING_PLAN, INVITES, AI }`; `class PaidActionGate(…) { fun guard(feature: PaidFeature, action: () -> Unit) }` (open → runs `action`; locked → shows the paywall, logs `paywall_shown{feature}`); `val LocalPaidActionGate` (default: an always-open gate, so previews and tests need nothing); `class BillingViewModel(entitlements, repository, signedInUser, analytics)` exposing `entitlement: StateFlow<Entitlement>`, `fun purchase(store: StoreBilling, plan: StorePlanId)`, `fun restore(store: StoreBilling)`, `purchaseState: StateFlow<PurchaseUiState>` (`Idle | Working | Done | Failed(UiText)`); it logs `purchase_started{plan}`, `purchase_completed{plan}`, `purchase_failed{reason}` through `Analytics`. `accountHash` = SHA-256 hex of the uid (the data layer's `Sha256`).
- Sheet content per spec §9 (feature line, three free things, plans from `plans()`, "one subscription for both of you", the multi-family line when the parent has two families, the trial line, the legal line, Restore; `available == false` → "Subscribing is not available in this app yet.").

- [ ] **Step 1: Tests** (`BillingViewModelTest`): `guard runs the action while open`, `guard opens the paywall while locked`, `a purchase verifies its token once`, `a refused verification is shown`, `restore verifies every owned token`, `a cancelled purchase changes nothing`; screenshots of `PaywallContent` (locked monthly+yearly, iPhone-without-store, in trial).
- [ ] **Step 2: Implement**; strings in five locales; run `node tools/check-invariants.js` — PASS.
- [ ] **Step 3: Commit** `feat(billing): the paywall and the purchase flow`.

### Task 9: Gate the paid actions where they start

**Files (modify):** `presentation/calendar/CalendarScreen.kt` (+, empty slot, drag/resize start, swap button and long press), `presentation/event/EventPreviewSheet.kt` (edit, delete), `presentation/chat/ChatComposerMenu.kt` (request a change), `presentation/changerequests/RequestChangeScreen.kt` entry, `presentation/custody/CustodySetupScreen.kt` (open a part, propose), `presentation/parentingplan/ParentingPlanScreen.kt` (own answer, propose as schedule), `presentation/expenses/ExpenseScreen.kt` (+, scan), `presentation/expenses/SettleUpDialog.kt` (ask), `presentation/support/SupportScreen.kt` (propose), `presentation/export/ExportScreen.kt` (make — not for `forEarlierFamily` or a departed thread), `presentation/settings/CalendarFeedScreen.kt` (create), `presentation/settings/SettingsScreen.kt` (Google import), `presentation/school/ConnectSchoolScreen.kt` and `SchoolImportScreen.kt` (connect, update), `presentation/documents/FamilyDocumentsScreen.kt` (add), `presentation/journal/JournalListScreen.kt` (new), `presentation/friends/FriendsScreen.kt`, `presentation/professionals/ProfessionalsScreen.kt`, the child guest invite sheet (invite), the AI reply suggestion entry; `shared-data/.../data/school/DailySchoolImport.kt`, `shared-data/.../data/sync/GoogleCalendarAutoImport.kt` (take `FamilyEntitlementSource`).

**Interfaces:** Consumes `LocalPaidActionGate.current.guard(feature) { … }` and `FamilyEntitlementSource.of(familyId)` / `everyFamilyLocked()`.

- [ ] **Step 1: Tests**: a Robolectric `PaidActionGateTest` composing the calendar's "+" under a locked gate (paywall shown, form not opened) and an open gate (form opened); `aFormOpenedBeforeTheTrialEndedStillSaves` (the event form saves after the gate turns locked); `DailySchoolImportTest` `a locked family's connection is skipped and its day kept`; `GoogleCalendarAutoImportTest` `pauses only when every family is locked`; `ExportViewModelTest` `an earlier family's export is never gated`.
- [ ] **Step 2: Wrap** each listed entry with `guard` (Save buttons stay ungated); pass the source to the two imports.
- [ ] **Step 3: Commit** `feat(billing): the paid actions ask the gate`.

### Task 10: The Subscription screen, the Settings row and Home's banner

**Files:**
- Create: `presentation/billing/SubscriptionScreen.kt`; Modify: `presentation/navigation/Screen.kt` (`data object Subscription : Screen("subscription")`), `AppDestination.kt`/`AppDestinationCatalog` (`PUSH`), the `pane()` declaration, `presentation/settings/SettingsScreen.kt` (Account row "Subscription", shown only when `AppBuildValues.billing` and paired), `presentation/home/HomeSection.kt` + a `TrialEndingBanner` (`InlineBanner` INFO, last 259,200,000 ms of the trial), the unpair and account-deletion screens (a line + Play link when the caller holds a subscription), iOS shell's `tourRoutes` mirror
- Test: `BillingViewModelTest` additions, `SubscriptionScreenshots`

**Interfaces:** Consumes Task 8's `BillingViewModel`; `StoreBilling.manageUrl()` through `OpenUrl`.

- [ ] **Step 1: Tests**: `the purchaser sees manage or cancel`, `the co-parent sees paid by and no cancel`, `a comped family reads free for testers`, `a double purchase shows the notice to the later purchaser`, `the banner shows only in the trial's last three days`; screenshots of the screen's states.
- [ ] **Step 2: Implement**; strings in five locales.
- [ ] **Step 3: Commit** `feat(billing): the subscription screen and the trial banner`.

### Task 11: Two parents on the emulators

**Files:**
- Create: `app/src/androidTest/java/com/coparently/app/e2e/FamilyBillingTest.kt`
- Create: `functions/.env.demo-coplanly` (`BILLING_ENABLED=true`, no secret)
- Modify: `tools/e2e/coverage.json` (entries for `family_billing` → `FamilyBillingTest`; `billing_purchases`, `billing_comps`, `verifyPlaySubscription`, `onPlayBillingNotification`, `backfillFamilyBilling`, `setBillingComp`, `sweepFamilyBilling`, `onBillingCompWritten` exempt with their reasons)

- [ ] **Step 1: Write** `FamilyBillingTest`: after pairing, both parents read `family_billing/{familyId}` with `trialEndsAt − trialStartedAt == 14 days`; a third account cannot read it.
- [ ] **Step 2: Run** `node tools/check-e2e-coverage.js` — PASS; the e2e job runs the test in CI.
- [ ] **Step 3: Commit** `test(billing): the trial on two phones`.

### Task 12: Legal, store and project documents

**Files (modify):** `docs/legal/TERMS-OF-SERVICE.md`, `PRIVACY-POLICY.md`, `RECORDS-OF-PROCESSING.md`, `DATA-SAFETY.md` (spec §10), regenerate `web/privacy/` and `web/terms/` (`web/README.md`); `docs/DEVICE-CHECKLIST.md` (new section: spec §12 step 7) and `tools/manual-test-plan.js` `RULES` for `presentation/billing/`; `docs/ROADMAP.md` (MON-1 revised price and unit, MON-11 status); `docs/LAUNCH-PLAYBOOK.md` §4.3–§4.5 pointer; `docs/DESIGN-stickers-and-subscription.md` §2.1 pointer; `CLAUDE.md` (a "Things that are easy to get wrong" item 52 stating the server-only documents, the shared fixture, the always-free line, no rules gate, the comp list never in the repo, one subscription per payer); `functions/README.md` (console steps of spec §12).

- [ ] **Step 1:** write the changes; run `node --test tools/test/*.test.js` and `node tools/check-invariants.js` — PASS.
- [ ] **Step 2: Commit** `docs(billing): terms, privacy, records, data safety and the project guide`.
