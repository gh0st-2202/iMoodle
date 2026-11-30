package onion.gh0st.iMoodle.domain.repository.quiz

import onion.gh0st.iMoodle.domain.model.quiz.Quiz
import onion.gh0st.iMoodle.domain.model.quiz.QuizAccess
import onion.gh0st.iMoodle.domain.model.quiz.QuizAnswer
import onion.gh0st.iMoodle.domain.model.quiz.QuizAttempt
import onion.gh0st.iMoodle.domain.model.quiz.QuizAttemptPage
import onion.gh0st.iMoodle.domain.model.quiz.QuizReview

/**
 * Contrato de acceso a los cuestionarios de Moodle (`mod_quiz`).
 *
 * ## Qué cubre
 *
 * - **Descubrimiento**: [getQuiz].
 * - **Historial y notas**: [getAttempts], [getBestGrade] y
 *   [getFeedbackForGrade].
 * - **Reglas de acceso**: [getAccessInformation].
 * - **Ciclo del intento**: [startAttempt], [getAttemptPage],
 *   [saveAttempt] y [processAttempt].
 * - **Revisión**: [getAttemptReview].
 *
 * ## Por qué devuelve `Result`
 *
 * Porque son operaciones provocadas por el usuario cuyo fallo hay que
 * enseñar sin romper la pantalla. La UI decide el mensaje a partir del
 * tipo de error: red, rechazo de Moodle o error inesperado.
 *
 * ## Quién la implementa
 *
 * - **Producción**: `MoodleQuizRepository`.
 * - **Tests**: `FakeQuizRepository`.
 *
 * ## Quién la consume
 *
 * Los casos de uso de `domain/usecase/quiz/`. Ningún ViewModel habla
 * directamente con este contrato.
 */
interface QuizRepository {

    /**
     * Busca el cuestionario de un curso a partir del identificador del
     * módulo.
     *
     * @param courseId Identificador del curso.
     * @param cmId Identificador del módulo (`coursemodule`).
     * @return El cuestionario, o un fallo si no existe o Moodle lo
     *   rechaza.
     */
    suspend fun getQuiz(courseId: Int, cmId: Int): Result<Quiz>

    /**
     * Devuelve los intentos del alumno sobre un cuestionario.
     *
     * Incluye los intentos abiertos y los entregados.
     *
     * @param quizId Identificador interno del cuestionario.
     * @return Los intentos, o el fallo ocurrido.
     */
    suspend fun getAttempts(quizId: Int): Result<List<QuizAttempt>>

    /**
     * Devuelve la mejor nota consolidada del alumno.
     *
     * @param quizId Identificador interno del cuestionario.
     * @return La nota, `null` si aún no hay, o el fallo ocurrido.
     */
    suspend fun getBestGrade(quizId: Int): Result<Double?>

    /**
     * Devuelve la retroalimentación global que corresponde a una nota.
     *
     * @param quizId Identificador interno del cuestionario.
     * @param grade Nota para la que se busca el mensaje.
     * @return El HTML de la retroalimentación, `null` si no hay, o el
     *   fallo ocurrido.
     */
    suspend fun getFeedbackForGrade(quizId: Int, grade: Double): Result<String?>

    /**
     * Devuelve los permisos y las reglas de acceso del alumno.
     *
     * @param quizId Identificador interno del cuestionario.
     * @return La información de acceso, o el fallo ocurrido.
     */
    suspend fun getAccessInformation(quizId: Int): Result<QuizAccess>

    /**
     * Inicia un intento nuevo.
     *
     * @param quizId Identificador interno del cuestionario.
     * @param preflightData Datos que Moodle exige antes de empezar
     *   (normalmente, la contraseña).
     * @return El intento creado, o el fallo ocurrido.
     */
    suspend fun startAttempt(
        quizId: Int,
        preflightData: Map<String, String>,
    ): Result<QuizAttempt>

    /**
     * Carga una página de un intento en curso.
     *
     * @param attemptId Identificador del intento.
     * @param page Índice de la página, empezando en `0`.
     * @param preflightData Datos previos que Moodle exija en cada
     *   petición.
     * @return La página con sus preguntas, o el fallo ocurrido.
     */
    suspend fun getAttemptPage(
        attemptId: Int,
        page: Int,
        preflightData: Map<String, String>,
    ): Result<QuizAttemptPage>

    /**
     * Guarda las respuestas de la página actual sin cerrar el intento.
     *
     * Es el autoguardado: replica el comportamiento periódico de Moodle.
     *
     * @param attemptId Identificador del intento.
     * @param answers Campos del formulario HTML de la página.
     * @param preflightData Datos previos que Moodle exija.
     * @return Éxito, o el fallo ocurrido.
     */
    suspend fun saveAttempt(
        attemptId: Int,
        answers: List<QuizAnswer>,
        preflightData: Map<String, String>,
    ): Result<Unit>

    /**
     * Procesa las respuestas de la página actual y, opcionalmente,
     * entrega el intento.
     *
     * @param attemptId Identificador del intento.
     * @param answers Campos del formulario HTML de la página.
     * @param finishAttempt `true` para entregar el intento.
     * @param timeUp `true` si el envío se debe a que se agotó el tiempo.
     * @param preflightData Datos previos que Moodle exija.
     * @return El estado resultante del intento (`finished`, `inprogress`…),
     *   o el fallo ocurrido.
     */
    suspend fun processAttempt(
        attemptId: Int,
        answers: List<QuizAnswer>,
        finishAttempt: Boolean,
        timeUp: Boolean,
        preflightData: Map<String, String>,
    ): Result<String>

    /**
     * Devuelve la revisión de un intento entregado.
     *
     * @param attemptId Identificador del intento.
     * @param page Página que se quiere revisar, o `-1` para todas.
     * @return La revisión, o el fallo ocurrido.
     */
    suspend fun getAttemptReview(attemptId: Int, page: Int = -1): Result<QuizReview>
}
