package com.coparently.app.presentation.event

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Title
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.coparently.app.data.platform.logger
import com.coparently.app.domain.changerequests.AnswerByPick
import com.coparently.app.domain.changerequests.RequestCap
import com.coparently.app.domain.events.AllDayEvent
import com.coparently.app.domain.family.FamilyMemberRef
import com.coparently.app.domain.files.RecordPhotoCodec
import com.coparently.app.domain.files.RecordPhotoKind
import com.coparently.app.domain.model.Event
import com.coparently.app.domain.time.wallClockNow
import com.coparently.app.presentation.calendar.CalendarViewModel
import com.coparently.app.presentation.common.AdaptiveOptionRow
import com.coparently.app.presentation.common.AdaptiveSwitch
import com.coparently.app.presentation.common.AnswerByField
import com.coparently.app.presentation.common.AnswerByPickSaver
import com.coparently.app.presentation.common.AppIcon
import com.coparently.app.presentation.common.AppSnackbarHost
import com.coparently.app.presentation.common.BarAction
import com.coparently.app.presentation.common.CoParentHeaderViewModel
import com.coparently.app.presentation.common.EventTypeIcons
import com.coparently.app.presentation.common.FamilyMemberChips
import com.coparently.app.presentation.common.FamilyMemberRefListSaver
import com.coparently.app.presentation.common.FormSave
import com.coparently.app.presentation.common.FormTopBar
import com.coparently.app.presentation.common.FullScreenImageDialog
import com.coparently.app.presentation.common.LocalAppMessages
import com.coparently.app.presentation.common.LocalDatePickerDialog
import com.coparently.app.presentation.common.LocalDateSaver
import com.coparently.app.presentation.common.LocalTimeSaver
import com.coparently.app.presentation.common.NewEventTypeDialog
import com.coparently.app.presentation.common.NullableLocalDateSaver
import com.coparently.app.presentation.common.SectionGroup
import com.coparently.app.presentation.common.SectionRow
import com.coparently.app.presentation.common.StickyActionBar
import com.coparently.app.presentation.common.eventTypeLabel
import com.coparently.app.presentation.common.nativeControls
import com.coparently.app.presentation.common.rememberAnswerByOffer
import com.coparently.app.presentation.common.rememberDiscardGuard
import com.coparently.app.presentation.common.rememberParentNames
import com.coparently.app.presentation.common.rememberRecordPhoto
import com.coparently.app.presentation.common.shellDrawsBars
import com.coparently.app.presentation.common.toggling
import com.coparently.app.presentation.components.TimePickerDialog
import com.coparently.app.presentation.platform.AppImage
import com.coparently.app.presentation.platform.LocalFilePicker
import com.coparently.app.presentation.platform.LocalPlatformImages
import com.coparently.app.presentation.theme.IconSizes
import com.coparently.app.presentation.theme.Motion
import com.coparently.app.presentation.theme.ParentColors
import com.coparently.app.presentation.theme.ScreenContainerColor
import com.coparently.app.presentation.theme.Spacing
import com.coparently.app.presentation.theme.dimensions
import com.coparently.app.presentation.theme.labelLargeEmphasized
import com.coparently.app.resources.Res
import com.coparently.app.resources.event_all_day
import com.coparently.app.resources.event_delete
import com.coparently.app.resources.event_form_add_description
import com.coparently.app.resources.event_form_assigned_to
import com.coparently.app.resources.event_form_attach_photo
import com.coparently.app.resources.event_form_cancel
import com.coparently.app.resources.event_form_cd_assign_to
import com.coparently.app.resources.event_form_cd_delete_event
import com.coparently.app.resources.event_form_cd_description_icon
import com.coparently.app.resources.event_form_cd_error
import com.coparently.app.resources.event_form_cd_event_type
import com.coparently.app.resources.event_form_cd_label_icon
import com.coparently.app.resources.event_form_cd_not_selected
import com.coparently.app.resources.event_form_cd_remove_photo
import com.coparently.app.resources.event_form_cd_request_change
import com.coparently.app.resources.event_form_cd_select_date
import com.coparently.app.resources.event_form_cd_select_end_date
import com.coparently.app.resources.event_form_cd_select_end_time
import com.coparently.app.resources.event_form_cd_select_start_time
import com.coparently.app.resources.event_form_cd_selected
import com.coparently.app.resources.event_form_cd_selected_icon
import com.coparently.app.resources.event_form_cd_title_icon
import com.coparently.app.resources.event_form_change_photo
import com.coparently.app.resources.event_form_clear
import com.coparently.app.resources.event_form_delete_dialog_message
import com.coparently.app.resources.event_form_delete_dialog_title
import com.coparently.app.resources.event_form_delete_failed
import com.coparently.app.resources.event_form_description_coparent_hint
import com.coparently.app.resources.event_form_description_too_long
import com.coparently.app.resources.event_form_draft_restored
import com.coparently.app.resources.event_form_end_before_start
import com.coparently.app.resources.event_form_ends
import com.coparently.app.resources.event_form_event_deleted
import com.coparently.app.resources.event_form_event_type
import com.coparently.app.resources.event_form_field_description_label
import com.coparently.app.resources.event_form_field_description_placeholder
import com.coparently.app.resources.event_form_field_title_label
import com.coparently.app.resources.event_form_field_title_placeholder
import com.coparently.app.resources.event_form_for_members
import com.coparently.app.resources.event_form_important_description
import com.coparently.app.resources.event_form_important_description_named
import com.coparently.app.resources.event_form_important_helper
import com.coparently.app.resources.event_form_important_title
import com.coparently.app.resources.event_form_not_found
import com.coparently.app.resources.event_form_ok
import com.coparently.app.resources.event_form_owner_unknown
import com.coparently.app.resources.event_form_photo
import com.coparently.app.resources.event_form_photo_upload_failed
import com.coparently.app.resources.event_form_pickup
import com.coparently.app.resources.event_form_pickup_confirm
import com.coparently.app.resources.event_form_pickup_confirmed_by
import com.coparently.app.resources.event_form_pickup_not_confirmed
import com.coparently.app.resources.event_form_pickup_undo
import com.coparently.app.resources.event_form_private_description
import com.coparently.app.resources.event_form_private_title
import com.coparently.app.resources.event_form_reminder
import com.coparently.app.resources.event_form_repeat
import com.coparently.app.resources.event_form_repeat_forever
import com.coparently.app.resources.event_form_repeat_until
import com.coparently.app.resources.event_form_save
import com.coparently.app.resources.event_form_save_failed
import com.coparently.app.resources.event_form_starts
import com.coparently.app.resources.event_form_title_edit
import com.coparently.app.resources.event_form_title_empty
import com.coparently.app.resources.event_form_title_new
import com.coparently.app.resources.event_form_title_too_long
import com.coparently.app.resources.event_reminder_10_min
import com.coparently.app.resources.event_reminder_1_day
import com.coparently.app.resources.event_reminder_1_hour
import com.coparently.app.resources.event_reminder_2_hours
import com.coparently.app.resources.event_reminder_30_min
import com.coparently.app.resources.event_reminder_none
import com.coparently.app.resources.event_repeat_biweekly
import com.coparently.app.resources.event_repeat_daily
import com.coparently.app.resources.event_repeat_monthly
import com.coparently.app.resources.event_repeat_none
import com.coparently.app.resources.event_repeat_weekly
import com.coparently.app.resources.event_type_new
import com.coparently.app.resources.friend_event_participates
import com.coparently.app.resources.image_viewer_open
import com.coparently.app.resources.parent_label_slot_first
import com.coparently.app.resources.parent_label_slot_second
import com.coparently.app.utils.ReaderDateText
import com.coparently.app.utils.ValidationResult
import com.coparently.app.utils.ValidationUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Reminder lead-time options offered in the event form, in minutes before the
 * event start (null = no reminder), paired with the label resource.
 * Stored as [Event.reminderMinutes].
 */
private val REMINDER_OPTIONS: List<Pair<Int?, StringResource>> = listOf(
    null to Res.string.event_reminder_none,
    10 to Res.string.event_reminder_10_min,
    30 to Res.string.event_reminder_30_min,
    60 to Res.string.event_reminder_1_hour,
    120 to Res.string.event_reminder_2_hours,
    1440 to Res.string.event_reminder_1_day
)

/**
 * The reminder a new event opens with: 30 minutes before (owner decisions: 9 November 2026, every
 * event should remind unless the parent says otherwise; 24 November 2026, half an hour rather than
 * an hour). One of [REMINDER_OPTIONS], so the row names it. An edit keeps what the event holds,
 * None included, and imports set none.
 */
internal const val DEFAULT_REMINDER_MINUTES = 30

