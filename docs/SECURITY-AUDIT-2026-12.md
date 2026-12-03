# Security and data-leak audit — December 2026

Done on 3 December 2026, against `main` at `d16f34e9`. It follows the October audit
(`SECURITY-AUDIT-2026-10.md`), whose rules still hold, and asks the same question of what has been
built since: the iPhone app, EduPage, Sign in with Apple, the server's request clocks and
reminders, settle-up payments and child support. **Can anybody read or change a family's data who
should not?**

Eight reviews ran side by side, each tracing code rather than guessing, and each finding was then
checked against the code by a second pass that confirmed, downgraded or dropped it:

1. secrets, in the working tree and in the full git history;
2. `firestore.rules` and `storage.rules`;
3. `functions/`;
4. privacy: what the documents say against what the code does;
5. the Android client;
6. the iPhone app, its notification extension and its widget;
7. `web/` and Hosting;
8. CI, release and dependencies.

**Verdict.** No finding lets a stranger read a family's records. The rules held against every
direct read and query the reviews tried. Nothing mints a download URL. The full history holds
no live secret.

One finding was **High**: a way to make an invitation look as if it came from somebody else.
It is fixed here (§1), together with every Medium finding a code change can close. What
remains is in three groups:

- low-severity hardening (§4);
- two decisions for the owner (§5), both carried over from October;
- actions only the owner can take in a console or in GitHub's settings (§2).

## 1. Fixed in this change

| Finding | Severity | What | Fix |
|---|---|---|---|
| RULES-1, ANDROID-1 | **High** | **An invitation could still name a sender it did not come from.** October's F-2 compared the sender's address with the caller's sign-in address, but an e-mail/password account's address is never verified. An invitation addressed to an e-mail was also listed on the addressee's pairing screen and could be accepted with one tap, without the preview that names the inviter. | `firestore.rules`: a non-blank `fromUserEmail` must be the caller's **verified** address, and `toEmail` must be blank. Every client writes both blank. The pairing screen lists no invitations addressed to an e-mail, and `IncomingInviteCard` is deleted. A code, redeemed through the preview, is the only way an invitation travels. Tests in `firestore-tests/rules/invitations.test.js`. |
| FN-1 | Medium | **The redeem guard counted after it checked.** October's limit on wrong invitation codes (F-1) read the count, ran the redeem, then wrote the count. Calls in parallel could all pass the check. | `functions/redeem-guard.js`: each redeem reserves its attempt in a transaction before it runs and settles it after. A reservation that cannot be written refuses (`unavailable`, `busy`). A settle that fails leaves the attempt counted. Tests in `functions/test/redeem-guard.test.js`, including a burst of three times the limit. |
| RULES-2 | Medium | **A message's time bound applied only to numbers.** October's bound on `timestamp` was skipped for any other type, so a message could still be dated where it does not belong in the record the export prints. | A new message must carry a numeric `timestamp` inside the bound. The app has written a number since schema 13. Tests in `conversations-messages.test.js`. |
| RULES-3 | Medium | **A parent could record a decision the co-parent never made** on a custody or split proposal, or credit a proposal to the co-parent. | `custodyProposalTruthful` and `splitDecisionTruthful`: a proposal written or changed names its writer. A recorded decision is the writer's answer to the other parent's proposal as it stood, and clears it. Tests in `custody-models.test.js` and `family-settings.test.js`. |
| RULES-4 | Medium | **Either parent could delete the shared custody schedule or the split agreement** and write their own in its place. | `allow delete: if false` on `custody_models` and `family_settings`. No client deletes either. Tested. |
| RULES-5 | Low | **A client could create documents under the ids the server reserves for its own writes**, in `notification_queue` and `messages`. | Ids starting `srv_` are refused to clients in both collections. Tested. |
| WEB-1 | Low | **Hosting set no security headers** except a referrer policy on `/pair/`. | `firebase.json` sets the following on every path: a Content-Security-Policy (`default-src 'none'`, inline scripts by SHA-256 only, the Functions region as the one address a page may call, `frame-ancestors 'none'`), `X-Frame-Options`, `nosniff`, `Referrer-Policy: no-referrer`, a `Permissions-Policy` and COOP. `tools/test/web-headers.test.js` fails when an inline script's hash is missing, and the `web` job serves the pages under these headers. |
| WEB-3, FN-3 | Low | **`verifyExport`'s per-address limit read the wrong forwarding hop.** | It keys on the hop Google's front end appends. Tested in `functions/test/export-receipts.test.js`. |
| IOS-10 | Info | **A Release iPhone build could fall back to the emulators.** It did so when built without the Firebase configuration file, or when given an environment override. | The emulator host is read in Debug builds only. `project.yml` refuses a Release build without `GoogleService-Info.plist`. |
| IOS-6 | Low | **The Today widget showed the day's lines on a locked iPhone.** | `.privacySensitive()`: WidgetKit redacts it while the phone is locked. |
| IOS-5 | Low | **The app switcher kept a snapshot of the last screen.** | The scene covers its window on entering the background, and uncovers it on return. |
| ANDROID-12 | Low | **`MainActivity` used the package's default task affinity.** That leaves it open to task hijacking on older Android. | `taskAffinity=""` on both activities. |
| CICD-5 (part) | Info | **The Gradle wrapper was not integrity-checked.** | `gradle-wrapper.properties` pins the distribution's SHA-256. The `invariants` job, which runs on every pull request, validates the committed wrapper jar. Dependency verification metadata is still open (§4). |

