package onion.gh0st.iMoodle.fakes

import onion.gh0st.iMoodle.domain.model.pasen.PasenAbsence
import onion.gh0st.iMoodle.domain.repository.pasen.PasenAttendanceRepository

/**
 * Implementación en memoria de [PasenAttendanceRepository] para tests.
 */
class FakePasenAttendanceRepository : PasenAttendanceRepository {

    /** Faltas a devolver en [getAttendance]. */
    var absences: List<PasenAbsence> = emptyList()

    /** Si es no-null, se lanza al pedir las faltas. */
    var attendanceError: Throwable? = null

    /** Último valor de `forceRefresh` pedido. */
    var lastForceRefresh: Boolean? = null
        private set

    override suspend fun getAttendance(forceRefresh: Boolean): List<PasenAbsence> {
        lastForceRefresh = forceRefresh
        attendanceError?.let { throw it }
        return absences
    }
}
