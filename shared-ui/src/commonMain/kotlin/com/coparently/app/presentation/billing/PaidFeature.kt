package com.coparently.app.presentation.billing

import com.coparently.app.resources.Res
import com.coparently.app.resources.billing_feature_ai
import com.coparently.app.resources.billing_feature_calendar_link
import com.coparently.app.resources.billing_feature_documents
import com.coparently.app.resources.billing_feature_events
import com.coparently.app.resources.billing_feature_expenses
import com.coparently.app.resources.billing_feature_export
import com.coparently.app.resources.billing_feature_google_import
import com.coparently.app.resources.billing_feature_invites
import com.coparently.app.resources.billing_feature_journal
import com.coparently.app.resources.billing_feature_parenting_plan
import com.coparently.app.resources.billing_feature_requests
import com.coparently.app.resources.billing_feature_schedule
import com.coparently.app.resources.billing_feature_school_import
import com.coparently.app.resources.billing_feature_settle_up
import com.coparently.app.resources.billing_feature_support
import com.coparently.app.resources.billing_feature_swaps
import org.jetbrains.compose.resources.StringResource

/**
 * A paid action (spec §4): creating and changing. Reading, the chat and answering the co-parent are
 * free and are never a [PaidFeature]. Its [label] names the action on the paywall.
 */
enum class PaidFeature(val label: StringResource) {
    EVENTS(Res.string.billing_feature_events),
    SCHEDULE(Res.string.billing_feature_schedule),
    SWAPS(Res.string.billing_feature_swaps),
    REQUESTS(Res.string.billing_feature_requests),
    EXPENSES(Res.string.billing_feature_expenses),
    SETTLE_UP(Res.string.billing_feature_settle_up),
    SUPPORT(Res.string.billing_feature_support),
    EXPORT(Res.string.billing_feature_export),
    CALENDAR_LINK(Res.string.billing_feature_calendar_link),
    GOOGLE_IMPORT(Res.string.billing_feature_google_import),
    SCHOOL_IMPORT(Res.string.billing_feature_school_import),
    DOCUMENTS(Res.string.billing_feature_documents),
    JOURNAL(Res.string.billing_feature_journal),
    PARENTING_PLAN(Res.string.billing_feature_parenting_plan),
    INVITES(Res.string.billing_feature_invites),
    AI(Res.string.billing_feature_ai);

    /** The word analytics logs it under. */
    val wire: String get() = name.lowercase()
}
