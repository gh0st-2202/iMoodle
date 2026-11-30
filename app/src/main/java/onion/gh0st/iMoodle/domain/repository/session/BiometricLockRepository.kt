package onion.gh0st.iMoodle.domain.repository.session

import kotlinx.coroutines.flow.StateFlow

interface BiometricLockRepository {
    val isEnabled: StateFlow<Boolean>
    fun isBiometricLockEnabled(): Boolean
    fun setBiometricLockEnabled(enabled: Boolean)
}