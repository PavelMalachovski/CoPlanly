package com.coparently.app.pushwording

import platform.Foundation.NSBundle
import platform.Foundation.NSNumber

/**
 * The Notification Service Extension's one call into this framework (iPhone phase 4 part C, design
 * §7.2): the two lines the push [data] words to for the account signed in on this iPhone, or null.
 *
 * [sharedUid] and [language] are what the app shares through the App Group `group.app.coplanly`
 * (`AppGroupShare`: `coplanly.push.uid`, `coplanly.push.language`). The answer is null — and the
 * extension then delivers the content as the server sent it, the neutral fallback (design §2
 * decision 4) — when:
 * - nobody is signed in ([sharedUid] null or blank: the app removed it at sign-out or deletion);
 * - the push is addressed to another account, or to none (`targetUserId` is not [sharedUid]): a
 *   push for the account that signed out is never worded with the next one's data;
 * - [PushWording] cannot word its type (item 15: an unknown type is dropped, never relayed);
 * - it is one of [PushWording.CALENDAR_SHARING_TYPES] and this build's calendar sharing is off
 *   (hardening M7): the extension's own Info.plist key [CALENDAR_SHARING_KEY], which the
 *   `COPLANLY_CALENDAR_SHARING` build setting fills as it fills the app's (YES in Debug, NO in
 *   Release). The extension is a process of its own and cannot read the app's bundle.
 *
 * The strings are the extension's own bundle's (`<lang>.lproj/PushStrings.*`, which
 * `tools/ios/generate-push-strings.js` writes into it at build time), read in [language], or in
 * the owner's rule's English fallback, `en-150`, when the app shared none. Dates and times are on
 * the phone's zone and the language's clock ([FoundationReaderClock]).
 *
 * Swift calls it as `ExtensionEntryKt.wordPush(data:sharedUid:language:)`.
 */
fun wordPush(data: Map<String, String>, sharedUid: String?, language: String?): PushText? =
    wordPushFrom(NSBundle.mainBundle, data, sharedUid, language)

/**
 * [wordPush] over the strings of [bundle]: the tests' bundle of generated strings. [calendarSharing]
 * is read from [bundle]'s Info.plist unless a test gives it.
 */
internal fun wordPushFrom(
    bundle: NSBundle,
    data: Map<String, String>,
    sharedUid: String?,
    language: String?,
    calendarSharing: Boolean = flagFrom(bundle.objectForInfoDictionaryKey(CALENDAR_SHARING_KEY)),
): PushText? {
    val reader = sharedUid?.takeIf { it.isNotBlank() } ?: return null
    val type = data[PushFields.TYPE]
    val hidden = !calendarSharing && type in PushWording.CALENDAR_SHARING_TYPES
    if (data[PushFields.TARGET_USER_ID] != reader || hidden) return null
    val tag = language?.takeIf { it.isNotBlank() } ?: FALLBACK_LANGUAGE
    val wording = PushWording(BundleWordingStrings(tag, bundle), FoundationReaderClock(tag))
    return wording.compose(type, data)
}

/** The owner's rule's English fallback (`AppLanguageRule.FALLBACK_LOCALE`), for a push with no shared language. */
private const val FALLBACK_LANGUAGE = "en-150"

/**
 * The Info.plist key that turns calendar sharing on, the app's `CoplanlyCalendarSharing`
 * (shared-ui's `CALENDAR_SHARING_KEY`), repeated in the extension's own Info.plist.
 */
internal const val CALENDAR_SHARING_KEY = "CoplanlyCalendarSharing"

/**
 * Reads an Info.plist flag's [value] as shared-ui's `appleSignInFrom` does, which this module cannot
 * depend on: a plist boolean (an `NSNumber`, or a bridged `Boolean`), or a substituted build setting
 * reading `YES` or `true`. Anything else, a missing key or an unsubstituted `$(…)` included, is off.
 */
internal fun flagFrom(value: Any?): Boolean = when (value) {
    is Boolean -> value
    is NSNumber -> value.boolValue
    is String -> value.trim().equals("YES", ignoreCase = true) || value.trim().equals("true", ignoreCase = true)
    else -> false
}
