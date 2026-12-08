package com.coparently.app.presentation.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.coparently.app.data.family.RecordPlace
import com.coparently.app.data.family.placementFamilyId
import com.coparently.app.domain.model.Event
import com.coparently.app.presentation.common.EventTypeIcons
import com.coparently.app.presentation.common.LocalCustomEventTypeIcons
import com.coparently.app.presentation.common.placeOf
import com.coparently.app.presentation.theme.CoPlanlyCorners
import com.coparently.app.presentation.theme.Spacing
import kotlinx.datetime.LocalDate
import kotlin.math.roundToInt

/** Width of the parent-coloured mark at a pill's start. */
internal val EVENT_PILL_MARK_WIDTH = 3.dp

/** Height of the bar a cell draws instead of a pill when the title has no room (an off-grid literal). */
private val EVENT_BAR_HEIGHT = 4.dp

/** The ellipsis a pill's title ends in when it is cut ([TextOverflow.Ellipsis]'s own). */
private const val ELLIPSIS = "\u2026"

/** The space between two stacked pills. */
private val PILL_GAP = Spacing.XXS

/**
 * The room after a pill's title, counted in the fit: at 2 dp a title that just fit ("Vet") ran
 * flush into the pill's end (text review, November 2026).
 */
internal val PILL_END_PADDING = Spacing.XS

/**
 * The pill's text: `labelSmall` on a tighter line, centred in it. `labelSmall`'s own 16 sp line did
 * not fit under the day number in a phone's 48 dp cell, and the UI tour showed the titles cut in half.
 */
@Composable
private fun pillTextStyle(): TextStyle = MaterialTheme.typography.labelSmall.copy(
    lineHeight = 13.sp,
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.None
    )
)

/**
 * The pills of one month cell and its "+n" (November 2026 redesign; they replaced the dots).
 *
 * A pill is the theme's `surface` with the title in `onSurface` — opaque, so the title reads on the
 * pill and not on the custody wash under it — and a 3 dp mark at its start in the event's colour:
 * its owner's full hue, the friend's teal when a calendar friend takes part, neutral for an earlier
 * family's event (the saturation rule's "marker" strength, as the dot was). No member initial: a
 * month chip carries none (FAM-5). On a day borrowed from a neighbouring month the whole pill is
 * dimmed as the dot was, because the grid must still say which month it shows.
 *
 * Up to two pills since calendar K1 (November 2026), each title on up to two lines broken at its
 * spaces and never inside a word ([pillTitleLines]): a title with a word wider than the pill takes
 * one line and ends in an ellipsis instead. "+n" ends the last pill's line. A pill is drawn only
 * where its first line fits under the day number ([pillLines]); a cell too short for any (a large
 * font, a short window) draws a bar in the mark's colour instead, never a title cut in half, and so
 * does a pill too narrow for its title's first letter and "…" ([pillTitleFits]: beside "+n", or at
 * 200 %), never a pill that holds only "…".
 *
 * No content description: the cell's own names the events.
 */
@Composable
internal fun DayCellPills(
    events: List<Event>,
    date: LocalDate,
    isCurrentMonth: Boolean,
    edgeInset: Dp,
    colourSlot: (Event) -> String,
    modifier: Modifier = Modifier
) {
    if (events.isEmpty()) return
    val style = pillTextStyle()
    val density = LocalDensity.current
    val lineHeight = with(density) { style.lineHeight.toDp() }
    val measurer = rememberTextMeasurer()
    val ordered = remember(events) { orderedForCell(events) }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (isCurrentMonth) 1f else OUTSIDE_MONTH_DOT_ALPHA)
    ) {
        val lines = pillLines(
            wanted = pillsFor(ordered).shown.size,
            height = maxHeight.value,
            lineHeight = lineHeight.value,
            gap = PILL_GAP.value
        )
        val pills = pillsFor(ordered, max = lines.size)
        if (pills.shown.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(PILL_GAP)) {
                pills.shown.forEachIndexed { index, event ->
                    val last = index == pills.shown.lastIndex
                    val segment = segmentOn(event, date)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.XXS),
                        verticalAlignment = Alignment.Top
                    ) {
                        if (segment.spans) {
                            // A day of a bar across the grid: one line, reaching the tile's edge on
                            // each side the event goes on, so the days read as one event.
                            BarSegment(
                                segment = segment,
                                mark = pillMarkColor(event, colourSlot),
                                style = style,
                                // Not into "+n" beside it, which the cell's padding does not hold.
                                edgeInset = edgeInset,
                                reachEnd = !(last && pills.more > 0),
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            EventPill(
                                event = event,
                                mark = pillMarkColor(event, colourSlot),
                                style = style,
                                measurer = measurer,
                                maxLines = lines[index],
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (last && pills.more > 0) MoreCount(pills.more, style)
                    }
                }
            }
        } else {
            EventBar(pillMarkColor(ordered.first(), colourSlot))
        }
    }
}

