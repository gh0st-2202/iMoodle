package onion.gh0st.iMoodle.data.pasen

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.data.auth.KeystoreCipher
import onion.gh0st.iMoodle.domain.model.pasen.PasenConvocatoria
import onion.gh0st.iMoodle.domain.model.pasen.PasenObservation
import onion.gh0st.iMoodle.domain.model.pasen.PasenSubjectGrade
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
 * Tests de [PasenGradeCache].
 *
 * Protegen el guardado por usuario y la reconstrucción de campos
 * opcionales y de los campos extra de iPasen.
 */
@RunWith(RobolectricTestRunner::class)
class PasenGradeCacheTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val cipher = KeystoreCipher(
        KeyGenerator.getInstance("AES").apply { init(256) }.generateKey(),
    )
    private val cache = PasenGradeCache(context, cipher)

    @Before
    fun setUp() = runTest {
        cache.clearAll()
    }

    @Test
    fun `an unknown user has no cached grades`() = runTest {
        assertNull(cache.get("12345678Z"))
    }

    @Test
    fun `grades are stored and read back`() = runTest {
        cache.put("12345678Z", listOf(CONVOCATORIA))

        assertEquals(listOf(CONVOCATORIA), cache.get("12345678Z"))
    }

    @Test
    fun `a new instance reads the grades from disk`() = runTest {
        cache.put("12345678Z", listOf(CONVOCATORIA))

        val freshCache = PasenGradeCache(context, cipher)

        assertEquals(listOf(CONVOCATORIA), freshCache.get("12345678Z"))
    }

    @Test
    fun `blank optional fields are restored as null`() = runTest {
        val subject = PasenSubjectGrade(
            name = "Acceso a datos",
            grade = null,
            average = null,
            annotation = null,
            fields = emptyList(),
        )
        cache.put("ana", listOf(CONVOCATORIA.copy(subjects = listOf(subject))))

        val restored = cache.get("ana")?.single()?.subjects?.single()

        assertNull(restored?.grade)
        assertNull(restored?.average)
        assertNull(restored?.annotation)
    }

    @Test
    fun `clearing all users empties the cache`() = runTest {
        cache.put("ana", listOf(CONVOCATORIA))
        cache.put("juan", listOf(CONVOCATORIA))

        cache.clearAll()

        assertNull(cache.get("ana"))
        assertNull(cache.get("juan"))
    }

    @Test
    fun `a corrupt cache is treated as missing`() = runTest {
        context.getSharedPreferences("imoodle_pasen_grades_cache_v2", Context.MODE_PRIVATE)
            .edit()
            .putString("grades_${sha256Hex("ana")}", "<html>")
            .commit()
        val freshCache = PasenGradeCache(context, cipher)

        assertNull(freshCache.get("ana"))
    }

    @Test
    fun `grades are encrypted and the username is not stored in clear`() = runTest {
        cache.put("12345678Z", listOf(CONVOCATORIA))

        val prefs = context.getSharedPreferences(
            "imoodle_pasen_grades_cache_v2",
            Context.MODE_PRIVATE,
        )
        val entry = checkNotNull(prefs.all.entries.singleOrNull())
        val stored = entry.value as String

        assertFalse(entry.key.contains("12345678Z"))
        assertFalse(stored.contains("12345678Z"))
        assertFalse(stored.contains("Acceso a datos"))
        assertFalse(stored.contains("Buen trimestre"))
        assertFalse(stored.contains("Ana López"))
        assertFalse(stored.contains("8,5"))
        assertFalse(stored.contains("subjects"))
    }

    private companion object {
        fun sha256Hex(value: String): String =
            MessageDigest.getInstance("SHA-256")
                .digest(value.toByteArray(Charsets.UTF_8))
                .joinToString(separator = "") { byte -> "%02x".format(byte) }

        val CONVOCATORIA = PasenConvocatoria(
            course = "1ª Evaluación",
            isFinished = false,
            dateStart = "01/09/2026",
            dateFinish = "20/12/2026",
            isActive = true,
            idCenter = 3,
            isFinal = true,
            observation = "Buen trimestre",
            tutorName = "Ana López",
            tutorDescription = "Tutor/a",
            subjects = listOf(
                PasenSubjectGrade(
                    name = "Acceso a datos",
                    grade = "8,5",
                    average = "7,1",
                    annotation = "Buen trabajo",
                    fields = listOf("Observaciones" to "Sin incidencias"),
                    code = "468597855",
                    color = "2abc67",
                    observations = listOf(
                        PasenObservation(
                            date = "01/12/2026",
                            detail = "Muy bien",
                            isTutor = false,
                            teacher = "García",
                        ),
                    ),
                ),
            ),
        )
    }
}
