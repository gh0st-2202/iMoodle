package onion.gh0st.iMoodle.api.pasen.network

/**
 * Error producido al hablar con la API de iPasen.
 *
 * ## Por qué existe
 *
 * Antes todos los fallos se lanzaban como `IllegalStateException`, un
 * tipo demasiado genérico: no permitía distinguir un fallo de iPasen
 * de cualquier otro error de programación. Con un tipo propio, quien
 * llama puede capturar exactamente este caso y el resto de excepciones
 * siguen indicando fallos inesperados.
 *
 * ## Cómo interpreta los errores iPasen
 *
 * El APK oficial clasifica los errores por el campo
 * `errors[0].status` del envelope de error, no por el código HTTP.
 * Por eso esta excepción conserva el `status`, el `detail` y, en los
 * errores de doble factor, el token temporal y el destino enmascarado.
 * Así quien llama puede reaccionar igual que la app oficial (por
 * ejemplo, pidiendo el código de verificación cuando `status` es
 * `412`).
 *
 * @param message Descripción del fallo, con la operación afectada.
 * @param cause Excepción original (red, JSON mal formado…), si la hay.
 * @param kind Clasificación equivalente a la del APK.
 * @param status Valor literal de `errors[0].status`, si existe.
 * @param detail Mensaje legible de `errors[0].detail`, si existe.
 * @param httpCode Código HTTP real de la respuesta, si lo hay.
 * @param twoFactorAuthToken Token temporal de doble factor (`data.twoFactorAuthToken`).
 * @param sendTo Destino enmascarado del código de doble factor (`data.sendTo`).
 */
class PasenApiException(
    message: String,
    cause: Throwable? = null,
    val kind: Kind = Kind.UNKNOWN,
    val status: String? = null,
    val detail: String? = null,
    val httpCode: Int? = null,
    val twoFactorAuthToken: String? = null,
    val sendTo: String? = null,
) : Exception(message, cause) {

    /** Clasificación del error, alineada con `RepositoryFailure` del APK. */
    enum class Kind {
        /** Error no clasificado (respuesta sin envelope o fallo local). */
        UNKNOWN,

        /** `404`, `401` o `412`: sesión no autorizada o doble factor. */
        UNAUTHORIZED,

        /** `500`, `502`, `503` o error de repositorio con detalle. */
        SERVER,

        /** `90` en login: usuario o credenciales incorrectos. */
        USER_INCORRECT,

        /** `92` en login: usuario bloqueado. */
        USER_BLOCKED,

        /** `90` en actividades evaluables: la matrícula no es válida. */
        ENROLLMENT_WRONG,

        /** Fallo de red o de parseo antes de obtener respuesta. */
        NETWORK,
    }

    /** `true` si el servidor pidió autenticación o completar el doble factor. */
    val isUnauthorized: Boolean
        get() = kind == Kind.UNAUTHORIZED

    /** `true` si el servidor está esperando el código de doble factor. */
    val isTwoFactorRequired: Boolean
        get() = status == STATUS_DOUBLE_AUTHENTICATION ||
            !twoFactorAuthToken.isNullOrBlank()

    private companion object {
        const val STATUS_DOUBLE_AUTHENTICATION = "412"
    }
}
