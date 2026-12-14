package onion.gh0st.iMoodle.api.pasen.repository

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.api.pasen.network.PasenApiClient
import onion.gh0st.iMoodle.api.pasen.network.PasenApiException
import onion.gh0st.iMoodle.data.pasen.CachedPasenEvaluableActs
import onion.gh0st.iMoodle.data.pasen.PasenEvaluableActsCache
import onion.gh0st.iMoodle.domain.model.session.Enrollment
import onion.gh0st.iMoodle.domain.model.session.JuntaCredentials
import onion.gh0st.iMoodle.fakes.FakeCredentialsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Tests de [PasenEvaluableActsRepository].
 *
 * Cubren la caché fresca, la caducada, el refresco forzado y el flujo
 * de error.
 */
class PasenEvaluableActsRepositoryTest {

    private val credentials = JuntaCredentials("usuario", "contraseña")
    private val credentialsStore = FakeCredentialsStore()
    private val apiClient = mockk<PasenApiClient>()
    private val cache = mockk<PasenEvaluableActsCache>(relaxed = true)

    @Before
    fun setup() {
        coEvery { cache.get(any()) } returns null
    }

    @Test
    fun `a fresh cache is parsed without touching the network`() = runTest {
        credentialsStore.save(credentials)
        coEvery { cache.get("usuario") } returns CachedPasenEvaluableActs(
            rawJson = VALID_JSON,
            updatedAt = System.currentTimeMillis(),
        )

        val result = repository().getEvaluableActs()

        assertEquals("1ª Evaluación", result.single().description)
        assertEquals("Examen tema 1", result.single().subjects.single().activities.single().descriptionActivity)
        coVerify(exactly = 0) { apiClient.login(any()) }
    }

    @Test
    fun `an expired cache triggers a new login and is replaced with raw json`() = runTest {
        credentialsStore.save(credentials)
        coEvery { cache.get("usuario") } returns CachedPasenEvaluableActs(
            rawJson = """{"data":[]}""",
            updatedAt = System.currentTimeMillis() - THIRTY_ONE_MINUTES,
        )
        stubNetwork()

        val result = repository().getEvaluableActs()

        assertEquals("Examen tema 1", result.single().subjects.single().activities.single().descriptionActivity)
        coVerify(exactly = 1) { apiClient.login(credentials) }
        coVerify(exactly = 1) { apiClient.getSessionInfo("token") }
        coVerify(exactly = 1) { apiClient.getActividadesEvaluables("token", "123") }
        coVerify(exactly = 1) { cache.put("usuario", VALID_JSON) }
    }

    @Test
    fun `a corrupt fresh cache is ignored and downloaded again`() = runTest {
        credentialsStore.save(credentials)
        coEvery { cache.get("usuario") } returns CachedPasenEvaluableActs(
            rawJson = "<html>no es json</html>",
            updatedAt = System.currentTimeMillis(),
        )
        stubNetwork()

        val result = repository().getEvaluableActs()

        assertEquals(1, result.size)
        coVerify(exactly = 1) { apiClient.login(credentials) }
        coVerify(exactly = 1) { cache.put("usuario", VALID_JSON) }
    }

    @Test
    fun `forceRefresh ignores a fresh cache`() = runTest {
        credentialsStore.save(credentials)
        coEvery { cache.get("usuario") } returns CachedPasenEvaluableActs(
            rawJson = """{"data":[]}""",
            updatedAt = System.currentTimeMillis(),
        )
        stubNetwork()

        val result = repository().getEvaluableActs(forceRefresh = true)

        assertEquals(1, result.size)
        coVerify(exactly = 1) { apiClient.login(credentials) }
    }

    @Test
    fun `a login error is propagated`() = runTest {
        credentialsStore.save(credentials)
        coEvery { apiClient.login(credentials) } throws PasenApiException("sin conexión")

        val error = runCatching { repository().getEvaluableActs() }.exceptionOrNull()

        assertTrue(error is PasenApiException)
    }

    @Test
    fun `fails when there are no stored credentials`() = runTest {
        val error = runCatching { repository().getEvaluableActs() }.exceptionOrNull()

        assertTrue(error is IllegalStateException)
    }

    private fun repository() = PasenEvaluableActsRepository(
        apiClient = apiClient,
        credentialsStore = credentialsStore,
        cache = cache,
    )

    private fun stubNetwork() {
        coEvery { apiClient.login(credentials) } returns "token"
        coEvery { apiClient.getSessionInfo("token") } returns Enrollment("123", "41000000", "Centro")
        coEvery { apiClient.getActividadesEvaluables("token", "123") } returns VALID_JSON
    }

    private companion object {
        const val THIRTY_ONE_MINUTES = 31 * 60 * 1000L

        const val VALID_JSON = """
            {
              "success": false,
              "data": [
                {
                  "id_announcement": 1,
                  "description": "1ª Evaluación",
                  "isActive": true,
                  "subjects": [
                    {
                      "name": "Acceso a datos",
                      "professor": "García, Juan",
                      "activities": [
                        {
                          "id": 10,
                          "description_activity": "Examen tema 1",
                          "note": "8,5"
                        }
                      ]
                    }
                  ]
                }
              ]
            }
        """
    }
}
