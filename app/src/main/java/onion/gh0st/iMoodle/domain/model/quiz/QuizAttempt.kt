package onion.gh0st.iMoodle.domain.model.quiz

/**
 * Un intento del alumno sobre un cuestionario.
 *
 * ## Qué es un intento
 *
 * En Moodle, cada vez que el alumno empieza un cuestionario se crea un
 * **intento**. Guarda las respuestas, la página actual, el momento de
 * inicio y, cuando termina, la nota. Un cuestionario puede tener varios
 * intentos y solo uno puede estar `inprogress` a la vez.
 *
 * ## Estados habituales
 *
 * - `inprogress`: intento abierto, se puede continuar.
 * - `overdue`: se agotó el tiempo y Moodle solo permite entregarlo.
 * - `finished`: entregado y corregido (o pendiente de corrección manual).
 * - `abandoned`: descartado por el profesorado o por una nueva versión
 *   del cuestionario.
 *
 * @property id Identificador del intento.
 * @property quizId Identificador del cuestionario.
 * @property uniqueId Identificador de la sesión de preguntas
 *   (`questionusageid`). Moodle lo usa en los nombres de los campos del
 *   formulario (`q{uniqueId}:{slot}_…`).
 * @property attemptNumber Número de intento (1, 2, …).
 * @property state Estado (`inprogress`, `finished`, …).
 * @property currentPage Página actual del intento, empezando en `0`.
 * @property layout Distribución de preguntas por página, tal como la
 *   devuelve Moodle (`"1,2,0,3,4,0"`). Los `0` separan páginas.
 * @property timeStart Inicio del intento en segundos (epoch), o `null`.
 * @property timeFinish Fin del intento en segundos (epoch), o `null` si
 *   aún no ha terminado.
 * @property sumGrades Suma de las notas obtenidas, o `null` si todavía no
 *   hay calificación.
 * @property grade Nota final del intento, o `null` si Moodle no la envía.
 */
data class QuizAttempt(
    val id: Int,
    val quizId: Int,
    val uniqueId: Int,
    val attemptNumber: Int,
    val state: String,
    val currentPage: Int,
    val layout: String,
    val timeStart: Long?,
    val timeFinish: Long?,
    val sumGrades: Double?,
    val grade: Double?,
) {

    /** `true` si el intento sigue abierto y se puede continuar. */
    val isInProgress: Boolean
        get() = state == STATE_IN_PROGRESS

    /** `true` si se agotó el tiempo pero aún se puede entregar. */
    val isOverdue: Boolean
        get() = state == STATE_OVERDUE

    /** `true` si el intento se puede continuar o entregar. */
    val isOpen: Boolean
        get() = isInProgress || isOverdue

    /** `true` si el intento ya se ha entregado. */
    val isFinished: Boolean
        get() = state == STATE_FINISHED

    private companion object {
        const val STATE_IN_PROGRESS = "inprogress"
        const val STATE_OVERDUE = "overdue"
        const val STATE_FINISHED = "finished"
    }
}

/**
 * Una pregunta concreta dentro de un intento.
 *
 * El campo [html] es el formulario ya renderizado por Moodle: incluye
 * los controles de respuesta y los campos ocultos `:sequencecheck` y
 * `:flagged`. La app lo muestra en un `WebView` y recoge sus valores
 * para enviarlos de vuelta por la API.
 *
 * @property slot Número de posición de la pregunta en el cuestionario.
 * @property type Tipo de pregunta (`multichoice`, `truefalse`,
 *   `shortanswer`, `essay`, `match`…).
 * @property page Página a la que pertenece dentro del intento.
 * @property questionNumber Número visible de la pregunta, si Moodle lo
 *   informa.
 * @property html Formulario HTML completo de la pregunta.
 * @property flagged `true` si el alumno la marcó para revisarla.
 * @property state Estado interno de la pregunta en el motor de Moodle
 *   (`todo`, `complete`, `gradedright`…).
 * @property status Texto legible del estado («Sin responder aún»,
 *   «Correcta»…).
 * @property blockedByPrevious `true` si el comportamiento secuencial
 *   impide responderla todavía.
 * @property mark Nota obtenida, como texto. Vacío si aún no se ha
 *   corregido.
 * @property maxMark Nota máxima que puede obtener.
 * @property sequenceCheck Contador de secuencia que Moodle usa para
 *   detectar envíos desfasados.
 */
data class QuizQuestion(
    val slot: Int,
    val type: String,
    val page: Int,
    val questionNumber: String?,
    val html: String,
    val flagged: Boolean,
    val state: String?,
    val status: String?,
    val blockedByPrevious: Boolean,
    val mark: String?,
    val maxMark: Double?,
    val sequenceCheck: Int?,
)

/**
 * Una página de un intento en curso.
 *
 * `mod_quiz_get_attempt_data` devuelve las preguntas de una página y el
 * número de la siguiente. La app navega página a página para no cargar
 * todo el cuestionario de golpe y respetar el comportamiento de Moodle.
 *
 * @property attempt Estado actual del intento.
 * @property page Índice de esta página (`0` es la primera).
 * @property nextPage Índice de la siguiente página, o `-1` si esta es la
 *   última.
 * @property messages Avisos que Moodle muestra sobre el intento (por
 *   ejemplo, que se agotó el tiempo).
 * @property questions Preguntas de la página, en el orden de Moodle.
 */
