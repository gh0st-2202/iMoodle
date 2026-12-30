package onion.gh0st.iMoodle.ui.web

import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebView
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.domain.model.web.WebCookie
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests de [WebViewCookieSync].
 *
 * Comprueban que las cookies de OkHttp se traducen al formato que
 * espera Chromium, respetando el dominio y sin inventarlo en las
 * cookies *host-only*.
 */
class WebViewCookieSyncTest {

    private val cookieManager = mockk<CookieManager>(relaxed = true)
    private val webView = mockk<WebView>(relaxed = true)
    private lateinit var lastCookie: String
    private val callOrder = mutableListOf<String>()

    private fun prepareCookieCallbacks() {
        callOrder.clear()
        every { cookieManager.removeAllCookies(any()) } answers {
            callOrder += "removeAllCookies"
            firstArg<ValueCallback<Boolean>>().onReceiveValue(true)
        }
        every { cookieManager.setCookie(any(), any(), any()) } answers {
            callOrder += "setCookie"
            lastCookie = secondArg()
            thirdArg<ValueCallback<Boolean>>().onReceiveValue(true)
        }
    }

    @Test
    fun `a domain cookie keeps its domain and attributes`() = runTest {
        prepareCookieCallbacks()
        val cookie = WebCookie(
            name = "MoodleSession",
            value = "abc123",
            domain = ".moodle.example.com",
            path = "/",
            secure = true,
            httpOnly = true,
        )

        WebViewCookieSync.sync(cookieManager, webView, listOf(cookie), "https://fallback")

        assertEquals(
            "MoodleSession=abc123; Domain=.moodle.example.com; Path=/; Secure; HttpOnly; SameSite=Lax",
            lastCookie,
        )
        verify { cookieManager.setCookie("https://moodle.example.com", any(), any()) }
    }

    @Test
    fun `a host only cookie does not declare a domain`() = runTest {
        prepareCookieCallbacks()
        val cookie = WebCookie(
            name = "MOODLEID",
            value = "xyz",
            domain = "moodle.example.com",
            path = null,
            secure = false,
            httpOnly = false,
        )

        WebViewCookieSync.sync(cookieManager, webView, listOf(cookie), "https://fallback")

        assertEquals("MOODLEID=xyz; SameSite=Lax", lastCookie)
        verify { cookieManager.setCookie("https://moodle.example.com", any(), any()) }
    }

    @Test
    fun `a cookie without domain uses the fallback url`() = runTest {
        prepareCookieCallbacks()
        val cookie = WebCookie(
            name = "SESION",
            value = "1",
            domain = null,
            path = "/",
            secure = true,
            httpOnly = false,
        )

        WebViewCookieSync.sync(cookieManager, webView, listOf(cookie), "https://moodle.example.com")

        verify { cookieManager.setCookie("https://moodle.example.com", any(), any()) }
        assertTrue(lastCookie.startsWith("SESION=1"))
    }

    @Test
    fun `cookies from previous sessions are removed before injecting current ones`() = runTest {
        prepareCookieCallbacks()
        val cookie = WebCookie(
            name = "MoodleSession",
            value = "actual",
            domain = "moodle.example.com",
            path = "/",
            secure = true,
            httpOnly = true,
        )

        WebViewCookieSync.sync(cookieManager, webView, listOf(cookie), "https://fallback")

        assertEquals(listOf("removeAllCookies", "setCookie"), callOrder)
        verify(exactly = 1) { cookieManager.removeAllCookies(any()) }
        verify(exactly = 0) { cookieManager.removeSessionCookies(any()) }
    }

    @Test
    fun `an empty list still cleans cookies and disables third party cookies`() = runTest {
        prepareCookieCallbacks()

        WebViewCookieSync.sync(cookieManager, webView, emptyList(), "https://fallback")

        verify { cookieManager.setAcceptCookie(true) }
        verify { cookieManager.setAcceptThirdPartyCookies(webView, false) }
        verify(exactly = 1) { cookieManager.removeAllCookies(any()) }
        verify(exactly = 1) { cookieManager.flush() }
        verify(exactly = 0) { cookieManager.setCookie(any(), any(), any()) }
    }
}
