package com.coparently.app.data.billing

import platform.Foundation.NSBundle
import platform.Foundation.NSNumber

/**
 * The iPhone's [BillingSwitch]: the `CoplanlyBilling` Info.plist boolean. Absent until the iPhone
 * sells the subscription itself (StoreKit, before the App Store), so the iPhone reads billing off.
 */
object InfoPlistBillingSwitch : BillingSwitch {
    /** The Info.plist key. */
    const val KEY = "CoplanlyBilling"

    override fun enabled(): Boolean = enabledFrom(NSBundle.mainBundle.objectForInfoDictionaryKey(KEY))

    /** [value] as a boolean: `<true/>`, `YES` or `true` is on; anything else, missing included, off. */
    fun enabledFrom(value: Any?): Boolean = when (value) {
        is Boolean -> value
        is NSNumber -> value.boolValue
        is String -> value.trim().equals("YES", ignoreCase = true) || value.trim().equals("true", ignoreCase = true)
        else -> false
    }
}
