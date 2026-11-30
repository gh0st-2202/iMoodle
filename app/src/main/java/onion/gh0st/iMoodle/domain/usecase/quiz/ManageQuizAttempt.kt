package onion.gh0st.iMoodle.domain.usecase.quiz

import onion.gh0st.iMoodle.domain.model.quiz.QuizAnswer
import onion.gh0st.iMoodle.domain.model.quiz.QuizAttempt
import onion.gh0st.iMoodle.domain.model.quiz.QuizAttemptPage
import onion.gh0st.iMoodle.domain.repository.quiz.QuizRepository
import javax.inject.Inject

/**
 * Casos de uso que gobiernan el ciclo de vida de un intento.
 *
 * ## Por qué agrupa las operaciones
 *
 * Empezar, cargar, guardar, avanzar y entregar son pasos del mismo
 * recurso (`attempt`) y comparten la misma regla: delegar en Moodle, que
 * es quien valida permisos, tiempos y contraseña. Agruparlas evita cinco
 * clases casi idénticas y deja una única puerta de escritura para la
 * pantalla de intento.
 *
 * ## Qué NO hace
 *
 * - No recoge las respuestas del HTML: eso es responsabilidad de la capa
 *   `ui/`, que conoce el `WebView`.
 * - No calcula el temporizador: es una regla de presentación que usa los
 *   datos del intento y del cuestionario.
 *
 * @param repository Contrato de acceso a cuestionarios.
 */
class ManageQuizAttempt @Inject constructor(
    private val repository: QuizRepository,
) {

    /**
     * Inicia un intento nuevo.
     *
     * @param quizId Identificador interno del cuestionario.
     * @param password Contraseña del cuestionario, si Moodle la exige.
     * @return El intento creado, o el fallo ocurrido.
     */
    suspend fun start(quizId: Int, password: String?): Result<QuizAttempt> =
        repository.startAttempt(quizId, passwordData(password))

    /**
     * Carga una página del intento.
     *
     * @param attemptId Identificador del intento.
     * @param page Índice de la página.
     * @param password Contraseña del cuestionario, si Moodle la exige.
     * @return La página con sus preguntas, o el fallo ocurrido.
     */
    suspend fun loadPage(
        attemptId: Int,
        page: Int,
        password: String?,
    ): Result<QuizAttemptPage> =
        repository.getAttemptPage(attemptId, page, passwordData(password))

    /**
     * Guarda las respuestas sin cerrar el intento.
     *
     * @param attemptId Identificador del intento.
     * @param answers Respuestas recogidas del formulario.
     * @param password Contraseña del cuestionario, si Moodle la exige.
     * @return Éxito, o el fallo ocurrido.
     */
    suspend fun save(
        attemptId: Int,
        answers: List<QuizAnswer>,
        password: String?,
    ): Result<Unit> = repository.saveAttempt(attemptId, answers, passwordData(password))

    /**
     * Procesa la página actual y deja el intento abierto.
     *
     * Se usa al pasar a otra página. Moodle registra las respuestas de la
     * página actual antes de que la app cargue la siguiente.
     *
     * @param attemptId Identificador del intento.
     * @param answers Respuestas recogidas del formulario.
     * @param password Contraseña del cuestionario, si Moodle la exige.
     * @return El estado resultante del intento, o el fallo ocurrido.
     */
    suspend fun advance(
        attemptId: Int,
        answers: List<QuizAnswer>,
        password: String?,
    ): Result<String> = repository.processAttempt(
        attemptId = attemptId,
        answers = answers,
        finishAttempt = false,
        timeUp = false,
        preflightData = passwordData(password),
    )

    /**
     * Entrega el intento.
     *
     * @param attemptId Identificador del intento.
     * @param answers Respuestas recogidas del formulario de la última
     *   página.
     * @param timeUp `true` si se entrega porque se agotó el tiempo.
     * @param password Contraseña del cuestionario, si Moodle la exige.
     * @return El estado resultante, o el fallo ocurrido.
     */
    suspend fun submit(
        attemptId: Int,
        answers: List<QuizAnswer>,
        timeUp: Boolean,
        password: String?,
    ): Result<String> = repository.processAttempt(
        attemptId = attemptId,
        answers = answers,
        finishAttempt = true,
        timeUp = timeUp,
        preflightData = passwordData(password),
    )

    /**
     * Construye el `preflightdata` que Moodle espera.
     *
     * Moodle llama `quizpassword` al campo de contraseña. Si no hay
     * contraseña, se envía un mapa vacío.
     *
     * @param password Contraseña escrita por el alumno.
     * @return El mapa de datos previos.
     */
    private fun passwordData(password: String?): Map<String, String> =
        password?.takeIf { it.isNotBlank() }
            ?.let { value -> mapOf(PREFLIGHT_PASSWORD to value) }
            .orEmpty()

    private companion object {
        /** Nombre que Moodle da al campo de contraseña del cuestionario. */
        const val PREFLIGHT_PASSWORD = "quizpassword"
    }
}
