package com.coparently.app.data.repository

import com.coparently.app.data.remote.firebase.FirestoreTimestamp
import com.coparently.app.data.remote.firebase.FirestoreUserDataSource
import com.coparently.app.data.remote.firebase.ServerValue
import com.coparently.app.data.remote.firebase.SignedInUser
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The titles consent of calendar sharing (Goal 3): written as a merge of
 * `users/{uid}.calendarTitlesConsent = {version, grantedAt}` alone with the server's timestamp, as
 * `firestore.rules`' `calendarTitlesConsentShapeValid` admits it, deleted on withdrawal, and read
 * back as its version.
 */
class UserRepositoryCalendarTitlesConsentTest {

    private val authService: SignedInUser = mockk(relaxed = true)
    private val users: FirestoreUserDataSource = mockk(relaxed = true)
    private lateinit var repository: UserRepositoryImpl

    @Before
    fun setUp() {
        every { authService.getCurrentUid() } returns UID
        every { authService.observeCurrentUid() } returns flowOf(UID)
        coEvery { users.updateUser(any(), any()) } returns Result.success(Unit)
        repository = UserRepositoryImpl(mockk(relaxed = true), authService, users, mockk(relaxed = true), mockk())
    }

    @Test
    fun `a consent is the version with the server's time`() = runTest {
        assertTrue(repository.setCalendarTitlesConsent(1))

        coVerify(exactly = 1) {
            users.updateUser(
                UID,
                mapOf("calendarTitlesConsent" to mapOf("version" to 1, "grantedAt" to ServerValue.ServerTimestamp))
            )
        }
    }

    @Test
    fun `a withdrawal deletes the key`() = runTest {
        assertTrue(repository.setCalendarTitlesConsent(null))

        coVerify(exactly = 1) { users.updateUser(UID, mapOf("calendarTitlesConsent" to ServerValue.Delete)) }
    }

    @Test
    fun `nothing is written while signed out`() = runTest {
        every { authService.getCurrentUid() } returns null

        assertFalse(repository.setCalendarTitlesConsent(1))

        coVerify(exactly = 0) { users.updateUser(any(), any()) }
    }

    @Test
    fun `the stored version is read back live and a failure reads as none`() = runTest {
        val granted = mapOf<String, Any?>(
            "calendarTitlesConsent" to mapOf("version" to 1L, "grantedAt" to FirestoreTimestamp(1, 0))
        )
        every { users.observeUser(UID) } returns flow {
            emit(mapOf("name" to "Bob"))
            emit(granted)
            throw IllegalStateException("denied")
        }

        assertEquals(listOf(null, 1, null), repository.observeCalendarTitlesConsent().toList())
    }

    private companion object {
        const val UID = "bob-uid"
    }
}
