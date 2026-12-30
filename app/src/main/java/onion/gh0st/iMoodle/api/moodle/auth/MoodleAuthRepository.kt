package onion.gh0st.iMoodle.api.moodle.auth

import onion.gh0st.iMoodle.domain.model.auth.AuthException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import onion.gh0st.iMoodle.core.Defaults
import onion.gh0st.iMoodle.core.await
import onion.gh0st.iMoodle.domain.model.session.CasCredentials
import onion.gh0st.iMoodle.api.moodle.config.MoodleConfig
import onion.gh0st.iMoodle.api.moodle.network.hasInvalidTokenError
import onion.gh0st.iMoodle.domain.model.session.JuntaCredentials
import onion.gh0st.iMoodle.domain.model.session.Provincia
import onion.gh0st.iMoodle.domain.model.session.SessionContext
import onion.gh0st.iMoodle.domain.model.session.StoredSession
import onion.gh0st.iMoodle.domain.repository.session.AuthRepository
import onion.gh0st.iMoodle.domain.repository.session.CredentialsStore
import onion.gh0st.iMoodle.domain.repository.session.TokenStore
import java.io.IOException
import java.net.CookieManager
import java.net.CookiePolicy
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementación real de [AuthRepository]: la clase que hace el
 * trabajo de autenticar al usuario y de recuperar sesiones guardadas.
 *
 * ## Qué papel juega dentro de la app
 *
 * Esta clase es la "puerta de entrada" a la autenticación. Cuando el
 * usuario pulsa "Iniciar sesión" en la pantalla de login, la petición
 * llega hasta aquí, que se encarga de:
 *
 * 1. Coordinar el login contra el CAS y Moodle.
 * 2. Guardar la sesión resultante en disco (de forma cifrada).
 * 3. Guardar las credenciales del usuario (también cifradas) para
 *    poder refrescar tokens en el futuro sin molestar al usuario.
 * 4. Al arrancar la app, intentar recuperar la última sesión guardada
 *    para que el usuario no tenga que volver a escribir la contraseña
 *    cada vez que abre la app.
 *
 * ## Qué NO hace
 *
 * - **No gestiona el ciclo de vida de la sesión en memoria**. Eso es
 *   trabajo de `DefaultSessionRepository`, que envuelve a esta clase
 *   y mantiene el estado reactivo (`StateFlow`) para la UI.
 * - **No habla con la API REST de Moodle** para pedir cursos o tareas.
 *   Solo obtiene el token inicial. Las llamadas a la API las hacen
 *   los repositorios de `api/moodle/repository/`.
 * - **No decide cuándo hay que refrescar el token**. Esa decisión la
 *   toma `MoodleApiClient`, que llama a `SessionTokenRefresher` cuando
 *   una petición falla por token caducado.
 *
 * ## Separación de responsabilidades
 *
 * La clase delega el flujo CAS + token de Moodle en `MoodleAuth`, que
 * es la que conoce los detalles de cada protocolo. Aquí solo nos
 * preocupamos de la **orquestación**: leer/escribir en los almacenes
 * cifrados, decidir qué hacer cuando el token de una sesión guardada
 * ya no vale, etc.
 *
 * @param tokenStore Almacén cifrado de sesiones (provincia + usuario +
 *   token). Permite recuperar la sesión de la última vez que el
 *   usuario entró.
 * @param credentialsStore Almacén cifrado de credenciales de la
 *   Junta. Se usa para el refresco silencioso de tokens y para
 *   Pasen, que necesita volver a autenticarse cada 30 minutos.
 * @param cookieHandover Puente en memoria con las cookies del último
 *   login, para construirlas sin volver a leer el almacén.
 * @param cookieStore Almacén cifrado de cookies del CAS. Permite
 *   refrescar el token tras reiniciar el proceso sin repetir el login
 *   completo.
 * @param httpClient Cliente HTTP base compartido por toda la app.
 *   Se clona internamente para cada operación que lo necesite, de
 *   forma que todas las peticiones comparten el mismo pool de
 *   conexiones y no se abren sockets de más.
 */
