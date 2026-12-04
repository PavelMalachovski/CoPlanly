package com.coparently.app.presentation.common

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.coparently.app.domain.family.FamilyMemberRef
import com.coparently.app.domain.family.names
import com.coparently.app.domain.files.RecordPhotoKind
import com.coparently.app.domain.files.ViewablePhoto
import com.coparently.app.presentation.theme.IconSizes
import com.coparently.app.presentation.theme.Spacing
import com.coparently.app.resources.Res
import com.coparently.app.resources.calendar_filter_member_toggle
import com.coparently.app.resources.calendar_settings
import com.coparently.app.resources.children_avatar_open_photo
import com.coparently.app.resources.children_avatars_description
import com.coparently.app.resources.children_avatars_more
import com.coparently.app.resources.coparent_calendar_remove_action
import com.coparently.app.resources.coparent_calendar_remove_body
import com.coparently.app.resources.coparent_calendar_remove_confirm
import com.coparently.app.resources.coparent_calendar_remove_title
import com.coparently.app.resources.coparent_calendar_toggle
import org.jetbrains.compose.resources.stringResource

/**
 * The first row of Home and of the Calendar: [leading] (the wordmark, the month) and then, at the
 * row's end, [FamilyAvatarsAndGear]. One height and one padding on both screens, so the avatars and
 * the gear stand still when the parent switches between the two tabs (owner, 24 November 2026).
 * Tight on purpose (tester feedback, 12 November 2026): every dp the Calendar's header gives up goes
 * to the month grid; the gear's own padding stands in for the end margin.
 *
 * @param modifier Modifier for the row
 * @param leading What stands before the avatars, given the row's scope so it can take the width
 * @param trailing The avatars and the gear
 */
@Composable
fun AppHeaderRow(
    modifier: Modifier = Modifier,
    leading: @Composable RowScope.() -> Unit,
    trailing: @Composable () -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(APP_HEADER_HEIGHT)
            .padding(start = Spacing.L, end = Spacing.XS),
        verticalAlignment = Alignment.CenterVertically
    ) {
        leading()
        trailing()
    }
}

/** The height of [AppHeaderRow], the same on Home and the Calendar. */
val APP_HEADER_HEIGHT = 56.dp

/**
 * The family's children and pets as overlapping avatars, then the settings gear: the right end of
 * Home's wordmark row ([BrandHeader]) and of the Calendar's header, one composable so the two draw
 * the same avatars at the same size and the same gear (owner, 24 November 2026: Home showed the
 * children alone and larger, the Calendar the pets too).
 *
 * Every avatar takes a [ITEM] slot, 40 dp, the Calendar's touch target, and the slots overlap by
 * [OVERLAP]. The avatar fills its slot, 36 dp in a 2 dp ring (owner, 24 November 2026: 30 dp before,
 * which left the slot's edge empty), so it grew without the row growing by a dp; a pet shows its
 * first photo ([PetAvatar]). The gear is a 40 dp disc of the same size ([SettingsDisc]) in the
 * touch target the bare icon had.
 *
 * With a [filter] (the Calendar) and two members or more, each avatar is a toggle of the member
 * filter, ringed in `primary` while chosen, and more than [MAX_VISIBLE] scroll within the room three
 * take. Otherwise (Home, or a family of one member: FAM-1, a picker for a set of one is design item
 * 8 in miniature) they are a picture of the family, at most [MAX_VISIBLE] slots with a "+n" disc in
 * the last for the rest. Either way the block is as wide on both screens. On Home (no [filter]) a
 * tap on the avatar of a member with a photo this viewer may see opens it full screen; on the
 * Calendar a picture stays a picture, even for a family of one.
 *
 * While the co-parent shares their calendar with this parent, [coParent] is drawn first, in a slot
 * of its own ([CoParentSlot]; design `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`,
 * § Header). It takes one of the [MAX_VISIBLE] slots, so the children scroll or go to "+n" one slot
 * sooner and the block keeps its width: the row stands still between the two tabs.
 *
 * @param members The children, then the pets, in display order
 * @param onSettings Opens Settings, or null to draw no gear
 * @param filter The member filter the avatars toggle, or null for avatars that only show
 * @param coParent The co-parent whose calendar this parent sees, or null to draw no co-parent
 */
