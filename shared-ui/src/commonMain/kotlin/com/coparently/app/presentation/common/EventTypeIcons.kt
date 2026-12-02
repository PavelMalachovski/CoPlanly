package com.coparently.app.presentation.common

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import com.coparently.app.data.local.preferences.PreferenceKeys
import com.coparently.app.data.platform.SecurePreferences

/**
 * The icon an event type is drawn with in front of an event's title (tester notes, 2 December
 * 2026: "add event icons"; owner's answer: the icon comes from the type, and a parent picks the
 * icon of a type they add).
 *
 * An icon is an emoji, drawn as text: it needs no image, reads the same on Android and the iPhone,
 * and a type's icon is written in the type's own place rather than in a table of symbols. A type
 * with no icon ("general", or a parent's type added before icons) draws its title alone.
 */
object EventTypeIcons {

    /** The built-in types' icons; "general" has none, so an ordinary event is not decorated. */
    private val BUILT_IN = mapOf(
        "medical" to "🩺",
        "school" to "🏫",
        "sports" to "⚽",
        "birthday" to "🎂"
    )

    /**
     * The icons a parent picks from for a type of their own, in the order the picker shows them.
     * Everyday things a separated family schedules: work, travel, music, a club, a pet, a party,
     * a celebration, an appointment, a home, a car, a book, a shopping bag.
     */
    val CHOICES: List<String> = listOf(
        "💼", "✈️", "🎵", "🎨", "🏊", "⛸️",
        "🐾", "🎉", "🎄", "📋", "🏠", "🚗",
        "📚", "🛍️", "🍽️", "⭐"
    )

    /** [type]'s icon: a built-in type's own, else the one in [custom], else none. */
    fun iconFor(type: String, custom: Map<String, String>): String? = BUILT_IN[type] ?: custom[type]

    /** [title] with [icon] in front of it, or the title alone when there is no icon. */
    fun withIcon(icon: String?, title: String): String = if (icon.isNullOrBlank()) title else "$icon $title"
}

/**
 * The icons of this phone's own event types, as the screens that draw an event's title read them.
 * Empty by default, so a screen that provides nothing draws the built-in types' icons alone.
 */
val LocalCustomEventTypeIcons: ProvidableCompositionLocal<Map<String, String>> =
    staticCompositionLocalOf { emptyMap() }

/**
 * The user-defined event types stored on this phone, and the icon each was given — the one place
 * the calendar's filter sheet and the event form read and add them, so a type added in either is
 * offered in both (tester notes, 2 December 2026: a type could be added only in the filter sheet,
 * behind the calendar's "?", and the form offered no way to add one).
 */
object CustomEventTypes {

    private const val ICON_SEPARATOR = "="

    /** The types, in the order they were added. */
    fun read(preferences: SecurePreferences): List<String> =
        preferences.getString(PreferenceKeys.CUSTOM_EVENT_TYPES)
            ?.split(PreferenceKeys.LIST_SEPARATOR)
            ?.filter { it.isNotBlank() }
            ?: emptyList()

    /** Each type's icon; a type with none is absent. */
    fun icons(preferences: SecurePreferences): Map<String, String> =
        preferences.getString(PreferenceKeys.CUSTOM_EVENT_TYPE_ICONS)
            ?.split(PreferenceKeys.LIST_SEPARATOR)
            ?.mapNotNull { entry ->
                val type = entry.substringBefore(ICON_SEPARATOR, "")
                val icon = entry.substringAfter(ICON_SEPARATOR, "")
                if (type.isBlank() || icon.isBlank()) null else type to icon
            }
            ?.toMap()
            ?: emptyMap()

    /**
     * The stored form of [name]: trimmed, in lower case, without the two characters the stored
     * lists separate with. Blank when nothing is left.
     */
    fun normalize(name: String): String =
        name.replace(PreferenceKeys.LIST_SEPARATOR, " ").replace(ICON_SEPARATOR, " ").trim().lowercase()

    /**
     * Adds [name] with [icon] (or none) and answers the stored type, or null when [name] is blank or
     * one of [builtIn]. An existing type of that name keeps its place and takes the new icon.
     */
    fun add(preferences: SecurePreferences, name: String, icon: String?, builtIn: List<String>): String? {
        val type = normalize(name)
        if (type.isBlank() || type in builtIn) return null
        val types = read(preferences)
        if (type !in types) {
            preferences.putString(
                PreferenceKeys.CUSTOM_EVENT_TYPES,
                (types + type).joinToString(PreferenceKeys.LIST_SEPARATOR)
            )
        }
        if (!icon.isNullOrBlank()) {
            val icons = icons(preferences) + (type to icon)
            preferences.putString(
                PreferenceKeys.CUSTOM_EVENT_TYPE_ICONS,
                icons.entries.joinToString(PreferenceKeys.LIST_SEPARATOR) { "${it.key}$ICON_SEPARATOR${it.value}" }
            )
        }
        return type
    }
}
