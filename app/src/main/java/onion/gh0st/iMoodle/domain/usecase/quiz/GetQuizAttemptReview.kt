package onion.gh0st.iMoodle.domain.usecase.quiz

import onion.gh0st.iMoodle.domain.model.quiz.QuizReview
import onion.gh0st.iMoodle.domain.repository.quiz.QuizRepository
import javax.inject.Inject

/**
 * Caso de uso: obtener la revisión de un intento entregado.
 *
 * Moodle decide qué se puede mostrar según las opciones de revisión del
 * cuestionario y el momento en que se consulte. La app no duplica esas
 * reglas: pide la revisión y muestra exactamente lo que el servidor
 * devuelve.
 *
 * @param repository Contrato de acceso a cuestionarios.
 */
class GetQuizAttemptReview @Inject constructor(
    private val repository: QuizRepository,
) {

    /**
     * Ejecuta el caso de uso.
     *
     * @param attemptId Identificador del intento entregado.
     * @return La revisión, o el fallo ocurrido.
     */
    suspend operator fun invoke(attemptId: Int): Result<QuizReview> =
        repository.getAttemptReview(attemptId)
}
