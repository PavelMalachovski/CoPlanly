package com.coparently.app.data.local.preferences

/**
 * Shared preference keys used across features.
 * Kept in one place so different ViewModels read/write the same entries.
 */
object PreferenceKeys {
    /** Pipe-separated set of event types hidden in the calendar. */
    const val HIDDEN_EVENT_TYPES = "calendar_hidden_event_types"

    /** Pipe-separated list of user-defined event types. */
    const val CUSTOM_EVENT_TYPES = "calendar_custom_event_types"

    /**
     * The icon each user-defined event type was given, as a pipe-separated list of `type=icon`
     * (2–9 December 2026). Written and read by nothing since the icons were removed; kept so the
     * name is not reused for something else while older installs still hold it.
     */
    const val CUSTOM_EVENT_TYPE_ICONS = "calendar_custom_event_type_icons"

    /**
     * Whether the parent's country's public holidays (and school vacations, where the app has
     * them) are shown in the calendar.
     */
    const val SHOW_HOLIDAYS = "calendar_show_holidays"

    /**
     * ISO date-time of the last shared-custody change the user dismissed the "schedule changed"
     * banner for, as decimal epoch millis. Keyed on `SharedCustody.lastModifiedAtMillis` rather
     * than held in ViewModel state, so
     * a change the user already acknowledged does not reappear just because they killed the app,
     * while the next change — a different instant — is announced again. A value written before
     * schema 29 is an ISO date-time and does not parse, which reads as "nothing dismissed": the
     * current change is announced once more and then re-dismissed in the new form.
     */
    const val DISMISSED_CUSTODY_CHANGE_AT = "calendar_dismissed_custody_change_at"

    /**
     * The asks on Home this person put off with "Later", as a [LIST_SEPARATOR]-joined list of
     * revisions (`AwaitingDialogs`, release audit R-2). Each names what it put off — a swap's
     * days, parent and request time, a proposal's time, the number of change requests — so an
     * ask that changes is asked again, and one that does not stays put off across launches. Only
     * asks still waiting are kept on each write, so the list never outgrows the inbox.
     *
     * Each entry is `<familyId>/<revision>`, so one family's "Later" never silences another
     * family's ask (isolation audit, October 2026); an entry without a family is from before that
     * and is dropped on the next write.
     *
     * Not exempt from `EncryptedPreferences.clear()`: the next account on this device is asked.
     */
    const val PUT_OFF_ASKS = "home_put_off_asks"

    /**
     * Prefix of when this person last opened the Requests inbox from Home's "See all", one key per
     * family (`home_requests_seen_<familyId>`), as decimal epoch millis. Home counts the
     * co-parent's updates newer than it as "N new" (November 2026, board HomeG1), so one family's
     * look never hides another family's news.
     *
     * Not exempt from `EncryptedPreferences.clear()`: the next account on this device starts unseen.
     */
    const val HOME_REQUESTS_SEEN_PREFIX = "home_requests_seen_"

    /**
     * The user's answer to the analytics and crash-reporting question, as a
     * [com.coparently.app.domain.telemetry.TelemetryConsent] name.
     *
     * **Deliberately not exempt from `EncryptedPreferences.clear()`.** Sign-out wipes it, and the
     * next person to reach this device is asked again — which is the right answer for a consent,
     * because consent is given by a person and this store cannot tell which person is holding the
     * phone. The cost of the wipe is one extra screen; the value stored is "unanswered", which
     * collects nothing, so nothing leaks in the gap.
     */
    const val TELEMETRY_CONSENT = "telemetry_consent"

    /**
     * Whether this person switched push notifications off in Settings: `"false"` when they did,
     * absent otherwise. Read by `FcmService` on every token registration, because there are three
     * of them (app start, token refresh, the Settings switch) and the switch used to be honoured
     * by none — turning it off changed the switch and nothing else.
     *
     * Not exempt from `EncryptedPreferences.clear()`, for the reason [TELEMETRY_CONSENT] gives: it
     * is one person's choice, and the next account on this device starts from the default.
     */
    const val PUSH_ENABLED = "push_enabled"

    /**
     * Whether this person turned on "Pause before sending" for chat (MON-19): `true` when they
     * did, absent otherwise. One person's choice, like [PUSH_ENABLED], so it is not exempt from
     * `EncryptedPreferences.clear()` — the next account on this device starts with it off.
     */
    const val CHAT_PAUSE_BEFORE_SENDING = "chat_pause_before_sending"

