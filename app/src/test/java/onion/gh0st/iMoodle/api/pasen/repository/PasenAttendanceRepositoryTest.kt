package onion.gh0st.iMoodle.api.pasen.repository

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.api.pasen.network.PasenApiClient
import onion.gh0st.iMoodle.api.pasen.network.PasenApiException
import onion.gh0st.iMoodle.data.pasen.CachedPasenAttendance
import onion.gh0st.iMoodle.data.pasen.PasenAttendanceCache
import onion.gh0st.iMoodle.domain.model.pasen.PasenAbsence
import onion.gh0st.iMoodle.domain.model.session.Enrollment
import onion.gh0st.iMoodle.domain.model.session.JuntaCredentials
import onion.gh0st.iMoodle.fakes.FakeCredentialsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Tests de [PasenAttendanceRepository].
 *
 * Cubren la caché fresca, la caducada, el refresco forzado y el flujo
 * de error.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PasenAttendanceRepositoryTest {

    private val credentials = JuntaCredentials("usuario", "contraseña")
    private val credentialsStore = FakeCredentialsStore()
    private val apiClient = mockk<PasenApiClient>()
    private val attendanceCache = mockk<PasenAttendanceCache>(relaxed = true)

    @Before
    fun setup() {
        coEvery { attendanceCache.get(any()) } returns null
    }

    @Test
    fun `a fresh cache is returned without touching the network`() = runTest {
        credentialsStore.save(credentials)
        coEvery { attendanceCache.get("usuario") } returns CachedPasenAttendance(
            absences = listOf(ABSENCE),
            updatedAt = System.currentTimeMillis(),
        )

        val result = repository().getAttendance()

        assertEquals(listOf(ABSENCE), result)
        coVerify(exactly = 0) { apiClient.login(any()) }
    }

    @Test
    fun `an expired cache triggers a new login and is replaced`() = runTest {
        credentialsStore.save(credentials)
        coEvery { attendanceCache.get("usuario") } returns CachedPasenAttendance(
            absences = listOf(ABSENCE),
            updatedAt = System.currentTimeMillis() - THIRTY_ONE_MINUTES,
        )
        stubNetwork()

        val result = repository().getAttendance()

        assertEquals(1, result.size)
        assertEquals("Itinerario Personal para la Empleabilidad II", result.single().subject)
        coVerify(exactly = 1) { apiClient.login(credentials) }
        coVerify { attendanceCache.put("usuario", result) }
    }

    @Test
    fun `forceRefresh ignores a fresh cache`() = runTest {
        credentialsStore.save(credentials)
        coEvery { attendanceCache.get("usuario") } returns CachedPasenAttendance(
            absences = listOf(ABSENCE),
            updatedAt = System.currentTimeMillis(),
        )
        stubNetwork()

        val result = repository().getAttendance(forceRefresh = true)

        assertEquals("Itinerario Personal para la Empleabilidad II", result.single().subject)
        coVerify(exactly = 1) { apiClient.login(credentials) }
    }

    @Test
    fun `a login error is propagated`() = runTest {
        credentialsStore.save(credentials)
        coEvery { apiClient.login(credentials) } throws PasenApiException("sin conexión")

        val error = runCatching { repository().getAttendance() }.exceptionOrNull()

        assertTrue(error is PasenApiException)
    }

    @Test
    fun `fails when there are no stored credentials`() = runTest {
        val error = runCatching { repository().getAttendance() }.exceptionOrNull()

        assertTrue(error is IllegalStateException)
    }

    private fun repository() = PasenAttendanceRepository(
        apiClient = apiClient,
        credentialsStore = credentialsStore,
        attendanceCache = attendanceCache,
    )

    private fun stubNetwork() {
        coEvery { apiClient.login(credentials) } returns "token"
        coEvery { apiClient.getSessionInfo("token") } returns Enrollment("123", "41000000", "Centro")
        coEvery { apiClient.getFaltas("token", "123") } returns VALID_JSON
    }

    private companion object {
        val ABSENCE = PasenAbsence(
            date = "02/12/2026",
            subject = "Acceso a datos",
            type = "Falta",
            isJustified = false,
            reason = null,
            hours = 2,
            teacher = "García, Juan",
            rawFields = emptyMap(),
        )

        const val THIRTY_ONE_MINUTES = 31 * 60 * 1000L

        const val VALID_JSON = """
            {
              "success": true,
              "data": [
                {
                  "section": "noviembre 2026",
                  "items": [
                    {
                      "type": "I",
                      "subject": "Itinerario Personal para la Empleabilidad II",
                      "dateabsence": "20/11/2026",
                      "motive": "",
                      "typetext": "Injustificada"
                    }
                  ]
                }
              ]
            }
        """
    }
}
