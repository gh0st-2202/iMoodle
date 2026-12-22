package onion.gh0st.iMoodle.ui.profile

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.PorterDuff
import android.widget.ImageView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.google.android.material.card.MaterialCardView

/**
 * Pinta el círculo y el icono de una vista previa de color.
 *
 * ## Por qué existe
 *
 * El mismo dibujo se usa en dos sitios: las filas de opciones y el
 * diálogo de selección de color. Si cada uno lo pintara a su manera, un
 * cambio de opacidad o de tinte en un sitio dejaría el otro distinto.
 * Centralizarlo garantiza que la vista previa del diálogo sea idéntica a
 * la fila que el usuario verá después de elegir.
 *
 * ## Cómo se pinta
 *
 * - El círculo usa el color elegido con muy poca opacidad en el fondo y
 *   algo más en el borde.
 * - El icono se tiñe con el color pleno, para que se aprecie de verdad
 *   cómo quedará.
 *
 * @param context Contexto para resolver el recurso de color y el tema.
 * @param card Círculo de fondo.
 * @param icon Icono del módulo que se está configurando.
 * @param iconRes Recurso del icono.
 * @param colorRes Recurso de color elegido.
 */
internal object ModuleIconColorPreview {

    /** Fondo del círculo: color del icono al 12 % de opacidad. */
    private const val BACKGROUND_ALPHA = 31

    /** Borde del círculo: color del icono al 30 % de opacidad. */
    private const val STROKE_ALPHA = 77

    /**
     * Aplica el color y el icono a una vista previa.
     *
     * @param context Contexto para resolver el color.
     * @param card Círculo que se pinta.
     * @param icon Icono que se tiñe.
     * @param iconRes Recurso del icono del módulo.
     * @param colorRes Recurso de color.
     */
    fun bind(
        context: Context,
        card: MaterialCardView,
        icon: ImageView,
        iconRes: Int,
        colorRes: Int,
    ) {
        val color = ContextCompat.getColor(context, colorRes)
        card.setCardBackgroundColor(ColorUtils.setAlphaComponent(color, BACKGROUND_ALPHA))
        card.setStrokeColor(ColorUtils.setAlphaComponent(color, STROKE_ALPHA))
        icon.background = null
        icon.setImageResource(iconRes)
        icon.imageTintMode = PorterDuff.Mode.SRC_IN
        icon.imageTintList = ColorStateList.valueOf(color)
    }
}
