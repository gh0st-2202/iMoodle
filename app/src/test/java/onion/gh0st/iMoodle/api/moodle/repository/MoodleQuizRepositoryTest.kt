package onion.gh0st.iMoodle.api.moodle.repository

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import onion.gh0st.iMoodle.api.moodle.auth.SessionApiProvider
import onion.gh0st.iMoodle.api.moodle.config.MoodleConfig
import onion.gh0st.iMoodle.api.moodle.network.MoodleApiClient
import onion.gh0st.iMoodle.api.moodle.network.MoodleApiException
import onion.gh0st.iMoodle.api.moodle.network.MoodleParams
import onion.gh0st.iMoodle.api.moodle.network.TokenRefresher
import onion.gh0st.iMoodle.domain.model.quiz.QuizAnswer
import onion.gh0st.iMoodle.domain.model.quiz.QuizOperationException
import onion.gh0st.iMoodle.domain.model.quiz.QuizPasswordRequiredException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests de [MoodleQuizRepository].
 *
 * Cubren el parseo de las respuestas y la forma exacta de los
 * parámetros de escritura, que es lo que Moodle valida. No tocan red.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MoodleQuizRepositoryTest {

    @Test
    fun `getQuiz finds the quiz by course module and parses its fields`() = runTest {
        val api = RecordingApiClient(responses = { _, _ -> QUIZZES_JSON })
        val repository = MoodleQuizRepository(FakeSessionApiProvider(api))

        val quiz = repository.getQuiz(courseId = 42, cmId = 318).getOrThrow()

        assertEquals(15, quiz.id)
        assertEquals(42, quiz.courseId)
        assertEquals(318, quiz.cmId)
        assertEquals("Examen Parcial", quiz.name)
        assertEquals(1795507200L, quiz.timeOpen)
        assertEquals(1796112000L, quiz.timeClose)
        assertEquals(3600, quiz.timeLimit)
        assertEquals(2, quiz.attemptsAllowed)
        assertEquals("deferredfeedback", quiz.preferredBehaviour)
        assertEquals(60, quiz.autosavePeriod)
        assertEquals(10.0, quiz.gradeMax, 0.001)
        assertTrue(quiz.supportsNativeAttempt)
        assertEquals("mod_quiz_get_quizzes_by_courses", api.lastFunction)
        assertEquals(mapOf("courseids[0]" to "42"), api.lastParams)
    }

    @Test
    fun `getQuiz fails when the course module is not in the response`() = runTest {
        val api = RecordingApiClient(responses = { _, _ -> QUIZZES_JSON })
        val repository = MoodleQuizRepository(FakeSessionApiProvider(api))

        val result = repository.getQuiz(courseId = 42, cmId = 999)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is QuizOperationException)
    }

    @Test
    fun `getAttempts sends the all filter and parses the attempts`() = runTest {
        val api = RecordingApiClient(responses = { _, _ -> ATTEMPTS_JSON })
        val repository = MoodleQuizRepository(FakeSessionApiProvider(api))

        val attempts = repository.getAttempts(quizId = 15).getOrThrow()

        assertEquals(1, attempts.size)
        with(attempts.single()) {
            assertEquals(843, id)
            assertEquals(15, quizId)
            assertEquals(1925, uniqueId)
            assertEquals(2, attemptNumber)
            assertEquals("inprogress", state)
            assertTrue(isInProgress)
            assertEquals(0, currentPage)
            assertEquals("1,2,0", layout)
        }
        assertEquals(
            mapOf("quizid" to "15", "status" to "all", "includepreviews" to "0"),
            api.lastParams,
        )
    }

    @Test
    fun `getBestGrade returns null when Moodle has no grade`() = runTest {
        val api = RecordingApiClient(responses = { _, _ -> NO_GRADE_JSON })
        val repository = MoodleQuizRepository(FakeSessionApiProvider(api))

        val grade = repository.getBestGrade(quizId = 15).getOrThrow()

        assertNull(grade)
    }

    @Test
    fun `getBestGrade returns the grade when Moodle sends it`() = runTest {
        val api = RecordingApiClient(responses = { _, _ -> GRADE_JSON })
        val repository = MoodleQuizRepository(FakeSessionApiProvider(api))

        val grade = repository.getBestGrade(quizId = 15).getOrThrow()

        assertEquals(8.5, grade ?: 0.0, 0.001)
    }

    @Test
    fun `getAccessInformation parses the permissions and the reasons`() = runTest {
        val api = RecordingApiClient(responses = { _, _ -> ACCESS_JSON })
        val repository = MoodleQuizRepository(FakeSessionApiProvider(api))

        val access = repository.getAccessInformation(quizId = 15).getOrThrow()

        assertTrue(access.canAttempt)
        assertTrue(access.canReviewMyAttempts)
        assertFalse(access.canManage)
        assertEquals(listOf("El cuestionario requiere contraseña"), access.accessRules)
        assertTrue(access.requiresPassword)
        assertEquals(listOf("Aún no está abierto"), access.preventNewAttemptReasons)
    }

    @Test
    fun `getAttemptPage parses the page and the question fields`() = runTest {
        val api = RecordingApiClient(responses = { _, _ -> PAGE_JSON })
        val repository = MoodleQuizRepository(FakeSessionApiProvider(api))

        val page = repository.getAttemptPage(attemptId = 843, page = 0, preflightData = emptyMap())
            .getOrThrow()

        assertEquals(0, page.page)
        assertEquals(1, page.nextPage)
        assertFalse(page.isLastPage)
        assertEquals(listOf("Quedan 10 minutos"), page.messages)
        val question = page.questions.single()
        assertEquals(1, question.slot)
        assertEquals("multichoice", question.type)
        assertEquals("1", question.questionNumber)
        assertEquals("todo", question.state)
        assertEquals("Sin responder aún", question.status)
        assertEquals(5.0, question.maxMark ?: 0.0, 0.001)
        assertEquals(1, question.sequenceCheck)
        assertEquals(mapOf("attemptid" to "843", "page" to "0"), api.lastParams)
    }

    @Test
    fun `saveAttempt sends the data array in Moodle format`() = runTest {
        val api = RecordingApiClient()
        val repository = MoodleQuizRepository(FakeSessionApiProvider(api))
        val answers = listOf(
            QuizAnswer("q1925:1_:sequencecheck", "1"),
            QuizAnswer("q1925:1_answer", "2"),
        )

        val result = repository.saveAttempt(attemptId = 843, answers = answers, preflightData = emptyMap())

        assertTrue(result.isSuccess)
        assertEquals("mod_quiz_save_attempt", api.lastFunction)
        assertEquals(
            mapOf(
                "attemptid" to "843",
                "data[0][name]" to "q1925:1_:sequencecheck",
                "data[0][value]" to "1",
                "data[1][name]" to "q1925:1_answer",
                "data[1][value]" to "2",
            ),
            api.lastParams,
        )
    }

    @Test
    fun `processAttempt sends finish and time up flags`() = runTest {
        val api = RecordingApiClient(responses = { _, _ -> PROCESS_JSON })
        val repository = MoodleQuizRepository(FakeSessionApiProvider(api))

        val state = repository.processAttempt(
            attemptId = 843,
            answers = listOf(QuizAnswer("q1925:1_answer", "2")),
            finishAttempt = true,
            timeUp = true,
            preflightData = mapOf("quizpassword" to "secreto"),
        ).getOrThrow()

        assertEquals("finished", state)
        assertEquals("mod_quiz_process_attempt", api.lastFunction)
        assertEquals(
            mapOf(
                "attemptid" to "843",
                "finishattempt" to "1",
                "timeup" to "1",
                "data[0][name]" to "q1925:1_answer",
                "data[0][value]" to "2",
                "preflightdata[0][name]" to "quizpassword",
                "preflightdata[0][value]" to "secreto",
            ),
            api.lastParams,
        )
    }

    @Test
    fun `a password rejection becomes QuizPasswordRequiredException`() = runTest {
        val api = RecordingApiClient(
            writeError = MoodleApiException("quizpasswordrequired", "Necesitas la contraseña"),
        )
        val repository = MoodleQuizRepository(FakeSessionApiProvider(api))

        val result = repository.startAttempt(quizId = 15, preflightData = emptyMap())

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is QuizPasswordRequiredException)
    }

    @Test
    fun `another rejection becomes QuizOperationException with its message`() = runTest {
        val api = RecordingApiClient(
            writeError = MoodleApiException("attemptalreadyclosed", "El intento ya está cerrado"),
        )
        val repository = MoodleQuizRepository(FakeSessionApiProvider(api))

        val result = repository.processAttempt(
            attemptId = 843,
            answers = emptyList(),
            finishAttempt = true,
            timeUp = false,
            preflightData = emptyMap(),
        )

        assertTrue(result.isFailure)
        val error = result.exceptionOrNull()
        assertTrue(error is QuizOperationException)
        assertEquals("attemptalreadyclosed", (error as QuizOperationException).errorCode)
        assertEquals("El intento ya está cerrado", error.message)
    }

    @Test
    fun `network failures are not translated`() = runTest {
        val api = RecordingApiClient(writeError = java.io.IOException("sin red"))
        val repository = MoodleQuizRepository(FakeSessionApiProvider(api))

        val result = repository.saveAttempt(
            attemptId = 843,
            answers = emptyList(),
            preflightData = emptyMap(),
        )

        assertTrue(result.isFailure)
        assertFalse(result.exceptionOrNull() is QuizOperationException)
    }

    /** Proveedor que devuelve siempre el mismo cliente falso. */
    private class FakeSessionApiProvider(
        private val api: MoodleApiClient,
    ) : SessionApiProvider {
        override fun requireApi(): MoodleApiClient = api
    }

    /**
     * Cliente sin red: devuelve las respuestas configuradas y guarda lo
     * que se le pide.
     */
    private class RecordingApiClient(
        private val responses: (String, MoodleParams) -> String = { _, _ -> "{}" },
        private val writeError: Throwable? = null,
    ) : MoodleApiClient(
        client = OkHttpClient(),
        config = MoodleConfig(provinciaSlug = "cordoba"),
        tokenRefresher = TokenRefresher { null },
        initialToken = "token-de-prueba",
    ) {
        var lastFunction: String? = null
            private set

        var lastParams: Map<String, String> = emptyMap()
            private set

        override suspend fun callREST(function: String, params: MoodleParams): String {
            lastFunction = function
            lastParams = params.build()
            return responses(function, params)
        }

        override suspend fun callRESTWithFormBody(function: String, params: Map<String, String>): String {
            lastFunction = function
            lastParams = params
            writeError?.let { error -> throw error }
            return responses(function, MoodleParams())
        }
    }

    private companion object {

        const val QUIZZES_JSON = """
            {
              "quizzes": [
                {
                  "id": 15,
                  "course": 42,
                  "coursemodule": 318,
                  "name": "Examen Parcial",
                  "intro": "<p>Responde</p>",
                  "timeopen": 1795507200,
                  "timeclose": 1796112000,
                  "timelimit": 3600,
                  "preferredbehaviour": "deferredfeedback",
                  "attempts": 2,
                  "decimalpoints": 2,
                  "questiondecimalpoints": -1,
                  "sumgrades": 10.0,
                  "grade": 10.0,
                  "hasfeedback": 1,
                  "autosaveperiod": 60
                }
              ],
              "warnings": []
            }
        """

        const val ATTEMPTS_JSON = """
            {
              "attempts": [
                {
                  "id": 843,
                  "quiz": 15,
                  "userid": 104,
                  "attempt": 2,
                  "uniqueid": 1925,
                  "layout": "1,2,0",
                  "currentpage": 0,
                  "state": "inprogress",
                  "timestart": 1795601000,
                  "timefinish": 0,
                  "sumgrades": null
                }
              ],
              "warnings": []
            }
        """

        const val NO_GRADE_JSON = """
            { "hasgrade": false, "warnings": [] }
        """

        const val GRADE_JSON = """
            { "hasgrade": true, "grade": 8.5, "warnings": [] }
        """

        const val ACCESS_JSON = """
            {
              "canattempt": true,
              "canreviewmyattempts": true,
              "canmanage": false,
              "canpreview": false,
              "canviewreports": false,
              "accessrules": ["El cuestionario requiere contraseña"],
              "preventnewattemptreasons": ["Aún no está abierto"],
              "warnings": []
            }
        """

        const val PAGE_JSON = """
            {
              "attempt": {
                "id": 843,
                "quiz": 15,
                "userid": 104,
                "attempt": 2,
                "uniqueid": 1925,
                "layout": "1,2,0",
                "currentpage": 0,
                "state": "inprogress",
                "timestart": 1795601000,
                "timefinish": 0,
                "sumgrades": null
              },
              "messages": ["Quedan 10 minutos"],
              "nextpage": 1,
              "questions": [
                {
                  "slot": 1,
                  "type": "multichoice",
                  "page": 0,
                  "html": "<div class=\"que\"><input name=\"q1925:1_answer\" /></div>",
                  "sequencecheck": 1,
                  "flagged": false,
                  "number": "1",
                  "state": "todo",
                  "status": "Sin responder aún",
                  "blockedbyprevious": false,
                  "maxmark": 5.0
                }
              ],
              "warnings": []
            }
        """

        const val PROCESS_JSON = """
            { "state": "finished", "warnings": [] }
        """
    }
}
