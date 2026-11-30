package onion.gh0st.iMoodle.fakes

import onion.gh0st.iMoodle.domain.model.quiz.Quiz
import onion.gh0st.iMoodle.domain.model.quiz.QuizAccess
import onion.gh0st.iMoodle.domain.model.quiz.QuizAnswer
import onion.gh0st.iMoodle.domain.model.quiz.QuizAttempt
import onion.gh0st.iMoodle.domain.model.quiz.QuizAttemptPage
import onion.gh0st.iMoodle.domain.model.quiz.QuizReview
import onion.gh0st.iMoodle.domain.repository.quiz.QuizRepository

/**
 * Implementación en memoria de [QuizRepository] para tests.
 *
 * Devuelve los datos configurados y registra las escrituras, sin red ni
 * JSON.
 */
class FakeQuizRepository : QuizRepository {

    /** Cuestionario que devuelve [getQuiz]. */
    var quiz: Quiz = Quiz(
        id = 15,
        courseId = 42,
        cmId = 318,
        name = "Examen",
        intro = "",
        timeOpen = null,
        timeClose = null,
        timeLimit = 0,
        attemptsAllowed = 1,
        preferredBehaviour = "deferredfeedback",
        browserSecurity = null,
        autosavePeriod = 60,
        gradeMax = 10.0,
        sumGrades = 10.0,
        decimalPoints = 2,
        questionDecimalPoints = -1,
        hasFeedback = false,
    )

    /** Si no es `null`, [getQuiz] devuelve este fallo. */
    var quizError: Throwable? = null

    /** Intentos que devuelve [getAttempts]. */
    var attempts: List<QuizAttempt> = emptyList()

    /** Si no es `null`, [getAttempts] devuelve este fallo. */
    var attemptsError: Throwable? = null

    /** Mejor nota que devuelve [getBestGrade]. */
    var bestGrade: Double? = null

    /** Si no es `null`, [getBestGrade] devuelve este fallo. */
    var bestGradeError: Throwable? = null

    /** Retroalimentación que devuelve [getFeedbackForGrade]. */
    var feedback: String? = null

    /** Permisos que devuelve [getAccessInformation]. */
    var access: QuizAccess = QuizAccess(
        canAttempt = true,
        canReviewMyAttempts = true,
        canManage = false,
        canPreview = false,
        canViewReports = false,
        accessRules = emptyList(),
        preventNewAttemptReasons = emptyList(),
    )

    /** Si no es `null`, [getAccessInformation] devuelve este fallo. */
    var accessError: Throwable? = null

    /** Intento que devuelve [startAttempt]. */
    var startedAttempt: QuizAttempt = attempt()

    /** Si no es `null`, [startAttempt] devuelve este fallo. */
    var startError: Throwable? = null

    /** Página que devuelve [getAttemptPage]. */
    var page: QuizAttemptPage = QuizAttemptPage(
        attempt = attempt(),
        page = 0,
        nextPage = -1,
        messages = emptyList(),
        questions = emptyList(),
    )

    /** Si no es `null`, [getAttemptPage] devuelve este fallo. */
    var pageError: Throwable? = null

    /** Si no es `null`, [saveAttempt] devuelve este fallo. */
    var saveError: Throwable? = null

    /** Si no es `null`, [processAttempt] devuelve este fallo. */
    var processError: Throwable? = null

    /** Estado que devuelve [processAttempt]. */
    var processState: String = "inprogress"

    /** Revisión que devuelve [getAttemptReview]. */
    var review: QuizReview = QuizReview(
        grade = "8.50",
        attempt = attempt(state = "finished"),
        additionalData = emptyList(),
        questions = emptyList(),
    )

    /** Si no es `null`, [getAttemptReview] devuelve este fallo. */
    var reviewError: Throwable? = null

    /** Último `preflightData` recibido por [startAttempt]. */
    var lastStartPreflight: Map<String, String> = emptyMap()
        private set

    /** Última página pedida a [getAttemptPage]. */
    var lastRequestedPage: Int? = null
        private set

    /** Últimas respuestas guardadas con [saveAttempt]. */
    var lastSavedAnswers: List<QuizAnswer> = emptyList()
        private set

    /** Último procesamiento recibido por [processAttempt]. */
    var lastProcess: ProcessCall? = null
        private set

    override suspend fun getQuiz(courseId: Int, cmId: Int): Result<Quiz> =
        quizError?.let { error -> Result.failure(error) } ?: Result.success(quiz)

    override suspend fun getAttempts(quizId: Int): Result<List<QuizAttempt>> =
        attemptsError?.let { error -> Result.failure(error) } ?: Result.success(attempts)

    override suspend fun getBestGrade(quizId: Int): Result<Double?> =
        bestGradeError?.let { error -> Result.failure(error) } ?: Result.success(bestGrade)

    override suspend fun getFeedbackForGrade(quizId: Int, grade: Double): Result<String?> =
        Result.success(feedback)

    override suspend fun getAccessInformation(quizId: Int): Result<QuizAccess> =
        accessError?.let { error -> Result.failure(error) } ?: Result.success(access)

    override suspend fun startAttempt(
        quizId: Int,
        preflightData: Map<String, String>,
    ): Result<QuizAttempt> {
        lastStartPreflight = preflightData
        return startError?.let { error -> Result.failure(error) }
            ?: Result.success(startedAttempt)
    }

    override suspend fun getAttemptPage(
        attemptId: Int,
        page: Int,
        preflightData: Map<String, String>,
    ): Result<QuizAttemptPage> {
        lastRequestedPage = page
        return pageError?.let { error -> Result.failure(error) } ?: Result.success(this.page)
    }

    override suspend fun saveAttempt(
        attemptId: Int,
        answers: List<QuizAnswer>,
        preflightData: Map<String, String>,
    ): Result<Unit> {
        lastSavedAnswers = answers
        return saveError?.let { error -> Result.failure(error) } ?: Result.success(Unit)
    }

    override suspend fun processAttempt(
        attemptId: Int,
        answers: List<QuizAnswer>,
        finishAttempt: Boolean,
        timeUp: Boolean,
        preflightData: Map<String, String>,
    ): Result<String> {
        lastProcess = ProcessCall(answers, finishAttempt, timeUp, preflightData)
        return processError?.let { error -> Result.failure(error) }
            ?: Result.success(processState)
    }

    override suspend fun getAttemptReview(attemptId: Int, page: Int): Result<QuizReview> =
        reviewError?.let { error -> Result.failure(error) } ?: Result.success(review)

    /**
     * Datos de una llamada a [processAttempt].
     *
     * @property answers Respuestas enviadas.
     * @property finishAttempt `true` si se entregaba el intento.
     * @property timeUp `true` si se enviaba por tiempo agotado.
     * @property preflightData Datos previos enviados.
     */
    data class ProcessCall(
        val answers: List<QuizAnswer>,
        val finishAttempt: Boolean,
        val timeUp: Boolean,
        val preflightData: Map<String, String>,
    )

    private companion object {

        /** Intento de ejemplo. */
        fun attempt(state: String = "inprogress"): QuizAttempt = QuizAttempt(
            id = 843,
            quizId = 15,
            uniqueId = 1925,
            attemptNumber = 1,
            state = state,
            currentPage = 0,
            layout = "1,2,0",
            timeStart = 1_700_000_000L,
            timeFinish = null,
            sumGrades = null,
            grade = null,
        )
    }
}
