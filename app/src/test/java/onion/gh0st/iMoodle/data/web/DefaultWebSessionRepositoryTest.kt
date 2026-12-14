package onion.gh0st.iMoodle.data.web

import io.mockk.every
import io.mockk.mockk
import onion.gh0st.iMoodle.api.moodle.auth.MoodleSessionProvider
import onion.gh0st.iMoodle.fakes.TestSessions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpCookie
import java.net.URI

/**
 * Tests de [DefaultWebSessionRepository].
 *
 * Verifican la traducción de la sesión viva de OkHttp al modelo de
 * dominio que consume el `WebView`, sin exponer infraestructura.
 */
class DefaultWebSessionRepositoryTest {

    private val provider = mockk<MoodleSessionProvider>()
    private val repository = DefaultWebSessionRepository(provider)

    @Test
    fun `without a session it returns null`() {
        every { provider.currentSession() } returns null

        assertNull(repository.currentSession())
    }

    @Test
    fun `it maps the host and the cookies`() {
        val session = TestSessions.moodle()
        val cookie = HttpCookie("MoodleSession", "abc").apply {
            domain = ".moodle.example.com"
            path = "/"
            secure = true
            isHttpOnly = true
        }
        session.cookieManager.cookieStore.add(URI.create("https://moodle.example.com"), cookie)
        every { provider.currentSession() } returns session

        val webSession = repository.currentSession()!!

        assertEquals(session.api.config.moodleHost, webSession.moodleHost)
        assertEquals(session.api.config.moodleBase, webSession.moodleBase)
        val mapped = webSession.cookies.single()
        assertEquals("MoodleSession", mapped.name)
        assertEquals("abc", mapped.value)
        assertEquals(".moodle.example.com", mapped.domain)
        assertEquals("/", mapped.path)
        assertTrue(mapped.secure)
        assertTrue(mapped.httpOnly)
    }

    @Test
    fun `a session without cookies returns an empty list`() {
        every { provider.currentSession() } returns TestSessions.moodle()

        assertTrue(repository.currentSession()!!.cookies.isEmpty())
    }
}
