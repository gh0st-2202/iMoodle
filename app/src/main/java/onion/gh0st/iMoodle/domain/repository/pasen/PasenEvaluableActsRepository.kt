package onion.gh0st.iMoodle.domain.repository.pasen

import onion.gh0st.iMoodle.domain.model.pasen.PasenEvaluableEvaluation

/**
 * Contrato de acceso a las actividades evaluables de iPasen.
 *
 * ## Qué ofrece
 *
 * Las convocatorias de evaluación del alumno con sus asignaturas,
 * actividades evaluables y criterios.
 *
 * ## Quién la implementa
 *
 * - **Producción**: `PasenEvaluableActsRepository` (API de iPasen).
 * - **Tests**: `FakePasenEvaluableActsRepository`.
 *
 * ## Quién la consume
 *
 * - `GetPasenEvaluableActs`.
 * - `PasenEvaluablesViewModel`.
 */
interface PasenEvaluableActsRepository {

    /**
     * Devuelve las convocatorias con sus actividades evaluables.
     *
     * La implementación real aplica una caché de 30 minutos. Con
     * [forceRefresh] se ignora la caché y se consulta iPasen.
     *
     * @param forceRefresh `true` para ignorar la caché y hacer login.
     * @return Lista de convocatorias.
     */
    suspend fun getEvaluableActs(forceRefresh: Boolean = false): List<PasenEvaluableEvaluation>
}
