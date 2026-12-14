package onion.gh0st.iMoodle.ui.profile

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import onion.gh0st.iMoodle.domain.repository.session.BiometricLockRepository
import javax.inject.Inject

/**
 * ViewModel de la pantalla «Opciones de la aplicación».
 *
 * ## Qué gestiona
 *
 * El estado del bloqueo biométrico, que antes vivía en `ProfileViewModel`.
 * Se separó para que la pantalla de perfil solo se ocupe de la identidad
 * y de los accesos académicos, mientras las preferencias de la app viven
 * en su propia pantalla.
 *
 * ## Qué NO hace
 *
 * No gestiona el tema: la paleta se lee y se guarda directamente con
 * `ThemePreferences`, igual que antes, porque el cambio de tema necesita
 * recrear la Activity y no depende de datos observables.
 *
 * @param biometricLockRepository Almacén del bloqueo biométrico.
 */
@HiltViewModel
class AppOptionsViewModel @Inject constructor(
    private val biometricLockRepository: BiometricLockRepository,
) : ViewModel() {

    /** Estado observable del bloqueo biométrico. */
    val isBiometricLockEnabled: StateFlow<Boolean> = biometricLockRepository.isEnabled

    /**
     * Activa o desactiva el bloqueo biométrico.
     *
     * @param enabled Nuevo estado.
     */
    fun setBiometricLockEnabled(enabled: Boolean) {
        biometricLockRepository.setBiometricLockEnabled(enabled)
    }
}
