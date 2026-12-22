package onion.gh0st.iMoodle.api.playstore

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Tests de [PlayStoreApiClient] contra un `MockWebServer`.
 */
class PlayStoreApiClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: PlayStoreApiClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = PlayStoreApiClient(
            httpClient = OkHttpClient(),
            baseUrl = server.url("/").toString().trimEnd('/'),
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `devuelve la version publicada y pide la ficha de iPasen`() = runBlocking {
        server.enqueue(MockResponse().setBody("""data:[[["12.11.0"]]]"""))

        val version = client.latestVersion()

        assertEquals("12.11.0", version)
        val request = server.takeRequest()
        assertEquals(
            "/store/apps/details?id=${PlayStoreConfig.IPASEN_PACKAGE_NAME}&hl=es&gl=ES",
            request.path,
        )
        assertEquals(PlayStoreConfig.BROWSER_USER_AGENT, request.getHeader("User-Agent"))
        assertEquals(PlayStoreConfig.ACCEPT_LANGUAGE, request.getHeader("Accept-Language"))
    }

    @Test
    fun `falla si Google Play responde con error`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))

        val error = runCatching { client.latestVersion() }.exceptionOrNull()

        assertTrue(error is PlayStoreApiException)
    }

    @Test
    fun `falla si la ficha ya no contiene la version`() = runBlocking {
        server.enqueue(MockResponse().setBody("<html>Sin versión</html>"))

        val error = runCatching { client.latestVersion() }.exceptionOrNull()

        assertTrue(error is PlayStoreApiException)
    }
}
