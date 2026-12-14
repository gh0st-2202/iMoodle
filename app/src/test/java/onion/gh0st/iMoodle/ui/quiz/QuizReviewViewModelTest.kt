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
import onion.gh0st.iMoodle.domain.model.quiz.QuizOperationException
import onion.gh0st.iMoodle.domain.repository.web.WebSessionRepository
import onion.gh0st.iMoodle.domain.usecase.quiz.GetQuizAttemptReview
import onion.gh0st.iMoodle.domain.usecase.web.GetWebSession
import onion.gh0st.iMoodle.fakes.FakeQuizRepository
import onion.gh0st.iMoodle.ui.common.FragmentArgs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/**
 * Tests de [QuizReviewViewModel].
 *
 * Cubren la carga de la revisión y la traducción de los fallos de
 * Moodle a mensajes de la interfaz.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class QuizReviewViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeQuizRepository()
    private val webSessionRepository = mockk<WebSessionRepository> {
        every { currentSession() } returns null
    }

    private fun createViewModel(attemptId: Int = 843) = QuizReviewViewModel(
        savedStateHandle = SavedStateHandle(
            mapOf(FragmentArgs.ATTEMPT_ID to attemptId),
        ),
        getQuizAttemptReview = GetQuizAttemptReview(repository),
        getWebSession = GetWebSession(webSessionRepository),
    )

    @Test
    fun `the review is loaded on creation`() {
        val viewModel = createViewModel()

        val state = viewModel.state.value
        assertFalse(state.isLoading)
        assertNotNull(state.review)
        assertEquals("8.50", state.review?.grade)
        assertNull(viewModel.webSession)
    }

    @Test
    fun `a network failure reports the network error`() = runTest {
        repository.reviewError = AuthException.Network(RuntimeException("sin red"))
        val viewModel = createViewModel()

        assertNull(viewModel.state.value.review)
        viewModel.events.test {
            assertEquals(
                QuizReviewUiEvent.ShowError(R.string.error_network),
                awaitItem(),
            )
        }
    }

    @Test
    fun `a moodle failure keeps its message`() = runTest {
        repository.reviewError = QuizOperationException("error", "Revisión no disponible")
        val viewModel = createViewModel()

        viewModel.events.test {
            assertEquals(
                QuizReviewUiEvent.ShowError(
                    R.string.error_quiz_operation,
                    "Revisión no disponible",
                ),
                awaitItem(),
            )
        }
    }

    @Test
    fun `an unexpected failure uses the generic message`() = runTest {
        repository.reviewError = RuntimeException("vaya")
        val viewModel = createViewModel()

        viewModel.events.test {
            assertEquals(
                QuizReviewUiEvent.ShowError(R.string.error_quiz_review),
                awaitItem(),
            )
        }
    }

    @Test
    fun `refresh loads the review again`() {
        repository.reviewError = RuntimeException("vaya")
        val viewModel = createViewModel()
        assertNull(viewModel.state.value.review)

        repository.reviewError = null
        viewModel.refresh()

        assertNotNull(viewModel.state.value.review)
        assertFalse(viewModel.state.value.isLoading)
    }
}
