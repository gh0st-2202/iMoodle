package onion.gh0st.iMoodle.domain.model.pasen

import java.util.Locale

/**
 * Estado de una falta de asistencia en iPasen.
 *
 * iPasen no guarda un único booleano: distingue las faltas
 * justificadas, las que no lo están, las que tienen una justificación
 * enviada pero aún pendiente de validar y los retrasos. El parser
 * traduce los campos de la API a este estado y la UI lo usa para
 * pintar la etiqueta, el filtro y el desglose.
 */
enum class PasenAbsenceState {
    /** Falta sin justificar (`type = I` y sin justificación enviada). */
    UNJUSTIFIED,

    /** Justificación enviada, pendiente de que iPasen la valide. */
    PENDING,

    /** Falta justificada (`type = J`). */
    JUSTIFIED,

    /** Retraso (`type = R` o texto «Retraso»). */
    DELAY,

    /** iPasen no envía información suficiente para deducir el estado. */
    UNKNOWN,
}

/**
 * Una falta de asistencia registrada en iPasen.
 *
 * ## Por qué el modelo es flexible
 *
 * El endpoint `get-faltas` no documenta la estructura de los
 * elementos de `data[]`, pero una respuesta real (2026-12-13) muestra
 * que vienen agrupadas en secciones mensuales con items que usan
 * `dateabsence`, `subject`, `type`, `typetext` y `motive`. El parser
 * reconoce esos nombres y conserva el resto en [rawFields], igual que
 * hace [PasenSubjectGrade] con las notas.
 *
 * De este modo, si la Junta cambia un nombre de campo o añade uno
 * nuevo, la pantalla puede seguir mostrando lo que sí se ha
 * reconocido y la app no falla.
 *
 * @property date Fecha de la falta tal y como la envía iPasen. En la
 *   respuesta real es `dd/MM/yyyy`.
 * @property subject Asignatura en la que se produjo la falta.
 * @property type Texto del tipo para mostrar en la UI. Con el
 *   formato real, `typetext` se conserva salvo que sea solo la
 *   etiqueta «Injustificada» o «Justificada».
 * @property isJustified `true` si la falta está justificada, `false`
 *   si no lo está y `null` si iPasen no lo indica.
 * @property reason Motivo o justificación, si existe (`motive`).
 * @property hours Número de horas o sesiones afectadas, si existe.
 * @property teacher Profesor o docente que registró la falta, si
 *   existe.
 * @property rawFields Todos los campos no reconocidos que envió
 *   iPasen, en el orden original. Se guardan para no perder
 *   información y para facilitar el diagnóstico si la estructura real
 *   difiere de la esperada.
 * @property timeSlot Franja horaria de la falta tal y como la envía
 *   iPasen (por ejemplo, «8:30 - 9:30» o «Día completo»), si existe.
 *   En la respuesta real viene en el campo `section` de cada item.
 * @property isDelay `true` si el registro es un retraso (`type = "R"`
 *   o texto «Retraso»), no una falta completa. iPasen lo trata como un
 *   estado aparte de justificada/injustificada.
 * @property isPending `true` si iPasen tiene una justificación
 *   registrada pendiente de validación (campo `codejustification`
 *   informado y `type` distinto de `J`). En ese caso [isJustified] se
 *   deja en `null` para no contarla como justificada ni como
 *   injustificada.
 */
data class PasenAbsence(
    val date: String,
    val subject: String,
    val type: String,
    val isJustified: Boolean?,
    val reason: String?,
    val hours: Int?,
    val teacher: String?,
    val rawFields: Map<String, String>,
    val timeSlot: String? = null,
    val isDelay: Boolean = false,
    val isPending: Boolean = false,
) {

    /**
     * Estado de la falta, con la misma prioridad que usa iPasen.
     *
     * Pendiente gana a retraso y a justificada/injustificada porque
     * una justificación enviada todavía no se ha resuelto.
     */
    val state: PasenAbsenceState
        get() = when {
            isPending -> PasenAbsenceState.PENDING
            isDelay -> PasenAbsenceState.DELAY
            isJustified == true -> PasenAbsenceState.JUSTIFIED
            isJustified == false -> PasenAbsenceState.UNJUSTIFIED
            else -> PasenAbsenceState.UNKNOWN
        }

    /**
     * `true` si la falta cubre el día completo en lugar de una franja
     * horaria concreta.
     *
     * iPasen envía `section = "Día completo"` y deja `subject` vacía
     * en estas faltas. La comparación ignora mayúsculas y tildes.
     */
    val isFullDay: Boolean
        get() {
            val slot = timeSlot
                ?.lowercase(Locale.ROOT)
                ?.replace("á", "a")
                ?.replace("é", "e")
                ?.replace("í", "i")
                ?.replace("ó", "o")
                ?.replace("ú", "u")
                ?: return false
            return slot.contains("dia completo") || slot.contains("todo el dia")
        }
}
