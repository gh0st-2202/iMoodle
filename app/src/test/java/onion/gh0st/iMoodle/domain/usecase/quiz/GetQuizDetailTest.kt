package onion.gh0st.iMoodle.domain.usecase.quiz

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.domain.model.quiz.QuizAccess
import onion.gh0st.iMoodle.domain.model.quiz.QuizQuestion
import onion.gh0st.iMoodle.domain.model.quiz.QuizQuestionTypes
import onion.gh0st.iMoodle.fakes.FakeQuizRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests de [GetQuizDetail].
 *
 * Comprueban que el caso de uso reúne los datos del cuestionario y que
 * un fallo en una consulta secundaria no deja la pantalla sin
 * contenido.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GetQuizDetailTest {

    private val repository = FakeQuizRepository()
    private val useCase = GetQuizDetail(repository)

    @Test
    fun `loads the quiz, attempts, grade and feedback`() = runTest {
        repository.attempts = listOf(
            attempt(id = 1, grade = 4.0, state = "finished"),
            attempt(id = 2, grade = 7.5, state = "finished"),
        )
        repository.bestGrade = 7.5
        repository.feedback = "<p>Buen trabajo</p>"

        val detail = useCase(courseId = 42, cmId = 318).getOrThrow()

        assertEquals("Examen", detail.quiz.name)
        assertEquals(2, detail.attempts.size)
        assertEquals(7.5, detail.bestGrade)
        assertEquals("<p>Buen trabajo</p>", detail.feedback)
    }

    @Test
    fun `keeps the quiz when the attempts query fails`() = runTest {
        repository.attemptsError = IllegalStateException("sin permiso")

        val detail = useCase(courseId = 42, cmId = 318).getOrThrow()

        assertTrue(detail.attempts.isEmpty())
        assertEquals("Examen", detail.quiz.name)
    }

    @Test
    fun `keeps the quiz with default access when the access query fails`() = runTest {
        repository.accessError = IllegalStateException("sin permiso")

        val detail = useCase(courseId = 42, cmId = 318).getOrThrow()

        assertTrue(detail.access.canAttempt)
        assertTrue(detail.access.preventNewAttemptReasons.isEmpty())
    }

    @Test
    fun `a deferred feedback quiz supports the native attempt`() = runTest {
        val detail = useCase(courseId = 42, cmId = 318).getOrThrow()

        assertTrue(detail.canAttemptNatively)
    }

    @Test
    fun `an interactive behaviour disables the native attempt`() = runTest {
        repository.quiz = repository.quiz.copy(preferredBehaviour = "interactive")

        val detail = useCase(courseId = 42, cmId = 318).getOrThrow()

        assertFalse(detail.canAttemptNatively)
    }

    @Test
    fun `a blocked access disables the native attempt`() = runTest {
        repository.access = QuizAccess(
            canAttempt = true,
            canReviewMyAttempts = true,
            canManage = false,
            canPreview = false,
            canViewReports = false,
            accessRules = emptyList(),
            preventNewAttemptReasons = listOf("El cuestionario aún no está abierto"),
        )

        val detail = useCase(courseId = 42, cmId = 318).getOrThrow()

        assertFalse(detail.canAttemptNatively)
    }

    @Test
    fun `the open attempt is the last unfinished one`() = runTest {
        repository.attempts = listOf(
            attempt(id = 1, state = "finished"),
            attempt(id = 2, state = "inprogress"),
        )

        val detail = useCase(courseId = 42, cmId = 318).getOrThrow()

        assertEquals(2, detail.openAttempt?.id)
        assertEquals(1, detail.lastFinishedAttempt?.id)
    }

    @Test
    fun `a page reports the unsupported question types`() {
        val page = onion.gh0st.iMoodle.domain.model.quiz.QuizAttemptPage(
            attempt = attempt(id = 1),
            page = 0,
            nextPage = -1,
            messages = emptyList(),
            questions = listOf(
                question(type = "multichoice"),
                question(type = "dragdrop"),
                question(type = "ddwtos"),
                question(type = "multichoice"),
            ),
        )

        assertEquals(listOf("dragdrop", "ddwtos"), page.unsupportedQuestionTypes)
        assertTrue(QuizQuestionTypes.isNativelySupported("shortanswer"))
        assertFalse(QuizQuestionTypes.isNativelySupported("dragdrop"))
    }

    @Test
    fun `a missing best grade leaves the feedback empty`() = runTest {
        repository.bestGrade = null

        val detail = useCase(courseId = 42, cmId = 318).getOrThrow()

        assertNull(detail.bestGrade)
        assertNull(detail.feedback)
    }

    private companion object {

        /** Construye un intento con los datos indicados. */
        fun attempt(
            id: Int,
            state: String = "inprogress",
            grade: Double? = null,
        ) = onion.gh0st.iMoodle.domain.model.quiz.QuizAttempt(
            id = id,
            quizId = 15,
            uniqueId = 1925,
            attemptNumber = id,
            state = state,
            currentPage = 0,
            layout = "1,0",
            timeStart = 1_700_000_000L,
            timeFinish = null,
            sumGrades = grade,
            grade = grade,
        )

        /** Construye una pregunta del tipo indicado. */
        fun question(type: String) = QuizQuestion(
            slot = 1,
            type = type,
            page = 0,
            questionNumber = "1",
            html = "",
            flagged = false,
            state = "todo",
            status = null,
            blockedByPrevious = false,
            mark = null,
            maxMark = 1.0,
            sequenceCheck = 1,
        )
    }
}
