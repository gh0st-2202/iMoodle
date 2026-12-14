package onion.gh0st.iMoodle.fakes

import onion.gh0st.iMoodle.domain.model.pasen.PasenEvaluableEvaluation
import onion.gh0st.iMoodle.domain.repository.pasen.PasenEvaluableActsRepository

/**
 * Implementación en memoria de [PasenEvaluableActsRepository] para
 * tests.
 */
class FakePasenEvaluableActsRepository : PasenEvaluableActsRepository {

    /** Convocatorias a devolver en [getEvaluableActs]. */
    var evaluations: List<PasenEvaluableEvaluation> = emptyList()

    /** Si es no-null, se lanza al pedir las actividades. */
    var evaluableActsError: Throwable? = null

    /** Último valor de `forceRefresh` pedido. */
    var lastForceRefresh: Boolean? = null
        private set

    override suspend fun getEvaluableActs(forceRefresh: Boolean): List<PasenEvaluableEvaluation> {
        lastForceRefresh = forceRefresh
        evaluableActsError?.let { throw it }
        return evaluations
    }
}
