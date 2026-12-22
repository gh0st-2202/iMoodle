package onion.gh0st.iMoodle.api.pasen.network

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import onion.gh0st.iMoodle.api.pasen.config.PasenUserAgentProvider
import onion.gh0st.iMoodle.domain.model.session.JuntaCredentials
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * Integración entre [PasenApiClient] y [PasenUserAgentProvider].
 *
 * Comprueba que el login refresca la versión antes de enviar el
 * formulario y que la cabecera usa el valor actualizado.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PasenApiClientUserAgentTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `login refresca la version y la usa en el User-Agent`() = runTest {
        val provider = RecordingUserAgentProvider("iPasen/12.11.0(Test-Device;ANDROID 13;Scale/2.0)")
        val client = PasenApiClient(
            client = OkHttpClient(),
            baseUrl = server.url("/").toString().trimEnd('/'),
            userAgentProvider = provider,
            authSession = PasenAuthSession(),
        )
        server.enqueue(
            MockResponse().setBody("""{"access_token":"token","expires_in":1800}"""),
        )

        client.login(JuntaCredentials(username = "usuario", password = "clave"))

        assertEquals(1, provider.refreshCount)
        assertEquals(
            "iPasen/12.11.0(Test-Device;ANDROID 13;Scale/2.0)",
            server.takeRequest().getHeader("User-Agent"),
        )
    }

    /**
     * Proveedor que cuenta cuántas veces se refresca.
     *
     * @property userAgent Cabecera que devuelve.
     */
    private class RecordingUserAgentProvider(
        override val userAgent: String,
    ) : PasenUserAgentProvider {

        var refreshCount = 0
            private set

        override suspend fun refresh() {
            refreshCount++
        }
    }
}
