# Two-step sign-in (TOTP), design

> LEGAL-REVIEW L-18, DPIA R11. Owner decision of 5 December 2026: an optional second factor
> with an authenticator app (TOTP), off by default. No SMS: it costs per message, is weaker, and
> would store a phone number.
>
> **Status: designed, not built.** The code below touches the Android and iPhone sign-in halves,
> which a session without an Android SDK and Xcode cannot compile. Build it where `./gradlew
> assembleDebug testDebugUnitTest` runs, or behind a draft pull request with the `full-ci` label.

## 1. Why

Accounts hold a child's health data, and in a hostile separation the other parent often knows the
password (DPIA R11, Medium). Art. 32 asks for measures suited to that risk. Firebase
Authentication supports TOTP once the project is on **Identity Platform**, which is free up to
50,000 monthly active users.

## 2. What the parent sees

- **Settings → Account → Two-step sign-in.** It sits in the Account group, beside Sign-in methods.
  Off: one row, "Off", which opens the setup.
- **Setup**:
  - the app shows a QR code and the key as text;
  - the parent scans it with an authenticator app, or copies the key;
  - the parent types the six-digit code;
  - the app enrols and shows "On".
  - **Precondition**: Firebase requires a verified e-mail address. An unverified password
    account sees "Verify your e-mail first", with a button that sends the verification.
- **Sign-in** with e-mail and password, Google or Apple on an enrolled account: one more screen,
  "Enter the code from your authenticator app", then in. The screen offers no "remember this
  device": Firebase has no such option, and a weaker one of our own would be a promise item 8
  forbids.
- **Turning it off**: from the same row, after a confirmation (`ConfirmationDialog`, destructive).
  Firebase may ask for a recent sign-in; then the app signs in again first.
- **Lost authenticator**: the screen says to write to the privacy contact. The operator verifies
  the account owner (`BREACH-PROCEDURE.md` §7's account-takeover rule applies in reverse) and
  unenrols through the Admin SDK. There are no recovery codes: Firebase does not issue them.
  Building them would need a server secret store. Reconsider with the owner if support load shows.

## 3. Shape in the code

- **`SecondFactor`** (new seam, `shared-data` `data/remote/firebase/`):
  - `enrolled(): Boolean`
  - `startEnrolment(): Result<TotpSetup>`, where `TotpSetup` holds the secret's key text and its
    `otpauth://` URI
  - `finishEnrolment(setup, code): Result<Unit>`
  - `unenrol(): Result<Unit>`
  - `available`: false where Identity Platform is not enabled (the first call answers
    `OPERATION_NOT_ALLOWED`), so Settings draws no row
  - **Android half**: `FirebaseSecondFactor` over `user.multiFactor` and `TotpMultiFactorGenerator`.
  - **iPhone half**: `IosSecondFactor` over `FIRTOTPMultiFactorGenerator`.
- **The sign-in's second step.**
  - `AccountSignIn` and `CredentialSignIn` answer a new failure, `SignInFailure.SecondFactorRequired`.
  - It carries an opaque `SecondFactorChallenge`: on Android the `MultiFactorResolver`, on the
    iPhone `FIRMultiFactorResolver`.
  - `AuthViewModel` then shows a code step and calls `SecondFactor.resolve(challenge, code)`.
  - **Order rules kept** (the sign-in's own): the save-password prompt only after the second step
    succeeds; `isLoading` cleared in `finally`; cancellations rethrown.
  - Apple's and Google's linking (`AccountLinking`) meet the same challenge when Firebase asks for
    re-authentication, and resolve it the same way.
- **Screens**: `TwoStepSignInScreen` (`presentation/settings/`, `pane()`), the code step inside
  `AuthScreen`, and the QR through `QrCodes` (the platform's matrix, already used for payments).
- **Strings**: `two_step_*`, five locales. Never "2FA" in the UI.
- **Server**:
  - nothing new in `firestore.rules`;
  - the operator's unenrol is a callable on `BACKFILL_ADMIN_UIDS`
    (`adminRemoveSecondFactor(uid)`), logged by uid only.

## 4. Console (owner)

1. Upgrade the project to **Identity Platform** (Authentication → Settings).
2. Enable TOTP: `updateProjectConfig({multiFactorConfig: {providerConfigs: [{state: 'ENABLED',
   totpProviderConfig: {adjacentIntervals: 5}}]}})` once, with the Admin SDK (`functions/README.md`
   gets the snippet).
3. Check the authorised domains for the web flow Apple uses on Android.

## 5. Tests

- **Unit**:
  - `AuthViewModelTest` gains the challenge path: the code step, a wrong code, a cancel, and the
    save-password prompt only after success;
  - `SecondFactor`'s Android half is tested over mocks;
  - `KoinGraphTest` resolves the seam.
- **Robolectric**: the settings row appears only where the seam is `available`; the screenshots
  gain the setup and code screens.
- **Device check**: a new `DEVICE-CHECKLIST.md` section.
  - Enrol with Google Authenticator, sign out, and sign in with each method.
  - Turn the factor off, and sign in on a second phone.
  - On the iPhone too.
  - The emulators cannot run TOTP: the Auth emulator supports only SMS MFA.

## 6. Documents

- The privacy policy's Security section: the optional second factor; the TOTP secret is held by
  Google (Identity Platform), never by us.
- ROPA P1 data: "an enrolled second factor (Identity Platform)".
- DPIA R11 → Low once released; LEGAL-REVIEW L-18 → fixed.
