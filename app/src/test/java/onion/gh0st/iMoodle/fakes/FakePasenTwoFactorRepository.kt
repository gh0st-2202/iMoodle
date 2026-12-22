package onion.gh0st.iMoodle.fakes

import onion.gh0st.iMoodle.domain.model.pasen.PasenTwoFactorChallenge
import onion.gh0st.iMoodle.domain.repository.pasen.PasenTwoFactorRepository

/**
 * Implementación en memoria de [PasenTwoFactorRepository] para tests.
 *
 * Permite simular un desafío pendiente, un código aceptado y un código
 * rechazado sin tocar la red ni la sesión real de iPasen.
 */
class FakePasenTwoFactorRepository : PasenTwoFactorRepository {

    /** Desafío que devuelve [currentChallenge]. */
    var challenge: PasenTwoFactorChallenge? = null

    /** Si es no-null, se lanza al completar el doble factor. */
    var completionError: Throwable? = null

    /** Último código recibido en [completeTwoFactor]. */
    var lastCode: String? = null
        private set

    /** Última decisión de confiar en el dispositivo. */
    var lastTrustDevice: Boolean? = null
        private set

    /** Número de veces que se ha cancelado el desafío. */
    var cancelCount: Int = 0
        private set

    override fun currentChallenge(): PasenTwoFactorChallenge? = challenge

    override suspend fun completeTwoFactor(code: String, trustDevice: Boolean) {
        completionError?.let { error -> throw error }
        lastCode = code
        lastTrustDevice = trustDevice
        challenge = null
    }

    override fun cancelTwoFactor() {
        cancelCount++
        challenge = null
    }
}
