package com.coparently.app.presentation.availability

import com.coparently.app.domain.availability.ShareMode

/** The owner's three answers: titles, busy times, or no (a decline, or a closing of a granted share). */
enum class CalendarShareChoice {
    /** Times with the events' names. */
    EVERYTHING,

    /** Times alone. */
    BUSY,

    /** No: declines a request, or closes a granted share. */
    NO
}

/** The mode [this] grants, or null for no. */
internal fun CalendarShareChoice.toMode(): ShareMode? = when (this) {
    CalendarShareChoice.EVERYTHING -> ShareMode.TITLES
    CalendarShareChoice.BUSY -> ShareMode.BUSY
    CalendarShareChoice.NO -> null
}