@Composable
fun FamilyAvatarsAndGear(
    members: List<FamilyMember>,
    onSettings: (() -> Unit)?,
    filter: MemberFilter? = null,
    coParent: CoParentAvatar? = null
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(-OVERLAP),
            verticalAlignment = Alignment.CenterVertically
        ) {
            coParent?.let { CoParentSlot(it) }
            val slots = if (coParent != null) MAX_VISIBLE - 1 else MAX_VISIBLE
            if (filter != null && members.size >= 2) {
                FilterAvatars(members, filter, slots)
            } else {
                PictureAvatars(members, opensPhotos = filter == null, slots = slots)
            }
        }
        onSettings?.let { onClick -> SettingsDisc(onClick) }
    }
}

/**
 * The co-parent in the header while they share their calendar with this parent, the viewer.
 *
 * @property name The co-parent's name, as the rest of the app shows it
 * @property photoUrl Their account picture, or null for their initial
 * @property layerOn Whether their calendar is drawn on this parent's calendar
 * @property onToggle Shows or hides their calendar (the Calendar), or null for a picture (Home)
 * @property onRemove Takes them out of the header, after this parent confirmed
 */
data class CoParentAvatar(
    val name: String,
    val photoUrl: String?,
    val layerOn: Boolean,
    val onToggle: (() -> Unit)?,
    val onRemove: () -> Unit
)

/**
 * [avatar] in its slot: their picture in the ring, with a small clock so it is not read as a child.
 *
 * With [CoParentAvatar.onToggle] (the Calendar) a tap shows or hides their calendar, ringed in
 * `primary` while it shows, and TalkBack reads "Lana's calendar, on"; without it (Home) it is a
 * picture and a tap does nothing. On both, a long press asks once whether to take them out of the
 * header ([ConfirmationDialog], the system's alert on the iPhone), because the avatar may irritate a
 * parent; TalkBack and VoiceOver get the same as an action.
 */
