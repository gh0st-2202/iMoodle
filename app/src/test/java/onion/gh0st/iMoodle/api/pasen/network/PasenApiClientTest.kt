package onion.gh0st.iMoodle.api.pasen.network

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import onion.gh0st.iMoodle.api.pasen.config.PasenConfig
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Tests de [PasenApiClient] contra un `MockWebServer`.
 *
 * La foto del alumno se sirve en un endpoint binario que **no**
 * negocia el `Accept` JSON de la API: con ese tipo MIME responde
 * HTTP 406. Estos tests fijan la cabecera correcta para que la
 * regresión no vuelva a colarse.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PasenApiClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: PasenApiClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = PasenApiClient(
            client = OkHttpClient(),
            baseUrl = server.url("/").toString().trimEnd('/'),
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `getImagenAlumno pide application octet-stream y devuelve los bytes`() = runTest {
        val image = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0x01, 0x02)
        server.enqueue(MockResponse().setBody(Buffer().write(image)))

        val result = client.getImagenAlumno(token = "token", enrollment = "123")

        assertArrayEquals(image, result)
        val request = server.takeRequest()
        assertEquals("/seguimiento/imagen-alumno?enrollment=123", request.path)
        assertEquals(PasenConfig.IMAGE_CONTENT_TYPE, request.getHeader("Accept"))
        assertEquals("Bearer token", request.getHeader("Authorization"))
        assertEquals(PasenConfig.USER_AGENT, request.getHeader("User-Agent"))
    }

    @Test
    fun `getImagenAlumno falla si el servidor responde 406`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(406)
                .setHeader("Content-Type", "application/problem+json")
                .setBody("""{"status":406}"""),
        )

        val error = runCatching {
            client.getImagenAlumno(token = "token", enrollment = "123")
        }.exceptionOrNull()

        assertTrue(error is PasenApiException)
    }

    @Test
    fun `las peticiones JSON conservan el Accept de la API`() = runTest {
        server.enqueue(MockResponse().setBody("""{"success":true,"data":[]}"""))

        client.getDatosAlumno(token = "token", enrollment = "123")

        val request = server.takeRequest()
        assertEquals(PasenConfig.API_CONTENT_TYPE, request.getHeader("Accept"))
    }
}
