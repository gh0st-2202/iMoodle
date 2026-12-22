package onion.gh0st.iMoodle.api.moodle.auth

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Puente en memoria dentro de `api/` para transferir las cookies recién
 * obtenidas en [MoodleAuthRepository.login] hacia la sesión viva que
 * construye [MoodleSessionFactory.create], sin filtrar infraestructura a
 * `domain/`.
 *
 * Las cookies se guardan ya convertidas a [StoredCasCookie] para
 * conservar la URI original de cada una, incluidas las *host-only*, que
 * antes se perdían.
 */
@Singleton
class AuthCookieHandover @Inject constructor() {

    /** Provincia y cookies pendientes de entregar a la fábrica de sesión. */
    private val lock = Any()
    private var pendingProvinciaSlug: String? = null
    private var pendingCookies: List<StoredCasCookie> = emptyList()

    /**
     * Deja las cookies de un login pendientes de consumo.
     *
     * @param provinciaSlug Provincia a la que pertenecen.
     * @param cookies Cookies recién obtenidas.
     */
    fun store(provinciaSlug: String, cookies: List<StoredCasCookie>) = synchronized(lock) {
        pendingProvinciaSlug = provinciaSlug
        pendingCookies = cookies
    }

    /**
     * Recoge y vacía las cookies de una provincia.
     *
     * @param provinciaSlug Provincia de la sesión que se está construyendo.
     * @return Las cookies pendientes, o una lista vacía si no hay o son de
     *   otra provincia.
     */
    fun consume(provinciaSlug: String): List<StoredCasCookie> = synchronized(lock) {
        if (pendingProvinciaSlug != provinciaSlug) return emptyList()
        val result = pendingCookies
        pendingProvinciaSlug = null
        pendingCookies = emptyList()
        result
    }

    /** Descarta las cookies pendientes. */
    fun clear() = synchronized(lock) {
        pendingProvinciaSlug = null
        pendingCookies = emptyList()
    }
}
