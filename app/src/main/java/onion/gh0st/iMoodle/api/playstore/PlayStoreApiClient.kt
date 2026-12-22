package onion.gh0st.iMoodle.api.playstore

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import onion.gh0st.iMoodle.core.await

/**
 * Cliente de la ficha pública de Google Play.
 *
 * ## Qué hace
 *
 * Descarga el HTML de la ficha de una aplicación y extrae la versión
 * publicada. Se usa para conocer la última versión de iPasen sin
 * depender de una actualización de iMoodle.
 *
 * ## Qué no hace
 *
 * No descarga APKs ni consulta datos privados: solo lee la ficha
 * pública. Tampoco decide si esa versión sirve para la API de iPasen;
 * de eso se encarga [onion.gh0st.iMoodle.api.pasen.config.DefaultPasenUserAgentProvider],
 * que la valida contra Séneca antes de usarla en el `User-Agent`.
 *
 * @param httpClient Cliente HTTP compartido de la app.
 * @param baseUrl Dirección base de la tienda. En producción es
 *   [PlayStoreConfig.BASE_URL]; en tests se apunta a un `MockWebServer`.
 */
class PlayStoreApiClient(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = PlayStoreConfig.BASE_URL,
) {

    /**
     * Devuelve la última versión publicada de una aplicación.
     *
     * @param packageName Identificador de la aplicación. Por defecto,
     *   el de iPasen.
     * @return La versión con formato `X.Y.Z`.
     * @throws PlayStoreApiException si Google Play responde con un
     *   error HTTP o el HTML no contiene la versión.
     */
    suspend fun latestVersion(
        packageName: String = PlayStoreConfig.IPASEN_PACKAGE_NAME,
    ): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(PlayStoreConfig.detailsUrl(baseUrl, packageName))
            .header("User-Agent", PlayStoreConfig.BROWSER_USER_AGENT)
            .header("Accept-Language", PlayStoreConfig.ACCEPT_LANGUAGE)
            .get()
            .build()

        val html = httpClient.newCall(request).await().use { response ->
            if (!response.isSuccessful) {
                throw PlayStoreApiException(
                    "Google Play respondió HTTP ${response.code} al consultar la ficha",
                )
            }
            response.body?.string().orEmpty()
        }

        PlayStoreVersionParser.parse(html)
            ?: throw PlayStoreApiException(
                "No se pudo extraer la versión de la ficha de Google Play",
            )
    }
}
