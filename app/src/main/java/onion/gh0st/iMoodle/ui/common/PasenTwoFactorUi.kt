package onion.gh0st.iMoodle.ui.common

import android.view.LayoutInflater
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.databinding.DialogPasenTwoFactorBinding
import onion.gh0st.iMoodle.domain.model.pasen.PasenTwoFactorChallenge

/**
 * Puente entre [PasenTwoFactorController] y un Fragment.
 *
 * ## Qué hace
 *
 * Observa el desafío y el estado de envío del ViewModel y muestra u
 * oculta el diálogo de verificación. Está pensado para instanciarse una
 * vez por vista:
 *
 * ```
 * private val twoFactorUi by lazy { PasenTwoFactorUi(this) }
 * ```
 *
 * ## Ciclo de vida
 *
 * El diálogo se descarta cuando muere la vista del Fragment (rotación,
 * navegación…), para no filtrar la `Activity`. Al recrearse la vista,
 * [bind] vuelve a leer el `StateFlow` del ViewModel y el diálogo
 * reaparece si el desafío sigue pendiente.
 *
 * @param fragment Fragment que aloja el diálogo.
 */
class PasenTwoFactorUi(private val fragment: Fragment) {

    private var dialog: AlertDialog? = null

    /**
     * Empieza a observar el estado del doble factor.
     *
     * Debe llamarse desde `onViewCreated`.
     *
     * @param challenge Desafío pendiente, o `null`.
     * @param isSubmitting Estado de envío del código.
     * @param onSubmit Acción al pulsar «Continuar».
     * @param onCancel Acción al cerrar el diálogo sin enviar.
     */
    fun bind(
        challenge: StateFlow<PasenTwoFactorChallenge?>,
        isSubmitting: StateFlow<Boolean>,
        onSubmit: (code: String, trustDevice: Boolean) -> Unit,
        onCancel: () -> Unit,
    ) {
        val owner = fragment.viewLifecycleOwner
        owner.lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) {
                    dismissDialog()
                }
            },
        )

        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    challenge.collect { current ->
                        if (current == null) {
                            dismissDialog()
                        } else if (dialog?.isShowing != true) {
                            dialog = createDialog(current, onSubmit, onCancel)
                        }
                    }
                }
                launch {
                    isSubmitting.collect { submitting ->
                        dialog?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = !submitting
                    }
                }
            }
        }
    }

    /**
     * Construye y muestra el diálogo para un desafío.
     *
     * @param challenge Desafío con el destino enmascarado.
     * @param onSubmit Acción al enviar el código.
     * @param onCancel Acción al cancelar.
     * @return El diálogo ya visible.
     */
    private fun createDialog(
        challenge: PasenTwoFactorChallenge,
        onSubmit: (code: String, trustDevice: Boolean) -> Unit,
        onCancel: () -> Unit,
    ): AlertDialog {
        val context = fragment.requireContext()
        val binding = DialogPasenTwoFactorBinding.inflate(LayoutInflater.from(context))
        val destination = challenge.sendTo
            ?: context.getString(R.string.pasen_two_factor_send_to_unknown)

        val alert = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.pasen_two_factor_title)
            .setMessage(context.getString(R.string.pasen_two_factor_message, destination))
            .setView(binding.root)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.pasen_two_factor_submit, null)
            .create()

        alert.setOnShowListener {
            alert.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
                onCancel()
                alert.dismiss()
            }
            alert.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val code = binding.inputPasenTwoFactorCode.text?.toString().orEmpty().trim()
                if (code.isEmpty()) {
                    binding.inputPasenTwoFactorCodeLayout.error =
                        context.getString(R.string.pasen_two_factor_code_required)
                } else {
                    binding.inputPasenTwoFactorCodeLayout.error = null
                    onSubmit(code, binding.checkPasenTwoFactorTrust.isChecked)
                }
            }
        }
        alert.setOnCancelListener { onCancel() }
        alert.show()
        return alert
    }

    /** Cierra el diálogo si estaba abierto. */
    private fun dismissDialog() {
        dialog?.dismiss()
        dialog = null
    }
}
