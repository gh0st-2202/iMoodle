package onion.gh0st.iMoodle.data.auth

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.domain.model.session.StoredSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests de [EncryptedTokenStore].
 *
 * Cubren el guardado por provincia, la recuperación de la sesión más
 * reciente y el borrado selectivo o total.
 */
@RunWith(RobolectricTestRunner::class)
class EncryptedTokenStoreTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val cipher = mockk<KeystoreCipher>(relaxed = true)
    private val store = EncryptedTokenStore(context, cipher)

    init {
        every { cipher.encrypt(any()) } answers { "enc:${firstArg<String>()}" }
        every { cipher.decrypt(any()) } answers {
            firstArg<String>().takeIf { it.startsWith("enc:") }?.removePrefix("enc:")
        }
    }

    @Before
    fun setUp() = runTest {
        store.clearAll()
    }

    @Test
    fun `a session is saved and loaded by province`() = runTest {
        val session = storedSession(provincia = "cordoba", lastUsedAt = 10L)

        store.save(session)

        assertEquals(session, store.load("cordoba"))
    }

    @Test
    fun `an unknown province has no session`() = runTest {
        assertNull(store.load("sevilla"))
    }

    @Test
    fun `most recent returns the latest used session`() = runTest {
        store.save(storedSession(provincia = "cordoba", lastUsedAt = 10L))
        store.save(storedSession(provincia = "sevilla", lastUsedAt = 30L))
        store.save(storedSession(provincia = "malaga", lastUsedAt = 20L))

        assertEquals("sevilla", store.mostRecent()?.provinciaSlug)
    }

    @Test
    fun `clear removes only one province`() = runTest {
        store.save(storedSession(provincia = "cordoba", lastUsedAt = 10L))
        store.save(storedSession(provincia = "sevilla", lastUsedAt = 20L))

        store.clear("cordoba")

        assertNull(store.load("cordoba"))
        assertEquals("sevilla", store.load("sevilla")?.provinciaSlug)
    }

    @Test
    fun `clear all removes every session`() = runTest {
        store.save(storedSession(provincia = "cordoba", lastUsedAt = 10L))
        store.save(storedSession(provincia = "sevilla", lastUsedAt = 20L))

        store.clearAll()

        assertNull(store.load("cordoba"))
        assertNull(store.load("sevilla"))
        assertNull(store.mostRecent())
    }

    private fun storedSession(
        provincia: String,
        lastUsedAt: Long,
    ) = StoredSession(
        provinciaSlug = provincia,
        user = "jdoe",
        wstoken = "token-$provincia",
        lastUsedAt = lastUsedAt,
        userId = 42,
    )
}
