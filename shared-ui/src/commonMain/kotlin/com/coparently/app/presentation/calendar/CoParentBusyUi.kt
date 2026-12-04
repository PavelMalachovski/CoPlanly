package com.coparently.app.presentation.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.coparently.app.data.requests.minuteTicks
import com.coparently.app.domain.availability.BusyInterval
import com.coparently.app.presentation.common.CoParentLayer
import com.coparently.app.presentation.common.dashedRoundedBorder
import com.coparently.app.presentation.theme.CoPlanlyCorners
import com.coparently.app.presentation.theme.Spacing
import com.coparently.app.resources.Res
import com.coparently.app.resources.coparent_busy
import com.coparently.app.resources.coparent_busy_description
import com.coparently.app.utils.ReaderDateText
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.Instant

/** The busy column's width in Week view: a strip, with no room for words. */
internal val BUSY_COLUMN_WEEK = 12.dp

/** The busy column's width in Day view, which writes "Busy" or the title in it. */
internal val BUSY_COLUMN_DAY = 40.dp

/** The busy column's width in a view of [daysCount] days. */
internal fun busyColumnWidth(daysCount: Int) = if (daysCount == 1) BUSY_COLUMN_DAY else BUSY_COLUMN_WEEK

/** The corner of a busy block: [CoPlanlyCorners.Tag]'s, which the dashed edge follows. */
private val BUSY_BLOCK_CORNER = 4.dp

/** The shortest block drawn, so a few busy minutes stay visible and tappable at the edge. */
private val BUSY_BLOCK_MIN_HEIGHT = 6.dp

/** The month tile's busy mark: a line this thick along the top edge (the vacation line is the bottom). */
private val BUSY_MARK_THICKNESS = 2.dp

/** The month mark's dash and gap. */
private val BUSY_MARK_DASH = 4.dp
private val BUSY_MARK_GAP = 3.dp

/**
 * The co-parent's [layer] as the grid draws it: named, [fallbackName] when their profile has no
 * name, and cut into days in this phone's zone. Null while no layer is drawn.
 */
@Composable
internal fun rememberCoParentBusyLayer(layer: CoParentLayer?, fallbackName: String): CoParentBusyLayer? =
    remember(layer, fallbackName) {
        layer?.let {
            CoParentBusyLayer(
                name = it.name.ifBlank { fallbackName },
                intervals = it.intervals,
                zone = TimeZone.currentSystemDefault()
            )
        }
    }

/** The time now in epoch millis, moved on at each minute: the freshness line's clock. */
@Composable
internal fun rememberNowMillis(): Long {
    val now by produceState(Clock.System.now().toEpochMilliseconds()) {
        minuteTicks().collect { value = Clock.System.now().toEpochMilliseconds() }
    }
    return now
}

/**
 * Where one day's busy column sits in Day and Week view's event overlay, in the overlay's pixels.
 *
 * @property left The column's start: the day column's trailing [width]
 * @property width The column's width ([busyColumnWidth])
 * @property hourHeightPx One hour row's height
 * @property scrollPx How far the hour grid has scrolled, which the overlay follows
 * @property showLabel Day view writes "Busy" or the title in a block; Week's strip writes nothing
 */
internal data class BusyColumnPlace(
    val left: Float,
    val width: Float,
    val hourHeightPx: Float,
    val scrollPx: Float,
    val showLabel: Boolean
)

/**
 * The co-parent's busy time on one day of Day or Week view: a block per interval of [layer] on
 * [date] (each clipped to the day, [busyOnDay]) in the column [place] reserves at the day's trailing
 * edge, beside the parent's own events, never over them.
 *
 * A block is `surfaceContainerHighest` with a dashed `outline` edge — neutral, never a parent's hue.
 * It cannot be dragged or resized; a tap shows its time in a tooltip, and TalkBack reads it
 * ("Lana: busy 14:00–16:00", with the title in titles mode).
 */
@Composable
internal fun CoParentBusyColumn(layer: CoParentBusyLayer, date: LocalDate, place: BusyColumnPlace) {
    val blocks = remember(layer, date) { busyOnDay(layer.intervals, date, layer.zone) }
    blocks.forEach { interval -> CoParentBusyBlock(layer, interval, date, place) }
}

/** One interval of [CoParentBusyColumn], placed on the hour grid. */
@Composable
private fun CoParentBusyBlock(
    layer: CoParentBusyLayer,
    interval: BusyInterval,
    date: LocalDate,
    place: BusyColumnPlace
) {
    val density = LocalDensity.current
    val startMinutes = minutesIntoDay(interval.startMillis, date, layer.zone)
    val endMinutes = minutesIntoDay(interval.endMillis, date, layer.zone)
    val top = startMinutes.toFloat() / MINUTES_PER_HOUR * place.hourHeightPx - place.scrollPx
    val height = (endMinutes - startMinutes).toFloat() / MINUTES_PER_HOUR * place.hourHeightPx

    val times = stringResource(
        Res.string.coparent_busy_description,
        layer.name,
        busyTime(interval.startMillis, layer.zone),
        busyTime(interval.endMillis, layer.zone)
    )
    Box(
        modifier = Modifier
            .offset(
                x = with(density) { place.left.toDp() },
                y = with(density) { top.toDp() }
            )
            .width(with(density) { place.width.toDp() })
            .height(maxOf(with(density) { height.toDp() }, BUSY_BLOCK_MIN_HEIGHT))
    ) {
        BusyBlockFace(
            spoken = interval.title?.let { "$times, $it" } ?: times,
            label = (interval.title ?: stringResource(Res.string.coparent_busy)).takeIf { place.showLabel }
        )
    }
}

/**
 * A busy block's face: `surfaceContainerHighest` within a dashed `outline` edge, [label] written in
 * it when there is room (Day view), and a tap that shows [spoken] — the time — in a tooltip.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BusyBlockFace(spoken: String, label: String?) {
    val tooltip = rememberTooltipState()
    val scope = rememberCoroutineScope()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(spoken) } },
        state = tooltip
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CoPlanlyCorners.Tag)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .dashedRoundedBorder(
                    color = MaterialTheme.colorScheme.outline,
                    cornerRadius = BUSY_BLOCK_CORNER
                )
                // A tap only tells the time: the block is not the parent's to move or open.
                .clickable { scope.launch { tooltip.show() } }
                .semantics { contentDescription = spoken }
        ) {
            label?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(Spacing.XXS)
                        .clearAndSetSemantics { }
                )
            }
        }
    }
}

/** An instant's time of day in [zone], on the reader's clock. */
private fun busyTime(millis: Long, zone: TimeZone): String =
    ReaderDateText.time(Instant.fromEpochMilliseconds(millis).toLocalDateTime(zone).time)

/**
 * A month tile's busy mark (design, § V's phone): a short dashed line in [color] along the tile's
 * top edge, [inset] in from each side by the tile's own padding. The top, because the bottom edge is
 * the school-vacation line (MON-13); a line, never a fill or a hue (design refresh item 10).
 */
internal fun DrawScope.drawCoParentBusyMark(color: Color, inset: Float) {
    val thickness = BUSY_MARK_THICKNESS.toPx()
    val y = thickness / 2f
    drawLine(
        color = color,
        start = Offset(inset, y),
        end = Offset(size.width - inset, y),
        strokeWidth = thickness,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(BUSY_MARK_DASH.toPx(), BUSY_MARK_GAP.toPx()))
    )
}
