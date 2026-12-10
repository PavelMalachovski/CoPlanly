package com.coparently.app.domain.usecase

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.atTime
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/**
 * A custom recurrence, the "Custom…" of the event form's Repeat row (owner, 9 December 2026, after
 * the meeting with Zuzana: every N days, weeks or months; chosen weekdays; "the second Saturday of
 * the month"; an end after N times).
 *
 * **Stored in `Event.recurrencePattern` as an RFC 5545 rule** — `RRULE:FREQ=WEEKLY;INTERVAL=2;
 * BYDAY=TU,TH;COUNT=10` — in the field the presets ("daily", "weekly", …) already use, so the
 * schema, the wire form and the rules do not move. An older build does not know the text and reads
 * it as it reads any unknown pattern: the first occurrence alone, honestly short of the series. The
 * end date stays `Event.recurrenceEndDate`, which every build reads; `UNTIL` is never written here.
 *
 * Only this grammar is accepted, so a rule this build writes is one it can expand, and the calendar
 * feed can hand it to any calendar unchanged: `FREQ` DAILY, WEEKLY or MONTHLY; `INTERVAL` 1–99;
 * `BYDAY` a list of weekdays for WEEKLY, or one weekday with an ordinal (1–4, or -1 for the last)
 * for MONTHLY; `COUNT` 1–999. Anything else parses to null.
 *
 * @property frequency The unit a period is counted in.
 * @property interval How many units one period spans.
 * @property weekdays For [Frequency.WEEKLY], the days of each period's week; empty for the start's own.
 * @property ordinal For [Frequency.MONTHLY], which [weekdays] of the month (1–4, or -1 for the last);
 *   null for the start's own day of the month.
 * @property count How many occurrences there are in all, the first included; null for no limit.
 */