    /**
     * Whether this person turned on Google Calendar sync in Settings: `true` when on. It gates
     * the "Sync from Google Calendar" button, and used to live in `SyncViewModel` alone, so it
     * read off — the button greyed — after every restart.
     *
     * **Survives "Sign out from Calendar sync"**, which removes Google's own keys and nothing else
     * (`EncryptedPreferences.removeGoogleCalendarAccount`): reconnecting finds the switch as it was
     * left. **Not exempt from `EncryptedPreferences.clear()`**, for the reason [PUSH_ENABLED] gives:
     * signing out of the app takes the Google connection too, and the next account on this device
     * connects its own calendar and starts with sync off.
     */
    const val GOOGLE_CALENDAR_SYNC_ENABLED = "google_calendar_sync_enabled"

    /**
     * When the background sync last imported from Google Calendar on its own, as epoch millis in
     * text (`GoogleCalendarAutoImport`): it spaces the automatic imports, so opening the app three
     * times in a minute asks Google once. The Settings button ignores it.
     */
    const val GOOGLE_CALENDAR_LAST_AUTO_IMPORT = "google_calendar_last_auto_import"

    /**
     * Whether this person picked the default currency themselves in Settings: `true` when they
     * did, absent otherwise. Until then the stored default is a guess — the device region's on
     * first launch — which the country they give for the calendar replaces
     * (`PreferencesRepository.suggestDefaultCurrency`). A currency stored by a build older than
     * this key reads as a guess too, since nothing recorded which it was. One person's choice,
     * like [PUSH_ENABLED], so it is not exempt from `EncryptedPreferences.clear()`.
     */
    const val DEFAULT_CURRENCY_CHOSEN = "default_currency_chosen"

    /**
     * Prefix for the per-user events change cursor — the actual key is this prefix plus the
     * Firebase UID, and the value is the highest `serverUpdatedAt` this device has taken in,
     * as decimal epoch millis (CQ-5).
     *
     * Per user for the reason [PARENT_SLOT_MARKER_PREFIX] gives: Room's rows survive sign-out, so
     * a second account signing in on the same device must not continue the first one's cursor and
     * skip everything written before it.
     *
     * Losing it to `EncryptedPreferences.clear()` costs one full download, which is what the
     * account got on every sync before this existed — so it needs no exemption. **Truncation to
     * millis is deliberate and safe in one direction only**: a Firestore `Timestamp` carries
     * nanoseconds, so the rebuilt cursor is never *later* than the value it came from, and the
     * boundary document is re-fetched rather than skipped. An upsert of a document this device
     * already has is a no-op; a skipped one is a bug.
     */
    const val EVENT_SYNC_CURSOR_PREFIX = "event_sync_cursor_"

    /**
     * Prefix for the per-user timestamp of the last **full** events download, decimal epoch
     * millis. See [EVENT_SYNC_CURSOR_PREFIX] for why it is per user, and
     * `com.coparently.app.data.sync.EventSyncWindow` for what it decides.
     */
    const val EVENT_SYNC_SWEEP_PREFIX = "event_sync_sweep_"

    /** Separator for multi-value string preferences. */
    const val LIST_SEPARATOR = "|"

    /**
     * Prefix for an unsent chat message, keyed by conversation id.
     *
     * Per conversation rather than one global slot: the composer text belongs to the thread it
     * was typed into, and a single key would carry a half-written message from one co-parent
     * into another thread. Cleared once the message is actually sent.
     *
     * Persisted rather than held in the ViewModel because the Chat tab's back-stack entry — and
     * with it the ViewModel — is cleared when the user switches tabs. That is exactly the case
     * the draft has to survive.
     */
    const val CHAT_DRAFT_PREFIX = "chat_draft_"

    /**
     * Prefix of the key under which the message a thread's composer is replying to is kept, per
     * conversation id: the reply's original, by id, beside the unsent text under [CHAT_DRAFT_PREFIX].
     * Persisted for the same reason as the draft (the Chat tab's ViewModel is cleared on a tab
     * switch). It is a different prefix from the draft's, not an extension of it.
     */
    const val CHAT_REPLY_DRAFT_PREFIX = "chat_reply_draft_"

    /**
     * The agreed split of a shared expense, as slot 1's share in basis points.
     *
     * Cached locally rather than read from Firestore on the save path: an expense must be
     * recordable offline, and blocking a save on a document read would fail it for a reason that
     * has nothing to do with the expense. The pair's document remains the record; this is what
     * the balance math and the save path read.
     */
    const val SPLIT_RATIO_BASIS_POINTS = "expenses_split_ratio_basis_points"

