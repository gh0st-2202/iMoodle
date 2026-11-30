package onion.gh0st.iMoodle.fakes

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import onion.gh0st.iMoodle.domain.repository.session.BiometricLockRepository

/**
 * Implementación en memoria de [BiometricLockRepository] para tests.
 */
class FakeBiometricLockRepository : BiometricLockRepository {

    private val _isEnabled = MutableStateFlow(false)
    override val isEnabled: StateFlow<Boolean> = _isEnabled.asStateFlow()

    override fun isBiometricLockEnabled(): Boolean = _isEnabled.value

    override fun setBiometricLockEnabled(enabled: Boolean) {
        _isEnabled.value = enabled
    }
}