@Composable
private fun CoParentSlot(avatar: CoParentAvatar) {
    var asking by remember { mutableStateOf(false) }
    val description = stringResource(Res.string.coparent_calendar_toggle, avatar.name)
    val removeLabel = stringResource(Res.string.coparent_calendar_remove_action)
    val onToggle = avatar.onToggle
    // One node for TalkBack and VoiceOver: the name, the switch on the Calendar, and the removal as
    // the one custom action — the gestures' own long-click action and the initial are cleared, so
    // the removal is not listed twice and the initial is not a stop of its own.
    Box(
        modifier = Modifier
            .size(ITEM)
            .clearAndSetSemantics {
                contentDescription = description
                if (onToggle != null) {
                    role = Role.Switch
                    toggleableState = ToggleableState(avatar.layerOn)
                    onClick {
                        onToggle()
                        true
                    }
                }
                customActions = listOf(
                    CustomAccessibilityAction(removeLabel) {
                        asking = true
                        true
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        // Only the avatar is clipped to its circle; the clock beside it is drawn whole.
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(CircleShape)
                .coParentGestures(avatar, ask = { asking = true }),
            contentAlignment = Alignment.Center
        ) {
            Ring(chosen = onToggle != null && avatar.layerOn) {
                AccountAvatar(name = avatar.name, photoUrl = avatar.photoUrl, size = AVATAR)
            }
        }
        BusyBadge(modifier = Modifier.align(Alignment.BottomStart))
    }
    if (asking) {
        ConfirmationDialog(
            title = stringResource(Res.string.coparent_calendar_remove_title, avatar.name),
            message = stringResource(Res.string.coparent_calendar_remove_body),
            confirmText = stringResource(Res.string.coparent_calendar_remove_confirm),
            onConfirm = {
                asking = false
                avatar.onRemove()
            },
            onDismiss = { asking = false }
        )
    }
}

/**
 * What a touch does to the co-parent's avatar: on the Calendar a tap toggles their calendar; on Home
 * a tap does nothing. A long press [ask]s on both. What TalkBack hears is the slot's
 * ([CoParentSlot]), which clears these gestures' own semantics.
 */
@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.coParentGestures(avatar: CoParentAvatar, ask: () -> Unit): Modifier {
    val onToggle = avatar.onToggle
    return if (onToggle != null) {
        combinedClickable(role = Role.Switch, onLongClick = ask, onClick = onToggle)
    } else {
        pointerInput(Unit) { detectTapGestures(onLongPress = { ask() }) }
    }
}

/**
 * The co-parent's clock: a small `surface` disc at the slot's start, clear of the avatar the next
 * slot lays over its end. Decorative; the slot's description names the calendar.
 */
@Composable
private fun BusyBadge(modifier: Modifier) {
    Box(
        modifier = modifier
            .size(IconSizes.Inline)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface),
        contentAlignment = Alignment.Center
    ) {
        AppIcon(
            imageVector = Icons.Default.Schedule,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxSize().padding(Spacing.XXS)
        )
    }
}

/**
 * The settings gear as a disc as large as a ringed avatar ([ITEM]): `surfaceContainerHigh` with a
 * hairline `outlineVariant` edge, in an [IconButton], so its touch target and its place in the row are
 * the bare icon's.
 */
@Composable
private fun SettingsDisc(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Box(
            modifier = Modifier
                .size(ITEM)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(width = Dp.Hairline, color = MaterialTheme.colorScheme.outlineVariant, shape = CircleShape),
            contentAlignment = Alignment.Center
        ) {
            AppIcon(
                imageVector = Icons.Default.Settings,
                contentDescription = stringResource(Res.string.calendar_settings),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(GEAR_ICON)
            )
        }
    }
}

/**
 * The member filter the Calendar's avatars toggle.
 *
 * @property selected The members the grid is narrowed to; none means everyone
 * @property onToggle Adds a member to the filter or takes them out of it
 */
data class MemberFilter(
    val selected: List<FamilyMemberRef>,
    val onToggle: (FamilyMemberRef) -> Unit
)

/** The member filter's toggles, as many as [slots] take in sight and the rest scrolling. */
@Composable
private fun FilterAvatars(members: List<FamilyMember>, filter: MemberFilter, slots: Int) {
    Row(
        modifier = Modifier
            .widthIn(max = ITEM * slots - OVERLAP * (slots - 1))
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(-OVERLAP),
        verticalAlignment = Alignment.CenterVertically
    ) {
        members.forEach { member ->
            val chosen = filter.selected.names(member.ref)
            val description = stringResource(Res.string.calendar_filter_member_toggle, member.name)
            Box(
                modifier = Modifier
                    .size(ITEM)
                    .clip(CircleShape)
                    .toggleable(value = chosen, role = Role.Checkbox, onValueChange = { filter.onToggle(member.ref) })
                    .semantics { contentDescription = description },
                contentAlignment = Alignment.Center
            ) { RingedAvatar(member, chosen) }
        }
    }
}

