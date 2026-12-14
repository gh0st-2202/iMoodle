package onion.gh0st.iMoodle.api.pasen.network

import onion.gh0st.iMoodle.domain.model.pasen.PasenAbsence
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Parser del JSON de faltas de iPasen.
 *
 * ## Formato real de `get-faltas`
 *
 * El 2026-12-13 se capturó una respuesta real de una cuenta de
 * producción. iPasen devuelve un array de secciones mensuales
 * (`SeccionDatosDTO`) y, dentro de cada sección, los items de faltas:
 *
 * ```json
 * {
 *   "success": true,
 *   "message": "OK",
 *   "data": [
 *     {
 *       "section": "noviembre 2026",
 *       "items": [
 *         {
 *           "type": "I",
 *           "subject": "Itinerario Personal para la Empleabilidad II",
 *           "dateabsence": "20/11/2026",
 *           "motive": "",
 *           "typetext": "Injustificada"
 *         }
 *       ]
 *     }
 *   ]
 * }
 * ```
 *
 * Los campos verificados son:
 *
 * - `dateabsence`: fecha `dd/MM/yyyy`.
 * - `subject`: asignatura.
 * - `type`: código de una letra (`I` injustificada, `J` justificada,
 *   `R` retraso).
 * - `typetext`: texto legible del tipo.
 * - `motive`: motivo o justificación, normalmente vacío.
 * - `codejustification`: código de la justificación enviada, o `null`.
 *   Si está informado y `type` no es `J`, iPasen muestra la falta como
 *   «Pendiente de validación».
 *
 * El parser aplana las secciones y conserva también los alias de las
 * primeras versiones (respuesta plana, `data` como objeto, campos en
 * castellano, etc.) para no romper si la Junta mezcla formatos.
 *
 * ## Qué pasa con las respuestas de error
 *
 * Como el APK, no se comprueba `success`: en una respuesta 2xx se
 * parsea `data` directamente. Si no hay datos se devuelve una lista
 * vacía. Los errores HTTP ya los convierte `PasenApiClient` en
 * excepciones, así que la UI puede mostrar el error correspondiente.
 *
 * ## Qué pasa con los elementos malformados
 *
 * Cada elemento se interpreta de forma defensiva. Un objeto sin fecha
 * o sin asignatura se incluye igualmente (con cadenas vacías) si tiene
 * algún contenido, para no perder información que la UI pueda mostrar
 * a través de [PasenAbsence.rawFields].
 */
object PasenAttendanceParser {

    /** Claves candidatas para la fecha de la falta. */
    private val DATE_KEYS = listOf(
        "dateabsence", "date", "fecha", "fechaFalta", "dateAbsence", "fechaAusencia",
        "startDate", "dateStart", "fechaInicio",
    )

    /** Claves candidatas para la asignatura. */
    private val SUBJECT_KEYS = listOf(
        "subject", "materia", "asignatura", "subjectName",
        "nombreAsignatura", "course", "curso",
    )

    /** Claves candidatas para el código de tipo de falta. */
    private val TYPE_KEYS = listOf(
        "type", "tipo", "tipoFalta", "absenceType", "tipoAusencia", "clase",
    )

    /** Claves candidatas para el texto legible del tipo de falta. */
    private val TYPE_TEXT_KEYS = listOf(
        "typetext", "tipoTexto", "typeText", "descripcionTipo",
    )

    /** Claves candidatas para el estado de justificación. */
    private val JUSTIFIED_KEYS = listOf(
        "justified", "justificada", "justificado", "isJustified",
        "isJustificada", "estaJustificada", "estáJustificada",
        "faltaJustificada", "justificacionEstado",
    )

    /**
     * Claves candidatas para el código de la justificación enviada.
     *
     * En la respuesta real es `codejustification`. iPasen lo usa para
     * saber si una falta tiene una justificación pendiente de
     * validación: si está informado y el `type` no es `J`, la falta
     * está pendiente.
     */
    private val CODE_JUSTIFICATION_KEYS = listOf(
        "codejustification", "codeJustification", "codigoJustificacion",
        "códigoJustificación", "justificationCode",
    )

