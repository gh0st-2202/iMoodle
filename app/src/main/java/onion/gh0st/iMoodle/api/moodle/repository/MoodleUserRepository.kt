package onion.gh0st.iMoodle.api.moodle.repository

import onion.gh0st.iMoodle.api.moodle.network.MoodleApiClient
import onion.gh0st.iMoodle.api.moodle.network.MoodleParams
import onion.gh0st.iMoodle.api.moodle.network.canonicalMoodleFileUrl
import onion.gh0st.iMoodle.data.session.UserCache
import onion.gh0st.iMoodle.domain.model.session.User
import onion.gh0st.iMoodle.domain.repository.session.UserRepository
import org.json.JSONObject

/**
 * Implementación real de [UserRepository] sobre la API REST de
 * Moodle.
 *
 * ## Qué hace esta clase
 *
 * Es la encargada de obtener los datos del **usuario logueado**
 * (nombre, apellidos, email, avatar) desde Moodle. Esos datos se
 * piden con la función `core_webservice_get_site_info`, que devuelve
 * información sobre el sitio y sobre el usuario autenticado.
 *
 * ## Caché en memoria
 *
 * Pedir los datos del usuario en cada pantalla sería un desperdicio
 * de red (y de tiempo para el usuario). Por eso esta clase combina
 * dos fuentes:
 *
 * - **La red**: cuando `forceRefresh = true`, se piden datos frescos
 *   a Moodle y se actualiza la caché.
 * - **La caché**: cuando `forceRefresh = false` y hay datos en
 *   caché, se devuelven sin tocar la red.
 *
 * La caché (`UserCache`) vive en memoria y es un `@Singleton`, así
 * que sobrevive a la recreación de ViewModels y Fragments. Se limpia
 * al hacer logout.
 *
 * ## Sobre la imagen de perfil
 *
 * Moodle devuelve la URL del avatar del usuario apuntando a
 * `pluginfile.php`. Aquí se normaliza a una URL canónica sin token
 * (convirtiendo `/webservice/pluginfile.php` si hiciera falta), para
 * que Coil la cargue con las cookies de la sesión activa.
 *
 * @param api Cliente REST de Moodle ya configurado con el token de
 *   la sesión.
 * @param cache Caché compartida del usuario actual.
 */
class MoodleUserRepository(
    private val api: MoodleApiClient,
    private val cache: UserCache,
) : UserRepository {

    /**
     * Devuelve el usuario actual.
     *
     * ## Comportamiento
     *
     * - Si `forceRefresh = false` y hay caché, la usa.
     * - En caso contrario, consulta la API, actualiza la caché y
     *   devuelve el usuario.
     *
     * ## Cuándo se usa `forceRefresh`
     *
     * - **Al hacer login**: siempre `true`, para traer datos frescos.
     * - **Al abrir el perfil**: `false`, para no pedir datos que ya
     *   tenemos.
     *
     * @param forceRefresh Si `true`, ignora la caché.
     * @return El usuario cargado.
     */
    override suspend fun getUser(forceRefresh: Boolean): User {
        if (!forceRefresh) {
            cache.get()?.let { cachedUser -> return cachedUser }
        }
        val fetchedUser = fetchFromNetwork()
        cache.set(fetchedUser)
        return fetchedUser
    }

    // --- Obtención de datos de red ---

    /**
     * Consulta `core_webservice_get_site_info` y mapea la respuesta.
     *
     * @return Usuario de dominio.
     */
    private suspend fun fetchFromNetwork(): User {
        val siteInfoRawJson = api.callREST("core_webservice_get_site_info", MoodleParams())
        val siteInfoJson = JSONObject(siteInfoRawJson)
        return User(
            id = siteInfoJson.optInt("userid", 0),
            username = siteInfoJson.optString("username", ""),
            firstname = siteInfoJson.optString("firstname", ""),
            lastname = siteInfoJson.optString("lastname", ""),
            fullname = siteInfoJson.optString("fullname", "Usuario"),
            email = siteInfoJson.optString("email", ""),
            profileImageUrl = resolveProfileImageUrl(
                siteInfoJson.optString("userpictureurl", ""),
            ),
        )
    }

    /**
     * Resuelve la URL del avatar del usuario.
     *
     * ## Qué devuelve Moodle por defecto
     *
     * Moodle devuelve `userpictureurl` como una URL de
     * `pluginfile.php`, a veces relativa y a veces apuntando al
     * endpoint `/webservice/pluginfile.php`. La descarga se autentica
     * con las cookies de la sesión activa, no con el token en la URL.
     *
     * ## Cómo se transforma
     *
     * Primero se convierte en absoluta usando la base de Moodle si hace
     * falta. Después se aplica [canonicalMoodleFileUrl] limitado al host
     * de Moodle: quita cualquier `token` de la query y convierte
     * `/webservice/pluginfile.php` en `/pluginfile.php`.
     *
     * ## Seguridad
     *
     * Si `userpictureurl` apunta a un host externo (un CDN, por
     * ejemplo), [canonicalMoodleFileUrl] la devuelve sin tocar.
     *
     * ## Cuándo devuelve `null`
     *
     * Si la URL de entrada está vacía (usuario sin foto configurada).
     * En ese caso, la UI muestra un placeholder con las iniciales.
     *
     * @param rawUrl `userpictureurl` tal cual la envía Moodle.
     * @return URL canónica sin token, o `null` si la entrada está vacía.
     */
    private fun resolveProfileImageUrl(rawUrl: String): String? {
        if (rawUrl.isBlank()) return null
        val moodleBaseUrl = api.config.moodleBase
        val moodleHost = api.config.moodleHost

        /*
         * `userpictureurl` puede ser absoluta o relativa. Las relativas
         * se resuelven contra la base de Moodle antes de canonicalizar.
         */
        val absoluteUrl = when {
            rawUrl.startsWith("http://") || rawUrl.startsWith("https://") -> rawUrl
            rawUrl.startsWith("/") -> "$moodleBaseUrl$rawUrl"
            else -> "$moodleBaseUrl/$rawUrl"
        }
        return absoluteUrl.canonicalMoodleFileUrl(moodleHost)
    }
}