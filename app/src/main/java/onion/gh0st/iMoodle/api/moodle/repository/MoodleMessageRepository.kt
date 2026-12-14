package onion.gh0st.iMoodle.api.moodle.repository

import onion.gh0st.iMoodle.api.moodle.auth.SessionApiProvider
import onion.gh0st.iMoodle.api.moodle.network.MoodleParams
import onion.gh0st.iMoodle.domain.repository.message.MessageRepository
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementación real de [MessageRepository] sobre la API REST de
 * Moodle.
 *
 * ## Qué pide
 *
 * `core_message_get_unread_conversations_count`, una función
 * estándar del servicio `moodle_mobile_app`. Moodle devuelve un
 * número entero directamente (no un objeto).
 *
 * ## Robustez
 *
 * Algunas instalaciones devuelven el número como texto y otras como
 * número JSON. Se aceptan las dos formas. Si el cuerpo no se puede
 * interpretar, se devuelve `0` en lugar de romper la sincronización:
 * un fallo al contar mensajes no debe impedir avisar de notas o
 * foros.
 *
 * @param sessionApi Fuente del cliente REST autenticado.
 */
@Singleton
class MoodleMessageRepository @Inject constructor(
    private val sessionApi: SessionApiProvider,
) : MessageRepository {

    /**
     * Consulta las conversaciones sin leer.
     *
     * @param userId ID del alumno, o `null` para el usuario del token.
     * @return Número de conversaciones sin leer.
     */
    override suspend fun getUnreadConversationsCount(userId: Int?): Int {
        val requestParams = MoodleParams().apply {
            put("useridto", userId ?: 0)
        }
        val rawResponse = sessionApi.requireApi()
            .callREST("core_message_get_unread_conversations_count", requestParams)
            .trim()
        rawResponse.toIntOrNull()?.let { count -> return count.coerceAtLeast(0) }
        return runCatching {
            JSONObject(rawResponse).optInt("count", 0).coerceAtLeast(0)
        }.getOrDefault(0)
    }
}
