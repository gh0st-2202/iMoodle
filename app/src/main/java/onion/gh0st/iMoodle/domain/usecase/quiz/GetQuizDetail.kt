package onion.gh0st.iMoodle.domain.usecase.quiz

import onion.gh0st.iMoodle.core.runCatchingCancellable
import onion.gh0st.iMoodle.domain.model.quiz.QuizAccess
import onion.gh0st.iMoodle.domain.model.quiz.QuizDetail
import onion.gh0st.iMoodle.domain.repository.quiz.QuizRepository
import javax.inject.Inject

/**
 * Caso de uso: cargar todo lo necesario para la pantalla de un
 * cuestionario.
 *
 * ## Qué reúne
 *
 * 1. La configuración del cuestionario.
 * 2. Los intentos del alumno.
 * 3. Su mejor nota y la retroalimentación asociada.
 * 4. Los permisos y las reglas de acceso.
 *
 * ## Tolerancia a fallos parciales
 *
 * Solo la configuración del cuestionario es imprescindible. Si falla la
 * consulta de intentos, la nota o los permisos, la pantalla se muestra
 * igualmente con lo que se haya podido recuperar. Así una incidencia en
 * una función secundaria no deja al alumno sin ver el cuestionario.
 *
 * @param repository Contrato de acceso a cuestionarios.
 */
class GetQuizDetail @Inject constructor(
    private val repository: QuizRepository,
) {

    /**
     * Ejecuta el caso de uso.
     *
     * @param courseId Identificador del curso.
     * @param cmId Identificador del módulo del curso.
     * @return El detalle completo, o el fallo que impide cargarlo.
     */
    suspend operator fun invoke(courseId: Int, cmId: Int): Result<QuizDetail> =
        runCatchingCancellable {
            val quiz = repository.getQuiz(courseId, cmId).getOrThrow()
            val attempts = repository.getAttempts(quiz.id).getOrDefault(emptyList())
            val bestGrade = repository.getBestGrade(quiz.id).getOrNull()
            val gradeForFeedback = bestGrade
                ?: attempts.mapNotNull { attempt -> attempt.grade }.maxOrNull()
            val feedback = gradeForFeedback?.let { grade ->
                repository.getFeedbackForGrade(quiz.id, grade).getOrNull()
            }
            val access = repository.getAccessInformation(quiz.id)
                .getOrNull()
                ?: DEFAULT_ACCESS

            QuizDetail(
                quiz = quiz,
                attempts = attempts,
                bestGrade = bestGrade,
                feedback = feedback,
                access = access,
            )
        }

    private companion object {

        /**
         * Permisos asumidos si Moodle no responde a la consulta.
         *
         * Se permite intentar: el servidor volverá a validar la regla al
         * crear el intento y su rechazo se muestra al usuario. Bloquear
         * la pantalla por un fallo de una consulta auxiliar sería peor.
         */
        val DEFAULT_ACCESS = QuizAccess(
            canAttempt = true,
            canReviewMyAttempts = true,
            canManage = false,
            canPreview = false,
            canViewReports = false,
            accessRules = emptyList(),
            preventNewAttemptReasons = emptyList(),
        )
    }
}
