package onion.gh0st.iMoodle.ui.pasengrades

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.View
import androidx.annotation.ColorInt
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.domain.model.pasen.PasenConvocatoria
import onion.gh0st.iMoodle.ui.common.resolveColorAttr
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Tono semántico de una nota, igual que en la app oficial de iPasen.
 */
enum class PasenGradeTone {
    /** Aprobado: nota numérica >= 5 o texto aprobado. */
    APPROVED,

    /** Suspenso: nota numérica < 5 o texto suspenso. */
    FAILED,

    /** Sin nota o con un valor que no permite decidir. */
    NEUTRAL,
}

/**
 * Reglas visuales de las calificaciones de iPasen.
 *
 * Mantiene la semántica de `FunctionUtils.getMarkColor` y la paleta de
 * asignaturas de la app oficial (`ColorsEnum.SUBJECTS`), pero el color
 * de las notas aprobadas usa el acento activo de iMoodle para que la
 * pantalla encaje con el resto de la aplicación y sus paletas.
 */
object PasenGradeColors {

    /** Textos que iPasen considera aprobados. */
    private val PASSED_SCORES = setOf(
        "sobresaliente", "notable", "bien", "suficiente", "aprobado",
    )

    /** Textos que iPasen considera suspensos. */
    private val FAILED_SCORES = setOf("suspenso", "insuficiente")

    /** Paleta de colores de asignatura, en el orden de iPasen. */
    private val SUBJECT_COLOR_RES = intArrayOf(
        R.color.pasen_asignatura_1,
        R.color.pasen_asignatura_2,
        R.color.pasen_asignatura_3,
        R.color.pasen_asignatura_4,
        R.color.pasen_asignatura_5,
        R.color.pasen_asignatura_6,
        R.color.pasen_asignatura_7,
        R.color.pasen_asignatura_8,
        R.color.pasen_asignatura_9,
    )

    /** Nota mínima para aprobar. */
    private const val PASSED_GRADE = 5f

    /**
     * Calcula el tono de una nota con la regla de iPasen.
     *
     * @param grade Nota tal cual la envía iPasen.
     * @return El tono semántico correspondiente.
     */
    fun toneFor(grade: String?): PasenGradeTone {
        val text = grade?.trim().orEmpty()
        if (text.isEmpty()) return PasenGradeTone.NEUTRAL

        val numeric = text.replace(',', '.').toFloatOrNull()
        if (numeric != null) {
            return if (numeric >= PASSED_GRADE) PasenGradeTone.APPROVED else PasenGradeTone.FAILED
        }

        val normalized = text.lowercase(Locale.ROOT)
        return when {
            normalized in PASSED_SCORES -> PasenGradeTone.APPROVED
            normalized in FAILED_SCORES -> PasenGradeTone.FAILED
            else -> PasenGradeTone.NEUTRAL
        }
    }

    /**
     * Color del texto de la insignia de la nota.
     *
     * Sigue el mismo criterio que las notas de actividades evaluables:
     * acento de la paleta activa para aprobado, rojo para suspenso y
     * gris neutro para el resto.
     *
     * @param context Contexto con el tema activo.
     * @param tone Tono semántico de la nota.
     * @return Color resuelto para el texto de la insignia.
     */
    @ColorInt
    fun markTextColor(context: Context, tone: PasenGradeTone): Int = when (tone) {
        PasenGradeTone.APPROVED -> context.resolveColorAttr(R.attr.appAccent)
        PasenGradeTone.FAILED -> ContextCompat.getColor(context, R.color.palette_rojo)
        PasenGradeTone.NEUTRAL -> ContextCompat.getColor(context, R.color.texto_hint)
    }

    /**
     * Recurso de color de una asignatura según su posición.
     *
     * @param index Índice estable de la asignatura.
     * @return Color de la asignatura (cíclico si hay más de 9).
     */
    @ColorRes
    fun subjectColorRes(index: Int): Int =
        SUBJECT_COLOR_RES[Math.floorMod(index, SUBJECT_COLOR_RES.size)]

    /**
     * Asigna un índice estable a cada asignatura, en orden de primera
     * aparición a lo largo de todas las convocatorias.
     *
     * @param convocatorias Convocatorias cargadas.
     * @return Mapa nombre de asignatura → índice de color.
     */
    fun subjectColorIndices(convocatorias: List<PasenConvocatoria>): Map<String, Int> {
        val indices = LinkedHashMap<String, Int>()
        convocatorias.forEach { convocatoria ->
            convocatoria.subjects.forEach { subject ->
                if (subject.name !in indices) {
                    indices[subject.name] = indices.size
                }
            }
        }
        return indices
    }
}

/**
 * Pinta un fondo redondeado del color indicado.
 *
 * @param colorRes Color de fondo.
 * @param radiusDp Radio de las cuatro esquinas en dp.
 */
fun View.setRoundedBackground(@ColorRes colorRes: Int, radiusDp: Float) {
    val radius = radiusDp * resources.displayMetrics.density
    background = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radius
        setColor(ContextCompat.getColor(context, colorRes))
    }
}

/**
 * Pinta un fondo redondeado solo por las esquinas izquierdas, para que
 * el indicador lateral encaje con la tarjeta.
 *
 * @param colorRes Color de fondo.
 * @param radiusDp Radio de las esquinas izquierdas en dp.
 */
fun View.setLeftRoundedBackground(@ColorRes colorRes: Int, radiusDp: Float) {
    val radius = radiusDp * resources.displayMetrics.density
    background = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadii = floatArrayOf(radius, radius, 0f, 0f, 0f, 0f, radius, radius)
        setColor(ContextCompat.getColor(context, colorRes))
    }
}

/**
 * Formatea la fecha de una observación como en iPasen
 * («1 de Diciembre»).
 *
 * @param raw Fecha recibida de iPasen, normalmente `dd/MM/yyyy`.
 * @return Fecha legible, o `null` si no había fecha.
 */
fun formatPasenObservationDate(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return null

    val localeEs = Locale("es", "ES")
    val patterns = listOf("dd/MM/yyyy", "yyyy-MM-dd", "dd-MM-yyyy")
    patterns.forEach { pattern ->
        val parsed = runCatching { SimpleDateFormat(pattern, Locale.ROOT).parse(value) }.getOrNull()
        if (parsed != null) {
            val day = SimpleDateFormat("d", Locale.ROOT).format(parsed)
            val month = SimpleDateFormat("MMMM", localeEs).format(parsed)
                .replaceFirstChar { character -> character.uppercase(localeEs) }
            return "$day de $month"
        }
    }
    return value
}
