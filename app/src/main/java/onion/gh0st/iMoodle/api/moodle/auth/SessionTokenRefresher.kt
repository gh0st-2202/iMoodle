package onion.gh0st.iMoodle.api.moodle.auth

import okhttp3.OkHttpClient
import onion.gh0st.iMoodle.api.moodle.config.MoodleConfig
import onion.gh0st.iMoodle.api.moodle.network.CookiesBasedTokenRefresher
import onion.gh0st.iMoodle.api.moodle.network.TokenRefresher
import onion.gh0st.iMoodle.domain.model.session.Provincia
import java.net.CookieManager

/**
 * Refresca el `wstoken` **primero con las cookies del CAS** y, solo si
 * esas cookies ya no sirven, repite el login con las credenciales
 * guardadas.
 *
 * ## Por qué este orden
 *
 * - `launch.php` con cookies válidas emite un token nuevo **sin crear un
 *   inicio de sesión nuevo**. Es rápido y no genera avisos por correo.
 * - El login completo con usuario y contraseña sí crea una sesión nueva.
 *   Moodle lo notifica al usuario y, además, tarda más.
 *
 * Por eso el orden importa: se intenta siempre lo barato primero.
 *
 * ## Qué pasa cuando hay que usar las credenciales
 *
 * El login de emergencia devuelve un [java.net.CookieManager] nuevo. Esta
 * clase copia esas cookies a la sesión viva, las persiste en
 * [CasCookieStore] y devuelve el token. De ese modo, los siguientes
 * refrescos vuelven a aprovechar las cookies y no se repite el login en
 * cada petición.
 *
 * ## Errores
 *
 * - Cookies caducadas y credenciales rechazadas: devuelve `null`, que el
 *   `MoodleApiClient` interpreta como "hace falta login manual".
 * - Fallo transitorio de red o del servidor: la excepción se propaga sin
 *   cerrar la sesión.
 * - Cancelación de la corrutina: se propaga tal cual.
 *
 * @param provincia Provincia de la sesión.
 * @param config Configuración de Moodle de esa provincia.
 * @param cookieManager Tarro de cookies de la sesión viva.
 * @param sessionClient Cliente HTTP con esas cookies enganchadas.
 * @param credentialsRefresher Estrategia de último recurso con
 *   credenciales.
 * @param cookieStore Almacén cifrado donde se persisten las cookies.
 */
class SessionTokenRefresher(
    private val provincia: Provincia,
    private val config: MoodleConfig,
    private val cookieManager: CookieManager,
    sessionClient: OkHttpClient,
    private val credentialsRefresher: CasCredentialsTokenRefresher,
    private val cookieStore: CasCookieStore,
) : TokenRefresher {

    /** Refresco ligero con las cookies del CAS. */
    private val cookiesRefresher = CookiesBasedTokenRefresher(sessionClient, config)

    /**
     * Intenta refrescar el token.
     *
     * @return El token nuevo, o `null` si ni las cookies ni las
     *   credenciales permiten obtenerlo.
     */
    override suspend fun refresh(): String? {
        cookiesRefresher.refresh()?.let { token ->
            persistCookies()
            return token
        }

        val freshSession = credentialsRefresher.loginWithStoredCredentials() ?: return null
        cookieManager.replaceCookies(
            cookies = freshSession.cookieManager.toStoredCasCookies(),
            defaultHost = config.moodleHost,
        )
        persistCookies()
        return freshSession.wstoken
    }

    /**
     * Guarda el estado actual del tarro de cookies.
     *
     * Se llama tanto si el refresco fue ligero (Moodle puede haber
     * renovado alguna cookie) como si hubo login completo.
     */
    private suspend fun persistCookies() {
        cookieStore.save(
            provinciaSlug = provincia.slug,
            cookies = cookieManager.toStoredCasCookies(),
        )
    }
}
