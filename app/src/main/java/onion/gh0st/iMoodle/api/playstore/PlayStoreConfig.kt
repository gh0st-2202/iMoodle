package onion.gh0st.iMoodle.api.playstore

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Configuración de la consulta a Google Play.
 *
 * ## Para qué sirve
 *
 * iPasen se publica en Google Play y la versión cambia sin avisar. El
 * `User-Agent` de su API lleva esa versión (`iPasen/12.10.3(...)`), así
 * que si la app oficial sube de versión, iMoodle puede quedarse con un
 * valor antiguo. Esta configuración centraliza la ficha pública que se
 * consulta para descubrir la versión publicada.
 *
 * ## Por qué se lee la ficha web y no una API
 *
 * Google Play no ofrece una API pública para consultar la versión de
 * una app. La ficha HTML sí la incluye dentro de los bloques
 * `AF_initDataCallback`, serializada como `[[["12.10.3"]]]`. Es el
 * mismo método que usa `OTROS/iPasen/UltimaVersion/script.py`, pero
 * conviene saber que **depende del HTML de Google Play**: si cambian
 * esa estructura, habrá que actualizar [VERSION_PATTERN].
 *
 * ## Qué se envía
 *
 * Se usa un `User-Agent` de navegador de escritorio y `Accept-Language`
 * en español. Con un `User-Agent` de Android, Google Play puede
 * devolver una página distinta (o redirigir a la tienda) y el patrón de
 * versión no aparecer.
 */
object PlayStoreConfig {

    /** Dirección base de la tienda. */
    const val BASE_URL = "https://play.google.com"

    /** Ruta de la ficha pública de una aplicación. */
    const val DETAILS_PATH = "/store/apps/details"

    /** Paquete oficial de iPasen en Google Play. */
    const val IPASEN_PACKAGE_NAME = "juntadeandalucia.ced.pasen"

    /** Idioma de la ficha (`hl`). */
    const val LANGUAGE = "es"

    /** País de la ficha (`gl`). */
    const val COUNTRY = "ES"

    /** `Accept-Language` que se envía a Google Play. */
    const val ACCEPT_LANGUAGE = "es-ES,es;q=0.9"

    /**
     * `User-Agent` de navegador de escritorio.
     *
     * Es el mismo que usa el script de referencia. Google Play sirve
     * la ficha completa (con los bloques de datos) a un navegador
     * normal; con otros agentes puede devolver una versión reducida.
     */
    const val BROWSER_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/131.0.0.0 Safari/537.36"

    /**
     * Patrón con el que Google Play serializa la versión publicada.
     *
     * En los bloques `AF_initDataCallback` aparece como
     * `[[["12.10.3"]]]`. Se exigen tres componentes numéricos porque
     * es el formato que usa iPasen y evita confundirlo con otras
     * cadenas de la ficha.
     */
    val VERSION_PATTERN = Regex("""\[\[\["(\d+\.\d+\.\d+)"\]\]""")

    /**
     * Construye la URL de la ficha de una aplicación.
     *
     * @param baseUrl Dirección base de la tienda. Se puede cambiar en
     *   los tests para apuntar a un `MockWebServer`.
     * @param packageName Identificador de la aplicación.
     * @return URL completa de la ficha, con idioma y país.
     */
    fun detailsUrl(
        baseUrl: String = BASE_URL,
        packageName: String = IPASEN_PACKAGE_NAME,
    ): HttpUrl = (baseUrl.trimEnd('/') + DETAILS_PATH).toHttpUrl().newBuilder()
        .addQueryParameter("id", packageName)
        .addQueryParameter("hl", LANGUAGE)
        .addQueryParameter("gl", COUNTRY)
        .build()
}
