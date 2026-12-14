package onion.gh0st.iMoodle.data.auth

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.domain.model.session.JuntaCredentials
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests de [EncryptedCredentialsStore].
 *
 * La contraseña de la Junta solo debe leerse si están las dos partes
 * de la credencial; un almacén a medias se trata como vacío.
 */
@RunWith(RobolectricTestRunner::class)
class EncryptedCredentialsStoreTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val cipher = mockk<KeystoreCipher>(relaxed = true)
    private val store = EncryptedCredentialsStore(context, cipher)

    init {
        every { cipher.encrypt(any()) } answers { "enc:${firstArg<String>()}" }
        every { cipher.decrypt(any()) } answers {
            firstArg<String>().takeIf { it.startsWith("enc:") }?.removePrefix("enc:")
        }
    }

    @Before
    fun setUp() = runTest {
        store.clear()
    }

    @Test
    fun `there are no credentials by default`() = runTest {
        assertNull(store.load())
    }

    @Test
    fun `credentials are saved and loaded`() = runTest {
        val credentials = JuntaCredentials(username = "12345678Z", password = "secreto")

        store.save(credentials)

        assertEquals(credentials, store.load())
    }

    @Test
    fun `saving again replaces the previous credentials`() = runTest {
        store.save(JuntaCredentials("viejo", "1234"))
        val fresh = JuntaCredentials("nuevo", "5678")

        store.save(fresh)

        assertEquals(fresh, store.load())
    }

    @Test
    fun `clear removes the credentials`() = runTest {
        store.save(JuntaCredentials("12345678Z", "secreto"))

        store.clear()

        assertNull(store.load())
    }

    @Test
    fun `a half stored credential is ignored`() = runTest {
        val encryptedUsername = cipher.encrypt("12345678Z")
        context.getSharedPreferences("imoodle_credentials_v2", Context.MODE_PRIVATE)
            .edit()
            .putString("username", encryptedUsername)
            .commit()

        assertNull(store.load())
    }
}
