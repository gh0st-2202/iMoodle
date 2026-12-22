package onion.gh0st.iMoodle.api.pasen.network

import okhttp3.Interceptor
import okhttp3.Response

/**
 * Réplica del `InterceptorConnection` del APK oficial de iPasen.
 *
 * Su comportamiento exacto es:
 *
 * 1. **Siempre** añade `Accept-Charset: utf-8`.
 * 2. Si la ruta contiene `centronotificaciones`, no añade ni
 *    `Authorization` ni `User-Agent`.
 * 3. Si la ruta contiene `version` o `token`, añade `User-Agent` pero
 *    **no** `Authorization` (por eso el login y `token-libro-digital`
 *    van sin Bearer aunque haya sesión).
 * 4. En el resto de rutas añade `Authorization: Bearer <token>` si hay
 *    token guardado, y no añade `User-Agent`.
 * 5. Si la respuesta trae la cabecera `token-renew`, la guarda como
 *    nuevo token para las siguientes peticiones.
 *
 * No añade `Accept` ni `Content-Type` globales: cada petición decide
 * los suyos (JSON, formulario o imagen).
 *
 * @param userAgent Fuente del `User-Agent` con el formato del APK. Se
 *   consulta en cada petición que necesita la cabecera para que un
 *   cambio de versión se aplique sin recrear el cliente.
 * @param tokenStore Almacén del token vigente.
 * @param onTokenRenewed Callback opcional que recibe cada token
 *   renovado, para que la sesión de autenticación lo comparta.
 */
internal class PasenAuthInterceptor(
    private val userAgent: () -> String,
    private val tokenStore: PasenTokenStore,
    private val onTokenRenewed: (String) -> Unit = {},
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val path = request.url.encodedPath
        val builder = request.newBuilder()
            .header(HEADER_ACCEPT_CHARSET, UTF_8)

        when {
            path.contains(NOTIFICATIONS_PATH) -> {
                // Las notificaciones push no llevan ni token ni UA.
            }

            path.contains(VERSION_PATH) || path.contains(TOKEN_PATH) -> {
                builder.header(HEADER_USER_AGENT, userAgent())
            }

            else -> {
                val token = tokenStore.get()
                if (!token.isNullOrBlank()) {
                    builder.header(HEADER_AUTHORIZATION, "Bearer $token")
                }
            }
        }

        val response = chain.proceed(builder.build())
        response.header(HEADER_TOKEN_RENEW)?.let { renewedToken ->
            tokenStore.save(renewedToken)
            onTokenRenewed(renewedToken)
        }
        return response
    }

    private companion object {
        const val HEADER_ACCEPT_CHARSET = "Accept-Charset"
        const val HEADER_AUTHORIZATION = "Authorization"
        const val HEADER_USER_AGENT = "User-Agent"
        const val HEADER_TOKEN_RENEW = "token-renew"
        const val UTF_8 = "utf-8"
        const val NOTIFICATIONS_PATH = "centronotificaciones"
        const val VERSION_PATH = "version"
        const val TOKEN_PATH = "token"
    }
}
