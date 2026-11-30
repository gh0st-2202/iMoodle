package onion.gh0st.iMoodle.domain.usecase.quiz

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.domain.model.quiz.QuizAnswer
import onion.gh0st.iMoodle.fakes.FakeQuizRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests de [ManageQuizAttempt].
 *
 * Verifican la forma exacta de las llamadas que Moodle valida: la
 * contraseña va en `preflightdata`, el avance no entrega y la entrega
 * sí, con `timeup` cuando corresponde.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ManageQuizAttemptTest {

    private val repository = FakeQuizRepository()
    private val useCase = ManageQuizAttempt(repository)

    private val answers = listOf(
        QuizAnswer("q1925:1_:sequencecheck", "1"),
        QuizAnswer("q1925:1_answer", "2"),
    )

    @Test
    fun `start sends the password in preflightdata`() = runTest {
        val result = useCase.start(quizId = 15, password = "secreto")

        assertTrue(result.isSuccess)
        assertEquals(mapOf("quizpassword" to "secreto"), repository.lastStartPreflight)
    }

    @Test
    fun `start sends no preflightdata without a password`() = runTest {
        useCase.start(quizId = 15, password = null)

        assertTrue(repository.lastStartPreflight.isEmpty())
    }

    @Test
    fun `advance processes the page without finishing`() = runTest {
        useCase.advance(attemptId = 843, answers = answers, password = null)

        val call = repository.lastProcess ?: error("No se llamó a processAttempt")
        assertEquals(answers, call.answers)
        assertFalse(call.finishAttempt)
        assertFalse(call.timeUp)
    }

    @Test
    fun `submit finishes the attempt and marks the time up`() = runTest {
        useCase.submit(attemptId = 843, answers = answers, timeUp = true, password = null)

        val call = repository.lastProcess ?: error("No se llamó a processAttempt")
        assertTrue(call.finishAttempt)
        assertTrue(call.timeUp)
    }

    @Test
    fun `save forwards the answers`() = runTest {
        val result = useCase.save(attemptId = 843, answers = answers, password = null)

        assertTrue(result.isSuccess)
        assertEquals(answers, repository.lastSavedAnswers)
    }

    @Test
    fun `loadPage asks for the requested page`() = runTest {
        useCase.loadPage(attemptId = 843, page = 2, password = null)

        assertEquals(2, repository.lastRequestedPage)
    }

    @Test
    fun `errors are returned without throwing`() = runTest {
        repository.pageError = IllegalStateException("intento cerrado")

        val result = useCase.loadPage(attemptId = 843, page = 0, password = null)

        assertTrue(result.isFailure)
        assertEquals("intento cerrado", result.exceptionOrNull()?.message)
    }
}