/**
 * Whether the parent-owner picker (the two animated cards) should render.
 *
 * **Only when the form has no other way to name an owner** (21 October 2026, Zuzana's test: the
 * "Assigned to" choice is gone). Whose day an event falls on is decided for the parent — the
 * family's schedule for the start date, else their own slot ([autoEventOwner]) — so the picker is
 * left only as the escape for an account whose own slot never resolves, which would otherwise sit
 * in front of a Save that stays disabled.
 *
 * A plain function, not inlined into the `if`, so the property that decides it can be pinned in
 * a JVM test — this repo has no Compose UI tests, so an expression that only lives inside the
 * composable is untestable.
 *
 * Gated on [parentsLoaded] first: before `ParentsSource`'s upstream has emitted, `Parents()`
 * reads exactly like an unpaired, unresolved account (`isPaired = false`, no owner), so without
 * this the picker would render on every first composition and vanish the instant the real answer
 * arrives.
 *
 * The second half is deliberately not `parentOwner == null`. [parentOwner] starts null and is
 * only filled by a `LaunchedEffect` that runs *after* the composition in which `parents` first
 * resolves — so for an unpaired account whose slot already resolved, `parentOwner == null` is
 * still true for that one composition, and the picker would flash open for a frame anyway.
 * [currentUserSlot] is the same value that effect is about to assign [parentOwner] to, so
 * falling back to it answers "is there really nobody to choose between yet" without waiting a
 * frame for the effect to catch up: [parentOwner] takes priority once it diverges from
 * [currentUserSlot] (a loaded event, a restored draft, a manual pick), and only when neither is
 * known does the picker stay up to give the user a way to fill it in themselves.
 */
internal fun showParentOwnerSelector(
    parentsLoaded: Boolean,
    parentOwner: String?,
    currentUserSlot: String?
): Boolean = parentsLoaded && (parentOwner ?: currentUserSlot) == null

/**
 * Whose day a new event falls on, chosen for the parent (21 October 2026): the parent the
 * family's schedule gives the start date to, swaps included, else the parent creating it.
 *
 * On the co-parent's day it waits for their answer unless it is marked important
 * ([com.coparently.app.domain.events.EventAcceptanceTransition.required]).
 *
 * @param custodyParent The slot `CustodyResolver` answers for the start date, or null.
 * @param mySlot The signed-in parent's own slot, or null while it resolves.
 */
internal fun autoEventOwner(custodyParent: String?, mySlot: String?): String? = custodyParent ?: mySlot

/**
 * Whether a description typed now will be read by the co-parent when they answer (phase 2, spec
 * §5.2): the same rule as [com.coparently.app.domain.events.EventAcceptanceTransition.required], for
 * a new event — paired, not private, not important, and on the co-parent's days. An edit never asks
 * again, so it answers false; so does an owner or a slot not known yet.
 *
 * @param isNewEvent Whether the form creates an event rather than editing one.
 * @param mySlot The signed-in parent's own slot.
 */
@Suppress("LongParameterList") // the rule's own inputs, each pinned by a test
internal fun descriptionReachesCoParent(
    isNewEvent: Boolean,
    isPaired: Boolean,
    isPrivate: Boolean,
    isImportant: Boolean,
    parentOwner: String?,
    mySlot: String?
): Boolean = isNewEvent && isPaired && !isPrivate && !isImportant &&
    !parentOwner.isNullOrBlank() && !mySlot.isNullOrBlank() && parentOwner != mySlot

