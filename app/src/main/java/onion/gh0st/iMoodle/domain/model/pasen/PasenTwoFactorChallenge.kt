package onion.gh0st.iMoodle.domain.model.pasen

/**
 * Datos que iPasen devuelve cuando exige completar el segundo factor.
 *
 * ## Qué contiene
 *
 * Solo lo que la interfaz necesita para pedir el código al usuario: el
 * destino enmascarado al que se ha enviado (por ejemplo, `***678`).
 *
 * ## Qué no contiene
 *
 * El token temporal del doble factor y las credenciales de la Junta se
 * quedan en la sesión interna de iPasen
 * (`PasenAuthSession`). No deben pasar a la UI ni a los ViewModels: la
 * pantalla solo necesita mostrar el destino y devolver el código.
 *
 * @property sendTo Destino enmascarado del código (SMS o correo), o
 *   `null` si iPasen no lo indicó.
 */
data class PasenTwoFactorChallenge(
    val sendTo: String?,
)

/**
 * iPasen ha pedido el código de doble factor para completar la sesión.
 *
 * ## Cuándo se lanza
 *
 * Cuando el login de iPasen responde `412` con un
 * `data.twoFactorAuthToken`, o cuando una petición de datos devuelve ese
 * mismo estado porque la sesión necesita reautenticarse.
 *
 * ## Qué debe hacer la UI
 *
 * Mostrar el diálogo de verificación con [sendTo], pedir el código y
 * llamar a `CompletePasenTwoFactor`. El token temporal y las
 * credenciales ya están guardados en la sesión de iPasen, así que la UI
 * no tiene que transportarlos.
 *
 * @property sendTo Destino enmascarado del código, si iPasen lo envía.
 */
class PasenTwoFactorRequiredException(
    val sendTo: String? = null,
) : Exception("iPasen requiere el código de doble factor")
