package com.coparently.app.ios

import platform.Foundation.NSBundle

/**
 * The Info.plist key that turns a co-parent's calendar sharing on: YES in Debug, NO in Release
 * (design 2026-12-04, § Release: two flags), Android's `CALENDAR_SHARING`.
 */
internal const val CALENDAR_SHARING_KEY = "CoplanlyCalendarSharing"

/**
 * The Info.plist key that lets Google Calendar imports count in a shared calendar: YES in Debug, NO
 * in Release, Android's `CALENDAR_SHARING_GOOGLE`.
 */
internal const val CALENDAR_SHARING_GOOGLE_KEY = "CoplanlyCalendarSharingGoogle"

/**
 * The Info.plist key that turns AI on — the drafts, the summary and the assistant's tab: YES in
 * Debug, NO in Release until the owner has configured Vertex AI, Android's `AI_ASSIST_ENABLED`.
 */
internal const val AI_ASSIST_KEY = "CoplanlyAiAssist"

/**
 * Whether the app's bundle turns the flag under [key] on, read as [appleSignInFrom] reads its own
 * key (a plist boolean, or a substituted `YES`/`true`); off when the key is missing.
 */
internal fun bundleFlag(key: String): Boolean =
    appleSignInFrom(NSBundle.mainBundle.objectForInfoDictionaryKey(key))
