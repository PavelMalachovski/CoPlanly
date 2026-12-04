package com.coparently.app.presentation.availability

import app.cash.turbine.test
import com.coparently.app.data.availability.AvailabilityFlags
import com.coparently.app.data.availability.AvailabilityRefresh
import com.coparently.app.data.availability.AvailabilitySource
import com.coparently.app.data.availability.CalendarShareStore
import com.coparently.app.data.family.FamilyViewSource
import com.coparently.app.domain.availability.CALENDAR_TITLES_CONSENT_VERSION
import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.domain.availability.CalendarSharePolicy
import com.coparently.app.domain.availability.ShareMode
import com.coparently.app.domain.availability.ShareStatus
import com.coparently.app.domain.family.FamilyKey
import com.coparently.app.domain.repository.PairingRepository
import com.coparently.app.domain.repository.UserRepository
import com.coparently.app.presentation.common.CoParentCalendarSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Clock

/**
 * Settings' Calendars group and the answer sheet's moves (design 2026-12-04, § Asking and
 * answering): each reaches [CalendarShareStore] in the family the row was drawn for, asking again
 * waits out the seven-day hold, "Everything" asks for the titles consent first, and a move that did
 * not land is reported, never thrown.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CalendarSharingViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val consent = MutableStateFlow<Int?>(null)
    private val store = mockk<CalendarShareStore> {
        coEvery { request(any(), any()) } returns Result.success(Unit)
        coEvery { withdrawOrStop(any(), any()) } returns Result.success(Unit)
        coEvery { answer(any(), any(), any()) } returns Result.success(Unit)
        coEvery { changeMode(any(), any(), any()) } returns Result.success(Unit)
        coEvery { close(any(), any()) } returns Result.success(Unit)
    }
    private var refreshes = 0
    private val userRepository = mockk<UserRepository>(relaxed = true) {
        every { observeCalendarTitlesConsent() } returns consent
        coEvery { setCalendarTitlesConsent(CALENDAR_TITLES_CONSENT_VERSION) } answers {
            consent.value = CALENDAR_TITLES_CONSENT_VERSION
            true
        }
    }

    private fun viewModel() = CalendarSharingViewModel(
        store = store,
        availability = mockk<AvailabilitySource>(),
        coParentCalendar = mockk<CoParentCalendarSource>(),
        family = CalendarSharingDependencies(
            familyView = mockk<FamilyViewSource>(relaxed = true),
            pairingRepository = mockk<PairingRepository>(relaxed = true),
            availabilityRefresh = AvailabilityRefresh { refreshes++ }
        ),
        userRepository = userRepository,
        flags = AvailabilityFlags(sharing = true, google = false)
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun askWritesARequest() = runTest(dispatcher) {
        val vm = viewModel()

        vm.ask(SCOPE, current = null)
        advanceUntilIdle()

        coVerify(exactly = 1) { store.request(FAMILY, BOB) }
    }

    @Test
    fun askAgainOnlyAfterTheHold() = runTest(dispatcher) {
        val vm = viewModel()
        val now = Clock.System.now().toEpochMilliseconds()

        vm.failures.test {
            vm.ask(SCOPE, declined(decidedAt = now - DAY))
            advanceUntilIdle()
            assertEquals(CalendarSharingFailure.TOO_SOON, awaitItem())
            coVerify(exactly = 0) { store.request(any(), any()) }

            vm.ask(SCOPE, declined(decidedAt = now - CalendarSharePolicy.HOLD_MILLIS - DAY))
            advanceUntilIdle()
            coVerify(exactly = 1) { store.request(FAMILY, BOB) }
            expectNoEvents()
        }
    }

    @Test
    fun everythingNeedsTheConsentFirst() = runTest(dispatcher) {
        val vm = viewModel()

        vm.answer(SCOPE, ShareMode.TITLES)
        advanceUntilIdle()

        assertEquals(TitlesPending(SCOPE, answering = true), vm.titlesPending.value)
        coVerify(exactly = 0) { store.answer(any(), any(), any()) }

        vm.agreeToTitles()
        advanceUntilIdle()

        assertNull(vm.titlesPending.value)
        coVerifyOrder {
            userRepository.setCalendarTitlesConsent(CALENDAR_TITLES_CONSENT_VERSION)
            store.answer(FAMILY, BOB, ShareMode.TITLES)
        }
    }

    @Test
    fun cancellingTheConsentWritesNothing() = runTest(dispatcher) {
        val vm = viewModel()

        vm.changeMode(SCOPE, ShareMode.TITLES)
        advanceUntilIdle()
        assertEquals(TitlesPending(SCOPE, answering = false), vm.titlesPending.value)

        vm.cancelTitles()
        advanceUntilIdle()

        assertNull(vm.titlesPending.value)
        coVerify(exactly = 0) { userRepository.setCalendarTitlesConsent(any()) }
        coVerify(exactly = 0) { store.changeMode(any(), any(), any()) }
    }

    @Test
    fun aCurrentConsentIsNotAskedAgain() = runTest(dispatcher) {
        consent.value = CALENDAR_TITLES_CONSENT_VERSION
        val vm = viewModel()

        vm.answer(SCOPE, ShareMode.TITLES)
        advanceUntilIdle()

        assertNull(vm.titlesPending.value)
        coVerify(exactly = 1) { store.answer(FAMILY, BOB, ShareMode.TITLES) }
        coVerify(exactly = 0) { userRepository.setCalendarTitlesConsent(any()) }
    }

    @Test
    fun narrowRewritesTheShare() = runTest(dispatcher) {
        val vm = viewModel()

        vm.changeMode(SCOPE, ShareMode.BUSY)
        advanceUntilIdle()

        coVerify(exactly = 1) { store.changeMode(FAMILY, BOB, ShareMode.BUSY) }
        verify(exactly = 0) { userRepository.observeCalendarTitlesConsent() }
        assertNull(vm.titlesPending.value)
    }

    @Test
    fun aGrantPublishesAtOnce() = runTest(dispatcher) {
        val vm = viewModel()

        vm.answer(SCOPE, ShareMode.BUSY)
        advanceUntilIdle()

        coVerify(exactly = 1) { store.answer(FAMILY, BOB, ShareMode.BUSY) }
        assertEquals(1, refreshes)
    }

    @Test
    fun aGrantOfEverythingPublishesOnceTheConsentIsGiven() = runTest(dispatcher) {
        val vm = viewModel()

        vm.answer(SCOPE, ShareMode.TITLES)
        advanceUntilIdle()
        assertEquals(0, refreshes)

        vm.agreeToTitles()
        advanceUntilIdle()

        assertEquals(1, refreshes)
    }

    @Test
    fun aModeChangePublishesAtOnce() = runTest(dispatcher) {
        val vm = viewModel()

        vm.changeMode(SCOPE, ShareMode.BUSY)
        advanceUntilIdle()

        assertEquals(1, refreshes)
    }

    @Test
    fun aDeclineACloseAndAWithdrawPublishNothing() = runTest(dispatcher) {
        val vm = viewModel()

        vm.answer(SCOPE, mode = null)
        vm.close(SCOPE)
        vm.withdrawOrStop(SCOPE)
        advanceUntilIdle()

        coVerify(exactly = 1) { store.answer(FAMILY, BOB, null) }
        assertEquals(0, refreshes)
    }

    @Test
    fun aGrantThatDidNotLandPublishesNothing() = runTest(dispatcher) {
        coEvery { store.answer(any(), any(), any()) } returns Result.failure(IOException("offline"))
        coEvery { store.changeMode(any(), any(), any()) } returns Result.failure(IOException("offline"))
        val vm = viewModel()

        vm.answer(SCOPE, ShareMode.BUSY)
        vm.changeMode(SCOPE, ShareMode.BUSY)
        advanceUntilIdle()

        assertEquals(0, refreshes)
    }

    @Test
    fun closeIsClosed() = runTest(dispatcher) {
        coEvery { store.close(any(), any()) } returnsMany listOf(
            Result.success(Unit),
            Result.failure(IOException("offline"))
        )
        val vm = viewModel()

        vm.failures.test {
            vm.close(SCOPE)
            advanceUntilIdle()
            coVerify(exactly = 1) { store.close(FAMILY, BOB) }
            expectNoEvents()

            vm.close(SCOPE)
            advanceUntilIdle()
            assertEquals(CalendarSharingFailure.CHANGE, awaitItem())
        }
    }

    private fun declined(decidedAt: Long) = CalendarShare(
        familyId = FAMILY,
        ownerUid = BOB,
        viewerUid = ALICE,
        status = ShareStatus.DECLINED,
        mode = null,
        titlesConsentVersion = null,
        requestedAtMillis = decidedAt - DAY,
        decidedAtMillis = decidedAt
    )

    private companion object {
        const val ALICE = "alice"
        const val BOB = "bob"
        const val DAY = 86_400_000L
        val FAMILY = FamilyKey.of(ALICE, BOB)
        val SCOPE = SharingScope(familyId = FAMILY, myUid = ALICE, coParentUid = BOB)
    }
}
