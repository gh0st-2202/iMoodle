package onion.gh0st.iMoodle.api.moodle.auth

import onion.gh0st.iMoodle.domain.model.auth.AuthException
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import onion.gh0st.iMoodle.domain.model.session.CasCredentials
import onion.gh0st.iMoodle.api.moodle.network.MoodleSession
import onion.gh0st.iMoodle.api.moodle.network.TokenRefresher
import onion.gh0st.iMoodle.domain.model.session.Provincia
import onion.gh0st.iMoodle.domain.repository.session.CredentialsStore

/**
 * Estrategia de refresco del token de Moodle basada en las
 * credenciales guardadas del usuario.
 *
 * ## Qué problema resuelve
 *
 * Los tokens de Moodle caducan al cabo de un tiempo. Cuando eso pasa, la
 * app tiene dos opciones:
 *
 * 1. **Molesta al usuario**: cerrar la sesión y mandarlo a la pantalla de
 *    login para que vuelva a escribir su contraseña.
 * 2. **Refresca el token sin que el usuario se entere**: usar las
 *    credenciales guardadas para pedir un token nuevo de forma
 *    transparente.
 *
 * Esta clase implementa la segunda, como **último recurso**:
 * [SessionTokenRefresher] intenta primero reutilizar las cookies del CAS
 * y solo acude aquí cuando esas cookies ya no sirven.
 *
 * ## Por qué es un último recurso
 *
 * Porque el login completo con usuario y contraseña crea una sesión
 * nueva en Moodle. Moodle lo interpreta como un inicio de sesión del
 * usuario y envía el aviso por correo. Por eso conviene agotar antes la
 * vía de las cookies.
 *
 * ## Manejo de errores
 *
 * - Si no hay credenciales guardadas, devuelve `null`.
 * - Si el CAS rechaza explícitamente las credenciales
 *   (`401`/`403`, `AuthException.LoginFailed`), borra las credenciales y
 *   devuelve `null` para no reintentar en bucle.
 * - Si el fallo es transitorio (timeout, sin conexión, 5xx…), **no**
 *   borra nada y propaga la excepción.
 *
 * @param provincia Provincia a la que pertenece la sesión actual.
 * @param credentialsStore Almacén cifrado de credenciales de la Junta.
 * @param httpClient Cliente HTTP base compartido por toda la app.
 */
class CasCredentialsTokenRefresher(
    private val provincia: Provincia,
    private val credentialsStore: CredentialsStore,
    private val httpClient: OkHttpClient,
) : TokenRefresher {

    /**
     * Obtiene un token nuevo usando las credenciales guardadas.
     *
     * @return El token, o `null` si no hay credenciales o han sido
     *   rechazadas.
     * @throws AuthException ante fallos transitorios de red o servidor.
     */
    override suspend fun refresh(): String? = loginWithStoredCredentials()?.wstoken

    /**
     * Ejecuta el login completo y devuelve la sesión recién creada.
     *
     * Se expone además de [refresh] para que [SessionTokenRefresher] pueda
     * copiar las cookies nuevas a la sesión viva y persistirlas. Así, tras
     * un login de emergencia, los siguientes refrescos vuelven a usar
     * cookies en lugar de repetir el login.
     *
     * @return La sesión nueva, o `null` si no hay credenciales o han sido
     *   rechazadas.
     * @throws AuthException ante fallos transitorios de red o servidor.
     */
    suspend fun loginWithStoredCredentials(): MoodleSession? {
        val credentials = credentialsStore.load() ?: return null

        return try {
            val moodleAuth = MoodleAuth.forProvincia(provincia, httpClient)
            moodleAuth.login(CasCredentials(credentials.username, credentials.password))
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: AuthException.LoginFailed) {
            credentialsStore.clear()
            null
        } catch (exception: AuthException) {
            throw exception
        } catch (exception: Exception) {
            throw AuthException.Network(exception)
        }
    }
}
