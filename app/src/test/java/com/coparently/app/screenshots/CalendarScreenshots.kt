package com.coparently.app.screenshots

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.coparently.app.domain.availability.BusyInterval
import com.coparently.app.domain.custody.SwapSides
import com.coparently.app.domain.family.FamilyMemberRef
import com.coparently.app.domain.model.ChildInfo
import com.coparently.app.domain.model.Event
import com.coparently.app.presentation.calendar.CalendarViewMode
import com.coparently.app.presentation.calendar.CoParentBusyLayer
import com.coparently.app.presentation.calendar.DayWeekView
import com.coparently.app.presentation.calendar.MonthView
import com.coparently.app.presentation.calendar.SwapDaysButton
import com.coparently.app.presentation.calendar.SwapMark
import com.coparently.app.presentation.calendar.components.CalendarGridCard
import com.coparently.app.presentation.calendar.components.CalendarHeader
import com.coparently.app.presentation.calendar.components.CalendarHeaderActions
import com.coparently.app.presentation.calendar.components.CalendarHeaderState
import com.coparently.app.presentation.calendar.components.CalendarLegendContent
import com.coparently.app.presentation.calendar.components.CalendarLegendState
import com.coparently.app.presentation.calendar.components.CalendarMonthBar
import com.coparently.app.presentation.calendar.components.ChangeRequestBanner
import com.coparently.app.presentation.calendar.components.CoParentCalendarLine
import com.coparently.app.presentation.calendar.components.CoParentLineState
import com.coparently.app.presentation.calendar.components.CustodyChangedBanner
import com.coparently.app.presentation.calendar.components.CustodyLegend
import com.coparently.app.presentation.calendar.components.DaySwapSelectionBar
import com.coparently.app.presentation.calendar.components.DaySwapSheetContent
import com.coparently.app.presentation.calendar.components.MonthBarFilters
import com.coparently.app.presentation.calendar.components.MonthBarView
import com.coparently.app.presentation.calendar.components.SwapSheetActions
import com.coparently.app.presentation.calendar.components.SwapSheetOffer
import com.coparently.app.presentation.calendar.components.TodayCard
import com.coparently.app.presentation.calendar.components.TodayModel
import com.coparently.app.presentation.calendar.components.VacationBanner
import com.coparently.app.presentation.calendar.swapMiniMonths
import com.coparently.app.presentation.common.FamilyMember
import com.coparently.app.testing.RobolectricTestApplication
import com.coparently.app.utils.ReaderDateText
import com.coparently.app.utils.unbreakableDate
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.datetime.toKotlinLocalDateTime
import kotlinx.datetime.toKotlinYearMonth
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The calendar's month grid with every layer `DayCellFills` stacks — the weekend base, the custody
 * band with its Monday handover diagonal, the two public holidays, event dots, a pending swap,
 * the Wednesday contact-window corners (MON-6b) and the school-vacation line across the month's
 * end (MON-13) — plus the three banners that sit over it.
 *
 * The grid is where a raw `MomPink`/`DadBlue` would be most visible, and where light theme was
 * least reviewed; its weekday header and banners are translated, so it takes the full set.
 *
 * @param variant Language, theme, font scale and palette for this run
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [SCREENSHOT_SDK], application = RobolectricTestApplication::class)
class CalendarScreenshots(variant: ScreenshotVariant) : ScreenshotMatrix(variant) {

    @Test
    fun monthGrid() = snap("calendar_month_grid") { MonthGridFixture() }

    /**
     * The header's one row (calendar K1, November 2026): the month with its year, "?" with the dot
     * an active filter gave it, the children's avatars as the member filter with Emma chosen, and
     * the gear.
     */
    @Test
    fun header() = snap("calendar_header") {
        val members = HEADER_CHILDREN.map { FamilyMember(FamilyMemberRef.Child(it.id), it.childName, it) }
        CalendarHeader(
            state = CalendarHeaderState(
                month = ScreenshotFixtures.MONTH.atDay(1).toKotlinLocalDate(),
                members = members,
                selectedMembers = listOf(members.first().ref)
            ),
            actions = CalendarHeaderActions(onJumpToDate = {}, onLegend = {}, onToggleMember = {}, onSettings = {})
        )
    }

