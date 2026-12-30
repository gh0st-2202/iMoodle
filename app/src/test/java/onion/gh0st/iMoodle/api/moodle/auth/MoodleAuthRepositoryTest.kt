package onion.gh0st.iMoodle.api.moodle.auth

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import onion.gh0st.iMoodle.api.moodle.auth.AuthCookieHandover
import onion.gh0st.iMoodle.api.moodle.auth.StoredCasCookie
import onion.gh0st.iMoodle.api.moodle.config.MoodleConfig
import onion.gh0st.iMoodle.domain.model.session.JuntaCredentials
import onion.gh0st.iMoodle.domain.model.session.Provincia
import onion.gh0st.iMoodle.domain.model.session.StoredSession
import onion.gh0st.iMoodle.fakes.FakeCasCookieStore
import onion.gh0st.iMoodle.fakes.FakeCredentialsStore
import onion.gh0st.iMoodle.fakes.FakeHttp
import onion.gh0st.iMoodle.fakes.FakeTokenStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Base64

/**
 * Tests de [MoodleAuthRepository.tryAutoLogin].
 *
 * El caso crítico es el arranque **sin red**: cualquier excepción al
 * validar el token debe interpretarse como "sin conexión", no como
 * "token inválido". Si se interpretara como inválido, la app borraría
 * la sesión guardada y el usuario perdería el acceso a sus datos
 * cacheados.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MoodleAuthRepositoryTest {

    /** Almacén de tokens de prueba. */
    private val tokenStore = FakeTokenStore()

    /** Almacén de credenciales de prueba. */
    private val credentialsStore = FakeCredentialsStore()

    /** Almacén de cookies del CAS de prueba. */
    private val cookieStore = FakeCasCookieStore()

    /**
     * Construye el repositorio con las dependencias por defecto.
     *
     * @param client Cliente HTTP que decide las respuestas.
     * @return El repositorio listo para test.
     */
    private fun createRepo(client: OkHttpClient): MoodleAuthRepository =
        MoodleAuthRepository(
            tokenStore = tokenStore,
            credentialsStore = credentialsStore,
            httpClient = client,
            cookieHandover = AuthCookieHandover(),
            cookieStore = cookieStore,
        )

    /**
     * Guarda una sesión de prueba en el almacén.
     *
     * @param token Token a guardar.
     */
    private suspend fun seedStored(token: String = "tok") {
        tokenStore.save(
            StoredSession(
                provinciaSlug = Provincia.CORDOBA.slug,
                user = "jdoe",
                wstoken = token,
                lastUsedAt = 1L,
                userId = 7,
            ),
        )
    }

    @Test
    fun `no stored session returns null without touching the network`() = runTest {
        var callCount = 0
        val repo = createRepo(FakeHttp.client { callCount++; error("no debe llamar") })

        assertNull(repo.tryAutoLogin())
        assertEquals(0, callCount)
    }

    @Test
    fun `offline start keeps the stored session and recovers it`() = runTest {
        seedStored()
        val repo = createRepo(FakeHttp.client { throw UnknownHostException("offline") })

        val recoveredSession = repo.tryAutoLogin()

        assertNotNull("Sin red la sesión debe recuperarse igualmente", recoveredSession)
        assertEquals(Provincia.CORDOBA, recoveredSession!!.provincia)
        assertEquals(7, recoveredSession.userId)
        assertNotNull(
            "El token no debe borrarse sin red",
            tokenStore.load(Provincia.CORDOBA.slug),
        )
    }

    @Test
    fun `timeout also keeps the stored session`() = runTest {
        seedStored()
        val repo = createRepo(FakeHttp.client { throw SocketTimeoutException("slow") })

        assertNotNull(repo.tryAutoLogin())
        assertNotNull(tokenStore.load(Provincia.CORDOBA.slug))
    }

    @Test
    fun `token rejected by moodle clears the stored session`() = runTest {
        seedStored()
        val repo = createRepo(
            FakeHttp.client { FakeHttp.response(it, FakeHttp.INVALID_TOKEN_JSON) },
        )

        assertNull(repo.tryAutoLogin())
        assertNull(tokenStore.load(Provincia.CORDOBA.slug))
    }

    @Test
    fun `invalid token with a transient refresh failure keeps the stored session`() = runTest {
        seedStored()
        credentialsStore.save(JuntaCredentials("jdoe", "secret"))
        val repo = createRepo(
            FakeHttp.client { request ->
                if (request.url.encodedPath.endsWith("server.php")) {
                    FakeHttp.response(request, FakeHttp.INVALID_TOKEN_JSON)
                } else {
                    throw UnknownHostException("offline")
                }
            },
        )

        val recoveredSession = repo.tryAutoLogin()

        assertNotNull(
            "Un fallo transitorio del refresco no debe borrar la sesión",
            recoveredSession,
        )
        assertNotNull(tokenStore.load(Provincia.CORDOBA.slug))
    }

    @Test
    fun `valid token recovers the session and keeps it stored`() = runTest {
        seedStored()
        val repo = createRepo(
            FakeHttp.client { FakeHttp.response(it, """{"sitename":"Aulas"}""") },
        )

        val recoveredSession = repo.tryAutoLogin()

        assertNotNull(recoveredSession)
        assertEquals("jdoe", recoveredSession!!.user)
        assertNotNull(tokenStore.load(Provincia.CORDOBA.slug))
    }

    @Test
    fun `server error page is not mistaken for an invalid token`() = runTest {
        seedStored()
        val repo = createRepo(
            FakeHttp.client { FakeHttp.response(it, "<html>Bad gateway</html>", code = 502) },
        )

        assertNotNull(repo.tryAutoLogin())
        assertNotNull(tokenStore.load(Provincia.CORDOBA.slug))
    }

    @Test
    fun `http unauthorized clears the stored session`() = runTest {
        seedStored()
        val repo = createRepo(
            FakeHttp.client { FakeHttp.response(it, "", code = 401) },
        )

        assertNull(repo.tryAutoLogin())
        assertNull(tokenStore.load(Provincia.CORDOBA.slug))
    }

    @Test
    fun `http forbidden clears the stored session`() = runTest {
        seedStored()
        val repo = createRepo(
            FakeHttp.client { FakeHttp.response(it, "", code = 403) },
        )

        assertNull(repo.tryAutoLogin())
        assertNull(tokenStore.load(Provincia.CORDOBA.slug))
    }

    @Test
    fun `http not found keeps the stored session`() = runTest {
        seedStored()
        val repo = createRepo(
            FakeHttp.client { FakeHttp.response(it, "", code = 404) },
        )

        assertNotNull(repo.tryAutoLogin())
        assertNotNull(tokenStore.load(Provincia.CORDOBA.slug))
    }

    @Test
    fun `token is sent in the form body as POST without query`() = runTest {
        seedStored(token = "a b+c")
        var requestMethod = ""
        var requestUrl = ""
        var sentToken: String? = null
        var sentFunction: String? = null
        var sentFormat: String? = null
        val repo = createRepo(
            FakeHttp.client { request ->
                requestMethod = request.method
                requestUrl = request.url.toString()
                sentToken = formValue(request, "wstoken")
                sentFunction = formValue(request, "wsfunction")
                sentFormat = formValue(request, "moodlewsrestformat")
                FakeHttp.response(request, "{}")
            },
        )

        repo.tryAutoLogin()

        assertEquals("POST", requestMethod)
        assertEquals(
            "${MoodleConfig(provinciaSlug = "cordoba").moodleBase}/webservice/rest/server.php",
            requestUrl,
        )
        assertFalse("La URL no debe llevar query", requestUrl.contains("?"))
        assertEquals("a b+c", sentToken)
        assertEquals("core_webservice_get_site_info", sentFunction)
        assertEquals("json", sentFormat)
    }

    @Test
    fun `an invalid token is refreshed with the saved cas cookies without a new login`() = runTest {
        seedStored()
        cookieStore.save(Provincia.CORDOBA.slug, listOf(moodleSessionCookie()))
        var loginAttempted = false
        val repo = createRepo(
            FakeHttp.client { request ->
                when {
                    request.url.encodedPath.endsWith("server.php") ->
                        FakeHttp.response(request, FakeHttp.INVALID_TOKEN_JSON)
                    request.url.encodedPath.endsWith("launch.php") ->
                        FakeHttp.redirect(request, locationForToken("fresh-token"))
                    else -> {
                        loginAttempted = true
                        FakeHttp.response(request, "", code = 500)
                    }
                }
            },
        )

        val recovered = repo.tryAutoLogin()

        assertEquals("fresh-token", recovered?.wstoken)
        assertEquals("fresh-token", tokenStore.load(Provincia.CORDOBA.slug)?.wstoken)
        assertFalse("Las cookies válidas no deben provocar un login completo", loginAttempted)
    }

    /**
     * Lee el valor de un campo del cuerpo de una petición `POST`.
     *
     * @param request Petición con cuerpo `application/x-www-form-urlencoded`.
     * @param name Nombre del campo.
     * @return El valor enviado, o `null` si no existe.
     */
    private fun formValue(request: Request, name: String): String? {
        val form = request.body as? FormBody ?: return null
        val index = (0 until form.size).firstOrNull { form.name(it) == name } ?: return null
        return form.value(index)
    }

    /**
     * Construye una cookie `MoodleSession` de prueba.
     *
     * @return La cookie lista para guardar en el almacén falso.
     */
    private fun moodleSessionCookie() = StoredCasCookie(
        uri = "https://moodle.example.com",
        name = "MoodleSession",
        value = "viva",
        domain = null,
        path = "/",
        secure = true,
        httpOnly = true,
        maxAge = -1,
        version = 1,
    )

    /**
     * Construye una cabecera `Location` de `launch.php` con un token.
     *
     * @param token Token que debe devolver Moodle.
     * @return La URL `moodlemobile://token=...` codificada en Base64 URL-safe.
     */
    private fun locationForToken(token: String): String {
        val payload = "firma:::$token:::privado"
        val encoded = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(payload.toByteArray(Charsets.UTF_8))
        return "moodlemobile://token=$encoded"
    }
}