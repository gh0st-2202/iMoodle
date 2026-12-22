package onion.gh0st.iMoodle.data.auth

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.api.moodle.auth.StoredCasCookie
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.security.GeneralSecurityException

/**
 * Tests de [EncryptedCasCookieStore].
 *
 * Comprueban el guardado por provincia, la recuperación con todos sus
 * atributos (incluida la URI de las cookies *host-only*) y el borrado.
 */
@RunWith(RobolectricTestRunner::class)
class EncryptedCasCookieStoreTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val cipher = mockk<KeystoreCipher>(relaxed = true)
    private val store = EncryptedCasCookieStore(context, cipher)

    init {
        every { cipher.encrypt(any()) } answers { "enc:${firstArg<String>()}" }
        every { cipher.decrypt(any()) } answers {
            firstArg<String>().takeIf { it.startsWith("enc:") }?.removePrefix("enc:")
        }
    }

    @Before
    fun setUp() = runTest {
        store.clear("cordoba")
        store.clear("sevilla")
    }

    @Test
    fun `cookies are saved and loaded with every attribute`() = runTest {
        val cookies = listOf(
            storedCookie(name = "MoodleSession", value = "abc", uri = "https://moodle.example.com"),
            storedCookie(name = "JSESSIONID", value = "xyz", uri = "https://sso.example.com", secure = false),
        )

        store.save("cordoba", cookies)

        assertEquals(cookies, store.load("cordoba"))
    }

    @Test
    fun `a province without cookies returns an empty list`() = runTest {
        assertTrue(store.load("cordoba").isEmpty())
    }

    @Test
    fun `saving an empty list removes the stored cookies`() = runTest {
        store.save("cordoba", listOf(storedCookie()))

        store.save("cordoba", emptyList())

        assertTrue(store.load("cordoba").isEmpty())
    }

    @Test
    fun `clear removes only the requested province`() = runTest {
        store.save("cordoba", listOf(storedCookie(name = "cordoba")))
        store.save("sevilla", listOf(storedCookie(name = "sevilla")))

        store.clear("cordoba")

        assertTrue(store.load("cordoba").isEmpty())
        assertEquals("sevilla", store.load("sevilla").single().name)
    }

    @Test
    fun `a decryption failure is treated as no cookies`() = runTest {
        store.save("cordoba", listOf(storedCookie()))

        val failingCipher = mockk<KeystoreCipher>(relaxed = true)
        every { failingCipher.decrypt(any()) } throws GeneralSecurityException("clave perdida")
        val failingStore = EncryptedCasCookieStore(context, failingCipher)

        assertTrue(failingStore.load("cordoba").isEmpty())
    }

    /**
     * Construye una cookie de prueba.
     *
     * @param name Nombre de la cookie.
     * @param value Valor de la cookie.
     * @param uri URI con la que se registró.
     * @param secure Si solo debe viajar por HTTPS.
     * @return La cookie lista para guardar.
     */
    private fun storedCookie(
        name: String = "MoodleSession",
        value: String = "abc",
        uri: String = "https://moodle.example.com",
        secure: Boolean = true,
    ) = StoredCasCookie(
        uri = uri,
        name = name,
        value = value,
        domain = null,
        path = "/",
        secure = secure,
        httpOnly = true,
        maxAge = -1,
        version = 1,
    )
}
