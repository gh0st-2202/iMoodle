package onion.gh0st.iMoodle.api.moodle.auth

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import onion.gh0st.iMoodle.api.moodle.config.MoodleConfig
import onion.gh0st.iMoodle.domain.model.session.Provincia
import onion.gh0st.iMoodle.fakes.FakeCasCookieStore
import onion.gh0st.iMoodle.fakes.FakeHttp
import onion.gh0st.iMoodle.fakes.TestSessions
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.HttpCookie
import java.net.URI
import java.util.Base64

/**
 * Tests de [SessionTokenRefresher].
 *
 * Verifican el orden de las estrategias: primero la sesión del CAS, y
 * solo si ya no sirve, el login con credenciales.
 */
class SessionTokenRefresherTest {

    private val config = MoodleConfig(provinciaSlug = Provincia.CORDOBA.slug)
    private val cookieStore = FakeCasCookieStore()

    @Test
    fun `a valid cas session refreshes the token without a full login`() = runTest {
        val credentialsRefresher = mockk<CasCredentialsTokenRefresher>(relaxed = true)
        val cookieManager = CookieManager(UriAwareCookieStore(), CookiePolicy.ACCEPT_ALL)
        cookieManager.cookieStore.add(
            URI.create("https://moodle.example.com/centros/cordoba"),
            HttpCookie("MoodleSession", "viva").apply { secure = true },
        )
        val refresher = createRefresher(
            client = FakeHttp.client { request ->
                FakeHttp.redirect(request, locationForToken("cookie-token"))
            },
            credentialsRefresher = credentialsRefresher,
            cookieManager = cookieManager,
        )

        assertEquals("cookie-token", refresher.refresh())
        assertEquals("viva", cookieStore.load(Provincia.CORDOBA.slug).single().value)
        coVerify(exactly = 0) { credentialsRefresher.loginWithStoredCredentials() }
    }

    @Test
    fun `an expired cas session falls back to the stored credentials`() = runTest {
        val freshSession = TestSessions.moodle(token = "cred-token")
        freshSession.cookieManager.cookieStore.add(
            URI.create("https://moodle.example.com/centros/cordoba"),
            HttpCookie("MoodleSession", "nueva").apply { secure = true },
        )
        val credentialsRefresher = mockk<CasCredentialsTokenRefresher>()
        coEvery { credentialsRefresher.loginWithStoredCredentials() } returns freshSession
        val cookieManager = CookieManager(UriAwareCookieStore(), CookiePolicy.ACCEPT_ALL)
        val refresher = createRefresher(
            client = FakeHttp.client { request -> FakeHttp.response(request, "", code = 401) },
            credentialsRefresher = credentialsRefresher,
            cookieManager = cookieManager,
        )

        assertEquals("cred-token", refresher.refresh())
        assertEquals("nueva", cookieManager.cookieStore.cookies.single().value)
        assertEquals("nueva", cookieStore.load(Provincia.CORDOBA.slug).single().value)
    }

    /**
     * Construye el refresher con las dependencias del test.
     *
     * @param client Cliente HTTP falso.
     * @param credentialsRefresher Estrategia de último recurso.
     * @param cookieManager Tarro de la sesión viva.
     * @return El refresher listo.
     */
    private fun createRefresher(
        client: OkHttpClient,
        credentialsRefresher: CasCredentialsTokenRefresher,
        cookieManager: CookieManager = CookieManager(UriAwareCookieStore(), CookiePolicy.ACCEPT_ALL),
    ) = SessionTokenRefresher(
        provincia = Provincia.CORDOBA,
        config = config,
        cookieManager = cookieManager,
        sessionClient = client,
        credentialsRefresher = credentialsRefresher,
        cookieStore = cookieStore,
    )

    /**
     * Construye una cabecera `Location` de `launch.php` con un token.
     *
     * @param token Token que debe devolver Moodle.
     * @return La URL `moodlemobile://token=...`.
     */
    private fun locationForToken(token: String): String {
        val payload = "firma:::$token:::privado"
        val encoded = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(payload.toByteArray(Charsets.UTF_8))
        return "moodlemobile://token=$encoded"
    }
}
