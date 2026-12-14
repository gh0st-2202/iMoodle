package onion.gh0st.iMoodle.api.moodle.repository

import onion.gh0st.iMoodle.api.moodle.auth.SessionApiProvider
import onion.gh0st.iMoodle.api.moodle.network.MoodleApiException
import onion.gh0st.iMoodle.api.moodle.network.MoodleParams
import onion.gh0st.iMoodle.core.runCatchingCancellable
import onion.gh0st.iMoodle.domain.model.quiz.Quiz
import onion.gh0st.iMoodle.domain.model.quiz.QuizAccess
import onion.gh0st.iMoodle.domain.model.quiz.QuizAnswer
import onion.gh0st.iMoodle.domain.model.quiz.QuizAttempt
import onion.gh0st.iMoodle.domain.model.quiz.QuizAttemptPage
import onion.gh0st.iMoodle.domain.model.quiz.QuizOperationException
import onion.gh0st.iMoodle.domain.model.quiz.QuizPasswordRequiredException
import onion.gh0st.iMoodle.domain.model.quiz.QuizQuestion
import onion.gh0st.iMoodle.domain.model.quiz.QuizReview
import onion.gh0st.iMoodle.domain.model.quiz.QuizReviewBlock
import onion.gh0st.iMoodle.domain.repository.quiz.QuizRepository
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementación real de [QuizRepository] sobre la API REST de Moodle.
 *
 * ## Qué funciones usa
 *
 * - `mod_quiz_get_quizzes_by_courses`: datos del cuestionario.
 * - `mod_quiz_get_user_attempts`: historial de intentos.
 * - `mod_quiz_get_user_best_grade` y
 *   `mod_quiz_get_quiz_feedback_for_grade`: nota y retroalimentación.
 * - `mod_quiz_get_quiz_access_information`: permisos y reglas.
 * - `mod_quiz_start_attempt`, `mod_quiz_get_attempt_data`,
 *   `mod_quiz_save_attempt` y `mod_quiz_process_attempt`: ciclo del
 *   intento.
 * - `mod_quiz_get_attempt_review`: revisión final.
 *
 * ## Formato de las peticiones
 *
 * Las escrituras van por `POST` (`callRESTWithFormBody`) porque Moodle
 * espera arrays anidados (`data[n][name]`, `preflightdata[n][value]`) y
 * el formulario de una página puede ser largo. Las lecturas usan el
 * `GET` habitual.
 *
 * ## Traducción de errores
 *
 * La UI no puede depender de `MoodleApiException`. Cuando Moodle rechaza
 * una escritura, se lanza [QuizOperationException] con su mensaje. Si el
 * rechazo es por contraseña, se lanza [QuizPasswordRequiredException]
 * para que la pantalla de intento la pida y reintente.
 *
 * ## Qué NO hace
 *
 * - **No cachea**: los intentos cambian con cada respuesta y una nota
 *   corregida debe verse al instante.
 * - **No renderiza preguntas**: entrega el HTML de Moodle tal cual; la
 *   capa `ui/` decide cómo mostrarlo.
 *
 * @param sessionApi Fuente del cliente REST autenticado.
 */
