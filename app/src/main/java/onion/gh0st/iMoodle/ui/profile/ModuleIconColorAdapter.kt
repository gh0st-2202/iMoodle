package onion.gh0st.iMoodle.ui.profile

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isInvisible
import com.google.android.material.card.MaterialCardView
import onion.gh0st.iMoodle.R

/**
 * Opción del diálogo de selección de color de un icono.
 *
 * @property colorRes Recurso de color que se puede elegir.
 * @property name Nombre visible del color (`Morado`, `Coral`…).
 */
internal data class ModuleIconColorOption(
    val colorRes: Int,
    val name: String,
)

/**
 * Adaptador del diálogo que elige el color de un icono de curso.
 *
 * ## Qué muestra
 *
 * Cada fila enseña **el icono que se está configurando** pintado con el
 * color de esa opción, además de su nombre. Así el usuario compara los
 * colores con el icono real antes de elegir, sin tener que aplicar cada
 * color y volver a abrir el diálogo.
 *
 * La opción activa lleva un check a la derecha para que se siga viendo
 * cuál está seleccionada.
 *
 * @param context Contexto para inflar las filas y resolver colores.
 * @param iconRes Icono del módulo que se está configurando.
 * @param options Colores disponibles, en el orden en que se muestran.
 * @param selectedColorRes Color elegido actualmente.
 */
internal class ModuleIconColorAdapter(
    private val context: Context,
    private val iconRes: Int,
    private val options: List<ModuleIconColorOption>,
    private val selectedColorRes: Int,
) : BaseAdapter() {

    override fun getCount(): Int = options.size

    override fun getItem(position: Int): ModuleIconColorOption = options[position]

    override fun getItemId(position: Int): Long = options[position].colorRes.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = convertView ?: LayoutInflater.from(context)
            .inflate(R.layout.item_module_icon_color_option, parent, false)
        val option = options[position]

        ModuleIconColorPreview.bind(
            context = context,
            card = view.findViewById<MaterialCardView>(R.id.card_option_preview),
            icon = view.findViewById<ImageView>(R.id.img_option_icon),
            iconRes = iconRes,
            colorRes = option.colorRes,
        )
        view.findViewById<TextView>(R.id.txt_option_color_name).text = option.name
        view.findViewById<View>(R.id.img_option_check).isInvisible =
            option.colorRes != selectedColorRes

        return view
    }
}
