package onion.gh0st.iMoodle.ui.web

import android.webkit.CookieManager
import android.webkit.WebView
import kotlinx.coroutines.suspendCancellableCoroutine
import onion.gh0st.iMoodle.domain.model.web.WebCookie
import kotlin.coroutines.resume

/**
 * Sincroniza las cookies de la sesión de Moodle con el `CookieManager`
 * del `WebView`.
 *
 * ## Por qué hace falta
 *
 * OkHttp (la API REST) y el `WebView` de Android usan gestores de
 * cookies distintos. Si no se copian, el `WebView` carga el contenido
 * como anónimo y Moodle lo redirige al login, o las imágenes y recursos
 * protegidos de una pregunta no se muestran.
 *
 * ## Por qué espera a Chromium
 *
 * Chromium escribe las cookies de forma asíncrona. Si se llama a
 * `loadUrl` sin esperar al callback, la primera petición puede salir
 * antes de que las cookies estén disponibles. Por eso las operaciones
 * son `suspend`.
 */
internal object WebViewCookieSync {

    /**
     * Copia las cookies al `WebView` y espera a que Chromium las
     * acepte.
     *
     * @param cookieManager Gestor de cookies del `WebView`.
     * @param webView Vista web que recibirá las cookies de terceros.
     * @param cookies Cookies de la sesión.
     * @param fallbackUrl URL de respaldo para cookies sin dominio.
     */
    suspend fun sync(
        cookieManager: CookieManager,
        webView: WebView,
        cookies: List<WebCookie>,
        fallbackUrl: String,
    ) {
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        if (cookies.isEmpty()) return

        @Suppress("DEPRECATION")
        cookieManager.removeExpiredCookie()
        cookieManager.removeSessionCookiesAwait()
        cookies.forEach { cookie ->
            val cookieBaseUrl = cookie.domain
                ?.trimStart('.')
                ?.takeIf { it.isNotBlank() }
                ?.let { domain -> "https://$domain" }
                ?: fallbackUrl
            cookieManager.setCookieAwait(cookieBaseUrl, cookie.toHeaderString())
        }
        cookieManager.flush()
    }

    /** Versión suspendida de `removeSessionCookies`. */
    private suspend fun CookieManager.removeSessionCookiesAwait(): Boolean =
        suspendCancellableCoroutine { continuation ->
            removeSessionCookies { removed ->
                if (continuation.isActive) continuation.resume(removed)
            }
        }

    /** Versión suspendida de `setCookie`. */
    private suspend fun CookieManager.setCookieAwait(url: String, value: String): Boolean =
        suspendCancellableCoroutine { continuation ->
            setCookie(url, value) { set ->
                if (continuation.isActive) continuation.resume(set)
            }
        }

    /**
     * Serializa una cookie al formato de cabecera `Cookie:`.
     *
     * Solo declara `Domain` cuando la cookie es de dominio (empieza por
     * `.`). Una cookie *host-only* no debe declararlo: Chromium la
     * asociaría al dominio completo y dejaría de enviarla.
     *
     * @receiver Cookie de la sesión.
     * @return Representación en formato cabecera HTTP.
     */
    private fun WebCookie.toHeaderString(): String = buildString {
        append("$name=$value")
        if (domain?.startsWith(".") == true) append("; Domain=$domain")
        path?.let { cookiePath -> append("; Path=$cookiePath") }
        if (secure) append("; Secure")
        if (httpOnly) append("; HttpOnly")
        append("; SameSite=Lax")
    }
}
