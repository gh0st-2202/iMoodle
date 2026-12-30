package onion.gh0st.iMoodle.data.pasen

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.data.auth.KeystoreCipher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import javax.crypto.KeyGenerator

/**
 * Tests de [PasenEvaluableActsCache].
 *
 * Protegen el guardado por usuario, la lectura desde disco y el borrado
 * al cerrar sesión.
 */
@RunWith(RobolectricTestRunner::class)
class PasenEvaluableActsCacheTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val cipher = KeystoreCipher(
        KeyGenerator.getInstance("AES").apply { init(256) }.generateKey(),
    )
    private val cache = PasenEvaluableActsCache(context, cipher)

    @Before
    fun setUp() = runTest {
        cache.clearAll()
    }

    @Test
    fun `an unknown user has no cached evaluable acts`() = runTest {
        assertNull(cache.get("12345678Z"))
    }

    @Test
    fun `raw json is stored and read back`() = runTest {
        cache.put("12345678Z", RAW_JSON)

        val cached = checkNotNull(cache.get("12345678Z"))
        assertEquals(RAW_JSON, cached.rawJson)
        assertTrue(cached.updatedAt > 0L)
    }

    @Test
    fun `a new instance reads the cache from disk`() = runTest {
        cache.put("12345678Z", RAW_JSON)

        val freshCache = PasenEvaluableActsCache(context, cipher)

        assertEquals(RAW_JSON, freshCache.get("12345678Z")?.rawJson)
    }

    @Test
    fun `clearing one user keeps the others`() = runTest {
        cache.put("ana", RAW_JSON)
        cache.put("juan", RAW_JSON)

        cache.clear("ana")

        assertNull(cache.get("ana"))
        assertNotNull(cache.get("juan"))
    }

    @Test
    fun `clearing all users empties the cache`() = runTest {
        cache.put("ana", RAW_JSON)
        cache.put("juan", RAW_JSON)

        cache.clearAll()

        assertNull(cache.get("ana"))
        assertNull(cache.get("juan"))
    }

    @Test
    fun `evaluable acts are encrypted and the username is not stored in clear`() = runTest {
        cache.put("12345678Z", RAW_JSON)

        val prefs = context.getSharedPreferences(
            "imoodle_pasen_evaluable_acts_cache_v2",
            Context.MODE_PRIVATE,
        )
        val entries = prefs.all.entries

        assertEquals(2, entries.size)
        entries.forEach { (key, value) ->
            val stored = value as String
            assertFalse(key.contains("12345678Z"))
            assertFalse(stored.contains("12345678Z"))
            assertFalse(stored.contains("Evaluación"))
            assertFalse(stored.contains("description"))
            assertFalse(stored.contains("success"))
        }
    }

    private companion object {
        const val RAW_JSON = """{"success":true,"data":[{"description":"1ª Evaluación"}]}"""
    }
}
