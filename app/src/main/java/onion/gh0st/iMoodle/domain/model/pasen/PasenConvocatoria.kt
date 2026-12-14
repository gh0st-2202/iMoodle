package onion.gh0st.iMoodle.domain.model.pasen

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
 * ([grade] desde `score`, [average] desde alias antiguos y
 * [annotation] desde el texto o desde `observations[].detail`).
 *
 * Así, aunque los nombres reales difieran, la pantalla sigue pintando
 * la información disponible en lugar de fallar.
 *
 * @property name Nombre de la asignatura.
 * @property grade Nota principal, ya formateada por iPasen, o `null`.
 * @property average Media de la clase, o `null`.
 * @property annotation Anotación del profesorado, o `null`.
 * @property fields Todos los campos recibidos, en el orden en que
 *   vengan, para poder pintar los que no se hayan reconocido.
 */
data class PasenSubjectGrade(
    val name: String,
    val grade: String?,
    val average: String?,
    val annotation: String?,
    val fields: List<Pair<String, String>>,
)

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
 */
data class PasenConvocatoria(
    val course: String,
    val isFinished: Boolean,
    val dateStart: String,
    val dateFinish: String,
    val isActive: Boolean,
    val idCenter: Int,
    val subjects: List<PasenSubjectGrade>,
)