    /**
     * The slot [SPLIT_RATIO_BASIS_POINTS] was captured under.
     *
     * The stored share is **slot 1's**, which is the schema; what a parent sets before pairing is
     * *their own*. An unpaired account defaults to slot 1, and pairing can move it to slot 2 —
     * so without knowing which slot the number was written under, publishing it to the pair can
     * hand the co-parent the share this parent meant to take.
     */
    const val SPLIT_RATIO_SLOT = "expenses_split_ratio_slot"

    /**
     * Prefix for one family's agreed split, as slot 1's share in basis points — the actual key is
     * this prefix plus the family id (`family_settings/{id}`).
     *
     * Per family since the October 2026 isolation audit. [SPLIT_RATIO_BASIS_POINTS] was one number
     * for the whole device, so a parent in two families who opened the family with Igor (70/30)
     * and then switched to the family with Carol (no agreement) was shown 70/30 there, and every
     * expense saved for Carol was priced at Igor's split — permanently, since an expense keeps the
     * share it was recorded under. A family with no entry here divides evenly.
     * [SPLIT_RATIO_BASIS_POINTS] is left with one meaning: the ratio chosen while unpaired.
     */
    const val SPLIT_RATIO_FAMILY_PREFIX = "expenses_split_ratio_family_"

    /**
     * Prefix for the per-user key that records the parent slot (`"mom"`/`"dad"`) this device's
     * own records are currently stamped with — the actual key is this prefix plus the Firebase
     * UID.
     *
     * **`EncryptedPreferences.clear()` deliberately exempts every key under this prefix** — see
     * its KDoc. That exemption is exactly why the per-UID scoping here is load-bearing rather
     * than defensive-only: a marker that now survives sign-out would otherwise be read by a
     * second account that later signs in on the same device as if it were that account's own
     * history. (Room's `users`/`events` rows already survive sign-out the same way, unscoped —
     * they are matched by uid at the query level instead; see `CustodyModelRepository`'s own
     * doc for that precedent.)
     *
     * This is deliberately **not** `User.role`: that field is a placeholder on profile creation
     * (`UserRepositoryImpl.DEFAULT_ROLE`) whenever the first profile read fails or has not
     * landed yet, and the accept path (`PairingViewModel.withSlotReslot`) changes which slot a
     * device is in without ever writing it — see `ParentSlotMigrator.reslotIfSlotChanged` for
     * why a value that can lag or be a guess cannot be the "before" side of a change detector.
     */
    const val PARENT_SLOT_MARKER_PREFIX = "parent_slot_marker_"

    /**
     * Prefix for the per-user key recording which co-parents this device has already re-published
     * its own events for — the actual key is this prefix plus the Firebase UID, and the value is
     * every co-parent's UID, sorted and comma-joined (`SyncService.backfillForNewCoParents`).
     *
     * The **set**, never the family on screen: switching families must not re-publish anything,
     * and a marker naming the selection re-armed on every switch. A set of one is that UID alone,
     * which is what this key held when it named a single partner, so an existing one-family
     * install reads its old value as already done.
     *
     * Scoped per user for the same reason [PARENT_SLOT_MARKER_PREFIX] is: Room's `users` and
     * `events` rows survive sign-out, so a second account signing in on the same device must not
     * read the first account's history as its own.
     *
     * Unlike [PARENT_SLOT_MARKER_PREFIX] this key is **not** exempt from
     * `EncryptedPreferences.clear()`, and does not need to be. Losing it costs one extra
     * re-publish of documents that already carry the right audience; losing the slot marker
     * would re-stamp records into the wrong parent's slot.
     */
    const val EVENT_AUDIENCE_BACKFILL_PREFIX = "event_audience_backfill_"

    /**
     * Prefix for the per-user key recording which co-parents this device has already re-published
     * its own **child info** for — the actual key is this prefix plus the Firebase UID, and the
     * value is the co-parent set in the same form as [EVENT_AUDIENCE_BACKFILL_PREFIX]'s.
     *
     * Separate from [EVENT_AUDIENCE_BACKFILL_PREFIX] rather than shared with it: the two backfills
     * were introduced at different times, so on an install that already ran the events one a
     * shared key would read as "child info is done too" and skip it forever.
     *
     * The value names co-parents and is never a boolean, for the reason spelled out on
     * [EVENT_AUDIENCE_BACKFILL_PREFIX]: a boolean never re-arms when the same two people pair
     * again.
     */
    const val CHILD_INFO_AUDIENCE_BACKFILL_PREFIX = "child_info_audience_backfill_"

