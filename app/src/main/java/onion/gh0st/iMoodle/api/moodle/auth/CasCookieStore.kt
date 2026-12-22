package onion.gh0st.iMoodle.api.moodle.auth

import okhttp3.JavaNetCookieJar
import okhttp3.OkHttpClient
import java.net.CookieManager
import java.net.HttpCookie
import java.net.URI

/**
 * Almacén persistente de las cookies de la sesión CAS/Moodle.
 *
 * ## Qué problema resuelve
 *
 * Las cookies que devuelve el CAS al iniciar sesión son la prueba de que
 * el usuario está autenticado. Mientras sigan siendo válidas, la app
 * puede pedir un `wstoken` nuevo a `launch.php` **sin volver a enviar la
 * contraseña**.
 *
 * El problema es que esas cookies viven en un [CookieManager] en memoria
 * que se destruye cuando Android mata el proceso. Al arrancar de nuevo,
 * la app se encontraba sin cookies y la única forma de continuar era
 * repetir el login completo. Ese login crea una sesión nueva en Moodle,
 * y Moodle lo notifica por correo («nuevo inicio de sesión») aunque el
 * usuario no haya hecho nada.
 *
 * Guardando las cookies de forma cifrada, la app puede reutilizarlas tras
 * un reinicio y limitar los logins completos a los casos en los que la
 * sesión del CAS realmente ha caducado.
 *
 * ## Qué guarda
 *
 * Además de los campos habituales de una cookie, se guarda la [URI] con
 * la que se registró. Es imprescindible: las cookies *host-only* (las que
 * se envían sin atributo `Domain`) no tienen dominio propio, y sin la
 * URI original acabarían enviándose al host equivocado.
 */
interface CasCookieStore {

    /**
     * Recupera las cookies guardadas de una provincia.
     *
     * @param provinciaSlug Slug de la provincia (por ejemplo `cordoba`).
     * @return Las cookies guardadas, o una lista vacía si no hay
     *   ninguna o no se pueden descifrar.
     */
    suspend fun load(provinciaSlug: String): List<StoredCasCookie>

    /**
     * Guarda (o sustituye) las cookies de una provincia.
     *
     * @param provinciaSlug Slug de la provincia.
     * @param cookies Cookies que hay que persistir. Si la lista está
     *   vacía, se borra lo que hubiera guardado.
     */
    suspend fun save(provinciaSlug: String, cookies: List<StoredCasCookie>)

    /**
     * Borra las cookies guardadas de una provincia.
     *
     * @param provinciaSlug Slug de la provincia.
     */
    suspend fun clear(provinciaSlug: String)

    /**
     * Borra todas las cookies guardadas, de todas las provincias.
     *
     * Se usa al cerrar sesión y al limpiar los datos locales, para no
     * dejar credenciales de acceso olvidadas.
     */
    suspend fun clearAll()
}

/**
 * Representación serializable de una cookie del CAS.
 *
 * ## Por qué no se guarda un [HttpCookie] directamente
 *
 * Porque `HttpCookie` no expone la URI con la que se registró y no es
 * serializable de forma estable. Este modelo plano contiene todo lo
 * necesario para reconstruirlo y volver a registrarlo en un
 * [CookieManager] respetando su host original.
 *
 * @property uri URI con la que se registró la cookie. Puede ser `null`
 *   en datos antiguos o corruptos; en ese caso se usa el dominio o el
 *   host de Moodle.
 * @property name Nombre de la cookie (`MoodleSession`, `JSESSIONID`…).
 * @property value Valor de la cookie.
 * @property domain Dominio declarado por el servidor, si lo hay.
 * @property path Ruta para la que es válida, si la hay.
 * @property secure `true` si solo debe enviarse por HTTPS.
 * @property httpOnly `true` si no debe ser accesible desde JavaScript.
 * @property maxAge Vida en segundos. `-1` significa cookie de sesión.
 * @property version Versión del estándar de cookies (`0` o `1`).
 */
data class StoredCasCookie(
    val uri: String?,
    val name: String,
    val value: String,
    val domain: String?,
    val path: String?,
    val secure: Boolean,
    val httpOnly: Boolean,
    val maxAge: Long,
    val version: Int,
)

