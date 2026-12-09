package com.coparently.app.presentation.calendar

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import com.coparently.app.domain.model.Event

/**
 * An event that waits for the co-parent's answer is drawn hatched on the parents' own grid
 * (tester notes, 2 December 2026: "when I add a new event I want to see it in the calendar,
 * hatched"): diagonal stripes in the event's own colour over its pill or block, so it reads as
 * proposed, not agreed. The same stripes the swap marks use, finer, for the same meaning.
 */
internal fun Event.isWaiting(): Boolean = acceptance.isPending

/**
 * Whether [viewerUid] may move or resize this event on the grid: anybody while it is agreed, and
 * while it waits only the parent who asked (owner, 9 December 2026). Since every shared event waits
 * for an answer, its author must be able to put it where they meant; the parent who answers it does
 * so with Accept or Decline, never by moving the question.
 */
internal fun Event.movableBy(viewerUid: String?): Boolean =
    !isWaiting() || (viewerUid != null && createdByFirebaseUid == viewerUid)

/** The stripes' colour: the event's mark at this strength, light enough for the title over it. */
internal const val WAITING_HATCH_ALPHA = 0.35f

/** Diagonal stripes in [color] across the whole area, drawn under the content. */
internal fun DrawScope.drawWaitingHatch(color: Color) {
    val stripe = WAITING_STRIPE_WIDTH.toPx()
    val period = WAITING_STRIPE_PERIOD.toPx()
    var x = -size.height
    while (x < size.width) {
        drawLine(color, Offset(x, size.height), Offset(x + size.height, 0f), strokeWidth = stripe)
        x += period
    }
}

private val WAITING_STRIPE_WIDTH = 2.dp
private val WAITING_STRIPE_PERIOD = 6.dp
