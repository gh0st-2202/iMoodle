package onion.gh0st.iMoodle.ui.pasengrades

import onion.gh0st.iMoodle.domain.model.pasen.PasenConvocatoria
import onion.gh0st.iMoodle.domain.model.pasen.PasenObservation
import onion.gh0st.iMoodle.domain.model.pasen.PasenSubjectGrade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests de las reglas visuales de calificaciones de iPasen: color de
 * la nota, color de la asignatura y construcción del detalle.
 */
class PasenGradeUiTest {

    @Test
    fun `toneFor aprueba numeros mayores o iguales que cinco`() {
        assertEquals(PasenGradeTone.APPROVED, PasenGradeColors.toneFor("5"))
        assertEquals(PasenGradeTone.APPROVED, PasenGradeColors.toneFor("8,5"))
        assertEquals(PasenGradeTone.APPROVED, PasenGradeColors.toneFor("9.75"))
        assertEquals(PasenGradeTone.FAILED, PasenGradeColors.toneFor("4,9"))
        assertEquals(PasenGradeTone.FAILED, PasenGradeColors.toneFor("0"))
    }

    @Test
    fun `toneFor interpreta notas cualitativas como iPasen`() {
        listOf("Sobresaliente", "notable", "BIEN", "Suficiente", "aprobado").forEach { grade ->
            assertEquals(grade, PasenGradeTone.APPROVED, PasenGradeColors.toneFor(grade))
        }
        listOf("Suspenso", "insuficiente").forEach { grade ->
            assertEquals(grade, PasenGradeTone.FAILED, PasenGradeColors.toneFor(grade))
        }
    }

    @Test
    fun `toneFor deja en neutro las notas vacias o desconocidas`() {
        assertEquals(PasenGradeTone.NEUTRAL, PasenGradeColors.toneFor(null))
        assertEquals(PasenGradeTone.NEUTRAL, PasenGradeColors.toneFor(""))
        assertEquals(PasenGradeTone.NEUTRAL, PasenGradeColors.toneFor("  "))
        assertEquals(PasenGradeTone.NEUTRAL, PasenGradeColors.toneFor("No presentado"))
    }

    @Test
    fun `subjectColorIndices asigna colores por primera aparicion`() {
        val convocatorias = listOf(
            convocatoria("1ª", subject("Acceso a datos"), subject("Programación")),
            convocatoria("2ª", subject("Programación"), subject("Redes")),
        )

        assertEquals(
            mapOf("Acceso a datos" to 0, "Programación" to 1, "Redes" to 2),
            PasenGradeColors.subjectColorIndices(convocatorias),
        )
    }

    @Test
    fun `subjectColorRes cicla cuando hay mas de nueve asignaturas`() {
        assertEquals(
            PasenGradeColors.subjectColorRes(0),
            PasenGradeColors.subjectColorRes(9),
        )
    }

    @Test
    fun `formatPasenObservationDate formatea como iPasen`() {
        assertEquals("1 de Diciembre", formatPasenObservationDate("01/12/2026"))
        assertEquals("22 de Octubre", formatPasenObservationDate("2026-10-22"))
        assertEquals(null, formatPasenObservationDate(null))
        assertEquals(null, formatPasenObservationDate("  "))
    }

    @Test
    fun `detail omits evaluations without grade until the first graded one`() {
        val observation = PasenObservation("01/12/2026", "Muy bien", false, "García")
        val convocatorias = listOf(
            convocatoria("1ª", subject("Acceso a datos", grade = "")),
            convocatoria("2ª", subject("Acceso a datos", grade = "8", observations = listOf(observation))),
            convocatoria("Final", subject("Acceso a datos", grade = "9")),
        )

        val items = buildPasenDetailItems(convocatorias, "Acceso a datos", "10")

        assertEquals(
            listOf(
                PasenDetailItem.Evaluation("2ª", "8"),
                PasenDetailItem.Observation(observation),
                PasenDetailItem.Separator,
                PasenDetailItem.Evaluation("Final", "9"),
                PasenDetailItem.Separator,
            ),
            items,
        )
    }

    @Test
    fun `detail falls back to the legacy annotation when there are no structured observations`() {
        val convocatorias = listOf(
            convocatoria("1ª", subject("Acceso a datos", grade = "7", annotation = "Revisar tarea")),
        )

        val items = buildPasenDetailItems(convocatorias, "Acceso a datos", null)

        assertEquals(PasenDetailItem.Evaluation("1ª", "7"), items[0])
        val observation = items[1] as PasenDetailItem.Observation
        assertEquals("Revisar tarea", observation.observation.detail)
        assertTrue(items[2] is PasenDetailItem.Separator)
    }

    private fun convocatoria(course: String, vararg subjects: PasenSubjectGrade) = PasenConvocatoria(
        course = course,
        isFinished = false,
        dateStart = "",
        dateFinish = "",
        isActive = false,
        idCenter = 1,
        subjects = subjects.toList(),
    )

    private fun subject(
        name: String,
        grade: String? = "8",
        annotation: String? = null,
        observations: List<PasenObservation> = emptyList(),
    ) = PasenSubjectGrade(
        name = name,
        grade = grade,
        average = null,
        annotation = annotation,
        fields = emptyList(),
        code = "10",
        observations = observations,
    )
}
