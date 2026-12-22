package onion.gh0st.iMoodle.domain.repository.pasen

import onion.gh0st.iMoodle.domain.model.pasen.PasenTwoFactorChallenge

/**
 * Contrato para completar el segundo factor de iPasen.
 *
 * ## Por qué existe
 *
 * El login de iPasen puede responder `412` pidiendo un código que el
 * usuario recibe por SMS o correo. Ese código hay que enviarlo junto al
 * token temporal que devolvió iPasen y las credenciales guardadas de la
 * Junta. La UI no debe conocer ninguno de esos datos internos: solo
 * pide el código y llama a este contrato.
 *
 * ## Flujo típico
 *
 * 1. Una pantalla de datos (horario, notas, faltas…) falla con
 *    `PasenTwoFactorRequiredException`.
 * 2. La UI muestra el diálogo y el usuario escribe el código.
 * 3. La UI llama a `CompletePasenTwoFactor`, que usa este contrato.
 * 4. La pantalla vuelve a cargar sus datos con la sesión ya completa.
 */
interface PasenTwoFactorRepository {

    /**
     * Devuelve el desafío pendiente, si lo hay.
     *
     * Se usa para restaurar el diálogo tras una rotación o para saber si
     * la sesión está esperando un código.
     *
     * @return El desafío pendiente, o `null` si no hay ninguno.
     */
    fun currentChallenge(): PasenTwoFactorChallenge?

    /**
     * Envía el código de verificación a iPasen.
     *
     * @param code Código introducido por el usuario.
     * @param trustDevice `true` si el usuario quiere confiar en este
     *   dispositivo para no volver a pedir el código.
     * @throws IllegalStateException si no hay un desafío pendiente.
     * @throws Exception si iPasen rechaza el código o falla la red.
     */
    suspend fun completeTwoFactor(code: String, trustDevice: Boolean)

    /**
     * Descarta el desafío pendiente sin completarlo.
     *
     * Se llama cuando el usuario cancela el diálogo. El siguiente intento
     * de login volverá a pedir un código nuevo.
     */
    fun cancelTwoFactor()
}