    /**
     * The header with the co-parent who shares their calendar first among the avatars: once with
     * their calendar shown (ringed in `primary`), once hidden, then with three children, which take
     * the one slot left to them and the scroll.
     */
    @Test
    fun headerWithCoParent() = snap("calendar_header_coparent") {
        val members = HEADER_CHILDREN.map { FamilyMember(FamilyMemberRef.Child(it.id), it.childName, it) }
        val more = members + FamilyMember(FamilyMemberRef.Child("Eva"), "Eva")
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            listOf(true to members, false to members, true to more).forEach { (on, shown) ->
                CalendarHeader(
                    state = CalendarHeaderState(
                        month = ScreenshotFixtures.MONTH.atDay(1).toKotlinLocalDate(),
                        members = shown,
                        selectedMembers = emptyList(),
                        coParent = coParentAvatar(layerOn = on, toggles = true)
                    ),
                    actions = CalendarHeaderActions(
                        onJumpToDate = {},
                        onLegend = {},
                        onToggleMember = {},
                        onSettings = {}
                    )
                )
            }
        }
    }

    /**
     * The grid in its white card: the view's button with the filters' funnel (its dot on), Today,
     * "⇄" and "+", then the month.
     */
    @Test
    fun gridCard() = snap("calendar_grid_card") {
        CalendarGridCard {
            CalendarMonthBar(
                view = MonthBarView(CalendarViewMode.MONTH) {},
                onToday = {},
                filters = MonthBarFilters(active = true, onOpen = {}),
                onSwapDays = {},
                onAddEvent = {}
            )
            MonthGridFixture()
        }
    }

    /**
     * The co-parent's busy time in Month (design 2026-12-04): a dashed mark along the top of each
     * tile they are busy on, a borrowed June day's scaled like the vacation line, and the freshness
     * line under the bar.
     */
    @Test
    fun monthWithCoParentBusy() = snap("calendar_month_coparent_busy") {
        CalendarGridCard {
            CalendarMonthBar(
                view = MonthBarView(CalendarViewMode.MONTH) {},
                onToday = {},
                filters = MonthBarFilters(active = false, onOpen = {}),
                onSwapDays = {},
                onAddEvent = {}
            )
            CoParentCalendarLine(name = "Pavel", state = CoParentLineState(BUSY_NOW - 3 * HOUR_MILLIS, BUSY_NOW))
            MonthGridFixture(coParentBusy = coParentBusy(titles = false))
        }
    }

    /** Week view with the co-parent's busy column at each day's trailing edge: a strip, no words. */
    @Test
    fun weekWithCoParentBusy() = snap("calendar_week_coparent_busy") {
        DayWeekFixture(daysCount = 7, layer = coParentBusy(titles = false))
    }

    /** Day view's wider busy column, with the co-parent's titles in titles mode, beside an event. */
    @Test
    fun dayWithCoParentBusy() = snap("calendar_day_coparent_busy") {
        DayWeekFixture(daysCount = 1, layer = coParentBusy(titles = true))
    }

    /** The freshness line: not written yet, under an hour, hours, and past a day (dimmed). */
    @Test
    fun coParentCalendarLines() = snap("calendar_coparent_line") {
        Column(verticalArrangement = Arrangement.spacedBy(BANNER_GAP)) {
            listOf(null, BUSY_NOW - HOUR_MILLIS / 2, BUSY_NOW - 3 * HOUR_MILLIS, BUSY_NOW - 50 * HOUR_MILLIS)
                .forEach { CoParentCalendarLine(name = "Pavel", state = CoParentLineState(it, BUSY_NOW)) }
        }
    }

    /**
     * The line's two cues, one sentence at a time: the co-parent's layer cannot be read right now
     * (the grid draws nothing then), and the view reaches past their published window.
     */
    @Test
    fun coParentCalendarLineCues() = snap("calendar_coparent_line_cues") {
        Column(verticalArrangement = Arrangement.spacedBy(BANNER_GAP)) {
            CoParentCalendarLine(name = "Pavel", state = CoParentLineState(null, BUSY_NOW, readable = false))
            CoParentCalendarLine(
                name = "Pavel",
                state = CoParentLineState(
                    updatedAtMillis = BUSY_NOW - 3 * HOUR_MILLIS,
                    nowMillis = BUSY_NOW,
                    notSharedAfter = ScreenshotFixtures.TODAY.toKotlinLocalDate()
                )
            )
        }
    }

    /** The header's "?" sheet: what the colours mean. */
    @Test
    fun legendSheet() = snap("calendar_legend_sheet") {
        CalendarLegendContent(
            state = CalendarLegendState(
                hasSchedule = true,
                showContactWindows = true,
                showPendingSwap = true
            ),
            parentNames = ScreenshotFixtures.parentNames
        )
    }

    /** The Today card: the children with the reader, and the next event. */
    @Test
    fun todayCard() = snap("calendar_today_card") {
        val today = ScreenshotFixtures.TODAY.toKotlinLocalDate()
        val start = today.atTime(TODAY_EVENT_HOUR, 0)
        TodayCard(
            today = TodayModel(
                date = today,
                dayParent = "mom",
                childNames = HEADER_CHILDREN.map { it.childName },
                nextEvent = Event(
                    id = "dance",
                    title = "Dancing class",
                    startDateTime = start,
                    endDateTime = start,
                    eventType = "general",
                    parentOwner = "mom",
                    createdAt = start,
                    updatedAt = start
                ),
                hasEvents = true
            ),
            parentNames = ScreenshotFixtures.parentNames,
            onOpen = {}
        )
    }

    @Test
    fun banners() = snap("calendar_banners") {
        Column(verticalArrangement = Arrangement.spacedBy(BANNER_GAP)) {
            ChangeRequestBanner(pendingCount = PENDING_REQUESTS, onReview = {})
            // The layer's name is the family's own words; its dates are the reader's, each kept whole and
            // the dash kept with the first, so a narrow line breaks only after the dash.
            val from = unbreakableDate(ReaderDateText.date(LocalDate(VACATION_YEAR, 6, 27), "dMMM"))
            val to = unbreakableDate(ReaderDateText.date(LocalDate(VACATION_YEAR, 8, 31), "dMMM"))
            VacationBanner(label = "Summer holidays · $from\u00A0– $to")
            CustodyChangedBanner(byName = "Pavel", onDismiss = {})
        }
    }

    /**
     * The legend over the grid: both parents, the handover diagonal, the contact-time corner, a
     * swap waiting for an answer, and the "⇄" that starts a swap.
     */
    @Test
    fun legend() = snap("calendar_legend") {
        CustodyLegend(
            parentNames = ScreenshotFixtures.parentNames,
            showContactWindows = true,
            showPendingSwap = true,
            trailing = { SwapDaysButton(onClick = {}) }
        )
    }

    /** The bar while days are chosen: a line each way, and a day nobody is recorded for. */
    @Test
    fun selectionBar() = snap("calendar_swap_selection_bar") {
        val month = ScreenshotFixtures.MONTH
        DaySwapSelectionBar(
            sides = SwapSides(
                toOther = listOf(SWAP_GIVE_DAY, SWAP_GIVE_DAY + 1).map { month.atDay(it).toKotlinLocalDate() },
                toOfferer = listOf(month.atDay(SWAP_TAKE_DAY).toKotlinLocalDate()),
                unknown = listOf(month.atDay(SWAP_TAKE_DAY + 1).toKotlinLocalDate())
            ),
            parentNames = ScreenshotFixtures.parentNames,
            onNext = {},
            onCancel = {}
        )
    }

    /** The review sheet for an offer that gives two days and takes one, with its month. */
    @Test
    fun swapSheet() = snap("calendar_swap_sheet") {
        val month = ScreenshotFixtures.MONTH
        val give = listOf(month.atDay(SWAP_GIVE_DAY), month.atDay(SWAP_GIVE_DAY + 1))
        val take = listOf(month.atDay(SWAP_TAKE_DAY))
        DaySwapSheetContent(
            offer = SwapSheetOffer(
                sides = SwapSides(
                    toOther = give.map { it.toKotlinLocalDate() },
                    toOfferer = take.map { it.toKotlinLocalDate() }
                ),
                // The fixture family's co-parent, whom the rows name too ("→ Pavel").
                coParentName = ScreenshotFixtures.parentNames.parents.coParent?.name.orEmpty(),
                months = swapMiniMonths(
                    days = (give.associateWith { "dad" } + take.associateWith { "mom" })
                        .mapKeys { (day, _) -> day.toKotlinLocalDate() },
                    familyEvents = emptyList(),
                    custodyFor = ScreenshotFixtures::custodyOn
                )
            ),
            parentNames = ScreenshotFixtures.parentNames,
            actions = SwapSheetActions(onOffer = { _, _, _ -> }, onCancel = {}, onChangeDays = {})
        )
    }

    companion object {
        private val BANNER_GAP = 8.dp
        private const val TODAY_EVENT_HOUR = 16
        private val CHILD_STAMP = LocalDateTime(2026, 5, 1, 9, 0)
        private val HEADER_CHILDREN = listOf("Emma", "Leo").map {
            ChildInfo(id = it, childName = it, dateOfBirth = null, createdAt = CHILD_STAMP, updatedAt = CHILD_STAMP)
        }
        private const val PENDING_REQUESTS = 2
        private const val SWAP_GIVE_DAY = 13
        private const val SWAP_TAKE_DAY = 20
        private const val VACATION_YEAR = 2026

        /** The variants this class runs over. */
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants(): List<Array<Any>> = ScreenshotVariants.parameters(ScreenshotVariants.TEXT_HEAVY)
    }
}

