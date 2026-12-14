package onion.gh0st.iMoodle.ui.quiz

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.MainDispatcherRule
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.domain.model.auth.AuthException
import onion.gh0st.iMoodle.domain.model.quiz.QuizAnswer
import onion.gh0st.iMoodle.domain.model.quiz.QuizPasswordRequiredException
import onion.gh0st.iMoodle.domain.repository.web.WebSessionRepository
import onion.gh0st.iMoodle.domain.usecase.quiz.ManageQuizAttempt
import onion.gh0st.iMoodle.domain.usecase.web.GetWebSession
import onion.gh0st.iMoodle.fakes.FakeQuizRepository
import onion.gh0st.iMoodle.ui.common.FragmentArgs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Tests de [QuizAttemptViewModel].
 *
 * Protegen el ciclo del intento: carga inicial, guardado, avance,
 * entrega, contraseña y cuenta atrás.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class QuizAttemptViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeQuizRepository()
    private val webSessionRepository = mockk<WebSessionRepository> {
        every { currentSession() } returns null
    }

    private fun createViewModel(
        attemptId: Int = 843,
        timeLimit: Int = 0,
        initialPage: Int = 0,
    ) = QuizAttemptViewModel(
        savedStateHandle = SavedStateHandle(
            mapOf(
                FragmentArgs.ATTEMPT_ID to attemptId,
                FragmentArgs.QUIZ_TIME_LIMIT to timeLimit,
                FragmentArgs.QUIZ_INITIAL_PAGE to initialPage,
            ),
        ),
        manageQuizAttempt = ManageQuizAttempt(repository),
        getWebSession = GetWebSession(webSessionRepository),
    )

    @Test
    fun `the requested page is loaded on creation`() {
        val viewModel = createViewModel(initialPage = 1)

        val state = viewModel.state.value
        assertEquals(1, repository.lastRequestedPage)
        assertFalse(state.isLoading)
        assertNotNull(state.page)
        assertEquals(0, state.pageIndex)
        assertEquals(1, state.totalPages)
    }

    @Test
    fun `saving answers sends them to moodle`() = runTest {
        val viewModel = createViewModel()
        val answers = listOf(QuizAnswer("q1:1_answer", "2"))

        viewModel.save(answers, notify = true)

        assertEquals(answers, repository.lastSavedAnswers)
        assertFalse(viewModel.state.value.isBusy)
        viewModel.events.test {
            assertEquals(
                QuizAttemptUiEvent.ShowMessage(R.string.quiz_autosaved),
                awaitItem(),
            )
        }
    }

    @Test
    fun `an empty save is ignored`() {
        val viewModel = createViewModel()
        val answers = listOf(QuizAnswer("q1:1_answer", "2"))
        viewModel.save(answers)

        viewModel.save(emptyList())

        assertEquals(answers, repository.lastSavedAnswers)
    }

    @Test
    fun `advancing the last page submits the attempt`() = runTest {
        val viewModel = createViewModel()
        val answers = listOf(QuizAnswer("q1:1_answer", "2"))

        viewModel.advance(answers)

        assertEquals(answers, repository.lastProcess?.answers)
        assertTrue(repository.lastProcess?.finishAttempt == true)
        assertTrue(viewModel.state.value.finished)
        viewModel.events.test {
            assertEquals(QuizAttemptUiEvent.Submitted, awaitItem())
        }
    }

    @Test
    fun `advancing a middle page loads the next one`() {
        repository.page = repository.page.copy(nextPage = 1)
        val viewModel = createViewModel()

        viewModel.advance(listOf(QuizAnswer("q1:1_answer", "2")))

        assertEquals(1, repository.lastRequestedPage)
        assertFalse(repository.lastProcess?.finishAttempt ?: true)
    }

    @Test
    fun `going back saves and loads the requested page`() {
        val viewModel = createViewModel()
        val answers = listOf(QuizAnswer("q1:1_answer", "2"))

        viewModel.goToPage(2, answers)

        assertEquals(answers, repository.lastSavedAnswers)
        assertEquals(2, repository.lastRequestedPage)
    }

    @Test
    fun `a failed submit reports a network error`() = runTest {
        repository.processError = AuthException.Network(RuntimeException("sin red"))
        val viewModel = createViewModel()

        viewModel.submit(emptyList(), timeUp = false)

        viewModel.events.test {
            assertEquals(
                QuizAttemptUiEvent.ShowError(R.string.error_network),
                awaitItem(),
            )
        }
        assertFalse(viewModel.state.value.finished)
    }

    @Test
    fun `a password failure on load is retried with the password`() = runTest {
        repository.pageError = QuizPasswordRequiredException("falta la contraseña")
        val viewModel = createViewModel()

        assertNull(viewModel.state.value.page)
        viewModel.events.test {
            assertEquals(QuizAttemptUiEvent.RequestPassword, awaitItem())
        }

        repository.pageError = null
        viewModel.retryWithPassword("clave")

        assertNotNull(viewModel.state.value.page)
        assertEquals(0, repository.lastRequestedPage)
    }

    @Test
    fun `time up is notified once`() = runTest {
        val attempt = repository.page.attempt
        repository.page = repository.page.copy(
            attempt = attempt.copy(
                timeStart = System.currentTimeMillis() / 1000 - 61,
            ),
        )

        val viewModel = createViewModel(timeLimit = 60)

        assertEquals(0L, viewModel.state.value.remainingSeconds)
        viewModel.events.test {
            assertEquals(QuizAttemptUiEvent.TimeUp, awaitItem())
            expectNoEvents()
        }
    }
}
