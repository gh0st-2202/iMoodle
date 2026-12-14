package onion.gh0st.iMoodle.domain.repository.forum

import onion.gh0st.iMoodle.domain.model.forum.ForumDiscussion
import onion.gh0st.iMoodle.domain.model.forum.ForumPost

/**
 * Contrato de acceso a los foros de Moodle.
 *
 * ## Qué es un foro
 *
 * En Moodle, un foro es una actividad de discusión. Se organiza en
 * dos niveles:
 *
 * - **Discusiones** (o "hilos"): cada conversación, con un título y
 *   un mensaje inicial.
 * - **Posts**: los mensajes individuales dentro de una discusión.
 *
 * La app muestra primero la lista de discusiones, y al pulsar una,
 * la lista de posts.
 *
 * ## Por qué no hay caché
 *
 * A diferencia de los cursos y las tareas, los foros no se cachean.
 * Los motivos:
 *
 * - Cambian con frecuencia (posts nuevos, respuestas, ediciones).
 * - Cachearlos mostraría contenido desactualizado.
 * - La consulta es relativamente ligera, así que no merece la pena
 *   el coste de sincronización.
 *
 * ## Quién la implementa
 *
 * - **Producción**: `MoodleForumRepository` (consulta siempre a la
 *   red).
 * - **Tests**: `FakeForumRepository` (devuelve datos controlados).
 *
 * ## Quién la consume
 *
 * - `GetForumDiscussions`.
 * - `GetDiscussionPosts`.
 * - `ForumViewModel`, `DiscussionViewModel`.
 */
interface ForumRepository {

    /**
     * Devuelve la lista de discusiones de un foro.
     *
     * ## Qué incluye
     *
     * Los datos básicos de cada discusión: título, autor, fecha y
     * número de respuestas. No incluye los posts individuales.
     *
     * ## Cuándo se llama
     *
     * Al abrir un foro.
     *
     * @param forumId ID del foro.
     * @return Lista de discusiones con datos básicos.
     */
    suspend fun getDiscussions(forumId: Int): List<ForumDiscussion>

    /**
     * Devuelve los posts de una discusión, ordenados por fecha
     * ascendente.
     *
     * ## Orden
     *
     * Los posts se devuelven ordenados de más antiguo a más reciente.
     * El primero es el mensaje inicial de la discusión; los
     * siguientes son las respuestas.
     *
     * ## Cuándo se llama
     *
     * Al abrir una discusión concreta.
     *
     * @param discussionId ID de la discusión.
     * @return Lista de posts ordenados.
     */
    suspend fun getPosts(discussionId: Int): List<ForumPost>

    /**
     * Comprueba si el alumno puede abrir una discusión nueva.
     *
     * ## Por qué se pregunta antes de mostrar el botón
     *
     * Algunos foros son de solo lectura o tienen las suscripciones
     * cerradas. Preguntarlo al abrir evita enseñar un botón que
     * Moodle rechazaría después.
     *
     * @param forumId ID del foro.
     * @return `true` si Moodle permite crear una discusión.
     */
    suspend fun canAddDiscussion(forumId: Int): Boolean

    /**
     * Abre una discusión nueva en un foro.
     *
     * @param forumId ID del foro.
     * @param subject Asunto del tema.
     * @param message Mensaje inicial, ya en HTML seguro.
     * @return ID de la discusión creada.
     */
    suspend fun addDiscussion(forumId: Int, subject: String, message: String): Int

    /**
     * Responde dentro de una discusión existente.
     *
     * ## Cómo se elige el mensaje padre
     *
     * Moodle pide el ID del post al que se responde. La app responde
     * siempre al mensaje inicial de la discusión (`parentPostId`), de
     * modo que todas las respuestas quedan al mismo nivel.
     *
     * @param parentPostId ID del post al que se responde.
     * @param subject Asunto de la respuesta.
     * @param message Cuerpo de la respuesta, ya en HTML seguro.
     * @return ID del post creado.
     */
    suspend fun addReply(parentPostId: Int, subject: String, message: String): Int

    /**
     * Edita un post propio (o uno que el usuario pueda moderar).
     *
     * ## Quién decide el permiso
     *
     * Moodle valida `mod/forum:editanypost` y la autoría. La app solo
     * llama a este método cuando el post trae `canEdit = true`.
     *
     * @param postId ID del post a editar.
     * @param subject Nuevo asunto.
     * @param message Nuevo cuerpo en HTML seguro.
     * @return `true` si Moodle confirma la edición.
     */
    suspend fun updatePost(postId: Int, subject: String, message: String): Boolean = false

    /**
     * Borra un post propio (o uno que el usuario pueda moderar).
     *
     * Si el post es el mensaje inicial, Moodle borra la discusión
     * completa.
     *
     * @param postId ID del post a borrar.
     * @return `true` si Moodle confirma el borrado.
     */
    suspend fun deletePost(postId: Int): Boolean = false

    /**
     * Suscribe o desuscribe al usuario de una discusión.
     *
     * @param forumId ID del foro.
     * @param discussionId ID de la discusión.
     * @param subscribed `true` para suscribirse, `false` para dejar de
     *   seguirla.
     * @return `true` si Moodle confirma el cambio.
     */
    suspend fun setSubscription(
        forumId: Int,
        discussionId: Int,
        subscribed: Boolean,
    ): Boolean = false

    /**
     * Marca una discusión como leída.
     *
     * ## Cuándo se llama
     *
     * Al abrir el detalle de la discusión, después de cargar los
     * posts. Moodle actualiza el seguimiento de lectura del usuario.
     *
     * @param discussionId ID de la discusión.
     */
    suspend fun markDiscussionRead(discussionId: Int) = Unit
}
