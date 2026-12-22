package onion.gh0st.iMoodle.ui.pasenevaluables

import org.junit.Assert.assertNull
import onion.gh0st.iMoodle.domain.model.pasen.PasenTwoFactorRequiredException
import kotlinx.coroutines.test.advanceUntilIdle
import app.cash.turbine.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.MainDispatcherRule
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.domain.model.pasen.PasenEvaluableActivity
import onion.gh0st.iMoodle.domain.model.pasen.PasenEvaluableEvaluation
import onion.gh0st.iMoodle.domain.model.pasen.PasenEvaluableSubject
import onion.gh0st.iMoodle.domain.usecase.pasen.CompletePasenTwoFactor
import onion.gh0st.iMoodle.domain.usecase.pasen.GetPasenEvaluableActs
import onion.gh0st.iMoodle.fakes.FakePasenEvaluableActsRepository
import onion.gh0st.iMoodle.fakes.FakePasenTwoFactorRepository
import onion.gh0st.iMoodle.ui.common.PasenTwoFactorController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Tests de [PasenEvaluablesViewModel].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PasenEvaluablesViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repo = FakePasenEvaluableActsRepository()
    private val twoFactorRepo = FakePasenTwoFactorRepository()

    private fun createViewModel(): PasenEvaluablesViewModel =
        PasenEvaluablesViewModel(
            getPasenEvaluableActs = GetPasenEvaluableActs(repo),
            twoFactor = PasenTwoFactorController(CompletePasenTwoFactor(twoFactorRepo)),
        )

    @Test
    fun `successful load selects the active evaluation and groups by subject`() = runTest {
        repo.evaluations = EVALUATIONS

        val vm = createViewModel()
        val state = vm.state.value

        assertFalse(state.isLoading)
        assertFalse(state.hasError)
        assertTrue(state.hasAnyActivities)
        assertEquals(FIRST_EVALUATION_ID, state.selectedEvaluation?.id)
        assertEquals(5, state.items.size)
        assertEquals(
            EvaluableActsItem.SubjectHeader("Acceso a datos", 0),
            state.items[0],
        )
        assertEquals("Examen 1", (state.items[1] as EvaluableActsItem.Activity).activity.descriptionActivity)
        assertEquals("Examen 2", (state.items[2] as EvaluableActsItem.Activity).activity.descriptionActivity)
        assertEquals(
            EvaluableActsItem.SubjectHeader("Programación", 3),
            state.items[3],
        )
        assertEquals("Diario", (state.items[4] as EvaluableActsItem.Activity).activity.descriptionActivity)
    }

    @Test
    fun `subjects without activities are not painted`() = runTest {
        repo.evaluations = EVALUATIONS

        val vm = createViewModel()

        assertTrue(
            vm.state.value.items.none { item ->
                item is EvaluableActsItem.SubjectHeader && item.name == "Sin actividades"
            },
        )
    }

    @Test
    fun `selecting another evaluation changes the visible items`() = runTest {
        repo.evaluations = EVALUATIONS
        val vm = createViewModel()

        vm.setEvaluation(SECOND_EVALUATION_ID)

        assertEquals(SECOND_EVALUATION_ID, vm.state.value.selectedEvaluation?.id)
        assertEquals(2, vm.state.value.items.size)
        assertEquals(
            "Trabajo final",
            (vm.state.value.items[1] as EvaluableActsItem.Activity).activity.descriptionActivity,
        )
    }

    @Test
    fun `showNextEvaluation walks forward and stops at the last`() = runTest {
        repo.evaluations = EVALUATIONS
        val vm = createViewModel()

        vm.showNextEvaluation()
        assertEquals(SECOND_EVALUATION_ID, vm.state.value.selectedEvaluation?.id)

        vm.showNextEvaluation()
        assertEquals(SECOND_EVALUATION_ID, vm.state.value.selectedEvaluation?.id)
    }

    @Test
    fun `showPreviousEvaluation walks back and stops at the first`() = runTest {
        repo.evaluations = EVALUATIONS
        val vm = createViewModel()

        vm.showPreviousEvaluation()
        assertEquals(FIRST_EVALUATION_ID, vm.state.value.selectedEvaluation?.id)

        vm.setEvaluation(SECOND_EVALUATION_ID)
        vm.showPreviousEvaluation()
        assertEquals(FIRST_EVALUATION_ID, vm.state.value.selectedEvaluation?.id)
    }

    @Test
    fun `refresh requests a forced reload`() = runTest {
        repo.evaluations = EVALUATIONS
        val vm = createViewModel()

        vm.refresh()

        assertEquals(true, repo.lastForceRefresh)
    }

    @Test
    fun `load error emits an error event and sets hasError`() = runTest {
        repo.evaluableActsError = RuntimeException("boom")

        val vm = createViewModel()

        assertFalse(vm.state.value.isLoading)
        assertTrue(vm.state.value.hasError)
        assertFalse(vm.state.value.hasAnyActivities)
        vm.events.test {
            val event = awaitItem() as PasenEvaluablesUiEvent.ShowError
            assertEquals(R.string.error_pasen_evaluables_load, event.messageResId)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `an empty response leaves the screen without activities`() = runTest {
        val vm = createViewModel()

        assertFalse(vm.state.value.isLoading)
        assertFalse(vm.state.value.hasAnyActivities)
        assertTrue(vm.state.value.items.isEmpty())
        assertEquals(null, vm.state.value.selectedEvaluation)
    }

    private companion object {
        const val FIRST_EVALUATION_ID = 1
        const val SECOND_EVALUATION_ID = 2

        val EVALUATIONS = listOf(
            PasenEvaluableEvaluation(
                id = FIRST_EVALUATION_ID,
                description = "1ª Evaluación",
                startDate = "01/10/2026",
                endDate = "20/12/2026",
                isActive = true,
                isFinal = false,
                criterions = emptyList(),
                subjects = listOf(
                    PasenEvaluableSubject(
                        name = "Acceso a datos",
                        professor = "García, Juan",
                        activities = listOf(
                            activity(id = 10, title = "Examen 1"),
                            activity(id = 11, title = "Examen 2"),
                        ),
                    ),
                    PasenEvaluableSubject(
                        name = "Sin actividades",
                        professor = "",
                        activities = emptyList(),
                    ),
                    PasenEvaluableSubject(
                        name = "Programación",
                        professor = "Pérez, Ana",
                        activities = listOf(activity(id = 12, title = "Diario")),
                    ),
                ),
            ),
            PasenEvaluableEvaluation(
                id = SECOND_EVALUATION_ID,
                description = "Final",
                startDate = "",
                endDate = "",
                isActive = false,
                isFinal = true,
                criterions = emptyList(),
                subjects = listOf(
                    PasenEvaluableSubject(
                        name = "Acceso a datos",
                        professor = "García, Juan",
                        activities = listOf(activity(id = 20, title = "Trabajo final")),
                    ),
                ),
            ),
        )

        fun activity(id: Int, title: String) = PasenEvaluableActivity(
            id = id,
            order = id,
            startDate = "",
            endDate = "",
            startHour = "",
            endHour = "",
            descriptionActivity = title,
            subjectActivity = "",
            typeActivity = "",
            category = "",
            categoryComment = "",
            subjectDescription = "",
            attachedDescription = "",
            detail = "",
            information = "",
            professor = "",
            note = "",
            notes = emptyList(),
            diaryScores = emptyList(),
            actaOrder = 0,
            isAttitude = false,
            creationDate = "",
            isEvaluatedByCompetences = false,
            isFormativeProfessional = false,
            categoryId = "",
            publicationId = "",
            isCheck = true,
            isCurrent = true,
            isDiary = true,
            isForAll = false,
            isPostNote = true,
            isSchedule = false,
            usesQualificationModel = false,
            url = "",
        )
    }

    @Test
    fun `el doble factor expone el reto y el código correcto recarga`() = runTest {
        repo.evaluableActsError = PasenTwoFactorRequiredException(sendTo = "***678")

        val vm = createViewModel()

        assertEquals("***678", vm.twoFactorChallenge.value?.sendTo)
        assertTrue(vm.state.value.hasError)

        repo.evaluableActsError = null
        repo.evaluations = EVALUATIONS
        vm.submitTwoFactor(code = "123456", trustDevice = true)
        advanceUntilIdle()

        assertNull(vm.twoFactorChallenge.value)
        assertEquals("123456", twoFactorRepo.lastCode)
        assertEquals(EVALUATIONS.size, vm.state.value.evaluations.size)
        assertFalse(vm.state.value.hasError)
    }
}
