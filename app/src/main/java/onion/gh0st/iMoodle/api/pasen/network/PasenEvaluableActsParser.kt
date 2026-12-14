package onion.gh0st.iMoodle.api.pasen.network

import onion.gh0st.iMoodle.domain.model.pasen.PasenDiaryScore
import onion.gh0st.iMoodle.domain.model.pasen.PasenEvaluableActivity
import onion.gh0st.iMoodle.domain.model.pasen.PasenEvaluableCriterion
import onion.gh0st.iMoodle.domain.model.pasen.PasenEvaluableEvaluation
import onion.gh0st.iMoodle.domain.model.pasen.PasenEvaluableNote
import onion.gh0st.iMoodle.domain.model.pasen.PasenEvaluableSubject
import org.json.JSONArray
import org.json.JSONObject

/**
 * Parser del JSON de `get-actividades-evaluables-criterios`.
 *
 * ## Formato de entrada
 *
 * iPasen devuelve un envelope `{ success, message, data }` donde
 * `data[]` es una lista de convocatorias. Cada convocatoria agrupa
 * asignaturas, y cada asignatura sus actividades evaluables:
 *
 * ```json
 * {
 *   "success": true,
 *   "data": [
 *     {
 *       "id_announcement": 1,
 *       "description": "1ª Evaluación",
 *       "isActive": true,
 *       "subjects": [
 *         {
 *           "name": "Acceso a datos",
 *           "professor": "García, Juan",
 *           "activities": [
 *             {
 *               "id": 10,
 *               "description_activity": "Examen tema 1",
 *               "note": "8,5",
 *               "note_array": [{"description": "Criterio 1", "note": "8,5"}]
 *             }
 *           ]
 *         }
 *       ]
 *     }
 *   ]
 * }
 * ```
 *
 * ## Tolerancia
 *
 * Como el APK, no se comprueba `success`: en una respuesta 2xx se
 * parsea `data` directamente. Los campos ausentes toman los mismos
 * valores por defecto que la capa de presentación oficial (por
 * ejemplo, `isCheck`, `isDiary` e `isCurrent` valen `true` si no
 * vienen). Así una respuesta parcial no tumba la pantalla.
 */
object PasenEvaluableActsParser {

    /**
     * Interpreta el cuerpo JSON de iPasen.
     *
     * @param rawJsonBody Cuerpo devuelto por el endpoint.
     * @return Convocatorias con sus asignaturas y actividades. Lista
     *   vacía si no hay `data`.
     */
    fun parse(rawJsonBody: String): List<PasenEvaluableEvaluation> {
        val root = JSONObject(rawJsonBody)
        val data = root.optJSONArray("data") ?: return emptyList()
        return data.objects().map(::parseEvaluation)
    }

    /**
     * Interpreta una convocatoria.
     *
     * @param json Objeto de la convocatoria.
     * @return La convocatoria interpretada.
     */
    private fun parseEvaluation(json: JSONObject): PasenEvaluableEvaluation =
        PasenEvaluableEvaluation(
            id = json.optInt("id_announcement", 0),
            description = json.string("description"),
            startDate = json.string("start_date"),
            endDate = json.string("end_date"),
            isActive = json.optBoolean("isActive", false),
            isFinal = json.optBoolean("isFinal", false),
            criterions = json.optJSONArray("criterions")
                .objects()
                .map(::parseCriterion),
            subjects = json.optJSONArray("subjects")
                .objects()
                .map(::parseSubject),
        )

    /**
     * Interpreta un criterio de evaluación.
     *
     * @param json Objeto del criterio.
     * @return El criterio interpretado.
     */
    private fun parseCriterion(json: JSONObject): PasenEvaluableCriterion =
        PasenEvaluableCriterion(
            screenCode = json.optInt("screen_code", 0),
            description = json.string("description"),
        )