/**
 * Screen for adding or editing an event.
 * Modernized with Material 3 design, date/time pickers, and validation.
 * Based on Design Roadmap Day 3: Forms & Input.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AddEditEventScreen(
    eventId: String?,
    initialDate: LocalDate? = null,
    initialHour: Int? = null,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onRequestChange: ((String) -> Unit)? = null,
    viewModel: EventViewModel = koinViewModel(),
    friendViewModel: com.coparently.app.presentation.friends.FriendViewModel = koinViewModel()
) {
    val haptic = LocalHapticFeedback.current
    // The family's live calendar friends (item 16). Empty for most families, which is why the
    // participation toggle below is absent rather than disabled when there is nobody to name.
    val calendarFriends by friendViewModel.friends.collectAsState()
    // Whose day the start date is, for a new event's owner (autoEventOwner).
    val ownerViewModel: EventOwnerViewModel = koinViewModel()
    // The co-parent's shared calendar, for the warning under the Important switch (design
    // 2026-12-04, § Event form). It only warns; Save never reads it.
    val coParentCalendar: CoParentHeaderViewModel = koinViewModel()
    val coParentForm by coParentCalendar.form.collectAsState()
    val parentNames = rememberParentNames(viewModel.parents.collectAsState().value)
    // The signed-in parent - the one source of truth for "who am I" already threaded into this
    // screen (see ParentsSource). Nothing here learns the signed-in slot any other way.
    val currentUser = parentNames.parents.me
    // Whether there is a co-parent at all - what decides whether a new event can wait for one.
    // Deliberately not "parentNames.parents.coParent != null": a legacy pair (paired before slot
    // assignment shipped) has a real co-parent but a null Parents.coParent.
    val isPaired = parentNames.parents.isPaired
    // Whether Parents() is a real answer yet. Parents() itself - the synthetic value every
    // stateIn seeds with - is indistinguishable from "an unpaired, unresolved account" without
    // this: both have isPaired = false and me = null. Gating the selector on it too is what
    // stops the two-card block from rendering for one frame and then disappearing on every
    // first composition.
    val parentsLoaded = parentNames.parents.loaded

    // The fields are saveable (D-11): turning the phone used to reload an edited event from Room
    // over the parent's changes. `seeded` below makes the load and the draft restore run once.
    var title by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    // Yours unless you say otherwise. Hardcoding "mom" here meant every event either parent
    // created was attributed to the same person. Seeded from the signed-in user's slot, which
    // is unknown (null) until ParentsSource resolves it - Save stays disabled until then
    // (see isFormValid) rather than silently falling back to "mom".
    var parentOwner by rememberSaveable { mutableStateOf(currentUser?.slot) }
    var eventType by rememberSaveable { mutableStateOf("general") }
    // Snapshot of the loaded event so saving preserves sync/sharing fields
    var existingEvent by remember { mutableStateOf<Event?>(null) }
    // MVP1 fields: recurrence, reminder, privacy
    var recurrencePattern by rememberSaveable { mutableStateOf<String?>(null) }
    var recurrenceEndDate by rememberSaveable(stateSaver = NullableLocalDateSaver) { mutableStateOf<LocalDate?>(null) }
    var showRecurrenceEndPicker by remember { mutableStateOf(false) }
    var reminderMinutes by rememberSaveable {
        mutableStateOf<Int?>(if (eventId == null) DEFAULT_REMINDER_MINUTES else null)
    }
    var isPrivate by rememberSaveable { mutableStateOf(false) }
    var isImportant by rememberSaveable { mutableStateOf(false) }
    // Which calendar friend takes part, or null. Not an owner — see Event.friendParticipates.
    var friendParticipates by rememberSaveable { mutableStateOf<String?>(null) }
    // The family's children and pets, and which of them this event is about. Empty is the whole
    // family — a different question from parentOwner, which is the custody slot whose day it
    // falls on. The picker renders nothing below two members, so nothing is asked of a family
    // with one child.
    val familyMembers by viewModel.familyMembers.collectAsState()
    var forMembers by rememberSaveable(stateSaver = FamilyMemberRefListSaver) {
        mutableStateOf(emptyList<FamilyMemberRef>())
    }
    // Event photo: URL of an already-attached image, and a freshly picked local image
    // (not yet uploaded). Picking a new one supersedes the existing image on save.
    var existingImageUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var pickedImageUri by rememberSaveable { mutableStateOf<String?>(null) }
    // Custom event types are read from encrypted prefs; load them off the main thread
    // so opening the screen isn't blocked by the (synchronous) decrypt on first composition.
    var customEventTypes by remember { mutableStateOf<List<String>>(emptyList()) }
    var customEventTypeIcons by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var addingEventType by rememberSaveable { mutableStateOf(false) }
    // As ISO text (`DateTimeSavers.kt`), never by Java serialization, which R8 can break.
    var startDate by rememberSaveable(stateSaver = LocalDateSaver) { mutableStateOf(initialDate ?: systemToday()) }
    var startTime by rememberSaveable(initialHour, initialDate, stateSaver = LocalTimeSaver) {
        mutableStateOf(initialHour?.let { LocalTime(it, 0) } ?: defaultStartTime(wallClockNow().time))
    }
    var endTime by rememberSaveable(initialHour, stateSaver = LocalTimeSaver) {
        mutableStateOf(defaultEndTime(startTime))
    }

    // The end date is kept as the days it lies after the start date (a weekend away, an overnight
    // stay), so moving the start date moves the end with it. An edited event keeps its span and,
    // while its end time and end date are untouched, an end it never had. Saving `startDate` with
    // the end time used to cut a multi-day event to one day.
    var endDaySpan by rememberSaveable { mutableIntStateOf(0) }
    var keepNoEnd by rememberSaveable { mutableStateOf(false) }
    // All day saves the start date's midnight and the end date's last minute (`AllDayEvent`); the
    // times stay in the form, hidden, so turning it off gives them back.
    var allDay by rememberSaveable { mutableStateOf(false) }

    var showDatePicker by remember { mutableStateOf(false) }
    var showEndDatePicker by remember { mutableStateOf(false) }
    // A description is one tap away rather than a box on every new event (UX audit H5); an event
    // that has one shows it.
    var descriptionOpen by rememberSaveable { mutableStateOf(false) }
    var showStartTimePicker by remember { mutableStateOf(false) }
    var showEndTimePicker by remember { mutableStateOf(false) }

    // What picking each date and time does, whether in Material's dialogs or in the iPhone's
    // compact pickers on the rows themselves: one rule for both.
    val pickStartDate: (LocalDate) -> Unit = { startDate = it }
    // The span is what is kept, so a later start date carries the end along.
    val pickEndDate: (LocalDate) -> Unit = {
        endDaySpan = endDaySpanFor(startDate, it)
        keepNoEnd = false
    }
    val pickStartTime: (LocalTime) -> Unit = { selectedTime ->
        startTime = selectedTime
        // Auto-adjust end time if it's before start time (on a same-day event: an
        // overnight one ends earlier in the day than it starts)
        if (endDaySpan == 0 && endTime < startTime) {
            endTime = startTime.plusHour()
        }
    }
    val pickEndTime: (LocalTime) -> Unit = { selectedTime ->
        endTime = selectedTime
        keepNoEnd = false
    }

    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val focusManager = LocalFocusManager.current
    val dims = dimensions()
    // The system's photo picker (`PickVisualMedia`, images only, on Android); where there is none
    // (the iPhone until phase 3) the photo section offers no attach button.
    val filePicker = LocalFilePicker.current
    val photoPicker = filePicker.rememberImagePicker { uri -> pickedImageUri = uri }
    val snackbarHostState = remember { SnackbarHostState() }
    val appMessages = LocalAppMessages.current
    var isSaving by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }
    // Set when a saved draft was auto-restored into a blank "New Event", so the user
    // gets a subtle, dismissible hint (with a Clear action) instead of a silent prefill.
    var draftRestored by remember { mutableStateOf(false) }

    // Strings used inside non-composable lambdas/effects must be resolved here,
    // in composable scope (stringResource cannot be called in those lambdas).
    val endBeforeStartMessage = stringResource(Res.string.event_form_end_before_start)
    val draftRestoredMessage = stringResource(Res.string.event_form_draft_restored)
    val draftClearLabel = stringResource(Res.string.event_form_clear)
    // The validator's own messages are English; it decides, these say it (CQ-14).
    val titleEmptyMessage = stringResource(Res.string.event_form_title_empty)
    val titleTooLongMessage = stringResource(
        Res.string.event_form_title_too_long,
        ValidationUtils.MAX_TITLE_LENGTH
    )
    val descriptionTooLongMessage = stringResource(
        Res.string.event_form_description_too_long,
        ValidationUtils.MAX_DESCRIPTION_LENGTH
    )
    val photoUploadFailedMessage = stringResource(Res.string.event_form_photo_upload_failed)
    val saveFailedMessage = stringResource(Res.string.event_form_save_failed)
    val eventDeletedMessage = stringResource(Res.string.event_form_event_deleted)
    val notFoundMessage = stringResource(Res.string.event_form_not_found)
    val deleteFailedMessage = stringResource(Res.string.event_form_delete_failed)

    // Validation states
    var titleError by remember { mutableStateOf<String?>(null) }
    var descriptionError by remember { mutableStateOf<String?>(null) }
    var showTimeValidationError by remember { mutableStateOf(false) }
    var timeValidationMessage by remember { mutableStateOf("") }

    // Validate title
    fun validateTitle(): Boolean {
        val result = ValidationUtils.validateEventTitle(title)
        titleError = when {
            result is ValidationResult.Success -> null
            title.isBlank() -> titleEmptyMessage
            else -> titleTooLongMessage
        }
        return result is ValidationResult.Success
    }

    // Validate description
    fun validateDescription(): Boolean {
        val result = ValidationUtils.validateDescription(description)
        descriptionError = if (result is ValidationResult.Error) descriptionTooLongMessage else null
        return result is ValidationResult.Success
    }

    // Time validation effect
    LaunchedEffect(startTime, endTime, startDate, endDaySpan, keepNoEnd, allDay) {
        val startDateTime = formStartDateTime(startDate, startTime, allDay)
        val endDateTime = formEndDateTime(startDate, endTime, endDaySpan, keepNoEnd, allDay)

        if (endDateTime != null && endDateTime <= startDateTime) {
            showTimeValidationError = true
            timeValidationMessage = endBeforeStartMessage
        } else {
            showTimeValidationError = false
            timeValidationMessage = ""
        }
    }

    // Validation
    val isTitleValid = title.isNotBlank() && titleError == null
    // parentOwner != null: nothing may quietly fall back to a hardcoded slot again. Not
    // unreachable in practice: UserRepositoryImpl deliberately creates no Room row for a user
    // it cannot name, so `me` (and therefore parentOwner) can stay null indefinitely, not just
    // for the usual first-frame beat. See the selector below and the message next to Save for
    // what the user sees while that's true.
    val isFormValid = isTitleValid && descriptionError == null && !showTimeValidationError && parentOwner != null

    // Load user-defined event types asynchronously (encrypted-prefs read off Main)
    LaunchedEffect(Unit) {
        customEventTypes = withContext(Dispatchers.IO) { viewModel.customEventTypes() }
        customEventTypeIcons = withContext(Dispatchers.IO) { viewModel.customEventTypeIcons() }
    }

    // Seed the owner from the signed-in user's slot once ParentsSource resolves it, as long as
    // nothing has claimed the field yet. Not restricted to a brand new event: an existing event
    // whose load already set parentOwner (see the eventId effect below, which assigns
    // unconditionally) makes this a no-op forever after, since the field is then never null
    // again - so it cannot overwrite a loaded owner, a draft restore, or a manual pick,
    // regardless of the order these effects resolve in. Leaving it unrestricted is what lets an
    // existing event whose load *fails* (getEventById returns null, parentOwner never gets set)
    // still end up with an owner once the signed-in user's own slot resolves, instead of being
    // stuck at null forever.
    LaunchedEffect(currentUser) {
        if (parentOwner == null) {
            parentOwner = currentUser?.slot
        }
    }

    // A new event's owner follows its start date: whose day the family's schedule gives it, else
    // the parent's own (21 October 2026 — the "Assigned to" choice is gone). An edit keeps the
    // owner it was saved with; moving it would re-colour, and re-ask about, an agreed event.
    LaunchedEffect(startDate, currentUser?.slot) {
        if (eventId == null) {
            autoEventOwner(ownerViewModel.custodyParentOn(startDate), currentUser?.slot)?.let {
                parentOwner = it
            }
        }
    }

    // Load event if editing, or load draft if creating new event
    // Issue 1.3: Draft saving functionality
    // Once per form, not once per composition: after a rotation the saved fields already hold
    // what the parent typed, so the event is re-read only as the snapshot a save copies from.
    var seeded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(eventId) {
        if (eventId != null) {
            scope.launch {
                val event = viewModel.getEventById(eventId)
                event?.let {
                    existingEvent = it
                    if (seeded) return@let
                    seeded = true
                    title = it.title
                    description = it.description ?: ""
                    parentOwner = it.parentOwner
                    eventType = it.eventType
                    startDate = it.startDateTime.date
                    startTime = it.startDateTime.time
                    endTime = it.endDateTime?.time ?: startTime.plusHour()
                    endDaySpan = endDaySpanOf(it)
                    keepNoEnd = it.endDateTime == null
                    allDay = AllDayEvent.isAllDay(it)
                    recurrencePattern = if (it.isRecurring) it.recurrencePattern else null
                    recurrenceEndDate = it.recurrenceEndDate
                    reminderMinutes = it.reminderMinutes
                    isPrivate = it.isPrivate
                    isImportant = it.isImportant
                    friendParticipates = it.friendParticipates
                    forMembers = it.forMembers
                    existingImageUrl = it.imageUrl
                }
            }
        } else if (initialDate == null && initialHour == null && !seeded) {
            // Restore a saved draft only for a blank new event (opened via the "+" button).
            // When the user taps a specific time slot, that slot must be respected — the
            // draft's date/time must not override it (this was the "tap 15:00 -> 09:00" bug).
            seeded = true
            scope.launch {
                val draft = withContext(Dispatchers.IO) { viewModel.loadEventDraft() }
                draft?.let {
                    title = it.title
                    description = it.description
                    parentOwner = it.parentOwner
                    eventType = it.eventType
                    // The ISO text `java.time` wrote and read ("2026-05-13", "09:00"), which
                    // kotlinx-datetime's ISO formats write and read alike.
                    startDate = LocalDate.parse(it.startDate)
                    startTime = LocalTime.parse(it.startTime)
                    endTime = LocalTime.parse(it.endTime)
                    endDaySpan = it.endDaySpan.coerceAtLeast(0)
                    allDay = it.allDay
                    // Only surface the hint when the draft actually carried content the
                    // user would recognise, not for an empty auto-saved shell.
                    if (it.title.isNotBlank() || it.description.isNotBlank()) {
                        draftRestored = true
                    }
                }
            }
        }
    }

    // Notify the user that an unsaved draft was restored, and offer to discard it.
    LaunchedEffect(draftRestored) {
        if (draftRestored) {
            val result = snackbarHostState.showSnackbar(
                message = draftRestoredMessage,
                actionLabel = draftClearLabel,
                duration = SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed) {
                title = ""
                description = ""
                parentOwner = currentUser?.slot
                eventType = "general"
                startDate = initialDate ?: systemToday()
                startTime = defaultStartTime(wallClockNow().time)
                endTime = defaultEndTime(startTime)
                endDaySpan = 0
                keepNoEnd = false
                allDay = false
                recurrencePattern = null
                recurrenceEndDate = null
                reminderMinutes = DEFAULT_REMINDER_MINUTES
                isPrivate = false
                isImportant = false
                friendParticipates = null
                forMembers = emptyList()
                viewModel.clearEventDraft()
            }
            draftRestored = false
        }
    }

    // Auto-save draft when fields change (debounced)
    // Issue 1.3: Draft saving functionality
    LaunchedEffect(title, description, parentOwner, eventType, startDate, startTime, endTime, endDaySpan, allDay) {
        // parentOwner can still be null for a beat while ParentsSource resolves the signed-in
        // slot; a draft needs an owner to be worth anything, so skip the save rather than
        // stamp a placeholder.
        val ownerForDraft = parentOwner
        if (eventId == null && ownerForDraft != null) { // Only save draft for new events
            kotlinx.coroutines.delay(1000) // Debounce 1 second
            viewModel.saveEventDraft(
                EventDraft(
                    title = title,
                    description = description,
                    parentOwner = ownerForDraft,
                    eventType = eventType,
                    startDate = startDate.toString(),
                    startTime = startTime.toString(),
                    endTime = endTime.toString(),
                    endDaySpan = endDaySpan,
                    allDay = allDay
                )
            )
        }
    }

    // Asked before an edit is dropped (D-11). A new event needs no question: its draft is saved
    // as the parent types and comes back on the next "+", which is what Issue 1.3 built.
    val formFields = EventFields(
        title = title,
        description = description,
        parentOwner = parentOwner,
        eventType = eventType,
        startDate = startDate,
        startTime = startTime,
        endTime = endTime,
        endDaySpan = endDaySpan,
        allDay = allDay,
        recurrencePattern = recurrencePattern,
        recurrenceEndDate = recurrenceEndDate,
        reminderMinutes = reminderMinutes,
        isPrivate = isPrivate,
        isImportant = isImportant,
        friendParticipates = friendParticipates,
        forMembers = forMembers,
        imageUrl = existingImageUrl,
        newImage = pickedImageUri
    )
    val editsUnsaved = existingEvent?.let { EventFields.of(it) != formFields } ?: false
    // A new event on the co-parent's days waits for their answer (phase 3a): the parent is asked when
    // it should be answered by, under the same rule that tells them the description will be read.
    val waitsForCoParent =
        descriptionReachesCoParent(eventId == null, isPaired, isPrivate, isImportant, parentOwner, currentUser?.slot)
    var answerBy by rememberSaveable(stateSaver = AnswerByPickSaver) { mutableStateOf(AnswerByPick.DEFAULT) }
    val leave = rememberDiscardGuard(dirty = editsUnsaved && !isSaving && !isDeleting, onLeave = onCancel)

    // Shared save routine for the top-bar check and the sticky bottom Save button
    val performSave: () -> Unit = performSave@{
        // Run both validations (no short-circuit) so each field shows its error
        val isTitleValidated = validateTitle()
        val isDescriptionValidated = validateDescription()
        val isValidated = isTitleValidated && isDescriptionValidated
        if (!isFormValid || !isValidated || isSaving) {
            return@performSave
        }
        // isFormValid already guarantees parentOwner != null, but it is a mutable Compose state
        // var and cannot be smart-cast from that boolean, so pin it to a local val here for the
        // Event construction below. The elvis branch is unreachable given the guard above.
        val ownerSlot = parentOwner ?: return@performSave
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        isSaving = true
        scope.launch {
            try {
                // Preserve sync/sharing fields of the loaded event when editing;
                // rebuilding from defaults would wipe sharedWith/permissions
                val base = existingEvent
                // Resolve the id up front so a newly picked image can be uploaded under
                // the same event id before the event is persisted.
                val resolvedId = base?.id ?: eventId ?: newEventId()

                // Resolve the final image reference: a freshly picked image is uploaded (best
                // effort — a failure keeps the previous image and still saves the event);
                // clearing or replacing the image removes the old object from storage, since
                // every upload is a new object (L-4). A legacy download URL is dropped here: it
                // was never shown, and `purgeLegacyPhotoPaths` removes its object.
                val originalImageUrl = base?.imageUrl
                val keptImage = existingImageUrl?.takeIf { RecordPhotoCodec.isReference(it) }
                var imageUploadFailed = false
                val picked = pickedImageUri
                val finalImageUrl = if (picked != null) {
                    try {
                        viewModel.uploadEventImage(resolvedId, base?.familyId, picked)
                    } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                        // Log the cause: this failure used to be swallowed silently, which left
                        // "Photo upload failed" as the only evidence anywhere in the system.
                        logger.e("CoPlanlyUpload", "Event image upload failed", e)
                        imageUploadFailed = true
                        keptImage
                    }
                } else {
                    keptImage
                }
                if (originalImageUrl != null && finalImageUrl != originalImageUrl) {
                    viewModel.deleteEventImage(originalImageUrl, base?.familyId)
                }

                val event = (
                    base ?: Event(
                        id = resolvedId,
                        title = "",
                        startDateTime = wallClockNow(),
                        eventType = "general",
                        parentOwner = ownerSlot,
                        createdAt = wallClockNow(),
                        updatedAt = wallClockNow()
                    )
                    ).copy(
                    title = title,
                    description = description.ifEmpty { null },
                    startDateTime = formStartDateTime(startDate, startTime, allDay),
                    endDateTime = formEndDateTime(startDate, endTime, endDaySpan, keepNoEnd, allDay),
                    eventType = eventType,
                    parentOwner = ownerSlot,
                    isRecurring = recurrencePattern != null,
                    recurrencePattern = recurrencePattern,
                    recurrenceEndDate = recurrenceEndDate,
                    reminderMinutes = reminderMinutes,
                    isPrivate = isPrivate,
                    isImportant = isImportant,
                    friendParticipates = friendParticipates,
                    forMembers = forMembers,
                    imageUrl = finalImageUrl,
                    updatedAt = wallClockNow()
                )

                if (eventId == null) {
                    viewModel.createEvent(event, answerBy.takeIf { waitsForCoParent })
                } else {
                    viewModel.updateEvent(event)
                }

                // Clear draft after successful save
                if (eventId == null) {
                    viewModel.clearEventDraft()
                }

                // Leave immediately. `showSnackbar` suspends until the snackbar is dismissed or
                // times out, so confirming the save here used to hold the editor open for the
                // snackbar's full duration — about 4.5s normally and 14.5s when a photo upload
                // had also failed — long after the event itself was written. The saved event is
                // its own confirmation once the calendar is back.
                //
                // The upload warning still has to reach the user, so it goes out through the
                // app's message host, which survives navigation (D-25; it was a Toast). This
                // matches AddExpenseScreen's receipt-upload warning.
                if (imageUploadFailed) {
                    appMessages?.show(photoUploadFailedMessage)
                }
                onSave()
            } catch (e: Exception) {
                // Re-enable Save before the snackbar, not after: this suspends for the
                // snackbar's lifetime and used to leave the button dead in the meantime.
                isSaving = false
                snackbarHostState.showSnackbar(
                    // Not `e.message`: that is the exception's English text (CQ-14).
                    message = saveFailedMessage,
                    duration = SnackbarDuration.Long
                )
            }
        }
    }

    Scaffold(
        containerColor = ScreenContainerColor,
        // A back gesture over unsaved edits shrinks the form before it asks (D-11).
        modifier = Modifier.then(leave.backPreview),
        topBar = {
            val canRequestChange = eventId != null && onRequestChange != null && existingEvent?.isPrivate == false
            val requestChange: () -> Unit = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (eventId != null) onRequestChange?.invoke(eventId)
            }
            val askToDelete: () -> Unit = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                showDeleteDialog = true
            }
            val requestChangeLabel = stringResource(Res.string.event_form_cd_request_change)
            val deleteLabel = stringResource(Res.string.event_form_cd_delete_event)
            // On the iPhone the form is a sheet: a cross, the two actions and Save in its bar
            // (FormTopBar); on Android the bar it always drew, Save staying the sticky button.
            FormTopBar(
                title = if (eventId == null) {
                    stringResource(Res.string.event_form_title_new)
                } else {
                    stringResource(Res.string.event_form_title_edit)
                },
                backLabel = stringResource(Res.string.event_form_cancel),
                onLeave = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    leave()
                },
                save = FormSave(
                    label = stringResource(Res.string.event_form_save),
                    onClick = performSave,
                    // Exactly when the sticky button is: enabled && !busy.
                    enabled = isFormValid && !isDeleting && !isSaving
                ),
                shellActions = listOfNotNull(
                    BarAction(
                        label = requestChangeLabel,
                        icon = Icons.Default.SwapHoriz,
                        sfSymbol = "arrow.left.arrow.right",
                        onClick = requestChange,
                        enabled = !isDeleting && !isSaving
                    ).takeIf { canRequestChange },
                    BarAction(
                        label = deleteLabel,
                        icon = Icons.Default.Delete,
                        sfSymbol = "trash",
                        onClick = askToDelete,
                        enabled = !isDeleting && !isSaving
                    ).takeIf { eventId != null }
                ),
                androidTitle = {
                    Text(
                        if (eventId == null) {
                            stringResource(Res.string.event_form_title_new)
                        } else {
                            stringResource(Res.string.event_form_title_edit)
                        },
                        style = MaterialTheme.typography.headlineSmall
                    )
                },
                androidActions = {
                    // Propose a time change to the co-parent (only for existing shared events)
                    if (canRequestChange) {
                        IconButton(onClick = requestChange, enabled = !isDeleting && !isSaving) {
                            AppIcon(
                                imageVector = Icons.Default.SwapHoriz,
                                contentDescription = requestChangeLabel
                            )
                        }
                    }

                    // Delete button (only when editing existing event)
                    if (eventId != null) {
                        IconButton(onClick = askToDelete, enabled = !isDeleting && !isSaving) {
                            if (isDeleting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    color = MaterialTheme.colorScheme.error,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                AppIcon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = deleteLabel,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }

                    // Saving is done via the sticky "Save event" button at the bottom;
                    // a duplicate check-mark here was two controls for one action.
                }
            )
        },
        snackbarHost = {
            AppSnackbarHost(hostState = snackbarHostState)
        },
        bottomBar = {
            // Sticky Save: the primary action stays reachable without scrolling
            // back to the top-bar check icon on this long form
            StickyActionBar(
                label = stringResource(Res.string.event_form_save),
                onClick = performSave,
                enabled = isFormValid && !isDeleting,
                busy = isSaving,
                // parentOwner == null is not just a first-frame beat: an account whose
                // profile UserRepositoryImpl declined to name (see isFormValid) can sit here
                // indefinitely. Save being merely disabled would leave no clue why - this
                // says what's missing, next to the selector that (per showParentOwnerSelector) is
                // showing precisely so there's something to do about it.
                // On the iPhone the bar draws no notice: the form says it at its end instead.
                notice = if (parentOwner == null) {
                    { OwnerUnknownNotice() }
                } else {
                    null
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(scrollState)
                .padding(dims.paddingMedium),
            verticalArrangement = Arrangement.spacedBy(dims.paddingMedium + dims.paddingSmall / 2)
        ) {
            // Title Section
            OutlinedTextField(
                value = title,
                onValueChange = {
                    title = it
                    if (it.isNotEmpty()) {
                        validateTitle()
                    } else {
                        titleError = null
                    }
                },
                label = { Text(stringResource(Res.string.event_form_field_title_label)) },
                placeholder = { Text(stringResource(Res.string.event_form_field_title_placeholder)) },
                leadingIcon = {
                    AppIcon(
                        imageVector = Icons.Default.Title,
                        contentDescription = stringResource(Res.string.event_form_cd_title_icon)
                    )
                },
                isError = titleError != null,
                supportingText = if (titleError != null) {
                    {
                        Text(
                            text = titleError ?: "",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                } else {
                    null
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Next
                ),
                keyboardActions = KeyboardActions(
                    onNext = { focusManager.moveFocus(FocusDirection.Down) }
                )
            )

            // Description Section
            if (description.isNotEmpty() || descriptionOpen) {
                OutlinedTextField(
                    value = description,
                    onValueChange = {
                        description = it
                        validateDescription()
                    },
                    label = { Text(stringResource(Res.string.event_form_field_description_label)) },
                    placeholder = { Text(stringResource(Res.string.event_form_field_description_placeholder)) },
                    leadingIcon = {
                        AppIcon(
                            imageVector = Icons.Default.Description,
                            contentDescription = stringResource(Res.string.event_form_cd_description_icon)
                        )
                    },
                    isError = descriptionError != null,
                    supportingText = when {
                        descriptionError != null -> {
                            {
                                Text(
                                    text = descriptionError ?: "",
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        // The co-parent reads this when they answer the event (phase 2, spec §5.2),
                        // so the parent writing it is told before they write for themselves alone.
                        descriptionReachesCoParent(
                            isNewEvent = eventId == null,
                            isPaired = isPaired,
                            isPrivate = isPrivate,
                            isImportant = isImportant,
                            parentOwner = parentOwner,
                            mySlot = currentUser?.slot
                        ) -> {
                            {
                                Text(
                                    stringResource(
                                        Res.string.event_form_description_coparent_hint,
                                        parentNames.labelFor(parentOwner)
                                    )
                                )
                            }
                        }
                        else -> null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(dims.buttonHeight * 2.14f), // ~120dp for compact
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            focusManager.clearFocus() // Clear focus when Done is pressed
                        }
                    )
                )
            } else {
                TextButton(onClick = { descriptionOpen = true }) {
                    AppIcon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(IconSizes.Small)
                    )
                    Spacer(modifier = Modifier.width(Spacing.S))
                    Text(stringResource(Res.string.event_form_add_description))
                }
            }

            // Parent Owner Selection with animated cards, only as the escape for an account whose
            // own slot has not resolved: everyone else has their owner chosen for them from the
            // start date (autoEventOwner). See showParentOwnerSelector's KDoc.
            if (showParentOwnerSelector(parentsLoaded, parentOwner, currentUser?.slot)) {
                Text(
                    text = stringResource(Res.string.event_form_assigned_to),
                    style = MaterialTheme.typography.titleMedium
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.M)
                ) {
                    // Slots have an order, so when a card resolves to nobody a caption of
                    // "first"/"second" (never "You"/"Co-parent" positionally - an unpaired
                    // account's slot may be either one) tells the two cards apart. parentLabel
                    // itself is untouched: it still answers "who is this" and "we do not know"
                    // is the right answer to that question.
                    val slotFirst = stringResource(Res.string.parent_label_slot_first)
                    val slotSecond = stringResource(Res.string.parent_label_slot_second)
                    val selectedWord = stringResource(Res.string.event_form_cd_selected)
                    val notSelectedWord = stringResource(Res.string.event_form_cd_not_selected)
                    listOf(
                        "mom" to slotFirst,
                        "dad" to slotSecond
                    ).forEach { (value, ordinalLabel) ->
                        val label = if (parentNames.isKnown(value)) {
                            parentNames.labelFor(value)
                        } else {
                            ordinalLabel
                        }
                        val isSelected = parentOwner == value
                        val cardDescription = stringResource(
                            Res.string.event_form_cd_assign_to,
                            label,
                            if (isSelected) selectedWord else notSelectedWord
                        )
                        // A short tween, like every other selection in the app: this was the
                        // one bouncy spring, an overshoot no other control makes (D-25).
                        val scale by animateFloatAsState(
                            targetValue = if (isSelected) 1.05f else 1f,
                            animationSpec = tween(Motion.SHORT_MS),
                            label = "parentOwnerScale"
                        )

                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .height(dims.buttonHeight * 1.43f) // ~80dp for compact
                                .semantics {
                                    role = Role.RadioButton
                                    selected = isSelected
                                    contentDescription = cardDescription
                                }
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                },
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                parentOwner = value
                            },
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelected) {
                                    when (value) {
                                        "mom" -> ParentColors.container("mom", alpha = 0.2f)
                                        "dad" -> ParentColors.container("dad", alpha = 0.2f)
                                        else -> MaterialTheme.colorScheme.surfaceVariant
                                    }
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                }
                            ),
                            // Unified selected state for both parents: a thin 1.5dp accent
                            // outline over a tonal fill, no drop shadow. Previously the
                            // selected chip used a 2dp border + 4dp elevation, which — with
                            // the more saturated DadBlue — read as a heavy, un-Material box
                            // that didn't match the MomPink chip.
                            border = if (isSelected) {
                                BorderStroke(
                                    1.5.dp,
                                    when (value) {
                                        "mom" -> ParentColors.fill("mom")
                                        "dad" -> ParentColors.fill("dad")
                                        else -> MaterialTheme.colorScheme.primary
                                    }
                                )
                            } else {
                                null
                            },
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(Spacing.M),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                // One glyph for both slots. It used to be Face for slot 1 and
                                // Person for slot 2 - not a matched pair, and slot 2 was already
                                // indistinguishable from "unknown" because Person was the fallback
                                // too. A per-parent glyph is a third channel asserting exactly the
                                // distinction this app stopped asserting; the name and the colour
                                // carry the identity.
                                AppIcon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = stringResource(Res.string.event_form_cd_label_icon, label),
                                    tint = when (value) {
                                        "mom" -> ParentColors.fill("mom")
                                        "dad" -> ParentColors.fill("dad")
                                        else -> MaterialTheme.colorScheme.primary
                                    },
                                    modifier = Modifier.size(IconSizes.Large)
                                )
                                Spacer(modifier = Modifier.height(dims.paddingSmall / 2))
                                Text(
                                    text = label,
                                    style = if (isSelected) {
                                        MaterialTheme.typography.labelLargeEmphasized
                                    } else {
                                        MaterialTheme.typography.labelLarge
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Event Type Selection
            Text(
                text = stringResource(Res.string.event_form_event_type),
                style = MaterialTheme.typography.titleMedium
            )

            // Default types plus user-defined types created in the calendar filter sheet
            androidx.compose.foundation.layout.FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.S)
            ) {
                val allTypes = (CalendarViewModel.DEFAULT_EVENT_TYPES + customEventTypes)
                    .map { type ->
                        type to EventTypeIcons.withIcon(
                            EventTypeIcons.iconFor(type, customEventTypeIcons),
                            eventTypeLabel(type)
                        )
                    }
                val selectedWord = stringResource(Res.string.event_form_cd_selected)
                val notSelectedWord = stringResource(Res.string.event_form_cd_not_selected)

                allTypes.forEach { (value, label) ->
                    val chipDescription = stringResource(
                        Res.string.event_form_cd_event_type,
                        label,
                        if (eventType == value) selectedWord else notSelectedWord
                    )
                    FilterChip(
                        selected = eventType == value,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            eventType = value
                        },
                        label = { Text(label) },
                        leadingIcon = {
                            if (eventType == value) {
                                AppIcon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = stringResource(Res.string.event_form_cd_selected_icon),
                                    modifier = Modifier.size(IconSizes.Small)
                                )
                            }
                        },
                        modifier = Modifier.semantics {
                            contentDescription = chipDescription
                        }
                    )
                }
                // A type of the parent's own, with its icon (tester notes, 2 December 2026): the
                // filter sheet behind the calendar's "?" was the only place to add one.
                AssistChip(
                    onClick = { addingEventType = true },
                    label = { Text(stringResource(Res.string.event_type_new)) },
                    leadingIcon = {
                        AppIcon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(IconSizes.Small)
                        )
                    }
                )
            }
            if (addingEventType) {
                NewEventTypeDialog(
                    onDismiss = { addingEventType = false },
                    onAdd = { name, icon ->
                        addingEventType = false
                        scope.launch {
                            val added = withContext(Dispatchers.IO) { viewModel.addCustomEventType(name, icon) }
                            if (added != null) {
                                customEventTypes = withContext(Dispatchers.IO) { viewModel.customEventTypes() }
                                customEventTypeIcons = withContext(Dispatchers.IO) { viewModel.customEventTypeIcons() }
                                eventType = added
                            }
                        }
                    }
                )
            }

            // Date & Time Section: one group — all day, when it starts, when it ends — where four
            // cards used to take a screen of their own (UX audit H5). Each date and time is its
            // own tap target; the end date follows the start date (`endDaySpan`).
            val allDayLabel = stringResource(Res.string.event_all_day)
            val endDate = startDate.plus(endDaySpan, DateTimeUnit.DAY)
            SectionGroup {
                SectionRow(
                    title = allDayLabel,
                    icon = Icons.Default.Schedule,
                    trailing = {
                        AdaptiveSwitch(
                            checked = allDay,
                            // Named for TalkBack, like the Important switch below.
                            modifier = Modifier.semantics { contentDescription = allDayLabel },
                            onCheckedChange = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                allDay = it
                            },
                            accessibilityLabel = allDayLabel
                        )
                    },
                    onToggle = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        allDay = !allDay
                    },
                    toggled = allDay
                )
                Divider()
                EventDateTimeRow(
                    label = stringResource(Res.string.event_form_starts),
                    date = ReaderDateText.date(startDate, DATE_LINE),
                    time = ReaderDateText.time(startTime).takeUnless { allDay },
                    dateDescription = stringResource(
                        Res.string.event_form_cd_select_date,
                        ReaderDateText.date(startDate, FULL_DATE)
                    ),
                    timeDescription = stringResource(
                        Res.string.event_form_cd_select_start_time,
                        ReaderDateText.time(startTime)
                    ),
                    onDate = { showDatePicker = true },
                    onTime = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showStartTimePicker = true
                    },
                    edit = EventDateTimeEdit(startDate, pickStartDate, startTime, pickStartTime)
                )
                Divider()
                EventDateTimeRow(
                    label = stringResource(Res.string.event_form_ends),
                    date = ReaderDateText.date(endDate, DATE_LINE),
                    time = ReaderDateText.time(endTime).takeUnless { allDay },
                    dateDescription = stringResource(
                        Res.string.event_form_cd_select_end_date,
                        ReaderDateText.date(endDate, FULL_DATE)
                    ),
                    timeDescription = stringResource(
                        Res.string.event_form_cd_select_end_time,
                        ReaderDateText.time(endTime)
                    ),
                    onDate = { showEndDatePicker = true },
                    onTime = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showEndTimePicker = true
                    },
                    edit = EventDateTimeEdit(endDate, pickEndDate, endTime, pickEndTime)
                )
            }

            // Time validation error display
            if (showTimeValidationError) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(dims.paddingMedium),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.M),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIcon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = stringResource(Res.string.event_form_cd_error),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(IconSizes.Standard)
                        )
                        Text(
                            text = timeValidationMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            // Repeat and reminder: rows that say their value and open a short list (UX audit H5),
            // where eleven chips used to sit in the form.
            val repeatOptions = listOf(
                null to stringResource(Res.string.event_repeat_none),
                "daily" to stringResource(Res.string.event_repeat_daily),
                "weekly" to stringResource(Res.string.event_repeat_weekly),
                "biweekly" to stringResource(Res.string.event_repeat_biweekly),
                "monthly" to stringResource(Res.string.event_repeat_monthly)
            )
            val reminderOptions = REMINDER_OPTIONS.map { (value, labelRes) -> value to stringResource(labelRes) }
            // Picking a reminder is the moment notifications become relevant —
            // request POST_NOTIFICATIONS here (not on app start)
            val reminderPermissionRequester =
                com.coparently.app.presentation.common.rememberNotificationPermissionRequester()
            SectionGroup {
                val repeatTitle = stringResource(Res.string.event_form_repeat)
                val onRepeat: (String?) -> Unit = { value ->
                    recurrencePattern = value
                    if (value == null) recurrenceEndDate = null
                }
                // A dialog of radio rows on Android, the system's menu from the row on the iPhone.
                AdaptiveOptionRow(
                    title = repeatTitle,
                    icon = Icons.Default.Repeat,
                    options = repeatOptions,
                    selected = recurrencePattern,
                    onSelect = onRepeat,
                    row = { open ->
                        SectionRow(
                            title = repeatTitle,
                            icon = Icons.Default.Repeat,
                            onClick = open,
                            trailing = {
                                OptionValue(repeatOptions.firstOrNull { it.first == recurrencePattern }?.second)
                            }
                        )
                    },
                    dialog = { dismiss ->
                        EventOptionDialog(
                            title = repeatTitle,
                            options = repeatOptions,
                            selected = recurrencePattern,
                            onSelect = { value ->
                                onRepeat(value)
                                dismiss()
                            },
                            onDismiss = dismiss
                        )
                    }
                )
                // Recurrence end date (optional, only for recurring events)
                if (recurrencePattern != null) {
                    Divider()
                    SectionRow(
                        title = stringResource(Res.string.event_form_repeat_until),
                        supporting = recurrenceEndDate?.let { ReaderDateText.date(it, FULL_DATE) }
                            ?: stringResource(Res.string.event_form_repeat_forever),
                        icon = Icons.Default.Event,
                        onClick = { showRecurrenceEndPicker = true },
                        trailing = recurrenceEndDate?.let {
                            {
                                TextButton(onClick = { recurrenceEndDate = null }) {
                                    Text(stringResource(Res.string.event_form_clear))
                                }
                            }
                        }
                    )
                }
                Divider()
                val reminderTitle = stringResource(Res.string.event_form_reminder)
                val onReminder: (Int?) -> Unit = { value ->
                    if (value == null) {
                        reminderMinutes = null
                    } else {
                        reminderPermissionRequester.request { reminderMinutes = value }
                    }
                }
                AdaptiveOptionRow(
                    title = reminderTitle,
                    icon = Icons.Default.Notifications,
                    options = reminderOptions,
                    selected = reminderMinutes,
                    onSelect = onReminder,
                    row = { open ->
                        SectionRow(
                            title = reminderTitle,
                            icon = Icons.Default.Notifications,
                            onClick = open,
                            trailing = {
                                OptionValue(reminderOptions.firstOrNull { it.first == reminderMinutes }?.second)
                            }
                        )
                    },
                    dialog = { dismiss ->
                        EventOptionDialog(
                            title = reminderTitle,
                            options = reminderOptions,
                            selected = reminderMinutes,
                            onSelect = { value ->
                                dismiss()
                                onReminder(value)
                            },
                            onDismiss = dismiss
                        )
                    }
                )
            }

            // Important Section. Deliberately a statement and not an obligation: the switch
            // says the co-parent is expected, and nothing here blocks saving or chases them.
            // The stronger reading — the co-parent must confirm attendance — is the event
            // acceptance machinery pointed at a different question, and lives there.
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(dims.paddingMedium),
                    verticalArrangement = Arrangement.spacedBy(dims.paddingSmall)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(dims.paddingSmall * 1.5f),
                            modifier = Modifier.weight(1f)
                        ) {
                            AppIcon(
                                imageVector = Icons.Default.PriorityHigh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    text = stringResource(Res.string.event_form_important_title),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                // Names the co-parent of the family on screen, whose presence the
                                // mark requires (21 October 2026), and stays generic while unpaired.
                                val expected = parentNames.parents.coParent
                                Text(
                                    text = if (expected != null) {
                                        stringResource(
                                            Res.string.event_form_important_description_named,
                                            parentNames.labelForUid(expected.uid)
                                        )
                                    } else {
                                        stringResource(Res.string.event_form_important_description)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        val importantLabel = stringResource(Res.string.event_form_important_title)
                        AdaptiveSwitch(
                            checked = isImportant,
                            // Named for TalkBack: a bare switch beside its label reads as
                            // "Switch, off" with nothing to say what it toggles.
                            modifier = Modifier.semantics { contentDescription = importantLabel },
                            onCheckedChange = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                isImportant = it
                            },
                            accessibilityLabel = importantLabel
                        )
                    }
                    // Only once the switch is on: the helper says what the mark will mean, and
                    // printing it while the flag is off would explain a state the event is not in.
                    if (isImportant) {
                        Text(
                            text = stringResource(Res.string.event_form_important_helper),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            // While the event is important: whether the co-parent's shared calendar shows them busy
            // then, or says nothing past its window. A warning, never a block on Save.
            coParentForm?.let { shared ->
                val zone = remember { TimeZone.currentSystemDefault() }
                CoParentConflictBanner(
                    conflict = importantEventConflict(
                        isImportant = isImportant,
                        start = formStartDateTime(startDate, startTime, allDay),
                        end = formEndDateTime(startDate, endTime, endDaySpan, keepNoEnd, allDay),
                        state = shared.state,
                        zone = zone
                    ),
                    name = shared.name,
                    eventDay = startDate,
                    zone = zone
                )
            }

            FamilyMemberChips(
                members = familyMembers,
                selected = forMembers,
                onToggle = { forMembers = forMembers.toggling(it) },
                label = Res.string.event_form_for_members,
                modifier = Modifier.fillMaxWidth()
            )

            // Who else takes part (item 16). Only when the family has admitted a friend: a
            // toggle naming nobody would be a control for a relationship that does not exist.
            calendarFriends.firstOrNull()?.let { friend ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(dims.paddingMedium),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(
                                Res.string.friend_event_participates,
                                friend.name
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        val participatesLabel = stringResource(
                            Res.string.friend_event_participates,
                            friend.name
                        )
                        AdaptiveSwitch(
                            checked = friendParticipates == friend.friendUid,
                            modifier = Modifier.semantics { contentDescription = participatesLabel },
                            onCheckedChange = { on ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                friendParticipates = if (on) friend.friendUid else null
                            },
                            accessibilityLabel = participatesLabel
                        )
                    }
                }
            }

            // Privacy Section
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(dims.paddingMedium),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(dims.paddingSmall * 1.5f),
                        modifier = Modifier.weight(1f)
                    ) {
                        AppIcon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = stringResource(Res.string.event_form_private_title),
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = stringResource(Res.string.event_form_private_description),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    val privateLabel = stringResource(Res.string.event_form_private_title)
                    AdaptiveSwitch(
                        checked = isPrivate,
                        modifier = Modifier.semantics { contentDescription = privateLabel },
                        onCheckedChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isPrivate = it
                        },
                        accessibilityLabel = privateLabel
                    )
                }
            }

            // Event Photo Section
            // A stored photo is drawn only for the family's two parents (L-4); a legacy
            // download URL is not drawn at all, so the section offers to attach one instead.
            val storedPhoto = rememberRecordPhoto(
                reference = existingImageUrl,
                kind = RecordPhotoKind.EVENT,
                recordId = existingEvent?.id ?: eventId.orEmpty(),
                recordFamilyId = existingEvent?.familyId
            )
            // Left out where the platform can neither pick nor draw a photo (the iPhone until
            // phase 3), rather than offer an attach button that does nothing (design item 8).
            if (filePicker.available && LocalPlatformImages.current.available) {
                EventPhotoSection(
                    displayImage = pickedImageUri ?: storedPhoto,
                    enabled = !isSaving && !isDeleting,
                    onPickPhoto = { photoPicker.launch() },
                    onRemovePhoto = {
                        pickedImageUri = null
                        existingImageUrl = null
                    }
                )
            }

            // Pickup Confirmation Section (existing events only)
            if (eventId != null) {
                val confirmedBy = existingEvent?.pickupConfirmedBy
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (confirmedBy != null) {
                            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(dims.paddingMedium),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(dims.paddingSmall * 1.5f),
                            modifier = Modifier.weight(1f)
                        ) {
                            AppIcon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = if (confirmedBy != null) {
                                    MaterialTheme.colorScheme.tertiary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            Column {
                                Text(
                                    text = stringResource(Res.string.event_form_pickup),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = if (confirmedBy != null) {
                                        val confirmerName = parentNames.labelFor(confirmedBy)
                                        stringResource(Res.string.event_form_pickup_confirmed_by, confirmerName)
                                    } else {
                                        stringResource(Res.string.event_form_pickup_not_confirmed)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        TextButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (confirmedBy != null) {
                                    viewModel.undoPickupConfirmation(eventId)
                                    existingEvent = existingEvent?.copy(
                                        pickupConfirmedBy = null,
                                        pickupConfirmedAt = null
                                    )
                                } else {
                                    viewModel.confirmPickup(eventId)
                                    existingEvent = existingEvent?.copy(
                                        pickupConfirmedBy = parentOwner,
                                        pickupConfirmedAt = wallClockNow()
                                    )
                                }
                            }
                        ) {
                            Text(
                                stringResource(
                                    if (confirmedBy != null) {
                                        Res.string.event_form_pickup_undo
                                    } else {
                                        Res.string.event_form_pickup_confirm
                                    }
                                )
                            )
                        }
                    }
                }
            }

            if (waitsForCoParent) {
                EventDeadline(
                    start = formStartDateTime(startDate, startTime, allDay),
                    coParentName = parentNames.labelFor(parentOwner),
                    selected = answerBy,
                    onSelect = { answerBy = it }
                )
            }

            // Where a shell carries Save in its bar (the iPhone) there is no sticky bar to say why
            // Save is disabled, so the form says it at its end, where that bar would have.
            if (shellDrawsBars() && parentOwner == null) {
                OwnerUnknownNotice()
            }
        }
    }

    // Recurrence end date picker
    if (showRecurrenceEndPicker) {
        LocalDatePickerDialog(
            initialDate = recurrenceEndDate ?: startDate.plus(3, DateTimeUnit.MONTH),
            confirmLabel = stringResource(Res.string.event_form_ok),
            dismissLabel = stringResource(Res.string.event_form_cancel),
            onConfirm = { recurrenceEndDate = it },
            onDismiss = { showRecurrenceEndPicker = false }
        )
    }

    // Date Picker Dialog
    if (showDatePicker) {
        LocalDatePickerDialog(
            initialDate = startDate,
            confirmLabel = stringResource(Res.string.event_form_ok),
            dismissLabel = stringResource(Res.string.event_form_cancel),
            onConfirm = pickStartDate,
            onDismiss = { showDatePicker = false }
        )
    }

    // End date picker
    if (showEndDatePicker) {
        LocalDatePickerDialog(
            initialDate = startDate.plus(endDaySpan, DateTimeUnit.DAY),
            confirmLabel = stringResource(Res.string.event_form_ok),
            dismissLabel = stringResource(Res.string.event_form_cancel),
            onConfirm = pickEndDate,
            onDismiss = { showEndDatePicker = false }
        )
    }

    // Start Time Picker
    if (showStartTimePicker) {
        TimePickerDialog(
            initialTime = startTime,
            onTimeSelected = pickStartTime,
            onDismiss = { showStartTimePicker = false }
        )
    }

    // End Time Picker
    if (showEndTimePicker) {
        TimePickerDialog(
            initialTime = endTime,
            onTimeSelected = pickEndTime,
            onDismiss = { showEndTimePicker = false }
        )
    }

    // Delete Confirmation Dialog
    if (showDeleteDialog && eventId != null) {
        DeleteEventDialog(
            isDeleting = isDeleting,
            onConfirm = {
                isDeleting = true
                scope.launch {
                    try {
                        val event = viewModel.getEventById(eventId)
                        event?.let {
                            viewModel.deleteEvent(it)
                            snackbarHostState.showSnackbar(
                                message = eventDeletedMessage,
                                duration = SnackbarDuration.Short
                            )
                            kotlinx.coroutines.delay(500)
                            onSave() // Navigate back
                        } ?: run {
                            snackbarHostState.showSnackbar(
                                message = notFoundMessage,
                                duration = SnackbarDuration.Short
                            )
                            isDeleting = false
                            showDeleteDialog = false
                        }
                    } catch (e: Exception) {
                        snackbarHostState.showSnackbar(
                            message = deleteFailedMessage,
                            duration = SnackbarDuration.Long
                        )
                        isDeleting = false
                        showDeleteDialog = false
                    }
                }
            },
            onDismiss = { showDeleteDialog = false }
        )
    }
}

/**
 * Asks before an event is deleted. Under the iPhone's native controls it is the system's action
 * sheet, Delete in red, which goes away once answered; otherwise Material's dialog, whose answers
 * are disabled while [isDeleting] and which stays up until the delete has run.
 *
 * @param isDeleting Whether the delete is under way: nothing may dismiss it then
 * @param onConfirm Deletes the event
 * @param onDismiss Closes the question
 */
