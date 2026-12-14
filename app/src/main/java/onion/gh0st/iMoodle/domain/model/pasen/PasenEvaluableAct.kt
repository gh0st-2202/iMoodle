package onion.gh0st.iMoodle.domain.model.pasen

import java.io.Serializable

/**
 * Una convocatoria de actividades evaluables de iPasen.
 *
 * iPasen llama «evaluación» o «convocatoria» a cada bloque
 * (`1ª Evaluación`, `Final`…) que agrupa asignaturas, actividades y
 * criterios de evaluación. El endpoint
 * `get-actividades-evaluables-criterios` devuelve un array de estos
 * bloques.
 *
 * @property id ID interno de la convocatoria (`id_announcement`).
 * @property description Descripción visible («1ª Evaluación»).
 * @property startDate Fecha inicial, tal y como la envía iPasen.
 * @property endDate Fecha final, tal y como la envía iPasen.
 * @property isActive `true` si la convocatoria está activa.
 * @property isFinal `true` si es la convocatoria final.
 * @property criterions Criterios de evaluación asociados.
 * @property subjects Asignaturas con sus actividades evaluables.
 */
data class PasenEvaluableEvaluation(
    val id: Int,
    val description: String,
    val startDate: String,
    val endDate: String,
    val isActive: Boolean,
    val isFinal: Boolean,
    val criterions: List<PasenEvaluableCriterion>,
    val subjects: List<PasenEvaluableSubject>,
)

/**
 * Un criterio de evaluación de una convocatoria.
 *
 * @property screenCode Código usado por iPasen para pintar el criterio.
 * @property description Texto del criterio.
 */
data class PasenEvaluableCriterion(
    val screenCode: Int,
    val description: String,
)

/**
 * Una asignatura dentro de una convocatoria de actividades evaluables.
 *
 * @property name Nombre de la asignatura.
 * @property professor Profesorado de la asignatura, si iPasen lo envía.
 * @property activities Actividades evaluables de la asignatura.
 */
data class PasenEvaluableSubject(
    val name: String,
    val professor: String,
    val activities: List<PasenEvaluableActivity>,
)

/**
 * Una actividad evaluable de iPasen.
 *
 * Se conservan todos los campos documentados del DTO
 * `EvaluableActsActivityResponse`. Muchos son opcionales y su
 * significado exacto depende del tipo de actividad (diario, examen,
 * actitud, competencias básicas…), así que la UI los pinta solo
 * cuando tienen contenido.
 *
 * @property id ID de la actividad.
 * @property order Orden de la actividad dentro de la asignatura.
 * @property startDate Fecha inicial.
 * @property endDate Fecha final.
 * @property startHour Hora inicial.
 * @property endHour Hora final.
 * @property descriptionActivity Descripción de la actividad.
 * @property subjectActivity Asignatura tal y como la etiqueta iPasen.
 * @property typeActivity Tipo de actividad.
 * @property category Descripción de la categoría (`descriptionCatacteva`).
 * @property categoryComment Comentario de la categoría (`commentCatacteva`).
 * @property subjectDescription Descripción de la materia (`description_materia`).
 * @property attachedDescription Descripción del adjunto.
 * @property detail Detalle de la actividad.
 * @property information Información adicional.
 * @property professor Profesorado de la actividad.
 * @property note Nota o valoración principal, ya formateada por iPasen.
 * @property notes Notas desglosadas por criterio (`note_array[]`).
 * @property diaryScores Puntuaciones del diario de clase (`diary_score[]`).
 * @property actaOrder Orden en el acta.
 * @property isAttitude `true` si la actividad es de actitud.
 * @property creationDate Fecha de creación.
 * @property isEvaluatedByCompetences `true` si se evalúa por
 *   competencias básicas (`eva_combas`).
 * @property isFormativeProfessional `true` si es formación profesional (`fp`).
 * @property categoryId ID de la categoría (`idCatacteva`).
 * @property publicationId ID de publicación (`id_pubAct`).
 * @property isCheck `true` si la actividad está marcada.
 * @property isCurrent `true` si es la actividad actual.
 * @property isDiary `true` si pertenece al diario de clase.
 * @property isForAll `true` si es para todo el alumnado.
 * @property isPostNote `true` si publica nota.
 * @property isSchedule `true` si está programada.
 * @property usesQualificationModel `true` si usa modelo de calificación.
 * @property url URL del adjunto, si la hay.
 */
data class PasenEvaluableActivity(
    val id: Int,
    val order: Int,
    val startDate: String,
    val endDate: String,
    val startHour: String,
    val endHour: String,
    val descriptionActivity: String,
    val subjectActivity: String,
    val typeActivity: String,
    val category: String,
    val categoryComment: String,
    val subjectDescription: String,
    val attachedDescription: String,
    val detail: String,
    val information: String,
    val professor: String,
    val note: String,
    val notes: List<PasenEvaluableNote>,
    val diaryScores: List<PasenDiaryScore>,
    val actaOrder: Int,
    val isAttitude: Boolean,
    val creationDate: String,
    val isEvaluatedByCompetences: Boolean,
    val isFormativeProfessional: Boolean,
    val categoryId: String,
    val publicationId: String,
    val isCheck: Boolean,
    val isCurrent: Boolean,
    val isDiary: Boolean,
    val isForAll: Boolean,
    val isPostNote: Boolean,
    val isSchedule: Boolean,
    val usesQualificationModel: Boolean,
    val url: String,
) : Serializable

/**
 * Una nota desglosada de una actividad o de una puntuación del diario.
 *
 * Corresponde a `NoteResponse` en el APK:
 * `{description, screen_code, note}`.
 *
 * @property description Nombre del criterio o apartado.
 * @property screenCode Código de pintado de iPasen.
 * @property note Valor de la nota, ya formateado.
 */
data class PasenEvaluableNote(
    val description: String,
    val screenCode: Int,
    val note: String,
) : Serializable

/**
 * Una puntuación del diario de clase.
 *
 * Corresponde a `EvaluableActsDiaryScoreResponse` en el APK.
 *
 * @property note Nota o valoración.
 * @property comment Comentario del profesorado.
 * @property deliveryDate Fecha de entrega.
 * @property informationDate Fecha de información.
 * @property isPositive `true` si la puntuación es positiva.
 * @property isNegative `true` si la puntuación es negativa.
 * @property notes Notas desglosadas por criterio.
 */
data class PasenDiaryScore(
    val note: String,
    val comment: String,
    val deliveryDate: String,
    val informationDate: String,
    val isPositive: Boolean,
    val isNegative: Boolean,
    val notes: List<PasenEvaluableNote>,
) : Serializable
