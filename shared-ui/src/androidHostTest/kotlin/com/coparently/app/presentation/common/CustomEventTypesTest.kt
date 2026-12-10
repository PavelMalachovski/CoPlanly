package com.coparently.app.presentation.common

import com.coparently.app.data.local.preferences.PreferenceKeys
import com.coparently.app.data.platform.SecurePreferences
import io.mockk.every
import io.mockk.mockk
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** A parent's own event types, as the filter sheet and the event form share them. */
class CustomEventTypesTest {

    private val store = mutableMapOf<String, String>()
    private val preferences: SecurePreferences = mockk(relaxed = true) {
        every { getString(any(), any()) } answers { store[firstArg()] ?: secondArg() }
        every { putString(any(), any()) } answers { store[firstArg()] = secondArg() }
    }
    private val builtIn = listOf("general", "school")

    @Test
    fun `a type is stored normalized and read back by both screens`() {
        val added = CustomEventTypes.add(preferences, "  Práce ", builtIn)

        assertEquals("práce", added)
        assertEquals(listOf("práce"), CustomEventTypes.read(preferences))
    }

    @Test
    fun `a built-in or blank name is refused`() {
        assertNull(CustomEventTypes.add(preferences, "School", builtIn))
        assertNull(CustomEventTypes.add(preferences, "  ", builtIn))
        assertEquals(emptyList(), CustomEventTypes.read(preferences))
    }

    @Test
    fun `adding an existing type again keeps its place`() {
        CustomEventTypes.add(preferences, "work", builtIn)
        CustomEventTypes.add(preferences, "music", builtIn)
        CustomEventTypes.add(preferences, "Work", builtIn)

        assertEquals(listOf("work", "music"), CustomEventTypes.read(preferences))
    }

    @Test
    fun `the separators of the stored lists never reach a name`() {
        assertEquals("a b c", CustomEventTypes.add(preferences, "a|b=c", builtIn))
    }

    @Test
    fun `an icon an older build stored is left alone and never written`() {
        store[PreferenceKeys.CUSTOM_EVENT_TYPE_ICONS] = "work=⭐"
        CustomEventTypes.add(preferences, "music", builtIn)

        assertEquals("work=⭐", store[PreferenceKeys.CUSTOM_EVENT_TYPE_ICONS])
        assertEquals(listOf("music"), CustomEventTypes.read(preferences))
    }
}
