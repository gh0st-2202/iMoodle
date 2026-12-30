package onion.gh0st.iMoodle.data.pasen

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.data.auth.KeystoreCipher
import onion.gh0st.iMoodle.domain.model.pasen.PasenAbsence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.security.MessageDigest
import javax.crypto.KeyGenerator

/**
 * Tests de [PasenAttendanceCache].
 *
 * Protegen el guardado por usuario, la lectura desde disco, el `peek`
 * que usa el badge y el borrado al cerrar sesión.
 */
@RunWith(RobolectricTestRunner::class)
class PasenAttendanceCacheTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val cipher = KeystoreCipher(
        KeyGenerator.getInstance("AES").apply { init(256) }.generateKey(),
    )
    private val cache = PasenAttendanceCache(context, cipher)

    @Before
    fun setUp() = runTest {
        cache.clearAll()
    }

    @Test
    fun `an unknown user has no cached attendance`() = runTest {
        assertNull(cache.get("12345678Z"))
        assertNull(cache.peek("12345678Z"))
    }

    @Test
    fun `attendance is stored and read back`() = runTest {
        cache.put("12345678Z", listOf(ABSENCE))

        assertEquals(listOf(ABSENCE), cache.get("12345678Z")?.absences)
    }

    @Test
    fun `a new instance reads attendance from disk`() = runTest {
        cache.put("12345678Z", listOf(ABSENCE))

        val freshCache = PasenAttendanceCache(context, cipher)

        assertEquals(listOf(ABSENCE), freshCache.get("12345678Z")?.absences)
    }

    @Test
    fun `peek reads the cache without needing get first`() = runTest {
        cache.put("ana", listOf(ABSENCE))

        val freshCache = PasenAttendanceCache(context, cipher)
        val snapshot = checkNotNull(freshCache.peek("ana"))

        assertEquals(listOf(ABSENCE), snapshot.absences)
        assertTrue(snapshot.updatedAt > 0L)
    }

    @Test
    fun `optional fields are restored correctly`() = runTest {
        val minimal = PasenAbsence(
            date = "",
            subject = "",
            type = "",
            isJustified = null,
            reason = null,
            hours = null,
            teacher = null,
            rawFields = emptyMap(),
        )
        cache.put("ana", listOf(minimal))

        val restored = checkNotNull(cache.get("ana")?.absences?.single())

        assertNull(restored.isJustified)
        assertNull(restored.reason)
        assertNull(restored.hours)
        assertNull(restored.teacher)
        assertTrue(restored.rawFields.isEmpty())
    }

    @Test
    fun `timeSlot survives the disk round trip`() = runTest {
        val withSlot = ABSENCE.copy(timeSlot = "8:30 - 9:30")
        cache.put("ana", listOf(withSlot))

        val restored = checkNotNull(cache.get("ana")?.absences?.single())

        assertEquals("8:30 - 9:30", restored.timeSlot)
    }

    @Test
    fun `isDelay survives the disk round trip`() = runTest {
        val delay = ABSENCE.copy(isDelay = true, isJustified = null)
        cache.put("ana", listOf(delay))

        val restored = checkNotNull(cache.get("ana")?.absences?.single())

        assertTrue(restored.isDelay)
        assertNull(restored.isJustified)
    }

    @Test
    fun `isPending survives the disk round trip`() = runTest {
        val pending = ABSENCE.copy(isPending = true, isJustified = null)
        cache.put("ana", listOf(pending))

        val restored = checkNotNull(cache.get("ana")?.absences?.single())

        assertTrue(restored.isPending)
        assertNull(restored.isJustified)
    }

    @Test
    fun `clearing one user keeps the others`() = runTest {
        cache.put("ana", listOf(ABSENCE))
        cache.put("juan", listOf(ABSENCE))

        cache.clear("ana")

        assertNull(cache.get("ana"))
        assertNotNull(cache.get("juan"))
    }

    @Test
    fun `clearing all users empties the cache`() = runTest {
        cache.put("ana", listOf(ABSENCE))
        cache.put("juan", listOf(ABSENCE))

        cache.clearAll()

        assertNull(cache.get("ana"))
        assertNull(cache.get("juan"))
    }

    @Test
    fun `a corrupt cache is treated as missing`() = runTest {
        context.getSharedPreferences("imoodle_pasen_attendance_cache_v2", Context.MODE_PRIVATE)
            .edit()
            .putString("absences_${sha256Hex("ana")}", "<html>")
            .commit()
        val freshCache = PasenAttendanceCache(context, cipher)

        assertNull(freshCache.get("ana"))
    }

    @Test
    fun `attendance is encrypted and the username is not stored in clear`() = runTest {
        cache.put("12345678Z", listOf(ABSENCE))

        val prefs = context.getSharedPreferences(
            "imoodle_pasen_attendance_cache_v2",
            Context.MODE_PRIVATE,
        )
        val entries = prefs.all.entries

        assertEquals(2, entries.size)
        entries.forEach { (key, value) ->
            val stored = value as String
            assertFalse(key.contains("12345678Z"))
            assertFalse(stored.contains("12345678Z"))
            assertFalse(stored.contains("Acceso a datos"))
            assertFalse(stored.contains("García"))
            assertFalse(stored.contains("Falta"))
            assertFalse(stored.contains("absences"))
        }
    }

    @Test
    fun `unknown fields survive the disk round trip`() = runTest {
        cache.put("ana", listOf(ABSENCE))

        val restored = checkNotNull(cache.get("ana")?.absences?.single())

        assertFalse(restored.rawFields.isEmpty())
        assertEquals("1001", restored.rawFields["id"])
    }

    private companion object {
        fun sha256Hex(value: String): String =
            MessageDigest.getInstance("SHA-256")
                .digest(value.toByteArray(Charsets.UTF_8))
                .joinToString(separator = "") { byte -> "%02x".format(byte) }

        val ABSENCE = PasenAbsence(
            date = "02/12/2026",
            subject = "Acceso a datos",
            type = "Falta",
            isJustified = false,
            reason = null,
            hours = 2,
            teacher = "García, Juan",
            rawFields = mapOf("id" to "1001", "centerCode" to "41000000"),
        )
    }
}
