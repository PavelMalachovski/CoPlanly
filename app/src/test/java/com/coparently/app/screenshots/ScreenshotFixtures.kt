package com.coparently.app.screenshots

import androidx.compose.runtime.Composable
import com.coparently.app.domain.custody.ContactWindow
import com.coparently.app.domain.family.FamilyMemberRef
import com.coparently.app.domain.holidays.Holiday
import com.coparently.app.domain.model.Event
import com.coparently.app.presentation.common.CoParentAvatar
import com.coparently.app.presentation.common.FamilyMember
import com.coparently.app.presentation.common.NamedParent
import com.coparently.app.presentation.common.ParentNames
import com.coparently.app.presentation.common.Parents
import com.coparently.app.presentation.common.rememberParentNames
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.datetime.toKotlinLocalDateTime
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.temporal.IsoFields

/**
 * Fixed data for the screenshot tests.
 *
 * Every date is pinned to May 2026 rather than read from the clock, so an image recorded next
 * month is the same image — the precondition for ever switching the suite from recording to
 * verifying against committed baselines. May is chosen for its content: two Czech public holidays
 * (the 1st and the 8th), a weekend on each edge of the grid, and days borrowed from April and June
 * in the first and last rows.
 */
object ScreenshotFixtures {

    /** The month the grid shows, and the month everything else happens in. */
    val MONTH: YearMonth = YearMonth.of(2026, 5)

    /**
     * "Today" for the agenda card: a Wednesday in the middle of the month, so it carries the
     * co-parent's contact window as well as its own events.
     */
    val TODAY: LocalDate = MONTH.atDay(13)

    const val MY_UID = "u1"
    const val CO_PARENT_UID = "u2"

    /**
     * Both parents named, so labels show names rather than fallbacks, resolved the way
     * `rememberParentNames` resolves them: the reader is "you" in the variant's language wherever
     * a screen addresses them (design audit H4), so the fallbacks are no longer never drawn.
     */
    val parentNames: ParentNames
        @Composable get() = rememberParentNames(
            Parents(
                me = NamedParent(uid = MY_UID, slot = SLOT_ONE, name = "Olya"),
                coParent = NamedParent(uid = CO_PARENT_UID, slot = SLOT_TWO, name = "Pavel"),
                isPaired = true,
                loaded = true
            )
        )

    private const val SLOT_ONE = "mom"
    private const val SLOT_TWO = "dad"

    /** Week-on, week-off by ISO week, handing over on Mondays — so the grid has handover days. */
    fun custodyFor(date: LocalDate): String =
        if (date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) % 2 == 0) SLOT_ONE else SLOT_TWO

    /** [custodyFor] for a kotlinx-datetime day, the one `MiniMonthModel` asks about (MON-24). */
    fun custodyOn(date: kotlinx.datetime.LocalDate): String = custodyFor(date.toJavaLocalDate())

    /** A Wednesday-afternoon contact window for whichever parent does not have the week. */
    fun contactWindowsFor(date: LocalDate): List<ContactWindow> =
        if (date.dayOfWeek == DayOfWeek.WEDNESDAY) {
            val other = if (custodyFor(date) == SLOT_ONE) SLOT_TWO else SLOT_ONE
            listOf(
                ContactWindow(
                    dayIndex = 2,
                    start = LocalTime(15, 0),
                    end = LocalTime(19, 0),
                    parent = other
                )
            )
        } else {
            emptyList()
        }

    /** May's two Czech public holidays, as `CzechHolidays` would produce them. */
    val holidays: Map<LocalDate, Holiday> = listOf(
        Holiday(MONTH.atDay(1).toKotlinLocalDate(), "Labour Day", "Svátek práce", "cs"),
        Holiday(MONTH.atDay(8).toKotlinLocalDate(), "Liberation Day", "Den vítězství", "cs")
    ).associateBy { it.date.toJavaLocalDate() }

    /**
     * A school vacation that runs off the end of the month: Baden-Württemberg's Whitsun break,
     * 26 May – 5 June 2026, as `GermanHolidays.forRegion("BW")` returns it. Mixed with Czech public
     * holidays on purpose — the grid draws whatever it is handed, and this puts the vacation line
     * (MON-13) on in-month days, on a weekend, and on the June days the last row borrows.
     */
    val schoolVacationDays: Set<LocalDate> =
        generateSequence(MONTH.atDay(WHITSUN_BREAK_START)) { it.plusDays(1) }
            .takeWhile { !it.isAfter(MONTH.plusMonths(1).atDay(WHITSUN_BREAK_END)) }
            .toSet()

    private const val WHITSUN_BREAK_START = 26
    private const val WHITSUN_BREAK_END = 5

    private val stamp: LocalDateTime = MONTH.atDay(1).atStartOfDay()

    /** An event in May with the fields the screens read; everything else at its default. */
    fun event(
        id: String,
        title: String,
        start: LocalDateTime,
        owner: String,
        durationMinutes: Long = 60
    ) = Event(
        id = id,
        title = title,
        startDateTime = start.toKotlinLocalDateTime(),
        endDateTime = start.plusMinutes(durationMinutes).toKotlinLocalDateTime(),
        eventType = "other",
        parentOwner = owner,
        createdAt = stamp.toKotlinLocalDateTime(),
        updatedAt = stamp.toKotlinLocalDateTime()
    )

    /** Today's three events, one of them long enough to wrap at 1.5× text. */
    val todayEvents: List<Event> = listOf(
        event("e1", "School drop-off", TODAY.atTime(7, 45), SLOT_ONE, durationMinutes = 30),
        event("e2", "Swimming lesson at the city pool", TODAY.atTime(15, 30), SLOT_TWO),
        event("e3", "Dentist", TODAY.atTime(18, 0), SLOT_ONE, durationMinutes = 45)
    )

    /** Events spread over the month, for the grid's dots. */
    val monthEvents: Map<LocalDate, List<Event>> = listOf(
        event("m1", "Parents' evening", MONTH.atDay(5).atTime(18, 0), SLOT_ONE),
        event("m2", "Football", MONTH.atDay(12).atTime(16, 0), SLOT_TWO),
        event("m3", "Football", MONTH.atDay(19).atTime(16, 0), SLOT_TWO),
        event("m4", "Birthday party", MONTH.atDay(23).atTime(14, 0), SLOT_ONE),
        event("m5", "Vet", MONTH.atDay(23).atTime(10, 0), SLOT_TWO)
    ).plus(todayEvents).groupBy { it.startDateTime.date.toJavaLocalDate() }

    /** The child and the pet an event can be about. */
    val members: List<FamilyMember> = listOf(
        FamilyMember(FamilyMemberRef.Child("c1"), "Mia"),
        FamilyMember(FamilyMemberRef.Pet("p1"), "Rex")
    )
}

/**
 * The co-parent who shares their calendar, as the header draws them: the fixture's co-parent, with
 * no account picture, so their initial.
 *
 * @param layerOn Whether their calendar is shown, which rings the Calendar's toggle in `primary`
 * @param toggles Whether a tap toggles it (the Calendar) or it is a picture (Home)
 */
internal fun coParentAvatar(layerOn: Boolean, toggles: Boolean): CoParentAvatar = CoParentAvatar(
    name = "Pavel",
    photoUrl = null,
    layerOn = layerOn,
    onToggle = if (toggles) ({}) else null,
    onRemove = {}
)
