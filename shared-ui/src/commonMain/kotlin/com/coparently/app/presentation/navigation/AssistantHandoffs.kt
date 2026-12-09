package com.coparently.app.presentation.navigation

import com.coparently.app.domain.ai.AssistantAction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate

/**
 * What the CoPlanly assistant prepared, waiting for the screen that lets the parent check it: a new
 * event for the event form, days for the calendar's swap selection (`presentation/assistant/`).
 *
 * Held until consumed, as [CalendarDayRequests] is: the screen may not be composed yet when the
 * parent taps the suggestion. Nothing here is sent anywhere — the form and the swap sheet do that,
 * on the parent's own Save or Send.
 */
object AssistantHandoffs {

    private val _event = MutableStateFlow<AssistantAction.NewEvent?>(null)
    private val _swap = MutableStateFlow<AssistantAction.DaySwap?>(null)

    /** The event waiting for the form, or null. */
    val event: StateFlow<AssistantAction.NewEvent?> = _event.asStateFlow()

    /** The days waiting for the calendar's swap selection, or null. */
    val swap: StateFlow<AssistantAction.DaySwap?> = _swap.asStateFlow()

    /** Hands [action] to the event form; a newer one replaces one not yet opened. */
    fun offerEvent(action: AssistantAction.NewEvent) {
        _event.value = action
    }

    /** Hands [action] to the calendar's swap selection. */
    fun offerSwap(action: AssistantAction.DaySwap) {
        _swap.value = action
    }

    /** The event waiting, once. */
    fun consumeEvent(): AssistantAction.NewEvent? = _event.getAndUpdate { null }

    /** The swap waiting, once. */
    fun consumeSwap(): AssistantAction.DaySwap? = _swap.getAndUpdate { null }
}
