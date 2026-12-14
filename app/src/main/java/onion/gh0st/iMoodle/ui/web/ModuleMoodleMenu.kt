package onion.gh0st.iMoodle.ui.web

import android.view.MenuItem
import androidx.annotation.MenuRes
import com.google.android.material.appbar.MaterialToolbar
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.ui.common.tintOverflowIcon

/**
 * Añade a la toolbar de una pantalla de módulo el menú ⋮ con
 * «Abrir en Moodle».
 *
 * ## Qué problema resuelve
 *
 * Cada pantalla de módulo (wiki, foro, glosario, página, libro,
 * cuestionario, archivos y el fallback genérico) tiene su propia UI,
 * pero a veces hace falta ver la versión completa de Moodle. Sin este
 * helper cada fragmento repetiría el mismo `inflateMenu`, la misma
 * búsqueda del elemento y la misma llamada a [WebLinks.open].
 *
 * ## Cómo se usa
 *
 * - En pantallas sin más acciones:
 *   `toolbar.setupModuleMoodleMenu(moduleUrl, moduleName)`.
 * - En pantallas que ya tienen menú (wiki, discusión), se pasa su
 *   recurso y un callback para el resto de acciones. El menú debe
 *   incluir `R.id.action_module_moodle`.
 *
 * Si la URL es nula o está en blanco, el elemento se oculta: el módulo
 * no se puede abrir en Moodle.
 *
 * @receiver Toolbar de la pantalla.
 * @param moduleUrl URL canónica del módulo en Moodle.
 * @param moduleName Nombre del módulo, usado como título del WebView.
 * @param menuRes Menú que se infla. Debe contener el elemento
 *   `R.id.action_module_moodle`.
 * @param onMenuItemClick Gestiona los elementos distintos de
 *   «Abrir en Moodle». Devuelve `true` si consume el elemento.
 */
fun MaterialToolbar.setupModuleMoodleMenu(
    moduleUrl: String?,
    moduleName: String?,
    @MenuRes menuRes: Int = R.menu.menu_module_moodle,
    onMenuItemClick: (MenuItem) -> Boolean = { false },
) {
    inflateMenu(menuRes)
    tintOverflowIcon()
    menu.findItem(R.id.action_module_moodle)?.isVisible = !moduleUrl.isNullOrBlank()
    setOnMenuItemClickListener { item ->
        if (item.itemId == R.id.action_module_moodle) {
            WebLinks.open(context, moduleUrl, moduleName)
            true
        } else {
            onMenuItemClick(item)
        }
    }
}
