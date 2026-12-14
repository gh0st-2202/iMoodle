package onion.gh0st.iMoodle.ui.common

/**
 * Nombres de los argumentos que se pasan a los fragmentos de detalle.
 *
 * ## Por qué existe
 *
 * Un fragmento recibe sus datos en un `Bundle` identificados por un nombre
 * (`"COURSE_ID"`, `"FORUM_ID"`…). Ese mismo nombre se escribe en
 * `newInstance(...)` y se lee después en el fragmento y en su
 * `ViewModel` (a través de `SavedStateHandle`). Con el texto repetido a
 * mano, un error tipográfico en un solo sitio hace que el dato llegue
 * como `0` sin que el compilador avise. Con estas constantes, el
 * compilador sí lo detecta.
 *
 * Los valores son exactamente los textos que ya se usaban, de modo que
 * los `SavedStateHandle` de los tests siguen funcionando.
 */
internal object FragmentArgs {

    /** Identificador del curso. */
    const val COURSE_ID = "COURSE_ID"

    /** Identificador de instancia de un módulo (page, book…). */
    const val MODULE_INSTANCE_ID = "MODULE_INSTANCE_ID"

    /** Nombre del curso (se muestra en la barra superior). */
    const val COURSE_NAME = "COURSE_NAME"

    /** Identificador del módulo del curso (`cmid`). */
    const val MODULE_ID = "MODULE_ID"

    /** Nombre del módulo. */
    const val MODULE_NAME = "MODULE_NAME"

    /** Descripción del módulo (HTML). */
    const val MODULE_DESCRIPTION = "MODULE_DESCRIPTION"

    /** URL del módulo (para cuestionarios y otros enlaces). */
    const val MODULE_URL = "MODULE_URL"

    /** Identificador de un intento de cuestionario. */
    const val ATTEMPT_ID = "ATTEMPT_ID"

    /** Identificador interno de un cuestionario (`quiz.id`). */
    const val QUIZ_ID = "QUIZ_ID"

    /** Tiempo límite del cuestionario en segundos (`0` = sin límite). */
    const val QUIZ_TIME_LIMIT = "QUIZ_TIME_LIMIT"

    /** Segundos entre autoguardados del intento (`0` = desactivado). */
    const val QUIZ_AUTOSAVE_PERIOD = "QUIZ_AUTOSAVE_PERIOD"

    /** Página por la que se reanuda el intento. */
    const val QUIZ_INITIAL_PAGE = "QUIZ_INITIAL_PAGE"

    /** Nota máxima del cuestionario, para formatear la revisión. */
    const val QUIZ_MAX_GRADE = "QUIZ_MAX_GRADE"

    /** Identificador del foro. */
    const val FORUM_ID = "FORUM_ID"

    /** Nombre del foro. */
    const val FORUM_NAME = "FORUM_NAME"

    /** Identificador de la discusión de un foro. */
    const val DISCUSSION_ID = "DISCUSSION_ID"

    /** Nombre (asunto) de la discusión. */
    const val DISCUSSION_NAME = "DISCUSSION_NAME"

    /** Indica si el usuario sigue la discusión al abrirla. */
    const val DISCUSSION_SUBSCRIBED = "DISCUSSION_SUBSCRIBED"

    /** Identificador de la tarea (su `id` de instancia en Moodle). */
    const val ASSIGNMENT_ID = "ASSIGNMENT_ID"

    /** Identificador de la instancia del glosario. */
    const val GLOSSARY_ID = "GLOSSARY_ID"

    /** Identificador de la instancia de la wiki. */
    const val WIKI_ID = "WIKI_ID"

    /** Identificador de una página de wiki. */
    const val WIKI_PAGE_ID = "WIKI_PAGE_ID"

    /** Título de una página de wiki (se muestra mientras carga). */
    const val WIKI_PAGE_TITLE = "WIKI_PAGE_TITLE"
}
