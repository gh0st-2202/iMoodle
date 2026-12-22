package onion.gh0st.iMoodle.api.moodle.auth

import java.net.CookieManager
import java.net.CookiePolicy
import java.net.CookieStore
import java.net.HttpCookie
import java.net.URI
import java.util.IdentityHashMap

/**
 * [CookieStore] que recuerda la URI con la que se registró cada cookie.
 *
 * ## Por qué hace falta
 *
 * `InMemoryCookieStore` (el tarro que usa `CookieManager`) indexa las
 * cookies por dominio y ruta, pero **no modifica** el [HttpCookie]: una
 * cookie *host-only* sigue teniendo `domain = null`. Al intentar
 * persistirla se pierde el host de destino, y al restaurarla podría
 * enviarse al servidor equivocado.
 *
 * Además, `getURIs()` sintetiza URIs con esquema `http`, por lo que
 * `get(uri)` no devuelve las cookies marcadas como `secure` y se
 * quedarían fuera de la copia.
 *
 * Esta envoltura anota el par `(URI, cookie)` en el momento de
 * [add] y devuelve la información completa en [snapshot]. El tarro real
 * sigue siendo el de siempre; solo se añade la trazabilidad.
 *
 * ## Concurrencia
 *
 * OkHttp puede añadir cookies desde varios hilos. Todas las operaciones
 * se serializan con el mismo bloqueo para que el mapa de URIs y el tarro
 * delegado no se desincronicen.
 *
 * @param delegate Tarro real. Por defecto, el `InMemoryCookieStore` de un
 *   `CookieManager` recién creado, que es la implementación estándar.
 */
internal class UriAwareCookieStore(
    private val delegate: CookieStore =
        CookieManager(null, CookiePolicy.ACCEPT_ALL).cookieStore,
) : CookieStore {

    /** URI original de cada cookie, indexada por identidad de objeto. */
    private val lock = Any()
    private val uris = IdentityHashMap<HttpCookie, URI>()

    override fun add(uri: URI?, cookie: HttpCookie?) {
        synchronized(lock) {
            if (uri != null && cookie != null) uris[cookie] = uri
            delegate.add(uri, cookie)
        }
    }

    override fun get(uri: URI?): List<HttpCookie> = synchronized(lock) {
        delegate.get(uri)
    }

    override fun getCookies(): List<HttpCookie> = synchronized(lock) {
        delegate.cookies
    }

    override fun getURIs(): List<URI> = synchronized(lock) {
        delegate.getURIs()
    }

    override fun remove(uri: URI?, cookie: HttpCookie?): Boolean = synchronized(lock) {
        cookie?.let(uris::remove)
        delegate.remove(uri, cookie)
    }

    override fun removeAll(): Boolean = synchronized(lock) {
        uris.clear()
        delegate.removeAll()
    }

    /**
     * Copia las cookies actuales en su versión persistible.
     *
     * @return Las cookies vigentes, con su URI original. Las que no
     *   tengan URI ni dominio se omiten para no enviarlas al host
     *   equivocado.
     */
    fun snapshot(): List<StoredCasCookie> = synchronized(lock) {
        delegate.cookies.mapNotNull { cookie ->
            if (cookie.hasExpired()) return@mapNotNull null
            val uri = uris[cookie]
                ?: cookie.domain
                    ?.trimStart('.')
                    ?.takeIf { it.isNotBlank() }
                    ?.let { domain -> runCatching { URI.create("https://$domain") }.getOrNull() }
                ?: return@mapNotNull null
            StoredCasCookie(
                uri = uri.toString(),
                name = cookie.name,
                value = cookie.value,
                domain = cookie.domain,
                path = cookie.path ?: uri.path ?: "/",
                secure = cookie.secure,
                httpOnly = cookie.isHttpOnly,
                maxAge = cookie.maxAge,
                version = cookie.version,
            )
        }.distinctBy { stored ->
            listOf(stored.uri, stored.name, stored.domain, stored.path, stored.value)
        }
    }
}