/** "+n" after a cell's last pill: how many of the day's events it does not draw. */
@Composable
private fun MoreCount(more: Int, style: TextStyle) {
    Text(
        text = "+$more",
        style = style,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        softWrap = false
    )
}

/**
 * One day of an event that lasts several days ([segmentOn]): the pill's surface and mark on one
 * line, square and reaching into the cell's [edgeInset] on each side the event goes on, so the
 * segments of one event meet across a week row at the tiles' gap. The title (with its type's icon)
 * runs along the bar's days in the week row as one line, each segment drawing its slice of it
 * ([barTitleSlice]), and ends in "…" only where the whole bar is too short for it. Hatched while
 * the event waits for an answer, as a pill is.
 */
@Composable
private fun BarSegment(
    segment: PillSegment,
    mark: Color,
    style: TextStyle,
    edgeInset: Dp,
    reachEnd: Boolean,
    modifier: Modifier = Modifier
) {
    val event = segment.event
    val surface = MaterialTheme.colorScheme.surface
    val density = LocalDensity.current
    val lineHeight = with(density) { style.lineHeight.toDp() }
    val start = if (segment.continuesBefore) edgeInset else 0.dp
    val end = if (segment.continuesAfter && reachEnd) edgeInset else 0.dp
    val title = eventPillTitle(event)
    BoxWithConstraints(modifier = modifier) {
        val slice = with(density) {
            barTitleSlice(
                segment = segment,
                row = BarRowGeometry(
                    slot = constraints.maxWidth.toFloat(),
                    edge = edgeInset.toPx(),
                    gap = CELL_GAP.toPx(),
                    startPadding = (EVENT_PILL_MARK_WIDTH + Spacing.XXS).toPx(),
                    endPadding = PILL_END_PADDING.toPx()
                )
            )
        }
        Box(
            modifier = Modifier
                .reaching(start = start, end = end)
                .height(lineHeight)
                .clip(CoPlanlyCorners.barSegment(openStart = segment.continuesBefore, openEnd = segment.continuesAfter))
                .background(surface)
                .drawBehind {
                    if (event.isWaiting()) drawWaitingHatch(mark.copy(alpha = WAITING_HATCH_ALPHA))
                    if (!segment.continuesBefore) {
                        drawRect(color = mark, size = Size(EVENT_PILL_MARK_WIDTH.toPx(), size.height))
                    }
                },
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = title,
                style = style,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                // The whole title's width, shifted to this segment's slice of it; the clip above
                // keeps it to the segment. A later day's slice says nothing to a screen reader:
                // the title is the first day's, and every cell's description names its events.
                modifier = Modifier.then(
                    if (segment.showsTitle) Modifier else Modifier.clearAndSetSemantics { }
                ).layout { measurable, constraints ->
                    val width = slice.width.roundToInt()
                    val placeable = measurable.measure(Constraints(minWidth = width, maxWidth = width))
                    layout(constraints.maxWidth, placeable.height) {
                        placeable.place(slice.x.roundToInt(), 0)
                    }
                }
            )
        }
    }
}

/**
 * Lays the content out [start] wider before and [end] wider after its slot, reaching into the
 * cell's padding there; never past it, since each is at most that padding.
 */
private fun Modifier.reaching(start: Dp, end: Dp): Modifier = layout { measurable, constraints ->
    val before = start.roundToPx()
    val after = end.roundToPx()
    val width = constraints.maxWidth + before + after
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-before, 0) }
}

