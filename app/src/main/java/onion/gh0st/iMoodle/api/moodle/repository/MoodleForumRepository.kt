package onion.gh0st.iMoodle.api.moodle.repository

import onion.gh0st.iMoodle.api.moodle.auth.SessionApiProvider
import onion.gh0st.iMoodle.api.moodle.network.MoodleParams
import onion.gh0st.iMoodle.api.moodle.network.appendMoodleToken
import onion.gh0st.iMoodle.core.runCatchingCancellable
import onion.gh0st.iMoodle.data.local.dao.NoOpOfflineCacheDao
import onion.gh0st.iMoodle.data.local.dao.OfflineCacheDao
import onion.gh0st.iMoodle.data.local.entity.OfflineCacheEntity
import onion.gh0st.iMoodle.domain.model.forum.ForumAttachment
import onion.gh0st.iMoodle.domain.model.forum.ForumDiscussion
import onion.gh0st.iMoodle.domain.model.forum.ForumPost
import onion.gh0st.iMoodle.domain.repository.forum.ForumRepository
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementación real de [ForumRepository] sobre la API REST de
 * Moodle.
 *
 * ## Qué hace esta clase
 *
 * Es la encargada de hablar con Moodle para obtener la información de
 * los **foros** (el módulo `mod_forum`). Un foro tiene dos niveles:
 *
 * - **Discusiones** (`ForumDiscussion`): los "hilos" o temas abiertos.
 *   Cada uno tiene un título, un autor, una fecha y un número de
 *   respuestas.
 * - **Posts** (`ForumPost`): los mensajes dentro de una discusión.
 *   El primero es el mensaje inicial; los siguientes son respuestas.
 *
 * La app muestra primero la lista de discusiones de un foro, y al
 * pulsar una, la lista de posts de esa discusión.
 *
 * ## Caché offline
 *
 * Las discusiones y los posts se guardan en `offline_cache` como
 * respaldo. La red sigue siendo la fuente principal: si responde, se
 * usa y se actualiza la caché. La copia persistida solo se lee cuando
 * no hay red, para que el usuario pueda seguir consultando el foro y
 * no vea contenido desactualizado mientras tenga conexión.
 *
 * ## Suscripciones, lectura y edición
 *
 * - [setSubscription] sigue o deja de seguir una discusión.
 * - [markDiscussionRead] actualiza el seguimiento de lectura de
 *   Moodle al abrir un hilo.
 * - [updatePost] y [deletePost] permiten editar o borrar los mensajes
 *   para los que Moodle da permiso (`canEdit` / `canDelete`).
 *
 * Los adjuntos de los mensajes se leen y se muestran; la subida de
 * adjuntos nuevos se sigue haciendo desde Moodle en el WebView.
 *
 * ## Escritura
 *
 * Moodle interpreta el mensaje como HTML (`mod_forum_add_discussion`
 * solo acepta HTML). Por eso la capa de UI convierte antes el texto
 * plano con `HtmlUtils.plainTextToHtml`: escapa los caracteres
 * especiales y conserva los saltos de línea como `<br>`. Así un alumno
 * no puede inyectar etiquetas sin querer al escribir desde el móvil.
 *
 * @param sessionApi Fuente del cliente REST autenticado.
 * @param offlineCacheDao Caché persistente de discusiones y posts.
 */
