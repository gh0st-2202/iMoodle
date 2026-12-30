package onion.gh0st.iMoodle.api.moodle.network

import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import onion.gh0st.iMoodle.api.moodle.auth.MoodleSessionProvider

/**
 * Fábrica de llamadas de `OkHttp` que usa el cliente de la sesión activa
 * para las peticiones dirigidas al host de Moodle.
 *
 * ## Por qué existe
 *
 * Algunos componentes que no son repositorios REST (como el cargador de
 * imágenes de Coil) necesitan descargar contenido autenticado de Moodle.
 * Si usaran el cliente global, las peticiones no llevarían las cookies de
 * la sesión. Esta fábrica decide en cada llamada si el destino es el host
 * de Moodle de la sesión activa:
 *
 * - Si hay sesión y el host coincide, usa el cliente de esa sesión.
 * - En cualquier otro caso (sin sesión o petición a otro host), usa el
 *   cliente base compartido.
 *
 * El host no está fijado en el código: se deriva de la configuración de
 * la sesión activa. Así funciona igual con el host de producción y con
 * servidores locales de pruebas.
 *
 * @param sessionProvider Proveedor de la sesión activa.
 * @param baseClient Cliente HTTP global para peticiones que no son de
 *   Moodle o cuando no hay sesión.
 */
class SessionAwareCallFactory(
    private val sessionProvider: MoodleSessionProvider,
    private val baseClient: OkHttpClient,
) : Call.Factory {

    /**
     * Crea una llamada usando el cliente adecuado para [request].
     *
     * @param request Petición HTTP que se va a ejecutar.
     * @return Llamada lista para ejecutar.
     */
    override fun newCall(request: Request): Call {
        val session = sessionProvider.currentSession()
            ?: return baseClient.newCall(request)
        val moodleHost = session.api.config.moodleBase.toHttpUrl().host
        return if (request.url.host == moodleHost) {
            session.client.newCall(request)
        } else {
            baseClient.newCall(request)
        }
    }
}
