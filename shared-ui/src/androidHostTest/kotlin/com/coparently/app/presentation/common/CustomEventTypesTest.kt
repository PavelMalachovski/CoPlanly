package com.coparently.app.presentation.common

import com.coparently.app.data.platform.SecurePreferences
import io.mockk.every
import io.mockk.mockk
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** A parent's own event types and their icons, as the filter sheet and the event form share them. */
class CustomEventTypesTest {

    private val store = mutableMapOf<String, String>()
    private val preferences: SecurePreferences = mockk(relaxed = true) {
        every { getString(any(), any()) } answers { store[firstArg()] ?: secondArg() }
        every { putString(any(), any()) } answers { store[firstArg()] = secondArg() }
    }
    private val builtIn = listOf("general", "school")

    @Test
    fun `a type is stored normalized with its icon and read back by both screens`() {
        val added = CustomEventTypes.add(preferences, "  Práce ", "💼", builtIn)

        assertEquals("práce", added)
        assertEquals(listOf("práce"), CustomEventTypes.read(preferences))
        assertEquals(mapOf("práce" to "💼"), CustomEventTypes.icons(preferences))
    }

    @Test
    fun `a built-in or blank name is refused`() {
        assertNull(CustomEventTypes.add(preferences, "School", null, builtIn))
        assertNull(CustomEventTypes.add(preferences, "  ", null, builtIn))
        assertEquals(emptyList(), CustomEventTypes.read(preferences))
    }

    @Test
    fun `adding an existing type again keeps its place and takes the new icon`() {
        CustomEventTypes.add(preferences, "work", null, builtIn)
        CustomEventTypes.add(preferences, "music", null, builtIn)
        CustomEventTypes.add(preferences, "Work", "⭐", builtIn)

        assertEquals(listOf("work", "music"), CustomEventTypes.read(preferences))
        assertEquals("⭐", CustomEventTypes.icons(preferences)["work"])
    }

    @Test
    fun `the separators of the stored lists never reach a name`() {
        assertEquals("a b c", CustomEventTypes.add(preferences, "a|b=c", "⭐", builtIn))
        assertEquals(mapOf("a b c" to "⭐"), CustomEventTypes.icons(preferences))
    }

    @Test
    fun `a built-in type has its own icon and general has none`() {
        assertEquals("🏫", EventTypeIcons.iconFor("school", emptyMap()))
        assertNull(EventTypeIcons.iconFor("general", emptyMap()))
        assertEquals("Swim", EventTypeIcons.withIcon(null, "Swim"))
        assertEquals("⭐ Swim", EventTypeIcons.withIcon("⭐", "Swim"))
    }
}
