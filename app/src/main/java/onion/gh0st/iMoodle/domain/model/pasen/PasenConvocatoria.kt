package onion.gh0st.iMoodle.domain.model.pasen

/**
 * Una observación del profesorado sobre una asignatura.
 *
 * Corresponde a `observations[]` de `SubjectResponse` en la app
 * oficial de iPasen: `{date, detail, isTutor, teacher}`.
 *
 * @property date Fecha de la observación (`dd/MM/yyyy`), o `null`.
 * @property detail Texto de la observación.
 * @property isTutor `true` si la escribió el tutor/a del grupo.
 * @property teacher Nombre del profesor o profesora, o `null`.
 */
data class PasenObservation(
    val date: String?,
    val detail: String,
    val isTutor: Boolean,
    val teacher: String?,
)

/**
 * Una asignatura con sus notas dentro de una convocatoria.
 *
 * ## Por qué es flexible
 *
 * El DTO documentado del APK define `subjects[]` con
 * `code`, `subject`, `score`, `color` y `observations[]`
 * (`{date, detail, isTutor, teacher}`). Para no perder información si
 * la Junta añade o cambia campos, el parser conserva **todos** los
 * campos recibidos en [fields], además de extraer los más habituales
 * ([grade] desde `score`, [average] desde alias antiguos,
 * [annotation] desde el texto o desde `observations[].detail` y
 * [observations] ya estructuradas).
 *
 * @property name Nombre de la asignatura.
 * @property grade Nota principal, ya formateada por iPasen, o `null`.
 * @property average Media de la clase, o `null`.
 * @property annotation Anotación del profesorado, o `null`.
 * @property fields Todos los campos recibidos, en el orden en que
 *   vengan, para poder pintar los que no se hayan reconocido.
 * @property code Código interno de la asignatura en iPasen, o `null`.
 * @property color Color que envía iPasen para la asignatura, o `null`.
 * @property observations Observaciones estructuradas de la asignatura.
 */
data class PasenSubjectGrade(
    val name: String,
    val grade: String?,
    val average: String?,
    val annotation: String?,
    val fields: List<Pair<String, String>>,
    val code: String? = null,
    val color: String? = null,
    val observations: List<PasenObservation> = emptyList(),
) {
    /** `true` si hay alguna observación que mostrar en el detalle. */
    val hasObservations: Boolean
        get() = observations.isNotEmpty() || !annotation.isNullOrBlank()
}

/**
 * Una convocatoria de evaluación de iPasen.
 *
 * @property course Nombre de la convocatoria («1ª Evaluación», «Final»…).
 * @property isFinished `true` si la convocatoria ya ha finalizado.
 * @property dateStart Fecha de inicio `dd/MM/yyyy`.
 * @property dateFinish Fecha de fin `dd/MM/yyyy`.
 * @property isActive `true` si está activa ahora.
 * @property idCenter ID interno de la convocatoria.
 * @property subjects Asignaturas con sus notas.
 * @property isFinal `true` si es la convocatoria final de la etapa.
 * @property observation Observación general de la convocatoria
 *   (`observations` en el DTO `EvaluationResponse`), o `null`.
 * @property tutorName Nombre del tutor/a de la convocatoria, o `null`.
 * @property tutorDescription Rol del tutor/a (p. ej. «Tutor/a»), o `null`.
 */
data class PasenConvocatoria(
    val course: String,
    val isFinished: Boolean,
    val dateStart: String,
    val dateFinish: String,
    val isActive: Boolean,
    val idCenter: Int,
    val subjects: List<PasenSubjectGrade>,
    val isFinal: Boolean = false,
    val observation: String? = null,
    val tutorName: String? = null,
    val tutorDescription: String? = null,
)
