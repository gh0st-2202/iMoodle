package onion.gh0st.iMoodle.ui.schedule

import org.junit.Assert.assertNull
import onion.gh0st.iMoodle.domain.model.pasen.PasenTwoFactorRequiredException
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.MainDispatcherRule
import onion.gh0st.iMoodle.domain.model.schedule.ScheduleSlot
import onion.gh0st.iMoodle.domain.usecase.pasen.CompletePasenTwoFactor
import onion.gh0st.iMoodle.domain.usecase.schedule.GetSchedule
import onion.gh0st.iMoodle.fakes.FakePasenTwoFactorRepository
import onion.gh0st.iMoodle.fakes.FakeScheduleRepository
import onion.gh0st.iMoodle.ui.common.PasenTwoFactorController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Tests del filtro por días de [ScheduleViewModel].
 *
 * Comprueban los días disponibles, el orden, la selección inicial
 * (hoy o el primer día con clases) y el filtrado de franjas. El badge
 * de faltas ya no existe, así que no se prueba.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ScheduleViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeScheduleRepository()
    private val twoFactorRepo = FakePasenTwoFactorRepository()

    private fun createViewModel(): ScheduleViewModel =
        ScheduleViewModel(
            getSchedule = GetSchedule(repository),
            twoFactor = PasenTwoFactorController(CompletePasenTwoFactor(twoFactorRepo)),
        )

    private fun slot(
        day: String,
        section: Int,
        subject: String = "Asignatura",
    ) = ScheduleSlot(
        day = day,
        hoursection = "8:30 - 9:30",
        section = section,
        subject = subject,
        professor = "Profesor",
        codeSection = section,
    )

    @Test
    fun `available days are ordered from monday to sunday and omit empty days`() = runTest {
        repository.slots = listOf(
            slot("Viernes", 1),
            slot("Lunes", 1),
            slot("Miércoles", 1),
        )

        val vm = createViewModel()

        assertEquals(listOf("Lunes", "Miércoles", "Viernes"), vm.state.value.days)
    }

    @Test
    fun `default day is today when today has classes`() {
        val vm = createViewModel()

        assertEquals("Martes", vm.defaultDay(listOf("Lunes", "Martes"), todayName = "Martes"))
    }

    @Test
    fun `default day falls back to the first day with classes`() {
        val vm = createViewModel()

        assertEquals("Lunes", vm.defaultDay(listOf("Lunes", "Viernes"), todayName = "Miércoles"))
    }

    @Test
    fun `default day is empty without classes`() {
        val vm = createViewModel()

        assertEquals("", vm.defaultDay(emptyList(), todayName = "Lunes"))
    }

    @Test
    fun `initial selection shows only the slots of the selected day`() = runTest {
        repository.slots = listOf(
            slot("Lunes", 1, subject = "Lunes A"),
            slot("Lunes", 2, subject = "Lunes B"),
            slot("Martes", 1, subject = "Martes A"),
        )

        val vm = createViewModel()
        val state = vm.state.value

        assertTrue(state.selectedDay in state.days)
        val slots = state.items.filterIsInstance<ScheduleItem.Slot>()
        assertEquals(
            repository.slots.count { it.day == state.selectedDay },
            slots.size,
        )
        assertTrue(slots.all { it.data.day == state.selectedDay })
    }

    @Test
    fun `setDay shows that day's slots sorted by section`() = runTest {
        repository.slots = listOf(
            slot("Lunes", 3, subject = "Tercera"),
            slot("Lunes", 1, subject = "Primera"),
            slot("Lunes", 2, subject = "Segunda"),
            slot("Martes", 1, subject = "Otra"),
        )

        val vm = createViewModel()
        vm.setDay("Lunes")

        val subjects = vm.state.value.items
            .filterIsInstance<ScheduleItem.Slot>()
            .map { it.data.subject }
        assertEquals(listOf("Primera", "Segunda", "Tercera"), subjects)
    }

    @Test
    fun `setDay to the same day does not rebuild the list`() = runTest {
        repository.slots = listOf(slot("Lunes", 1))
        val vm = createViewModel()
        vm.setDay("Lunes")
        val before = vm.state.value.items

        vm.setDay("Lunes")

        assertEquals(before, vm.state.value.items)
    }

    @Test
    fun `showNextDay advances to the next available day`() = runTest {
        repository.slots = listOf(
            slot("Lunes", 1),
            slot("Miércoles", 1),
            slot("Viernes", 1),
        )
        val vm = createViewModel()
        vm.setDay("Lunes")

        vm.showNextDay()
        assertEquals("Miércoles", vm.state.value.selectedDay)

        vm.showNextDay()
        assertEquals("Viernes", vm.state.value.selectedDay)
    }

    @Test
    fun `showPreviousDay returns to the previous available day`() = runTest {
        repository.slots = listOf(
            slot("Lunes", 1),
            slot("Miércoles", 1),
            slot("Viernes", 1),
        )
        val vm = createViewModel()
        vm.setDay("Viernes")

        vm.showPreviousDay()
        assertEquals("Miércoles", vm.state.value.selectedDay)

        vm.showPreviousDay()
        assertEquals("Lunes", vm.state.value.selectedDay)
    }

    @Test
    fun `day swipe stops at the first and last day`() = runTest {
        repository.slots = listOf(
            slot("Lunes", 1),
            slot("Viernes", 1),
        )
        val vm = createViewModel()

        vm.setDay("Lunes")
        vm.showPreviousDay()
        assertEquals("Lunes", vm.state.value.selectedDay)

        vm.setDay("Viernes")
        vm.showNextDay()
        assertEquals("Viernes", vm.state.value.selectedDay)
    }

    @Test
    fun `day swipe does nothing without available days`() = runTest {
        repository.slots = emptyList()
        val vm = createViewModel()

        vm.showNextDay()
        vm.showPreviousDay()

        assertEquals("", vm.state.value.selectedDay)
        assertTrue(vm.state.value.items.isEmpty())
    }

    @Test
    fun `each subject gets a stable color distinct from the others`() = runTest {
        repository.slots = listOf(
            slot("Lunes", 1, subject = "B"),
            slot("Lunes", 2, subject = "A"),
            slot("Lunes", 3, subject = "C"),
        )

        val vm = createViewModel()

        val colorsBySubject = vm.state.value.items
            .filterIsInstance<ScheduleItem.Slot>()
            .associate { it.data.subject to it.colorResId }
        assertEquals(3, colorsBySubject.values.distinct().size)
    }

    @Test
    fun `an empty schedule produces no days and no items`() = runTest {
        repository.slots = emptyList()

        val vm = createViewModel()

        assertTrue(vm.state.value.days.isEmpty())
        assertEquals("", vm.state.value.selectedDay)
        assertTrue(vm.state.value.items.isEmpty())
        assertFalse(vm.state.value.isLoading)
    }

    @Test
    fun `el doble factor expone el reto y el código correcto recarga`() = runTest {
        repository.error = PasenTwoFactorRequiredException(sendTo = "***678")

        val vm = createViewModel()

        assertEquals("***678", vm.twoFactorChallenge.value?.sendTo)
        assertFalse(vm.state.value.isLoading)

        repository.error = null
        repository.slots = listOf(slot("Lunes", 1))
        vm.submitTwoFactor(code = "123456", trustDevice = true)
        advanceUntilIdle()

        assertNull(vm.twoFactorChallenge.value)
        assertEquals("123456", twoFactorRepo.lastCode)
        assertEquals("Lunes", vm.state.value.selectedDay)
        assertTrue(vm.state.value.items.isNotEmpty())
    }
}