    /**
     * Prefix for the per-user key recording which co-parent this device has already stamped
     * `familyId` for — the actual key is this prefix plus the Firebase UID, and the value is the
     * partner's UID.
     *
     * A third key rather than a reuse of either audience marker, for the reason
     * [CHILD_INFO_AUDIENCE_BACKFILL_PREFIX] gives: an install that already ran one of those would
     * read a shared key as "done" and never stamp anything.
     *
     * The partner's UID and never a boolean — same rule again. One partner, because the backfill
     * stamps only while there is exactly one co-parent; with two it stamps nothing and leaves this
     * key as it was (`FamilyIdBackfill`). Losing this key to
     * `EncryptedPreferences.clear()` costs one `UPDATE ... WHERE familyId IS NULL` per table that
     * matches no rows, so it does not need the slot marker's exemption.
     */
    const val FAMILY_ID_BACKFILL_PREFIX = "family_id_backfill_"

    /**
     * Prefix for the per-user key naming the family this device is currently showing — the
     * actual key is this prefix plus the Firebase UID, and the value is a `FamilyKey` id.
     *
     * Per device and never synced: which family a parent is looking at is a view, not a fact
     * about the relationship, and their co-parent has no business seeing it. Per user for the
     * reason [PARENT_SLOT_MARKER_PREFIX] gives — Room rows survive sign-out, so a second
     * account must not inherit the first one's choice.
     *
     * A stored id is validated on every read rather than trusted: it survives an unpair, and a
     * family the account has left must not select itself.
     */
    const val SELECTED_FAMILY_PREFIX = "selected_family_"

    /**
     * Prefix for the per-user list of records this parent chose to keep only theirs ("Records
     * without a family", owner decision October 2026) — the actual key is this prefix plus the
     * Firebase UID, and the value is a [LIST_SEPARATOR]-joined list of `kind:id` keys
     * (`UnassignedRecord.key`). A record on it is not asked about again; it stays "Only me" and
     * keeps its mark.
     *
     * Per user for the reason [PARENT_SLOT_MARKER_PREFIX] gives. Not exempt from
     * `EncryptedPreferences.clear()`: losing it costs asking about those records once more, and the
     * next account on this device must not inherit the answer.
     */
    const val UNASSIGNED_KEPT_PREFIX = "unassigned_records_kept_"

    /**
     * Prefix for the per-user key naming the co-parent set Home last asked about records without a
     * family for — the actual key is this prefix plus the Firebase UID, and the value is every
     * co-parent's UID, sorted and comma-joined, the form [EVENT_AUDIENCE_BACKFILL_PREFIX] uses.
     *
     * The set, so the question is asked once, and once more only when a new co-parent arrives (a
     * third family is a new reason to wonder where an old record belongs). Not exempt from
     * `EncryptedPreferences.clear()`, for the reason [UNASSIGNED_KEPT_PREFIX] gives.
     */
    const val UNASSIGNED_ASKED_PREFIX = "unassigned_records_asked_"

    /**
     * Prefix for one school-system connection (MON-8) — the actual key is this prefix plus the
     * connection's id, and the value is `SchoolConnectionCodec`'s JSON: the school's address, the
     * username, the child it imports for, and the school's rotating refresh and access tokens.
     * **Never the password**, which is used once to sign in and not kept anywhere.
     *
     * **Exempt from `EncryptedPreferences.clear()`**, like [PARENT_SLOT_MARKER_PREFIX]. That was
     * decided while a Google Calendar disconnect reached `clear()` too — a parent who disconnects
     * one calendar has not asked to be signed out of their child's school — and the disconnect now
     * removes Google's own keys only. The three places that must forget it do so explicitly
     * through `SchoolConnectionStore.clearAll()`: the app's own sign-out
     * (`AuthStateViewModel.signOut`), an account switch (`AccountSwitchGuard`) and account
     * deletion (`AccountDeletionService`). Each value also names the Firebase uid it belongs to,
     * and the store refuses it to any other account.
     */
    const val SCHOOL_CONNECTION_PREFIX = "school_connection_"

    /**
     * Prefix of the EduPage school connections, one key each: the same record as
     * [SCHOOL_CONNECTION_PREFIX]'s, plus the parent's password and the session cookies EduPage's
     * sign-in needs (it has no refresh token to keep instead). Sealed in the same store, and
     * **exempt from `EncryptedPreferences.clear()` for the same reason**; the same three places
     * forget it explicitly through `SchoolConnectionStore.clearAll()` or its prefix.
     */
    const val EDUPAGE_CONNECTION_PREFIX = "school_edupage_connection_"
}
