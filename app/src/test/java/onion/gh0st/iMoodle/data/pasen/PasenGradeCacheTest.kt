package onion.gh0st.iMoodle.data.pasen

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.domain.model.pasen.PasenConvocatoria
import onion.gh0st.iMoodle.domain.model.pasen.PasenObservation
import onion.gh0st.iMoodle.domain.model.pasen.PasenSubjectGrade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests de [PasenGradeCache].
 *
 * Protegen el guardado por usuario y la reconstrucción de campos
 * opcionales y de los campos extra de iPasen.
 */
@RunWith(RobolectricTestRunner::class)
class PasenGradeCacheTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val cache = PasenGradeCache(context)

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

        val freshCache = PasenGradeCache(context)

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
        context.getSharedPreferences("imoodle_pasen_grades_cache", Context.MODE_PRIVATE)
            .edit()
            .putString("grades_ana", "<html>")
            .commit()
        val freshCache = PasenGradeCache(context)

        assertNull(freshCache.get("ana"))
    }

    private companion object {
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
