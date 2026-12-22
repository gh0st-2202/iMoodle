package onion.gh0st.iMoodle.api.pasen.config

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import onion.gh0st.iMoodle.api.playstore.PlayStoreApiClient
import onion.gh0st.iMoodle.api.playstore.PlayStoreConfig
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests de [DefaultPasenUserAgentProvider].
 *
 * Comprueban que la versión del `User-Agent` sale de Google Play, que
 * solo se acepta si Séneca la admite, que hay caché con TTL y que un
 * fallo de red nunca rompe el login.
 */
@RunWith(RobolectricTestRunner::class)
class DefaultPasenUserAgentProviderTest {

    private lateinit var server: MockWebServer
    private lateinit var context: Context
    private lateinit var httpClient: OkHttpClient
    private var now = 10_000_000_000L

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        context = ApplicationProvider.getApplicationContext()
        // Debe coincidir con el fichero que usa el proveedor.
        context.getSharedPreferences("pasen_user_agent", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        httpClient = OkHttpClient()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `usa la ultima version de Google Play si Seneca la acepta`() = runBlocking {
        server.enqueue(MockResponse().setBody(PLAY_STORE_HTML))
        server.enqueue(MockResponse().setBody("""{"success":true}"""))
        val provider = provider()

        provider.refresh()

        assertEquals(EXPECTED_USER_AGENT, provider.userAgent)

        val playStoreRequest = server.takeRequest()
        assertEquals(
            "/store/apps/details?id=${PlayStoreConfig.IPASEN_PACKAGE_NAME}&hl=es&gl=ES",
            playStoreRequest.path,
        )
        assertEquals(PlayStoreConfig.BROWSER_USER_AGENT, playStoreRequest.getHeader("User-Agent"))

        val versionRequest = server.takeRequest()
        assertEquals(
            "/api/public/generales/version?scope=PASENDROID&version=12.11.0",
            versionRequest.path,
        )
        assertEquals(EXPECTED_USER_AGENT, versionRequest.getHeader("User-Agent"))
        assertEquals(PasenConfig.ACCEPT_CHARSET, versionRequest.getHeader("Accept-Charset"))
        assertNull(versionRequest.getHeader("Authorization"))
    }

    @Test
    fun `mantiene la version de referencia si Seneca rechaza el candidato`() = runBlocking {
        server.enqueue(MockResponse().setBody(PLAY_STORE_HTML))
        server.enqueue(MockResponse().setResponseCode(400))
        val provider = provider()

        provider.refresh()

        assertEquals(FALLBACK_USER_AGENT, provider.userAgent)
    }

    @Test
    fun `mantiene la version de referencia si Google Play falla`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(500))
        val provider = provider()

        provider.refresh()

        assertEquals(FALLBACK_USER_AGENT, provider.userAgent)
    }

    @Test
    fun `no repite la consulta dentro del TTL`() = runBlocking {
        server.enqueue(MockResponse().setBody(PLAY_STORE_HTML))
        server.enqueue(MockResponse().setBody("""{"success":true}"""))
        val provider = provider()

        provider.refresh()
        provider.refresh()

        assertEquals(2, server.requestCount)
    }

    @Test
    fun `vuelve a consultar cuando caduca el TTL`() = runBlocking {
        server.enqueue(MockResponse().setBody(PLAY_STORE_HTML))
        server.enqueue(MockResponse().setBody("""{"success":true}"""))
        val provider = provider()
        provider.refresh()

        now += 25L * 60L * 60L * 1000L
        server.enqueue(MockResponse().setBody("""data:[[["12.12.0"]]]"""))
        server.enqueue(MockResponse().setBody("""{"success":true}"""))
        provider.refresh()

        assertEquals(
            "iPasen/12.12.0(Xiaomi-M2101K6G;ANDROID 13;Scale/2.75)",
            provider.userAgent,
        )
        assertEquals(4, server.requestCount)
    }

    @Test
    fun `no rebaja la version si Google Play publica una anterior`() = runBlocking {
        server.enqueue(MockResponse().setBody("""data:[[["12.9.0"]]]"""))
        val provider = provider()

        provider.refresh()

        assertEquals(FALLBACK_USER_AGENT, provider.userAgent)
        // Solo se consulta la ficha; no se valida una versión anterior.
        assertEquals(1, server.requestCount)
    }

    /**
     * Construye el proveedor apuntando al `MockWebServer` y con un
     * dispositivo fijo.
     *
     * @return El proveedor listo para el test.
     */
    private fun provider(): DefaultPasenUserAgentProvider = DefaultPasenUserAgentProvider(
        context = context,
        httpClient = httpClient,
        playStoreApiClient = PlayStoreApiClient(
            httpClient = httpClient,
            baseUrl = server.url("/").toString().trimEnd('/'),
        ),
        deviceInfo = PasenDeviceInfo(
            manufacturer = "Xiaomi",
            model = "M2101K6G",
            androidRelease = "13",
            density = 2.75f,
        ),
        pasenBaseUrl = server.url("/api/public/").toString(),
        clock = { now },
    )

    private companion object {
        const val PLAY_STORE_HTML = """data:[[["12.11.0"]]]"""
        const val EXPECTED_USER_AGENT =
            "iPasen/12.11.0(Xiaomi-M2101K6G;ANDROID 13;Scale/2.75)"
        const val FALLBACK_USER_AGENT =
            "iPasen/12.10.3(Xiaomi-M2101K6G;ANDROID 13;Scale/2.75)"
    }
}
