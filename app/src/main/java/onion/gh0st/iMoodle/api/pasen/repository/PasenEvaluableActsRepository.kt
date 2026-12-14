package onion.gh0st.iMoodle.api.pasen.repository

import onion.gh0st.iMoodle.api.pasen.network.PasenApiClient
import onion.gh0st.iMoodle.api.pasen.network.PasenApiException
import onion.gh0st.iMoodle.api.pasen.network.PasenEvaluableActsParser
import onion.gh0st.iMoodle.data.pasen.PasenEvaluableActsCache
import onion.gh0st.iMoodle.domain.model.pasen.PasenEvaluableEvaluation
import onion.gh0st.iMoodle.domain.model.session.JuntaCredentials
import onion.gh0st.iMoodle.domain.repository.pasen.PasenEvaluableActsRepository as DomainPasenEvaluableActsRepository
import onion.gh0st.iMoodle.domain.repository.session.CredentialsStore
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementación real de [DomainPasenEvaluableActsRepository] sobre la
 * API de iPasen, con caché por usuario y TTL de 30 minutos.
 *
 * @param apiClient Cliente HTTP de iPasen.
 * @param credentialsStore Almacén cifrado de credenciales de la Junta.
 * @param cache Caché por usuario de la respuesta de actividades
 *   evaluables.
 */
@Singleton
class PasenEvaluableActsRepository @Inject constructor(
    private val apiClient: PasenApiClient,
    private val credentialsStore: CredentialsStore,
    private val cache: PasenEvaluableActsCache,
) : DomainPasenEvaluableActsRepository {

    /**
     * Devuelve las convocatorias con sus actividades evaluables.
     *
     * ## Estrategia cache-first con TTL
     *
     * - Si `forceRefresh = false` y hay caché con menos de
     *   [CACHE_TTL_MILLIS], se interpreta y devuelve sin tocar la red.
     * - Si la caché está caducada, no existe, o `forceRefresh = true`,
     *   se hace login → matrícula → `get-actividades-evaluables-criterios`
     *   → parseo → caché.
     *
     * @param forceRefresh Si `true`, ignora la caché y va a la red.
     * @return Lista de convocatorias.
     * @throws IllegalStateException si no hay credenciales guardadas.
     * @throws PasenApiException si falla la red o la respuesta de
     *   iPasen.
     */
    override suspend fun getEvaluableActs(forceRefresh: Boolean): List<PasenEvaluableEvaluation> {
        val credentials = credentialsStore.load()
            ?: throw IllegalStateException("No hay credenciales guardadas para iPasen")

        if (!forceRefresh) {
            cache.get(credentials.username)?.let { cached ->
                val age = System.currentTimeMillis() - cached.updatedAt
                if (age in 0..CACHE_TTL_MILLIS) {
                    /*
                     * Una caché ilegible (por ejemplo, guardada por una
                     * versión anterior con otro formato) se trata como
                     * ausente: se descarta y se consulta iPasen.
                     */
                    runCatching { PasenEvaluableActsParser.parse(cached.rawJson) }
                        .getOrNull()
                        ?.let { parsed -> return parsed }
                }
            }
        }

        val freshEvaluations = fetchFromPasen(credentials)
        return freshEvaluations
    }

    /**
     * Descarga las actividades desde iPasen con un login nuevo.
     *
     * @param credentials Credenciales de la Junta guardadas.
     * @return Las convocatorias ya interpretadas.
     */
    private suspend fun fetchFromPasen(
        credentials: JuntaCredentials,
    ): List<PasenEvaluableEvaluation> {
        val token = apiClient.login(credentials)
        val sessionInfo = apiClient.getSessionInfo(token)
        val rawJson = apiClient.getActividadesEvaluables(token, sessionInfo.id)
        val evaluations = PasenEvaluableActsParser.parse(rawJson)
        cache.put(credentials.username, rawJson)
        return evaluations
    }

    private companion object {
        /** Validez de la caché: 30 minutos. */
        const val CACHE_TTL_MILLIS = 30 * 60 * 1000L
    }
}