@Composable
private fun DeleteEventDialog(isDeleting: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val title = stringResource(Res.string.event_form_delete_dialog_title)
    val message = stringResource(Res.string.event_form_delete_dialog_message)
    val native = nativeControls()
    if (native != null) {
        native.Confirm(
            title = title,
            message = message,
            confirmText = stringResource(Res.string.event_delete),
            dismissText = stringResource(Res.string.event_form_cancel),
            destructive = true,
            asActionSheet = true,
            onConfirm = onConfirm,
            onDismiss = { if (!isDeleting) onDismiss() }
        )
        return
    }
    AlertDialog(
        onDismissRequest = {
            if (!isDeleting) {
                onDismiss()
            }
        },
        title = {
            Text(title)
        },
        text = {
            Text(message)
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = !isDeleting
            ) {
                Text(stringResource(Res.string.event_delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isDeleting
            ) {
                Text(stringResource(Res.string.event_form_cancel))
            }
        }
    )
}

/**
 * When a new event that waits for the co-parent's answer should be answered by (phase 3a, spec
 * §6.1). The event's start is the cap: the moment the request would change the calendar.
 */
@Composable
private fun EventDeadline(
    start: LocalDateTime,
    coParentName: String,
    selected: AnswerByPick,
    onSelect: (AnswerByPick) -> Unit
) {
    val cap = remember(start) {
        RequestCap.forEvent(start, Clock.System.now().toEpochMilliseconds(), TimeZone.currentSystemDefault())
    }
    AnswerByField(
        offer = rememberAnswerByOffer(cap),
        selected = selected,
        onSelect = onSelect,
        coParentName = coParentName
    )
}

/**
 * Where a new event starts when nothing chose its hour: the next full hour (UX audit H5). It used to
 * be the current minute — 8:49 PM to 9:49 PM — which nearly every parent then had to change. The
 * last hour of the day stays in it rather than wrapping to a midnight already behind.
 */
internal fun defaultStartTime(now: LocalTime): LocalTime =
    if (now.hour == LAST_HOUR) LocalTime(LAST_HOUR, 0) else LocalTime(now.hour + 1, 0)

/** An hour after [start], or the day's last minute when that hour would wrap past midnight. */
internal fun defaultEndTime(start: LocalTime): LocalTime =
    if (start.hour == LAST_HOUR) AllDayEvent.LAST_MINUTE else start.plusHour()

/** The day's last hour, 11 PM. */
private const val LAST_HOUR = 23

/** Hours in a day, the clock face [plusHour] wraps on. */
private const val HOURS_PER_DAY = 24

/** The form's date line ("Wed, 13 May") and the date a screen reader hears in full. */
private const val DATE_LINE = "MMMEd"
private const val FULL_DATE = "yMMMMEEEEd"

/** An hour later on the clock face, past midnight to the next day's hour, as `java.time`'s `plusHours(1)`. */
internal fun LocalTime.plusHour(): LocalTime = LocalTime((hour + 1) % HOURS_PER_DAY, minute, second, nanosecond)

/**
 * Why Save is disabled while nobody owns the event: an account whose own slot never resolved
 * (see `showParentOwnerSelector`). The sticky bar's notice on Android, the form's last line where
 * the bar carries Save.
 */
@Composable
private fun OwnerUnknownNotice() {
    Text(
        text = stringResource(Res.string.event_form_owner_unknown),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error
    )
}

/** Today in the phone's zone, what `LocalDate.now()` read. */
private fun systemToday(): LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault())

