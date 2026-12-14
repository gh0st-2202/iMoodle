package onion.gh0st.iMoodle.domain.model.pasen

import java.util.Locale

/**
 * Cálculo de la nota visible de una actividad evaluable de iPasen.
 *
 * ## Por qué existe
 *
 * iPasen no envía siempre la nota en `note`: según el tipo de
 * actividad puede traerla como número, como texto cualitativo, en
 * `note_array` (actividades evaluadas por competencias) o en
 * `diary_score` (diario de clase y actividades de comprobación). El
 * APK oficial aplica una serie de reglas para decidir qué texto
 * enseñar en la lista y en el detalle.
 *
 * Esta clase replica esas reglas para que la app enseñe exactamente lo
 * mismo que iPasen:
 *
 * - Las actividades con nota numérica o cualitativa muestran su nota.
 * - Las actividades basadas en competencias con criterios ya evaluados
 *   muestran `···` en la lista y el desglose de criterios en el
 *   detalle, en lugar de «Sin calificar».
 * - El diario de clase sin nota numérica muestra `···` en la lista.
 * - Las actividades marcadas como comprobación muestran un icono de
 *   visto bueno cuando están aprobadas.
 *
 * No depende de Android para poder probarla con tests unitarios.
 */
object PasenEvaluableScore {

    /** Texto que iPasen muestra cuando hay criterios pero aún no hay nota. */
    const val DOTS = "···"

    /** Texto que iPasen muestra para valores no reconocidos. */
    const val NOT_EVALUATED = "?"

    /** Texto que iPasen muestra cuando la actividad está sin calificar. */
    const val WITHOUT_MARK = "Sin calificar"

    /** Valor que iPasen envía cuando no hay registro de actividad. */
    private const val WITHOUT_ACTIVITY = "Sin registro de actividad"

    /** Nota mínima para considerar aprobada una actividad numérica. */
    private const val PASSED_GRADE = 5.0

    /** Nota que marca una actividad de comprobación como realizada. */
    private const val CHECKED = "1"

    /** Notas cualitativas que iPasen considera aprobadas. */
    private val PASSED_SCORES = listOf(
        "sobresaliente",
        "notable",
        "bien",
        "suficiente",
        "aprobado",
    )

    /** Notas cualitativas que iPasen considera suspensas. */
    private val FAILED_SCORES = listOf("suspenso", "insuficiente")

    /**
     * Tono semántico de una nota para pintarla en la interfaz.
     */
    enum class Tone {
        /** Sin nota, pendiente o valor neutro. */
        NEUTRAL,

        /** Aprobado o positivo. */
        PASSED,

        /** Suspenso o negativo. */
        FAILED,
    }

    /**
     * Presentación de la nota en la lista de actividades.
     *
     * @property text Texto ya formateado (con coma decimal).
     * @property tone Tono con el que pintar la nota.
     * @property isPassed `true`/`false` si se puede determinar si está
     *   aprobada, o `null` si aún no hay nota.
     * @property showCheck `true` si debe mostrarse el icono de visto
     *   bueno de una actividad de comprobación.
     */
    data class ListScore(
        val text: String,
        val tone: Tone,
        val isPassed: Boolean?,
        val showCheck: Boolean,
    )

    /**
     * Presentación de la nota en el detalle de la actividad.
     *
     * @property text Nota visible (vacía si el APK la oculta).
     * @property tone Tono con el que pintar la nota.
     * @property showCheck `true` si debe mostrarse el icono de visto
     *   bueno.
     */
    data class DetailScore(
        val text: String,
        val tone: Tone,
        val showCheck: Boolean,
    )

    /**
     * Calcula la nota que se pinta en la lista, replicando
     * `getEvaluableActsScoreViewEntity` del APK.
     *
     * @param activity Actividad evaluable.
     * @return Texto, tono e indicador de comprobación.
     */
    fun list(activity: PasenEvaluableActivity): ListScore {
        val passed = isPassed(activity)
        val evaluatedCriterion = hasEvaluatedCriterion(activity)
        val evaluatedCheck = hasEvaluatedCheck(activity)
        val isWithoutActivity = activity.note.equals(WITHOUT_ACTIVITY, ignoreCase = true)
        val isWithoutMark = activity.note.equals(WITHOUT_MARK, ignoreCase = true)

        var note = WITHOUT_MARK
        var text = DOTS
        if (!(activity.isCheck && activity.isDiary && evaluatedCheck)) {
            if (activity.isCheck && !activity.isDiary && isWithoutActivity && isWithoutMark) {
                text = note
            } else if (activity.isCheck) {
                text = ""
            } else if (!activity.isEvaluatedByCompetences || !evaluatedCriterion) {
                if (activity.isEvaluatedByCompetences && !evaluatedCriterion) {
                    text = note
                } else if (!activity.isDiary || activity.note.isNotEmpty()) {
                    if (activity.note.isNotEmpty()) {
                        if (activity.note.toFloatOrNull() != null) {
                            note = activity.note
                        } else {
                            val lower = activity.note.lowercase(Locale.ROOT)
                            if (lower in FAILED_SCORES) {
                                note = activity.note
                            } else if (lower in PASSED_SCORES) {
                                note = activity.note
                            } else if (!isWithoutActivity && !isWithoutMark) {
                                note = NOT_EVALUATED
                            }
                        }
                        text = note
                    } else {
                        text = ""
                    }
                }
            }
        }

        val showCheck = activity.isCheck && !activity.isDiary && activity.note == CHECKED
        return ListScore(
            text = text.replace(".", ","),
            tone = markTone(text, showCheck),
            isPassed = passed,
            showCheck = showCheck,
        )
    }

