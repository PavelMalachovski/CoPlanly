package com.coparently.app.presentation.calendar

import kotlin.test.Test
import kotlin.test.assertEquals

/** An event is drawn in its author's colour, else in its custody slot's (owner, 9 December 2026). */
class EventColourTest {

    @Test
    fun `the author's slot decides the colour`() {
        assertEquals("dad", authorSlotOr("dad", "mom"))
        assertEquals("mom", authorSlotOr("mom", "dad"))
    }

    @Test
    fun `an author who is not one of the two parents falls back to the custody slot`() {
        assertEquals("mom", authorSlotOr(null, "mom"))
        assertEquals("dad", authorSlotOr("friend", "dad"))
    }
}
