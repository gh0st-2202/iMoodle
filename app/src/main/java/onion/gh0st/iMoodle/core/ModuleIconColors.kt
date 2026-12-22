package onion.gh0st.iMoodle.core

import android.content.Context
import androidx.core.content.ContextCompat
import onion.gh0st.iMoodle.R

/**
 * Colores configurables de los iconos de módulo del curso.
 *
 * ## Por qué se guarda el recurso y no el color
 *
 * En las preferencias se guarda el **nombre del recurso** de color
 * (`modulo_icon_courses`, `modulo_icon_messages`…), no el valor ARGB.
 * Hay 16 opciones: los 9 colores propios de las familias y 7 tonos
 * adicionales para cubrir los huecos del círculo cromático.
 * Cada uno de esos recursos tiene una variante en `values/` y otra en
 * `values-night/`, así que al cambiar entre modo claro y oscuro el
 * icono usa automáticamente el tono que corresponde sin volver a
 * elegirlo.
 *
 * Si el valor guardado no apunta a ninguna opción (por ejemplo, un
 * ARGB de una versión anterior), se usa el color por defecto de la
 * familia. Los ARGB antiguos que coincidan con una opción actual se
 * migran solos la primera vez que se leen.
 */
object ModuleIconColors {

    /**
     * Opciones del selector: nombre persistido y recurso de color.
     *
     * El orden es el que se muestra en el diálogo.
     */
    private val OPTIONS: List<Pair<String, Int>> = listOf(
        "modulo_icon_web" to R.color.modulo_icon_web,             // #E7A3BD (Rosa)
        "modulo_icon_coral" to R.color.modulo_icon_coral,         // #EF9A9A (Rojo coral)
        "modulo_icon_messages" to R.color.modulo_icon_messages,   // #FBB9A5 (Naranja melocotón)
        "modulo_icon_gold" to R.color.modulo_icon_gold,           // #FFE082 (Amarillo dorado)
        "modulo_icon_file" to R.color.modulo_icon_file,           // #DFE1AA (Amarillo oliva suave)
        "modulo_icon_scrom" to R.color.modulo_icon_scrom,         // #EBF1B0 (Lima claro)
        "modulo_icon_glossary" to R.color.modulo_icon_glossary,   // #BBD1AC (Verde salvia)
        "modulo_icon_emerald" to R.color.modulo_icon_emerald,     // #A5D6A7 (Verde esmeralda)
        "modulo_icon_cerceta" to R.color.modulo_icon_cerceta,     // #80CBC4 (Verde azulado / Teal)
        "modulo_icon_cyan" to R.color.modulo_icon_cyan,           // #80DEEA (Cian)
        "modulo_icon_folder" to R.color.modulo_icon_folder,       // #9AC9E5 (Azul cielo)
        "modulo_icon_indigo" to R.color.modulo_icon_indigo,       // #9FA8DA (Azul índigo)
        "modulo_icon_lavender" to R.color.modulo_icon_lavender,   // #B39DDB (Lavanda / Violeta)
        "modulo_icon_courses" to R.color.modulo_icon_courses,     // #CAA5DA (Lila / Morado)
        "modulo_icon_wiki" to R.color.modulo_icon_wiki,           // #C5B7B3 (Topo / Gris cálido)
        "modulo_icon_quiz" to R.color.modulo_icon_quiz            // #B5BDC1 (Gris frío)
    )

    /**
     * Recursos de color disponibles en el selector.
     *
     * @return Lista de IDs de `R.color` en el orden de presentación.
     */
    fun optionResIds(): List<Int> = OPTIONS.map { it.second }

    /**
     * Resuelve el recurso guardado para una familia de icono.
     *
     * Admite el formato nuevo (nombre del recurso) y el antiguo (ARGB)
     * para no perder la elección al actualizar la app.
     *
     * @param context Contexto para leer las preferencias.
     * @param key Clave de preferencia de la familia.
     * @param defaultRes Recurso por defecto si no hay elección válida.
     * @return El recurso de color que debe usarse.
     */
    fun resolveRes(context: Context, key: String, defaultRes: Int): Int =
        when (val stored = ThemePreferences.getRaw(context, key)) {
            is String -> OPTIONS.firstOrNull { it.first == stored }?.second ?: defaultRes
            is Int -> OPTIONS.firstOrNull {
                ContextCompat.getColor(context, it.second) == stored
            }?.second ?: defaultRes
            else -> defaultRes
        }

    /**
     * Resuelve el color de la familia según el modo claro u oscuro.
     *
     * @param context Contexto para leer las preferencias y el tema.
     * @param key Clave de preferencia de la familia.
     * @param defaultRes Recurso por defecto si no hay elección válida.
     * @return El color (ARGB) resuelto para el modo actual.
     */
    fun resolveColor(context: Context, key: String, defaultRes: Int): Int =
        ContextCompat.getColor(context, resolveRes(context, key, defaultRes))

    /**
     * Guarda la opción elegida para una familia.
     *
     * Solo se guardan los recursos de [OPTIONS]; cualquier otro valor
     * se ignora para no dejar preferencias incoherentes.
     *
     * @param context Contexto para escribir las preferencias.
     * @param key Clave de preferencia de la familia.
     * @param colorRes Recurso de color elegido.
     */
    fun save(context: Context, key: String, colorRes: Int) {
        OPTIONS.firstOrNull { it.second == colorRes }?.let { option ->
            ThemePreferences.setString(context, key, option.first)
        }
    }
}