    /**
     * Calcula la nota que se pinta en el detalle, replicando
     * `getDetailNote` del APK.
     *
     * El APK oculta la nota en las actividades de comprobación, cuando
     * está vacía o cuando el texto contiene «sin» (por ejemplo, «Sin
     * calificar»), porque en esos casos el detalle ya muestra el
     * desglose de criterios o el diario.
     *
     * @param activity Actividad evaluable.
     * @return Nota visible, o cadena vacía si hay que ocultarla.
     */
    fun detail(activity: PasenEvaluableActivity): DetailScore {
        val showCheck = activity.isCheck && activity.note == CHECKED
        val text = when {
            activity.isCheck || activity.note.isEmpty() -> ""
            activity.note.lowercase(Locale.ROOT).contains("sin") -> ""
            else -> activity.note
        }
        val passed = isPassed(activity)
        val tone = when {
            showCheck || passed == true -> Tone.PASSED
            passed == false -> Tone.FAILED
            else -> Tone.NEUTRAL
        }
        return DetailScore(text = text, tone = tone, showCheck = showCheck)
    }

    /**
     * Indica si la actividad está aprobada, replicando `isScorePassed`
     * del APK.
     *
     * @param activity Actividad evaluable.
     * @return `true`, `false` o `null` si no se puede determinar.
     */
    fun isPassed(activity: PasenEvaluableActivity): Boolean? {
        val note = activity.note.replace(",", ".")
        if ((activity.isDiary && isDiaryWithNote(activity) == DOTS) || note.isEmpty()) {
            return null
        }
        if (activity.isCheck) {
            return note.toBoolean()
        }
        val lower = activity.note.lowercase(Locale.ROOT)
        if (lower in PASSED_SCORES) return true
        if (lower in FAILED_SCORES) return false
        return runCatching { note.toDouble() >= PASSED_GRADE }.getOrNull()
    }

    /**
     * Indica si una actividad tiene algún criterio evaluado en
     * `note_array` o en el `note_array` de sus puntuaciones del diario.
     *
     * @param activity Actividad evaluable.
     * @return `true` si hay al menos un criterio con nota.
     */
    fun hasEvaluatedCriterion(activity: PasenEvaluableActivity): Boolean = when {
        activity.isEvaluatedByCompetences && activity.isDiary ->
            activity.diaryScores.any { score -> score.notes.any { it.note.isNotEmpty() } }

        activity.isEvaluatedByCompetences ->
            activity.notes.any { it.note.isNotEmpty() }

        else -> false
    }

    /**
     * Indica si una actividad de comprobación está marcada como
     * realizada.
     *
     * @param activity Actividad evaluable.
     * @return `true` si la comprobación está hecha.
     */
    fun hasEvaluatedCheck(activity: PasenEvaluableActivity): Boolean = when {
        activity.isCheck && activity.isDiary ->
            activity.diaryScores.any { score -> score.note == CHECKED }

        activity.isCheck && !activity.isDiary ->
            activity.note == CHECKED

        else -> false
    }

    /**
     * Calcula el tono de la nota de la lista, replicando `getMarkColor`
     * del APK.
     *
     * @param text Texto de la nota (sin formatear).
     * @param showCheck Si debe mostrarse el visto bueno.
     * @return Tono semántico.
     */
    private fun markTone(text: String, showCheck: Boolean): Tone {
        val numeric = text.toFloatOrNull()
        if (showCheck) return Tone.PASSED
        if (numeric != null && numeric >= PASSED_GRADE) return Tone.PASSED
        val lower = text.lowercase(Locale.ROOT)
        if (lower in PASSED_SCORES) return Tone.PASSED
        if (numeric != null && numeric < PASSED_GRADE) return Tone.FAILED
        if (lower in FAILED_SCORES) return Tone.FAILED
        return Tone.NEUTRAL
    }

    /**
     * Comprueba si la nota de una actividad del diario es numérica.
     *
     * @param activity Actividad evaluable.
     * @return La nota normalizada, o `···` si no es numérica.
     */
    private fun isDiaryWithNote(activity: PasenEvaluableActivity): String {
        val note = activity.note.replace(",", ".")
        val numeric = note.toDoubleOrNull() ?: return DOTS
        return numeric.toString()
    }
}
