package onion.gh0st.iMoodle.data.session

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.data.auth.KeystoreCipher
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import javax.crypto.KeyGenerator

/**
 * Tests de [UserProfileCache] centrados en la foto de iPasen.
 *
 * Mantienen la garantía de privacidad: al cerrar sesión, la foto
 * también se borra del dispositivo.
 */
@RunWith(RobolectricTestRunner::class)
class UserProfileCacheTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val cipher = KeystoreCipher(
        KeyGenerator.getInstance("AES").apply { init(256) }.generateKey(),
    )

    private fun newCache() = UserProfileCache(context, cipher)

    @Before
    fun setUp() = runTest {
        newCache().clearAll()
    }

    @Test
    fun `avatar is stored and can be read back`() = runTest {
        val cache = newCache()
        val bytes = byteArrayOf(1, 2, 3)

        val path = cache.putAvatar("12345678Z", bytes)

        assertEquals(path, cache.getAvatarPath("12345678Z"))
        assertArrayEquals(bytes, File(path).readBytes())
    }

    @Test
    fun `clear removes the avatar of one user`() = runTest {
        val cache = newCache()
        val path = cache.putAvatar("12345678Z", byteArrayOf(1))

        cache.clear("12345678Z")

        assertNull(cache.getAvatarPath("12345678Z"))
        assertFalse(File(path).exists())
    }

    @Test
    fun `clearAll removes every avatar and cached profile`() = runTest {
        val cache = newCache()
        cache.put(
            "12345678Z",
            UserProfileCache.CachedProfile(
                centerName = "IES Test",
                birthDate = "01/01/2005",
                age = "21 años",
                gender = "Hombre",
                avatarChecked = true,
            ),
        )
        cache.putAvatar("12345678Z", byteArrayOf(1))

        cache.clearAll()

        assertNull(cache.get("12345678Z"))
        assertNull(cache.getAvatarPath("12345678Z"))
    }

    @Test
    fun `avatarChecked survives a new cache instance`() = runTest {
        newCache().put(
            "87654321X",
            UserProfileCache.CachedProfile(
                centerName = "IES Test",
                birthDate = "01/01/2005",
                age = "21 años",
                gender = "Hombre",
                avatarChecked = true,
            ),
        )

        val restored = newCache().get("87654321X")

        assertEquals(true, restored?.avatarChecked)
        assertTrue(restored != null)
    }

    @Test
    fun `avatar filename does not contain the username in clear`() = runTest {
        val cache = newCache()

        val path = cache.putAvatar("12345678Z", byteArrayOf(1, 2, 3))
        val avatar = File(path)

        assertEquals("pasen_avatars_v2", avatar.parentFile?.name)
        assertFalse(avatar.name.contains("12345678Z"))
        assertTrue(Regex("^avatar_[0-9a-f]{64}$").matches(avatar.name))
    }

    @Test
    fun `legacy avatar directory is removed on creation`() {
        val legacyDirectory = File(context.cacheDir, "pasen_avatars")
        val legacyAvatar = File(legacyDirectory, "avatar_12345678Z")
        legacyDirectory.mkdirs()
        legacyAvatar.writeBytes(byteArrayOf(1))
        assertTrue(legacyDirectory.exists())

        newCache()

        assertFalse(legacyDirectory.exists())
    }

    @Test
    fun `profile is encrypted and the username is not stored in clear`() = runTest {
        val cache = newCache()
        cache.put(
            "12345678Z",
            UserProfileCache.CachedProfile(
                centerName = "IES Secreto",
                birthDate = "01/01/2005",
                age = "21 años",
                gender = "Hombre",
                avatarChecked = true,
            ),
        )

        val prefs = context.getSharedPreferences(
            "imoodle_user_profile_cache_v2",
            Context.MODE_PRIVATE,
        )
        val entry = checkNotNull(prefs.all.entries.singleOrNull())
        val stored = entry.value as String

        assertFalse(entry.key.contains("12345678Z"))
        assertFalse(stored.contains("12345678Z"))
        assertFalse(stored.contains("IES Secreto"))
        assertFalse(stored.contains("01/01/2005"))
        assertFalse(stored.contains("Hombre"))
        assertFalse(stored.contains("centerName"))
    }
}
