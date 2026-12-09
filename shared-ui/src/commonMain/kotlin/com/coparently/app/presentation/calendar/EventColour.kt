package com.coparently.app.presentation.calendar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import com.coparently.app.data.family.RecordPlace
import com.coparently.app.domain.model.Event
import com.coparently.app.presentation.common.placeOf

/**
 * The slot of the parent a uid names, or null for anybody the family on screen does not hold —
 * what the calendar colours an event by. The calendar provides it from `ParentNames.slotForUid`;
 * the default answers null, so a preview or a screenshot that provides nothing draws by
 * [Event.parentOwner], as before.
 */
val LocalEventAuthorSlot: ProvidableCompositionLocal<(String?) -> String?> =
    staticCompositionLocalOf { { null } }

/**
 * The slot whose colour an event is drawn in: **the parent who created it** (owner, 9 December
 * 2026, after the meeting with Zuzana: "every event the other parent adds is in his colour"),
 * else [Event.parentOwner] when the author is not one of the family's two parents (an older
 * record with no author, a stranger's), and none ("") for an earlier family's event, whose slot
 * colour would now name the wrong person (design refresh item 12).
 *
 * Only the colour moves: [Event.parentOwner] stays the custody slot whose day the event is on,
 * which the day's wash, swaps and the stored document keep meaning.
 */
@Composable
internal fun eventColourSlot(event: Event): String {
    if (placeOf(event.placementFamilyId, event.createdByFirebaseUid) == RecordPlace.EARLIER_FAMILY) return ""
    return authorSlotOr(LocalEventAuthorSlot.current(event.createdByFirebaseUid), event.parentOwner)
}

/** [authorSlot] when it is a parent slot, else [parentOwner]. */
internal fun authorSlotOr(authorSlot: String?, parentOwner: String): String =
    authorSlot?.takeIf { it == "mom" || it == "dad" } ?: parentOwner
