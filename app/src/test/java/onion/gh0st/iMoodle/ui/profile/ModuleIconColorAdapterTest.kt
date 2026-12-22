package onion.gh0st.iMoodle.ui.profile

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import onion.gh0st.iMoodle.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests de [ModuleIconColorAdapter].
 *
 * Comprueban que cada fila del diálogo enseña el icono con el color de
 * esa opción y que solo la opción activa lleva el check.
 */
@RunWith(RobolectricTestRunner::class)
class ModuleIconColorAdapterTest {

    private val context = ContextThemeWrapper(
        ApplicationProvider.getApplicationContext<Context>(),
        R.style.Theme_MiMoodleAndalucia,
    )
    private val parent = FrameLayout(context)
    private val options = listOf(
        ModuleIconColorOption(R.color.modulo_icon_courses, "Morado"),
        ModuleIconColorOption(R.color.modulo_icon_messages, "Naranja"),
    )

    @Test
    fun `each row previews the icon in its own color`() {
        val adapter = adapter(selectedColorRes = R.color.modulo_icon_courses)

        val orangeRow = adapter.getView(1, null, parent)
        val icon = orangeRow.findViewById<ImageView>(R.id.img_option_icon)

        assertEquals("Naranja", orangeRow.findViewById<TextView>(R.id.txt_option_color_name).text)
        assertEquals(
            ContextCompat.getColor(context, R.color.modulo_icon_messages),
            icon.imageTintList?.defaultColor,
        )
    }

    @Test
    fun `only the selected color shows the check`() {
        val adapter = adapter(selectedColorRes = R.color.modulo_icon_messages)

        assertEquals(
            View.INVISIBLE,
            adapter.getView(0, null, parent).findViewById<View>(R.id.img_option_check).visibility,
        )
        assertEquals(
            View.VISIBLE,
            adapter.getView(1, null, parent).findViewById<View>(R.id.img_option_check).visibility,
        )
    }

    /**
     * Construye el adaptador con el icono de cursos y las opciones del
     * test.
     *
     * @param selectedColorRes Color marcado como activo.
     * @return El adaptador listo.
     */
    private fun adapter(selectedColorRes: Int) = ModuleIconColorAdapter(
        context = context,
        iconRes = R.drawable.ic_courses,
        options = options,
        selectedColorRes = selectedColorRes,
    )
}