    /**
     * Interpreta una asignatura.
     *
     * @param json Objeto de la asignatura.
     * @return La asignatura interpretada.
     */
    private fun parseSubject(json: JSONObject): PasenEvaluableSubject =
        PasenEvaluableSubject(
            name = json.string("name"),
            professor = json.string("professor"),
            activities = json.optJSONArray("activities")
                .objects()
                .map(::parseActivity),
        )

    /**
     * Interpreta una actividad evaluable.
     *
     * @param json Objeto de la actividad.
     * @return La actividad interpretada.
     */
    private fun parseActivity(json: JSONObject): PasenEvaluableActivity =
        PasenEvaluableActivity(
            id = json.optInt("id", 0),
            order = json.optInt("order", 0),
            startDate = json.string("start_date"),
            endDate = json.string("end_date"),
            startHour = json.string("start_hour"),
            endHour = json.string("end_hour"),
            descriptionActivity = json.string("description_activity"),
            subjectActivity = json.string("subject_activity"),
            typeActivity = json.string("type_activity"),
            category = json.string("descriptionCatacteva"),
            categoryComment = json.string("commentCatacteva"),
            subjectDescription = json.string("description_materia"),
            attachedDescription = json.string("descriptionAttached"),
            detail = json.string("detail"),
            information = json.string("information"),
            professor = json.string("professor"),
            note = json.string("note"),
            notes = json.optJSONArray("note_array").objects().map(::parseNote),
            diaryScores = json.optJSONArray("diary_score")
                .objects()
                .map(::parseDiaryScore),
            actaOrder = json.optInt("acta_order", 0),
            isAttitude = json.optBoolean("attitude", false),
            creationDate = json.string("creation_date"),
            isEvaluatedByCompetences = json.optBoolean("eva_combas", false),
            isFormativeProfessional = json.optBoolean("fp", false),
            categoryId = json.string("idCatacteva"),
            publicationId = json.string("id_pubAct"),
            isCheck = json.optBoolean("isCheck", true),
            isCurrent = json.optBoolean("isCurrent", true),
            isDiary = json.optBoolean("isDiary", true),
            isForAll = json.optBoolean("isForAll", false),
            isPostNote = json.optBoolean("isPostNote", true),
            isSchedule = json.optBoolean("isSchedule", false),
            usesQualificationModel = json.optBoolean("model_calification", false),
            url = json.string("url"),
        )

    /**
     * Interpreta una nota desglosada.
     *
     * @param json Objeto de la nota.
     * @return La nota interpretada.
     */
    private fun parseNote(json: JSONObject): PasenEvaluableNote =
        PasenEvaluableNote(
            description = json.string("description"),
            screenCode = json.optInt("screen_code", 0),
            note = json.string("note"),
        )

    /**
     * Interpreta una puntuación del diario de clase.
     *
     * @param json Objeto de la puntuación.
     * @return La puntuación interpretada.
     */
    private fun parseDiaryScore(json: JSONObject): PasenDiaryScore =
        PasenDiaryScore(
            note = json.string("note"),
            comment = json.string("comment"),
            deliveryDate = json.string("delivery_date"),
            informationDate = json.string("information_date"),
            isPositive = json.optBoolean("isPositive", false),
            isNegative = json.optBoolean("isNegative", false),
            notes = json.optJSONArray("note_array").objects().map(::parseNote),
        )

    /**
     * Lee un texto y normaliza el `null` de `org.json` a cadena vacía.
     *
     * @param key Clave del campo.
     * @return El texto, o cadena vacía si falta o es `null`.
     */
    private fun JSONObject.string(key: String): String =
        optString(key).takeUnless { value -> value == "null" }.orEmpty()

    /**
     * Convierte un array JSON en objetos, descartando elementos no
     * objeto.
     *
     * @receiver Array leído de iPasen, o `null`.
     * @return Lista de objetos JSON válidos.
     */
    private fun JSONArray?.objects(): List<JSONObject> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { index -> optJSONObject(index) }
    }
}