    /** Claves candidatas para el motivo o la justificación. */
    private val REASON_KEYS = listOf(
        "motive", "motivo", "motivoFalta", "reason", "justificacion",
        "justificación", "observation", "observaciones", "observations",
        "comments", "comentarios", "detalle",
    )

    /** Claves candidatas para el número de horas o sesiones. */
    private val HOURS_KEYS = listOf(
        "hours", "horas", "numHours", "numeroHoras", "númeroHoras",
        "sesiones", "duration", "duracion", "duración", "cantidadHoras",
    )

    /** Claves candidatas para el profesor que registró la falta. */
    private val TEACHER_KEYS = listOf(
        "teacher", "profesor", "profesorado", "docente", "teacherName",
        "nombreProfesor", "prof",
    )

    /** Claves candidatas para la franja horaria de la falta. */
    private val TIME_SLOT_KEYS = listOf(
        "section", "tramo", "franja", "horario", "timeSlot", "timeslot", "hora",
    )

    /** Claves donde puede venir un array de faltas dentro de un objeto. */
    private val NESTED_KEYS = listOf(
        "items", "absences", "faltas", "ausencias", "records", "sections",
        "secciones", "meses", "months", "data",
    )

    /**
     * Códigos de una letra que iPasen usa en `type` para indicar el
     * estado: `I` (injustificada), `J` (justificada) y `R` (retraso).
     *
     * No se muestran como texto: el estado legible lo pinta la UI a
     * partir de [PasenAbsence.isJustified], [PasenAbsence.isDelay] y
     * [PasenAbsence.isPending].
     */
    private val STATUS_CODE_TYPES = setOf("I", "J", "R")

    /**
     * Etiquetas de estado que la UI pinta por separado y que, por
     * tanto, no deben repetirse como tipo.
     */
    private val STATUS_LABEL_REGEX = Regex(
        "(?i)\\b(sin\\s+justificar|no\\s+justificad[oa]|injustificad[oa]|justificad[oa]|" +
            "retraso|pendiente\\s+de\\s+valid(?:ar|aci[oó]n))\\b",
    )

    /** Texto con el que iPasen marca una justificación pendiente. */
    private val PENDING_LABEL_REGEX = Regex(
        "(?i)pendiente\\s+de\\s+valid(?:ar|aci[oó]n)",
    )

    /**
     * Conjunto normalizado de todas las claves reconocidas.
     *
     * Se usa para decidir qué campos sobran y deben ir a `rawFields`.
     */
    private val KNOWN_KEYS: Set<String> = (
        DATE_KEYS + SUBJECT_KEYS + TYPE_KEYS + TYPE_TEXT_KEYS + JUSTIFIED_KEYS +
            CODE_JUSTIFICATION_KEYS + REASON_KEYS + HOURS_KEYS + TEACHER_KEYS +
            TIME_SLOT_KEYS
        ).map(::normalizeKey).toSet()

    /**
     * Interpreta el cuerpo JSON de `get-faltas`.
     *
     * @param rawJsonBody Cuerpo devuelto por iPasen.
     * @return Lista de faltas interpretadas (vacía si no hay datos o
     *   el envelope indica error).
     */
    fun parse(rawJsonBody: String): List<PasenAbsence> {
        val root = JSONObject(rawJsonBody)
        // El APK no comprueba `success`: en una respuesta 2xx parsea
        // `data` directamente. Los errores HTTP ya los ha convertido
        // PasenApiClient en excepciones antes de llegar aquí.
        val data = root.opt("data") ?: return emptyList()
        return extractAbsenceObjects(data)
            .map(::parseAbsence)
    }

