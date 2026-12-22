package onion.gh0st.iMoodle.api.pasen.repository

import onion.gh0st.iMoodle.api.pasen.network.PasenApiClient
import onion.gh0st.iMoodle.api.pasen.network.PasenAuthSession
import onion.gh0st.iMoodle.domain.model.pasen.PasenTwoFactorChallenge
import onion.gh0st.iMoodle.domain.repository.pasen.PasenTwoFactorRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementación de [PasenTwoFactorRepository] sobre el cliente de
 * iPasen.
 *
 * ## Qué hace
 *
 * Traduce el contrato de dominio a las operaciones del cliente HTTP:
 * lee el desafío pendiente de [PasenAuthSession] y, al completarlo,
 * delega en [PasenApiClient] para que envíe el código junto al token
 * temporal y las credenciales.
 *
 * ## Por qué no guarda estado propio
 *
 * El desafío y el token viven en [PasenAuthSession], compartida con el
 * cliente. Así cualquier pantalla que complete el doble factor deja la
 * sesión lista para el resto de repositorios.
 *
 * @param apiClient Cliente HTTP de iPasen.
 * @param authSession Estado de autenticación compartido.
 */
@Singleton
class PasenTwoFactorManager @Inject constructor(
    private val apiClient: PasenApiClient,
    private val authSession: PasenAuthSession,
) : PasenTwoFactorRepository {

    override fun currentChallenge(): PasenTwoFactorChallenge? = authSession.challenge()

    override suspend fun completeTwoFactor(code: String, trustDevice: Boolean) {
        apiClient.completeTwoFactor(code = code, trustDevice = trustDevice)
    }

    override fun cancelTwoFactor() {
        authSession.clearChallenge()
    }
}
