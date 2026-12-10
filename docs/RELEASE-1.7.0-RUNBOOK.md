# Release 1.7.0 (122): closed test on Google Play, with the subscription and the assistant

The owner's runbook for 16 December 2026. Every step names who does it and what proves it worked.
Steps 1–4 can be done today; 5–9 on the release day, in this order. Nothing here is run by CI.

Project: Firebase `coparently-a39c9`, region `europe-west3`, package `app.coplanly`.

## 0. Before anything: what this release is

- A **closed test** track on Google Play. A personal developer account cannot go to production
  until 12 testers have been opted in for 14 days in a row; that clock starts with this upload.
  Moving the app to Alamar P.M., s.r.o.'s organisation account (D-U-N-S, Google's verification)
  is its own step and lifts that rule.
- **The first upload makes `app.coplanly` permanent.** It is the id the code already uses.
- Billing and the assistant are **on** in this build (`-PCOPLANLY_BILLING=true`,
  `-PCOPLANLY_AI_ASSIST_ENABLED=true`), so the server sides below must be live before testers
  install it, or they see a paywall that cannot sell and a tab that answers with an error.

## 1. Legal pages (today)

1. Ask counsel to sign off `docs/legal/TERMS-OF-SERVICE.md`, its Czech text
   `TERMS-OF-SERVICE.cs.md` and `PRIVACY-POLICY.md` (their DRAFT boxes list the questions).
2. Fill in `{{AI_PROVIDER_RETENTION}}` in the privacy policy (step 3.4 says what to read in the
   Vertex AI console) and P15 in `RECORDS-OF-PROCESSING.md`.
3. Delete the DRAFT boxes, then regenerate the pages:

   ```bash
   npx marked docs/legal/PRIVACY-POLICY.md     | node tools/wrap-legal-page.js privacy  > web/privacy/index.html
   npx marked docs/legal/TERMS-OF-SERVICE.md   | node tools/wrap-legal-page.js terms    > web/terms/index.html
   npx marked docs/legal/TERMS-OF-SERVICE.cs.md | node tools/wrap-legal-page.js terms-cs > web/terms/cs/index.html
   ```

   A page that still shows a "Draft" banner has a placeholder left.
4. Record the October 2026 leak's assessment and the decision on notifying ÚOOÚ in
   `docs/legal/incidents/2026-10-cross-family-leak.md` (DPIA R20).

## 2. Google Play Console (today)

