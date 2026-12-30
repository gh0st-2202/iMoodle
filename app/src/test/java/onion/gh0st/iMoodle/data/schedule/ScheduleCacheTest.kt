package onion.gh0st.iMoodle.data.schedule

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.data.auth.KeystoreCipher
import onion.gh0st.iMoodle.domain.model.schedule.ScheduleSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.security.MessageDigest
import javax.crypto.KeyGenerator

/**
 * Tests de [ScheduleCache].
 *
 * Comprueban que el horario se guarda por usuario, que sobrevive a una
 * instancia nueva (simulando un reinicio) y que un JSON corrupto se
 * trata como «sin caché».
 */
@RunWith(RobolectricTestRunner::class)
class ScheduleCacheTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val cipher = KeystoreCipher(
        KeyGenerator.getInstance("AES").apply { init(256) }.generateKey(),
    )
    private val cache = ScheduleCache(context, cipher)

    @Before
    fun setUp() = runTest {
        cache.clearAll()
    }

    @Test
    fun `an unknown user has no cached schedule`() = runTest {
        assertNull(cache.get("12345678Z"))
    }

    @Test
    fun `the schedule is stored and read back`() = runTest {
        cache.put("12345678Z", listOf(SLOT))

        assertEquals(listOf(SLOT), cache.get("12345678Z"))
    }

    @Test
    fun `a new instance reads the schedule from disk`() = runTest {
        cache.put("12345678Z", listOf(SLOT))

        val freshCache = ScheduleCache(context, cipher)

        assertEquals(listOf(SLOT), freshCache.get("12345678Z"))
    }

    @Test
    fun `schedules of two users do not mix`() = runTest {
        cache.put("ana", listOf(SLOT))
        cache.put("juan", listOf(SLOT.copy(subject = "Bases de datos")))

        assertEquals("Acceso a datos", cache.get("ana")?.single()?.subject)
        assertEquals("Bases de datos", cache.get("juan")?.single()?.subject)
    }

    @Test
    fun `clearing one user keeps the rest`() = runTest {
        cache.put("ana", listOf(SLOT))
        cache.put("juan", listOf(SLOT))

        cache.clear("ana")

        assertNull(cache.get("ana"))
        assertEquals(listOf(SLOT), cache.get("juan"))
    }

    @Test
    fun `a corrupt schedule is treated as missing`() = runTest {
        context.getSharedPreferences("imoodle_schedule_cache_v2", Context.MODE_PRIVATE)
            .edit()
            .putString("slots_${sha256Hex("ana")}", "no es json")
            .commit()
        val freshCache = ScheduleCache(context, cipher)

        assertNull(freshCache.get("ana"))
    }

    @Test
    fun `schedule is encrypted and the username is not stored in clear`() = runTest {
        cache.put("12345678Z", listOf(SLOT))

        val prefs = context.getSharedPreferences(
            "imoodle_schedule_cache_v2",
            Context.MODE_PRIVATE,
        )
        val entry = checkNotNull(prefs.all.entries.singleOrNull())
        val stored = entry.value as String

        assertFalse(entry.key.contains("12345678Z"))
        assertFalse(stored.contains("12345678Z"))
        assertFalse(stored.contains("Acceso a datos"))
        assertFalse(stored.contains("García"))
        assertFalse(stored.contains("Lunes"))
        assertFalse(stored.contains("subject"))
    }

    private companion object {
        fun sha256Hex(value: String): String =
            MessageDigest.getInstance("SHA-256")
                .digest(value.toByteArray(Charsets.UTF_8))
                .joinToString(separator = "") { byte -> "%02x".format(byte) }

        val SLOT = ScheduleSlot(
            day = "Lunes",
            hoursection = "8:30 - 9:30",
            section = 1,
            subject = "Acceso a datos",
            professor = "García",
            codeSection = 42,
        )
    }
}
