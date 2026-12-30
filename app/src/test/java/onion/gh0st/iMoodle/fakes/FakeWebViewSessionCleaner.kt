package onion.gh0st.iMoodle.fakes

import onion.gh0st.iMoodle.data.web.WebViewSessionCleaner

/**
 * [WebViewSessionCleaner] de test que cuenta las llamadas a [clear].
 *
 * Útil para verificar que el logout limpia cookies, almacenamiento y
 * caché del `WebView`.
 */
class FakeWebViewSessionCleaner : WebViewSessionCleaner {

    /** Número de veces que se ha llamado a [clear]. */
    var clearCalls: Int = 0
        private set

    /** Si no es `null`, [clear] lanza este error tras contar la llamada. */
    var error: Throwable? = null

    override suspend fun clear() {
        clearCalls++
        error?.let { throw it }
    }
}
