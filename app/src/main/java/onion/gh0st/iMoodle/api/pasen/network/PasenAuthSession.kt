package onion.gh0st.iMoodle.api.pasen.network

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import onion.gh0st.iMoodle.domain.model.pasen.PasenTwoFactorChallenge
import onion.gh0st.iMoodle.domain.model.session.JuntaCredentials
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Estado de autenticación vivo de iPasen.
 *
 * ## Qué guarda
 *
 * - El **token de acceso** y su fecha de caducidad, para no repetir el
 *   login en cada petición.
 * - Las **credenciales** de la última sesión, necesarias para completar
 *   un doble factor que llegue en una petición de datos.
 * - El **desafío pendiente** (`twoFactorAuthToken`, `sendTo` y las
 *   credenciales con las que se inició el login).
 *
 * ## Por qué es singleton
 *
 * Porque el cliente HTTP de iPasen es único en la app. Todos los
 * repositorios de horario, notas, faltas, actividades y perfil comparten
 * el mismo token: si uno completa el doble factor, los demás se
 * benefician sin volver a pedir el código.
 *
 * ## Concurrencia
 *
 * El login se serializa con [withLoginLock] para que dos pantallas que
 * arrancan a la vez no lancen dos logins (y dos SMS) en paralelo. El
 * resto de operaciones sobre el estado son métodos `@Synchronized`
 * porque el interceptor de OkHttp los toca desde hilos de red.
 *
 * ## Ciclo de vida
 *
 * Se vacía al cerrar sesión desde `DefaultSessionRepository`. Si no se
 * hiciera, el token de un usuario podría reutilizarse al entrar con otra
 * cuenta en el mismo proceso.
 */
@Singleton
class PasenAuthSession @Inject constructor() {

    /** Cerrojo que serializa los logins completos. */
    private val loginMutex = Mutex()

    private var accessToken: String? = null
    private var expiresAtMillis: Long = 0L
    private var credentials: JuntaCredentials? = null
    private var pending: PasenPendingTwoFactor? = null

    /**
     * Ejecuta un bloque de login en exclusiva.
     *
     * @param block Trabajo a ejecutar.
     * @return El resultado del bloque.
     */
    suspend fun <T> withLoginLock(block: suspend () -> T): T =
        loginMutex.withLock { block() }

    /**
     * Devuelve el token si sigue vigente.
     *
     * @param now Instante actual en milisegundos; se inyecta en los
     *   tests para no depender del reloj.
     * @return El token vigente, o `null` si no hay o ha caducado.
     */
    @Synchronized
    fun validToken(now: Long = System.currentTimeMillis()): String? =
        accessToken?.takeIf { now < expiresAtMillis }

    /**
     * Guarda el token recién obtenido y calcula su caducidad.
     *
     * @param token Token de acceso.
     * @param expiresInSeconds Segundos de validez que devolvió iPasen.
     */
    @Synchronized
    fun saveToken(token: String, expiresInSeconds: Long) {
        accessToken = token
        val ttlMillis = (expiresInSeconds.takeIf { it > 0 } ?: DEFAULT_TTL_SECONDS) * 1000L
        expiresAtMillis = System.currentTimeMillis() + ttlMillis - EXPIRY_MARGIN_MILLIS
    }

    /**
     * Actualiza el token cuando iPasen envía `token-renew`.
     *
     * La cabecera no trae caducidad, así que se asume la duración
     * habitual del token del APK.
     *
     * @param token Token renovado.
     */
    @Synchronized
    fun renewToken(token: String) {
        accessToken = token
        expiresAtMillis = System.currentTimeMillis() +
            DEFAULT_TTL_SECONDS * 1000L - EXPIRY_MARGIN_MILLIS
    }

    /**
     * Marca el token como inválido sin borrar las credenciales.
     *
     * Se usa cuando una petición de datos responde `401`: el siguiente
     * login pedirá un token nuevo.
     */
    @Synchronized
    fun invalidateToken() {
        accessToken = null
        expiresAtMillis = 0L
    }

    /**
     * Recuerda las credenciales de la sesión actual.
     *
     * @param value Credenciales de la Junta.
     */
    @Synchronized
    fun rememberCredentials(value: JuntaCredentials) {
        credentials = value
    }

    /**
     * Devuelve las credenciales de la sesión actual.
     *
     * @return Las credenciales, o `null` si aún no se ha hecho login.
     */
    @Synchronized
    fun currentCredentials(): JuntaCredentials? = credentials

    /**
     * Guarda un desafío de doble factor.
     *
     * Invalida el token actual: hasta que el usuario introduzca el
     * código, las peticiones de datos no deben seguir usando una sesión
     * que iPasen considera incompleta.
     *
     * @param token Token temporal devuelto por iPasen.
     * @param sendTo Destino enmascarado del código.
     */
    @Synchronized
    fun saveChallenge(token: String, sendTo: String?) {
        val currentCredentials = credentials ?: return
        pending = PasenPendingTwoFactor(
            token = token,
            sendTo = sendTo,
            credentials = currentCredentials,
        )
        accessToken = null
        expiresAtMillis = 0L
    }

    /**
     * Devuelve el desafío pendiente con los datos internos necesarios
     * para completarlo.
     *
     * @return El desafío pendiente, o `null`.
     */
    @Synchronized
    fun pendingTwoFactor(): PasenPendingTwoFactor? = pending

    /**
     * Devuelve la parte pública del desafío pendiente.
     *
     * @return El desafío para la UI, o `null`.
     */
    @Synchronized
    fun challenge(): PasenTwoFactorChallenge? = pending?.let { current ->
        PasenTwoFactorChallenge(sendTo = current.sendTo)
    }

    /** Descarta el desafío pendiente. */
    @Synchronized
    fun clearChallenge() {
        pending = null
    }

    /** Vacía todo el estado de autenticación (logout). */
    @Synchronized
    fun clear() {
        accessToken = null
        expiresAtMillis = 0L
        credentials = null
        pending = null
    }

    companion object {
        /** Duración típica del token del APK, en segundos. */
        const val DEFAULT_TTL_SECONDS = 1_799L

        /** Margen de seguridad para no usar un token a punto de caducar. */
        private const val EXPIRY_MARGIN_MILLIS = 30_000L
    }
}

/**
 * Desafío de doble factor con los datos internos que no salen a la UI.
 *
 * @property token Token temporal devuelto por iPasen.
 * @property sendTo Destino enmascarado del código.
 * @property credentials Credenciales con las que se inició el login.
 */
data class PasenPendingTwoFactor(
    val token: String,
    val sendTo: String?,
    val credentials: JuntaCredentials,
)
