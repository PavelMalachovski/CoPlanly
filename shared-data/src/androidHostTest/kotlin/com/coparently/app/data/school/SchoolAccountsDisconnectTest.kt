package com.coparently.app.data.school

import com.coparently.app.data.platform.MemoryTextStore
import com.coparently.app.data.platform.SealedSecurePreferences
import com.coparently.app.data.school.bakalari.BakalariClient
import com.coparently.app.data.school.bakalari.BakalariTokens
import com.coparently.app.domain.model.Event
import com.coparently.app.domain.repository.UserRepository
import com.coparently.app.domain.school.ExistingImport
import com.coparently.app.domain.school.SchoolConnection
import com.coparently.app.domain.school.SchoolConnectionStatus
import com.coparently.app.domain.school.SchoolImportKind
import com.coparently.app.domain.school.SchoolImportPlan
import com.coparently.app.domain.school.SchoolImportRecord
import com.coparently.app.domain.school.SchoolStudent
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Clock

/**
 * Disconnecting a school takes its events for today and later out of the calendar (owner, 9 December
 * 2026), through the connection's own ledger and the ordinary quiet delete.
 */
class SchoolAccountsDisconnectTest {

    private val store = SchoolConnectionStore(SealedSecurePreferences(MemoryTextStore()))
    private val users = mockk<UserRepository> { coEvery { getCurrentUserId() } returns "alice" }
    private val writer = mockk<SchoolEventWriter>()
    private val accounts = SchoolAccounts(mockk<BakalariClient>(), mockk(), store, users, mockk(relaxed = true), writer)
    private val today = Clock.System.todayIn(TimeZone.currentSystemDefault())

    private fun event(id: String, day: LocalDate) = LocalDateTime(day.year, day.month, day.day, 8, 0).let {
        Event(
            id = id,
            title = "Lessons",
            startDateTime = it,
            eventType = "school",
            parentOwner = "mom",
            createdAt = it,
            updatedAt = it
        )
    }

    private fun connection(ledger: Map<String, SchoolImportRecord>) = StoredSchoolConnection(
        connection = SchoolConnection(
            id = "c1",
            baseUrl = "https://skola.example",
            username = "novak",
            schoolName = "School",
            studentName = "Anna",
            childId = "child-1",
            familyId = "alice__bob",
            status = SchoolConnectionStatus.OK,
            lastSuccessAtMillis = 42L
        ),
        ownerUid = "alice",
        student = SchoolStudent("u1", "Anna N", "X"),
        tokens = BakalariTokens("a", "r", 5L),
        ledger = ledger
    )

    @Test
    fun `the school's events from today on are deleted and the past ones stay`() = runTest {
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val nextWeek = today.plus(7, DateTimeUnit.DAY)
        store.put(
            connection(
                mapOf(
                    "past" to SchoolImportRecord(SchoolImportKind.EVENT, yesterday, "fp"),
                    "today" to SchoolImportRecord(SchoolImportKind.HOURS, today, "fp"),
                    "ahead" to SchoolImportRecord(SchoolImportKind.EVENT, nextWeek, "fp"),
                    "gone" to SchoolImportRecord(SchoolImportKind.EVENT, nextWeek, "fp")
                )
            )
        )
        coEvery { writer.existing(setOf("today", "ahead", "gone")) } returns mapOf(
            "today" to ExistingImport.Live(event("today", today)),
            "ahead" to ExistingImport.Live(event("ahead", nextWeek)),
            "gone" to ExistingImport.Deleted
        )
        val plan = slot<SchoolImportPlan>()
        coEvery { writer.apply(capture(plan)) } answers { SchoolImportCounts(0, 0, plan.captured.deletes.size) }

        assertEquals(2, accounts.disconnect("c1"))

        assertEquals(setOf("today", "ahead"), plan.captured.deletes.map { it.id }.toSet())
        assertEquals(emptyList(), plan.captured.creates)
        assertNull(store.get("alice", "c1"))
    }

    @Test
    fun `a connection with nothing ahead deletes nothing`() = runTest {
        store.put(
            connection(
                mapOf("past" to SchoolImportRecord(SchoolImportKind.EVENT, today.minus(3, DateTimeUnit.DAY), "fp"))
            )
        )
        coEvery { writer.existing(emptySet()) } returns emptyMap()

        assertEquals(0, accounts.disconnect("c1"))
        assertNull(store.get("alice", "c1"))
    }
}
