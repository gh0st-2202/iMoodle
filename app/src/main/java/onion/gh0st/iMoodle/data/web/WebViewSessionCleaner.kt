package onion.gh0st.iMoodle.data.web

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Limpia las cookies, el almacenamiento web y la caché del `WebView`.
 *
 * ## Cuándo se llama
 *
 * - Al cerrar sesión o invalidarla, desde `DefaultSessionRepository`.
 * - Al cambiar de cuenta (el flujo de cambio de cuenta pasa por logout).
 *
 * ## Por qué es una interfaz
 *
 * Porque en tests de la capa de sesión se sustituye por un fake que
 * solo cuenta las llamadas, sin necesitar Android ni un `WebView` real.
 */
fun interface WebViewSessionCleaner {

    /**
     * Borra las cookies, el almacenamiento y la caché del `WebView`.
     */
    suspend fun clear()
}

/**
 * Implementación real de [WebViewSessionCleaner] sobre las APIs de
 * Android.
 *
 * ## Por qué se ejecuta en el hilo principal
 *
 * `CookieManager`, `WebStorage` y `WebView` solo pueden usarse desde el
 * hilo principal. Por eso el bloque completo se ejecuta con
 * `Dispatchers.Main.immediate`, aunque el logout venga de una corrutina
 * de E/S.
 *
 * ## Sobre la caché del `WebView`
 *
 * Android no ofrece una API estática para vaciar la caché: `clearCache`
 * es un método de instancia. Se crea un `WebView` desconectado con el
 * contexto de aplicación, se limpia su caché y se destruye a
 * continuación. No se adjunta a ninguna vista ni ventana.
 *
 * @param context Contexto de aplicación usado para crear el `WebView`
 *   auxiliar desconectado.
 */
class AndroidWebViewSessionCleaner @Inject constructor(
    @ApplicationContext private val context: Context,
) : WebViewSessionCleaner {

    override suspend fun clear() {
        withContext(Dispatchers.Main.immediate) {
            val cookieManager = CookieManager.getInstance()
            cookieManager.removeAllCookies(null)
            cookieManager.flush()
            WebStorage.getInstance().deleteAllData()

            val webView = WebView(context)
            try {
                webView.clearCache(true)
            } finally {
                webView.destroy()
            }
        }
    }
}
