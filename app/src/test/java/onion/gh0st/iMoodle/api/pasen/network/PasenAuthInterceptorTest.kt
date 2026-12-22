package onion.gh0st.iMoodle.api.pasen.network

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import onion.gh0st.iMoodle.api.pasen.config.PasenConfig
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * Tests de [PasenAuthInterceptor] con las reglas de rutas del APK.
 */
class PasenAuthInterceptorTest {

    private lateinit var server: MockWebServer
    private lateinit var tokenStore: InMemoryPasenTokenStore
    private lateinit var client: OkHttpClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        tokenStore = InMemoryPasenTokenStore().apply { save("token-guardado") }
        client = OkHttpClient.Builder()
            .addInterceptor(
                PasenAuthInterceptor(
                    userAgent = { PasenConfig.defaultUserAgent() },
                    tokenStore = tokenStore,
                ),
            )
            .build()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `rutas normales llevan Bearer y Accept-Charset pero no User-Agent de iPasen`() {
        server.enqueue(MockResponse().setBody("{}"))

        client.newCall(request("/seguimiento/datos-alumno?enrollment=1")).execute().close()

        val recorded = server.takeRequest()
        assertEquals("Bearer token-guardado", recorded.getHeader("Authorization"))
        assertEquals(PasenConfig.ACCEPT_CHARSET, recorded.getHeader("Accept-Charset"))
        assertFalse(recorded.getHeader("User-Agent").orEmpty().startsWith("iPasen/"))
    }

    @Test
    fun `rutas con version llevan User-Agent pero no Authorization`() {
        server.enqueue(MockResponse().setBody("{}"))

        client.newCall(request("/generales/version?scope=PASENDROID&version=12.10.3")).execute().close()

        val recorded = server.takeRequest()
        assertEquals(PasenConfig.defaultUserAgent(), recorded.getHeader("User-Agent"))
        assertNull(recorded.getHeader("Authorization"))
        assertEquals(PasenConfig.ACCEPT_CHARSET, recorded.getHeader("Accept-Charset"))
    }

    @Test
    fun `rutas con token llevan User-Agent pero no Authorization`() {
        server.enqueue(MockResponse().setBody("{}"))

        client.newCall(request("/seguridad/oauth/token")).execute().close()

        val recorded = server.takeRequest()
        assertEquals(PasenConfig.defaultUserAgent(), recorded.getHeader("User-Agent"))
        assertNull(recorded.getHeader("Authorization"))
    }

    @Test
    fun `centronotificaciones no llevan Authorization ni User-Agent de iPasen`() {
        server.enqueue(MockResponse().setBody("{}"))

        client.newCall(request("/educacion/centronotificaciones/gcm/registroCliente.ced")).execute().close()

        val recorded = server.takeRequest()
        assertNull(recorded.getHeader("Authorization"))
        assertFalse(recorded.getHeader("User-Agent").orEmpty().startsWith("iPasen/"))
        assertEquals(PasenConfig.ACCEPT_CHARSET, recorded.getHeader("Accept-Charset"))
    }

    @Test
    fun `token-renew sustituye el token del almacén`() {
        server.enqueue(MockResponse().setHeader("token-renew", "token-renovado").setBody("{}"))

        client.newCall(request("/seguimiento/datos-alumno?enrollment=1")).execute().close()

        assertEquals("token-renovado", tokenStore.get())
    }

    private fun request(path: String): Request = Request.Builder()
        .url(server.url(path))
        .get()
        .build()
}