data class RecurrenceRule(
    val frequency: Frequency,
    val interval: Int = 1,
    val weekdays: Set<DayOfWeek> = emptySet(),
    val ordinal: Int? = null,
    val count: Int? = null
) {

    /** A rule's unit. */
    enum class Frequency { DAILY, WEEKLY, MONTHLY }

    init {
        require(interval in 1..MAX_INTERVAL) { "interval" }
        require(count == null || count in 1..MAX_COUNT) { "count" }
        require(ordinal == null || (frequency == Frequency.MONTHLY && weekdays.size == 1 && ordinal in ORDINALS)) {
            "ordinal"
        }
        require(frequency != Frequency.MONTHLY || ordinal != null || weekdays.isEmpty()) { "monthly weekdays" }
        require(frequency != Frequency.DAILY || weekdays.isEmpty()) { "daily weekdays" }
    }

    /** The stored text, canonical: the same rule always writes the same text. */
    fun encode(): String = buildString {
        append(PREFIX).append("FREQ=").append(frequency.name)
        if (interval != 1) append(";INTERVAL=").append(interval)
        if (weekdays.isNotEmpty()) {
            append(";BYDAY=")
            append(ordinal?.toString().orEmpty())
            append(weekdays.sortedBy { it.isoDayNumber }.joinToString(",") { CODES.getValue(it) })
        }
        count?.let { append(";COUNT=").append(it) }
    }

    /**
     * The occurrences' starts from the first one a range ending no earlier than [target] can hold,
     * in order, [start] (the event's own) the first of all — RFC 5545 counts the start as an
     * occurrence even where the rule would not produce it. With a [count] the series is walked from
     * the start, since the limit counts from there; without one it skips to [target]'s period.
     */
    // The walk skips days before the start and stops at the count: two jumps, each one line.
    @Suppress("LoopWithTooManyJumpStatements")
    internal fun starts(start: LocalDateTime, target: LocalDateTime): Sequence<LocalDateTime> = sequence {
        val first = start.date
        val skipped = if (count == null) firstPeriodNear(first, target.date) else 0L
        var emitted = 0
        var startDone = skipped > 0
        var period = skipped
        while (period <= skipped + MAX_PERIODS) {
            for (day in daysIn(first, period)) {
                if (day < first) continue
                if (!startDone) {
                    startDone = true
                    yield(start)
                    emitted++
                    if (count != null && emitted >= count) return@sequence
                    if (day == first) continue
                }
                yield(day.atTime(start.time))
                emitted++
                if (count != null && emitted >= count) return@sequence
            }
            period++
        }
    }

    /** The days a period holds, in order: period 0 is the one the start falls in. */
    private fun daysIn(first: LocalDate, period: Long): List<LocalDate> {
        val step = period * interval
        return when (frequency) {
            Frequency.DAILY -> listOf(first.plus(step, DateTimeUnit.DAY))
            Frequency.WEEKLY -> if (weekdays.isEmpty()) {
                listOf(first.plus(step * DAYS_PER_WEEK, DateTimeUnit.DAY))
            } else {
                val monday = mondayOf(first).plus(step * DAYS_PER_WEEK, DateTimeUnit.DAY)
                weekdays.sortedBy { it.isoDayNumber }.map { monday.plus(it.isoDayNumber - 1, DateTimeUnit.DAY) }
            }
            Frequency.MONTHLY -> if (ordinal == null) {
                // Counted from the start each time, as the preset does, so the 31st comes back.
                listOf(first.plus(step, DateTimeUnit.MONTH))
            } else {
                val month = LocalDate(first.year, first.month, 1).plus(step, DateTimeUnit.MONTH)
                listOfNotNull(nthWeekday(month, weekdays.single(), ordinal))
            }
        }
    }

    /** The last period that ends before [target], or 0 — where a walk without a count may begin. */
    private fun firstPeriodNear(first: LocalDate, target: LocalDate): Long {
        if (target <= first) return 0
        val units = when (frequency) {
            Frequency.DAILY -> target.toEpochDays() - first.toEpochDays()
            Frequency.WEEKLY -> (mondayOf(target).toEpochDays() - mondayOf(first).toEpochDays()) / DAYS_PER_WEEK
            Frequency.MONTHLY ->
                (target.year - first.year) * MONTHS_PER_YEAR + (target.month.ordinal - first.month.ordinal)
        }
        return (units / interval - 1).coerceAtLeast(0)
    }

    /** Companion: the parser and the grammar's limits. */
    companion object {
        /** The prefix the stored text starts with, as an iCalendar line does. */
        const val PREFIX = "RRULE:"
        const val MAX_INTERVAL = 99
        const val MAX_COUNT = 999

        /** The ordinals a monthly rule accepts: the first four, and the last. */
        @Suppress("MagicNumber") // the ordinals themselves
        val ORDINALS: Set<Int> = setOf(1, 2, 3, 4, -1)

        private const val DAYS_PER_WEEK = 7L
        private const val MONTHS_PER_YEAR = 12L

        /** Periods a walk looks through past its first before it gives up: about 40 years of days. */
        private const val MAX_PERIODS = 15_000L

        private val CODES = mapOf(
            DayOfWeek.MONDAY to "MO",
            DayOfWeek.TUESDAY to "TU",
            DayOfWeek.WEDNESDAY to "WE",
            DayOfWeek.THURSDAY to "TH",
            DayOfWeek.FRIDAY to "FR",
            DayOfWeek.SATURDAY to "SA",
            DayOfWeek.SUNDAY to "SU"
        )
        private val DAYS = CODES.entries.associate { (day, code) -> code to day }
        private val ORDINAL_DAY = Regex("^(-1|[1-4])(MO|TU|WE|TH|FR|SA|SU)$")

        /**
         * [pattern] as a rule, or null for a preset, a blank, or anything outside the grammar. One
         * early return per way a text can fall outside it, which reads better than one condition.
         */
        @Suppress("CyclomaticComplexMethod", "ReturnCount")
        fun parse(pattern: String?): RecurrenceRule? {
            if (pattern == null || !pattern.startsWith(PREFIX, ignoreCase = true)) return null
            val parts = pattern.substring(PREFIX.length).split(';').filter { it.isNotEmpty() }
            val fields = parts.map { it.substringBefore('=').uppercase() to it.substringAfter('=', "") }
            if (fields.map { it.first }.toSet().size != fields.size) return null
            val map = fields.toMap()
            if (!map.keys.all { it in setOf("FREQ", "INTERVAL", "BYDAY", "COUNT") }) return null
            val frequency = Frequency.entries.firstOrNull { it.name == map["FREQ"]?.uppercase() } ?: return null
            val interval = map["INTERVAL"]?.let { it.toIntOrNull() ?: return null } ?: 1
            val count = map["COUNT"]?.let { it.toIntOrNull() ?: return null }
            var ordinal: Int? = null
            val weekdays = map["BYDAY"]?.let { list ->
                val codes = list.uppercase().split(',')
                if (frequency == Frequency.MONTHLY) {
                    val match = codes.singleOrNull()?.let { ORDINAL_DAY.matchEntire(it) } ?: return null
                    ordinal = match.groupValues[1].toInt()
                    setOf(DAYS.getValue(match.groupValues[2]))
                } else {
                    codes.map { DAYS[it] ?: return null }.toSet().takeIf { it.size == codes.size } ?: return null
                }
            } ?: emptySet()
            return runCatching { RecurrenceRule(frequency, interval, weekdays, ordinal, count) }.getOrNull()
        }

        /** The Monday of [date]'s ISO week. */
        internal fun mondayOf(
            date: LocalDate
        ): LocalDate = date.minus(date.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)

        /**
         * The [ordinal]th [day] of [monthStart]'s month (-1 the last), or null when the month has no
         * such day — a fifth Saturday is never asked for, so only the last could be missing, and it
         * never is.
         */
        internal fun nthWeekday(monthStart: LocalDate, day: DayOfWeek, ordinal: Int): LocalDate? {
            val next = monthStart.plus(1, DateTimeUnit.MONTH)
            return if (ordinal > 0) {
                val offset = (day.isoDayNumber - monthStart.dayOfWeek.isoDayNumber + WEEK) % WEEK
                monthStart.plus(offset + (ordinal - 1) * WEEK, DateTimeUnit.DAY).takeIf { it < next }
            } else {
                val last = next.minus(1, DateTimeUnit.DAY)
                last.minus((last.dayOfWeek.isoDayNumber - day.isoDayNumber + WEEK) % WEEK, DateTimeUnit.DAY)
            }
        }

        /**
         * The ordinal of [date]'s weekday in its month, as the form offers it: 1–4, or -1 for a fifth
         * one, which only "the last" can repeat.
         */
        fun ordinalOf(date: LocalDate): Int {
            val n = (date.day - 1) / WEEK + 1
            return if (n > LAST_NUMBERED) LAST else n
        }

        /** Whether [date] is the last of its weekday in its month, so "the last" may be offered too. */
        fun isLastOfMonth(date: LocalDate): Boolean = date.plus(WEEK, DateTimeUnit.DAY).month != date.month

        /** Days in a week, as an Int for the day arithmetic above. */
        private const val WEEK = 7

        /** The highest numbered ordinal, and the one that stands for "the last". */
        private const val LAST_NUMBERED = 4
        private const val LAST = -1
    }
}
