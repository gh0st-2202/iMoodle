package onion.gh0st.iMoodle.ui.common

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import onion.gh0st.iMoodle.core.Logging
import onion.gh0st.iMoodle.domain.model.pasen.PasenTwoFactorChallenge
import onion.gh0st.iMoodle.domain.model.pasen.PasenTwoFactorRequiredException
import onion.gh0st.iMoodle.domain.usecase.pasen.CompletePasenTwoFactor
import javax.inject.Inject

/**
 * Estado compartido del diálogo de doble factor de iPasen.
 *
 * ## Qué hace
 *
 * Centraliza la lógica que necesitan todas las pantallas que pueden
 * recibir un `412` de iPasen:
 *
 * 1. Detectar [PasenTwoFactorRequiredException] y publicar el desafío
 *    para que la UI muestre el diálogo.
 * 2. Enviar el código con [CompletePasenTwoFactor] y decidir si la
 *    pantalla debe reintentar la carga.
 * 3. Descartar el desafío si el usuario cancela.
 *
 * ## Por qué no vive en cada ViewModel
 *
 * Porque horario, calificaciones, faltas, actividades evaluables y
 * perfil comparten exactamente el mismo flujo. Sin esta clase, la
 * lógica (y el riesgo de divergencias) se repetiría en cinco sitios.
 *
 * ## Ciclo de vida
 *
 * Es un objeto propio de cada ViewModel (`@Inject` sin `@Singleton`):
 * el estado visible del diálogo pertenece a la pantalla, mientras que
 * el token y el desafío reales viven en la sesión global de iPasen.
 *
 * @param completePasenTwoFactor Caso de uso que envía el código.
 */
class PasenTwoFactorController @Inject constructor(
    private val completePasenTwoFactor: CompletePasenTwoFactor,
) {

    private val _challenge = MutableStateFlow(completePasenTwoFactor.currentChallenge())

    /**
     * Desafío que debe mostrarse en pantalla, o `null` si no hay
     * ninguno pendiente.
     */
    val challenge: StateFlow<PasenTwoFactorChallenge?> = _challenge.asStateFlow()

    private val _isSubmitting = MutableStateFlow(false)

    /** `true` mientras se está enviando el código a iPasen. */
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    /**
     * Comprueba si un error es un reto de doble factor y, en ese caso,
     * lo publica para que la UI muestre el diálogo.
     *
     * Se llama desde el `onFailure` de cada carga. Si devuelve `true`,
     * el ViewModel no debe mostrar el error genérico de la pantalla.
     *
     * @param exception Error capturado al cargar datos.
     * @return `true` si era un reto de doble factor y ya está expuesto.
     */
    fun handleFailure(exception: Throwable): Boolean {
        val required = exception as? PasenTwoFactorRequiredException ?: return false
        _challenge.value = PasenTwoFactorChallenge(sendTo = required.sendTo)
        return true
    }

    /**
     * Envía el código introducido por el usuario.
     *
     * ## Resultado
     *
     * - `true`: iPasen aceptó el código; la pantalla debe recargar.
     * - `false`: el código es inválido, iPasen lo rechazó o hubo un
     *   error de red. El desafío sigue publicado (o se actualiza con el
     *   nuevo `sendTo`) para que el usuario pueda reintentar.
     *
     * @param code Código introducido por el usuario.
     * @param trustDevice `true` si marcó «confiar en este dispositivo».
     * @return `true` si el código se aceptó.
     */
    suspend fun submit(code: String, trustDevice: Boolean): Boolean {
        if (code.isBlank() || _isSubmitting.value) return false

        _isSubmitting.value = true
        return try {
            completePasenTwoFactor(code, trustDevice)
            _challenge.value = null
            true
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: PasenTwoFactorRequiredException) {
            // Código incorrecto: iPasen devuelve un desafío nuevo.
            _challenge.value = PasenTwoFactorChallenge(sendTo = exception.sendTo)
            Logging.logError(TAG, "submitTwoFactor", exception)
            false
        } catch (exception: Exception) {
            Logging.logError(TAG, "submitTwoFactor", exception)
            false
        } finally {
            _isSubmitting.value = false
        }
    }

    /**
     * Descarta el desafío pendiente.
     *
     * Se llama al cancelar el diálogo. El próximo intento de carga
     * pedirá un código nuevo a iPasen.
     */
    fun cancel() {
        completePasenTwoFactor.cancel()
        _challenge.value = null
    }

    private companion object {
        /** Etiqueta de logcat para `Logging.logError`. */
        const val TAG = "PasenTwoFactorController"
    }
}
