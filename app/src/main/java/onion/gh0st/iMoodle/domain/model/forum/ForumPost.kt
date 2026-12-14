package onion.gh0st.iMoodle.domain.model.forum

/**
 * Un mensaje dentro de una discusión de foro de Moodle.
 *
 * ## Qué es un post
 *
 * Es un mensaje individual dentro de una discusión. El primero es el
 * mensaje inicial (el que abre el hilo), y los siguientes son
 * respuestas a él o a otros mensajes.
 *
 * ## Sobre el campo `isReply`
 *
 * Moodle distingue entre "mensaje inicial" y "respuesta" usando el
 * `parentid`. Si el `parentid` es 0, es el mensaje inicial; si es
 * distinto de 0, es una respuesta (y el `parentid` indica a qué
 * mensaje responde).
 *
 * La app simplifica esto: solo distingue entre "mensaje inicial"
 * (`isReply = false`) y "respuesta" (`isReply = true`). No muestra la
 * jerarquía de respuestas: las ordena por fecha, como una
 * conversación lineal. Es suficiente para un foro de consulta. Esta
 * decisión está documentada a propósito: la jerarquía real se pierde
 * en favor de una lectura simple en pantallas pequeñas.
 *
 * ## Sobre los permisos
 *
 * `canEdit` y `canDelete` vienen de `capabilities` en la respuesta de
 * Moodle. No se calculan en la app: el servidor es la autoridad. Si
 * Moodle no los devuelve, se asume `false` y no se muestran las
 * acciones.
 *
 * ## Sobre los adjuntos
 *
 * `attachments` contiene los archivos subidos junto al mensaje
 * (distintos de las imágenes incrustadas en el HTML). La UI los
 * muestra como una lista de enlaces.
 *
 * @property id ID interno del post en Moodle.
 * @property subject Asunto visible del mensaje.
 * @property message Cuerpo del mensaje, en HTML tal cual lo envía
 *   Moodle, con etiquetas y entidades. La UI lo renderiza con
 *   `HtmlUtils.renderHtml` para preservar los enlaces y el formato.
 * @property author Nombre completo del autor del post.
 * @property created Fecha de publicación en **segundos** (epoch). Si
 *   Moodle no la informa, vale `0`.
 * @property isReply `true` si el post responde a otro mensaje (tiene
 *   `parentid > 0`), `false` si es el mensaje inicial del hilo.
 * @property authorId ID del autor, o `null` si Moodle no lo informa.
 * @property attachments Archivos adjuntos al mensaje.
 * @property isUnread `true` si el post no se ha leído todavía.
 * @property isDeleted `true` si el post fue borrado (Moodle puede
 *   conservar el hueco en el hilo).
 * @property canEdit `true` si el usuario actual puede editarlo.
 * @property canDelete `true` si el usuario actual puede borrarlo.
 * @property modified Fecha de la última edición en **segundos**, o
 *   `null` si nunca se ha editado.
 */
data class ForumPost(
    val id: Int,
    val subject: String,
    val message: String,
    val author: String,
    val created: Long,
    val isReply: Boolean,
    val authorId: Int? = null,
    val attachments: List<ForumAttachment> = emptyList(),
    val isUnread: Boolean = false,
    val isDeleted: Boolean = false,
    val canEdit: Boolean = false,
    val canDelete: Boolean = false,
    val modified: Long? = null,
)
