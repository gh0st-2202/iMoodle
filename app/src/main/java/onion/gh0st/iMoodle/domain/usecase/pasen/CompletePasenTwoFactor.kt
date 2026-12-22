package onion.gh0st.iMoodle.domain.usecase.pasen

import onion.gh0st.iMoodle.domain.repository.pasen.PasenTwoFactorRepository
import javax.inject.Inject

/**
 * Caso de uso: completar el doble factor de iPasen.
 *
 * ## Qué hace
 *
 * Valida que el código no esté vacío y delega en
 * [PasenTwoFactorRepository]. El token temporal y las credenciales de
 * la Junta ya están guardados en la sesión de iPasen, así que la UI solo
 * tiene que aportar el código y la decisión de confiar en el
 * dispositivo.
 *
 * ## Uso desde la UI
 *
 * ```
 * completePasenTwoFactor(code, trustDevice)
 * ```
 *
 * Si el código es incorrecto, iPasen vuelve a responder `412` y la
 * pantalla recibe otra vez `PasenTwoFactorRequiredException`, por lo que
 * puede mostrar el diálogo de nuevo.
 *
 * @param repository Contrato de doble factor de iPasen.
 */
class CompletePasenTwoFactor @Inject constructor(
    private val repository: PasenTwoFactorRepository,
) {

    /**
     * Envía el código de verificación a iPasen.
     *
     * @param code Código introducido por el usuario.
     * @param trustDevice `true` para confiar en este dispositivo.
     * @throws IllegalArgumentException si el código está vacío.
     */
    suspend operator fun invoke(code: String, trustDevice: Boolean) {
        require(code.isNotBlank()) { "El código de doble factor no puede estar vacío" }
        repository.completeTwoFactor(code.trim(), trustDevice)
    }

    /**
     * Devuelve el desafío pendiente, si lo hay.
     *
     * @return El desafío pendiente, o `null`.
     */
    fun currentChallenge() = repository.currentChallenge()

    /**
     * Descarta el desafío pendiente.
     *
     * Se llama cuando el usuario cancela el diálogo.
     */
    fun cancel() = repository.cancelTwoFactor()
}
