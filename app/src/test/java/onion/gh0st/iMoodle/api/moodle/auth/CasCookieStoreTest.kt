package onion.gh0st.iMoodle.api.moodle.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.HttpCookie
import java.net.URI

/**
 * Tests de las conversiones entre `CookieStore` y [StoredCasCookie].
 *
 * Lo importante es que las cookies *host-only* conserven la URI con la
 * que se registraron: sin ella acabarían enviándose al host equivocado y
 * la sesión del CAS se perdería tras reiniciar la app.
 */
class CasCookieStoreTest {

    @Test
    fun `a host only cookie keeps its original uri when persisted`() {
        val cookieManager = CookieManager(UriAwareCookieStore(), CookiePolicy.ACCEPT_ALL)
        val uri = URI.create("https://sso.example.com/login")
        val cookie = HttpCookie("JSESSIONID", "abc").apply {
            isHttpOnly = true
            secure = true
        }
        cookieManager.cookieStore.add(uri, cookie)

        val stored = cookieManager.toStoredCasCookies()

        assertEquals(1, stored.size)
        assertEquals("https://sso.example.com/login", stored.single().uri)
        assertEquals("JSESSIONID", stored.single().name)
        assertTrue(stored.single().httpOnly)
    }

    @Test
    fun `persisted cookies are reattached to their original host`() {
        val stored = listOf(
            StoredCasCookie(
                uri = "https://sso.example.com/login",
                name = "JSESSIONID",
                value = "abc",
                domain = null,
                path = "/",
                secure = true,
                httpOnly = true,
                maxAge = -1,
                version = 1,
            ),
        )
        val cookieManager = CookieManager(null, CookiePolicy.ACCEPT_ALL)

        cookieManager.addStoredCookies(stored, defaultHost = "moodle.example.com")

        val restored = cookieManager.cookieStore.get(URI.create("https://sso.example.com/login"))
        assertEquals(1, restored.size)
        assertEquals("abc", restored.single().value)
        assertTrue(
            "No debe enviarse al host de Moodle si su URI era el CAS",
            cookieManager.cookieStore.get(URI.create("https://moodle.example.com/")).isEmpty(),
        )
    }

    @Test
    fun `a cookie without uri or domain falls back to the moodle host`() {
        val stored = listOf(
            StoredCasCookie(
                uri = null,
                name = "MoodleSession",
                value = "abc",
                domain = null,
                path = "/",
                secure = true,
                httpOnly = true,
                maxAge = -1,
                version = 1,
            ),
        )
        val cookieManager = CookieManager(null, CookiePolicy.ACCEPT_ALL)

        cookieManager.addStoredCookies(stored, defaultHost = "moodle.example.com")

        val restored = cookieManager.cookieStore.get(URI.create("https://moodle.example.com/"))
        assertEquals(1, restored.size)
    }

    @Test
    fun `the same cookie registered for several uris is stored once`() {
        val cookieManager = CookieManager(UriAwareCookieStore(), CookiePolicy.ACCEPT_ALL)
        val cookie = HttpCookie("MoodleSession", "abc").apply {
            domain = "moodle.example.com"
            path = "/"
        }
        cookieManager.cookieStore.add(URI.create("https://moodle.example.com/centros/cordoba"), cookie)
        cookieManager.cookieStore.add(URI.create("https://moodle.example.com/centros/cordoba/login"), cookie)

        assertEquals(1, cookieManager.toStoredCasCookies().size)
    }
}