    /**
     * Extrae los objetos de falta de `data`, sea array u objeto.
     *
     * La respuesta real de `get-faltas` devuelve un array de secciones
     * mensuales (`{"section":"noviembre 2026","items":[…]}`), así que
     * cada elemento de un array se inspecciona de forma recursiva: si
     * contiene un array anidado (por ejemplo `items`), se baja a él; si
     * parece una falta, se conserva.
     *
     * @param value Valor de `data`.
     * @param depth Profundidad de anidamiento (para evitar recursión
     *   infinita con respuestas malformadas).
     * @return Objetos que parecen faltas.
     */
    private fun extractAbsenceObjects(value: Any?, depth: Int = 0): List<JSONObject> {
        if (depth > MAX_NESTING_DEPTH || value == null || value == JSONObject.NULL) {
            return emptyList()
        }
        return when (value) {
            is JSONArray -> (0 until value.length()).flatMap { index ->
                when (val element = value.opt(index)) {
                    is JSONArray -> extractAbsenceObjects(element, depth + 1)
                    is JSONObject -> extractFromObject(element, depth)
                    else -> emptyList()
                }
            }

            is JSONObject -> extractFromObject(value, depth)
            else -> emptyList()
        }
    }

    /**
     * Extrae faltas de un objeto, bajando primero a su array anidado.
     *
     * @param json Objeto candidato (sección mensual o falta).
     * @param depth Profundidad actual.
     * @return Objetos que parecen faltas.
     */
    private fun extractFromObject(json: JSONObject, depth: Int): List<JSONObject> {
        val nestedValue = NESTED_KEYS
            .asSequence()
            .mapNotNull { key -> json.opt(key)?.takeIf { it != JSONObject.NULL } }
            .firstOrNull { candidate -> candidate is JSONArray || candidate is JSONObject }
        return when {
            nestedValue != null -> extractAbsenceObjects(nestedValue, depth + 1)
            looksLikeAbsence(json) -> listOf(json)
            else -> emptyList()
        }
    }

    /**
     * Comprueba si un objeto tiene al menos un campo reconocible de
     * falta.
     *
     * @param json Objeto candidato.
     * @return `true` si parece una falta.
     */
    private fun looksLikeAbsence(json: JSONObject): Boolean {
        val keys = json.keys().asSequence().map(::normalizeKey).toSet()
        val informativeKeys = (DATE_KEYS + SUBJECT_KEYS + TYPE_KEYS + TYPE_TEXT_KEYS + JUSTIFIED_KEYS)
            .map(::normalizeKey)
            .toSet()
        return keys.any { key -> key in informativeKeys }
    }

    /**
     * Convierte un objeto de falta en [PasenAbsence].
     *
     * En la respuesta real, `type` es un código de una letra (`I`
     * injustificada, `J` justificada y `R` retraso) y el texto
     * legible está en `typetext`. Por eso el código no se usa como
     * tipo visible: se traduce a [PasenAbsence.isJustified],
     * [PasenAbsence.isDelay] y [PasenAbsence.isPending], y el texto de
     * `typetext` se conserva en [PasenAbsence.type] salvo que sea solo
     * una etiqueta de estado.
     *
     * ## Justificación pendiente
     *
     * iPasen marca como «Pendiente de validación» la falta que tiene
     * `codejustification` informado pero cuyo `type` todavía no es
     * `J`. En ese caso se deja `isJustified` en `null`.
     *
     * @param json Objeto leído de iPasen.
     * @return La falta interpretada.
     */
    private fun parseAbsence(json: JSONObject): PasenAbsence {
        val rawType = json.firstString(TYPE_KEYS).orEmpty()
        val typeText = json.firstString(TYPE_TEXT_KEYS).orEmpty()
        val isDelay = detectDelay(rawType, typeText)
        val isPending = detectPending(
            type = rawType,
            typeText = typeText,
            justificationCode = json.firstString(CODE_JUSTIFICATION_KEYS),
        )
        val displayType = visibleType(rawType, typeText)
        val rawFields = json.keys().asSequence().mapNotNull { key ->
            if (normalizeKey(key) in KNOWN_KEYS) return@mapNotNull null
            val value = json.opt(key)?.takeIf { it != JSONObject.NULL } ?: return@mapNotNull null
            key to value.toString()
        }.toList()

        return PasenAbsence(
            date = json.firstString(DATE_KEYS).orEmpty(),
            subject = json.firstString(SUBJECT_KEYS).orEmpty(),
            type = displayType,
            isJustified = if (isPending) {
                null
            } else {
                json.firstBoolean(JUSTIFIED_KEYS) ?: inferJustified(rawType, typeText)
            },
            reason = json.firstString(REASON_KEYS),
            hours = json.firstInt(HOURS_KEYS),
            teacher = json.firstString(TEACHER_KEYS),
            rawFields = rawFields.toMap(),
            timeSlot = json.firstString(TIME_SLOT_KEYS),
            isDelay = isDelay,
            isPending = isPending,
        )
    }

