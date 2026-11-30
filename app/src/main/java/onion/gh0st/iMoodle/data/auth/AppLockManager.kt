package onion.gh0st.iMoodle.data.auth

import android.os.SystemClock
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import onion.gh0st.iMoodle.domain.repository.session.BiometricLockRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppLockManager @Inject constructor(
    private val biometricLockRepository: BiometricLockRepository,
) : DefaultLifecycleObserver {

    private var backgroundTimestampMs: Long = 0L

    @Volatile
    private var isInternalAuthInProgress: Boolean = false

    @Volatile
    var isLocked: Boolean = biometricLockRepository.isBiometricLockEnabled()
        private set

    override fun onStop(owner: LifecycleOwner) {
        if (!isInternalAuthInProgress && biometricLockRepository.isBiometricLockEnabled()) {
            backgroundTimestampMs = SystemClock.elapsedRealtime()
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        checkBackgroundTimeout()
    }

    fun checkBackgroundTimeout() {
        if (!biometricLockRepository.isBiometricLockEnabled()) {
            isLocked = false
            backgroundTimestampMs = 0L
            return
        }
        if (backgroundTimestampMs > 0L) {
            val elapsed = SystemClock.elapsedRealtime() - backgroundTimestampMs
            if (elapsed >= LOCK_TIMEOUT_MS) {
                isLocked = true
            }
            backgroundTimestampMs = 0L
        }
    }

    fun markUnlocked() {
        isLocked = false
        backgroundTimestampMs = 0L
    }

    /** Evita que el diálogo biométrico del perfil dispare un bloqueo en segundo plano. */
    fun onInternalAuthStarted() {
        isInternalAuthInProgress = true
    }

    fun onInternalAuthFinished() {
        isInternalAuthInProgress = false
        backgroundTimestampMs = 0L
    }

    private companion object {
        const val LOCK_TIMEOUT_MS = 5_000L
    }
}