package onion.gh0st.iMoodle.ui.pasengrades

import org.junit.Assert.assertNull
import onion.gh0st.iMoodle.domain.model.pasen.PasenTwoFactorRequiredException
import kotlinx.coroutines.test.advanceUntilIdle
import app.cash.turbine.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.MainDispatcherRule
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.domain.model.pasen.PasenConvocatoria
import onion.gh0st.iMoodle.domain.model.pasen.PasenSubjectGrade
import onion.gh0st.iMoodle.domain.usecase.pasen.CompletePasenTwoFactor
import onion.gh0st.iMoodle.domain.usecase.pasen.GetPasenGrades
import onion.gh0st.iMoodle.domain.usecase.session.GetCurrentUser
import onion.gh0st.iMoodle.fakes.FakePasenGradeRepository
import onion.gh0st.iMoodle.fakes.FakePasenTwoFactorRepository
import onion.gh0st.iMoodle.fakes.FakeSessionRepository
import onion.gh0st.iMoodle.fakes.TestSessions
import onion.gh0st.iMoodle.ui.common.PasenTwoFactorController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Tests de [PasenGradesViewModel].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PasenGradesViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repo = FakePasenGradeRepository()
    private val twoFactorRepo = FakePasenTwoFactorRepository()
    private val sessionRepo = FakeSessionRepository(
        TestSessions.active(TestSessions.user(firstname = "Francisco", lastname = "García")),
    )

    private fun createViewModel(): PasenGradesViewModel =
        PasenGradesViewModel(
            getPasenGrades = GetPasenGrades(repo),
            twoFactor = PasenTwoFactorController(CompletePasenTwoFactor(twoFactorRepo)),
            getCurrentUser = GetCurrentUser(sessionRepo),
        )

    @Test
    fun `successful load publishes convocatorias and selects the active one`() = runTest {
        repo.grades = listOf(
            PasenConvocatoria("1ª Evaluación", true, "", "", false, 1, emptyList()),
            PasenConvocatoria("2ª Evaluación", false, "", "", true, 2, emptyList()),
        )

        val vm = createViewModel()

        assertFalse(vm.state.value.isLoading)
        assertEquals(2, vm.state.value.convocatorias.size)
        assertEquals("2ª Evaluación", vm.state.value.selectedConvocatoria)
    }

    @Test
    fun `setConvocatoria changes the selection`() = runTest {
        repo.grades = listOf(
            PasenConvocatoria("1ª Evaluación", true, "", "", false, 1, emptyList()),
            PasenConvocatoria("2ª Evaluación", false, "", "", true, 2, emptyList()),
        )
        val vm = createViewModel()

        vm.setConvocatoria("1ª Evaluación")

        assertEquals("1ª Evaluación", vm.state.value.selectedConvocatoria)
    }

    @Test
    fun `showNextConvocatoria advances and stops at the last`() = runTest {
        repo.grades = listOf(
            PasenConvocatoria("1ª Evaluación", true, "", "", false, 1, emptyList()),
            PasenConvocatoria("2ª Evaluación", false, "", "", true, 2, emptyList()),
        )
        val vm = createViewModel()
        vm.setConvocatoria("1ª Evaluación")

        vm.showNextConvocatoria()
        assertEquals("2ª Evaluación", vm.state.value.selectedConvocatoria)

        vm.showNextConvocatoria()
        assertEquals("2ª Evaluación", vm.state.value.selectedConvocatoria)
    }

    @Test
    fun `showPreviousConvocatoria returns and stops at the first`() = runTest {
        repo.grades = listOf(
            PasenConvocatoria("1ª Evaluación", true, "", "", false, 1, emptyList()),
            PasenConvocatoria("2ª Evaluación", false, "", "", true, 2, emptyList()),
        )
        val vm = createViewModel()
        vm.setConvocatoria("2ª Evaluación")

        vm.showPreviousConvocatoria()
        assertEquals("1ª Evaluación", vm.state.value.selectedConvocatoria)

        vm.showPreviousConvocatoria()
        assertEquals("1ª Evaluación", vm.state.value.selectedConvocatoria)
    }

    @Test
    fun `load error emits an error event`() = runTest {
        repo.gradeError = RuntimeException("boom")

        val vm = createViewModel()

        assertFalse(vm.state.value.isLoading)
        assertTrue(vm.state.value.hasError)
        vm.events.test {
            val event = awaitItem() as PasenGradesUiEvent.ShowError
            assertEquals(R.string.error_pasen_grades_load, event.messageResId)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `refresh keeps the selected convocatoria when it still exists`() = runTest {
        repo.grades = listOf(
            PasenConvocatoria("1ª Evaluación", true, "", "", true, 1, emptyList()),
            PasenConvocatoria("2ª Evaluación", false, "", "", false, 2, emptyList()),
        )
        val vm = createViewModel()
        vm.setConvocatoria("2ª Evaluación")

        vm.refresh()

        assertEquals("2ª Evaluación", vm.state.value.selectedConvocatoria)
    }

    @Test
    fun `refresh falls back to the active convocatoria when the selection disappears`() = runTest {
        repo.grades = listOf(
            PasenConvocatoria("1ª Evaluación", true, "", "", true, 1, emptyList()),
        )
        val vm = createViewModel()
        vm.setConvocatoria("1ª Evaluación")
        repo.grades = listOf(
            PasenConvocatoria("2ª Evaluación", false, "", "", true, 2, emptyList()),
        )

        vm.refresh()

        assertEquals("2ª Evaluación", vm.state.value.selectedConvocatoria)
    }

    @Test
    fun `subjects of the selected convocatoria are exposed`() = runTest {
        val subject = PasenSubjectGrade("Acceso a datos", "8,5", null, null, emptyList())
        repo.grades = listOf(
            PasenConvocatoria("1ª Evaluación", true, "", "", true, 1, listOf(subject)),
        )

        val vm = createViewModel()

        assertEquals(listOf(subject), vm.state.value.subjects)
    }

    @Test
    fun `el doble factor expone el reto y el código correcto recarga`() = runTest {
        repo.gradeError = PasenTwoFactorRequiredException(sendTo = "***678")

        val vm = createViewModel()

        assertEquals("***678", vm.twoFactorChallenge.value?.sendTo)
        assertTrue(vm.state.value.hasError)

        repo.gradeError = null
        repo.grades = listOf(
            PasenConvocatoria("1ª Evaluación", true, "", "", false, 1, emptyList()),
        )
        vm.submitTwoFactor(code = "123456", trustDevice = true)
        advanceUntilIdle()

        assertNull(vm.twoFactorChallenge.value)
        assertEquals("123456", twoFactorRepo.lastCode)
        assertEquals(true, twoFactorRepo.lastTrustDevice)
        assertEquals(1, vm.state.value.convocatorias.size)
        assertFalse(vm.state.value.hasError)
    }

    @Test
    fun `expone el nombre del alumno para el detalle`() = runTest {
        val vm = createViewModel()
        advanceUntilIdle()

        assertEquals("Francisco García", vm.state.value.studentName)
    }

    @Test
    fun `expone la convocatoria seleccionada y los indices de color`() = runTest {
        val first = PasenSubjectGrade("Acceso a datos", "8", null, null, emptyList())
        val second = PasenSubjectGrade("Programación", "6", null, null, emptyList())
        val convocatoria = PasenConvocatoria(
            "1ª Evaluación", false, "", "", true, 1, listOf(first, second),
            observation = "Observación general", tutorName = "Ana", tutorDescription = "Tutor/a",
        )
        repo.grades = listOf(convocatoria)

        val vm = createViewModel()

        assertEquals(convocatoria, vm.state.value.selectedConvocatoriaData)
        assertEquals(mapOf("Acceso a datos" to 0, "Programación" to 1), vm.state.value.colorIndices)
    }
}
