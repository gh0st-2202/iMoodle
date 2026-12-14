package onion.gh0st.iMoodle.api.pasen.repository

import onion.gh0st.iMoodle.api.pasen.network.PasenApiClient
import onion.gh0st.iMoodle.api.pasen.network.PasenAttendanceParser
import onion.gh0st.iMoodle.data.pasen.PasenAttendanceCache
import onion.gh0st.iMoodle.domain.model.pasen.PasenAbsence
import onion.gh0st.iMoodle.domain.model.session.JuntaCredentials
import onion.gh0st.iMoodle.domain.repository.pasen.PasenAttendanceRepository
import onion.gh0st.iMoodle.domain.repository.session.CredentialsStore
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementación real de [PasenAttendanceRepository] sobre la API de
 * iPasen, con caché por usuario y TTL de 30 minutos.
 *
 * @param apiClient Cliente HTTP de iPasen.
 * @param credentialsStore Almacén cifrado de credenciales de la Junta.
 * @param attendanceCache Caché por usuario de las faltas.
 */
@Singleton
class PasenAttendanceRepository @Inject constructor(
    private val apiClient: PasenApiClient,
    private val credentialsStore: CredentialsStore,
    private val attendanceCache: PasenAttendanceCache,
) : PasenAttendanceRepository {

    /**
     * Devuelve las faltas del usuario autenticado.
     *
     * ## Estrategia cache-first con TTL
     *
     * - Si `forceRefresh = false` y hay caché con menos de
     *   [CACHE_TTL_MILLIS], se devuelve sin tocar la red.
     * - Si la caché está caducada, no existe, o `forceRefresh = true`,
     *   se hace login → matrícula → `get-faltas` → parseo → caché.
     *
     * El TTL es de 30 minutos porque las faltas cambian más que las
     * notas, pero un login por cada apertura sería excesivo. El
     * pull-to-refresh siempre fuerza la actualización.
     *
     * @param forceRefresh Si `true`, ignora la caché y va a la red.
     * @return Lista de faltas.
     * @throws IllegalStateException si no hay credenciales guardadas.
     * @throws onion.gh0st.iMoodle.api.pasen.network.PasenApiException
     *   si falla la red o la respuesta de iPasen.
     */
    override suspend fun getAttendance(forceRefresh: Boolean): List<PasenAbsence> {
        val credentials = credentialsStore.load()
            ?: throw IllegalStateException("No hay credenciales guardadas para iPasen")

        if (!forceRefresh) {
            attendanceCache.get(credentials.username)?.let { cached ->
                val age = System.currentTimeMillis() - cached.updatedAt
                if (age in 0..CACHE_TTL_MILLIS) {
                    return cached.absences
                }
            }
        }

        val freshAbsences = fetchFromPasen(credentials)
        attendanceCache.put(credentials.username, freshAbsences)
        return freshAbsences
    }

    /**
     * Descarga las faltas desde iPasen con un login nuevo.
     *
     * @param credentials Credenciales de la Junta guardadas.
     * @return Las faltas ya interpretadas.
     */
    private suspend fun fetchFromPasen(credentials: JuntaCredentials): List<PasenAbsence> {
        val token = apiClient.login(credentials)
        val sessionInfo = apiClient.getSessionInfo(token)
        val rawJson = apiClient.getFaltas(token, sessionInfo.id)
        return PasenAttendanceParser.parse(rawJson)
    }

    private companion object {
        /** Validez de la caché: 30 minutos. */
        const val CACHE_TTL_MILLIS = 30 * 60 * 1000L
    }
}
