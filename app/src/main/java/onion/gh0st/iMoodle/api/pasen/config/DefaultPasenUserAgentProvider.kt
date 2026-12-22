package onion.gh0st.iMoodle.api.pasen.config

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.core.content.edit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import onion.gh0st.iMoodle.api.playstore.PlayStoreApiClient
import onion.gh0st.iMoodle.core.Logging
import onion.gh0st.iMoodle.core.await
import onion.gh0st.iMoodle.core.runCatchingCancellable
import onion.gh0st.iMoodle.data.update.VersionComparator

/**
 * Datos del dispositivo que aparecen en el `User-Agent` de iPasen.
 *
 * Se agrupan en una clase para poder sustituirlos en los tests sin
 * depender de `Build` ni de la densidad real de la pantalla.
 *
 * @property manufacturer Fabricante (`Build.MANUFACTURER`).
 * @property model Modelo (`Build.MODEL`).
 * @property androidRelease Versión de Android (`Build.VERSION.RELEASE`).
 * @property density Densidad de pantalla (`DisplayMetrics.density`).
 */
data class PasenDeviceInfo(
    val manufacturer: String,
    val model: String,
    val androidRelease: String,
    val density: Float,
) {

    companion object {

        /**
         * Lee los datos reales del dispositivo.
         *
         * @param context Contexto para acceder a las métricas de pantalla.
         * @return Los datos que se usan en producción.
         */
        fun from(context: Context): PasenDeviceInfo = PasenDeviceInfo(
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            androidRelease = Build.VERSION.RELEASE,
            density = context.resources.displayMetrics.density,
        )
    }
}

/**
 * Resuelve la versión de iPasen que se anuncia en el `User-Agent`.
 *
 * ## Qué problema resuelve
 *
 * La API de iPasen exige un `User-Agent` con la versión del APK
 * oficial. Esa versión está escrita a mano en [PasenConfig.VERSION_NAME]
 * y, cuando la Junta publica una actualización, iMoodle seguiría
 * anunciando una versión antigua hasta que se recompilara.
 *
 * Esta clase consulta la ficha de iPasen en Google Play, comprueba que
 * la versión encontrada sigue aceptada por Séneca y la guarda. A partir
 * de ahí, [userAgent] la usa en las rutas que la necesitan.
 *
 * ## Cuándo se actualiza
 *
 * Como mucho una vez cada [REFRESH_INTERVAL_MS] (24 horas). La
 * comprobación se lanza al iniciar sesión en iPasen, que es el momento
 * en el que la cabecera importa. Si el usuario no abre ninguna pantalla
 * de iPasen, no se hace ninguna petición extra.
 *
 * ## Qué pasa si algo falla
 *
 * Es *best effort*: si Google Play no responde, cambia el HTML, la
 * versión no aparece o Séneca rechaza el candidato, se conserva la
 * versión anterior. Nunca se rompe el login por no poder actualizar la
 * cabecera. La comprobación completa tiene un límite de
 * [REFRESH_TIMEOUT_MS] para no retrasar el login si la red va lenta.
 *
 * ## Por qué se valida contra Séneca
 *
 * Google Play puede publicar una versión que el servidor aún no acepte
 * (por ejemplo, durante un despliegue escalonado). El script
 * `OTROS/iPasen/UltimaVersion/script.py` hace la misma comprobación con
 * `GET /generales/version`; aquí se replica para no anunciar una
 * versión que la API vaya a rechazar.
 *
 * @param context Contexto de aplicación para leer y guardar la versión.
 * @param httpClient Cliente HTTP compartido, usado en la validación.
 * @param playStoreApiClient Cliente de la ficha de Google Play.
 * @param deviceInfo Datos del dispositivo que se incluyen en la cabecera.
 * @param pasenBaseUrl Base de la API de Pasen; se puede cambiar en tests.
 * @param clock Reloj en milisegundos; se puede sustituir en tests.
 */
