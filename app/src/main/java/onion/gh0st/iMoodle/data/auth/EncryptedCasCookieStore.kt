package onion.gh0st.iMoodle.data.auth

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import onion.gh0st.iMoodle.api.moodle.auth.CasCookieStore
import onion.gh0st.iMoodle.api.moodle.auth.StoredCasCookie
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Almacén cifrado de las cookies del CAS y de Moodle.
 *
 * ## Qué guarda
 *
 * Una entrada por provincia con la lista de cookies de la sesión. Las
 * cookies se serializan como JSON y se cifran con la clave del Android
 * Keystore (ver [KeystoreCipher] y [SecureValueStore]), exactamente igual
 * que los tokens y las credenciales.
 *
 * ## Por qué es importante
 *
 * Sin estas cookies, cada arranque en frío obliga a repetir el login
 * completo con la contraseña guardada. Moodle trata ese login como un
 * inicio de sesión nuevo y manda un correo de aviso. Reutilizando las
 * cookies, el refresco del `wstoken` se hace con `launch.php` y no se crea
 * una sesión nueva.
 *
 * ## Tolerancia a errores
 *
 * Si una entrada no se puede descifrar o el JSON está corrupto, [load]
 * devuelve una lista vacía. Es preferible perder las cookies (y hacer un
 * login) a impedir que la app arranque.
 *
 * ## Limpieza
 *
 * El logout borra la entrada de la provincia mediante [clear]. Cuando no
 * quedan cookies que guardar, [save] también borra la entrada para no
 * dejar datos muertos en disco.
 *
 * @param context Contexto de aplicación inyectado por Hilt.
 * @param cipher Cifrador respaldado por el Keystore.
 */
@Singleton
class EncryptedCasCookieStore @Inject constructor(
    @ApplicationContext context: Context,
    cipher: KeystoreCipher,
) : CasCookieStore {

    private val store = SecureValueStore(context, PREFERENCES_FILE_NAME, cipher)

    /**
     * Recupera las cookies guardadas de una provincia.
     *
     * @param provinciaSlug Slug de la provincia.
     * @return Las cookies guardadas, o una lista vacía si no hay,
     *   no se pueden descifrar o el contenido no es válido.
     */
    override suspend fun load(provinciaSlug: String): List<StoredCasCookie> =
        withContext(Dispatchers.IO) {
            runCatching { loadSync(provinciaSlug) }.getOrDefault(emptyList())
        }

    /**
     * Lee y descifra las cookies de una provincia de forma síncrona.
     *
     * Hay que llamarla desde un hilo de E/S. Si la entrada no existe
     * devuelve una lista vacía.
     *
     * @param provinciaSlug Slug de la provincia.
     * @return Las cookies guardadas o una lista vacía.
     */
    private fun loadSync(provinciaSlug: String): List<StoredCasCookie> {
        val encoded = store.getString(preferenceKey(provinciaSlug)) ?: return emptyList()
        return decode(encoded)
    }

    /**
     * Guarda las cookies de una provincia.
     *
     * @param provinciaSlug Slug de la provincia.
     * @param cookies Cookies que hay que guardar. Una lista vacía borra
     *   la entrada.
     */
    override suspend fun save(provinciaSlug: String, cookies: List<StoredCasCookie>) =
        withContext(Dispatchers.IO) {
            if (cookies.isEmpty()) {
                store.remove(listOf(preferenceKey(provinciaSlug)))
            } else {
                store.putAll(mapOf(preferenceKey(provinciaSlug) to encode(cookies)))
            }
        }

    /**
     * Borra las cookies guardadas de una provincia.
     *
     * @param provinciaSlug Slug de la provincia.
     */
    override suspend fun clear(provinciaSlug: String) = withContext(Dispatchers.IO) {
        store.remove(listOf(preferenceKey(provinciaSlug)))
    }

    /**
     * Borra las cookies de todas las provincias.
     */
    override suspend fun clearAll() = withContext(Dispatchers.IO) {
        store.clear()
    }

    /**
     * Serializa una lista de cookies a JSON.
     *
     * @param cookies Cookies que hay que serializar.
     * @return El JSON, listo para cifrar y guardar.
     */
    private fun encode(cookies: List<StoredCasCookie>): String {
        val array = JSONArray()
        cookies.forEach { cookie ->
            array.put(
                JSONObject().apply {
                    put(KEY_URI, cookie.uri ?: JSONObject.NULL)
                    put(KEY_NAME, cookie.name)
                    put(KEY_VALUE, cookie.value)
                    put(KEY_DOMAIN, cookie.domain ?: JSONObject.NULL)
                    put(KEY_PATH, cookie.path ?: JSONObject.NULL)
                    put(KEY_SECURE, cookie.secure)
                    put(KEY_HTTP_ONLY, cookie.httpOnly)
                    put(KEY_MAX_AGE, cookie.maxAge)
                    put(KEY_VERSION, cookie.version)
                },
            )
        }
        return array.toString()
    }

    /**
     * Deserializa el JSON guardado.
     *
     * Las entradas incompletas o con tipos inesperados se omiten: una
     * cookie rota no debe invalidar el resto de la sesión.
     *
     * @param encoded JSON descifrado.
     * @return Las cookies válidas encontradas.
     */
    private fun decode(encoded: String): List<StoredCasCookie> {
        val array = JSONArray(encoded)
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val name = item.optString(KEY_NAME).takeIf { it.isNotEmpty() } ?: continue
                add(
                    StoredCasCookie(
                        uri = item.stringOrNull(KEY_URI),
                        name = name,
                        value = item.optString(KEY_VALUE),
                        domain = item.stringOrNull(KEY_DOMAIN),
                        path = item.stringOrNull(KEY_PATH),
                        secure = item.optBoolean(KEY_SECURE),
                        httpOnly = item.optBoolean(KEY_HTTP_ONLY),
                        maxAge = item.optLong(KEY_MAX_AGE, -1L),
                        version = item.optInt(KEY_VERSION, 1),
                    ),
                )
            }
        }
    }

    /**
     * Lee un campo de texto que puede ser `null`.
     *
     * @receiver Objeto JSON de una cookie.
     * @param key Nombre del campo.
     * @return El texto, o `null` si está ausente o es nulo.
     */
    private fun JSONObject.stringOrNull(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

    /**
     * Compone la clave de preferencias de una provincia.
     *
     * @param provinciaSlug Slug de la provincia.
     * @return La clave, con la forma `<provincia>.cookies`.
     */
    private fun preferenceKey(provinciaSlug: String) = "$provinciaSlug.$KEY_COOKIES"

    private companion object {
        /** Fichero de preferencias propio para no mezclar formatos. */
        const val PREFERENCES_FILE_NAME = "imoodle_cookies_v2"

        /** Sufijo de la clave que contiene las cookies de una provincia. */
        const val KEY_COOKIES = "cookies"

        /** Campos del JSON de cada cookie. */
        const val KEY_URI = "uri"
        const val KEY_NAME = "name"
        const val KEY_VALUE = "value"
        const val KEY_DOMAIN = "domain"
        const val KEY_PATH = "path"
        const val KEY_SECURE = "secure"
        const val KEY_HTTP_ONLY = "httpOnly"
        const val KEY_MAX_AGE = "maxAge"
        const val KEY_VERSION = "version"
    }
}
