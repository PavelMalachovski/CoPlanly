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
 *
 * @property coveredToMillis Where the layer's coverage really ends, epoch millis, exclusive: the
 *   window's end when nothing was dropped, else the start of the first interval the cap dropped.
 *   The publisher writes it as `windowTo`, so a cut layer never claims time it no longer holds.
 */
data class EncodedAvailability(val busy: List<Long>, val titles: List<String>?, val coveredToMillis: Long)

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
     *
     * [windowTo] is the end of the window the intervals were selected for. When intervals are
     * dropped, [EncodedAvailability.coveredToMillis] is the start of the first dropped one (of the
     * merged list in busy mode, the sorted list in titles mode): every dropped interval starts at or
     * after it, so everything before it is complete. Otherwise it is [windowTo].
     */
    fun encode(mode: ShareMode, intervals: List<BusyInterval>, windowTo: Long): EncodedAvailability {
        val sorted = intervals.sortedWith(compareBy({ it.startMillis }, { it.endMillis }))
        val max = MAX_NUMBERS / 2
        val listed = if (mode == ShareMode.BUSY) mergeBusy(sorted) else sorted
        val kept = listed.take(max)
        val coveredTo = listed.getOrNull(max)?.startMillis ?: windowTo
        val busy = kept.flatMap { listOf(it.startMillis, it.endMillis) }
        val titles = if (mode == ShareMode.TITLES) kept.map { (it.title ?: "").take(MAX_TITLE) } else null
        return EncodedAvailability(busy, titles, coveredTo)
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
