package onion.gh0st.iMoodle.api.moodle.auth

import okhttp3.OkHttpClient
import onion.gh0st.iMoodle.api.moodle.config.MoodleConfig
import onion.gh0st.iMoodle.api.moodle.network.MoodleApiClient
import onion.gh0st.iMoodle.api.moodle.network.MoodleSession
import onion.gh0st.iMoodle.domain.model.session.SessionContext
import onion.gh0st.iMoodle.domain.repository.session.CredentialsStore
import java.net.CookieManager
import java.net.CookiePolicy
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fábrica que reconstruye una `MoodleSession` "viva" a partir de un
 * `SessionContext` "puro".
 *
 * ## Por qué existe esta clase
 *
 * En el dominio de la app (`domain/`) solo existen objetos "puros":
 * datos sin infraestructura. Un `SessionContext` tiene provincia,
 * usuario y token, pero no tiene cliente HTTP ni cookies, porque esos
 * son detalles de implementación.
 *
 * Sin embargo, para hacer peticiones reales a Moodle hacen falta
 * cookies y un `OkHttpClient` configurado. Esta fábrica es la que
 * convierte un `SessionContext` puro en una `MoodleSession` viva y
 * utilizable.
 *
 * ## Cuándo se usa
 *
 * Se invoca en dos flujos:
 *
 * 1. **Login**: tras `MoodleAuthRepository.login`, cuando ya se tiene un
 *    `SessionContext` recién creado.
 * 2. **Auto-login**: tras `MoodleAuthRepository.tryAutoLogin`, cuando
 *    se recupera una sesión guardada del disco.
 *
 * ## Cookies persistentes
 *
 * Si hay cookies de un login reciente en [AuthCookieHandover] se usan
 * esas. Si no (arranque en frío), se recuperan las guardadas por
 * [CasCookieStore]. Conservarlas es lo que permite refrescar el token con
 * `launch.php` sin repetir el login completo y sin que Moodle avise por
 * correo de un «nuevo inicio de sesión».
 *
 * @param httpClient Cliente HTTP base compartido por toda la app. Se
 *   clona para engancharle el `CookieManager` de la nueva sesión,
 *   pero comparte el pool de conexiones.
 * @param credentialsStore Almacén cifrado de credenciales. Se usa como
 *   último recurso cuando las cookies ya no permiten refrescar el token.
 * @param cookieHandover Puente en memoria con las cookies obtenidas en
 *   el login.
 * @param cookieStore Almacén cifrado de cookies para los arranques en
 *   frío.
 */
@Singleton
class MoodleSessionFactory @Inject constructor(
    private val httpClient: OkHttpClient,
    private val credentialsStore: CredentialsStore,
    private val cookieHandover: AuthCookieHandover,
    private val cookieStore: CasCookieStore,
) {

    /**
     * Construye una `MoodleSession` completa a partir de un
     * `SessionContext`.
     *
     * ## Qué hace paso a paso
     *
     * 1. Crea un `CookieManager` con política de aceptar todas las
     *    cookies.
     * 2. Precarga las cookies del login reciente o, si no las hay, las
     *    persistidas de la provincia. Se conserva la URI original de
     *    cada cookie, incluidas las *host-only*.
     * 3. Clona el [httpClient] global y le engancha ese gestor, de
     *    forma que todas las peticiones que haga el nuevo cliente
     *    lleven las cookies automáticamente.
     * 4. Construye la configuración de Moodle para la provincia.
     * 5. Construye un `MoodleApiClient` con un [SessionTokenRefresher],
     *    que intenta refrescar con cookies y solo recurre a las
     *    credenciales si aquellas ya no sirven.
     * 6. Empaqueta todo en una `MoodleSession` y la devuelve.
     *
     * ## Manejo de errores
     *
     * Esta función no lanza excepciones de red: solo lee el almacén de
     * cookies y construye objetos. Si el almacén seguro falla, sus
     * implementaciones devuelven una lista vacía.
     *
     * @param context Datos puros de la sesión (provincia, usuario,
     *   token, userId).
     * @param onTokenRefreshed Callback que se invoca cuando el
     *   `MoodleApiClient` obtiene un token nuevo de forma
     *   transparente.
     * @param onInvalidToken Callback que se invoca cuando el token ha
     *   caducado y no se ha podido refrescar.
     * @return La `MoodleSession` lista para hacer peticiones.
     */
    suspend fun create(
        context: SessionContext,
        onTokenRefreshed: suspend (String) -> Unit = {},
        onInvalidToken: suspend () -> Unit = {},
    ): MoodleSession {
        val moodleConfig = MoodleConfig.of(context.provincia)
        val cookieManager = CookieManager(UriAwareCookieStore(), CookiePolicy.ACCEPT_ALL)
        val cookies = cookieHandover.consume(context.provincia.slug)
            .ifEmpty { cookieStore.load(context.provincia.slug) }
        cookieManager.addStoredCookies(cookies, moodleConfig.moodleHost)
        val sessionHttpClient = httpClient.withCookieManager(cookieManager)

        val moodleApiClient = MoodleApiClient(
            client = sessionHttpClient,
            config = moodleConfig,
            tokenRefresher = SessionTokenRefresher(
                provincia = context.provincia,
                config = moodleConfig,
                cookieManager = cookieManager,
                sessionClient = sessionHttpClient,
                credentialsRefresher = CasCredentialsTokenRefresher(
                    provincia = context.provincia,
                    credentialsStore = credentialsStore,
                    httpClient = httpClient,
                ),
                cookieStore = cookieStore,
            ),
            onTokenRefreshed = onTokenRefreshed,
            onInvalidToken = onInvalidToken,
            initialToken = context.wstoken,
        )

        return MoodleSession(
            user = context.user,
            cookieManager = cookieManager,
            client = sessionHttpClient,
            api = moodleApiClient,
        )
    }
}
