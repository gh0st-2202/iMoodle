package onion.gh0st.iMoodle.domain.model.quiz

/**
 * Configuración visible de un cuestionario de Moodle (`mod_quiz`).
 *
 * ## Qué representa
 *
 * Los datos que devuelve `mod_quiz_get_quizzes_by_courses` y que la app
 * necesita para decidir si el alumno puede realizar el intento de forma
 * nativa: fechas, tiempo límite, número de intentos, comportamiento de
 * las preguntas y nota máxima.
 *
 * ## Qué NO representa
 *
 * No contiene las preguntas ni las respuestas. Esas llegan aparte, en
 * [QuizAttemptPage] y [QuizReview], porque dependen del intento concreto
 * y de sus permisos de revisión.
 *
 * ## Quién lo usa
 *
 * - `MoodleQuizRepository` lo construye a partir del JSON de Moodle.
 * - `GetQuizDetail` lo combina con intentos, nota y permisos.
 * - `QuizDetailFragment` muestra su información.
 * - `QuizAttemptViewModel` lo usa para el temporizador y la navegación.
 *
 * @property id Identificador interno del cuestionario (`quiz.id`). No
 *   confundir con [cmId], que es el identificador del módulo en el curso.
 * @property courseId Identificador del curso al que pertenece.
 * @property cmId Identificador del módulo de curso (`coursemodule`).
 * @property name Nombre visible del cuestionario.
 * @property intro Introducción en HTML, tal como la escribe el profesor.
 * @property timeOpen Instante de apertura en segundos (epoch), o `null`
 *   si no tiene fecha de apertura.
 * @property timeClose Instante de cierre en segundos (epoch), o `null`
 *   si no tiene fecha de cierre.
 * @property timeLimit Tiempo límite en segundos. `0` significa que no
 *   hay límite.
 * @property attemptsAllowed Número de intentos permitidos. `0` significa
 *   intentos ilimitados.
 * @property preferredBehaviour Comportamiento de preguntas configurado
 *   (`deferredfeedback`, `immediatefeedback`, `interactive`…).
 * @property browserSecurity Restricción de navegador (`securewindow`,
 *   `safebrowser`…). Vacío o `null` significa sin restricción.
 * @property autosavePeriod Segundos entre autoguardados. `0` lo desactiva.
 * @property gradeMax Nota máxima del cuestionario según Moodle.
 * @property sumGrades Suma de las notas máximas de las preguntas.
 * @property decimalPoints Decimales con los que Moodle muestra las notas.
 * @property questionDecimalPoints Decimales de cada pregunta. `-1`
 *   significa usar [decimalPoints].
 * @property hasFeedback `true` si el cuestionario tiene retroalimentación
 *   global configurada.
 */
data class Quiz(
    val id: Int,
    val courseId: Int,
    val cmId: Int,
    val name: String,
    val intro: String,
    val timeOpen: Long?,
    val timeClose: Long?,
    val timeLimit: Int,
    val attemptsAllowed: Int,
    val preferredBehaviour: String?,
    val browserSecurity: String?,
    val autosavePeriod: Int,
    val gradeMax: Double,
    val sumGrades: Double,
    val decimalPoints: Int,
    val questionDecimalPoints: Int,
    val hasFeedback: Boolean,
) {

    /** `true` si el cuestionario no limita el número de intentos. */
    val hasUnlimitedAttempts: Boolean
        get() = attemptsAllowed == 0

    /** `true` si el cuestionario tiene un tiempo límite. */
    val hasTimeLimit: Boolean
        get() = timeLimit > 0

    /**
     * `true` si el intento nativo puede reproducir el comportamiento
     * configurado.
     *
     * ## Por qué se restringe
     *
     * `mod_quiz_get_attempt_data` devuelve el HTML de las preguntas, pero
     * no el JavaScript de los comportamientos interactivos de Moodle.
     * Los comportamientos diferidos (`deferredfeedback` y
     * `deferredcbm`) solo guardan respuestas y se corrigen al final, así
     * que se pueden procesar desde la app. Los interactivos
     * (`interactive`, `immediatefeedback`…) necesitan botones «Comprobar»
     * y ciclos de retroalimentación que Moodle resuelve en su propia
     * página.
     *
     * ## Seguridad del navegador
     *
     * Un cuestionario con `securewindow` o `safebrowser` exige que el
     * intento se realice en una ventana controlada por Moodle. La app
     * no puede garantizar esa restricción, así que se ofrece abrirlo en
     * el WebView autenticado.
     */
    val supportsNativeAttempt: Boolean
        get() = preferredBehaviour in NATIVE_BEHAVIOURS &&
            browserSecurity.isNullOrBlank()

    private companion object {
        /** Comportamientos cuyas respuestas solo se guardan para corregir al final. */
        val NATIVE_BEHAVIOURS = setOf("deferredfeedback", "deferredcbm")
    }
}

/**
 * Permisos de acceso del alumno a un cuestionario.
 *
 * Proviene de `mod_quiz_get_quiz_access_information`.
 *
 * @property canAttempt `true` si Moodle permite iniciar un intento ahora.
 * @property canReviewMyAttempts `true` si el alumno puede revisar sus
 *   intentos.
 * @property canManage `true` si el usuario puede gestionar el cuestionario
 *   (profesorado o administración).
 * @property canPreview `true` si puede hacer intentos de vista previa.
 * @property canViewReports `true` si puede consultar informes.
 * @property accessRules Descripciones de las reglas de acceso activas
 *   (contraseña, franja horaria, red permitida…).
 * @property preventNewAttemptReasons Motivos por los que Moodle bloquea
 *   un intento nuevo. Si la lista no está vacía, no se puede empezar.
 */
data class QuizAccess(
    val canAttempt: Boolean,
    val canReviewMyAttempts: Boolean,
    val canManage: Boolean,
    val canPreview: Boolean,
    val canViewReports: Boolean,
    val accessRules: List<String>,
    val preventNewAttemptReasons: List<String>,
) {

    /**
     * `true` si alguna regla de acceso menciona una contraseña.
     *
     * Moodle devuelve las reglas como texto ya traducido, así que no hay
     * un identificador estable que consultar. Se buscan las palabras que
     * usan las instalaciones en español e inglés. Si no se detecta, la
     * app sigue funcionando: `start_attempt` devolverá el error de
     * contraseña y se pedirá en ese momento.
     */
    val requiresPassword: Boolean
        get() = accessRules.any { rule ->
            val normalized = rule.lowercase()
            "contraseña" in normalized || "password" in normalized
        }
}
