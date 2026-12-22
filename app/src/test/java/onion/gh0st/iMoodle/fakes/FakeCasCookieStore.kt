package onion.gh0st.iMoodle.fakes

import onion.gh0st.iMoodle.api.moodle.auth.CasCookieStore
import onion.gh0st.iMoodle.api.moodle.auth.StoredCasCookie

/**
 * Implementación en memoria de [CasCookieStore] para tests.
 *
 * Guarda las cookies por slug de provincia, igual que el almacén real,
 * pero sin cifrado ni acceso a disco.
 */
class FakeCasCookieStore : CasCookieStore {

    /** Cookies guardadas por provincia. */
    private val store = mutableMapOf<String, List<StoredCasCookie>>()

    /**
     * Recupera las cookies de una provincia.
     *
     * @param provinciaSlug Slug de la provincia.
     * @return Las cookies guardadas, o una lista vacía.
     */
    override suspend fun load(provinciaSlug: String): List<StoredCasCookie> =
        store[provinciaSlug].orEmpty()

    /**
     * Guarda las cookies de una provincia.
     *
     * @param provinciaSlug Slug de la provincia.
     * @param cookies Cookies a guardar.
     */
    override suspend fun save(provinciaSlug: String, cookies: List<StoredCasCookie>) {
        if (cookies.isEmpty()) {
            store.remove(provinciaSlug)
        } else {
            store[provinciaSlug] = cookies
        }
    }

    /**
     * Borra las cookies de una provincia.
     *
     * @param provinciaSlug Slug de la provincia.
     */
    override suspend fun clear(provinciaSlug: String) {
        store.remove(provinciaSlug)
    }

    /** Borra las cookies de todas las provincias. */
    override suspend fun clearAll() {
        store.clear()
    }
}
