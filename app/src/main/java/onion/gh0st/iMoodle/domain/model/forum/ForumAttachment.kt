package onion.gh0st.iMoodle.domain.model.forum

/**
 * Archivo adjunto a un mensaje de foro.
 *
 * ## Qué es
 *
 * Moodle permite adjuntar archivos a los mensajes de un foro. La API
 * `mod_forum_get_discussion_posts` devuelve, para cada post, un array
 * `attachments` con los metadatos y la URL de descarga de cada uno.
 *
 * ## Sobre la URL
 *
 * La URL es una `pluginfile.php` autenticada: el `wstoken` ya viene
 * añadido por el repositorio al interpretar la respuesta. Se abre en
 * el WebView autenticado o con la app externa según el tipo de
 * archivo.
 *
 * @property fileName Nombre visible del archivo.
 * @property fileUrl URL de descarga con token.
 * @property mimeType Tipo MIME, o `null` si Moodle no lo informa.
 * @property fileSize Tamaño en bytes, o `null` si no se conoce.
 */
data class ForumAttachment(
    val fileName: String,
    val fileUrl: String,
    val mimeType: String? = null,
    val fileSize: Long? = null,
)