1. **Payments profile and merchant account**, with the Czech tax details (Alamar's IČO and DIČ).
2. **Create the app** `CoPlanly` (app, free to download, with in-app purchases), default language
   Czech or English.
3. **Monetize → Subscriptions**: product **`family`**, base plans **`monthly`** (CZK 149,
   auto-renewing, 1 month) and **`yearly`** (CZK 1,490, auto-renewing, 1 year). No free-trial offer
   in Play: the 30 days free are the app's own and need no card.
4. **Setup → License testing**: add every tester's Google account, so their purchases are test
   purchases (a monthly test subscription renews every 5 minutes).
5. **Setup → API access**: link the Google Cloud project `coparently-a39c9`, and give the service
   account `coparently-a39c9@appspot.gserviceaccount.com` the permissions **View financial data**
   and **Manage orders and subscriptions** (the server reads purchases, acknowledges them, and
   revokes one when a parent withdraws within 14 days).
6. **Monetization setup → Real-time developer notifications**: topic
   `projects/coparently-a39c9/topics/play-billing` (created in 3.1), then **Send test
   notification**; the function log shows `onPlayBillingNotification: test`.
7. **App content**:
   - Privacy policy: `https://coparently-a39c9.web.app/privacy/`.
   - Data safety: answer from `docs/legal/DATA-SAFETY.md`.
   - Target audience: 18 and over. Content rating questionnaire. Ads: none.
   - Exact alarms: declare `USE_EXACT_ALARM` as a calendar that shows event reminders.
   - **App access**: give the reviewers a test account (email and password) that is already
     paired with a second test account, with a note that the second parent is needed to see most
     screens. Without it the review is often refused.
8. **Store listing**: short and full description (mention the assistant and that the family
   subscription is CZK 149 a month after 30 free days), screenshots (the UI tour's
   `light-en-100` set is made for this), icon and feature graphic (`tools/brand/`), contact email
   coplanly@gmail.com.
9. **Testing → Closed testing**: create a track, add the testers (an email list or a Google
   Group) and the countries (Czechia, Slovakia, Germany, Austria at least).

## 3. Google Cloud and Vertex AI (today)

```bash
gcloud config set project coparently-a39c9
gcloud services enable aiplatform.googleapis.com pubsub.googleapis.com androidpublisher.googleapis.com
gcloud pubsub topics create play-billing
gcloud pubsub topics add-iam-policy-binding play-billing \
  --member=serviceAccount:google-play-developer-notifications@system.gserviceaccount.com \
  --role=roles/pubsub.publisher
gcloud projects add-iam-policy-binding coparently-a39c9 \
  --member=serviceAccount:coparently-a39c9@appspot.gserviceaccount.com \
  --role=roles/aiplatform.user
```

1. The commands above: APIs, the `play-billing` topic Play publishes to, and the functions'
   right to call Vertex AI.
2. **Vertex AI → Model Garden**: enable a **Claude Haiku** model and **Claude Sonnet 5.5**,
   accepting Anthropic's terms there. Note the exact model ids Model Garden shows.
3. In Model Garden's sample request, check the address for the `eu` multi-region: it must be
   `aiplatform.eu.rep.googleapis.com`, which the server calls. If Model Garden shows another one,
   stop and tell me before step 5.
4. **Vertex AI → data governance**: read whether prompts are cached or logged for abuse
   monitoring, and request zero data retention if the project is eligible. That answer is the
   `{{AI_PROVIDER_RETENTION}}` text of step 1.2.

## 4. Server settings (today)

Add to `functions/.env` (never committed; see `functions/.env.example`):

```bash
AI_ENABLED=true
AI_MODEL=<the Haiku id from 3.2>
AI_AGENT_MODEL=claude-sonnet-5-5
AI_VERTEX_REGION=eu
# BILLING_ENABLED stays unset until step 6
```

Seed the testers' free access from a file **outside the repository** (one email per line):

```bash
gcloud auth application-default login
node tools/billing/seed-comps.js --project coparently-a39c9 --file ~/coplanly-comps.txt --dry-run
node tools/billing/seed-comps.js --project coparently-a39c9 --file ~/coplanly-comps.txt
```

## 5. Deploy (release day, first)

```bash
cd functions && npm ci && npm test && cd ..
firebase deploy --project coparently-a39c9 --only firestore:rules,firestore:indexes,storage
firebase deploy --project coparently-a39c9 --only functions
firebase deploy --project coparently-a39c9 --only hosting
```

Check:

- `https://coparently-a39c9.web.app/terms/`, `/terms/cs/` and `/privacy/` open, with no "Draft"
  banner.
- In the Functions list, `withdrawPlaySubscription`, `verifyPlaySubscription`, `aiAgent` and
  `onPlayBillingNotification` exist in `europe-west3`.
- Sign in to a consented test account in a debug build and ask the assistant one question: an
  answer, not `ai-disabled` (the log line `aiAssist misconfigured: …` says why if it is).

## 6. Switch billing on (release day)

1. Add `BILLING_ENABLED=true` to `functions/.env` and deploy the functions again:
   `firebase deploy --project coparently-a39c9 --only functions`.
2. As an operator (your uid in `BACKFILL_ADMIN_UIDS`), call the callable `backfillFamilyBilling`
   (from the Firebase console's functions shell or a signed-in script, as the other backfills in
   `functions/README.md`). Its summary counts the families it wrote.
3. In Firestore, check that each tester's family's `family_billing` document reads
   `comped: true`, and a new pair gets `trialEndsAt` 30 days on.

## 7. Build the bundle (release day)

On the machine that holds the upload key, with `app/google-services.json` in place (a signed
release refuses to build without it). The four signing values go in `~/.gradle/gradle.properties`
or the environment, never in the repository:

```properties
COPLANLY_RELEASE_STORE_FILE=/path/to/upload-keystore.jks
COPLANLY_RELEASE_STORE_PASSWORD=…
COPLANLY_RELEASE_KEY_ALIAS=…
COPLANLY_RELEASE_KEY_PASSWORD=…
```

```bash
git switch main && git pull
./gradlew clean :app:bundleRelease \
  -PCOPLANLY_VERSION_CODE=122 \
  -PCOPLANLY_BILLING=true \
  -PCOPLANLY_AI_ASSIST_ENABLED=true
```

The bundle is `app/build/outputs/bundle/release/app-release.aab`. Optional check before uploading:
`bundletool build-apks --bundle=app/build/outputs/bundle/release/app-release.aab --output=/tmp/c.apks --mode=universal`,
then install `universal.apk` from it on a phone and open the app once.

## 8. Upload (release day)

1. Closed testing track → Create release → upload `app-release.aab`. The first upload asks to
   enrol in Play App Signing: accept (Google keeps the app signing key; yours is the upload key).
2. Release name `1.7.0 (122)`; release notes in Czech and English (what is new since the testers'
   last build: the assistant, events that wait for the other parent's answer, custom repeats,
   reminders that say what to bring, the subscription with 30 days free).
3. Send for review. A first review can take a few days; nothing else is to be done meanwhile.

## 9. When testers have it

Both phones of every pair update to 1.7.0 (an older build reads a shared event differently).
Then run, with a license tester:

- `docs/DEVICE-CHECKLIST.md` §3.50 — the trial, a purchase, restore, the testers' free access.
- §3.52 — accepting the terms, the "start at once" tick, and a withdrawal with its refund.
- The assistant: "Who were the children with last Christmas?", "Find a day I could swap next
  month" (it opens the swap in the calendar, unsent), and the daily limit of 10.
