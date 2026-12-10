package com.coparently.app.presentation.common

import com.coparently.app.data.local.preferences.PreferenceKeys
import com.coparently.app.data.platform.SecurePreferences

/**
 * The user-defined event types stored on this phone: the one place the calendar's filter sheet and
 * the event form read and add them, so a type added in either is offered in both (tester notes,
 * 2 December 2026: a type could be added only in the filter sheet, behind the calendar's "?", and
 * the form offered no way to add one).
 *
 * A type carries a name and nothing else. Types had an icon, drawn in front of an event's title,
 * from 2 December to 9 December 2026, when the owner removed them after the meeting with Zuzana
 * ("remove the icons altogether"). What an older build stored under
 * [PreferenceKeys.CUSTOM_EVENT_TYPE_ICONS] is no longer read.
 */
object CustomEventTypes {

    /** The character an older build's icon list separated a type from its icon with. */
    private const val ICON_SEPARATOR = "="

    /** The types, in the order they were added. */
    fun read(preferences: SecurePreferences): List<String> =
        preferences.getString(PreferenceKeys.CUSTOM_EVENT_TYPES)
            ?.split(PreferenceKeys.LIST_SEPARATOR)
            ?.filter { it.isNotBlank() }
            ?: emptyList()

    /**
     * The stored form of [name]: trimmed, in lower case, without the list separator or the
     * character an older build's icon list used. Blank when nothing is left.
     */
    fun normalize(name: String): String =
        name.replace(PreferenceKeys.LIST_SEPARATOR, " ").replace(ICON_SEPARATOR, " ").trim().lowercase()

    /**
     * Adds [name] and answers the stored type, or null when [name] is blank or one of [builtIn]. An
     * existing type of that name keeps its place.
     */
    fun add(preferences: SecurePreferences, name: String, builtIn: List<String>): String? {
        val type = normalize(name)
        if (type.isBlank() || type in builtIn) return null
        val types = read(preferences)
        if (type !in types) {
            preferences.putString(
                PreferenceKeys.CUSTOM_EVENT_TYPES,
                (types + type).joinToString(PreferenceKeys.LIST_SEPARATOR)
            )
        }
        return type
    }
}
