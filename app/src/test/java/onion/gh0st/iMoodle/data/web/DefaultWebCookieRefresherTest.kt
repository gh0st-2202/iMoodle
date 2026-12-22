package onion.gh0st.iMoodle.data.web

import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import onion.gh0st.iMoodle.api.moodle.auth.MoodleSessionProvider
import onion.gh0st.iMoodle.fakes.FakeCasCookieStore
import onion.gh0st.iMoodle.fakes.FakeCredentialsStore
import onion.gh0st.iMoodle.fakes.FakeSessionRepository
import onion.gh0st.iMoodle.fakes.TestSessions
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpCookie
import java.net.URI

/**
 * Tests de [DefaultWebCookieRefresher].
 *
 * Cubren los atajos que evitan un login CAS innecesario: sin sesión,
 * sin cookies vigentes o sin credenciales guardadas.
 */
class DefaultWebCookieRefresherTest {

    private val sessionRepository = FakeSessionRepository(TestSessions.active())
    private val provider = mockk<MoodleSessionProvider>()
    private val credentialsStore = FakeCredentialsStore()
    private val cookieStore = FakeCasCookieStore()
    private val refresher = DefaultWebCookieRefresher(
        sessionRepository = sessionRepository,
        moodleSessionProvider = provider,
        credentialsStore = credentialsStore,
        httpClient = OkHttpClient(),
        cookieStore = cookieStore,
    )

    @Test
    fun `without an active session it returns false`() = runTest {
        sessionRepository.logout()
        every { provider.currentSession() } returns TestSessions.moodle()

        assertFalse(refresher.refresh(force = false))
    }

    @Test
    fun `without a live moodle session it returns false`() = runTest {
        every { provider.currentSession() } returns null

        assertFalse(refresher.refresh(force = false))
    }

    @Test
    fun `a fresh MoodleSession cookie avoids the CAS login`() = runTest {
        val session = TestSessions.moodle()
        session.cookieManager.cookieStore.add(
            URI.create("https://moodle.example.com"),
            HttpCookie("MoodleSession", "viva"),
        )
        every { provider.currentSession() } returns session

        assertTrue(refresher.refresh(force = false))
    }

    @Test
    fun `a forced refresh without credentials returns false`() = runTest {
        val session = TestSessions.moodle()
        session.cookieManager.cookieStore.add(
            URI.create("https://moodle.example.com"),
            HttpCookie("MoodleSession", "viva"),
        )
        every { provider.currentSession() } returns session

        assertFalse(refresher.refresh(force = true))
    }
}
