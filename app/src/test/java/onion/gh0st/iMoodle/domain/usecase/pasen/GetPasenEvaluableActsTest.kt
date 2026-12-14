package onion.gh0st.iMoodle.domain.usecase.pasen

import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.domain.model.pasen.PasenEvaluableEvaluation
import onion.gh0st.iMoodle.fakes.FakePasenEvaluableActsRepository
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Tests de [GetPasenEvaluableActs].
 */
class GetPasenEvaluableActsTest {

    private val repo = FakePasenEvaluableActsRepository()
    private val useCase = GetPasenEvaluableActs(repo)

    @Test
    fun `returns the evaluations from the repository`() = runTest {
        repo.evaluations = listOf(EVALUATION)

        val result = useCase()

        assertEquals(1, result.size)
        assertEquals("1ª Evaluación", result.single().description)
    }

    @Test
    fun `propagates the forceRefresh flag`() = runTest {
        useCase(forceRefresh = true)

        assertEquals(true, repo.lastForceRefresh)
    }

    private companion object {
        val EVALUATION = PasenEvaluableEvaluation(
            id = 1,
            description = "1ª Evaluación",
            startDate = "",
            endDate = "",
            isActive = true,
            isFinal = false,
            criterions = emptyList(),
            subjects = emptyList(),
        )
    }
}