/** The members as a picture: at most [slots] slots, the last a "+n" disc when they do not all fit. */
@Composable
private fun PictureAvatars(members: List<FamilyMember>, opensPhotos: Boolean, slots: Int) {
    if (members.isEmpty()) return
    val shown = if (members.size > slots) members.take(slots - 1) else members
    val overflow = members.size - shown.size
    val photos = shown.map { memberPhoto(it).takeIf { opensPhotos } }
    val anyOpens = photos.any { it != null }
    val description = stringResource(Res.string.children_avatars_description, members.joinToString(", ") { it.name })
    // With no photo to open the row is one described picture, as it always was; with one, each
    // avatar speaks for itself so a photo's avatar can be a button of its own.
    Row(
        modifier = if (anyOpens) Modifier else Modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(-OVERLAP),
        verticalAlignment = Alignment.CenterVertically
    ) {
        shown.forEachIndexed { index, member ->
            val photo = photos[index]
            when {
                photo != null -> PhotoAvatar(member, photo)
                anyOpens -> Box(
                    modifier = Modifier
                        .size(ITEM)
                        .clearAndSetSemantics { contentDescription = member.name },
                    contentAlignment = Alignment.Center
                ) { RingedAvatar(member, false) }
                else -> Box(modifier = Modifier.size(ITEM), contentAlignment = Alignment.Center) {
                    RingedAvatar(member, false)
                }
            }
        }
        if (overflow > 0) {
            // Once the row stops being one described picture, the disc must still name the members
            // it hides, or TalkBack reads "+2" and never who they are.
            val hidden = stringResource(
                Res.string.children_avatars_description,
                members.drop(shown.size).joinToString(", ") { it.name }
            )
            Box(
                modifier = Modifier
                    .size(ITEM)
                    .then(if (anyOpens) Modifier.clearAndSetSemantics { contentDescription = hidden } else Modifier),
                contentAlignment = Alignment.Center
            ) {
                Ring(chosen = false) {
                    InitialDisc(stringResource(Res.string.children_avatars_more, overflow))
                }
            }
        }
    }
}

/** [member]'s avatar as a button that opens [photo] full screen. */
@Composable
private fun PhotoAvatar(member: FamilyMember, photo: ViewablePhoto) {
    var open by remember { mutableStateOf(false) }
    val description = stringResource(Res.string.children_avatar_open_photo, member.name)
    Box(
        modifier = Modifier
            .size(ITEM)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = { open = true })
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) { RingedAvatar(member, false) }
    if (open) {
        FullScreenImageDialog(model = photo, contentDescription = member.name, onDismiss = { open = false })
    }
}

/** The photo [member] has that this viewer may see: a child's portrait or a pet's first photo. */
@Composable
private fun memberPhoto(member: FamilyMember): ViewablePhoto? {
    val child = member.child
    val pet = member.pet
    return when {
        child != null -> rememberRecordPhoto(child.photo, RecordPhotoKind.CHILD, child.id, child.familyId)
        pet != null -> rememberRecordPhoto(pet.photos.firstOrNull(), RecordPhotoKind.PET, pet.id, pet.familyId)
        else -> null
    }
}

/** [member]'s avatar in its ring: `primary` while [chosen], else the surface it stands on. */
@Composable
private fun RingedAvatar(member: FamilyMember, chosen: Boolean) {
    Ring(chosen) {
        val child = member.child
        val pet = member.pet
        when {
            child != null -> ChildAvatar(child, AVATAR)
            pet != null -> PetAvatar(pet, AVATAR)
            else -> InitialDisc(member.name.trim().take(1).uppercase())
        }
    }
}

@Composable
private fun Ring(chosen: Boolean, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface)
            .border(
                width = RING,
                color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                shape = CircleShape
            )
            .padding(RING)
    ) { content() }
}

/** A pet's initial, or the "+n" of the members not shown, on a tonal disc. */
@Composable
private fun InitialDisc(text: String) {
    Box(
        modifier = Modifier
            .size(AVATAR)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center
    ) {
        val style = MaterialTheme.typography.titleSmall
        CappedFontScale(max = fontScaleToFit(AVATAR, style.fontSize, INITIAL_SHARE)) {
            Text(text = text, style = style, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

/** How many avatars show before the rest scroll (a filter) or become "+n" (a picture). */
private const val MAX_VISIBLE = 3

/** An avatar, the ring around it and the slot it takes: the slot is the Calendar's touch target. */
private val AVATAR = 36.dp
private val RING = 2.dp
private val ITEM = 40.dp

/** How much neighbouring slots overlap: the 40 dp ringed avatars then overlap by 12 dp. */
private val OVERLAP = 12.dp

/** The gear's glyph inside its [ITEM] disc. */
private val GEAR_ICON = 22.dp
