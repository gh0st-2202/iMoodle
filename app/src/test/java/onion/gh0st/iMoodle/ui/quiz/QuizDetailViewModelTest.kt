package onion.gh0st.iMoodle.ui.quiz

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.MainDispatcherRule
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.domain.model.auth.AuthException
import onion.gh0st.iMoodle.domain.model.quiz.QuizOperationException
import onion.gh0st.iMoodle.domain.model.quiz.QuizPasswordRequiredException
import onion.gh0st.iMoodle.domain.usecase.quiz.GetQuizDetail
import onion.gh0st.iMoodle.domain.usecase.quiz.ManageQuizAttempt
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
 * Tests de [QuizDetailViewModel].
 *
 * Protegen la carga tolerante a fallos parciales del detalle, el
 * arranque de un intento y la traducción de errores a eventos.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class QuizDetailViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeQuizRepository()

    private fun createViewModel(
        courseId: Int = 42,
        cmId: Int = 318,
    ) = QuizDetailViewModel(
        savedStateHandle = SavedStateHandle(
            mapOf(
                FragmentArgs.COURSE_ID to courseId,
                FragmentArgs.MODULE_ID to cmId,
            ),
        ),
        getQuizDetail = GetQuizDetail(repository),
        manageQuizAttempt = ManageQuizAttempt(repository),
    )

    @Test
    fun `the quiz is loaded on creation`() {
        val viewModel = createViewModel()

        val state = viewModel.state.value
        assertFalse(state.isLoading)
        assertNotNull(state.detail)
        assertEquals(15, state.detail?.quiz?.id)
    }

    @Test
    fun `a secondary failure does not hide the quiz`() {
        repository.attemptsError = RuntimeException("sin intentos")
        repository.bestGradeError = RuntimeException("sin nota")
        repository.accessError = RuntimeException("sin permisos")

        val state = createViewModel().state.value

        assertNotNull(state.detail)
        assertTrue(state.detail?.attempts?.isEmpty() == true)
        assertNull(state.detail?.bestGrade)
        assertTrue(state.detail!!.access.canAttempt)
    }

    @Test
    fun `a failed load reports the error`() = runTest {
        repository.quizError = AuthException.Network(RuntimeException("sin red"))
        val viewModel = createViewModel()

        assertNull(viewModel.state.value.detail)
        viewModel.events.test {
            assertEquals(
                QuizDetailUiEvent.ShowError(R.string.error_network),
                awaitItem(),
            )
        }
    }

    @Test
    fun `starting an attempt opens the attempt screen`() = runTest {
        val viewModel = createViewModel()

        viewModel.startAttempt()

        viewModel.events.test {
            assertEquals(
                QuizDetailUiEvent.OpenAttempt(attemptId = 843, page = 0),
                awaitItem(),
            )
        }
        assertFalse(viewModel.state.value.isStarting)
    }

    @Test
    fun `a password failure asks for the password`() = runTest {
        repository.startError = QuizPasswordRequiredException("falta la contraseña")
        val viewModel = createViewModel()

        viewModel.startAttempt()

        viewModel.events.test {
            assertEquals(QuizDetailUiEvent.RequestPassword, awaitItem())
        }
    }

    @Test
    fun `a moodle failure keeps its message`() = runTest {
        repository.startError = QuizOperationException("error", "Intento agotado")
        val viewModel = createViewModel()

        viewModel.startAttempt()

        viewModel.events.test {
            assertEquals(
                QuizDetailUiEvent.ShowError(
                    R.string.error_quiz_operation,
                    "Intento agotado",
                ),
                awaitItem(),
            )
        }
    }

    @Test
    fun `starting without a loaded detail does nothing`() = runTest {
        repository.quizError = RuntimeException("sin detalle")
        val viewModel = createViewModel()

        viewModel.startAttempt()

        // El único evento es el fallo de carga; no se intenta arrancar.
        viewModel.events.test {
            assertEquals(
                QuizDetailUiEvent.ShowError(R.string.error_quiz_load),
                awaitItem(),
            )
        }
    }
}
