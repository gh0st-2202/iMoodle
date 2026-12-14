package onion.gh0st.iMoodle.domain.usecase.pasen

import onion.gh0st.iMoodle.domain.model.pasen.PasenAbsence
import onion.gh0st.iMoodle.domain.repository.pasen.PasenAttendanceRepository
import javax.inject.Inject

/**
 * Caso de uso: obtener las faltas de asistencia de iPasen.
 *
 * Delega en [PasenAttendanceRepository], que aplica la caché de 30
 * minutos y decide cuándo hace falta un login nuevo.
 *
 * @param repository Contrato de acceso a las faltas.
 */
class GetPasenAttendance @Inject constructor(
    private val repository: PasenAttendanceRepository,
) {

    /**
     * Ejecuta el caso de uso.
     *
     * @param forceRefresh Si `true`, ignora la caché.
     * @return Lista de faltas.
     */
    suspend operator fun invoke(forceRefresh: Boolean = false): List<PasenAbsence> =
        repository.getAttendance(forceRefresh)
}
