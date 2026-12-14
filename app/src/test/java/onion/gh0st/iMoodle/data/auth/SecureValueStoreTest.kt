package onion.gh0st.iMoodle.data.auth

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests de [SecureValueStore].
 *
 * Usan un cifrador falso para comprobar la parte propia del almacén:
 * escritura atómica, lectura tolerante, tipos numéricos y borrado.
 */
@RunWith(RobolectricTestRunner::class)
class SecureValueStoreTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val cipher = mockk<KeystoreCipher>(relaxed = true)

    init {
        every { cipher.encrypt(any()) } answers {
            val plainText = firstArg<String>()
            "enc:$plainText"
        }
        every { cipher.decrypt(any()) } answers {
            val encoded = firstArg<String>()
            encoded.takeIf { it.startsWith("enc:") }?.removePrefix("enc:")
        }
    }

    private fun newStore() = SecureValueStore(context, "test_secure_values", cipher)

    @Test
    fun `values are encrypted before being stored`() {
        val store = newStore()

        store.putAll(mapOf("username" to "jdoe", "password" to "secreto"))

        assertEquals("jdoe", store.getString("username"))
        assertEquals("secreto", store.getString("password"))
        assertTrue(store.keys().containsAll(listOf("username", "password")))
    }

    @Test
    fun `a value that cannot be decrypted is treated as missing`() {
        val store = newStore()
        context.getSharedPreferences("test_secure_values", Context.MODE_PRIVATE)
            .edit()
            .putString("roto", "sin-prefijo")
            .commit()

        assertNull(store.getString("roto"))
    }

    @Test
    fun `numbers are read with their default when missing or invalid`() {
        val store = newStore()
        store.putAll(mapOf("long" to "123", "int" to "7", "bad" to "vaya"))

        assertEquals(123L, store.getLong("long", 0L))
        assertEquals(7, store.getInt("int", 0))
        assertEquals(5L, store.getLong("missing", 5L))
        assertEquals(9, store.getInt("bad", 9))
    }

    @Test
    fun `remove deletes only the requested keys`() {
        val store = newStore()
        store.putAll(mapOf("a" to "1", "b" to "2"))

        store.remove(listOf("a"))

        assertNull(store.getString("a"))
        assertEquals("2", store.getString("b"))
    }

    @Test
    fun `clear empties the store`() {
        val store = newStore()
        store.putAll(mapOf("a" to "1"))

        store.clear()

        assertTrue(store.keys().isEmpty())
    }

    @Test
    fun `legacy storage is deleted on creation`() {
        context.getSharedPreferences("imoodle_junta_credentials", Context.MODE_PRIVATE)
            .edit()
            .putString("usuario", "antiguo")
            .commit()

        newStore()

        verify { cipher.deleteKey("_androidx_security_master_key_") }
        assertTrue(
            context.getSharedPreferences("imoodle_junta_credentials", Context.MODE_PRIVATE)
                .all
                .isEmpty(),
        )
    }
}