    /**
     * Detecta si la falta tiene una justificación pendiente de
     * validación.
     *
     * Replica la regla de iPasen: un `type` `J` siempre está
     * justificado; si hay `codejustification` y el tipo no es `J`, la
     * falta está pendiente. Como respaldo, también se reconoce el
     * texto «Pendiente de validación» o «Pendiente de validar» en el
     * tipo.
     *
     * @param type Código o texto del tipo.
     * @param typeText Texto legible del tipo, si existe.
     * @param justificationCode Código de la justificación enviada.
     * @return `true` si la falta está pendiente de validación.
     */
    private fun detectPending(
        type: String,
        typeText: String,
        justificationCode: String?,
    ): Boolean {
        if (type.trim().equals("J", ignoreCase = true)) return false
        if (!justificationCode.isNullOrBlank()) return true
        return PENDING_LABEL_REGEX.containsMatchIn("$type $typeText")
    }

    /**
     * Detecta si iPasen ha registrado un retraso.
     *
     * iPasen usa el código `R` y/o el texto «Retraso». El retraso es
     * un estado propio: no debe contarse como falta injustificada.
     *
     * @param type Código o texto del tipo.
     * @param typeText Texto legible del tipo, si existe.
     * @return `true` si el registro es un retraso.
     */
    private fun detectDelay(type: String, typeText: String): Boolean {
        if (type.trim().uppercase(Locale.ROOT) == "R") return true
        val normalized = "$type $typeText".lowercase(Locale.ROOT)
        return normalized.contains("retraso")
    }

    /**
     * Devuelve el tipo visible de la falta.
     *
     * Si viene un texto en `typetext` y este no es solo una etiqueta
     * de estado (por ejemplo «Retraso»), se usa el texto sin la
     * etiqueta. Si no hay texto, se usa el valor de `type` salvo
     * cuando es un código de estado (`I`, `J`, `R`), que ya se
     * interpreta en `isJustified`/`isDelay`/`isPending`.
     *
     * @param rawType Valor de `type` tal y como iPasen lo envió.
     * @param typeText Valor de `typetext`, si existe.
     * @return Texto del tipo para mostrar en la UI.
     */
    private fun visibleType(rawType: String, typeText: String): String {
        if (typeText.isNotBlank()) return stripStatusLabels(typeText)
        return rawType
            .takeUnless { it.length == 1 && it.uppercase(Locale.ROOT) in STATUS_CODE_TYPES }
            ?.let(::stripStatusLabels)
            .orEmpty()
    }