/**
 * Convierte las cookies de un [CookieManager] en su versión persistible.
 *
 * Usa el tarro con trazabilidad de [UriAwareCookieStore] para conservar
 * el host real de cada cookie, incluidas las *host-only* y las
 * `secure`. Si el gestor no usa ese tarro (por ejemplo, en un test
 * antiguo), se intenta reconstruir la URI a partir del dominio y, si
 * tampoco lo hay, la cookie se omite.
 *
 * @receiver Gestor de cookies de la sesión.
 * @return Lista lista para guardar.
 */
internal fun CookieManager.toStoredCasCookies(): List<StoredCasCookie> =
    (cookieStore as? UriAwareCookieStore)?.snapshot()
        ?: cookieStore.cookies.mapNotNull { cookie ->
            if (cookie.hasExpired()) return@mapNotNull null
            val host = cookie.domain
                ?.trimStart('.')
                ?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            StoredCasCookie(
                uri = "https://$host",
                name = cookie.name,
                value = cookie.value,
                domain = cookie.domain,
                path = cookie.path ?: "/",
                secure = cookie.secure,
                httpOnly = cookie.isHttpOnly,
                maxAge = cookie.maxAge,
                version = cookie.version,
            )
        }

/**
 * Reconstruye las cookies de OkHttp a partir de su versión persistida.
 *
 * ## Cómo se elige la URI
 *
 * 1. La URI guardada, que es la más fiable.
 * 2. El dominio de la cookie, si el servidor lo declaró.
 * 3. El host de Moodle como último recurso.
 *
 * Las entradas corruptas se omiten en lugar de romper el arranque.
 *
 * @receiver Cookies persistidas.
 * @param defaultHost Host al que asociar las cookies sin URI ni dominio.
 * @return Pares URI + cookie listos para registrar.
 */
internal fun List<StoredCasCookie>.toCookiePairs(defaultHost: String): List<Pair<URI, HttpCookie>> =
    mapNotNull { stored ->
        val cookie = runCatching {
            HttpCookie(stored.name, stored.value).apply {
                stored.domain?.takeIf { it.isNotBlank() }?.let { domain = it }
                stored.path?.takeIf { it.isNotBlank() }?.let { path = it }
                secure = stored.secure
                isHttpOnly = stored.httpOnly
                maxAge = stored.maxAge
                version = stored.version
            }
        }.getOrNull() ?: return@mapNotNull null

        val uri = stored.uri
            ?.let { runCatching { URI.create(it) }.getOrNull() }
            ?: stored.domain
                ?.trimStart('.')
                ?.takeIf { it.isNotBlank() }
                ?.let { runCatching { URI.create("https://$it") }.getOrNull() }
            ?: URI.create("https://$defaultHost")

        uri to cookie
    }

/**
 * Registra cookies persistidas en un [CookieManager].
 *
 * @receiver Gestor de cookies de la sesión.
 * @param cookies Cookies que hay que registrar.
 * @param defaultHost Host de último recurso para cookies sin URI.
 */
internal fun CookieManager.addStoredCookies(
    cookies: List<StoredCasCookie>,
    defaultHost: String,
) {
    cookies.toCookiePairs(defaultHost).forEach { (uri, cookie) ->
        cookieStore.add(uri, cookie)
    }
}

/**
 * Sustituye todas las cookies de un [CookieManager] por las indicadas.
 *
 * Se usa cuando un login completo devuelve un tarro de cookies nuevo:
 * conservar las antiguas podría mezclar sesiones distintas.
 *
 * @receiver Gestor de cookies que se actualiza.
 * @param cookies Cookies nuevas.
 * @param defaultHost Host de último recurso para cookies sin URI.
 */
internal fun CookieManager.replaceCookies(
    cookies: List<StoredCasCookie>,
    defaultHost: String,
) {
    cookieStore.removeAll()
    addStoredCookies(cookies, defaultHost)
}

/**
 * Clona un cliente HTTP y le engancha un [CookieManager].
 *
 * @receiver Cliente base.
 * @param cookieManager Gestor de cookies que se usará en el clon.
 * @return El cliente clonado, compartiendo pool de conexiones e hilos.
 */
internal fun OkHttpClient.withCookieManager(cookieManager: CookieManager): OkHttpClient =
    newBuilder().cookieJar(JavaNetCookieJar(cookieManager)).build()