private val MONTH_GRID_HEIGHT = 560.dp

/** The co-parent's busy time and its freshness line are read in UTC, whatever the machine's zone. */
private val BUSY_ZONE = TimeZone.UTC
private const val HOUR_MILLIS = 3_600_000L

/** "Now" for the freshness line: noon on the fixtures' today. */
private val BUSY_NOW = ScreenshotFixtures.TODAY.toKotlinLocalDate().atTime(12, 0).toInstant(BUSY_ZONE)
    .toEpochMilliseconds()

/**
 * A busy interval on day [day] of the fixtures' month (32 is 1 June, a borrowed day), from [from] to
 * [to] o'clock, past 24 into the next day.
 */
private fun busy(day: Int, from: Int, to: Int, title: String?): BusyInterval {
    val date = ScreenshotFixtures.MONTH.atDay(1).plusDays(day - 1L).toKotlinLocalDate()
    val start = date.atTime(from, 0).toInstant(BUSY_ZONE).toEpochMilliseconds()
    return BusyInterval(start, start + (to - from) * HOUR_MILLIS, title)
}

/**
 * The co-parent's busy time over the week of 18 May and around it: mornings, an afternoon beside the
 * Tuesday football, a night across Wednesday's midnight, a whole Thursday, and early May's few days.
 *
 * @param titles Titles mode, where Day view writes them; busy-only otherwise
 */