    /**
     * Quita del texto las etiquetas que ya pinta la UI como estado.
     *
     * @param text Texto de tipo o `typetext`.
     * @return El texto sin las etiquetas de estado.
     */
    private fun stripStatusLabels(text: String): String =
        text.replace(STATUS_LABEL_REGEX, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .removePrefix("por ")
            .trim()

    /**
     * Deduce la justificación a partir del texto del tipo o de los
     * códigos de `type` cuando iPasen no envía un campo booleano
     * específico.
     *
     * @param type Código o texto del tipo.
     * @param typeText Texto legible del tipo, si existe.
     * @return `true`, `false` o `null` si no se puede deducir.
     */
    private fun inferJustified(type: String, typeText: String): Boolean? {
        inferFromLabel(typeText)?.let { return it }
        return when (type.trim()) {
            "I" -> false
            "J" -> true
            "R" -> null
            else -> inferFromLabel(type)
        }
    }

    /**
     * Interpreta un texto de tipo o de `typetext`.
     *
     * @param text Texto de tipo.
     * @return `true`, `false` o `null` si no se puede deducir.
     */
    private fun inferFromLabel(text: String): Boolean? {
        val normalized = text.lowercase(Locale.ROOT)
        return when {
            normalized.isBlank() -> null

            normalized.contains("injustificad") ||
                normalized.contains("sin justificar") ||
                normalized.contains("no justificad") -> false

            normalized.contains("justificad") -> true
            else -> null
        }
    }

    /**
     * Devuelve los valores no nulos de las claves candidatas, en el
     * orden de preferencia de [keys].
     *
     * Se recorre la lista de candidatas (no las claves del JSON) para
     * que el orden sea determinista cuando el objeto trae varios alias
     * a la vez, como `type` y `typetext`.
     *
     * @receiver Objeto JSON.
     * @param keys Claves candidatas, en orden de preferencia.
     * @return Valores encontrados, sin nulos.
     */
    private fun JSONObject.candidateValues(keys: List<String>): List<Any> {
        val keyByNormalized = keys().asSequence().associateBy(::normalizeKey)
        return keys.mapNotNull { candidate ->
            val actualKey = keyByNormalized[normalizeKey(candidate)] ?: return@mapNotNull null
            opt(actualKey)?.takeIf { it != JSONObject.NULL }
        }
    }

    /**
     * Devuelve el primer texto no vacío entre varias claves.
     *
     * Si un alias viene vacío se sigue probando el siguiente.
     *
     * @receiver Objeto JSON.
     * @param keys Claves candidatas.
     * @return El texto o `null`.
     */
    private fun JSONObject.firstString(keys: List<String>): String? =
        candidateValues(keys).firstNotNullOfOrNull { value ->
            valueAsText(value)?.takeIf { text -> text.isNotBlank() }
        }

    /**
     * Interpreta un valor booleano de iPasen.
     *
     * Acepta booleanos, números y textos como `true`, `sí`, `1`,
     * `justificada`, `injustificada`, `I`, `J`, `false`, `no` o
     * `sin justificar`. Si un alias no se puede interpretar se prueba
     * con el siguiente.
     *
     * @receiver Objeto JSON.
     * @param keys Claves candidatas.
     * @return El booleano o `null` si no hay valor reconocible.
     */
    private fun JSONObject.firstBoolean(keys: List<String>): Boolean? =
        candidateValues(keys).firstNotNullOfOrNull(::valueAsBoolean)

    /**
     * Interpreta un número entero de iPasen.
     *
     * Si un alias no contiene un número se prueba con el siguiente.
     *
     * @receiver Objeto JSON.
     * @param keys Claves candidatas.
     * @return El número o `null`.
     */
    private fun JSONObject.firstInt(keys: List<String>): Int? =
        candidateValues(keys).firstNotNullOfOrNull { value ->
            when (value) {
                is Number -> value.toInt()
                else -> valueAsText(value)?.let { text ->
                    Regex("-?\\d+").find(text)?.value?.toIntOrNull()
                }
            }
        }

    /**
     * Interpreta un valor JSON como booleano.
     *
     * @param value Valor JSON.
     * @return El booleano, o `null` si no es reconocible.
     */
    private fun valueAsBoolean(value: Any?): Boolean? = when (value) {
        is Boolean -> value
        is Number -> value.toDouble() != 0.0
        else -> when (valueAsText(value)?.lowercase(Locale.ROOT)?.trim()) {
            "true", "1", "si", "sí", "yes", "justificada", "justificado", "j" -> true
            "false", "0", "no", "sin justificar", "no justificada", "no justificado",
            "injustificada", "injustificado", "i" -> false

            else -> null
        }
    }

    /**
     * Convierte un valor JSON escalar en texto.
     *
     * @param value Valor JSON.
     * @return El texto, o `null` para objetos y arrays.
     */
    private fun valueAsText(value: Any?): String? = when (value) {
        is String -> value
        is Number, is Boolean -> value.toString()
        else -> null
    }

    /**
     * Normaliza una clave para compararla sin depender del estilo.
     *
     * @param key Clave original.
     * @return La clave en minúsculas y sin guiones.
     */
    private fun normalizeKey(key: String): String =
        key.lowercase(Locale.ROOT)
            .replace("_", "")
            .replace("-", "")
            .trim()

    /** Profundidad máxima de anidamiento al buscar el array de faltas. */
    private const val MAX_NESTING_DEPTH = 3
}
