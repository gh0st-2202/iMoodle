package onion.gh0st.iMoodle.domain.usecase.session

import onion.gh0st.iMoodle.domain.repository.session.BiometricLockRepository
import onion.gh0st.iMoodle.domain.repository.session.SessionRepository
import javax.inject.Inject

class Logout @Inject constructor(
    private val sessionRepo: SessionRepository,
    private val biometricLockRepository: BiometricLockRepository,
) {
    suspend operator fun invoke() {
        biometricLockRepository.setBiometricLockEnabled(false)
        sessionRepo.logout()
    }
}