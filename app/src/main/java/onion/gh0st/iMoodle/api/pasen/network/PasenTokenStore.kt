package onion.gh0st.iMoodle.api.pasen.network

/**
 * Almacén del token de acceso de iPasen que usa el interceptor.
 *
 * La app oficial guarda el token en preferencias y lo va sustituyendo
 * cuando el servidor devuelve la cabecera `token-renew`. Aquí se
 * abstrae en una interfaz pequeña para que el interceptor no dependa
 * de Android y los tests puedan aislarlo.
 */
interface PasenTokenStore {

    /** Devuelve el token actual, o `null` si aún no hay login. */
    fun get(): String?

    /** Guarda o sustituye el token actual. */
    fun save(token: String)

    /** Olvida el token actual. */
    fun clear()
}

/**
 * Implementación en memoria del [PasenTokenStore].
 *
 * Es suficiente para el ciclo de vida de la instancia de
 * [PasenApiClient] (que es un singleton de Hilt): el token se reutiliza
 * entre peticiones y se renueva cuando llega `token-renew`.
 */
class InMemoryPasenTokenStore : PasenTokenStore {

    @Volatile
    private var token: String? = null

    override fun get(): String? = token

    override fun save(token: String) {
        this.token = token
    }

    override fun clear() {
        token = null
    }
}
