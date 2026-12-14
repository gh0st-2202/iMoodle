package onion.gh0st.iMoodle.domain.model.pasen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests de [PasenEvaluableScore].
 *
 * Replican los casos del APK oficial: notas numéricas y cualitativas,
 * actividades sin nota, diario de clase y actividades evaluadas por
 * competencias.
 */
class PasenEvaluableScoreTest {

    private fun activity(
        note: String = "",
        isCheck: Boolean = false,
        isDiary: Boolean = false,
        isCompetences: Boolean = false,
        notes: List<PasenEvaluableNote> = emptyList(),
        diaryScores: List<PasenDiaryScore> = emptyList(),
    ) = PasenEvaluableActivity(
        id = 1,
        order = 0,
        startDate = "",
        endDate = "",
        startHour = "",
        endHour = "",
        descriptionActivity = "Actividad",
        subjectActivity = "",
        typeActivity = "",
        category = "",
        categoryComment = "",
        subjectDescription = "",
        attachedDescription = "",
        detail = "",
        information = "",
        professor = "",
        note = note,
        notes = notes,
        diaryScores = diaryScores,
        actaOrder = 0,
        isAttitude = false,
        creationDate = "",
        isEvaluatedByCompetences = isCompetences,
        isFormativeProfessional = false,
        categoryId = "",
        publicationId = "",
        isCheck = isCheck,
        isCurrent = true,
        isDiary = isDiary,
        isForAll = false,
        isPostNote = true,
        isSchedule = false,
        usesQualificationModel = false,
        url = "",
    )

    private fun note(value: String) = PasenEvaluableNote("", 0, value)

    @Test
    fun `numeric note is shown with comma and passed`() {
        val score = PasenEvaluableScore.list(activity(note = "8.5"))

        assertEquals("8,5", score.text)
        assertEquals(PasenEvaluableScore.Tone.PASSED, score.tone)
        assertEquals(true, score.isPassed)
    }

    @Test
    fun `failing numeric note is shown and marked as failed`() {
        val score = PasenEvaluableScore.list(activity(note = "3.5"))

        assertEquals("3,5", score.text)
        assertEquals(PasenEvaluableScore.Tone.FAILED, score.tone)
        assertEquals(false, score.isPassed)
    }

    @Test
    fun `qualitative passed note is shown as passed`() {
        val score = PasenEvaluableScore.list(activity(note = "Notable"))

        assertEquals("Notable", score.text)
        assertEquals(PasenEvaluableScore.Tone.PASSED, score.tone)
        assertEquals(true, score.isPassed)
    }

    @Test
    fun `qualitative failed note is shown as failed`() {
        val score = PasenEvaluableScore.list(activity(note = "insuficiente"))

        assertEquals("insuficiente", score.text)
        assertEquals(PasenEvaluableScore.Tone.FAILED, score.tone)
        assertEquals(false, score.isPassed)
    }

    @Test
    fun `activity without note and not diary shows empty score`() {
        val score = PasenEvaluableScore.list(activity())

        assertEquals("", score.text)
        assertEquals(PasenEvaluableScore.Tone.NEUTRAL, score.tone)
        assertNull(score.isPassed)
    }

    @Test
    fun `diary activity without numeric note shows dots`() {
        val score = PasenEvaluableScore.list(activity(isDiary = true))

        assertEquals(PasenEvaluableScore.DOTS, score.text)
        assertEquals(PasenEvaluableScore.Tone.NEUTRAL, score.tone)
        assertNull(score.isPassed)
    }

    @Test
    fun `competence activity with evaluated criteria shows dots but detail has criteria`() {
        val subject = activity(
            note = "Sin calificar",
            isCompetences = true,
            notes = listOf(note("8.5"), note("")),
        )

        val listScore = PasenEvaluableScore.list(subject)
        assertEquals(PasenEvaluableScore.DOTS, listScore.text)
        assertTrue(PasenEvaluableScore.hasEvaluatedCriterion(subject))

        val detailScore = PasenEvaluableScore.detail(subject)
        assertEquals("", detailScore.text)
        assertEquals(PasenEvaluableScore.Tone.NEUTRAL, detailScore.tone)
    }

    @Test
    fun `competence activity without evaluated criteria shows without mark`() {
        val score = PasenEvaluableScore.list(
            activity(
                note = "Sin calificar",
                isCompetences = true,
                notes = listOf(note("")),
            ),
        )

        assertEquals(PasenEvaluableScore.WITHOUT_MARK, score.text)
        assertFalse(PasenEvaluableScore.hasEvaluatedCriterion(activity(isCompetences = true)))
    }

    @Test
    fun `check activity marked as done shows check and passed tone`() {
        val subject = activity(note = "1", isCheck = true)

        val listScore = PasenEvaluableScore.list(subject)
        assertEquals("", listScore.text)
        assertTrue(listScore.showCheck)
        assertEquals(PasenEvaluableScore.Tone.PASSED, listScore.tone)
        assertEquals(false, listScore.isPassed)

        val detailScore = PasenEvaluableScore.detail(subject)
        assertTrue(detailScore.showCheck)
        assertEquals(PasenEvaluableScore.Tone.PASSED, detailScore.tone)
    }

    @Test
    fun `check activity not done hides check`() {
        val score = PasenEvaluableScore.list(activity(note = "0", isCheck = true))

        assertEquals("", score.text)
        assertFalse(score.showCheck)
        assertEquals(false, score.isPassed)
    }

    @Test
    fun `diary check with a checked score keeps dots in list`() {
        val subject = activity(
            note = "Sin calificar",
            isCheck = true,
            isDiary = true,
            diaryScores = listOf(
                PasenDiaryScore("1", "", "20/11/2026", "", false, false, emptyList()),
            ),
        )

        val score = PasenEvaluableScore.list(subject)
        assertEquals(PasenEvaluableScore.DOTS, score.text)
        assertFalse(score.showCheck)
        assertTrue(PasenEvaluableScore.hasEvaluatedCheck(subject))
    }

    @Test
    fun `diary numeric note is shown in list`() {
        val score = PasenEvaluableScore.list(activity(note = "7", isDiary = true))

        assertEquals("7", score.text)
        assertEquals(PasenEvaluableScore.Tone.PASSED, score.tone)
        assertEquals(true, score.isPassed)
    }

    @Test
    fun `comma separated numeric note is parsed for passing`() {
        val score = PasenEvaluableScore.list(activity(note = "8,5"))

        assertEquals(true, score.isPassed)
    }

    @Test
    fun `detail hides note when it says sin`() {
        val subject = activity(note = "Sin registro de actividad")

        assertEquals("", PasenEvaluableScore.detail(subject).text)
    }

    @Test
    fun `detail shows numeric note`() {
        val subject = activity(note = "8.5")

        assertEquals("8.5", PasenEvaluableScore.detail(subject).text)
        assertEquals(PasenEvaluableScore.Tone.PASSED, PasenEvaluableScore.detail(subject).tone)
    }

    @Test
    fun `unknown textual value becomes question mark`() {
        val score = PasenEvaluableScore.list(activity(note = "pendiente de revisión"))

        assertEquals(PasenEvaluableScore.NOT_EVALUATED, score.text)
        assertEquals(PasenEvaluableScore.Tone.NEUTRAL, score.tone)
    }
}
