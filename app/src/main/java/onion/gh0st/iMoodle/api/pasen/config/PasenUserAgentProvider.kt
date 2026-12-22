package onion.gh0st.iMoodle.api.pasen.config

/**
 * Fuente del `User-Agent` que se envía a la API de iPasen.
 *
 * Existe para que el cliente de Pasen no dependa de una cadena fija:
 * la versión que se anuncia puede cambiar mientras la app está
 * instalada si iPasen publica una actualización en Google Play.
 *
 * [userAgent] se lee en cada petición que necesita la cabecera (rutas
 * con `version` o `token`) y [refresh] actualiza la versión, como mucho,
 * una vez al día.
 */
interface PasenUserAgentProvider {

    /** `User-Agent` completo con el formato del APK oficial. */
    val userAgent: String

    /**
     * Comprueba si hay una versión más nueva de iPasen y, si es válida,
     * pasa a usarla.
     *
     * Es una operación de red *best effort*: si Google Play o Séneca no
     * responden, se conserva la versión actual y el login sigue
     * funcionando.
     */
    suspend fun refresh()
}

/**
 * Implementación fija para tests y para quien no quiera consultar la
 * red.
 *
 * @param value `User-Agent` que se devuelve siempre.
 */
internal class FixedPasenUserAgentProvider(
    private val value: String = PasenConfig.defaultUserAgent(),
) : PasenUserAgentProvider {

    override val userAgent: String
        get() = value

    override suspend fun refresh() = Unit
}