class DefaultPasenUserAgentProvider(
    context: Context,
    private val httpClient: OkHttpClient,
    private val playStoreApiClient: PlayStoreApiClient,
    private val deviceInfo: PasenDeviceInfo = PasenDeviceInfo.from(context),
    private val pasenBaseUrl: String = PasenConfig.BASE_URL,
    private val clock: () -> Long = System::currentTimeMillis,
) : PasenUserAgentProvider {

    /** Preferencias donde se guarda la última versión aceptada. */
    private val preferences: SharedPreferences =
        context.getSharedPreferences(PREFERENCES_FILE_NAME, Context.MODE_PRIVATE)

    /** Evita que dos logins simultáneos consulten Google Play a la vez. */
    private val refreshMutex = Mutex()

    /**
     * Versión que se está anunciando.
     *
     * Se lee de disco al construir el objeto para que, si la app se
     * reinicia, no vuelva a consultar Google Play hasta que caduque el
     * TTL. Si la versión guardada es anterior a la de referencia del
     * código, se usa la de referencia (una actualización de iMoodle
     * puede traer una base más nueva).
     */
    @Volatile
    private var version: String = newestVersion(
        PasenConfig.FALLBACK_VERSION_NAME,
        preferences.getString(KEY_VERSION, null),
    )

    /** Momento de la última comprobación correcta. */
    @Volatile
    private var checkedAt: Long = preferences.getLong(KEY_CHECKED_AT, 0L)

    override val userAgent: String
        get() = buildUserAgent(version)

    override suspend fun refresh() {
        if (isFresh()) return

        val finished = withTimeoutOrNull(REFRESH_TIMEOUT_MS) {
            refreshMutex.withLock {
                // Otro login puede haber actualizado mientras esperábamos.
                if (isFresh()) return@withLock
                refreshLocked()
            }
        }

        if (finished == null) {
            Logging.logError(
                TAG,
                "actualizar la versión de iPasen",
                IllegalStateException("Se agotó el tiempo de espera"),
            )
        }
    }

    /**
     * Comprueba si la última comprobación sigue dentro del TTL.
     *
     * Si el reloj ha retrocedido (ajuste de hora), se considera
     * caducada para no quedarse indefinidamente con una versión vieja.
     *
     * @return `true` si no hace falta consultar la red.
     */
    private fun isFresh(): Boolean {
        val elapsed = clock() - checkedAt
        return elapsed in 0 until REFRESH_INTERVAL_MS
    }

    /**
     * Consulta Google Play, valida el candidato y actualiza el estado.
     *
     * Se ejecuta dentro de [refreshMutex].
     */
    private suspend fun refreshLocked() {
        val latest = runCatchingCancellable { playStoreApiClient.latestVersion() }
            .getOrElse { exception ->
                Logging.logError(TAG, "consultar la versión en Google Play", exception)
                return
            }

        if (latest != version && !VersionComparator.isNewer(version, latest)) {
            // Google Play ofrece una versión anterior (reversión de una
            // publicación). No se rebaja la que ya funcionaba.
            persistChecked()
            return
        }

        // Si la versión es la misma que ya se usa, no hace falta volver a
        // validarla: ya se aceptó antes o es la de referencia.
        val supported = if (latest == version) true else isSupportedBySeneca(latest)
        if (supported == false) {
            Logging.logError(
                TAG,
                "validar iPasen/$latest en Séneca",
                IllegalStateException("Séneca rechazó la versión"),
            )
            return
        }

        version = latest
        persistChecked()
    }

    /**
     * Pregunta a Séneca si una versión de iPasen está soportada.
     *
     * Replica la petición del script de referencia: `scope`,
     * `version`, `Accept-Charset` y `User-Agent` del APK, sin
     * `Authorization`.
     *
     * @param candidate Versión que se quiere validar.
     * @return `true` si responde 2xx, `false` si la rechaza y `null` si
     *   no se pudo comprobar (por ejemplo, sin red).
     */
    private suspend fun isSupportedBySeneca(candidate: String): Boolean? {
        val url = (pasenBaseUrl.trimEnd('/') + "/" + PasenConfig.VERSION_CHECK_PATH)
            .toHttpUrl()
            .newBuilder()
            .addQueryParameter("scope", PasenConfig.SCOPE)
            .addQueryParameter("version", candidate)
            .build()

        val request = Request.Builder()
            .url(url)
            .header("Accept-Charset", PasenConfig.ACCEPT_CHARSET)
            .header("User-Agent", buildUserAgent(candidate))
            .get()
            .build()

        return runCatchingCancellable {
            httpClient.newCall(request).await().use { response -> response.isSuccessful }
        }.getOrElse { exception ->
            Logging.logError(TAG, "validar iPasen/$candidate en Séneca", exception)
            null
        }
    }

    /**
     * Guarda la versión actual y el momento de la comprobación.
     */
    private fun persistChecked() {
        checkedAt = clock()
        preferences.edit {
            putString(KEY_VERSION, version)
            putLong(KEY_CHECKED_AT, checkedAt)
        }
    }

    /**
     * Construye el `User-Agent` con la versión indicada.
     *
     * @param versionName Versión de iPasen que se anuncia.
     * @return La cabecera completa.
     */
    private fun buildUserAgent(versionName: String): String = PasenConfig.userAgent(
        manufacturer = deviceInfo.manufacturer,
        model = deviceInfo.model,
        androidRelease = deviceInfo.androidRelease,
        density = deviceInfo.density,
        versionName = versionName,
    )

    /**
     * Elige la versión más reciente entre la de referencia y la
     * guardada, tolerando que la guardada no tenga un formato válido.
     *
     * @param fallback Versión de referencia del código.
     * @param stored Versión leída de preferencias, o `null`.
     * @return La que debe usarse.
     */
    private fun newestVersion(fallback: String, stored: String?): String =
        if (stored != null && VersionComparator.isNewer(fallback, stored)) stored else fallback

    private companion object {
        const val TAG = "PasenUserAgentProvider"
        const val PREFERENCES_FILE_NAME = "pasen_user_agent"
        const val KEY_VERSION = "version"
        const val KEY_CHECKED_AT = "checked_at"

        /** Una consulta al día es suficiente y evita tráfico innecesario. */
        const val REFRESH_INTERVAL_MS = 24L * 60L * 60L * 1000L

        /** Límite para no retrasar el login si la red está lenta. */
        const val REFRESH_TIMEOUT_MS = 8_000L
    }
}
