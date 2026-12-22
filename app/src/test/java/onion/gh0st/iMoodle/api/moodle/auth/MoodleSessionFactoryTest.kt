package onion.gh0st.iMoodle.api.moodle.auth

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import onion.gh0st.iMoodle.domain.model.session.Provincia
import onion.gh0st.iMoodle.fakes.FakeCasCookieStore
import onion.gh0st.iMoodle.fakes.FakeCredentialsStore
import onion.gh0st.iMoodle.fakes.TestSessions
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Tests de [MoodleSessionFactory].
 *
 * El caso importante para el aviso de «nuevo inicio de sesión» es el
 * arranque en frío: la sesión viva debe recuperar las cookies guardadas
 * para poder refrescar el token sin repetir el login completo.
 */
class MoodleSessionFactoryTest {

    private val cookieStore = FakeCasCookieStore()
    private val factory = MoodleSessionFactory(
        httpClient = OkHttpClient(),
        credentialsStore = FakeCredentialsStore(),
        cookieHandover = AuthCookieHandover(),
        cookieStore = cookieStore,
    )

    @Test
    fun `a cold start reattaches the persisted cookies`() = runTest {
        cookieStore.save(
            Provincia.CORDOBA.slug,
            listOf(
                StoredCasCookie(
                    uri = "https://moodle.example.com/centros/cordoba",
                    name = "MoodleSession",
                    value = "viva",
                    domain = null,
                    path = "/",
                    secure = true,
                    httpOnly = true,
                    maxAge = -1,
                    version = 1,
                ),
            ),
        )

        val session = factory.create(TestSessions.context(provincia = Provincia.CORDOBA))

        val cookies = session.cookieManager.cookieStore.cookies
        assertEquals(1, cookies.size)
        assertEquals("MoodleSession", cookies.single().name)
        assertEquals("viva", cookies.single().value)
    }

    @Test
    fun `cookies from a fresh login take precedence over the stored ones`() = runTest {
        cookieStore.save(
            Provincia.CORDOBA.slug,
            listOf(storedCookie(value = "antigua")),
        )
        val handover = AuthCookieHandover()
        handover.store(Provincia.CORDOBA.slug, listOf(storedCookie(value = "nueva")))
        val factoryWithHandover = MoodleSessionFactory(
            httpClient = OkHttpClient(),
            credentialsStore = FakeCredentialsStore(),
            cookieHandover = handover,
            cookieStore = cookieStore,
        )

        val session = factoryWithHandover.create(TestSessions.context(provincia = Provincia.CORDOBA))

        assertEquals("nueva", session.cookieManager.cookieStore.cookies.single().value)
    }

    /**
     * Construye una cookie de sesión de prueba.
     *
     * @param value Valor de la cookie.
     * @return La cookie lista para el almacén.
     */
    private fun storedCookie(value: String) = StoredCasCookie(
        uri = "https://moodle.example.com/centros/cordoba",
        name = "MoodleSession",
        value = value,
        domain = null,
        path = "/",
        secure = true,
        httpOnly = true,
        maxAge = -1,
        version = 1,
    )
}