@Singleton
class MoodleAuthRepository @Inject constructor(
    private val tokenStore: TokenStore,
    private val credentialsStore: CredentialsStore,
    private val httpClient: OkHttpClient,
    private val cookieHandover: AuthCookieHandover,
    private val cookieStore: CasCookieStore,
) : AuthRepository {

    /**
     * Realiza el login completo contra la Junta (CAS + Moodle) y
     * persiste la sesión resultante.
     *
     * ## Qué hace paso a paso
     *
     * 1. Construye un `MoodleAuth` configurado para la provincia del
     *    usuario, con los callbacks de refresco de token ya
     *    conectados.
     * 2. Ejecuta el login CAS + Moodle. Si falla, la excepción sube
     *    tal cual (el `LoginViewModel` la traducirá a un mensaje).
     * 3. Construye un `SessionContext` puro (sin infraestructura) con
     *    la provincia, el usuario y el token.
     * 4. Guarda ese `SessionContext` en el almacén cifrado para poder
     *    recuperarlo en el próximo arranque.
     * 5. Guarda las cookies del CAS de forma cifrada y las deja
     *    pendientes para la sesión viva. Son lo que permite refrescar
     *    el token sin repetir el login completo.
     * 6. **Además**, guarda las credenciales del usuario (usuario y
     *    contraseña de la Junta) en `EncryptedCredentialsStore`. Esto
     *    es lo que permite que, más adelante, la app pueda pedir un
     *    token nuevo sin que el usuario tenga que volver a escribir la
     *    contraseña, como último recurso si las cookies caducan.
     *
     * ## Qué devuelve
     *
     * Un `SessionContext` con los datos puros de la sesión. La sesión
     * "viva" (con el cliente HTTP y las cookies) la reconstruye
     * `DefaultSessionRepository` a partir de este objeto cuando haga
     * falta.
     *
     * ## Manejo de errores
     *
     * - Si el login CAS falla, la excepción se propaga sin tocar los
     *   almacenes (no tiene sentido guardar una sesión incompleta).
     * - Si el login va bien pero algo falla al guardar, la excepción
     *   también se propaga. El llamador (el ViewModel) tratará el
     *   fallo como un error de login.
     *
     * @param provincia Provincia contra la que autenticarse. Cada
     *   provincia tiene su propia instancia de Moodle y su propia URL
     *   de servicio para el CAS.
     * @param credentials Credenciales del usuario.
     * @param onTokenRefreshed Callback que se invoca cuando Moodle
     *   emite un token nuevo de forma transparente (por ejemplo, tras
     *   un refresco silencioso). El `DefaultSessionRepository` lo usa
     *   para mantener sincronizado el token que ve la UI.
     * @param onInvalidToken Callback que se invoca cuando el token ha
     *   caducado y no se ha podido refrescar. El repositorio lo usa
     *   para forzar el cierre de sesión.
     * @return El `SessionContext` con los datos puros de la sesión
     *   autenticada.
     * @throws AuthException si el login falla por cualquier motivo.
     */
    override suspend fun login(
        provincia: Provincia,
        credentials: CasCredentials,
        onTokenRefreshed: suspend (String) -> Unit,
        onInvalidToken: suspend () -> Unit,
    ): SessionContext {
        val moodleAuth = MoodleAuth.forProvincia(
            provincia = provincia,
            baseClient = httpClient,
            onTokenRefreshed = onTokenRefreshed,
            onInvalidToken = onInvalidToken,
        )
        val moodleSession = moodleAuth.login(credentials)

        /*
         * El `SessionContext` es puro (no puede llevar cookies), pero la
         * sesión viva que construirá `MoodleSessionFactory` sí las
         * necesita: sin este puente en memoria el WebView nacería sin
         * cookies y Moodle lo mandaría al login justo después del
         * primer login de la app.
         *
         * Además se persisten cifradas: así, tras reiniciar el proceso,
         * la app puede refrescar el token con `launch.php` en lugar de
         * repetir el login completo (que Moodle notifica por correo).
         */
        val cookies = moodleSession.cookieManager.toStoredCasCookies()
        cookieStore.save(provincia.slug, cookies)
        cookieHandover.store(provincia.slug, cookies)

        val sessionContext = SessionContext(
            provincia = provincia,
            user = moodleSession.user,
            wstoken = moodleSession.wstoken,
        )
        tokenStore.save(sessionContext.toStoredSession())
        credentialsStore.save(JuntaCredentials(credentials.user, credentials.password))
        return sessionContext
    }

    /**
     * Intenta recuperar la sesión guardada más reciente.
     *
     * ## Qué hace paso a paso
     *
     * 1. Pide al almacén la sesión guardada más reciente (la que tiene
     *    `lastUsedAt` más alto, es decir, la que se usó por última
     *    vez en este dispositivo).
     * 2. Si no hay ninguna, devuelve `null` (no es un error, es el
     *    caso normal del primer arranque).
     * 3. Comprueba si el token de esa sesión sigue siendo válido
     *    haciendo una petición ligera a Moodle (`core_webservice_get_site_info`).
     * 4. Según el resultado de esa comprobación:
     *    - **Token válido**: reconstruye el `SessionContext` y lo
     *      devuelve. El usuario entra directamente sin escribir la
     *      contraseña.
     *    - **Token inválido**: intenta refrescarlo primero con las
     *      cookies guardadas del CAS y, solo si ya no sirven, con las
     *      credenciales. Si el refresco funciona, guarda el token nuevo
     *      y devuelve la sesión; si no, borra la sesión y las cookies y
     *      devuelve `null` (la app mostrará el login).
     *    - **No se puede comprobar (sin red, timeout, servidor
     *      caído)**: **no** se borra la sesión. Se devuelve igualmente
     *      el `SessionContext`, asumiendo que el token puede seguir
     *      siendo válido. Así el usuario puede acceder a los datos
     *      cacheados en local aunque no tenga conexión.
     *
     * ## Por qué se intenta refrescar antes de borrar
     *
     * Porque el token de Moodle caduca normalmente a los pocos
     * minutos, y las cookies del CAS (y las credenciales, como último
     * recurso) están guardadas precisamente para renovarlo sin pedir la
     * contraseña. Borrar el token nada más detectarlo invalidado
     * obligaría a un login manual en cada arranque, que es justo lo que
     * `SessionTokenRefresher` evita.
     *
     * @return El `SessionContext` recuperado, o `null` si no hay
     *   ninguna sesión guardada válida.
     */
    override suspend fun tryAutoLogin(): SessionContext? {
        val storedSession = tokenStore.mostRecent() ?: return null
        val provincia = Provincia.fromSlug(storedSession.provinciaSlug) ?: return null

        return when (checkTokenValidity(storedSession)) {
            TokenValidity.Invalid -> recoverInvalidToken(storedSession, provincia)
            TokenValidity.Valid, TokenValidity.Unknown -> storedSession.toSessionContext(provincia)
        }
    }

    /**
     * Intenta recuperar una sesión guardada cuyo token Moodle ha
     * rechazado.
     *
     * ## Pasos
     *
     * 1. Recupera las cookies persistidas de la provincia y monta con
     *    ellas un tarro y un cliente temporales.
     * 2. Pide un token nuevo con `SessionTokenRefresher`: primero con
     *    `launch.php` (reutilizando la sesión del CAS) y, solo si esas
     *    cookies ya no valen, con las credenciales guardadas.
     * 3. Si lo consigue, actualiza la sesión guardada y la devuelve. El
     *    refresco deja las cookies actualizadas en `CasCookieStore` para
     *    el siguiente arranque.
     * 4. Si el refresco devuelve `null` (sin cookies y sin credenciales,
     *    o credenciales rechazadas), borra la sesión y las cookies y
     *    devuelve `null`.
     * 5. Si el refresco falla por un problema transitorio, devuelve la
     *    sesión con el token antiguo para conservar el acceso offline.
     *    La próxima petición lo intentará otra vez.
     *
     * ## Por qué no siempre con credenciales
     *
     * Un login completo con usuario y contraseña crea una sesión nueva
     * en Moodle, que avisa al usuario por correo. Las cookies del CAS
     * permiten obtener el token sin ese login, así que se agotan antes.
     *
     * @param storedSession Sesión guardada con el token rechazado.
     * @param provincia Provincia ya resuelta.
     * @return La sesión recuperada o `null` si ya no sirve.
     */
    private suspend fun recoverInvalidToken(
        storedSession: StoredSession,
        provincia: Provincia,
    ): SessionContext? {
        val moodleConfig = MoodleConfig.of(provincia)
        val cookieManager = CookieManager(UriAwareCookieStore(), CookiePolicy.ACCEPT_ALL)
        cookieManager.addStoredCookies(
            cookies = cookieStore.load(provincia.slug),
            defaultHost = moodleConfig.moodleHost,
        )

        val refresher = SessionTokenRefresher(
            provincia = provincia,
            config = moodleConfig,
            cookieManager = cookieManager,
            sessionClient = httpClient.withCookieManager(cookieManager),
            credentialsRefresher = CasCredentialsTokenRefresher(
                provincia = provincia,
                credentialsStore = credentialsStore,
                httpClient = httpClient,
            ),
            cookieStore = cookieStore,
        )

        val refreshedToken = try {
            refresher.refresh()
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: AuthException) {
            /*
             * Fallo transitorio: no se borra nada. Se devuelve la
             * sesión con el token antiguo para que la app pueda
             * arrancar con datos cacheados; el refresco se reintentará
             * en la siguiente petición.
             */
            return storedSession.toSessionContext(provincia)
        }

        if (refreshedToken == null) {
            tokenStore.clear(storedSession.provinciaSlug)
            cookieStore.clear(storedSession.provinciaSlug)
            return null
        }

        tokenStore.save(
            storedSession.copy(
                wstoken = refreshedToken,
                lastUsedAt = System.currentTimeMillis(),
            ),
        )
        return storedSession.copy(wstoken = refreshedToken).toSessionContext(provincia)
    }

    /**
     * Construye el `SessionContext` de dominio desde una sesión
     * guardada.
     *
     * @param provincia Provincia de la sesión.
     * @return El contexto listo para `DefaultSessionRepository`.
     */
    private fun StoredSession.toSessionContext(provincia: Provincia) = SessionContext(
        provincia = provincia,
        user = user,
        wstoken = wstoken,
        userId = userId,
    )

    /**
     * Borra la sesión guardada de una provincia.
     *
     * ## Cuándo se llama
     *
     * Cuando el usuario pulsa "Cerrar sesión" explícitamente. No borra
     * las credenciales guardadas (eso lo hace
     * `DefaultSessionRepository`, que tiene acceso a ambos almacenes).
     * Solo borra la sesión de Moodle y las cookies del CAS, que también
     * son credenciales de acceso.
     *
     * @param provincia Provincia cuya sesión hay que olvidar.
     */
    override suspend fun logout(provincia: Provincia) {
        cookieHandover.clear()
        cookieStore.clear(provincia.slug)
        tokenStore.clear(provincia.slug)
    }

    // --- Métodos internos ---

    /**
     * Convierte un `SessionContext` de dominio en el objeto que se
     * guarda en disco.
     *
     * ## Qué añade
     *
     * El `SessionContext` no tiene campo `lastUsedAt` porque es un
     * concepto de persistencia (sirve para ordenar las sesiones y
     * elegir la más reciente). Aquí lo añadimos con el timestamp
     * actual.
     *
     * @receiver El `SessionContext` a convertir.
     * @return El `StoredSession` listo para guardar.
     */
    private fun SessionContext.toStoredSession() = StoredSession(
        provinciaSlug = provincia.slug,
        user = user,
        wstoken = wstoken,
        lastUsedAt = System.currentTimeMillis(),
    )

    /**
     * Comprueba si el token de una sesión guardada sigue siendo
     * válido haciendo una petición de prueba a Moodle.
     *
     * ## Por qué en un hilo aparte
     *
     * La petición HTTP puede tardar varios segundos. Hacerla en el
     * hilo principal congelaría la interfaz, así que se ejecuta en
     * `Dispatchers.IO`.
     *
     * ## Manejo de errores
     *
     * - Si la petición va bien y Moodle responde "token inválido",
     *   devuelve `Invalid`.
     * - Si la petición va bien y Moodle acepta el token, devuelve
     *   `Valid`.
     * - Si Moodle responde `401`/`403`, devuelve `Invalid`: el servidor
     *   ha rechazado explícitamente el token.
     * - Si la petición falla por cualquier otro motivo (red, timeout,
     *   5xx), devuelve `Unknown`. **No** se propaga la excepción: el
     *   llamador prefiere asumir que el token puede valer antes que
     *   molestar al usuario pidiéndole la contraseña otra vez.
     * - Si la corrutina se cancela, la excepción de cancelación se
     *   propaga (es lo correcto en corrutinas).
     *
     * @param storedSession Sesión guardada cuyo token hay que probar.
     * @return El resultado de la comprobación.
     */
    private suspend fun checkTokenValidity(storedSession: StoredSession): TokenValidity =
        withContext(Dispatchers.IO) {
            try {
                if (isTokenAcceptedByMoodle(storedSession)) {
                    TokenValidity.Valid
                } else {
                    TokenValidity.Invalid
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: AuthException.InvalidToken) {
                TokenValidity.Invalid
            } catch (exception: Exception) {
                TokenValidity.Unknown
            }
        }

    /**
     * Resultado de comprobar la validez de un token guardado.
     *
     * - **Valid**: Moodle ha aceptado el token.
     * - **Invalid**: Moodle ha respondido que el token ya no vale.
     * - **Unknown**: no se ha podido comprobar (sin red, timeout,
     *   error del servidor). Se asume que puede seguir valiendo.
     */
    private enum class TokenValidity { Valid, Invalid, Unknown }

    /**
     * Hace una petición ligera a Moodle para comprobar si el token
     * sigue siendo aceptado.
     *
     * ## Qué petición se hace
     *
     * `core_webservice_get_site_info` es una función de Moodle que
     * devuelve información básica del sitio. Es muy barata (no
     * descarga datos del usuario) y sirve perfectamente como "ping"
     * autenticado: si el token es válido, responde con un JSON
     * normal; si no, responde con un JSON de error que contiene la
     * palabra `invalidtoken`.
     *
     * @param storedSession Sesión guardada cuyo token hay que probar.
     * @return `true` si Moodle acepta el token; `false` si lo rechaza.
     */
    private suspend fun isTokenAcceptedByMoodle(storedSession: StoredSession): Boolean =
        !fetchSiteInfo(storedSession).hasInvalidTokenError()

    /**
     * Ejecuta la petición de comprobación contra Moodle.
     *
     * ## Por qué usa `await()` y no `execute()`
     *
     * `await()` suspende la corrutina en lugar de bloquear un hilo y,
     * sobre todo, **cancela la petición HTTP** si la corrutina se
     * cancela (por ejemplo, si el usuario cierra la app durante el
     * arranque). `execute()` seguiría bloqueando un hilo de E/S hasta
     * que acabase el timeout.
     *
     * ## Errores HTTP
     *
     * Antes se devolvía el cuerpo **fuera cual fuera** el código HTTP.
     * Eso hacía que una página de error `500` (que no contiene
     * `invalidtoken`) se interpretara como "token válido". Ahora:
     *
     * - `5xx` lanza [AuthException.ServerError], que el llamador
     *   convierte en `Unknown` (no se borra la sesión).
     * - `401`/`403` lanzan [AuthException.InvalidToken], porque el
     *   servidor ha rechazado el token de forma explícita.
     * - Cualquier otro código no exitoso lanza
     *   [AuthException.Network] con el código en el mensaje, también
     *   tratado como `Unknown`.
     *
     * @param storedSession Sesión guardada cuyo token hay que probar.
     * @return El cuerpo de la respuesta (JSON) como cadena.
     * @throws AuthException.ServerError si el servidor responde 5xx.
     * @throws AuthException.InvalidToken si responde 401/403.
     * @throws AuthException.Network si responde otro código no exitoso.
     */
    private suspend fun fetchSiteInfo(storedSession: StoredSession): String =
        httpClient.newCall(buildSiteInfoRequest(storedSession)).await().use { response ->
            when {
                response.code in 500..599 -> throw AuthException.ServerError(response.code)
                response.code == 401 || response.code == 403 -> throw AuthException.InvalidToken()
                !response.isSuccessful -> throw AuthException.Network(
                    IOException("HTTP ${response.code} al comprobar el token"),
                )
                else -> response.body?.string().orEmpty()
            }
        }

    /**
     * Construye la petición `core_webservice_get_site_info` para una
     * sesión guardada.
     *
     * ## Cómo se construye
     *
     * La petición es un `POST` al endpoint REST de Moodle con tres
     * parámetros en el cuerpo (`application/x-www-form-urlencoded`):
     *
     * 1. `wstoken`: el token que hay que probar.
     * 2. `wsfunction`: `core_webservice_get_site_info`.
     * 3. `moodlewsrestformat`: `json`, que es el formato que sabe leer
     *    el llamador.
     *
     * El token y los parámetros nunca se añaden a la URL.
     *
     * @param storedSession Sesión guardada con la provincia y el token.
     * @return La petición completa, lista para enviar.
     */
    private fun buildSiteInfoRequest(storedSession: StoredSession): Request {
        val moodleBase = MoodleConfig(provinciaSlug = storedSession.provinciaSlug).moodleBase
        val body = FormBody.Builder()
            .add("wstoken", storedSession.wstoken)
            .add("wsfunction", "core_webservice_get_site_info")
            .add("moodlewsrestformat", "json")
            .build()
        return Request.Builder()
            .url("$moodleBase/webservice/rest/server.php")
            .header("User-Agent", Defaults.USER_AGENT)
            .post(body)
            .build()
    }
}