/** An event's title as a pill writes it: its type's icon first, when the type has one. */
@Composable
private fun eventPillTitle(event: Event): String = EventTypeIcons.withIcon(
    EventTypeIcons.iconFor(event.eventType, LocalCustomEventTypeIcons.current),
    event.title
)

/**
 * The bar a cell draws in place of a pill whose title has no room — under the day number, or beside
 * "+n" in a narrow column: a [EVENT_BAR_HEIGHT] stroke in the mark's colour, never a pill that holds
 * only "…".
 */
@Composable
private fun EventBar(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(EVENT_BAR_HEIGHT)
            .clip(CoPlanlyCorners.Mark)
            .background(color)
    )
}

/**
 * The colour of an event's mark: its owner's hue (a private event its author's, [eventColourSlot]),
 * a friend's teal, or neutral for an earlier family.
 */
@Composable
private fun pillMarkColor(event: Event, colourSlot: (Event) -> String): Color = eventDotColor(
    // An earlier family's event is drawn neutral: its slot colour would now name the wrong person.
    parentOwner = if (
        placeOf(event.placementFamilyId, event.createdByFirebaseUid) == RecordPlace.EARLIER_FAMILY
    ) {
        ""
    } else {
        colourSlot(event)
    },
    // The pill as a whole is dimmed on a borrowed day; the mark must not be dimmed twice.
    isCurrentMonth = true,
    friendParticipates = !event.friendParticipates.isNullOrBlank()
)

/**
 * One event's pill: the surface, a leading mark in the event's colour, the title on up to
 * [maxLines] lines broken at its spaces, or on one line when a word of it is wider than the pill
 * ([pillTitleLines]), ellipsised where it still does not fit. No hyphenation: whether it works
 * depends on the locale and the platform, and the break must not.
 */
@Composable
private fun EventPill(
    event: Event,
    mark: Color,
    style: TextStyle,
    measurer: TextMeasurer,
    maxLines: Int,
    modifier: Modifier = Modifier
) {
    val textStyle = style.copy(hyphens = Hyphens.None, lineBreak = LineBreak.Paragraph)
    val title = eventPillTitle(event)
    val waiting = event.isWaiting()
    val widestWord = remember(title, textStyle, measurer) {
        titleWords(title).maxOfOrNull { word ->
            measurer.measure(text = word, style = textStyle, maxLines = 1, softWrap = false).size.width
        } ?: 0
    }
    // The least a title can show: its first letter and the ellipsis.
    val leastTitle = remember(title, textStyle, measurer) {
        measurer.measure(
            text = title.trim().take(1) + ELLIPSIS,
            style = textStyle,
            maxLines = 1,
            softWrap = false
        ).size.width
    }
    val lineHeight = with(LocalDensity.current) { textStyle.lineHeight.toDp() }
    BoxWithConstraints(modifier = modifier) {
        val padding = with(LocalDensity.current) {
            (EVENT_PILL_MARK_WIDTH + Spacing.XXS + PILL_END_PADDING).roundToPx()
        }
        val lineWidth = (constraints.maxWidth - padding).toFloat()
        if (pillTitleFits(leastTitle.toFloat(), lineWidth)) {
            Text(
                text = title,
                style = textStyle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = pillTitleLines(
                    widestWord = widestWord.toFloat(),
                    lineWidth = lineWidth,
                    maxLines = maxLines
                ),
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CoPlanlyCorners.Tag)
                    .background(MaterialTheme.colorScheme.surface)
                    .drawBehind {
                        // Waiting for the co-parent's answer: hatched in its own colour (December 2026).
                        if (waiting) drawWaitingHatch(mark.copy(alpha = WAITING_HATCH_ALPHA))
                        drawRect(color = mark, size = Size(EVENT_PILL_MARK_WIDTH.toPx(), size.height))
                    }
                    .padding(start = EVENT_PILL_MARK_WIDTH + Spacing.XXS, end = PILL_END_PADDING)
            )
        } else {
            // Not even one letter and "…" fit: the mark's bar, centred on the line the pill would
            // take, says there is an event, as a short cell's bar does.
            Box(
                modifier = Modifier.fillMaxWidth().height(lineHeight),
                contentAlignment = Alignment.CenterStart
            ) {
                EventBar(mark)
            }
        }
    }
}