private fun coParentBusy(titles: Boolean): CoParentBusyLayer {
    fun t(title: String) = title.takeIf { titles }
    return CoParentBusyLayer(
        name = "Pavel",
        intervals = listOf(
            busy(day = 5, from = 8, to = 12, title = t("Office")),
            busy(day = 6, from = 13, to = 15, title = t("Office")),
            busy(day = 18, from = 9, to = 12, title = t("Office")),
            busy(day = 19, from = 15, to = 18, title = t("Client meeting in Brno")),
            busy(day = 19, from = 19, to = 20, title = t("Gym")),
            busy(day = 20, from = 22, to = 26, title = t("Night shift")),
            busy(day = 21, from = 0, to = 24, title = t("Trip")),
            busy(day = 23, from = 13, to = 15, title = t("Dentist")),
            busy(day = 32, from = 9, to = 11, title = t("Office"))
        ),
        zone = BUSY_ZONE
    )
}

/** Day or Week view on the week of Monday 18 May (today, the 13th, is not in it, so no clock line). */
@Composable
private fun DayWeekFixture(daysCount: Int, layer: CoParentBusyLayer) {
    Box(modifier = Modifier.height(MONTH_GRID_HEIGHT)) {
        DayWeekView(
            selectedDate = ScreenshotFixtures.MONTH.atDay(if (daysCount == 1) 19 else 18).toKotlinLocalDate(),
            daysCount = daysCount,
            events = ScreenshotFixtures.monthEvents.values.flatten(),
            getCustody = ScreenshotFixtures::custodyOn,
            parentNames = ScreenshotFixtures.parentNames,
            onDateChange = {},
            onEventClick = {},
            familyMembers = ScreenshotFixtures.members,
            coParentBusy = layer
        )
    }
}
private const val PENDING_SWAP_DAY = 27

