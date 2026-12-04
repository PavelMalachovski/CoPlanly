package com.coparently.app.domain.availability

/**
 * One stretch of the owner's time that is taken.
 *
 * @property startMillis Start, epoch millis.
 * @property endMillis End, epoch millis, exclusive.
 * @property title The event's title, or null when none is shared.
 */
data class BusyInterval(val startMillis: Long, val endMillis: Long, val title: String?)

/**
 * The stored form of a layer: [busy] holds start and end pairs, [titles] one title per pair or
 * null in busy mode.
 */
data class EncodedAvailability(val busy: List<Long>, val titles: List<String>?)

/**
 * The one definition of how an availability layer is written and read (design, "O's phone: what
 * is published"). Both the publisher and the reader go through it.
 */
object AvailabilityCodec {
    /** The most numbers a layer holds, so at most half as many intervals. */
    const val MAX_NUMBERS = 2_000

    /** The longest title kept, in characters. */
    const val MAX_TITLE = 100

    /**
     * Writes [intervals]. They are sorted first. [ShareMode.BUSY] merges overlapping or touching
     * intervals and drops every title; [ShareMode.TITLES] keeps one per entry, a null title as
     * `""`, cut at [MAX_TITLE]. At most `MAX_NUMBERS / 2` intervals are kept, the earliest.
     */
    fun encode(mode: ShareMode, intervals: List<BusyInterval>): EncodedAvailability {
        val sorted = intervals.sortedWith(compareBy({ it.startMillis }, { it.endMillis }))
        val max = MAX_NUMBERS / 2
        return when (mode) {
            ShareMode.BUSY -> {
                val busy = mergeBusy(sorted).take(max).flatMap { listOf(it.startMillis, it.endMillis) }
                EncodedAvailability(busy, null)
            }
            ShareMode.TITLES -> {
                val kept = sorted.take(max)
                val busy = kept.flatMap { listOf(it.startMillis, it.endMillis) }
                EncodedAvailability(busy, kept.map { (it.title ?: "").take(MAX_TITLE) })
            }
        }
    }

    private fun mergeBusy(sorted: List<BusyInterval>): List<BusyInterval> {
        val merged = ArrayList<BusyInterval>()
        for (i in sorted) {
            val last = merged.lastOrNull()
            if (last != null && i.startMillis <= last.endMillis) {
                merged[merged.lastIndex] = last.copy(endMillis = maxOf(last.endMillis, i.endMillis))
            } else {
                merged.add(i)
            }
        }
        return merged
    }

    /**
     * Reads a layer. An odd [busy], or [titles] that do not match its pairs, read as nothing; a
     * `""` title is null.
     */
    fun decode(busy: List<Long>, titles: List<String>?): List<BusyInterval> {
        if (busy.size % 2 != 0) return emptyList()
        if (titles != null && titles.size * 2 != busy.size) return emptyList()
        return List(busy.size / 2) { n ->
            BusyInterval(
                startMillis = busy[2 * n],
                endMillis = busy[2 * n + 1],
                title = titles?.get(n)?.ifEmpty { null }
            )
        }
    }
}
