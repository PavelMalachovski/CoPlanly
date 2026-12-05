package com.coparently.app.data.remote.firebase

import android.app.Application
import android.content.Context
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * A build whose calendar-sharing flag is off shows no calendar-share push (hardening M7): a
 * co-parent on a flag-on build can still queue one, and it would open a feature this build hides.
 * The push is still evidence of a change, so the sync it triggers runs all the same.
 *
 * Robolectric for the resources and the notification manager; the phone's own is
 * `PushNotificationTest`'s, on a debug build where the flag is on.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PushNotifierCalendarSharingTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun push(type: String, vararg extra: Pair<String, String>): Map<String, String> = mapOf(
        PushPayload.TYPE to type,
        PushPayload.TARGET_USER_ID to SIGNED_IN,
        PushPayload.FAMILY_ID to "a__b",
        PushPayload.ACTOR to "Lana"
    ) + extra

    private val calendarSharePushes = listOf(
        push(PushPayload.CALENDAR_SHARE_REQUESTED),
        push(PushPayload.CALENDAR_SHARE_ANSWERED, PushPayload.SHARE_MODE to "busy")
    )

    @Test
    fun `a calendar share push posts nothing when the build has no calendar sharing`() {
        val notifier = PushNotifier(context, calendarSharing = false)
        for (data in calendarSharePushes) {
            var synced = 0
            assertNull(notifier.receive(data, SIGNED_IN) { synced++ }, data[PushPayload.TYPE])
            assertEquals(1, synced, "the push still syncs: ${data[PushPayload.TYPE]}")
        }
    }

    @Test
    fun `a calendar share push posts when the build has calendar sharing`() {
        val notifier = PushNotifier(context, calendarSharing = true)
        for (data in calendarSharePushes) {
            assertNotNull(notifier.receive(data, SIGNED_IN), data[PushPayload.TYPE])
        }
    }

    @Test
    fun `every other push posts in a build without calendar sharing`() {
        val expense = push(
            PushPayload.EXPENSE_ADDED,
            PushPayload.SUBJECT to "Groceries",
            "amount" to "12.50",
            "currency" to "EUR"
        )
        assertNotNull(PushNotifier(context, calendarSharing = false).receive(expense, SIGNED_IN))
    }

    private companion object {
        const val SIGNED_IN = "uid-alice"
    }
}
