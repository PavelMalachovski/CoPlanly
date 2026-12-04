package com.coparently.app.data.availability

import com.coparently.app.data.platform.logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Asks for the owner's availability layer to be published again, soon (design
 * `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`, "O's phone: what is
 * published"). `EventRepositoryImpl` calls it after a write, so the repository does not depend on
 * [AvailabilityPublisher]; it must return at once and never throw.
 */
fun interface AvailabilityRefresh {
    /** Asks for one publish; safe to call repeatedly and from any thread. */
    fun requestRefresh()
}

/**
 * The build's two switches for calendar sharing (design, § Release: two flags).
 *
 * @property sharing The feature itself (`BuildConfig.CALENDAR_SHARING`, the iPhone's
 *   `CoplanlyCalendarSharing`): off, nothing is published at all.
 * @property google Whether Google Calendar imports count as busy time
 *   (`BuildConfig.CALENDAR_SHARING_GOOGLE`, `CoplanlyCalendarSharingGoogle`): off, they are left
 *   out of the layer entirely.
 */
data class AvailabilityFlags(val sharing: Boolean, val google: Boolean)

/**
 * The graph's [AvailabilityRefresh]: requests that arrive within [debounceMillis] of each other
 * are one publish, run in [scope] (the process's own), off the caller. A request during a publish
 * leaves exactly one more behind. A publish that throws is logged and never reaches the caller —
 * a refresh must never fail a save.
 *
 * @param publish One publish (`AvailabilityPublisher.publishAll`).
 */
class DebouncedAvailabilityRefresh(
    scope: CoroutineScope,
    private val debounceMillis: Long = DEBOUNCE_MILLIS,
    private val publish: suspend () -> Unit
) : AvailabilityRefresh {

    /** Pending requests, conflated: however many arrive, one element waits. */
    private val requests = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch {
            requests.consumeEach {
                delay(debounceMillis)
                // Whatever arrived while this one waited is served by the same publish.
                requests.tryReceive()
                publishLogged()
            }
        }
    }

    override fun requestRefresh() {
        requests.trySend(Unit)
    }

    private suspend fun publishLogged() {
        try {
            publish()
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception
        ) {
            logger.w(TAG, "Publishing the availability layer failed", e)
        }
    }

    private companion object {
        const val TAG = "AvailabilityRefresh"

        /** How long a burst of saves (a school import, say) is gathered into one publish. */
        const val DEBOUNCE_MILLIS = 3_000L
    }
}
