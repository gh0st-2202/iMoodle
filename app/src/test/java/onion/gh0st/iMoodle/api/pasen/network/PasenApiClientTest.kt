package onion.gh0st.iMoodle.api.pasen.network

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import onion.gh0st.iMoodle.api.pasen.config.PasenConfig
import onion.gh0st.iMoodle.domain.model.pasen.PasenTwoFactorRequiredException
import onion.gh0st.iMoodle.domain.model.session.JuntaCredentials
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Tests de [PasenApiClient] contra un `MockWebServer`.
 *
 * Fijan el comportamiento documentado del APK: cabeceras del
 * interceptor, ausencia de `Accept` en JSON, `Accept` binario en la
 * foto, clasificación de errores por `errors[0].status`, formulario de
 * login con doble factor y renovación del token con `token-renew`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PasenApiClientTest {

    private lateinit var server: MockWebServer
    private lateinit var authSession: PasenAuthSession
    private lateinit var client: PasenApiClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        authSession = PasenAuthSession()
        client = PasenApiClient(
            client = OkHttpClient(),
            baseUrl = server.url("/").toString().trimEnd('/'),
            authSession = authSession,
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
        assertEquals(PasenConfig.ACCEPT_CHARSET, request.getHeader("Accept-Charset"))
        assertFalse(request.getHeader("User-Agent").orEmpty().startsWith("iPasen/"))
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
        with(error as PasenApiException) {
            assertEquals(406, httpCode)
            assertEquals(PasenApiException.Kind.UNKNOWN, kind)
        }
    }

    @Test
    fun `las peticiones JSON no envían Accept ni User-Agent de iPasen`() = runTest {
        server.enqueue(MockResponse().setBody("""{"success":true,"data":[]}"""))

        client.getDatosAlumno(token = "token", enrollment = "123")

        val request = server.takeRequest()
        assertNull(request.getHeader("Accept"))
        assertEquals("Bearer token", request.getHeader("Authorization"))
        assertEquals(PasenConfig.ACCEPT_CHARSET, request.getHeader("Accept-Charset"))
        assertFalse(request.getHeader("User-Agent").orEmpty().startsWith("iPasen/"))
    }

    @Test
    fun `getFaltas pide el endpoint correcto con enrollment y cabeceras`() = runTest {
        server.enqueue(
            MockResponse().setBody("""{"success":true,"data":[]}"""),
        )

        val body = client.getFaltas(token = "token", enrollment = "123")

        assertEquals("""{"success":true,"data":[]}""", body)
        val request = server.takeRequest()
        assertEquals("/faltas/get-faltas?enrollment=123", request.path)
        assertEquals("Bearer token", request.getHeader("Authorization"))
        assertEquals(PasenConfig.ACCEPT_CHARSET, request.getHeader("Accept-Charset"))
    }

    @Test
    fun `getFaltas falla si el servidor responde con error`() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"success":false}"""))

        val error = runCatching {
            client.getFaltas(token = "token", enrollment = "123")
        }.exceptionOrNull()

        assertTrue(error is PasenApiException)
        with(error as PasenApiException) {
            assertEquals(PasenApiException.Kind.UNAUTHORIZED, kind)
            assertEquals("401", status)
            assertEquals(401, httpCode)
        }
    }

    @Test
    fun `getActividadesEvaluables pide el endpoint con enrollment y sin idConvo`() = runTest {
        server.enqueue(MockResponse().setBody("""{"success":true,"data":[]}"""))

        val body = client.getActividadesEvaluables(token = "token", enrollment = "123")

        assertEquals("""{"success":true,"data":[]}""", body)
        val request = server.takeRequest()
        assertEquals(
            "/seguimiento/get-actividades-evaluables-criterios?enrollment=123",
            request.path,
        )
        assertEquals("Bearer token", request.getHeader("Authorization"))
        assertEquals(PasenConfig.ACCEPT_CHARSET, request.getHeader("Accept-Charset"))
        assertNull(request.getHeader("Accept"))
    }

    @Test
    fun `getActividadesEvaluables añade idConvo solo cuando se indica`() = runTest {
        server.enqueue(MockResponse().setBody("""{"success":true,"data":[]}"""))
        server.enqueue(MockResponse().setBody("""{"success":true,"data":[]}"""))

        client.getActividadesEvaluables(token = "token", enrollment = "123", idConvo = 7)
        client.getActividadesEvaluables(token = "token", enrollment = "123", idConvo = null)

        assertEquals(
            "/seguimiento/get-actividades-evaluables-criterios?enrollment=123&idConvo=7",
            server.takeRequest().path,
        )
        assertEquals(
            "/seguimiento/get-actividades-evaluables-criterios?enrollment=123",
            server.takeRequest().path,
        )
    }

    @Test
    fun `getActividadesEvaluables clasifica status 90 como matricula incorrecta`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody(
                    """
                    {
                      "data": null,
                      "errors": [{"status": "90", "detail": "Matrícula incorrecta"}]
                    }
                    """.trimIndent(),
                ),
        )

        val error = runCatching {
            client.getActividadesEvaluables(token = "token", enrollment = "123")
        }.exceptionOrNull() as PasenApiException

        assertEquals(PasenApiException.Kind.ENROLLMENT_WRONG, error.kind)
        assertEquals("90", error.status)
        assertEquals("Matrícula incorrecta", error.detail)
        assertEquals(400, error.httpCode)
    }

    @Test
    fun `clasifica por errors status aunque el HTTP sea distinto`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(500)
                .setBody(
                    """
                    {
                      "data": null,
                      "errors": [
                        {"status": "401", "detail": "No tiene acceso a esta operación."}
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val error = runCatching {
            client.getFaltas(token = "token", enrollment = "123")
        }.exceptionOrNull() as PasenApiException

        with(error) {
            assertEquals(PasenApiException.Kind.UNAUTHORIZED, kind)
            assertEquals("401", status)
            assertEquals("No tiene acceso a esta operación.", detail)
            assertEquals("No tiene acceso a esta operación.", message)
            assertEquals(500, httpCode)
            assertTrue(isUnauthorized)
        }
    }

    @Test
    fun `login envía formulario con doble factor y User-Agent de iPasen sin Bearer`() = runTest {
        server.enqueue(MockResponse().setBody("""{"access_token":"token-nuevo"}"""))

        val token = client.login(
            credentials = JuntaCredentials("usuario", "clave"),
            twoFactorAuthToken = "temp",
            twoFactorAuthCode = "123456",
            trustDevice = true,
        )

        assertEquals("token-nuevo", token)
        val request = server.takeRequest()
        assertEquals("/security/oauth/token", request.path)
        assertNull(request.getHeader("Authorization"))
        assertEquals(PasenConfig.defaultUserAgent(), request.getHeader("User-Agent"))
        assertEquals(PasenConfig.ACCEPT_CHARSET, request.getHeader("Accept-Charset"))
        assertTrue(request.getHeader("Content-Type").orEmpty().startsWith(PasenConfig.OAUTH_CONTENT_TYPE))
        val body = request.body.readUtf8()
        assertTrue(body.contains("username=usuario"))
        assertTrue(body.contains("password=clave"))
        assertTrue(body.contains("grant_type=password"))
        assertTrue(body.contains("scope=${PasenConfig.SCOPE}"))
        assertTrue(body.contains("client_id=${PasenConfig.CLIENT_ID}"))
        assertTrue(body.contains("2FactorAuthToken=temp"))
        assertTrue(body.contains("2FactorAuthCode=123456"))
        assertTrue(body.contains("trustDevice=true"))
    }

    @Test
    fun `login omite los campos de doble factor cuando son nulos`() = runTest {
        server.enqueue(MockResponse().setBody("""{"access_token":"token"}"""))

        client.login(JuntaCredentials("usuario", "clave"))

        val body = server.takeRequest().body.readUtf8()
        assertFalse(body.contains("2FactorAuthToken"))
        assertFalse(body.contains("2FactorAuthCode"))
        assertFalse(body.contains("trustDevice"))
    }

    @Test
    fun `login 412 guarda el desafío y pide el código de doble factor`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(412)
                .setBody(
                    """
                    {
                      "data": {"sendTo": "***678", "twoFactorAuthToken": "temp-token"},
                      "errors": [{"status": "412", "detail": "Requiere doble factor"}]
                    }
                    """.trimIndent(),
                ),
        )

        val error = runCatching {
            client.login(JuntaCredentials("usuario", "clave"))
        }.exceptionOrNull()

        assertTrue(error is PasenTwoFactorRequiredException)
        assertEquals("***678", (error as PasenTwoFactorRequiredException).sendTo)
        assertEquals("***678", authSession.challenge()?.sendTo)
        assertNull(authSession.validToken())
    }

    @Test
    fun `login reutiliza el token vigente sin volver a la red`() = runTest {
        server.enqueue(
            MockResponse().setBody("""{"access_token":"token-1","expires_in":1800}"""),
        )

        val first = client.login(JuntaCredentials("usuario", "clave"))
        val second = client.login(JuntaCredentials("usuario", "clave"))

        assertEquals("token-1", first)
        assertEquals("token-1", second)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `completeTwoFactor envía el token temporal y el código pendientes`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(412)
                .setBody(
                    """
                    {
                      "data": {"sendTo": "***678", "twoFactorAuthToken": "temp-token"},
                      "errors": [{"status": "412", "detail": "Requiere doble factor"}]
                    }
                    """.trimIndent(),
                ),
        )
        runCatching { client.login(JuntaCredentials("usuario", "clave")) }
        server.enqueue(MockResponse().setBody("""{"access_token":"token-final"}"""))

        val token = client.completeTwoFactor(code = "123456", trustDevice = true)

        assertEquals("token-final", token)
        assertEquals("token-final", authSession.validToken())
        server.takeRequest()
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body.contains("2FactorAuthToken=temp-token"))
        assertTrue(body.contains("2FactorAuthCode=123456"))
        assertTrue(body.contains("trustDevice=true"))
    }

    @Test
    fun `una petición de datos con 412 guarda el desafío e invalida el token`() = runTest {
        server.enqueue(
            MockResponse().setBody("""{"access_token":"token","expires_in":1800}"""),
        )
        client.login(JuntaCredentials("usuario", "clave"))
        server.enqueue(
            MockResponse()
                .setResponseCode(412)
                .setBody(
                    """
                    {
                      "data": {"sendTo": "***678", "twoFactorAuthToken": "temp-token"},
                      "errors": [{"status": "412", "detail": "Requiere doble factor"}]
                    }
                    """.trimIndent(),
                ),
        )

        val error = runCatching {
            client.getFaltas(token = "token", enrollment = "123")
        }.exceptionOrNull()

        assertTrue(error is PasenTwoFactorRequiredException)
        assertEquals("***678", authSession.challenge()?.sendTo)
        assertNull(authSession.validToken())
    }

    @Test
    fun `login traduce los errores conocidos 90 y 92`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"data":null,"errors":[{"status":"90","detail":"Credenciales incorrectas"}]}"""),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"data":null,"errors":[{"status":"92","detail":"Usuario bloqueado"}]}"""),
        )

        val incorrect = runCatching {
            client.login(JuntaCredentials("usuario", "mala"))
        }.exceptionOrNull() as PasenApiException
        val blocked = runCatching {
            client.login(JuntaCredentials("usuario", "clave"))
        }.exceptionOrNull() as PasenApiException

        assertEquals(PasenApiException.Kind.USER_INCORRECT, incorrect.kind)
        assertEquals("90", incorrect.status)
        assertEquals(PasenApiException.Kind.USER_BLOCKED, blocked.kind)
        assertEquals("92", blocked.status)
    }

    @Test
    fun `token-renew se guarda y se usa en la siguiente petición`() = runTest {
        server.enqueue(
            MockResponse()
                .setHeader("token-renew", "renovado")
                .setBody(
                    """
                    {
                      "success": true,
                      "data": {
                        "enrollments": [
                          {"enrollment": "123", "centerCode": "41000000", "description": "IES Test"}
                        ]
                      }
                    }
                    """.trimIndent(),
                ),
        )
        server.enqueue(MockResponse().setBody("""{"success":true,"data":[]}"""))

        val enrollment = client.getSessionInfo("inicial")
        client.getDatosAlumno(token = "inicial", enrollment = enrollment.id)

        assertEquals("123", enrollment.id)
        assertEquals("41000000", enrollment.centerCode)
        assertEquals("IES Test", enrollment.centerName)
        val first = server.takeRequest()
        assertEquals("Bearer inicial", first.getHeader("Authorization"))
        val second = server.takeRequest()
        assertEquals("Bearer renovado", second.getHeader("Authorization"))
    }

    @Test
    fun `info-session usa sons si el perfil no trae enrollments`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "success": false,
                  "data": {
                    "typeProfile": "PAD",
                    "enrollments": [],
                    "sons": [
                      {"enrollment": "456", "centerCode": "41000000", "description": "IES Hijo"}
                    ]
                  }
                }
                """.trimIndent(),
            ),
        )

        val enrollment = client.getSessionInfo("token")

        assertEquals("456", enrollment.id)
        assertEquals("41000000", enrollment.centerCode)
        assertEquals("IES Hijo", enrollment.centerName)
    }
}