@Singleton
class MoodleQuizRepository @Inject constructor(
    private val sessionApi: SessionApiProvider,
) : QuizRepository {

    override suspend fun getQuiz(courseId: Int, cmId: Int): Result<Quiz> =
        runCatchingCancellable {
            val params = MoodleParams().apply { putArray("courseids", listOf(courseId)) }
            val response = JSONObject(callRest("mod_quiz_get_quizzes_by_courses", params))
            val quizJson = response.optJSONArray("quizzes")
                .objects()
                // La agenda entrega el `instance` del módulo, no el ID
                // del curso-módulo. Según la versión de Moodle, ese
                // valor coincide con `coursemodule` o con `id`; se
                // aceptan ambos para que un evento de la agenda abra
                // siempre el cuestionario correcto.
                .firstOrNull { quiz ->
                    quiz.optInt("coursemodule") == cmId || quiz.optInt("id") == cmId
                }
                ?: throw QuizOperationException(
                    errorCode = ERROR_QUIZ_NOT_FOUND,
                    message = "El cuestionario no está disponible en este curso.",
                )
            parseQuiz(quizJson, courseId, cmId)
        }

    override suspend fun getAttempts(quizId: Int): Result<List<QuizAttempt>> =
        runCatchingCancellable {
            val params = MoodleParams().apply {
                put("quizid", quizId)
                put("status", "all")
                put("includepreviews", 0)
            }
            val response = JSONObject(callRest("mod_quiz_get_user_attempts", params))
            response.optJSONArray("attempts").objects().map { parseAttempt(it, quizId) }
        }

    override suspend fun getBestGrade(quizId: Int): Result<Double?> =
        runCatchingCancellable {
            val params = MoodleParams().apply { put("quizid", quizId) }
            val response = JSONObject(callRest("mod_quiz_get_user_best_grade", params))
            if (!response.optBoolean("hasgrade", false)) return@runCatchingCancellable null
            response.optDoubleOrNull("grade")
        }

    override suspend fun getFeedbackForGrade(quizId: Int, grade: Double): Result<String?> =
        runCatchingCancellable {
            val params = MoodleParams().apply {
                put("quizid", quizId)
                put("grade", grade)
            }
            val response = JSONObject(callRest("mod_quiz_get_quiz_feedback_for_grade", params))
            response.optString("feedbacktext").takeIf { it.isNotBlank() }
        }

    override suspend fun getAccessInformation(quizId: Int): Result<QuizAccess> =
        runCatchingCancellable {
            val params = MoodleParams().apply { put("quizid", quizId) }
            val response = JSONObject(callRest("mod_quiz_get_quiz_access_information", params))
            QuizAccess(
                canAttempt = response.optBoolean("canattempt", false),
                canReviewMyAttempts = response.optBoolean("canreviewmyattempts", false),
                canManage = response.optBoolean("canmanage", false),
                canPreview = response.optBoolean("canpreview", false),
                canViewReports = response.optBoolean("canviewreports", false),
                accessRules = response.optJSONArray("accessrules").strings(),
                preventNewAttemptReasons = response.optJSONArray("preventnewattemptreasons").strings(),
            )
        }

    override suspend fun startAttempt(
        quizId: Int,
        preflightData: Map<String, String>,
    ): Result<QuizAttempt> = runCatchingCancellable {
        val params = MoodleParams().apply {
            put("quizid", quizId)
            putPreflight(preflightData)
        }
        val response = callWrite("mod_quiz_start_attempt", params)
        val attemptJson = response.optJSONObject("attempt")
            ?: throw QuizOperationException(null, "Moodle no ha creado el intento.")
        parseAttempt(attemptJson, quizId)
    }

    override suspend fun getAttemptPage(
        attemptId: Int,
        page: Int,
        preflightData: Map<String, String>,
    ): Result<QuizAttemptPage> = runCatchingCancellable {
        val params = MoodleParams().apply {
            put("attemptid", attemptId)
            put("page", page)
            putPreflight(preflightData)
        }
        val response = JSONObject(callRest("mod_quiz_get_attempt_data", params))
        val attemptJson = response.optJSONObject("attempt")
            ?: throw QuizOperationException(null, "Moodle no ha devuelto el intento.")
        val attempt = parseAttempt(attemptJson, attemptJson.optInt("quiz"))
        QuizAttemptPage(
            attempt = attempt,
            page = page,
            nextPage = response.optInt("nextpage", -1),
            messages = response.optJSONArray("messages").strings(),
            questions = response.optJSONArray("questions").objects().map(::parseQuestion),
        )
    }

    override suspend fun saveAttempt(
        attemptId: Int,
        answers: List<QuizAnswer>,
        preflightData: Map<String, String>,
    ): Result<Unit> = runCatchingCancellable {
        val params = MoodleParams().apply {
            put("attemptid", attemptId)
            putAnswers(answers)
            putPreflight(preflightData)
        }
        callWrite("mod_quiz_save_attempt", params)
        Unit
    }

    override suspend fun processAttempt(
        attemptId: Int,
        answers: List<QuizAnswer>,
        finishAttempt: Boolean,
        timeUp: Boolean,
        preflightData: Map<String, String>,
    ): Result<String> = runCatchingCancellable {
        val params = MoodleParams().apply {
            put("attemptid", attemptId)
            put("finishattempt", finishAttempt)
            put("timeup", timeUp)
            putAnswers(answers)
            putPreflight(preflightData)
        }
        val response = callWrite("mod_quiz_process_attempt", params)
        response.optString("state").takeIf { it.isNotBlank() }
            ?: if (finishAttempt) STATE_FINISHED else STATE_IN_PROGRESS
    }

    override suspend fun getAttemptReview(attemptId: Int, page: Int): Result<QuizReview> =
        runCatchingCancellable {
            val params = MoodleParams().apply {
                put("attemptid", attemptId)
                put("page", page)
            }
            val response = JSONObject(callRest("mod_quiz_get_attempt_review", params))
            val attemptJson = response.optJSONObject("attempt")
                ?: throw QuizOperationException(null, "Moodle no ha devuelto el intento.")
            QuizReview(
                grade = response.optString("grade"),
                attempt = parseAttempt(attemptJson, attemptJson.optInt("quiz")),
                additionalData = response.optJSONArray("additionaldata").objects().map { block ->
                    QuizReviewBlock(
                        id = block.optString("id"),
                        title = block.optString("title"),
                        content = block.optString("content"),
                    )
                },
                questions = response.optJSONArray("questions").objects().map(::parseQuestion),
            )
        }

    /**
     * Añade los datos previos que Moodle exige (`preflightdata`).
     *
     * @receiver Parámetros en construcción.
     * @param preflightData Pares nombre/valor. Si está vacío no se añade
     *   nada.
     */
    private fun MoodleParams.putPreflight(preflightData: Map<String, String>) {
        preflightData.entries.forEachIndexed { index, (name, value) ->
            put("preflightdata[$index][name]", name)
            put("preflightdata[$index][value]", value)
        }
    }

    /**
     * Añade las respuestas del formulario en el formato que espera
     * Moodle.
     *
     * @receiver Parámetros en construcción.
     * @param answers Campos recogidos del HTML de la página.
     */
    private fun MoodleParams.putAnswers(answers: List<QuizAnswer>) {
        answers.forEachIndexed { index, answer ->
            put("data[$index][name]", answer.name)
            put("data[$index][value]", answer.value)
        }
    }

    /**
     * Ejecuta una lectura contra el cliente autenticado.
     *
     * @param function Nombre de la función de Moodle.
     * @param params Parámetros ya montados.
     * @return Cuerpo JSON de la respuesta.
     */
    private suspend fun callRest(function: String, params: MoodleParams): String =
        sessionApi.requireApi().callREST(function, params)

    /**
     * Ejecuta una escritura por `POST` traduciendo los rechazos de
     * Moodle a excepciones de dominio.
     *
     * @param function Función de escritura.
     * @param params Parámetros ya montados.
     * @return El JSON de respuesta.
     * @throws QuizPasswordRequiredException si Moodle pide contraseña.
     * @throws QuizOperationException si Moodle rechaza la operación por
     *   cualquier otro motivo.
     */
    private suspend fun callWrite(function: String, params: MoodleParams): JSONObject {
        val body = try {
            sessionApi.requireApi().callRESTWithFormBody(function, params.build())
        } catch (exception: MoodleApiException) {
            throw exception.toQuizException()
        }
        return JSONObject(body)
    }

    /**
     * Traduce un error de Moodle al error de dominio correspondiente.
     *
     * @receiver Error original de la capa de red.
     * @return La excepción que debe ver la capa de dominio.
     */
    private fun MoodleApiException.toQuizException(): Exception {
        val normalizedCode = errorCode.orEmpty().lowercase()
        val normalizedMessage = message.orEmpty().lowercase()
        val mentionsPassword = PASSWORD_MARKERS.any { marker ->
            marker in normalizedCode || marker in normalizedMessage
        }
        return if (mentionsPassword) {
            QuizPasswordRequiredException(message ?: "Este cuestionario requiere contraseña.")
        } else {
            QuizOperationException(errorCode, message ?: errorCode ?: "Moodle ha rechazado la operación.")
        }
    }

    /**
     * Convierte el JSON de un cuestionario en [Quiz].
     *
     * @param json Objeto devuelto por Moodle.
     * @param courseId Curso al que pertenece.
     * @param cmId Módulo del curso al que pertenece.
     * @return El cuestionario de dominio.
     */
    private fun parseQuiz(json: JSONObject, courseId: Int, cmId: Int): Quiz = Quiz(
        id = json.optInt("id"),
        courseId = courseId,
        cmId = cmId,
        name = json.optString("name"),
        intro = json.optString("intro"),
        timeOpen = json.optLong("timeopen", 0L).takeIf { it > 0L },
        timeClose = json.optLong("timeclose", 0L).takeIf { it > 0L },
        timeLimit = json.optInt("timelimit", 0),
        attemptsAllowed = json.optInt("attempts", 0),
        preferredBehaviour = json.optString("preferredbehaviour").takeIf { it.isNotBlank() },
        browserSecurity = json.optString("browsersecurity").takeIf { it.isNotBlank() },
        autosavePeriod = json.optInt("autosaveperiod", 0),
        gradeMax = json.optDouble("grade", 0.0),
        sumGrades = json.optDouble("sumgrades", 0.0),
        decimalPoints = json.optInt("decimalpoints", 2),
        questionDecimalPoints = json.optInt("questiondecimalpoints", -1),
        hasFeedback = json.optInt("hasfeedback", 0) == 1,
    )

    /**
     * Convierte el JSON de un intento en [QuizAttempt].
     *
     * @param json Objeto del intento.
     * @param fallbackQuizId Cuestionario al que pertenece, si el JSON no
     *   lo incluye.
     * @return El intento de dominio.
     */
    private fun parseAttempt(json: JSONObject, fallbackQuizId: Int): QuizAttempt = QuizAttempt(
        id = json.optInt("id"),
        quizId = json.optInt("quiz", fallbackQuizId),
        uniqueId = json.optInt("uniqueid", 0),
        attemptNumber = json.optInt("attempt", 1),
        state = json.optString("state"),
        currentPage = json.optInt("currentpage", 0),
        layout = json.optString("layout"),
        timeStart = json.optLong("timestart", 0L).takeIf { it > 0L },
        timeFinish = json.optLong("timefinish", 0L).takeIf { it > 0L },
        sumGrades = json.optDoubleOrNull("sumgrades"),
        grade = json.optDoubleOrNull("grade"),
    )

    /**
     * Convierte el JSON de una pregunta en [QuizQuestion].
     *
     * @param json Objeto de la pregunta.
     * @return La pregunta de dominio.
     */
    private fun parseQuestion(json: JSONObject): QuizQuestion = QuizQuestion(
        slot = json.optInt("slot"),
        type = json.optString("type"),
        page = json.optInt("page"),
        questionNumber = json.optString("number")
            .ifBlank { json.optString("questionnumber") }
            .takeIf { it.isNotBlank() },
        html = json.optString("html"),
        flagged = json.optBoolean("flagged", false),
        state = json.optString("state").takeIf { it.isNotBlank() },
        status = json.optString("status").takeIf { it.isNotBlank() },
        blockedByPrevious = json.optBoolean("blockedbyprevious", false),
        mark = json.optString("mark").takeIf { it.isNotBlank() },
        maxMark = if (json.has("maxmark") && !json.isNull("maxmark")) {
            json.optDouble("maxmark")
        } else {
            null
        },
        sequenceCheck = if (json.has("sequencecheck") && !json.isNull("sequencecheck")) {
            json.optInt("sequencecheck")
        } else {
            null
        },
    )

    private companion object {
        /** Estado que devuelve Moodle al entregar un intento. */
        const val STATE_FINISHED = "finished"

        /** Estado que devuelve Moodle mientras el intento sigue abierto. */
        const val STATE_IN_PROGRESS = "inprogress"

        /** Código propio para un cuestionario que no está en el curso. */
        const val ERROR_QUIZ_NOT_FOUND = "quiznotfound"

        /**
         * Fragmentos que indican que falta la contraseña del cuestionario.
         *
         * Moodle usa `quizpasswordrequired`, `passwordrequired` o un
         * mensaje traducido. Se comprueban ambos para cubrir instalaciones
         * en español e inglés.
         */
        val PASSWORD_MARKERS = listOf("password", "contraseña", "contrasena")
    }
}

/**
 * Devuelve el valor `Double` de una clave, o `null` si no existe, está
 * vacío o no es un número.
 *
 * @receiver Objeto JSON.
 * @param key Nombre del campo.
 * @return El número, o `null`.
 */
private fun JSONObject.optDoubleOrNull(key: String): Double? {
    if (!has(key) || isNull(key)) return null
    val value = optDouble(key, Double.NaN)
    return value.takeIf { !it.isNaN() }
}

/**
 * Convierte un array JSON de textos en una lista de cadenas.
 *
 * Admite tanto cadenas sueltas como objetos con un campo `name` (algunas
 * versiones de Moodle devuelven las reglas de acceso con esa forma).
 *
 * @receiver Array JSON, o `null`.
 * @return Lista de textos. Vacía si el array es `null`.
 */
private fun JSONArray?.strings(): List<String> {
    val array = this ?: return emptyList()
    return (0 until array.length()).mapNotNull { index ->
        val element = array.opt(index)
        when (element) {
            is JSONObject -> element.optString("name").takeIf { it.isNotBlank() }
            is String -> element.takeIf { it.isNotBlank() }
            null -> null
            else -> element.toString().takeIf { it.isNotBlank() }
        }
    }
}
