package onion.gh0st.iMoodle.api.pasen.config

/**
 * Configuración de los endpoints de la API de Pasen.
 *
 * ## Qué es Pasen
 *
 * Pasen (o iPasen) es la aplicación oficial de la Junta de Andalucía
 * para que las familias y el alumnado consulten información
 * académica: horario, calificaciones, faltas de asistencia,
 * comunicaciones del centro, etc. La app oficial funciona mediante
 * una API privada que la Junta no documenta públicamente.
 *
 * ## De dónde salen estos valores
 *
 * Los valores de esta clase se han obtenido de las constantes
 * `BuildConfig` y del código del APK oficial de iPasen 12.10.3
 * (`VERSION_CODE=1210608`). No están documentados por la Junta y
 * podrían cambiar sin previo aviso. Están centralizados aquí para
 * que, si algún día cambian, solo haya que tocar este fichero.
 *
 * ## Cabeceras
 *
 * El APK no usa un `Accept` ni un `Content-Type` globales:
 *
 * - **`OAUTH_CONTENT_TYPE`**: formulario del login.
 * - **`API_CONTENT_TYPE`**: JSON en cuerpos de petición.
 * - **`IMAGE_CONTENT_TYPE`**: `Accept` de la foto del alumno.
 * - **`ACCEPT_CHARSET`**: lo añade siempre el interceptor.
 * - **`USER_AGENT`**: lo construye [userAgent] con los datos reales
 *   del dispositivo y solo lo envía en rutas que contienen `version`
 *   o `token`.
 *
 * ## Cuándo no tocar esto
 *
 * No cambiar los valores salvo que se sepa exactamente lo que se está
 * haciendo. Si la Junta cambia los endpoints o el formato del
 * `User-Agent`, habrá que actualizarlos aquí.
 */
object PasenConfig {

    /** Dirección base de la API pública de Pasen (`BuildConfig.BASE_URL`). */
    const val BASE_URL = "https://seneca.juntadeandalucia.es/api/public/"

    /** Dirección interna de la Junta (`BuildConfig.BASE_URL_INSIDE`). */
    const val BASE_URL_INSIDE = "https://seneca.ced.junta-andalucia.es/seneca/jsp/pasendroid/"

    /** Dirección base de notificaciones push (`BuildConfig.NOTIFICATIONS`). */
    const val NOTIFICATIONS_BASE_URL =
        "http://www.juntadeandalucia.es/educacion/centronotificaciones/gcm/"

    /** Nombre de la app tal como aparece en el `User-Agent`. */
    const val APP_NAME = "iPasen"

    /** Versión documentada del APK (`BuildConfig.VERSION_NAME`). */
    const val VERSION_NAME = "12.10.3"

    /** Código de versión del APK (`BuildConfig.VERSION_CODE`). */
    const val VERSION_CODE = 1210608

    /** Identificador de cliente OAuth2 que usa la app oficial de Pasen. */
    const val CLIENT_ID = "ipasen"

    /** Permiso que se solicita al pedir el token. */
    const val SCOPE = "PASENDROID"

    /** Tipo de contenido al enviar la petición de token. */
    const val OAUTH_CONTENT_TYPE = "application/x-www-form-urlencoded"

    /** Tipo de contenido de los cuerpos JSON de la API. */
    const val API_CONTENT_TYPE = "application/json"

    /**
     * Tipo de contenido que exige el endpoint de la foto del alumno.
     *
     * `GET /seguimiento/imagen-alumno` no negocia JSON: si recibe un
     * `Accept` distinto responde HTTP 406 con
     * `Acceptable representations: [application/octet-stream]`.
     */
    const val IMAGE_CONTENT_TYPE = "application/octet-stream"

    /** Juego de caracteres que el interceptor añade a todas las peticiones. */
    const val ACCEPT_CHARSET = "utf-8"

    /**
     * Construye el `User-Agent` con el formato exacto del APK:
     *
     * ```
     * iPasen/12.10.3(<MANUFACTURER>-<MODEL>;ANDROID <RELEASE>;Scale/<density>)
     * ```
     *
     * @param manufacturer Valor de `Build.MANUFACTURER`.
     * @param model Valor de `Build.MODEL`.
     * @param androidRelease Valor de `Build.VERSION.RELEASE`.
     * @param density Densidad de pantalla (`DisplayMetrics.density`).
     */
    fun userAgent(
        manufacturer: String,
        model: String,
        androidRelease: String,
        density: Float,
    ): String = "$APP_NAME/$VERSION_NAME($manufacturer-$model;ANDROID $androidRelease;Scale/$density)"

    /**
     * `User-Agent` determinista para tests y entornos sin Android.
     *
     * En producción [onion.gh0st.iMoodle.inyectores.NetworkModule]
     * construye el valor real con los datos del dispositivo.
     */
    fun defaultUserAgent(): String = userAgent(
        manufacturer = "Android",
        model = "Device",
        androidRelease = "0",
        density = 1f,
    )
}
