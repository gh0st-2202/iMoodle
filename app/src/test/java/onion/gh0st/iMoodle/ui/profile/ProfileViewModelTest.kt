package onion.gh0st.iMoodle.ui.profile

import onion.gh0st.iMoodle.domain.model.pasen.PasenTwoFactorRequiredException
import app.cash.turbine.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.MainDispatcherRule
import onion.gh0st.iMoodle.domain.model.session.Provincia
import onion.gh0st.iMoodle.domain.usecase.session.EnrichUserProfile
import onion.gh0st.iMoodle.domain.usecase.session.GetCurrentUser
import onion.gh0st.iMoodle.domain.usecase.session.Logout
import onion.gh0st.iMoodle.domain.usecase.session.ObserveSession
import onion.gh0st.iMoodle.domain.usecase.pasen.CompletePasenTwoFactor
import onion.gh0st.iMoodle.domain.usecase.session.UpdateCurrentUser
import onion.gh0st.iMoodle.fakes.FakeBiometricLockRepository
import onion.gh0st.iMoodle.fakes.FakePasenTwoFactorRepository
import onion.gh0st.iMoodle.fakes.FakeSessionRepository
import onion.gh0st.iMoodle.fakes.FakeUserProfileRepository
import onion.gh0st.iMoodle.fakes.TestSessions
import onion.gh0st.iMoodle.ui.common.PasenTwoFactorController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/**
 * Tests de [ProfileViewModel].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val testUser = TestSessions.user()
    private val profileRepo = FakeUserProfileRepository()
    private val twoFactorRepo = FakePasenTwoFactorRepository()

    private fun createViewModel(sessionRepo: FakeSessionRepository): ProfileViewModel =
        ProfileViewModel(
            observeSession = ObserveSession(sessionRepo),
            getCurrentUser = GetCurrentUser(sessionRepo),
            enrichUserProfile = EnrichUserProfile(profileRepo),
            updateCurrentUser = UpdateCurrentUser(sessionRepo),
            performLogout = Logout(sessionRepo, FakeBiometricLockRepository()),
            twoFactor = PasenTwoFactorController(CompletePasenTwoFactor(twoFactorRepo)),
        )

    @Test
    fun `init without session leaves user null and stops loading`() = runTest {
        val sessionRepo = FakeSessionRepository()

        val vm = createViewModel(sessionRepo)
        advanceUntilIdle()

        with(vm.uiState.value) {
            assertNull(user)
            assertNull(provincia)
            assertFalse(isLoading)
        }
    }

    @Test
    fun `init with session seeds user and provincia then refreshes`() = runTest {
        val sessionRepo = FakeSessionRepository(
            TestSessions.active(testUser, Provincia.CORDOBA),
        )

        val vm = createViewModel(sessionRepo)
        advanceUntilIdle()

        with(vm.uiState.value) {
            assertEquals(testUser, user)
            assertEquals("Córdoba", provincia)
            assertFalse(isLoading)
        }
    }

    @Test
    fun `successful refresh invokes updateUser on session repo`() = runTest {
        val sessionRepo = FakeSessionRepository(
            TestSessions.active(testUser, Provincia.CORDOBA),
        )

        createViewModel(sessionRepo)
        advanceUntilIdle()

        assertEquals(testUser, sessionRepo.session.value?.user)
    }

    @Test
    fun `enrichment fills profile fields and updates ui state`() = runTest {
        val sessionRepo = FakeSessionRepository(
            TestSessions.active(testUser, Provincia.CORDOBA),
        )
        profileRepo.result = { user ->
            user.copy(
                centerName = "IES Test",
                birthDate = "01/01/2005",
                age = "21 años",
                gender = "Hombre",
            )
        }

        val vm = createViewModel(sessionRepo)
        advanceUntilIdle()

        with(vm.uiState.value.user!!) {
            assertEquals("IES Test", centerName)
            assertEquals("01/01/2005", birthDate)
            assertEquals("21 años", age)
            assertEquals("Hombre", gender)
        }
    }

    @Test
    fun `enrichment exposes the iPasen avatar path`() = runTest {
        val sessionRepo = FakeSessionRepository(
            TestSessions.active(testUser, Provincia.CORDOBA),
        )
        profileRepo.result = { user ->
            user.copy(pasenProfileImagePath = "/cache/pasen_avatar.jpg")
        }

        val vm = createViewModel(sessionRepo)
        advanceUntilIdle()

        assertEquals("/cache/pasen_avatar.jpg", vm.uiState.value.user?.pasenProfileImagePath)
    }

    @Test
    fun `identity refresh preserves the already downloaded iPasen avatar`() = runTest {
        val enrichedUser = testUser.copy(
            centerName = "IES Test",
            birthDate = "01/01/2005",
            age = "21 años",
            gender = "Hombre",
            pasenProfileImagePath = "/cache/pasen_avatar.jpg",
        )
        val sessionRepo = FakeSessionRepository(
            TestSessions.active(enrichedUser, Provincia.CORDOBA),
        )
        sessionRepo.refreshUserResult = Result.success(testUser.copy(firstname = "Jane"))
        profileRepo.result = { it }

        val vm = createViewModel(sessionRepo)
        advanceUntilIdle()

        vm.refresh()
        advanceUntilIdle()

        assertEquals("/cache/pasen_avatar.jpg", vm.uiState.value.user?.pasenProfileImagePath)
    }

    @Test
    fun `enrichment failure is swallowed and user stays as-is`() = runTest {
        val sessionRepo = FakeSessionRepository(
            TestSessions.active(testUser, Provincia.CORDOBA),
        )
        profileRepo.error = RuntimeException("offline")

        val vm = createViewModel(sessionRepo)
        advanceUntilIdle()

        assertEquals(testUser, vm.uiState.value.user)
    }

    @Test
    fun `identity refresh preserves already enriched profile fields`() = runTest {
        val enrichedUser = testUser.copy(
            centerName = "IES Test",
            birthDate = "01/01/2005",
            age = "21 años",
            gender = "Hombre",
        )
        val sessionRepo = FakeSessionRepository(
            TestSessions.active(enrichedUser, Provincia.CORDOBA),
        )
        sessionRepo.refreshUserResult = Result.success(testUser.copy(firstname = "Jane"))
        profileRepo.result = { it }

        val vm = createViewModel(sessionRepo)
        advanceUntilIdle()

        vm.refresh()
        advanceUntilIdle()

        with(vm.uiState.value.user!!) {
            assertEquals("Jane", firstname)
            assertEquals("IES Test", centerName)
            assertEquals("01/01/2005", birthDate)
            assertEquals("21 años", age)
            assertEquals("Hombre", gender)
        }
    }

    @Test
    fun `refresh failure exposes error and stops loading`() = runTest {
        val sessionRepo = FakeSessionRepository(
            TestSessions.active(testUser, Provincia.CORDOBA),
        )
        sessionRepo.refreshUserResult = Result.failure(RuntimeException("boom"))

        val vm = createViewModel(sessionRepo)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `logout calls repo and emits navigate event`() = runTest {
        val sessionRepo = FakeSessionRepository(
            TestSessions.active(testUser, Provincia.CORDOBA),
        )
        val vm = createViewModel(sessionRepo)
        advanceUntilIdle()

        vm.events.test {
            vm.logout()
            assertEquals(ProfileEvent.NavigateToLogin, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }

        assertEquals(1, sessionRepo.logoutCalls)
    }

    @Test
    fun `logout still navigates to login when a cleanup step fails`() = runTest {
        val sessionRepo = FakeSessionRepository(
            TestSessions.active(testUser, Provincia.CORDOBA),
        )
        sessionRepo.logoutFailure = RuntimeException("fallo al borrar la base de datos")
        val vm = createViewModel(sessionRepo)
        advanceUntilIdle()

        vm.events.test {
            vm.logout()
            assertEquals(ProfileEvent.NavigateToLogin, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }

        assertEquals(1, sessionRepo.logoutCalls)
        assertNull(sessionRepo.session.value)
    }

    @Test
    fun `initial load does not refresh`() = runTest {
        val sessionRepo = FakeSessionRepository(
            TestSessions.active(testUser, Provincia.CORDOBA),
        )

        createViewModel(sessionRepo)
        advanceUntilIdle()

        assertEquals(0, sessionRepo.refreshUserCalls)
    }

    @Test
    fun `refresh forces network`() = runTest {
        val sessionRepo = FakeSessionRepository(
            TestSessions.active(testUser, Provincia.CORDOBA),
        )
        val vm = createViewModel(sessionRepo)
        advanceUntilIdle()

        vm.refresh()
        advanceUntilIdle()

        assertEquals(1, sessionRepo.refreshUserCalls)
    }

    @Test
    fun `initial enrichment does not force a Pasen refresh`() = runTest {
        val sessionRepo = FakeSessionRepository(
            TestSessions.active(testUser, Provincia.CORDOBA),
        )

        createViewModel(sessionRepo)
        advanceUntilIdle()

        assertEquals(false, profileRepo.lastForceRefresh)
    }

    @Test
    fun `pull to refresh forces a new Pasen request and clears isRefreshing`() = runTest {
        val sessionRepo = FakeSessionRepository(
            TestSessions.active(testUser, Provincia.CORDOBA),
        )
        val vm = createViewModel(sessionRepo)
        advanceUntilIdle()
        val callsBeforeRefresh = profileRepo.enrichCalls

        vm.refresh()
        advanceUntilIdle()

        assertEquals(callsBeforeRefresh + 1, profileRepo.enrichCalls)
        assertEquals(true, profileRepo.lastForceRefresh)
        assertFalse(vm.uiState.value.isRefreshing)
    }

    @Test
    fun `isRefreshing is not set by the initial load`() = runTest {
        val sessionRepo = FakeSessionRepository(
            TestSessions.active(testUser, Provincia.CORDOBA),
        )

        val vm = createViewModel(sessionRepo)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isRefreshing)
    }

    @Test
    fun `el doble factor expone el reto y el código correcto repite el enriquecimiento`() = runTest {
        val sessionRepo = FakeSessionRepository(
            TestSessions.active(testUser, Provincia.CORDOBA),
        )
        profileRepo.error = PasenTwoFactorRequiredException(sendTo = "***678")

        val vm = createViewModel(sessionRepo)
        advanceUntilIdle()

        assertEquals("***678", vm.twoFactorChallenge.value?.sendTo)

        profileRepo.error = null
        profileRepo.result = { user -> user.copy(centerName = "IES Test") }
        vm.submitTwoFactor(code = "123456", trustDevice = true)
        advanceUntilIdle()

        assertNull(vm.twoFactorChallenge.value)
        assertEquals("123456", twoFactorRepo.lastCode)
        assertEquals("IES Test", vm.uiState.value.user?.centerName)
        assertFalse(vm.uiState.value.isRefreshing)
    }
}
