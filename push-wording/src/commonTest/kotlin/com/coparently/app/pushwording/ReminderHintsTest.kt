package com.coparently.app.pushwording

import com.coparently.app.pushwording.ReminderHints.Hint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What a reminder adds about what to bring (owner, 9 December 2026). */
class ReminderHintsTest {

    @Test
    fun `a medical event asks for the insurance card whatever its title`() {
        assertEquals(Hint.INSURANCE_CARD, ReminderHints.of("Lenička", "medical"))
    }

    @Test
    fun `a title names the hint in each of the five languages`() {
        assertEquals(Hint.INSURANCE_CARD, ReminderHints.of("Zubař - Lenička", "general"))
        assertEquals(Hint.INSURANCE_CARD, ReminderHints.of("Kinderarzt", null))
        assertEquals(Hint.INSURANCE_CARD, ReminderHints.of("К врачу", "general"))
        assertEquals(Hint.HELMET, ReminderHints.of("Bruslení na Štvanici", "sports"))
        assertEquals(Hint.HELMET, ReminderHints.of("Ski trip", "general"))
        assertEquals(Hint.HELMET, ReminderHints.of("Коньки", "sports"))
        assertEquals(Hint.SWIMSUIT, ReminderHints.of("Plavání", "sports"))
        assertEquals(Hint.SWIMSUIT, ReminderHints.of("Басейн", "sports"))
    }

    @Test
    fun `a title that names nothing adds nothing`() {
        assertNull(ReminderHints.of("Parents' evening", "school"))
        assertNull(ReminderHints.of("Skip the piano lesson", "general"))
        assertNull(ReminderHints.of("Kolonáda", "general"))
    }
}