Each fix changes what the system does in four places:

- the device checklist, §3.49;
- `CLAUDE.md`, where the rules it states moved;
- `web/README.md`, for the headers;
- the manual test plan, which maps the changed paths to §3.49.

The privacy policy already said an invitation never carries the sender's e-mail address. It is now
true of every invitation a current build writes.

**Two costs, both accepted:**

- **An older build may be refused invitations.** One signed in with an e-mail/password account
  whose address is not verified cannot create an invitation once the rules are deployed, because
  it still writes the address. Testers update the app.
- **Some pre-deploy invitations stay.** An invitation addressed to an e-mail before the deploy
  stays redeemable by its code until it expires, at most eight days later. Only the
  one-tap list is gone.

**Verified here:**

| Suite | Result |
|---|---|
| `functions` (mocha) | 896 passing |
| `functions` (eslint) | clean |
| `firestore-tests`, emulators | 1041 passing |
| `firestore-tests` (eslint) | clean |
| `web-tests`, emulators, Chrome | 41 passing |
| `node --test tools/test/*.test.js` | 193 passing |
| `check-invariants.js` | passes |

**The Kotlin and Swift changes are verified by CI only**, because this session has no Android SDK
and no Xcode. What only a phone shows is §3.49 of the device checklist.

**After merge, deploy:**

```
firebase deploy --only firestore:rules,firestore:indexes,functions,hosting
```

The indexes are included because one composite index added since October (`professional_grants`)
may not be deployed yet.

## 2. Actions only the owner can take

1. **Rotate the Google OAuth client secret and revoke the old Gemini API key.**
   - Both shipped in every APK built before SEC-1 and MON-7, and nothing records that either
     was done. October's §2.1 asked the same.
   - The full git history holds neither value. Old APKs on testers' phones hold both.
2. **Turn on GitHub's security features**, all free on a public repository:
   - secret scanning and push protection;
   - Dependabot alerts and security updates;
   - private vulnerability reporting.
3. **Protect the default branch.**
   - Protect `main`: no force push, and changes only through a pull request.
   - Set the workflows' `GITHUB_TOKEN` default to read-only in the repository's settings.
4. **Move the release-signing secrets into a protected GitHub Environment**, limited to `main`,
   with a required reviewer. `release.yml` names that environment once it exists.
5. **Enforce Firebase App Check** (Play Integrity, and App Attest on the iPhone):
   - at least on the redeem callables and the preview;
   - the clients must be wired for it first, which is ANDROID-9;
   - the per-account limit does not stop a sweep spread over many accounts. App Check is what
     does.
6. **Move the Apple `.p8` key and the Google OAuth client secret into Secret Manager**, read
   through `defineSecret`. Today they are plain `functions/.env` variables (SECRETS-2, FN-4).
7. **Rename the `.firebaserc` alias `coparently-staging`**, which points at the production
   project (SECRETS-8).
8. **Host `/.well-known/assetlinks.json`** once the release key exists (REL-1). Until then the
   https pairing link is not a verified App Link (WEB-2, ANDROID-10).
9. **Restrict the iPhone's Firebase API key**, which ships in every IPA. In the Google Cloud
   console, limit it to iOS apps with the bundle id `app.coplanly` and to the Firebase APIs.
10. **Keep "one account per email address" on** in Firebase Authentication. RULES-1's fix relies on
    the verified flag.

## 3. Decisions for the owner

- **D-1 (still open, and growing).** Personal data sits in the public repository's `docs/`:
  - a real tester's first name and circumstances;
  - the owner's test addresses and partial uids;
  - device identifiers.

  The decision has two parts:
  - whether to strip them from the working tree;
  - whether to rewrite history.

  See PRIV-1, PRIV-2, SECRETS-7 and CICD-10. Until it is decided, new specs should use invented
  names.
- **D-2 (still open, and wider).** What may a push carry? Today it carries:
  - the first 120 characters of a chat message;
  - a chat card's title and amount;
  - children's first names in a swap.

  All of these pass through FCM and, for an iPhone, APNs, and show on a lock screen that shows
  all content. The alternative is to send none and let the phone word a neutral line. See
  PRIV-3, ANDROID-5, KO-4 and IOS-12.

## 4. Open findings

The findings not fixed in this change are kept out of this public repository until each is fixed:
a list of open weaknesses, with the direction of each fix, would be a map for anybody reading the
repository. They are tracked in the owner's private audit report, with their severity and evidence.
In summary: none of them lets a stranger read a family's records; the medium ones concern the
request-clock sweep's cost, avatar addresses, the offline cache and delivered notifications after
sign-out, EXIF data in shared images, and the iPhone's file protection outside the database. The
owner's actions in §2 close several of them. When one is fixed, its line moves to §1.

## 5. Checked and sound

Everything §6 of the October audit lists still holds.

**Since October, also:**

- The server's request clocks and reminders:
  - are written by the server alone;
  - are stepped in one transaction;
  - never act for a family that is no longer live.
- The iPhone's App Group holds the signed-in uid and the app's language for the notification
  extension, and no token. What its widget snapshot holds is PRIV-5.
- The notification extension:
  - words nothing for another account;
  - falls back to a neutral text.
- Payments and child support: each step is written by the parent it is about, with the server's
  clock.
- Sign in with Apple:
  - the key and the tokens stay on the server;
  - an account's last sign-in method cannot be removed.
- EduPage:
  - the password goes only to EduPage's hosts;
  - it is never logged;
  - it leaves with the connection.
- Secrets: the full history holds no live secret.
