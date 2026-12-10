package com.coparently.app.presentation.platform

/**
 * What a screen reads from the build rather than from the data: on Android `BuildConfig`.
 *
 * A link that is null renders nothing, because a row that opens a dead page is design item 8's
 * defect: each address stays blank in the build until its page is hosted.
 *
 * @property versionName The version Settings shows
 * @property privacyPolicyUrl The hosted privacy policy, or null while none is hosted (REL-4)
 * @property termsUrl The hosted terms of service, or null while none is hosted
 * @property supportEmail The chat report's address, or null, which hides the action (F-10)
 * @property pairingWebLink Whether invitations carry the web link rather than the app's own scheme
 *   (CLAUDE.md item 37)
 * @property edupageImport Whether the school import offers EduPage beside Bakaláři: on in debug builds,
 *   off in release unless the build says otherwise (`-PCOPLANLY_EDUPAGE_IMPORT=true`)
 * @property appleSignIn Whether Sign in with Apple is offered (MON-24 phase 4, spec §3.8 call 3): on
 *   in debug builds, off in release until the owner's console steps are done
 *   (`-PCOPLANLY_APPLE_SIGN_IN=true` on Android, the Info.plist key `CoplanlyAppleSignIn` on the iPhone)
 * @property billing Whether the family subscription is live in this build (`BuildConfig.BILLING`): on in
 *   debug builds, off in release until the first public release; off on the iPhone until StoreKit
 * @property calendarSharing Whether a co-parent's calendar can be shared by consent
 *   (`BuildConfig.CALENDAR_SHARING`, the Info.plist key `CoplanlyCalendarSharing` on the iPhone): on in
 *   debug builds, off in release until the legal texts are in
 * @property calendarSharingGoogle Whether Google Calendar imports count in a shared calendar
 *   (`BuildConfig.CALENDAR_SHARING_GOOGLE`, `CoplanlyCalendarSharingGoogle`): on in debug builds, off in
 *   release until the owner settles Google's Limited Use wording; off, the answer sheet does not
 *   mention Google
 * @property aiAssist Whether this build offers AI — the drafts, the summary and the assistant's tab
 *   (`BuildConfig.AI_ASSIST_ENABLED`, the Info.plist key `CoplanlyAiAssist` on the iPhone)
 */
data class AppBuildValues(
    val versionName: String,
    val privacyPolicyUrl: String?,
    val termsUrl: String?,
    val supportEmail: String?,
    val pairingWebLink: Boolean,
    val edupageImport: Boolean,
    val appleSignIn: Boolean,
    val billing: Boolean = false,
    val calendarSharing: Boolean = false,
    val calendarSharingGoogle: Boolean = false,
    val aiAssist: Boolean = false,
)
