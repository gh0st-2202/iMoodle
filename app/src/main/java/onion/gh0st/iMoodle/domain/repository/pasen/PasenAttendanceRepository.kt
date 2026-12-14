package onion.gh0st.iMoodle.domain.repository.pasen

import onion.gh0st.iMoodle.domain.model.pasen.PasenAbsence

/**
 * Contrato de acceso a las faltas de asistencia de iPasen.
 *
 * ## Qué ofrece
 *
 * Las faltas del alumno, con fecha, asignatura, tipo, justificación,
 * motivo, horas y profesor.
 *
 * ## Quién la implementa
 *
 * - **Producción**: `PasenAttendanceRepository` (API de iPasen).
 * - **Tests**: `FakePasenAttendanceRepository`.
 *
 * ## Quién la consume
 *
 * - `GetPasenAttendance` (pantalla de faltas).
 */
interface PasenAttendanceRepository {

    /**
     * Devuelve las faltas del alumno autenticado.
     *
     * La implementación real aplica una caché de 30 minutos. Con
     * [forceRefresh] se ignora la caché y se consulta iPasen.
     *
     * @param forceRefresh `true` para ignorar la caché y hacer login.
     * @return Lista de faltas.
     */
    suspend fun getAttendance(forceRefresh: Boolean = false): List<PasenAbsence>
}
