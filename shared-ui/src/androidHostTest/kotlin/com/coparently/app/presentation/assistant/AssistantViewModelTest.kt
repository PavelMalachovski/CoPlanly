package com.coparently.app.presentation.assistant

import com.coparently.app.data.ai.AiConsentManager
import com.coparently.app.data.family.familyRow
import com.coparently.app.data.family.testFamilyViewSource
import com.coparently.app.domain.ai.AI_CONSENT_VERSION
import com.coparently.app.domain.ai.AiAssistAvailability
import com.coparently.app.domain.ai.AiAssistResult
import com.coparently.app.domain.ai.AiConsent
import com.coparently.app.domain.ai.AssistantAction
import com.coparently.app.domain.ai.AssistantAnswer
import com.coparently.app.domain.ai.AssistantRepository
import com.coparently.app.domain.ai.AssistantTurn
import com.coparently.app.presentation.ai.AiAssistState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The assistant's conversation: nothing is sent before a consent, the question is about the family
 * on screen, the conversation goes along with it, prepared actions arrive with their answer, and a
 * parent with no co-parent is told so without a call.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AssistantViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private var consent: AiConsent? = AiConsent(AI_CONSENT_VERSION, 1L)
    private val consentManager = mockk<AiConsentManager>(relaxed = true) {
        coEvery { current() } answers { consent }
        coEvery { grant() } answers {
            consent = AiConsent(AI_CONSENT_VERSION, null)
            true
        }
        every { forget() } answers { consent = null }
    }
    private val sentTurns = slot<List<AssistantTurn>>()
    private val sentFamily = slot<String>()
    private val swap = AssistantAction.DaySwap(listOf(LocalDate(2026, 12, 27)))
    private val repository = mockk<AssistantRepository> {
        coEvery { ask(capture(sentFamily), any(), any(), capture(sentTurns)) } returns
            AssistantAnswer.Reply("Lenička was with Bob.", listOf(swap))
    }
    private val row = MutableStateFlow(familyRow(ALICE, onScreen = BOB, partners = listOf(BOB)))

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(enabled: Boolean = true) = AssistantViewModel(
        AiAssistAvailability(enabled),
        consentManager,
        repository,
        testFamilyViewSource(ALICE, row)
    )

    @Test
    fun `a question goes with the family on screen and the answer arrives with its actions`() = runTest(dispatcher) {
        val vm = viewModel()

        assertTrue(vm.ask("  Who had Lenička last Christmas?  ", "cs"))
        advanceUntilIdle()

        assertEquals("alice__bob", sentFamily.captured)
        assertEquals(listOf(AssistantTurn(true, "Who had Lenička last Christmas?")), sentTurns.captured)
        assertEquals(
            listOf(
                AssistantMessage(true, "Who had Lenička last Christmas?"),
                AssistantMessage(false, "Lenička was with Bob.", listOf(swap))
            ),
            vm.messages.value
        )
        assertEquals(AiAssistState.Idle, vm.state.value)
    }

    @Test
    fun `a follow-up carries the conversation so far`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.ask("First", "en")
        advanceUntilIdle()
        vm.ask("Second", "en")
        advanceUntilIdle()

        assertEquals(
            listOf(
                AssistantTurn(true, "First"),
                AssistantTurn(false, "Lenička was with Bob."),
                AssistantTurn(true, "Second")
            ),
            sentTurns.captured
        )
    }

    @Test
    fun `without a consent the dialog opens and nothing is sent`() = runTest(dispatcher) {
        consent = null
        val vm = viewModel()

        vm.ask("Hello", "en")
        advanceUntilIdle()

        assertEquals(AiAssistState.AskingConsent, vm.state.value)
        coVerify(exactly = 0) { repository.ask(any(), any(), any(), any()) }

        vm.agree()
        advanceUntilIdle()
        coVerify(exactly = 1) { repository.ask(any(), any(), any(), any()) }
    }

    @Test
    fun `a parent with no family on screen is told so and nothing is sent`() = runTest(dispatcher) {
        row.value = familyRow(ALICE, onScreen = null, partners = emptyList())
        val vm = viewModel()

        vm.ask("Hello", "en")
        advanceUntilIdle()

        assertTrue(vm.state.value is AiAssistState.Failed)
        coVerify(exactly = 0) { repository.ask(any(), any(), any(), any()) }
    }

    @Test
    fun `a refusal is worded and the question stays`() = runTest(dispatcher) {
        coEvery { repository.ask(any(), any(), any(), any()) } returns
            AssistantAnswer.Refused(AiAssistResult.RateLimited)
        val vm = viewModel()

        vm.ask("Hello", "en")
        advanceUntilIdle()

        assertTrue(vm.state.value is AiAssistState.Failed)
        assertEquals(listOf(AssistantMessage(true, "Hello")), vm.messages.value)
    }

    @Test
    fun `nothing is asked when the build offers no AI, or for a blank question`() = runTest(dispatcher) {
        assertFalse(viewModel(enabled = false).ask("Hello", "en"))
        assertFalse(viewModel().ask("   ", "en"))
        advanceUntilIdle()
        coVerify(exactly = 0) { repository.ask(any(), any(), any(), any()) }
    }

    @Test
    fun `a new conversation forgets everything said`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.ask("Hello", "en")
        advanceUntilIdle()

        vm.clear()

        assertEquals(emptyList(), vm.messages.value)
    }

    private companion object {
        const val ALICE = "alice"
        const val BOB = "bob"
    }
}
