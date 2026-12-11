package onion.gh0st.iMoodle.api.pasen.repository

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.api.pasen.network.PasenApiClient
import onion.gh0st.iMoodle.api.pasen.network.PasenApiException
import onion.gh0st.iMoodle.data.session.UserProfileCache
import onion.gh0st.iMoodle.domain.model.session.Enrollment
import onion.gh0st.iMoodle.domain.model.session.JuntaCredentials
import onion.gh0st.iMoodle.domain.model.session.User
import onion.gh0st.iMoodle.fakes.FakeCredentialsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Tests de [PasenUserProfileRepository] centrados en la foto de iPasen.
 *
 * Protegen tres comportamientos:
 *
 * 1. La foto se descarga y se expone como ruta local.
 * 2. Si ya está cacheada, no se vuelve a hacer login.
 * 3. Un fallo al bajar la foto no pierde los datos personales.
 */
class PasenUserProfileRepositoryTest {

    private val credentials = JuntaCredentials("12345678Z", "secreta")
    private val credentialsStore = FakeCredentialsStore()
    private val apiClient = mockk<PasenApiClient>()
    private val userProfileCache = mockk<UserProfileCache>(relaxed = true)

    private val baseUser = User(
        id = 1,
        username = credentials.username,
        firstname = "Ana",
        lastname = "García",
        fullname = "Ana García",
        email = "ana@example.com",
    )

    @Test
    fun `downloads the iPasen avatar and exposes its local path`() = runTest {
        stubNetwork()
        coEvery { userProfileCache.get(any()) } returns null
        coEvery { userProfileCache.getAvatarPath(any()) } returns null
        coEvery { userProfileCache.putAvatar(any(), any()) } returns "/cache/pasen_avatar.jpg"

        val enriched = repository().enrich(baseUser)

        assertEquals("/cache/pasen_avatar.jpg", enriched.pasenProfileImagePath)
        assertEquals("IES Test", enriched.centerName)
        assertEquals("01/01/2005", enriched.birthDate)
        assertEquals("21 años", enriched.age)
        assertEquals("Hombre", enriched.gender)
        coVerify(exactly = 1) {
            userProfileCache.putAvatar(baseUser.username, byteArrayOf(1, 2, 3))
        }
    }

    @Test
    fun `uses the cached avatar without logging in again`() = runTest {
        coEvery { userProfileCache.get(baseUser.username) } returns UserProfileCache.CachedProfile(
            centerName = "IES Test",
            birthDate = "01/01/2005",
            age = "21 años",
            gender = "Hombre",
            avatarChecked = true,
        )
        coEvery { userProfileCache.getAvatarPath(baseUser.username) } returns "/cache/pasen_avatar.jpg"

        val enriched = repository().enrich(baseUser)

        assertEquals("/cache/pasen_avatar.jpg", enriched.pasenProfileImagePath)
        coVerify(exactly = 0) { apiClient.login(any()) }
    }

    @Test
    fun `an old cache without avatar check forces a download`() = runTest {
        stubNetwork()
        coEvery { userProfileCache.get(baseUser.username) } returns UserProfileCache.CachedProfile(
            centerName = "IES antiguo",
            birthDate = "01/01/2005",
            age = "21 años",
            gender = "Hombre",
            avatarChecked = false,
        )
        coEvery { userProfileCache.getAvatarPath(any()) } returns null
        coEvery { userProfileCache.putAvatar(any(), any()) } returns "/cache/pasen_avatar.jpg"

        val enriched = repository().enrich(baseUser)

        assertEquals("/cache/pasen_avatar.jpg", enriched.pasenProfileImagePath)
        assertEquals("IES Test", enriched.centerName)
        coVerify(exactly = 1) { apiClient.login(credentials) }
    }

    @Test
    fun `an avatar failure keeps personal data and the previous photo`() = runTest {
        stubNetwork()
        coEvery { apiClient.getImagenAlumno("token", "123") } throws PasenApiException("sin foto")
        coEvery { userProfileCache.get(any()) } returns null
        coEvery { userProfileCache.getAvatarPath(baseUser.username) } returns "/cache/avatar_anterior.jpg"

        val enriched = repository().enrich(baseUser)

        assertEquals("/cache/avatar_anterior.jpg", enriched.pasenProfileImagePath)
        assertEquals("IES Test", enriched.centerName)
        assertEquals("01/01/2005", enriched.birthDate)
    }

    @Test
    fun `an avatar failure without previous photo leaves the path empty`() = runTest {
        stubNetwork()
        coEvery { apiClient.getImagenAlumno("token", "123") } throws PasenApiException("sin foto")
        coEvery { userProfileCache.get(any()) } returns null
        coEvery { userProfileCache.getAvatarPath(any()) } returns null

        val enriched = repository().enrich(baseUser)

        assertNull(enriched.pasenProfileImagePath)
        assertEquals("IES Test", enriched.centerName)
    }

    private fun repository() = PasenUserProfileRepository(
        apiClient = apiClient,
        credentialsStore = credentialsStore,
        userProfileCache = userProfileCache,
    )

    private suspend fun stubNetwork() {
        credentialsStore.save(credentials)
        coEvery { apiClient.login(credentials) } returns "token"
        coEvery { apiClient.getSessionInfo("token") } returns Enrollment(
            id = "123",
            centerCode = "41000000",
            centerName = "IES Test",
        )
        coEvery { apiClient.getDatosAlumno("token", "123") } returns STUDENT_DATA
        coEvery { apiClient.getImagenAlumno("token", "123") } returns byteArrayOf(1, 2, 3)
    }

    private companion object {
        const val STUDENT_DATA = """
            {
              "success": true,
              "data": [
                {
                  "section": "Datos Personales",
                  "items": [
                    ["Fecha de nacimiento", "01/01/2005"],
                    ["Edad", "21 años"],
                    ["Sexo", "Hombre"]
                  ]
                }
              ]
            }
        """
    }
}
