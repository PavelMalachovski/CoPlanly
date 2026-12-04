package com.coparently.app.data.repository

import com.coparently.app.data.availability.AvailabilityRefresh
import com.coparently.app.data.local.dao.EventDao
import com.coparently.app.data.local.entity.EventEntity
import com.coparently.app.data.remote.firebase.FirestoreEventDataSource
import com.coparently.app.data.remote.firebase.SignedInUser
import com.coparently.app.domain.events.EventTimestamp
import com.coparently.app.domain.model.Event
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.toKotlinLocalDateTime
import org.junit.Test
import java.time.LocalDateTime
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * What [EventRepositoryImpl] does for the owner's calendar share (design 2026-12-04): the range the
 * publisher reads keeps every event Room holds, and every write asks for a publish without ever
 * failing for it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EventRepositoryAvailabilityRefreshTest {

    private val eventDao: EventDao = mockk(relaxed = true)
    private val firebaseAuthService: SignedInUser = mockk()

    private val now = LocalDateTime.of(2026, 7, 23, 10, 0)

    init {
        // No signed-in user: every write stays local, so nothing but Room and the refresh is reached.
        every { firebaseAuthService.getCurrentUid() } returns null
    }

    private fun repository(refresh: AvailabilityRefresh = AvailabilityRefresh { }) = EventRepositoryImpl(
        eventDao = eventDao,
        userDao = mockk(relaxed = true),
        firebaseAuthService = firebaseAuthService,
        firestoreEventDataSource = mockk<FirestoreEventDataSource>(relaxed = true),
        activityAnnouncer = mockk(relaxed = true),
        eventVersionRecorder = mockk(relaxed = true),
        fcmService = mockk(relaxed = true),
        availabilityRefresh = refresh
    )

    @Test
    fun `the calendar share's range keeps every event Room holds and expands a waiting series`() = runTest {
        // AvailabilitySources decides what counts, so this range filters nothing: not the family on
        // screen, not a waiting or declined answer. Room's own query already leaves tombstones out.
        every { eventDao.getSingleEventsByDateRange(any(), any()) } returns flowOf(
            listOf(
                baseEntity().copy(id = "ordinary", familyId = "uidA__uidB"),
                baseEntity().copy(id = "otherFamily", familyId = "uidA__uidC"),
                baseEntity().copy(id = "pending", acceptance = "PENDING"),
                baseEntity().copy(id = "declined", acceptance = "DECLINED")
            )
        )
        every { eventDao.getRecurringEventsStartedBefore(any()) } returns flowOf(
            listOf(
                baseEntity().copy(
                    id = "weekly",
                    isRecurring = true,
                    recurrencePattern = "weekly",
                    acceptance = "PENDING"
                )
            )
        )

        val events = repository().getEventsByDateRangeInEveryFamily(
            now.minusDays(1).toKotlinLocalDateTime(),
            now.plusDays(15).toKotlinLocalDateTime()
        ).first()

        assertEquals(
            setOf("ordinary", "otherFamily", "pending", "declined", "weekly"),
            events.map { it.id }.toSet()
        )
        assertTrue(events.count { it.id == "weekly" } >= 2)
    }

    @Test
    fun `every write asks for the calendar share to be published again`() = runTest {
        var refreshes = 0
        val repository = repository(AvailabilityRefresh { refreshes++ })
        val privateEvent = baseDomain().copy(isPrivate = true)

        repository.insertEvent(privateEvent)
        repository.updateEvent(privateEvent.copy(title = "Dentist"))
        repository.deleteEvent(privateEvent)

        assertEquals(3, refreshes)
    }

    @Test
    fun `a refresh that throws never fails the save`() = runTest {
        val repository = repository(AvailabilityRefresh { error("no scope") })

        repository.insertEvent(baseDomain().copy(isPrivate = true))

        coVerify { eventDao.insertEvent(any()) }
    }

    private fun baseEntity() = EventEntity(
        id = "e1",
        title = "Soccer",
        startDateTime = now.toKotlinLocalDateTime(),
        endDateTime = now.plusHours(1).toKotlinLocalDateTime(),
        eventType = "sports",
        parentOwner = "mom",
        createdAt = now.toKotlinLocalDateTime(),
        updatedAt = now.toKotlinLocalDateTime(),
        updatedAtMillis = EventTimestamp.ofWallClock(now.toKotlinLocalDateTime())
    )

    private fun baseDomain() = Event(
        id = "e1",
        title = "Soccer",
        startDateTime = now.toKotlinLocalDateTime(),
        endDateTime = now.plusHours(1).toKotlinLocalDateTime(),
        eventType = "sports",
        parentOwner = "mom",
        createdAt = now.toKotlinLocalDateTime(),
        updatedAt = now.toKotlinLocalDateTime()
    )
}
