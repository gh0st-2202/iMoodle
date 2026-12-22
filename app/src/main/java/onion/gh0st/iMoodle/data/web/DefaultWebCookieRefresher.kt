package onion.gh0st.iMoodle.data.web

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import onion.gh0st.iMoodle.api.moodle.auth.CasCookieStore
import onion.gh0st.iMoodle.api.moodle.auth.MoodleAuth
import onion.gh0st.iMoodle.api.moodle.auth.MoodleSessionProvider
import onion.gh0st.iMoodle.api.moodle.auth.replaceCookies
import onion.gh0st.iMoodle.api.moodle.auth.toStoredCasCookies
import onion.gh0st.iMoodle.api.moodle.network.MoodleSession
import onion.gh0st.iMoodle.core.Logging
import onion.gh0st.iMoodle.core.runCatchingCancellable
import onion.gh0st.iMoodle.domain.model.session.CasCredentials
import onion.gh0st.iMoodle.domain.repository.session.CredentialsStore
import onion.gh0st.iMoodle.domain.repository.session.SessionRepository
import onion.gh0st.iMoodle.domain.repository.web.WebCookieRefresher
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Renueva únicamente las cookies web de la sesión activa.
 *
 * ## Por qué no llama a `SessionRepository.login()`
 *
 * Relanzar un login completo recrearía el `OkHttpClient`, volvería a
 * pedir `core_webservice_get_site_info` y, sobre todo, reemplazaría la
 * sesión viva mientras el resto de la app está haciendo peticiones
 * REST. Aquí solo se autentica de nuevo contra CAS y se copian las
 * cookies frescas al `CookieManager` que ya usa la sesión.
 *
 * ## Cuándo se evita el login
 *
 * Mientras la sesión tenga una cookie `MoodleSession` no caducada, se
 * reutiliza directamente. **No** hay un temporizador que la renueve cada
 * X minutos: cada login completo crea una sesión nueva en Moodle y este
 * avisa al usuario por correo («nuevo inicio de sesión»). Si la cookie
 * ha dejado de valer en el servidor, el `WebView` acabará en
 * `/login/index.php` y entonces se pedirá un refresco con `force = true`.
 *
 * Un `Mutex` serializa los refrescos para que dos pantallas no repitan el
 * login a la vez.
 *
 * ## Persistencia
 *
 * Las cookies recién obtenidas se guardan cifradas en [CasCookieStore].
 * Así el siguiente arranque en frío las recupera y no necesita repetir
 * el login.
 *
 * @param sessionRepository Fuente de la provincia de la sesión activa.
 * @param moodleSessionProvider Sesión viva cuyo `CookieManager` se
 *   actualiza.
 * @param credentialsStore Credenciales cifradas para repetir el login.
 * @param httpClient Cliente base compartido; `MoodleAuth` lo clona.
 * @param cookieStore Almacén cifrado donde se persisten las cookies
 *   renovadas para los siguientes arranques.
 */
@Singleton
class DefaultWebCookieRefresher @Inject constructor(
    private val sessionRepository: SessionRepository,
    private val moodleSessionProvider: MoodleSessionProvider,
    private val credentialsStore: CredentialsStore,
    private val httpClient: OkHttpClient,
    private val cookieStore: CasCookieStore,
) : WebCookieRefresher {

    /** Evita refrescos CAS simultáneos. */
    private val refreshMutex = Mutex()

    override suspend fun refresh(force: Boolean): Boolean = refreshMutex.withLock {
        val activeSession = sessionRepository.session.value ?: return@withLock false
        val moodleSession = moodleSessionProvider.currentSession() ?: return@withLock false

        if (!force && hasValidWebCookies(moodleSession)) {
            return@withLock true
        }

        val credentials = credentialsStore.load() ?: return@withLock false

        withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val freshSession = MoodleAuth.forProvincia(
                    provincia = activeSession.context.provincia,
                    baseClient = httpClient,
                    onTokenRefreshed = {},
                    onInvalidToken = {},
                ).login(CasCredentials(credentials.username, credentials.password))

                val freshCookies = freshSession.cookieManager.toStoredCasCookies()
                moodleSession.cookieManager.replaceCookies(
                    cookies = freshCookies,
                    defaultHost = moodleSession.api.config.moodleHost,
                )
                cookieStore.save(activeSession.context.provincia.slug, freshCookies)
                true
            }.onFailure { error ->
                Logging.logError("DefaultWebCookieRefresher", "refresh", error)
            }.getOrDefault(false)
        }
    }

    /**
     * `true` si la sesión tiene una cookie `MoodleSession` vigente.
     *
     * @param moodleSession Sesión viva que se está comprobando.
     * @return `true` si se puede usar para el `WebView` sin login.
     */
    private fun hasValidWebCookies(moodleSession: MoodleSession): Boolean =
        moodleSession.cookieManager.cookieStore.cookies.any { cookie ->
            cookie.name.startsWith(MOODLE_SESSION_COOKIE_PREFIX, ignoreCase = true) &&
                !cookie.hasExpired()
        }

    private companion object {
        /** Prefijo de la cookie que demuestra la sesión de Moodle. */
        const val MOODLE_SESSION_COOKIE_PREFIX = "MoodleSession"
    }
}
