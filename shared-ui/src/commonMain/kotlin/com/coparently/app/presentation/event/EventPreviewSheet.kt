package com.coparently.app.presentation.event

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.coparently.app.data.family.RecordPlace
import com.coparently.app.data.family.placementFamilyId
import com.coparently.app.domain.events.AllDayEvent
import com.coparently.app.domain.files.RecordPhotoKind
import com.coparently.app.domain.model.Event
import com.coparently.app.presentation.calendar.eventColourSlot
import com.coparently.app.presentation.common.AdaptiveSheet
import com.coparently.app.presentation.common.AppIcon
import com.coparently.app.presentation.common.FamilyMember
import com.coparently.app.presentation.common.FullScreenImageDialog
import com.coparently.app.presentation.common.LocalPhotoViewerUid
import com.coparently.app.presentation.common.ParentNames
import com.coparently.app.presentation.common.RecordPlaceMark
import com.coparently.app.presentation.common.SheetHeight
import com.coparently.app.presentation.common.placeOf
import com.coparently.app.presentation.common.rememberRecordPhoto
import com.coparently.app.presentation.platform.AppImage
import com.coparently.app.presentation.platform.LocalPlatformImages
import com.coparently.app.presentation.theme.IconSizes
import com.coparently.app.presentation.theme.ParentColors
import com.coparently.app.presentation.theme.Spacing
import com.coparently.app.presentation.theme.bodyMediumEmphasized
import com.coparently.app.presentation.theme.titleLargeEmphasized
import com.coparently.app.resources.Res
import com.coparently.app.resources.event_all_day
import com.coparently.app.resources.event_preview_delete
import com.coparently.app.resources.event_preview_edit
import com.coparently.app.resources.event_preview_important_mine
import com.coparently.app.resources.event_preview_important_yours
import com.coparently.app.resources.event_preview_photo
import com.coparently.app.resources.event_preview_private
import com.coparently.app.resources.home_waiting_for_coparent
import com.coparently.app.resources.home_waiting_for_you
import com.coparently.app.resources.image_viewer_open
import com.coparently.app.utils.DAY_RANGE_SEPARATOR
import com.coparently.app.utils.META_SEPARATOR
import com.coparently.app.utils.ReaderDateText
import com.coparently.app.utils.TIME_RANGE_SEPARATOR
import org.jetbrains.compose.resources.stringResource

/**
 * Read-only preview of an event shown before the editor: tapping an event in
 * the calendar opens this sheet; the full editor is one tap further (Edit).
 *
 * On Android it opens fully. On the iPhone it is the system's sheet at half the screen
 * ([SheetHeight.Medium]), so what the event sits in stays in view above it; the calendar passes
 * [undimmed], so its grid also stays in reach.
 *
 * @param event Event (or expanded occurrence) to preview
 * @param parentNames Resolves a slot to that parent's name
 * @param members The family's children and pets, for naming who the event is about
 * @param onEdit Open the full editor for this event
 * @param onDelete Delete the event, or null where the surface has no delete-with-undo of its
 *   own (Home) — the button is then left out rather than shown doing something else
 * @param onDismiss Close the sheet without action
 * @param undimmed Whether the screen above the iPhone's half-height sheet stays usable: the
 *   calendar's grid. Elsewhere it is dimmed, as Material's scrim dims it.
 */
@Suppress("LongParameterList") // the sheet's API: event, names, members, three actions and the dimming
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventPreviewSheet(
    event: Event,
    parentNames: ParentNames,
    members: List<FamilyMember> = emptyList(),
    onEdit: () -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
    undimmed: Boolean = false
) {
    val body: @Composable () -> Unit = {
        EventPreviewContent(
            event = event,
            parentNames = parentNames,
            members = members,
            onEdit = onEdit,
            onDelete = onDelete
        )
    }
    AdaptiveSheet(
        onDismiss = onDismiss,
        height = SheetHeight.Medium,
        material = {
            ModalBottomSheet(
                onDismissRequest = onDismiss,
                // Opens fully, like every other sheet in the app: a half-open action sheet is one more
                // resting state to drag through (audit 2026-09 §3.3).
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ) { body() }
        },
        content = body,
        undimmed = undimmed,
        scrollable = true
    )
}

