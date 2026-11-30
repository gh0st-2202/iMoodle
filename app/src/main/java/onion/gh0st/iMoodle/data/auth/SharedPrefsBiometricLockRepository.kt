package onion.gh0st.iMoodle.data.auth

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import onion.gh0st.iMoodle.domain.repository.session.BiometricLockRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SharedPrefsBiometricLockRepository @Inject constructor(
    @ApplicationContext context: Context,
) : BiometricLockRepository {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _isEnabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, false))
    override val isEnabled: StateFlow<Boolean> = _isEnabled.asStateFlow()

    override fun isBiometricLockEnabled(): Boolean = _isEnabled.value

    override fun setBiometricLockEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_ENABLED, enabled) }
        _isEnabled.value = enabled
    }

    private companion object {
        const val PREFS_NAME = "imoodle_biometric_prefs"
        const val KEY_ENABLED = "biometric_lock_enabled"
    }
}