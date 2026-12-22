package onion.gh0st.iMoodle.ui.pasenattendance

import onion.gh0st.iMoodle.domain.model.pasen.PasenTwoFactorRequiredException
import kotlinx.coroutines.test.advanceUntilIdle
import app.cash.turbine.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.MainDispatcherRule
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.domain.model.pasen.PasenAbsence
import onion.gh0st.iMoodle.domain.model.pasen.PasenAbsenceState
import onion.gh0st.iMoodle.domain.usecase.pasen.CompletePasenTwoFactor
import onion.gh0st.iMoodle.domain.usecase.pasen.GetPasenAttendance
import onion.gh0st.iMoodle.fakes.FakePasenAttendanceRepository
import onion.gh0st.iMoodle.fakes.FakePasenTwoFactorRepository
import onion.gh0st.iMoodle.ui.common.PasenTwoFactorController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Tests de [PasenAttendanceViewModel].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PasenAttendanceViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repo = FakePasenAttendanceRepository()
    private val twoFactorRepo = FakePasenTwoFactorRepository()

    private fun createViewModel(): PasenAttendanceViewModel =
        PasenAttendanceViewModel(
            getPasenAttendance = GetPasenAttendance(repo),
            twoFactor = PasenTwoFactorController(CompletePasenTwoFactor(twoFactorRepo)),
        )

    @Test
    fun `successful load publishes absences and summary counts`() = runTest {
        repo.absences = SAMPLE_ABSENCES

        val vm = createViewModel()

        assertFalse(vm.state.value.isLoading)
        assertFalse(vm.state.value.hasError)
        assertEquals(4, vm.state.value.total)
        assertEquals(2, vm.state.value.unjustified)
        assertEquals(0, vm.state.value.pending)
        assertEquals(1, vm.state.value.justified)
        assertEquals(1, vm.state.value.delays)
        assertEquals(4, vm.state.value.filtered.size)
    }

    @Test
    fun `items are grouped by date and sorted by subject`() = runTest {
        repo.absences = SAMPLE_ABSENCES

        val vm = createViewModel()
        val items = vm.state.value.items

        assertEquals(7, items.size)
        assertEquals(AttendanceItem.DateHeader("02/12/2026"), items[0])
        val firstDateAbsences = listOf(items[1], items[2]).map { item ->
            (item as AttendanceItem.Absence).absence.subject
        }
        assertEquals(listOf("Acceso a datos", "Programación"), firstDateAbsences)
        assertEquals(AttendanceItem.DateHeader("03/12/2026"), items[3])
    }

    @Test
    fun `filter unjustified only keeps absences without justification`() = runTest {
        repo.absences = SAMPLE_ABSENCES
        val vm = createViewModel()

        vm.setFilter(PasenAttendanceFilter.UNJUSTIFIED)

        assertEquals(2, vm.state.value.filtered.size)
        assertTrue(vm.state.value.filtered.all { absence -> absence.isJustified == false })
        assertEquals(4, vm.state.value.items.size)
    }

    @Test
    fun `filter justified only keeps justified absences`() = runTest {
        repo.absences = SAMPLE_ABSENCES
        val vm = createViewModel()

        vm.setFilter(PasenAttendanceFilter.JUSTIFIED)

        assertEquals(1, vm.state.value.filtered.size)
        assertEquals("Programación", vm.state.value.filtered.single().subject)
    }

    @Test
    fun `delays are not counted as unjustified absences`() = runTest {
        repo.absences = SAMPLE_ABSENCES
        val vm = createViewModel()

        assertEquals(2, vm.state.value.unjustified)
        assertEquals(1, vm.state.value.delays)
        assertNull(vm.state.value.filtered.first { absence -> absence.isDelay }.isJustified)
    }

    @Test
    fun `pending absences are counted and filtered apart from unjustified`() = runTest {
        repo.absences = listOf(PENDING)
        val vm = createViewModel()

        assertEquals(1, vm.state.value.pending)
        assertEquals(0, vm.state.value.unjustified)
        assertEquals(PasenAbsenceState.PENDING, vm.state.value.filtered.single().state)

        vm.setFilter(PasenAttendanceFilter.PENDING)

        assertEquals(listOf(PENDING), vm.state.value.filtered)
    }

    @Test
    fun `showNextFilter walks the chips and stops at the last`() = runTest {
        repo.absences = SAMPLE_ABSENCES
        val vm = createViewModel()

        vm.showNextFilter()
        assertEquals(PasenAttendanceFilter.UNJUSTIFIED, vm.state.value.filter)

        vm.showNextFilter()
        assertEquals(PasenAttendanceFilter.PENDING, vm.state.value.filter)

        vm.showNextFilter()
        assertEquals(PasenAttendanceFilter.JUSTIFIED, vm.state.value.filter)

        vm.showNextFilter()
        assertEquals(PasenAttendanceFilter.JUSTIFIED, vm.state.value.filter)
    }

    @Test
    fun `showPreviousFilter walks back and stops at the first`() = runTest {
        repo.absences = SAMPLE_ABSENCES
        val vm = createViewModel()
        vm.setFilter(PasenAttendanceFilter.JUSTIFIED)

        vm.showPreviousFilter()
        assertEquals(PasenAttendanceFilter.PENDING, vm.state.value.filter)

        vm.showPreviousFilter()
        assertEquals(PasenAttendanceFilter.UNJUSTIFIED, vm.state.value.filter)

        vm.showPreviousFilter()
        assertEquals(PasenAttendanceFilter.ALL, vm.state.value.filter)

        vm.showPreviousFilter()
        assertEquals(PasenAttendanceFilter.ALL, vm.state.value.filter)
    }

    @Test
    fun `load error emits an error event and sets hasError`() = runTest {
        repo.attendanceError = RuntimeException("boom")

        val vm = createViewModel()

        assertFalse(vm.state.value.isLoading)
        assertTrue(vm.state.value.hasError)
        vm.events.test {
            val event = awaitItem() as PasenAttendanceUiEvent.ShowError
            assertEquals(R.string.error_attendance_load, event.messageResId)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `refresh requests a forced reload`() = runTest {
        repo.absences = SAMPLE_ABSENCES
        val vm = createViewModel()

        vm.refresh()

        assertEquals(true, repo.lastForceRefresh)
    }

    @Test
    fun `an absence without date goes into an unknown date header`() = runTest {
        repo.absences = listOf(ABSENCE_WITHOUT_DATE)

        val vm = createViewModel()

        assertEquals(AttendanceItem.DateHeader(""), vm.state.value.items.first())
    }

    private companion object {
        val ACCESO = PasenAbsence(
            date = "02/12/2026",
            subject = "Acceso a datos",
            type = "Falta",
            isJustified = false,
            reason = null,
            hours = 2,
            teacher = null,
            rawFields = emptyMap(),
        )
        val PROGRAMACION = PasenAbsence(
            date = "02/12/2026",
            subject = "Programación",
            type = "Falta",
            isJustified = true,
            reason = "Cita médica",
            hours = 1,
            teacher = null,
            rawFields = emptyMap(),
        )
        val INTERFACES = PasenAbsence(
            date = "03/12/2026",
            subject = "Desarrollo de interfaces",
            type = "Falta",
            isJustified = false,
            reason = null,
            hours = 3,
            teacher = null,
            rawFields = emptyMap(),
        )
        val DELAY = PasenAbsence(
            date = "04/12/2026",
            subject = "Historia",
            type = "",
            isJustified = null,
            reason = null,
            hours = null,
            teacher = null,
            rawFields = emptyMap(),
            isDelay = true,
        )
        val PENDING = PasenAbsence(
            date = "20/11/2026",
            subject = "Itinerario Personal para la Empleabilidad II",
            type = "",
            isJustified = null,
            reason = null,
            hours = null,
            teacher = null,
            rawFields = emptyMap(),
            timeSlot = "8:30 - 9:30",
            isPending = true,
        )
        val ABSENCE_WITHOUT_DATE = ACCESO.copy(date = "")
        val SAMPLE_ABSENCES = listOf(ACCESO, PROGRAMACION, INTERFACES, DELAY)
    }

    @Test
    fun `el doble factor expone el reto y el código correcto recarga`() = runTest {
        repo.attendanceError = PasenTwoFactorRequiredException(sendTo = "***678")

        val vm = createViewModel()

        assertEquals("***678", vm.twoFactorChallenge.value?.sendTo)
        assertTrue(vm.state.value.hasError)

        repo.attendanceError = null
        repo.absences = SAMPLE_ABSENCES
        vm.submitTwoFactor(code = "123456", trustDevice = false)
        advanceUntilIdle()

        assertNull(vm.twoFactorChallenge.value)
        assertEquals("123456", twoFactorRepo.lastCode)
        assertEquals(SAMPLE_ABSENCES.size, vm.state.value.total)
        assertFalse(vm.state.value.hasError)
    }
}