/**
 * What an important event asks of the person reading it: their presence, when the co-parent
 * created it; the co-parent's, named, when they created it themselves.
 */
@Composable
private fun importantLine(event: Event, parentNames: ParentNames): String {
    val me = parentNames.parents.me?.uid
    return if (me != null && event.createdByFirebaseUid == me) {
        stringResource(
            Res.string.event_preview_important_mine,
            parentNames.labelForUid(parentNames.parents.coParent?.uid)
        )
    } else {
        stringResource(Res.string.event_preview_important_yours)
    }
}

/**
 * The body of [EventPreviewSheet], without the sheet around it.
 *
 * Split out so the JVM screenshot tests can render it: a `ModalBottomSheet` opens its own window,
 * which a single-view capture does not see. Everything the sheet shows lives here. Public, because
 * those tests are in the app and `internal` stops at `:shared-ui`'s edge.
 *
 * @param event Event (or expanded occurrence) to preview
 * @param parentNames Resolves the event's slot to that parent's name
 * @param members The family's children and pets, for naming who the event is about
 * @param onEdit Open the full editor for this event
 * @param onDelete Delete the event, or null to leave the button out
 */
/**
 * The colour of the dot before the preview's title: neutral for an earlier family's event, else
 * the colour of [eventColourSlot] (a private event its author's own; tester feedback, 8 December
 * 2026), neutral when that slot names nobody.
 */
@Composable
private fun previewDotColor(event: Event, earlierFamily: Boolean, parentNames: ParentNames): Color {
    val slot = eventColourSlot(event, parentNames)
    return when {
        earlierFamily -> MaterialTheme.colorScheme.tertiary
        slot == "mom" || slot == "dad" -> ParentColors.fill(slot)
        else -> MaterialTheme.colorScheme.tertiary
    }
}