/** The grid's events plus a summer camp from Tuesday 26 to Friday 29 May, on each of its days. */
private fun monthEventsWithCamp(): Map<LocalDate, List<Event>> {
    val start = ScreenshotFixtures.MONTH.atDay(CAMP_FIRST_DAY)
    val camp = ScreenshotFixtures.event("m6", "Summer camp", start.atStartOfDay(), "dad")
        .copy(endDateTime = start.plusDays(CAMP_DAYS - 1L).atTime(23, 59).toKotlinLocalDateTime())
    val days = ScreenshotFixtures.monthEvents.mapKeys { (day, _) -> day.toKotlinLocalDate() }.toMutableMap()
    repeat(CAMP_DAYS) { offset ->
        val day = start.plusDays(offset.toLong()).toKotlinLocalDate()
        days[day] = listOf(camp) + days[day].orEmpty()
    }
    return days
}

private const val CAMP_FIRST_DAY = 26
private const val CAMP_DAYS = 4

/** The day the fixture shows being chosen for a swap. */
private const val CHOSEN_SWAP_DAY = 20

/**
 * May 2026's grid with every `DayCellFills` layer: custody with contact windows, a holiday,
 * school vacation, a swap waiting for an answer, a day being chosen for one, and events, one of them
 * a bar across four days whose title runs along it. Shared with [ContrastScreenshots].
 */
@Composable
internal fun MonthGridFixture(coParentBusy: CoParentBusyLayer? = null) {
    Box(modifier = Modifier.height(MONTH_GRID_HEIGHT)) {
        // The fixtures' days are `java.time`; the grid's are kotlinx-datetime since it moved to
        // `:shared-ui` (MON-24 phase 2, slice 11c), so they are converted here, at the call.
        MonthView(
            selectedMonth = ScreenshotFixtures.MONTH.toKotlinYearMonth(),
            eventsByDay = monthEventsWithCamp(),
            getCustody = ScreenshotFixtures::custodyOn,
            getContactWindows = { day -> ScreenshotFixtures.contactWindowsFor(day.toJavaLocalDate()) },
            parentNames = ScreenshotFixtures.parentNames,
            onDayClick = {},
            onMonthChange = {},
            holidays = ScreenshotFixtures.holidays.mapKeys { (day, _) -> day.toKotlinLocalDate() },
            schoolVacationDays = ScreenshotFixtures.schoolVacationDays.mapTo(mutableSetOf()) { it.toKotlinLocalDate() },
            // Both forms of a swap mark: a day waiting for an answer, and one being chosen.
            swapMarks = mapOf(
                ScreenshotFixtures.MONTH.atDay(PENDING_SWAP_DAY).toKotlinLocalDate() to
                    SwapMark(toSlot = "dad", pending = true),
                ScreenshotFixtures.MONTH.atDay(CHOSEN_SWAP_DAY).toKotlinLocalDate() to
                    SwapMark(toSlot = "mom", pending = false)
            ),
            coParentBusy = coParentBusy
        )
    }
}
