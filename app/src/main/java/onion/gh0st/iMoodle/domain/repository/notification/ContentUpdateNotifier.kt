package onion.gh0st.iMoodle.domain.repository.notification

/**
 * Contrato para avisar al usuario de contenido nuevo detectado en
 * segundo plano.
 *
 * ## Por qué es una interfaz
 *
 * `BackgroundSync` vive en el dominio y no debe saber cómo se pinta
 * una notificación de Android. Con esta interfaz, el caso de uso
 * expresa la intención ("hay notas nuevas") y la capa de
 * notificaciones decide el canal, el icono y el texto.
 *
 * Además, permite probar `BackgroundSync` con un doble que solo
 * apunta qué avisos se habrían mostrado.
 *
 * ## Quién la implementa
 *
 * `AndroidContentUpdateNotifier`.
 */
interface ContentUpdateNotifier {

    /**
     * Avisa de que han cambiado las notas de un curso.
     *
     * @param courseId ID del curso.
     * @param courseName Nombre visible del curso.
     */
    fun notifyNewGrades(courseId: Int, courseName: String)

    /**
     * Avisa de una respuesta nueva en una discusión.
     *
     * @param discussionId ID de la discusión.
     * @param courseName Nombre visible del curso.
     * @param discussionName Asunto de la discusión.
     */
    fun notifyForumReply(discussionId: Int, courseName: String, discussionName: String)

    /**
     * Avisa de que hay conversaciones privadas sin leer.
     *
     * @param count Número de conversaciones sin leer.
     */
    fun notifyUnreadMessages(count: Int)

    /**
     * Avisa de que un profesor ha publicado una tarea nueva.
     *
     * @param courseId ID del curso al que pertenece la tarea.
     * @param assignmentId ID de la tarea.
     * @param courseName Nombre visible del curso.
     * @param assignmentName Nombre de la tarea.
     */
    fun notifyNewAssignment(
        courseId: Int,
        assignmentId: Int,
        courseName: String,
        assignmentName: String,
    )
}