/** A new event's id, a random UUID in its usual text, what `UUID.randomUUID().toString()` wrote. */
@OptIn(ExperimentalUuidApi::class)
private fun newEventId(): String = Uuid.random().toString()

/**
 * The start the event form saves and validates: [startTime] on [startDate], or the start of
 * [startDate] for an all-day event — the shape [AllDayEvent] reads as all day.
 */
internal fun formStartDateTime(startDate: LocalDate, startTime: LocalTime, allDay: Boolean): LocalDateTime =
    if (allDay) LocalDateTime(startDate, LocalTime(0, 0)) else LocalDateTime(startDate, startTime)

/**
 * The end the event form saves and validates: [endTime] on the end date, [endDaySpan] days after
 * [startDate], or none while [keepNoEnd] (an event loaded without an end whose end time and end date
 * the parent has not set). An all-day event ends at the end date's last minute, as the Google and
 * school imports close a day. A new event has a span of 0, so an end at or before its start is still
 * refused rather than read as the next day: an overnight event picks the next day as its end date.
 */
internal fun formEndDateTime(
    startDate: LocalDate,
    endTime: LocalTime,
    endDaySpan: Int,
    keepNoEnd: Boolean,
    allDay: Boolean = false
): LocalDateTime? {
    val endDate = startDate.plus(endDaySpan, DateTimeUnit.DAY)
    return when {
        keepNoEnd -> null
        allDay -> LocalDateTime(endDate, AllDayEvent.LAST_MINUTE)
        else -> LocalDateTime(endDate, endTime)
    }
}