data class QuizAttemptPage(
    val attempt: QuizAttempt,
    val page: Int,
    val nextPage: Int,
    val messages: List<String>,
    val questions: List<QuizQuestion>,
) {

    /** `true` si esta es la última página del intento. */
    val isLastPage: Boolean
        get() = nextPage < 0

    /**
     * Tipos de pregunta de esta página que la app no sabe recoger con
     * los controles HTML estándar.
     */
    val unsupportedQuestionTypes: List<String>
        get() = questions
            .map { it.type }
            .filterNot { QuizQuestionTypes.isNativelySupported(it) }
            .distinct()
}

/**
 * Resultado de revisar un intento finalizado.
 *
 * @property grade Nota final formateada por Moodle (por ejemplo,
 *   `"8.50"`).
 * @property attempt Datos del intento revisado.
 * @property additionalData Bloques adicionales de Moodle (por ejemplo,
 *   retroalimentación general).
 * @property questions Preguntas con la corrección y la
 *   retroalimentación ya renderizadas.
 */
data class QuizReview(
    val grade: String,
    val attempt: QuizAttempt,
    val additionalData: List<QuizReviewBlock>,
    val questions: List<QuizQuestion>,
)

/**
 * Un bloque adicional de la revisión de un intento.
 *
 * @property id Identificador del bloque (`feedback`, `legacy`…).
 * @property title Título visible.
 * @property content Contenido en HTML.
 */
data class QuizReviewBlock(
    val id: String,
    val title: String,
    val content: String,
)

/**
 * Detalle completo de un cuestionario para la pantalla de inicio.
 *
 * @property quiz Configuración del cuestionario.
 * @property attempts Intentos del alumno, del más antiguo al más reciente.
 * @property bestGrade Mejor nota consolidada, o `null` si aún no tiene.
 * @property feedback Retroalimentación global asociada a la mejor nota,
 *   o `null` si no hay.
 * @property access Permisos y reglas de acceso.
 */
data class QuizDetail(
    val quiz: Quiz,
    val attempts: List<QuizAttempt>,
    val bestGrade: Double?,
    val feedback: String?,
    val access: QuizAccess,
) {

    /** Intento abierto que se puede continuar, si lo hay. */
    val openAttempt: QuizAttempt?
        get() = attempts.lastOrNull { it.isOpen }

    /** Último intento entregado, usado para abrir la revisión. */
    val lastFinishedAttempt: QuizAttempt?
        get() = attempts.filter { it.isFinished }.maxByOrNull { it.attemptNumber }

    /** `true` si se ha alcanzado el máximo de intentos permitidos. */
    val hasExhaustedAttempts: Boolean
        get() = !quiz.hasUnlimitedAttempts &&
            attempts.count { it.isFinished } >= quiz.attemptsAllowed

    /** `true` si el cuestionario permite abrir un intento nuevo en este instante. */
    fun canStartNewAttempt(nowSeconds: Long = System.currentTimeMillis() / 1000L): Boolean {
        val notOpenYet = quiz.timeOpen != null && nowSeconds < quiz.timeOpen
        val alreadyClosed = quiz.timeClose != null && nowSeconds > quiz.timeClose
        return access.canAttempt &&
            access.preventNewAttemptReasons.isEmpty() &&
            !notOpenYet &&
            !alreadyClosed &&
            !hasExhaustedAttempts
    }

    /** `true` si el intento se puede realizar con las pantallas nativas. */
    val canAttemptNatively: Boolean
        get() = canStartNewAttempt() && quiz.supportsNativeAttempt
}

/**
 * Un par nombre/valor que Moodle espera en `data[]` al guardar o
 * procesar un intento.
 *
 * @property name Nombre del campo (`q1925:1_answer`,
 *   `q1925:1_:sequencecheck`…).
 * @property value Valor del campo.
 */
data class QuizAnswer(
    val name: String,
    val value: String,
)

/**
 * Reglas sobre los tipos de pregunta que la app puede manejar.
 *
 * ## Por qué hay una lista blanca
 *
 * Moodle renderiza cada tipo de pregunta con controles HTML distintos.
 * La app recoge los campos `input`, `select` y `textarea` del HTML y los
 * reenvía por la API. Eso funciona con los tipos cuyo formulario son
 * controles estándar (opciones, campos de texto, desplegables). Los
 * tipos que dependen de JavaScript propio (arrastrar y soltar, ordenar,
 * marcar sobre una imagen…) no se pueden reconstruir sin ese JS.
 *
 * Si una página contiene un tipo no soportado, la app no lo envía a
 * medias: avisa y ofrece continuar en el WebView autenticado de Moodle.
 */
object QuizQuestionTypes {

    /** Tipos cuyo formulario se puede recoger con controles HTML estándar. */
    private val NATIVE_TYPES = setOf(
        "multichoice",
        "truefalse",
        "shortanswer",
        "numerical",
        "match",
        "randomsamatch",
        "multianswer",
        "gapselect",
        "essay",
        "calculated",
        "calculatedsimple",
        "calculatedmulti",
        "description",
        "random",
    )

    /**
     * Comprueba si un tipo de pregunta se puede procesar de forma nativa.
     *
     * @param type Nombre del tipo de pregunta de Moodle.
     * @return `true` si el formulario usa controles HTML estándar.
     */
    fun isNativelySupported(type: String): Boolean = type in NATIVE_TYPES
}
