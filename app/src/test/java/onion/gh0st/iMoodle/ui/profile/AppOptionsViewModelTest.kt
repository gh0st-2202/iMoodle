package onion.gh0st.iMoodle.ui.profile

import onion.gh0st.iMoodle.fakes.FakeBiometricLockRepository
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests de [AppOptionsViewModel].
 *
 * Comprueban que el ViewModel refleja y actualiza el estado del bloqueo
 * biométrico, que es la única preferencia que gestiona.
 */
class AppOptionsViewModelTest {

    private val repository = FakeBiometricLockRepository()

    @Test
    fun `starts with the repository state`() {
        val vm = AppOptionsViewModel(repository)

        assertFalse(vm.isBiometricLockEnabled.value)
    }

    @Test
    fun `enabling the lock updates the repository and the state`() {
        val vm = AppOptionsViewModel(repository)

        vm.setBiometricLockEnabled(true)

        assertTrue(repository.isBiometricLockEnabled())
        assertTrue(vm.isBiometricLockEnabled.value)
    }

    @Test
    fun `disabling the lock updates the repository and the state`() {
        repository.setBiometricLockEnabled(true)
        val vm = AppOptionsViewModel(repository)

        vm.setBiometricLockEnabled(false)

        assertFalse(repository.isBiometricLockEnabled())
        assertFalse(vm.isBiometricLockEnabled.value)
    }
}