/**
 * How many days [event]'s end date lies after its start date; 0 for a same-day event or no end.
 * An all-day event counts to its last day ([AllDayEvent.lastDay]), so one an older import closed at
 * the next midnight opens on the day it really ends.
 */
internal fun endDaySpanOf(event: Event): Int {
    val lastDay = if (AllDayEvent.isAllDay(event)) {
        AllDayEvent.lastDay(event)
    } else {
        event.endDateTime?.date ?: return 0
    }
    return endDaySpanFor(event.startDateTime.date, lastDay).coerceAtLeast(0)
}

/**
 * The span an end date picked in the form gives an event starting on [startDate]: the days
 * between them. A day before the start gives a negative span on purpose: the end then lies before
 * the start, and the form says so and keeps Save off rather than quietly moving either date.
 */
internal fun endDaySpanFor(startDate: LocalDate, endDate: LocalDate): Int = startDate.daysUntil(endDate)

/**
 * The values the event form edits, compared to tell whether leaving would drop an edit (D-11).
 * [of] mirrors the edit mode's prefill exactly, so an untouched form compares equal.
 */
private data class EventFields(
    val title: String,
    val description: String,
    val parentOwner: String?,
    val eventType: String,
    val startDate: LocalDate,
    val startTime: LocalTime,
    val endTime: LocalTime,
    val endDaySpan: Int,
    val allDay: Boolean,
    val recurrencePattern: String?,
    val recurrenceEndDate: LocalDate?,
    val reminderMinutes: Int?,
    val isPrivate: Boolean,
    val isImportant: Boolean,
    val friendParticipates: String?,
    val forMembers: List<FamilyMemberRef>,
    val imageUrl: String?,
    val newImage: String?
) {
    /** The form's values for [event], as the edit mode prefills them. */
    companion object {
        fun of(event: Event): EventFields {
            val start = event.startDateTime.time
            return EventFields(
                title = event.title,
                description = event.description ?: "",
                parentOwner = event.parentOwner,
                eventType = event.eventType,
                startDate = event.startDateTime.date,
                startTime = start,
                endTime = event.endDateTime?.time ?: start.plusHour(),
                endDaySpan = endDaySpanOf(event),
                allDay = AllDayEvent.isAllDay(event),
                recurrencePattern = if (event.isRecurring) event.recurrencePattern else null,
                recurrenceEndDate = event.recurrenceEndDate,
                reminderMinutes = event.reminderMinutes,
                isPrivate = event.isPrivate,
                isImportant = event.isImportant,
                friendParticipates = event.friendParticipates,
                forMembers = event.forMembers,
                imageUrl = event.imageUrl,
                newImage = null
            )
        }
    }
}