@Singleton
class MoodleForumRepository @Inject constructor(
    private val sessionApi: SessionApiProvider,
    private val offlineCacheDao: OfflineCacheDao = NoOpOfflineCacheDao,
) : ForumRepository {

    /**
     * Lista de discusiones de un foro.
     *
     * ## Qué hace
     *
     * Hace una llamada a `mod_forum_get_forum_discussions` con el ID
     * del foro. Moodle devuelve un JSON con todas las discusiones y
     * sus datos básicos. Aquí se mapean a `ForumDiscussion`.
     *
     * ## Qué NO incluye
     *
     * Los posts de cada discusión. Eso se pide aparte con
     * [getPosts], solo cuando el usuario entra en una discusión.
     *
     * @param forumId ID del foro.
     * @return Lista de discusiones con datos básicos.
     */
    override suspend fun getDiscussions(forumId: Int): List<ForumDiscussion> {
        val cacheKey = discussionsCacheKey(forumId)
        val fetchedJson = runCatchingCancellable {
            val requestParams = MoodleParams().apply { put("forumid", forumId) }
            JSONObject(callRest("mod_forum_get_forum_discussions", requestParams))
        }.getOrNull()

        val fetchedDiscussions = fetchedJson?.optJSONArray("discussions")
        if (fetchedDiscussions != null) {
            val discussions = parseDiscussions(fetchedDiscussions)
            offlineCacheDao.put(
                OfflineCacheEntity(
                    cacheKey = cacheKey,
                    payload = fetchedJson.toString(),
                    updatedAt = System.currentTimeMillis(),
                ),
            )
            return discussions
        }

        val cachedPayload = offlineCacheDao.get(cacheKey)
        if (cachedPayload != null) {
            return runCatchingCancellable {
                parseDiscussions(JSONObject(cachedPayload).optJSONArray("discussions"))
            }.getOrDefault(emptyList())
        }
        return emptyList()
    }

    /**
     * Posts de una discusión, ordenados por fecha ascendente.
     *
     * ## Qué hace paso a paso
     *
     * 1. Pide los posts a `mod_forum_get_discussion_posts`, indicando
     *    que se ordenen por fecha de creación (`created`) en orden
     *    ascendente (`ASC`). Así el mensaje original queda primero y
     *    las respuestas después, como en cualquier foro.
     * 2. Comprueba que Moodle no haya devuelto un JSON de error.
     * 3. Mapea cada post a `ForumPost`.
     *
     * ## Manejo de errores
     *
     * - Si Moodle devuelve un error de negocio, se lanza
     *   `IllegalStateException` con el mensaje original.
     * - Los errores de red los gestiona el `MoodleApiClient`.
     *
     * @param discussionId ID de la discusión.
     * @return Lista de posts ordenados.
     * @throws IllegalStateException si Moodle devuelve un JSON de
     *   error.
     */
    override suspend fun getPosts(discussionId: Int): List<ForumPost> {
        val cacheKey = postsCacheKey(discussionId)
        val fetched = runCatchingCancellable { fetchPostsJson(discussionId) }
        val postsResponseJson = fetched.getOrElse { failure ->
            val cachedPayload = offlineCacheDao.get(cacheKey) ?: throw failure
            JSONObject(cachedPayload)
        }
        ensureNoMoodleError(postsResponseJson)
        val postsArray = postsResponseJson.optJSONArray("posts") ?: return emptyList()
        if (fetched.isSuccess) {
            offlineCacheDao.put(
                OfflineCacheEntity(
                    cacheKey = cacheKey,
                    payload = postsResponseJson.toString(),
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
        return parsePosts(postsArray)
    }

    /**
     * Comprueba si el alumno puede abrir una discusión nueva.
     *
     * ## Interpretación de la respuesta
     *
     * Moodle ha devuelto el permiso con dos nombres distintos según la
     * versión (`status` en unas, `canadddiscussion` en otras). Se
     * acepta cualquiera de los dos. Si la llamada falla (por ejemplo,
     * porque el centro no expone esta función), se devuelve `false` y
     * el botón no se muestra: es preferible a enseñar una acción que
     * luego no funciona.
     *
     * @param forumId ID del foro.
     * @return `true` si se puede crear una discusión.
     */
    override suspend fun canAddDiscussion(forumId: Int): Boolean {
        val requestParams = MoodleParams().apply { put("forumid", forumId) }
        return runCatchingCancellable {
            val responseJson = JSONObject(callRest("mod_forum_can_add_discussion", requestParams))
            responseJson.optBoolean("canadddiscussion", false) ||
                responseJson.optBoolean("status", false)
        }.getOrDefault(false)
    }

    /**
     * Abre una discusión nueva en un foro.
     *
     * @param forumId ID del foro.
     * @param subject Asunto del tema.
     * @param message Mensaje inicial, ya en HTML seguro.
     * @return ID de la discusión creada (`0` si Moodle no lo devuelve).
     */
    override suspend fun addDiscussion(forumId: Int, subject: String, message: String): Int {
        val requestParams = MoodleParams().apply {
            put("forumid", forumId)
            put("subject", subject)
            put("message", message)
        }
        val responseJson = JSONObject(
            callRestWithFormBody("mod_forum_add_discussion", requestParams),
        )
        return responseJson.optInt("discussionid", 0)
            .takeIf { discussionId -> discussionId > 0 }
            ?: responseJson.optJSONObject("discussion")?.optInt("id", 0)
            ?: 0
    }

    /**
     * Responde dentro de una discusión existente.
     *
     * @param parentPostId ID del post al que se responde.
     * @param subject Asunto de la respuesta.
     * @param message Cuerpo de la respuesta, ya en HTML seguro.
     * @return ID del post creado (`0` si Moodle no lo devuelve).
     */
    override suspend fun addReply(parentPostId: Int, subject: String, message: String): Int {
        val requestParams = MoodleParams().apply {
            put("postid", parentPostId)
            put("subject", subject)
            put("message", message)
        }
        val responseJson = JSONObject(
            callRestWithFormBody("mod_forum_add_discussion_post", requestParams),
        )
        return responseJson.optInt("postid", 0)
    }

    /**
     * Edita un post con `mod_forum_update_discussion_post`.
     *
     * @param postId ID del post.
     * @param subject Nuevo asunto.
     * @param message Nuevo cuerpo en HTML seguro.
     * @return `true` si Moodle confirma la edición.
     */
    override suspend fun updatePost(postId: Int, subject: String, message: String): Boolean {
        val requestParams = MoodleParams().apply {
            put("postid", postId)
            put("subject", subject)
            put("message", message)
        }
        val responseJson = JSONObject(
            callRestWithFormBody("mod_forum_update_discussion_post", requestParams),
        )
        return responseJson.optBoolean("status", false)
    }

    /**
     * Borra un post con `mod_forum_delete_post`.
     *
     * @param postId ID del post.
     * @return `true` si Moodle confirma el borrado.
     */
    override suspend fun deletePost(postId: Int): Boolean {
        val requestParams = MoodleParams().apply { put("postid", postId) }
        val responseJson = JSONObject(
            callRestWithFormBody("mod_forum_delete_post", requestParams),
        )
        return responseJson.optBoolean("status", false)
    }

    /**
     * Cambia la suscripción a una discusión.
     *
     * @param forumId ID del foro.
     * @param discussionId ID de la discusión.
     * @param subscribed Estado deseado.
     * @return `true` si la llamada termina sin error.
     */
    override suspend fun setSubscription(
        forumId: Int,
        discussionId: Int,
        subscribed: Boolean,
    ): Boolean = runCatchingCancellable {
        val requestParams = MoodleParams().apply {
            put("forumid", forumId)
            put("discussionid", discussionId)
            put("targetstate", subscribed)
        }
        callRestWithFormBody("mod_forum_set_subscription_state", requestParams)
        true
    }.getOrDefault(false)

    /**
     * Marca una discusión como leída.
     *
     * ## Manejo de errores
     *
     * Un fallo aquí no debe impedir leer el foro: se ignora y se deja
     * que el contador de no leídos se actualice en la próxima carga.
     *
     * @param discussionId ID de la discusión.
     */
    override suspend fun markDiscussionRead(discussionId: Int) {
        runCatchingCancellable {
            val requestParams = MoodleParams().apply { put("discussionid", discussionId) }
            callRestWithFormBody("mod_forum_view_forum_discussion", requestParams)
        }
    }

    // --- Obtención de datos de red ---

    /**
     * Descarga los posts de una discusión.
     *
     * @param discussionId ID de la discusión.
     * @return `JSONObject` con el array `posts[]`.
     */
    private suspend fun fetchPostsJson(discussionId: Int): JSONObject {
        val requestParams = MoodleParams().apply {
            put("discussionid", discussionId)
            put("sortby", "created")
            put("sortdirection", "ASC")
        }
        return JSONObject(callRest("mod_forum_get_discussion_posts", requestParams))
    }

    /**
     * Lanza una excepción si el JSON es un error de Moodle.
     *
     * @param postsResponseJson Respuesta de Moodle.
     * @throws IllegalStateException si el JSON contiene una clave
     *   `exception`.
     */
    private fun ensureNoMoodleError(postsResponseJson: JSONObject) {
        if (!postsResponseJson.has("exception")) return
        val errorMessage = postsResponseJson.optString("message", "Error desconocido")
        throw IllegalStateException(errorMessage)
    }

    /**
     * Convierte un `JSONObject` de discusión en `ForumDiscussion`.
     *
     * @param discussionJson `JSONObject` de una discusión.
     * @return Discusión de dominio.
     */
    private fun parseDiscussion(discussionJson: JSONObject) = ForumDiscussion(
        id = discussionJson.optInt("discussion"),
        name = discussionJson.optString("name"),
        message = discussionJson.optString("message"),
        author = discussionJson.optString("userfullname"),
        created = discussionJson.optLong("created"),
        numReplies = discussionJson.optInt("numreplies"),
        unreadCount = discussionJson.optInt("numunread", 0),
        isSubscribed = discussionJson.optBoolean("subscription", false) ||
            discussionJson.optBoolean("issubscribed", false),
    )

    /**
     * Interpreta el array de discusiones.
     *
     * @param discussionsArray Array `discussions`, o `null`.
     * @return Lista de discusiones (vacía si no hay array).
     */
    private fun parseDiscussions(discussionsArray: JSONArray?): List<ForumDiscussion> {
        if (discussionsArray == null) return emptyList()
        return (0 until discussionsArray.length()).map { discussionIndex ->
            parseDiscussion(discussionsArray.getJSONObject(discussionIndex))
        }
    }

    /**
     * Convierte un array de posts en una lista de dominio.
     *
     * @param postsArray Array de posts.
     * @return Lista de posts de dominio.
     */
    private fun parsePosts(postsArray: JSONArray): List<ForumPost> =
        (0 until postsArray.length()).map { postIndex ->
            parsePost(postsArray.getJSONObject(postIndex))
        }

    /**
     * Convierte un `JSONObject` de post en `ForumPost`.
     *
     * @param postJson `JSONObject` de un post.
     * @return Post de dominio.
     */
    private fun parsePost(postJson: JSONObject): ForumPost {
        val capabilitiesJson = postJson.optJSONObject("capabilities")
        val modifiedAt = postJson.optLong("timemodified", 0L).takeIf { it > 0 }
        return ForumPost(
            id = postJson.optInt("id"),
            subject = postJson.optString("subject"),
            message = postJson.optString("message"),
            author = resolveAuthor(postJson),
            created = resolveCreatedAt(postJson),
            isReply = postJson.optInt("parentid", 0) > 0,
            authorId = postJson.optJSONObject("author")?.optInt("id", 0)?.takeIf { it > 0 },
            attachments = parseAttachments(postJson.optJSONArray("attachments")),
            isUnread = postJson.optBoolean("unread", false) ||
                (postJson.has("postread") && !postJson.optBoolean("postread", true)),
            isDeleted = postJson.optBoolean("isdeleted", false),
            canEdit = capabilitiesJson?.optBoolean("edit", false) ?: false,
            canDelete = capabilitiesJson?.optBoolean("delete", false) ?: false,
            modified = modifiedAt,
        )
    }

    /**
     * Interpreta los adjuntos de un post.
     *
     * @param attachmentsArray Array `attachments`, o `null`.
     * @return Lista de adjuntos con la URL autenticada.
     */
    private fun parseAttachments(attachmentsArray: JSONArray?): List<ForumAttachment> {
        if (attachmentsArray == null) return emptyList()
        val auth = currentAuth()
        return (0 until attachmentsArray.length()).mapNotNull { attachmentIndex ->
            val attachmentJson = attachmentsArray.optJSONObject(attachmentIndex) ?: return@mapNotNull null
            val rawUrl = attachmentJson.optString("fileurl", "")
            if (rawUrl.isEmpty()) return@mapNotNull null
            val fileUrl = auth?.let { (token, host) -> rawUrl.appendMoodleToken(token, host) }
                ?: rawUrl
            ForumAttachment(
                fileName = attachmentJson.optString("filename"),
                fileUrl = fileUrl,
                mimeType = attachmentJson.optString("mimetype", "").takeIf { it.isNotEmpty() },
                fileSize = attachmentJson.optLong("filesize", 0).takeIf { it > 0 },
            )
        }
    }

    /**
     * Devuelve el token y el host de la sesión activa.
     *
     * @return Par `(token, host)`, o `null` si no hay sesión.
     */
    private fun currentAuth(): Pair<String, String>? {
        val api = runCatching { sessionApi.requireApi() }.getOrNull() ?: return null
        return api.token.value to api.config.moodleHost
    }

    /**
     * Clave de caché de las discusiones de un foro.
     *
     * @param forumId ID del foro.
     * @return Clave única en `offline_cache`.
     */
    private fun discussionsCacheKey(forumId: Int): String = "forum_discussions:$forumId"

    /**
     * Clave de caché de los posts de una discusión.
     *
     * @param discussionId ID de la discusión.
     * @return Clave única en `offline_cache`.
     */
    private fun postsCacheKey(discussionId: Int): String = "forum_posts:$discussionId"

    /**
     * Resuelve el nombre del autor de un post.
     *
     * ## Por qué hay dos formas
     *
     * Moodle puede devolver el autor en dos sitios distintos según la
     * versión:
     *
     * - `author.fullname` en versiones recientes.
     * - `userfullname` en versiones antiguas.
     *
     * Se prefiere el primero y se cae al segundo si no está.
     *
     * @param postJson `JSONObject` del post.
     * @return Nombre del autor, o `"Usuario desconocido"` si no hay.
     */
    private fun resolveAuthor(postJson: JSONObject): String =
        postJson.optJSONObject("author")?.optString("fullname")
            ?: postJson.optString("userfullname")
            ?: "Usuario desconocido"

    /**
     * Resuelve la fecha de creación de un post.
     *
     * ## Por qué hay dos formas
     *
     * Moodle usa `timecreated` en versiones recientes y `created` en
     * versiones antiguas. Se prefiere el primero.
     *
     * @param postJson `JSONObject` del post.
     * @return Timestamp en **segundos**, o `0` si no está.
     */
    private fun resolveCreatedAt(postJson: JSONObject): Long {
        val primaryCreatedAt = postJson.optLong("timecreated", 0L)
        return if (primaryCreatedAt > 0) primaryCreatedAt
        else postJson.optLong("created", 0L)
    }

    /**
     * Ejecuta una función REST contra el cliente autenticado.
     *
     * @param function Nombre de la función de Moodle.
     * @param params Parámetros ya montados.
     * @return Cuerpo JSON de la respuesta.
     * @throws IllegalStateException si no hay sesión activa.
     */
    private suspend fun callRest(function: String, params: MoodleParams): String =
        sessionApi.requireApi().callREST(function, params)

    /**
     * Ejecuta una función REST de escritura enviando los parámetros en
     * el cuerpo del `POST`.
     *
     * Se usa para los mensajes del foro porque pueden ser largos: en la
     * URL superarían el límite de algunos servidores y Moodle
     * respondería con un error de petición.
     *
     * @param function Nombre de la función de Moodle.
     * @param params Parámetros ya montados.
     * @return Cuerpo JSON de la respuesta.
     * @throws IllegalStateException si no hay sesión activa.
     */
    private suspend fun callRestWithFormBody(function: String, params: MoodleParams): String =
        sessionApi.requireApi().callRESTWithFormBody(function, params.build())
}
