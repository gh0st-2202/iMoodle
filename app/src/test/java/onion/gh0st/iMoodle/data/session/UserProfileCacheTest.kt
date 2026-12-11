package onion.gh0st.iMoodle.data.session

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Tests de [UserProfileCache] centrados en la foto de iPasen.
 *
 * Mantienen la garantía de privacidad: al cerrar sesión, la foto
 * también se borra del dispositivo.
 */
@RunWith(RobolectricTestRunner::class)
class UserProfileCacheTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `avatar is stored and can be read back`() = runTest {
        val cache = UserProfileCache(context)
        val bytes = byteArrayOf(1, 2, 3)

        val path = cache.putAvatar("12345678Z", bytes)

        assertEquals(path, cache.getAvatarPath("12345678Z"))
        assertArrayEquals(bytes, File(path).readBytes())
    }

    @Test
    fun `clear removes the avatar of one user`() = runTest {
        val cache = UserProfileCache(context)
        val path = cache.putAvatar("12345678Z", byteArrayOf(1))

        cache.clear("12345678Z")

        assertNull(cache.getAvatarPath("12345678Z"))
        assertFalse(File(path).exists())
    }

    @Test
    fun `clearAll removes every avatar and cached profile`() = runTest {
        val cache = UserProfileCache(context)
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
        UserProfileCache(context).put(
            "87654321X",
            UserProfileCache.CachedProfile(
                centerName = "IES Test",
                birthDate = "01/01/2005",
                age = "21 años",
                gender = "Hombre",
                avatarChecked = true,
            ),
        )

        val restored = UserProfileCache(context).get("87654321X")

        assertEquals(true, restored?.avatarChecked)
        assertTrue(restored != null)
    }
}