/**
 * Event photo picker/preview. [displayImage] may be a content URI's text (freshly picked) or a
 * `ViewablePhoto` (already attached, fetched as the signed-in parent) — Coil renders both.
 * Shows an attach button when empty, or a preview with change/remove controls when a photo is
 * present.
 */
@Composable
private fun EventPhotoSection(
    displayImage: Any?,
    enabled: Boolean,
    onPickPhoto: () -> Unit,
    onRemovePhoto: () -> Unit
) {
    val dims = dimensions()
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(dims.paddingMedium),
            verticalArrangement = Arrangement.spacedBy(dims.paddingSmall)
        ) {
            Text(
                text = stringResource(Res.string.event_form_photo),
                style = MaterialTheme.typography.titleSmall
            )
            if (displayImage == null) {
                OutlinedButton(
                    onClick = onPickPhoto,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AppIcon(Icons.Default.AddAPhoto, contentDescription = null)
                    Spacer(modifier = Modifier.size(dims.paddingSmall))
                    Text(stringResource(Res.string.event_form_attach_photo))
                }
            } else {
                var viewingPhoto by rememberSaveable { mutableStateOf(false) }
                if (viewingPhoto) {
                    FullScreenImageDialog(
                        model = displayImage,
                        contentDescription = stringResource(Res.string.event_form_photo),
                        onDismiss = { viewingPhoto = false }
                    )
                }
                Box(modifier = Modifier.fillMaxWidth()) {
                    AppImage(
                        model = displayImage,
                        contentDescription = stringResource(Res.string.image_viewer_open),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .clickable { viewingPhoto = true }
                    )
                    FilledTonalIconButton(
                        onClick = onRemovePhoto,
                        enabled = enabled,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(dims.paddingSmall)
                    ) {
                        AppIcon(
                            Icons.Default.Close,
                            contentDescription = stringResource(Res.string.event_form_cd_remove_photo)
                        )
                    }
                }
                TextButton(
                    onClick = onPickPhoto,
                    enabled = enabled
                ) {
                    Text(stringResource(Res.string.event_form_change_photo))
                }
            }
        }
    }
}
