package onion.gh0st.iMoodle.domain.usecase.pasen

import onion.gh0st.iMoodle.domain.model.pasen.PasenEvaluableEvaluation
import onion.gh0st.iMoodle.domain.repository.pasen.PasenEvaluableActsRepository
import javax.inject.Inject

/**
 * Caso de uso: obtener las actividades evaluables de iPasen.
 *
 * Delega en [PasenEvaluableActsRepository], que aplica la caché de 30
 * minutos y decide cuándo hace falta un login nuevo.
 *
 * @param repository Contrato de acceso a las actividades evaluables.
 */
class GetPasenEvaluableActs @Inject constructor(
    private val repository: PasenEvaluableActsRepository,
) {

    /**
     * Ejecuta el caso de uso.
     *
     * @param forceRefresh Si `true`, ignora la caché.
     * @return Convocatorias con sus actividades.
     */
    suspend operator fun invoke(forceRefresh: Boolean = false): List<PasenEvaluableEvaluation> =
        repository.getEvaluableActs(forceRefresh)
}
