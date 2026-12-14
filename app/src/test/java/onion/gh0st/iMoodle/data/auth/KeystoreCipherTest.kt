package onion.gh0st.iMoodle.data.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Base64
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Tests de [KeystoreCipher].
 *
 * Usan una clave AES generada en memoria para poder comprobar el
 * formato `Base64(IV + cifrado)` y la tolerancia a datos corruptos sin
 * depender del Android Keystore, que no existe en la JVM.
 */
class KeystoreCipherTest {

    private val key: SecretKey = KeyGenerator.getInstance("AES")
        .apply { init(256) }
        .generateKey()

    private val cipher = KeystoreCipher(key)

    @Test
    fun `a text survives the encryption round trip`() {
        val plainText = "contraseña secreta con acentos: ñ á é"

        val encrypted = cipher.encrypt(plainText)

        assertEquals(plainText, cipher.decrypt(encrypted))
    }

    @Test
    fun `each encryption uses a fresh iv`() {
        val first = cipher.encrypt("hola")
        val second = cipher.encrypt("hola")

        // El IV es aleatorio, así que el texto cifrado no debe repetirse,
        // pero ambos deben descifrarse al mismo texto.
        assertNotNull(first)
        assertNotNull(second)
        assertNotEquals(first, second)
        assertEquals("hola", cipher.decrypt(first))
        assertEquals("hola", cipher.decrypt(second))
    }

    @Test
    fun `invalid base64 returns null`() {
        assertNull(cipher.decrypt("esto no es base64"))
    }

    @Test
    fun `a payload shorter than the iv returns null`() {
        assertNull(cipher.decrypt("AAAA"))
    }

    @Test
    fun `a tampered payload returns null`() {
        val encrypted = cipher.encrypt("dato importante")
        val bytes = Base64.getDecoder().decode(encrypted)
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 0x01).toByte()

        assertNull(cipher.decrypt(Base64.getEncoder().encodeToString(bytes)))
    }
}
