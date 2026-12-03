# CoPlanly — launch, monetization and promotion strategy

Written 3 December 2026 from six research reports done the same day (feature inventory, release
readiness, metrics and valuation, competitors, go-to-market, monetization), the owner's billing
decisions of 3 December (`docs/superpowers/specs/2026-12-03-family-subscription-design.md`) and the
security audit's summary. It sits beside `docs/ROADMAP.md` (the plan of record) and
`docs/LAUNCH-PLAYBOOK.md` (August 2026), and says where those two are now out of date.

**How to read the numbers.**

- **Facts about this repository** were measured on `main` (`d16f34e9`). Trust them.
- **Market facts** come from search-result summaries, not opened pages (the vendors' and the
  courts' sites were unreachable from the research sessions). Each carries a confidence mark:
  **H** an official page or store listing in the results, **M** a reputable secondary source or a
  partial match, **L** one secondary source, conflicting sources, or the researcher's estimate.
  Confirm a price on a phone before quoting it publicly.
- **"Estimate"** means arithmetic or judgement, not a source. **"Not found"** means no source turned
  up.
- Exchange rates: 1 EUR ≈ 24.4 CZK (ČNB, November 2026, H), 1 USD ≈ 21.8 CZK (ČNB, 2 November 2026,
  M), 1 PLN ≈ 5.51 CZK.

**Decided, and not reopened here** (owner, 3 December 2026): a 14-day trial from pairing, then
**149 CZK a month or 1,490 CZK a year** per family; one subscription per payer covers every family
the payer is in; reading, the chat and answering always free; a child's card always free to edit;
testers comped on the server; Android first, iPhone purchases before the App Store release; billing
ships with the first public release. Where the research disagrees, this document lists it as a
**risk**.

---

## 1. Verdict

**The software is a late beta; the business around it is pre-alpha.** The product's scope, its
test depth (about 6,750 static test cases, more when parameterised; 21 CI jobs) and its legal paper
trail are well beyond a typical first release. What is missing is everything around the code: a
legal identity, billing, operations, support and the store paperwork. Android can reach production
in **6–8 weeks — late January to mid-February 2027** (estimate) if three tracks start this week in
parallel: the legal entity and documents, billing, and the closed test (or an organisation account
instead of it). The iPhone app is **2–3 months behind** (March–April 2027, estimate): it has never
run on a physical iPhone, and has no privacy manifest, TestFlight pipeline or StoreKit. For
promotion the product lacks a funnel (no attribution, no product-analytics events past sign-up),
its own domain, current store screenshots, a support channel and a reviewed Czech listing.

| Dimension (release-readiness report) | Score /10 | Why |
|---|---|---|
| Product scope | 8 | Broader than a first release needs; missing billing, support, a shipped iPhone app |
| UX polish | 7 | Three design audits and a real design system; stale screenshots, unreviewed translations, no screen-reader walk on a device |
| Code quality | 8 | Clean multiplatform layering checked by scripts; debt in the detekt baseline and in one-person docs |
| Tests and CI | 8 | Deep suites; but main is red on flaky infrastructure and releases were cut from a red main |
| Security | 6 | Strong rules and no client secrets; public repository with scanning off, no App Check, rotations unrecorded |
| Privacy and legal | 5 | Exceptional paperwork; no controller named, draft pages, Firestore location unknown, no counsel sign-off |
| Operations | 3 | No monitoring, alerts, backups, staging, ops log or support |
| Store readiness | Android 6, iPhone 2 | Android has the internal track and signed pipeline; iPhone has no device, TestFlight or privacy manifest |
| Growth readiness | 3 | Playbook, home page and referrer-carrying invites; no funnel, attribution or own domain |
| Monetization readiness | 1 | No billing code, entitlement, comp mechanism or paywall (design exists since today) |

**Two unknowns could each cost weeks, and each takes under an hour to check** (§5, P0): whether the
server-side request-clock functions are deployed (every tester build since 25 November depends on
them), and where Firestore lives (if in the US, the legal review requires a new EU project).

---

## 2. Feature audit

### 2.1 Areas and maturity

"Device" = used on a real Android phone by testers or the owner (rounds of 14, 21 and 25 October,
12 and 25 November, notes of 2–3 December). "CI" = automated tests only. "Unseen" = device check
still open (`docs/DEVICE-CHECKLIST.md` section). "Deploy" = live only after a pending server deploy.
The iPhone column is "simulator only" for every area.

| # | Area | Android maturity | Against the leaders |
|---|---|---|---|
| 1 | Calendar and custody (patterns, contact windows, seasonal layers, per-child schedules, local holidays) | Device (core); Unseen §3.5, §3.11, §3.13 | **Ahead** on expressiveness; behind on handover check-ins |
| 2 | Requests, swaps, agreements, deadlines | Device (swaps, requests); CI (deadlines); **Deploy** (server reminders, "No answer") | **Ahead** — deadlines not found elsewhere |
| 3 | Chat (immutable, receipts, files, replies, search, dictation) | Device, CI | Even; **behind** on AI tone, calls, groups |
| 4 | Money (split frozen per expense, per-currency totals, receipt OCR, CZ/SK/EPC payment QR, child support) | Device, CI; Unseen §3.25 (a bank app reading the QR) | **Ahead** on split, bank QR, support log |
| 5 | Children, pets, contacts, medical (consent-gated) | Device; Unseen §3.19 | Even; ahead on consent |
| 6 | Document vault | Device, CI | Even (20 MB per file; AppClose unlimited) |
| 7 | Export with server hash and public verify page | CI; PDF Unseen §6 | Behind AppClose/OFW certification; ahead of app2us |
| 8 | Czech parenting plan (§ 858 OZ) | Device; plan→schedule Unseen §3.12 | **Unique** in our sources |
| 9 | School import (Bakaláři, EduPage) | EduPage Device; Bakaláři CI, live school Unseen §3.18 | **Unique** |
| 10 | Google import, ICS feed, widget, pairing links | Google Device; ICS CI; widget Unseen §3.15 | Even; ICS an edge |
| 11 | Family friends, professionals, guests | CI; Unseen §5.4, §5.6 | **Behind** (no free professional web portal) |
| 12 | Several families in one account | Device, CI (isolation e2e) | **Ahead** |
| 13 | Notifications and reminders | Device, CI; **Deploy** | Even |
| 14 | Platform, accounts, privacy, five languages | Device | Ahead on languages and EU privacy; **behind on reach** |
| 15 | Journal, stickers | Stickers Device; journal Unseen | Journal even; stickers low value |
| 16 | AI assist (server-side) | **Off** | **Behind** until live |

### 2.2 The differentiators worth selling

1. **Requests that never hang**: one inbox for every kind of request, a deadline, up to three
   server reminders that are quiet at night, a "last chance" and a recorded "No answer". Not found
   at AppClose, OurFamilyWizard, TalkingParents, 2houses or app2us.
2. **Custody shaped like a Czech court decision**: whole days, part-day contact windows, seasonal
   layers and a child's own schedule, changed only by proposal. Since 1 January 2026 Czech courts
   set "the scope of each parent's care, e.g. specific days" (zákon 268/2025 Sb., H).
3. **A record a court can check online**: immutable revisions with two clocks, a hash registered on
   the server, a public verify page with no login, receipts kept 10 years.
4. **The Czech parenting plan**, with agreement bound to the exact wording.
5. **School import from Bakaláři and EduPage.**
6. **Money the Czech and Slovak way**: QR Platba, PAY by square, EPC; a child-support log; no
   money through the app, so no payments licence.
7. **Five languages including Ukrainian and Russian**, with local holidays for CZ, SK, DE, AT, RU.
8. **Several families per account**, isolation proven by tests.
9. **One price per family; the other parent is never cut off** (exists once billing ships).
10. **EU privacy built in**: encryption at rest, private events never synced, OCR and dictation on
    the phone, functions in `europe-west3`, telemetry off until consent.

What a paying parent values most, in order: the record and export; requests that never hang; money
that settles; custody exactly as decided; school import; the vault; professional access; AI tone
help once live. What nobody pays for: stickers, the journal, the month in review, widgets.

### 2.3 Hide or play down at launch

| Feature | Recommendation |
|---|---|
| AI assist | Keep off. If ever on: Haiku-class model, lower daily cap, a monthly cap per family (a Sonnet-class model at today's cap costs ~3.5× a family's net revenue), and an EU AI Act review |
| Google Calendar import | Hide unless Google has verified `calendar.events.owned.readonly`: an unverified app is capped at **100 users** and consent expires after 7 days (H) |
| EduPage | Label "beta" (it stores a password); already off on iPhone |
| Stickers and the role question | Keep on the Family tab; consider asking the role only when the first sticker is sent or received (owner's call) |
| Private journal | Label "on this phone only"; don't promote |
| Holiday-fairness card | Don't market it; it counts days per parent, against "no score between the parents" |
| ICS calendar link, month in review | Keep in Settings / Family → Records; don't promote |
| Guest access | Reach it only from a child's card |
| Seasonal layers, per-child schedules, plan→schedule | **Don't hide** — high value in CZ — but run device checks §3.11–3.13 first |

### 2.4 Missing against competitors

| Missing | Who has it | Matters in CZ? | Effort (estimate) |
|---|---|---|---|
| Handover check-in / late notice (without GPS first) | AppClose, OFW (GPS); app2us (handovers in calendar) | **High** — on MON-3's willingness-to-pay list | 1–1.5 PM |
| AI tone check before sending | OFW ToneMeter, AppClose Co-Parent Assist, TalkingParents, CoParently.de | **High** for a paid tier | 1–2 PM to finish, plus AI Act review |
| Web access / free professional portal | AppClose Pro, OFW, 2houses Pro | Medium–high for the mediator channel | 3–5 PM |
| Expense reimbursement accept/reject | 2houses, AppClose | Medium | 0.5–1 PM |
| Odd/even-year holiday rotation | AppClose | Medium | 0.5–1 PM |
| Calls (logged/recorded), group threads | AppClose, OFW, TalkingParents | Low–medium | 1–6 PM |
| Certified record with affidavit | AppClose, OFW | Low–medium (Czech courts weigh evidence freely) | process, not code |
| Hardship fee waiver | AppClose | Policy decision | small |

---

## 3. Value

### 3.1 Engineering metrics (measured)

| Metric | Value |
|---|---|
| Repository age | created 26 October 2025; ~95 % of 2,508 commits since 1 July 2026 |
| Merged pull requests | 187 |
| Who wrote it | one developer; ~70 % of commits authored by the AI agent |
| Production Kotlin | 174k physical lines, 107k non-comment; **84 % common code** both phones run |
| Other production code | Cloud Functions 5.7k, rules 1.3k (2,907 physical lines of Firestore rules), web 2.6k, Swift 0.9k (non-comment) |
| Tests | ~117k non-comment lines (≈1:1 with production); ≈6,750 static test cases incl. 921 rules tests, 670 functions tests, 80 two-parent e2e tests on emulators; 630 screenshot baselines |
| Product surface | 53 destinations, 61 ViewModels, 40 Cloud Functions, 29 Firestore collections, 35 push types |
| Languages | en, cs, de, ru, uk — ~2,400 strings each, completeness checked in CI |
| CI | 21 jobs, emulator matrix API 26/30/35 (16 KB pages), iPhone build and UI tours on macOS |
| Documentation | ~685k words, incl. a 7-document legal set |

### 3.2 Replacement cost (what a team without AI would charge)

Three methods, from two reports. They differ because one counts a team that already knows the
design and excludes discovery; the other prices full design, QA and management.

| Method | Effort | Czech in-house (150–190k CZK per person-month, loaded) | Other rate cards |
|---|---|---|---|
| Bottom-up by area, lean (feature-inventory report) | ≈71–90 PM | ≈14–23M CZK (150–250k/PM assumption) | Prague contractors 1,800–2,500 CZK/h: ≈26–36M CZK (L) |
| Bottom-up by area, full team (metrics report) | 190–290 PM | **28.5–55M CZK (€1.2–2.3M)** | Czech agency €1.3–3.9M; German agency €3.2–6.6M |
| COCOMO II on 117.9 KSLOC (ceiling) | 369–617 PM | 55–106M CZK | German agency €6.2–12.7M |

**Conclusion: ≈15–55M CZK (≈€0.6–2.3M) at Czech rates, depending on how lean the rebuild is;
€3–7M at Western European agency rates.** COCOMO is an upper bound (it assumes pre-AI
productivity, and AI-written code is verbose). Sources: salary jooble.cz (L/M), Clutch Prague
agencies $50–99/h (M), freelancermap DACH €90–103/h (M).

### 3.3 What a buyer would pay

Replacement cost is not price. A buyer pays for cash flow or for time saved against their own
roadmap; a competitor would rebuild only a lean 15–30 PM version (estimate). The code is in a
**public repository**, and the README says MIT while **no LICENSE file is tracked** — settle the
licence before any sale talk.

| Paying families | Net per month (149 CZK, all monthly) | Annual run-rate | Value range | Basis |
|---|---|---|---|---|
| 0 (today) | 0 | 0 | **≈€2–25k** on a marketplace; **≈€50–250k** at most to a strategic buyer (judgement) | Pre-revenue sales $500–25k (exitbid, L); strategic = their saved lean build, discounted |
| 500 | 52k CZK | **628k CZK (€26k)** | **≈0.9–1.8M CZK (€37–72k)** | 1.5–2.5× revenue or 2.2–3.5× SDE (Flippa H1 2026 2.62× profit average, M; Acquire mobile median 2.25× revenue, M/L) |
| 2,000 | 209k CZK | **2.51M CZK (€103k)** | **≈5–11M CZK (€0.2–0.45M)** | 2.0–2.5× revenue; top-quartile 5.46× profit gives the top |

Each 1,000 paying families adds roughly €50k a year of run-rate and €100–220k of sale value. Expect
a discount until 12 months of history and retention exist. To match the replacement cost by revenue
multiple needs roughly 4,000–15,000 paying families (feature-inventory report, estimate).

---

## 4. Competition (December 2026)

### 4.1 What changed since September

- **app2us Family** (Czech, built by lawyer-mediators) shows **$5.99/month, $59.99/year** on the US
  App Store (H), consistent with **149 Kč / 1,490 Kč** (M, unconfirmed on a Czech storefront).
  Android: ~100+ installs (M). It is CoPlanly's only Czech-language rival — and **its price is
  identical to the decided one.**
- **OurFamilyWizard** launched in France and Spain (April 2026, M) and owns Cozi.
- **TalkingParents** ended its free tier (30 March 2026, H); Play rating fell to **2.33★** (M).
  **AppClose** ended its free tier on 1 January 2026 and added an AI tone check (May 2026, H).
- Free and cheap entrants fill the gap: BestInterest (free tier), Copario (DE, free tier, from
  €4.99), WeParent (FI, €3.99, L).
- **Separating Better** (UK, free, publicly funded) closed on 20 March 2026 (H): a second warning,
  after Onward (2024), that a free app without revenue dies.
- **Custody X Change** added a **Family plan** that pays for both parents ($24/month, H).

### 4.2 Main competitors

CZK per **family** (two parents) per month. Per-parent products are doubled.

| App | Market | Unit | Price | CZK/month per family | Free tier / trial | CoPlanly vs it | Conf. |
|---|---|---|---|---|---|---|---|
| **app2us Family** | CZ | not found | 149 Kč/m, 1,490 Kč/y | **149** | none; 1-month trial | Ahead on features (school import, QR, child support, 5 languages, plan); **at par on price**; behind on iPhone presence | M |
| **CoParently.de** | DE | family | €4.99/m, €49.99/y | 122 | permanent free basic; 14-day trial | Ahead on features; behind on price and free tier | M |
| **Getrennt-Gemeinsam** | DE (Bavaria) | — | free | 0 | free, state-funded | Ahead on features; behind on price and endorsement | H |
| **Copario** | DE | not found | from €4.99 | ≥122 | free tier | not enough data | L–M |
| **2houses** | BE/EU | family | $169.99/y; $27.99/m in-app | 309 (yearly) / 611 (monthly) | 14-day trial | Ahead (CZ language, school import, deadlines); at par on unit | H |
| **AppClose** | US (EN/ES) | parent; non-payer goes read-only | $8.99/m in-app | 392 | none; 60-day trial | Ahead on unit, EU data, local features; behind on AI, calls, GPS, web, certification | H |
| **OurFamilyWizard** | US, UK, FR, ES | parent | $149.99–299.99/y | 545–1,091 | none | Ahead on price and locality; behind on court familiarity, AI, reach | M |
| **TalkingParents** | US | parent | $7–32/m | 305–1,396 | none since March 2026 | Ahead on price and features; behind on calls | H |
| **Custody X Change Family** | US | family | $24/m | 524 | not found | Ahead on price and locality | H |
| **WeParent** | FI | family | €3.99/m (L) or €10.99/m (older) | 97–268 | 7-day trial | not enough data | L |
| **Cozi Gold** (OFW) | general | household | $39/y | ~71 | free tier | Different category | M |

**Ahead**: requests with deadlines, CZ/SK payment QR, child-support log, Czech parenting plan,
school import, ICS feed, on-device OCR, several families per account, five CEE-relevant languages,
a verifiable export. **At par**: custody patterns and layers, swaps, expenses, records, vault,
journal, third-party access, the family billing unit. **Behind**: availability (no web app, iPhone
unpublished, no ratings), calls, GPS check-in, a live AI tone check, court familiarity of the
record, and an unconfirmed EU Firestore region.

### 4.3 Is 149 CZK right?

- **Yes, for Czechia — at the top of the band.** 149 CZK is 0.29 % of the average gross wage
  (51,966 CZK, ČSÚ Q2 2026, H), about half of 2houses, 38 % of AppClose for a pair and 11–27 % of
  OFW for a pair, and 22 % above CoParently.de.
- **It wins on features and the free core, not on price**: app2us charges exactly the same and has
  no free tier; CoPlanly keeps reading, the chat and answering free for ever.
- **The trial starts at pairing**, not at install — a real advantage worth saying in the listing.
  At 14 days it is the shortest common length (AppClose 60, TalkingParents 30, app2us one month).

**Risks the research raises against the decided price (not recommendations to change it):**

1. **The annual plan equals app2us's (1,490 CZK).** The monetization report argued for 1,290 CZK to
   pull families onto the annual plan (annual renews at 83 % vs 39 % monthly; 95 % of annual
   cancellers never return — 9to5Mac/RevenueCat, M). With 1,490, market it as "two months free".
2. **The free core is narrower than the playbook promised.** Creating and editing events, the
   schedule and expenses are paid after the trial. Free rivals exist in every neighbouring market.
   Watch store reviews for "I have to pay to add an event".
3. **Price increases are opt-in** on Play and need consent from Apple subscribers in AT, DE and PL
   (H). The launch price is the price you live with.
4. **Apple's CZK price points were not found**; check that 149 Kč exists in App Store Connect. Play
   allows any CZK price from 1.30 to 8,900 (M).

### 4.4 Prices outside Czechia

Rule kept from the decided CZ price: the year costs ten months. 149 CZK ≈ €6.12. The two reports
disagree for DACH (€4.99 vs €5.99); since DACH is marketed only after day 90 and a price cut is
easy while a rise is opt-in, the higher price is the safe placeholder.

| Market (VAT) | Monthly | Annual | Developer receives per month (monthly plan) | Note |
|---|---|---|---|---|
| CZ (21 %) | 149 CZK | 1,490 CZK | 104.67 CZK | decided |
| SK (23 %) | **€4.99** | **€49.99** | ≈€3.45 | no Slovak-language rival found; app ships Czech, not Slovak — needs a Slovak store listing |
| DE (19 %) | **€5.99** (research range €4.99–5.99) | **€59.99** | ≈€4.28 | CoParently.de €4.99 with free tier, Getrennt-Gemeinsam free; revisit at DACH entry |
| AT (20 %) | **€5.99** | **€59.99** | ≈€4.24 | best structured DACH channel (§7) |
| PL (23 %) | **24.99 PLN** (range 24.99–27.99) | **249.99 PLN** | ≈17.3 PLN | **no Polish UI or holiday table** — price it, don't market it |

### 4.5 Naming

No exact hit for "CoPlanly" (product, domain, trademark searches). Closest: **CoPlanning**, a small
US iPad app for Indiana parenting time — same category, one syllable apart; **CoPlanner**, Austrian
planning software since 1989 (classes 9 and 42). **Check EUIPO and ÚPV before the listing.** The
internal name `coparently` collides with **CoParently.de**, a direct DACH competitor: keep it out of
anything user-visible (Firebase project display name, OAuth consent screen, the `*.web.app` host) —
another reason for an own domain.

---

## 5. What is left before production

Legend: **●** blocks production; ○ strongly recommended; · nice to have.
Who: Code (a developer or agent session), Owner (console or decision), Lawyer, Device (a person
with a phone), Translator.

### 5.1 P0 — this week (each under an hour to check)

| # | Item | Who | Blocks |
|---|---|---|---|
| P0-1 | Are `sweepRequestClocks`, `onRequestClockWritten`, `backfillRequestClockSchedule` deployed? `firebase functions:list --project coparently-a39c9`. If not: rules → functions → backfill, and write it down. Without them testers get no deadline notices, no "No answer", no reminders — silently | Owner | ● |
| P0-2 | Where are Firestore and Storage? If in the US: a new EU project (weeks; every `*.web.app` URL changes) | Owner | ● |
| P0-3 | Main is red on infrastructure (Maven 429s, emulator, cancelled iPhone jobs); 1.6.4 and 1.6.5 were uploaded from a red main | Code | ● |
| P0-4 | Public repository with secret scanning, push protection and Dependabot security updates off | Owner | ● |
| P0-5 | `.firebaserc` alias `coparently-staging` points at production | Code | ○ |

### 5.2 Google Play — ordered checklist

**Code**

1. ● **Billing on Android** per the design: Play Billing Library 9.1.x, server entitlement, RTDN,
   paywall, Subscription screen, restore, comp list on the server. **4–6 weeks.** Ship to the closed
   track first.
2. ● **Security high findings** of the December 2026 audit, fixed and deployed (the details are
   kept out of this public repository until they are).
3. ● **Support e-mail** set in the build (Android and iPhone) — this brings back "Report message";
   make Unpair reachable from the chat (Play's UGC policy asks for reporting and blocking, H).
4. ● **Release discipline**: cache or mirror the Robolectric jars, release workflow refuses a red
   commit, protected `release` environment with a reviewer.
5. ○ **Minimum-version gate** (server-held) plus Play In-App Updates — so 1.6.x builds retire. 2–3 days.
6. ○ **Funnel**: server-side daily aggregate counts (accounts, invites, families, first records,
   trial ends, entitlements) plus client events for paywall and channels. 2–4 days. Without it no
   promotion decision in §7 can be made.
7. ○ **Medium security findings**: push payloads carry chat text and children's names (decision D-2
   first), offline caches survive sign-out, the redeem-guard race, real tester data in public docs
   (D-1), iPhone file protection.
8. ○ **App Check**, shipped unenforced; enforce only after the version gate. 3–5 days.
9. ○ **Re-shoot store screenshots** with the UI tour (the current set predates the November redesign).
10. ○ **Attribution code** for professionals and referrals (§7.4). A few days.
11. · Annual-renewal reminder 7 days ahead (cheap insurance for the EU Digital Fairness Act draft).
12. · `assetlinks.json` (needs the Play app-signing SHA-256), so `/pair/CODE` opens the app.

**Owner console**

1. ● **Legal form and D-U-N-S.** Decide company vs sole trader (a trader's name, address and phone
   are published on the listing). One D-U-N-S number (free, up to 30 days, H) serves both stores.
2. ● **Closed test**: 12 testers opted in for 14 consecutive days, then Google's review (~a week, L)
   — **only on a personal account**; an organisation account is exempt (H).
3. ● **Trader status (DSA)** — declare by **1 February 2027** (H).
4. ● **Payments profile, merchant account**, the `family` subscription (monthly, yearly base
   plans, no Play trial), license testers, Pub/Sub topic `play-billing`, API access for the
   functions' service account (design §12).
5. ● **Declarations**: Data safety, financial features ("none" is valid — decide about the payment
   QR), health apps (children's medical data), exact alarms (calendar reminders), content rating,
   target audience 18+, ads none. Product type **Service** (keeps the 14-day withdrawal right; CJEU
   C-234/25, H).
6. ● **Reviewer demo family**, already paired, with data (the UI-tour seed can make it).
7. ● **Security owner actions** (`docs/SECURITY-AUDIT-2026-10.md` §2): rotate the old OAuth client
   secret, revoke the old Gemini key, turn on secret scanning, scan the full history, protect the
   release secrets, rename the alias. Write each down.
8. ● **Support mailbox on an own domain**; the domain also hosts the policy pages and listings.
9. ● **Tax adviser** before the first payout (~45 days after the first sale): the B2B supply to
   Google Ireland under reverse charge probably makes a non-VAT payer an *identifikovaná osoba* (L).
10. ○ Monitoring and alerts (Crashlytics, Play vitals, function errors, a heartbeat on the
    5-minute sweep), budget alerts, Firestore PITR and daily backups with one restore drill, an
    `OPS-LOG.md`, a staging project. ~3 days.
11. ○ Google OAuth verification of the Calendar scope — or hide the import (§2.3).
12. ○ Seed the comp list on the server (never in the repository).
13. ○ Trademark check (EUIPO, ÚPV), §4.5.

**Lawyer**

1. ● Fill and sign off the privacy policy (22 placeholders), terms (15) and deletion page (4): the
   controller, address, company ID, Firestore region, dates; the subscription clause (auto-renewal,
   cancelling in Play, withdrawal, what stays free); the new processing (purchase records, comp list)
   in ROPA and DPIA.
2. ● Czech § 1830a Civil Code (withdrawal button, Act 159/2026 Sb., in force **1 January 2027**) —
   scope disputed; confirm Play's flow covers it.
3. ● Every legal sentence in marketing (the reform claims) before printing.
4. ○ A free plain copy of one's own data (GDPR Art. 15/20) when the court export is paid.
5. · German annual auto-renewal (§ 309 No. 9 BGB) — before DACH, not before launch.

**Device**

1. ● §2.1 upgrade over real data; §4.1 the minified build (REL-7).
2. ● The billing session: buy monthly, co-parent unlocks, switch to yearly, cancel, restore after
   reinstall, trial end.
3. ○ Pushes and exact reminders; payment QR in real bank apps (§3.25); dark cold start; TalkBack;
   Bakaláři on a live school (§3.18); the PDF export (§6); seasonal and per-child schedules
   (§3.11–3.13).
4. ● **Czech native-speaker review** (translator; ~17k English words per language): consents, export
   statement, plan disclaimer and the invitation first. German, Russian, Ukrainian before marketing
   in those languages.

**Release**: a tagged green commit; staged rollout 10 % → 50 % → 100 %; halt if crash-free users
fall below 99.5 % or anyone reports data loss.

### 5.3 Critical path (estimates)

| Track | Start | Ends |
|---|---|---|
| Company and D-U-N-S | this week | January |
| Legal documents with counsel | this week | mid-January |
| Closed test (personal account only) + Google's review | when 12 testers opt in | early January |
| Android billing and server entitlement | this week | mid to late January |
| **Android production, staged** | — | **late January – mid-February 2027** |
| iPhone (device, Apple org account, TestFlight, StoreKit, review) | after D-U-N-S | **March – April 2027** |

The Christmas holidays slow every outside party in this chain.

### 5.4 The App Store, in order

1. ● A physical iPhone (iOS 17+) — the owner has none; the notification extension, Universal Links,
   Sign in with Apple, StoreKit sandbox, widget and VoiceOver all need one.
2. ● Apple Developer Program as an organisation (D-U-N-S; a sole trader must enrol as an individual,
   H), Paid Apps agreement, banking, tax, Small Business Program (15 %), DSA trader status.
3. ● Console: App IDs for the app and both extensions; APNs key; release `GoogleService-Info.plist`;
   Apple Services ID and key in the functions' environment.
4. ● Sign in with Apple on in Release (guideline 4.8); privacy manifests for the app and both
   extensions (ITMS-91053, H); the App privacy label; export compliance key; stale values (support
   e-mail, verify URL, web client ID, version 1.1.0).
5. ● TestFlight pipeline (Xcode 26 / iOS 26 SDK since 28 April 2026, H); a Release archive must
   refuse to build without `GoogleService-Info.plist`; `aps-environment` = production.
6. ● The owner's device check of iPhone phases 3–4.
7. ● **StoreKit 2** with App Store Server Notifications v2 into the same entitlement — guideline
   3.1.3(b) lets an iPhone parent use an Android purchase only if the iPhone app also sells it (H).
   2–3 weeks after Android billing. Offer codes for the comp list. Keep Family Sharing off.
8. ○ Universal Links (AASA file, associated domains).
9. ● External TestFlight with the comp list; review notes with a demo account whose subscription
   has expired; age rating under the new 13+/16+/18+ tiers.
10. Submit.

---

## 6. Monetization

### 6.1 The decided model

| Rule | Decision |
|---|---|
| Price | 149 CZK/month or 1,490 CZK/year (year = ten months), VAT included |
| Unit | One subscription per payer, covering every family the payer is in; the other parent never pays |
| Trial | 14 days from pairing (family created); never restarted by re-pairing the same two people; no card, never converts by itself |
| A parent alone | Free, nothing counted |
| Always free | Reading everything; the whole chat; answering any request; withdrawing one's own; editing a child's and a pet's card; revoking access; the account; an ended family's export |
| Paid after the trial | Creating or changing events, the schedule, expenses; sending any request; the court export of a live family; ICS link; Google and school imports; vault uploads; journal; one's own plan answers; inviting a friend, professional or guest; AI assist |
| Testers | Comped for ever with their whole family; list on the server only, verified e-mail only |
| Platforms | Android at the first public release; iPhone sells through StoreKit before App Store submission |
| Verification | Own server (Cloud Functions in `europe-west3`), no RevenueCat |

The research supports the server-side choice: RevenueCat would be free below $2,500 monthly
revenue, then 1 % (H/M), but it is a US processor with no EU residency found, and the trial from
pairing, the comp list and the family unit would stay ours anyway. Re-weigh it only when the App
Store half is built.

### 6.2 Unit economics

| Per family | Monthly plan | Yearly plan |
|---|---|---|
| Price incl. 21 % VAT | 149.00 CZK | 1,490.00 CZK |
| Without VAT | 123.14 CZK | 1,231.40 CZK |
| Store fee 15 % (Play: 10 % service + 5 % billing in the EEA, H/M; Apple Small Business 15 %, H) | 18.47 CZK | 184.71 CZK |
| **Developer receives** | **104.67 CZK/month** (70.2 %) | **1,046.69 CZK/year = 87.22 CZK/month** |
| Cloud cost (estimate: Firestore reads at sync every 15 min plus listeners) | ≈1.3–2.3 CZK ($0.06–0.10) per family-month, under 2 % of net | |

Google and Apple determine, charge and pay EU VAT (H). Google pays monthly from about the 15th for
the previous month, so the first income lands ~45 days after the first sale. An annual payer is
worth 1,047 CZK a year against 1,256 CZK for a monthly payer who stays twelve months — which a
monthly payer rarely does (12-month retention of monthly plans: median **8 %**, annual **28 %**;
RevenueCat SOSA 2026, H/M).

### 6.3 Conversion assumptions and sources

| Benchmark | Value | Source |
|---|---|---|
| Trial-to-paid median by trial length | ≤4 days 25.5 %; 5–9 days 37.4 %; 17–32 days 42.5 % | RevenueCat 2026, H |
| Hard paywall vs freemium, download-to-paid at day 35 | 10.7 % vs 2.1 % | RevenueCat SOSA 2026, H |
| Trial without a card vs with a card | 18.2 % vs 48.8 % trial-to-paid (SaaS, not apps) | FirstPageSage via Adapty, M |
| Freemium utility conversion (playbook) | 3–5 % | `LAUNCH-PLAYBOOK.md` §4.7, assumption |
| Productivity / lifestyle category medians | not found | — |
| Central European price elasticity | not found | — |

CoPlanly's case sits between the benchmarks: a card-less trial that falls back to a free core, but
on an unusually qualified cohort (**paired** families). **Planning range: 8–20 % of paired families
pay within 60 days of the trial's end; base case 12 %** (monetization report). The go-to-market
model uses **15 %** (range 8–25 %). Neither is a measurement: the first real figure arrives two to
three weeks after launch, when the first trial cohort reaches day 14.

### 6.4 Revenue against running costs

Assumptions (monetization report): paying families split 65 % monthly, 35 % yearly at 1,490 →
average **98.57 CZK net per family-month** (1,183 CZK/year). Costs are estimates.

| | 100 paying families | 500 | 2,000 |
|---|---|---|---|
| Consumer spend incl. VAT per year | 168k CZK | 842k CZK | 3.37M CZK |
| **Net revenue per year** | **118k CZK (€4.8k)** | **591k CZK (€24.2k)** | **2.37M CZK (€97k)** |
| Apple Developer Program | 2.1k | 2.1k | 2.1k |
| Firebase and Google Cloud | 3–8k | 13–38k | 50–150k |
| Accounting | 18–36k | 18–36k | 40–80k |
| Lawyer upkeep | 10–20k | 10–20k | 15–30k |
| Domain, e-mail, devices, insurance | 10–20k | 10–20k | 15–30k |
| **Recurring costs** | **≈45–85k** | **≈55–115k** | **≈120–290k** |
| **Net after costs** | ≈35–75k | ≈475–535k | ≈2.07–2.24M |
| One-off: lawyer's launch review | 30–60k | — | — |

**Break-even** (monetization report): running costs alone **≈55–90 paying families**; year one
with the lawyer **≈80–130**; a modest owner's income of 60k CZK a month (before tax and insurance)
**≈700–750**. Adding marketing (arithmetic on the figures above): the ~20k CZK/month tier needs
≈275 paying families, the ~100k CZK/month tier ≈1,100.

**What the funnel must do.** With an average paid life of about 10 months (L), holding 500 paying
families needs about **50 new payers a month — about 420 new paired families a month at 12 %**;
2,000 paying families need about 1,700 paired families a month. Czechia sees an estimated
**22–25k newly separating families with minors a year** (12.5k divorces with minor children in
2025, ČSÚ H, plus a similar unmarried inflow, M) and Slovakia ~7–9k (estimate). So **500 is
realistic in CZ+SK; 2,000 is a stretch** without DACH — the playbook's "a good side business, not a
company" still holds.

### 6.5 Risks

1. **Parity with app2us** on monthly and annual price (§4.3). The free core and features must carry
   the difference.
2. **The trial may be too short.** 14 days can end before the first swap or settle-up; benchmarks
   favour 17–32 days. Measure trial-to-paid by cohort before touching it.
3. **The paywall gates the professional channel.** Inviting a professional is paid after the trial,
   and the design has no promo codes — yet mediators are the main channel (§7). Professional access
   *requested by the professional* should stay free for the family; decide how referred families
   are attributed (§7.4).
4. **Inviting a child's guest (a babysitter who needs the allergies) is paid** while the child's
   card is free. The feature report suggests making the invitation free too — the owner's call.
5. **The free core is narrower than the playbook's**; the one-pager's "kalendář a péče, bez
   omezení" is now false and must not be printed (§7.6).
6. **iPhone review**: gating with nothing to buy is a 3.1.1/3.1.3(b) risk; the decided order (StoreKit
   before submission) avoids it. A server-run trial before an in-app purchase has anecdotal
   rejections (L): explain it in the review notes.
7. **Regulation**: Czech § 1830a from 1 January 2027; the EU Digital Fairness Act *proposal* (11
   November 2026, not law) asks for a reminder before a trial ends and express consent before it
   converts — the design already never converts automatically.
8. **AI cost** if AI assist is switched on without caps (§2.3).
9. **Tax** (identifikovaná osoba) and the first payout delay of ~45 days.
10. **Single developer, public code**: bus factor and no exclusivity (§3.3).

---

## 7. Promotion

### 7.1 Positioning

**One calendar for the children's two homes, in the language Czech courts now use — and the other
parent is never cut off.** Since 1 January 2026 a court sets each parent's scope of care in days;
CoPlanly stores exactly that, changes it only by agreement, and keeps a record a court can check.
Either parent can pay for the whole family; reading, the chat and answering stay free for ever.

Honest price line for every listing, leaflet and FAQ (go-to-market report):
*„14 dní zdarma od propojení, poté 149 Kč měsíčně za celou rodinu; číst, psát si a odpovídat
druhému rodiči můžete vždy zdarma."*

Proof points, in order: requests that never hang; custody as the court decided it; a verifiable
record; the Czech parenting plan; school events from Bakaláři and EduPage; payment QR for Czech and
Slovak banks; five languages incl. Ukrainian; data in the EU (**only after P0-2 confirms it**).

### 7.2 Channels, ranked

| Rank | Channel | Size (where found) | Cost | Approach |
|---|---|---|---|---|
| 1 | **Registered mediators (CZ)** | ~309 active, 153 in Prague (M); family subset **not found** — filter the register by hand | time, printing | Call ~50 family mediators; 30-min demo "the 2026 scope of care in a calendar"; free professional account, a personal code, A4 one-pager and 50 QR leaflets. Court-ordered first meetings pay 1,000 CZK/h since 1 January 2026 (H) |
| 2 | **The co-parent invitation** | every pair = two installs | engineering | Activation, not virality. Target ≥55 % send, ≥60 % become a pair |
| 3 | **Court-linked parent programmes, Cochem working groups** | "almost all district courts" apply Cochem practice (epravo, M) | meetings | Sdílené rodičovství, Servis rodiny, Rozchodem rodina nekončí — offer the code and a "plan to calendar" exercise. Courts will not endorse an app; programmes can |
| 4 | **NGOs, both camps, same message** | Unie otců, Liga otevřených mužů, Klub svobodných matek (~20.9k FB followers), SK groups | e-mails, webinar | Neutral: "colours are people, not roles" |
| 5 | **PR on the reform** | Seznam Zprávy, Advokátní deník, epravo, ČT24, podcasts | time; a lawyer's check | Angles in §7.3 |
| 6 | **SEO content** | volumes **not found** — check Sklik and Keyword Planner | time | "střídavá péče po novele 2026", "rodičovský plán vzor", "rozvrh péče 2-2-3", "rozsah péče soud", "předávání dítěte" |
| 7 | **ASO** | — | free | Title `CoPlanly – kalendář pro rodiče` (30 chars); Slovak listing; keywords in §7.3 of the GTM report |
| 8 | **Communities** | eMimino ~985k organic visits/month (L), Modrý koník (SK) | time | Answer as a disclosed founder, never ads |
| 9 | **Ukrainian families in CZ** | 80,793 Ukrainian children in Czech schools (H) | time | Ukrainian-language community media; lead with Ukrainian, not Russian; many are separated by war, not divorce |
| 10 | **OSPOD** | ~205 offices (L) | slow | Leaflet in waiting rooms via a friendly mediator; never an endorsement |
| 11 | Micro-creators (5–30k followers) | **not found** — manual search | per post | Only in the paid tiers |
| 12 | **Paid social** (Meta) | CPM ≈ $5.70 in CZ (M) | money | A measured experiment, not the engine (§7.5) |
| 13 | Paid search | CPCs **not found** | money | Last; brand defence only |
| — | Cafeterias (Benefit Plus etc.) | — | — | Not tax-free (§ 6(9)(d) ZDP covers recreation, culture, sport, health, education, M); post-90-day experiment at most |
| Later | **Austria** | mandatory parent counselling before a consensual divorce with minors, public counsellor list, ~400 centres (H) | — | First DACH market |
| Later | Germany, Poland | 65.7k divorces with minors (DE 2024, H); ~33k (PL, L–M) | — | DE second (cheaper and free incumbents); PL only after Polish ships |

**Never pay a mediator or a court per referral** — ethically toxic and legally implausible.

### 7.3 PR angles, ranked

1. "A year since the reform: courts set the scope of care in days. Here is a calendar that speaks
   that language." (zákon 268/2025 Sb., H; have a lawyer check every legal sentence.)
2. "The other parent never pays; answering is always free" — the anti-read-only story.
3. "An export a court can verify, without taking sides" — *a record of what the parents wrote, not
   of what happened.*
4. Data in the EU, OCR and dictation on the phone — **after P0-2**.
5. Five languages: Ukrainian families in Czechia.
6. The parenting plan as a mediator's tool.

Note the timing: production lands after the reform's first anniversary (1 January 2027). Use the
anniversary for pre-launch professional outreach; the "first year of the reform" angle still holds
for a January–February launch release.

### 7.4 The one feature promotion needs: an attribution code

The design rules out store promo codes, and inviting a professional is paid. Without a code the
professional channel **cannot be measured at all**. Recommended (go-to-market report): a server-side
code — a field on the family's entitlement document plus a redemption — that **records the source**
(mediator, NGO, referral). Whether it also lengthens the trial (e.g. to 30 days for referred
families) is the owner's decision: the decided trial is 14 days, and a longer one for referred
families is an addition, not a change to it.

### 7.5 90-day calendar

Day 0 = the production release (estimate: late January – mid-February 2027).

| Weeks | Tier 0 (time only) | + Tier 1 (~20k CZK/month) | + Tier 2 (~100k CZK/month) |
|---|---|---|---|
| −8 … −1 (now → launch) | Rewrite the listing and one-pager to the decided free/paid line; Slovak listing; funnel counters; attribution code; list 60 targets (~40 mediators CZ+SK from the register, 10 NGOs and programmes, 10 journalists and podcasts); press kit with a lawyer's check; ask testers for honest reviews on day 0 | Print one-pagers and leaflets | Brief a PR agency; hire a part-time professional-outreach person |
| 1–4 | Press release; 6 SEO articles; 20 mediator calls → 10 demos; 3 NGO newsletters; disclosed forum answers; **daily funnel review** | — | Meta and Google campaigns start with 2–3 creatives |
| 5–8 | Webinar "Rozsah péče v kalendáři" for mediators, OSPOD, counsellors; AMČR and AMRP seminars; Slovak push (mediators, Tatra banka content page, SK NGOs) | Meta test: 2 creatives × 2 audiences, 7-day reads; 2–3 micro-creator posts | Conference stands; creators at scale |
| 9–13 | Double what has the lowest cost per pair; **first cohort read (trial-to-paid)**; DACH prep (German ASO, the Austrian counsellor list); decide on Polish localisation | Keep only channels under 200 CZK per pair | Raise or cut spend against the gates below |

**Expected outcomes at day 90** (go-to-market model; assumptions: ~1,000 organic first-parent
installs from PR, ASO and SEO starting at zero; install-to-pair 20 % organic, 12 % paid, 45 %
professional-referred; trial-to-paid 15 %, range 8–25 %):

| Tier | Spend over 90 days | Pairs | Total installs | Paying families at day 90 | Gross MRR at day 90 | Cash per pair |
|---|---|---|---|---|---|---|
| 0 CZK | 0 | ~240 | ~1,300 | **~25–35** (15–50) | ~4–5k CZK | 0 |
| ~20k CZK/month | 60k | ~380 | ~2,400 | **~40–55** | ~6–8k CZK | ~160 CZK |
| ~100k CZK/month | 300k | ~1,200 | ~7,900 | **~110–150** | ~16–22k CZK | ~250 CZK |

**Every tier loses money on day-90 revenue.** Each tier exists to answer one question: can the unit
economics work? Paid social pays back only if trial-to-paid is ≥ 30 % or the cost per pair is
≤ ~150 CZK (net LTV ≈ 840 CZK × 15 % ≈ 125 CZK per pair, estimate). Cold Meta is modelled at
≈300–450 CZK per paired family; the professional channel at ≈20–80 CZK in cash.

**Gates.** Tier 0 → 1 when the pair rate is ≥ 25 % and both parents are active on day 14 in ≥ 55 %
of ≥ 100 pairs. Tier 1 → 2 only after a measured trial-to-paid ≥ 20 % on ≥ 150 trial ends and a
paid cost per pair ≤ 200 CZK. DACH only after Czech and Slovak retention holds for two consecutive
months — Austria first, Germany second.

### 7.6 KPIs and targets (weekly, from the server counters)

| Funnel step | Target to justify more spend |
|---|---|
| Install → sign-up | ≥ 60 % |
| Sign-up → invitation sent | ≥ 55 % (professional-referred ≥ 75 %) |
| Invitation → pair within 7 days | ≥ 60 % |
| Pair → both parents active on day 14 | ≥ 60 % |
| Trial end → paid | **≥ 20 %**; scale paid only at ≥ 30 % or cost per pair ≤ 150 CZK |
| Monthly churn of paying families | ≤ 10 % |
| K-factor (outside families per paired family per 90 days, the co-parent invite excluded) | ≥ 0.10; ≥ 0.2 excellent |
| Professional channel | ≥ 15 active recommenders, ≥ 1.5 activated pairs per recommender per month |
| Cost per paying family (paid channels) | ≤ 700 CZK (≈ 8 months' net) |
| Operations | crash-free users ≥ 99.5 %; every review and support message answered within 48 h |

The pair rate decides everything after it.

### 7.7 What never to say

- **Never "gather evidence against your ex"** or "win custody". Say "a record of what the parents
  wrote, not of what happened".
- **Never imply the app takes a side**; never "Mom" or "Dad" — colours are people, not roles.
- **Never "free calendar" or "kalendář a péče bez omezení"** — creating events is paid after the
  trial. Use the honest price line in §7.1.
- **Never "Free trial" as a product name**, and never lead the annual plan with its monthly cost
  (Play policy, H). Always say it renews automatically and how to cancel.
- **Never "data in the EU"** until the Firestore location is confirmed (P0-2).
- **Never "certified", "court-approved" or "official"** — the record is verifiable, not certified;
  the parenting plan is the project's own wording, not the Ministry's form.
- **Never "end-to-end encrypted"** — it is encryption at rest on the phone plus Google's server-side
  encryption.
- **Never call the tone hint "AI" or emotion detection.**
- **Never "anonymous" telemetry** — it carries a pseudonymous installation identifier.
- **Never claim Slovak or Polish language support** — the app ships en, cs, de, ru, uk.
- **Never a score between the parents** (days or nights per parent, punctuality league tables).
- **Never a real family's data in a screenshot**; seed a demo account.
- **Never promote AI assist, the journal or the fairness card** at launch.

---

## 8. The next 30 days (owner)

1. **Check P0-1 and P0-2 today**: are the request-clock functions deployed (if not, deploy rules →
   functions → backfill), and where Firestore and Storage live. Start `docs/OPS-LOG.md` with both.
2. **Lock the repository down**: secret scanning, push protection, validity checks, Dependabot
   security updates; scan the full history; rotate the old OAuth client secret and revoke the old
   Gemini key; move release secrets to a protected environment. Write each down.
3. **Decide the legal form** (company vs sole trader whose address is published) and **apply for
   the D-U-N-S number** the same day. It sets the whole calendar and serves both stores.
4. **Engage a lawyer** for the policy, terms (with the subscription clause), deletion page, DPIA
   and the § 1830a question; **and a tax adviser** for VAT registration status and income tax.
5. **Authorise the billing build** (4–6 weeks) against the design, with Play Billing Library 9.1.x
   and the product classified as a Service. Set up the payments profile, merchant account, the
   `family` subscription, RTDN and API access in parallel.
6. **Fix the two high security findings** and decide D-1 (tester data in public docs — remove it)
   and D-2 (what a push may say).
7. **Choose the closed-test route**: recruit 12 testers for 14 days now (personal account), or wait
   for the organisation account. Do not lose both weeks.
8. **Register an own domain** and a support mailbox; set the support e-mail in both builds.
9. **Declare trader status** as soon as the entity is decided — the deadline is 1 February 2027.
10. **Set up monitoring, budget alerts, PITR and daily backups**; run one restore drill.
11. **Decide three open product calls**: the attribution code (§7.4), whether a child's guest
    invitation is free (§6.5 risk 4), and whether the Google Calendar import ships before Google's
    verification (else hide it).
12. **Commission the Czech native-speaker review** and re-shoot the store screenshots from the UI
    tour.
13. **Rewrite the listing and the professional one-pager** to the decided free/paid line;
    `LAUNCH-PLAYBOOK.md` §3.3, §3.4, §4.3 and §4.4 still describe the August free tier and price
    band and need updating.
14. **Open the mediator register** on a machine, filter family mediators, and build the 60-target
    list; book the first 10 demos for January.
15. **Run the trademark check** (EUIPO, ÚPV) for "CoPlanly".
16. **Buy an iPhone** (iOS 17+), so the App Store track can start when the D-U-N-S number arrives.

---

## Sources

The six reports this document is built from hold every URL with its confidence; the main ones:

- Google Play: closed testing and organisation accounts
  https://support.google.com/googleplay/android-developer/answer/14151465 (H); D-U-N-S
  https://support.google.com/googleplay/android-developer/answer/13628312 (H); trader status
  https://support.google.com/googleplay/android-developer/answer/17594752 (H); fees
  https://android-developers.googleblog.com/2026/03/a-new-era-for-choice-and-openness.html and
  https://support.google.com/googleplay/android-developer/answer/112622 (H/M); VAT
  https://support.google.com/paymentscenter/answer/7158952 (H); payouts
  https://support.google.com/paymentscenter/answer/7159355 (H); subscription policy
  https://support.google.com/googleplay/android-developer/answer/9900533 (H); OAuth testing limits
  https://support.google.com/cloud/answer/15549945 (H).
- Apple: EU terms https://www.apple.com/newsroom/2026/08/apple-announces-changes-for-apps-in-the-european-union/ (H);
  Small Business Program https://developer.apple.com/app-store/small-business-program/ (H);
  guidelines https://developer.apple.com/app-store/review/guidelines/ (H); privacy manifest
  https://kotlinlang.org/docs/multiplatform/multiplatform-privacy-manifest.html (H/M).
- Law: CJEU C-234/25 https://curia.europa.eu/site/upload/docs/application/pdf/2026-07/cp260097en.pdf (H);
  Act 159/2026 Sb. https://www.epravo.cz/top/clanky/tlacitkovy-zakon-2026-novinky-pro-eshopy-a-online-podnikatele-121632.html (H/M);
  Digital Fairness Act proposal https://commission.europa.eu/news-and-media/news/making-your-online-experience-fairer-2026-11-11_en (H).
- Benchmarks: https://www.revenuecat.com/blog/growth/free-trial-length (H);
  https://www.revenuecat.com/blog/growth/subscription-app-trends-benchmarks-2026 (H);
  https://www.revenuecat.com/sosa-2026-insights-part-2 (H/M);
  https://adapty.io/blog/trial-conversion-rates-for-in-app-subscriptions/ (M).
- Competitors: https://apps.apple.com/app/id6752709505 (app2us, H); https://www.2houses.com/en/pricing (H);
  https://support.appclose.com/hc/en-us/articles/45803225192091 (H);
  https://support.talkingparents.com/hc/en-us/articles/32745147514263-Pricing-and-Plans (H);
  https://www.ourfamilywizard.com/plans-and-pricing (M); https://app.custodyxchange.com/pricing-parents (H);
  https://www.oneplusone.org.uk/post/separating-better-app-to-close (H).
- Market: ČSÚ https://csu.gov.cz/rychle-informace/pohyb-obyvatelstva-rok-2025 (H) and
  https://csu.gov.cz/rychle-informace/prumerne-mzdy-2-ctvrtleti-2026 (H); MŠMT
  https://edu.gov.cz/wp-content/uploads/2026/06/infografika-Ukrajinci-jaro-2026-1.pdf (H); mediator fee
  https://mediace.justice.cz/wp-content/uploads/2025/12/Sdeleni-k-navyseni-odmeny-zapsaneho-mediatora.pdf (H);
  Austrian counselling https://www.bundeskanzleramt.gv.at/agenda/familie/begleitung-beratung-hilfe/trennung-und-scheidung/beratung-einvernehmliche-scheidung.html (H);
  Meta CPM https://lebesgue.io/facebook-ads/facebook-cpm-by-country (M).
- Valuation: https://flippa.com/blog/digital-business-valuation-multiples/ (M);
  https://bigideasdb.com/state-of-saas-acquisitions-2026 (M/L);
  https://exitbid.io/blog/where-to-sell-a-pre-revenue-project (L); https://clutch.co/cz/app-developers/prague (M);
  https://www.cnb.cz/en/index.html (H).

Repository documents: `docs/superpowers/specs/2026-12-03-family-subscription-design.md`,
`docs/ROADMAP.md` (MON-1, MON-2, MON-9, MON-11), `docs/LAUNCH-PLAYBOOK.md`,
`docs/RELEASE-STATUS-2026-10-23.md`, `docs/SECURITY-AUDIT-2026-10.md`,
`docs/legal/LEGAL-REVIEW-2026-09.md`, `docs/DEVICE-CHECKLIST.md`.