@Suppress("LongMethod") // linear declarative layout, no logic to extract
@Composable
fun EventPreviewContent(
    event: Event,
    parentNames: ParentNames,
    members: List<FamilyMember>,
    onEdit: () -> Unit,
    onDelete: (() -> Unit)?
) {
    // An earlier family's event is drawn neutral and names no parent by slot: its slot would now
    // name the wrong person (design refresh item 12). The mark under the title says why.
    val place = placeOf(event.placementFamilyId, event.createdByFirebaseUid)
    val earlierFamily = place == RecordPlace.EARLIER_FAMILY
    val parentColor = previewDotColor(event, earlierFamily, parentNames)
    val parentLabel = parentNames.labelFor(event.parentOwner)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.XL)
            .padding(bottom = Spacing.XL),
        verticalArrangement = Arrangement.spacedBy(Spacing.M)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .background(parentColor, CircleShape)
            )
            Text(
                text = event.title,
                style = MaterialTheme.typography.titleLargeEmphasized,
                // Whole, never cut: the preview is where the event is read, and at 200 % two
                // lines kept only "Swimming lesson at the ci…". Lines break between words.
                modifier = Modifier.padding(start = Spacing.M)
            )
        }
        RecordPlaceMark(place)

        PreviewRow(icon = Icons.Default.Schedule) {
            Text(text = eventTimeLine(event), style = MaterialTheme.typography.bodyMedium)
        }

        // Whose day a shared event falls on. A private event names nobody: it is the reader's own,
        // the "Only me" mark says so, and the day's wash already says whose day it is.
        if (!earlierFamily && !event.isPrivate) {
            PreviewRow(icon = Icons.Default.Person) {
                Text(text = parentLabel, style = MaterialTheme.typography.bodyMedium)
            }
        }

        // Who the event is about, named rather than coloured — the parent slot above already
        // owns the one colour this sheet spends. An event that names nobody is the whole
        // family's and gets no row at all, rather than a row saying "everyone", which would
        // add a line to every event in the app to state the default.
        //
        // Resolved against the family's current records, so a reference this build does not
        // understand, or one whose record is gone, is simply not named. It stays on the
        // event either way — see `FamilyMemberRef.Unknown`.
        val memberNames = event.forMembers.mapNotNull { ref ->
            members.firstOrNull { it.ref == ref }?.name
        }
        if (memberNames.isNotEmpty()) {
            PreviewRow(icon = Icons.Default.Groups) {
                Text(
                    text = memberNames.joinToString(", "),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        event.description?.takeIf { it.isNotBlank() }?.let { description ->
            PreviewRow(icon = Icons.Default.Description) {
                Text(text = description, style = MaterialTheme.typography.bodyMedium)
            }
        }

        // An important event is on both calendars without asking (21 October 2026), so the sheet
        // says what it means to the one reading it: the co-parent is required, the creator is told
        // whom they said is expected.
        if (event.isImportant && !earlierFamily) {
            PreviewRow(icon = Icons.Default.PriorityHigh) {
                Text(
                    text = importantLine(event, parentNames),
                    style = MaterialTheme.typography.bodyMediumEmphasized,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        WaitingRow(event = event, earlierFamily = earlierFamily, coParent = parentLabel)

        if (event.isPrivate) {
            PreviewRow(icon = Icons.Default.Lock) {
                Text(
                    text = stringResource(Res.string.event_preview_private),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Only the family's two parents see an event's photo (L-4): a calendar friend or a
        // professional previews the same event without it, and a legacy download URL is never
        // fetched — `rememberRecordPhoto` answers null for all three, and nothing is drawn. Nor is
        // anything drawn where the platform draws no images (the iPhone until phase 3), rather than
        // an empty box that opens a black viewer.
        val eventPhoto = if (LocalPlatformImages.current.available) {
            rememberRecordPhoto(event.imageUrl, RecordPhotoKind.EVENT, event.id, event.familyId)
        } else {
            null
        }
        eventPhoto?.let { photo ->
            // Cropped to 180dp here, so the photo is a hint at what is attached rather than
            // the thing itself; tapping opens the zoomable viewer that shows all of it.
            var viewingPhoto by rememberSaveable { mutableStateOf(false) }
            AppImage(
                model = photo,
                contentDescription = stringResource(Res.string.image_viewer_open),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .clickable { viewingPhoto = true }
            )
            if (viewingPhoto) {
                FullScreenImageDialog(
                    model = photo,
                    contentDescription = stringResource(Res.string.event_preview_photo),
                    onDismiss = { viewingPhoto = false }
                )
            }
        }

        Spacer(modifier = Modifier.height(Spacing.XS))

        PreviewActions(onEdit = onEdit, onDelete = onDelete)
    }
}

/**
 * Whom an event waiting for an answer waits on (December 2026: the grid draws it hatched), in the
 * words Home's Requests block uses; nothing for an event that does not wait or an earlier family's.
 */
@Composable
private fun WaitingRow(event: Event, earlierFamily: Boolean, coParent: String) {
    if (!event.acceptance.isPending || earlierFamily) return
    val waitingOnReader = event.createdByFirebaseUid != null &&
        event.createdByFirebaseUid != LocalPhotoViewerUid.current
    PreviewRow(icon = Icons.Default.HourglassTop) {
        Text(
            text = if (waitingOnReader) {
                stringResource(Res.string.home_waiting_for_you)
            } else {
                stringResource(Res.string.home_waiting_for_coparent, coParent)
            },
            style = MaterialTheme.typography.bodyMediumEmphasized
        )
    }
}

/**
 * Delete and Edit, side by side — or, from [STACK_ACTIONS_FONT_SCALE], one above the other with
 * Edit first. Side by side at 150 % each half was too narrow for its word, and German broke
 * "Löschen" and "Bearbeiten" in the middle (docs/AUDIT-2026-10-design.md, visual note V2).
 */
@Composable
private fun PreviewActions(onEdit: () -> Unit, onDelete: (() -> Unit)?) {
    val deleteButton: @Composable (Modifier, () -> Unit) -> Unit = { modifier, delete ->
        OutlinedButton(
            onClick = delete,
            modifier = modifier,
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.error
            )
        ) {
            AppIcon(
                imageVector = Icons.Default.Delete,
                contentDescription = null,
                modifier = Modifier.size(IconSizes.Small)
            )
            Text(
                text = stringResource(Res.string.event_preview_delete),
                modifier = Modifier.padding(start = Spacing.S)
            )
        }
    }
    val editButton: @Composable (Modifier) -> Unit = { modifier ->
        Button(onClick = onEdit, modifier = modifier) {
            AppIcon(
                imageVector = Icons.Default.Edit,
                contentDescription = null,
                modifier = Modifier.size(IconSizes.Small)
            )
            Text(
                text = stringResource(Res.string.event_preview_edit),
                modifier = Modifier.padding(start = Spacing.S)
            )
        }
    }
    if (LocalDensity.current.fontScale >= STACK_ACTIONS_FONT_SCALE) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Spacing.S)
        ) {
            editButton(Modifier.fillMaxWidth())
            if (onDelete != null) deleteButton(Modifier.fillMaxWidth(), onDelete)
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.M)
        ) {
            if (onDelete != null) deleteButton(Modifier.weight(1f), onDelete)
            editButton(Modifier.weight(1f))
        }
    }
}

/**
 * When [event] is, as a sheet about it says so: its date and times, the end's own date when it
 * ends on another day, or "All day". Shared by the parents' preview and a family friend's details
 * (phase 2), so the two never word the same event's time differently.
 */
@Composable
fun eventTimeLine(event: Event): String {
    val dateText = ReaderDateText.date(event.startDateTime.date, DATE_SKELETON)
    val timeText = buildString {
        append(ReaderDateText.time(event.startDateTime))
        event.endDateTime?.let { end ->
            // An overnight or multi-day event names its end day too; "22:00 – 07:00" under the
            // start date read as ending before it began. Within one day the range is one piece.
            if (end.date != event.startDateTime.date) {
                append(DAY_RANGE_SEPARATOR)
                append(ReaderDateText.date(end.date, DATE_SKELETON))
                append(' ')
            } else {
                append(TIME_RANGE_SEPARATOR)
            }
            append(ReaderDateText.time(end))
        }
    }
    // An all-day event names its days and says "All day", never the "12:00 AM" its midnight
    // start would print (`AllDayEvent`).
    val allDayText = stringResource(Res.string.event_all_day)
    val lastDay = AllDayEvent.lastDay(event)
    return when {
        !AllDayEvent.isAllDay(event) -> "$dateText$META_SEPARATOR$timeText"
        lastDay != event.startDateTime.date ->
            "$dateText$DAY_RANGE_SEPARATOR${ReaderDateText.date(lastDay, DATE_SKELETON)}$META_SEPARATOR$allDayText"
        else -> "$dateText$META_SEPARATOR$allDayText"
    }
}

/** The day an event's time line names: weekday, day, month and year. */
private const val DATE_SKELETON = "yMMMEEEd"

/** From this font scale the preview's two actions stack instead of sharing a row. */
private const val STACK_ACTIONS_FONT_SCALE = 1.3f

@Composable
private fun PreviewRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        AppIcon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(IconSizes.Small)
        )
        Box(modifier = Modifier.padding(start = Spacing.M)) {
            content()
        }
    }
}
