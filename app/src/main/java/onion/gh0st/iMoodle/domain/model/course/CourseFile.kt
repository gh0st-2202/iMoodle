package onion.gh0st.iMoodle.domain.model.course

import java.util.Locale

/**
 * Archivo descargable de un curso de Moodle.
 *
 * ## Qué es esto
 *
 * Representa cualquier archivo que el alumno puede descargar desde un
 * curso: apuntes, plantillas, PDFs, presentaciones, etc. Aparece
 * asociado a:
 *
 * - **Módulos de tipo `resource`** (un PDF suelto).
 * - **Módulos de tipo `folder`** (una carpeta con varios archivos).
 * - **Módulos de tipo `assign`** (adjuntos del enunciado de una
 *   tarea).
 *
 * ## Sobre la URL de descarga
 *
 * El campo `fileUrl` **ya lleva** el token de Moodle incorporado
 * cuando apunta al propio Moodle. La app lo usa tanto para abrir el
 * archivo en el WebView como para descargarlo a la caché antes de
 * entregarlo a otra aplicación.
 *
 * El token se añade en el repositorio con `appendMoodleToken`, que
 * además se asegura de no añadirlo si la URL apunta a otro host (por
 * seguridad: no queremos regalar el token a un servidor externo).
 *
 * ## Sobre el nombre del archivo
 *
 * El nombre (`fileName`) viene del servidor y **no es de fiar**:
 * podría contener caracteres inválidos para el sistema de archivos
 * de Android (como `/` o `:`), o incluso intentos de path traversal
 * (como `../../etc/passwd`). Por eso, antes de usarlo como ruta en
 * la caché, la capa de datos lo sanea con `FileNames.sanitize`.
 *
 * @property fileName Nombre del archivo tal cual lo envía Moodle.
 *   Puede contener caracteres no seguros para el sistema de archivos.
 * @property fileUrl URL absoluta de descarga. Lleva token si apunta
 *   al propio Moodle.
 * @property fileSize Tamaño en bytes. `0` si Moodle no lo informa.
 * @property mimeType Tipo MIME del archivo (`"application/pdf"`,
 *   `"image/jpeg"`, etc.), o `null` si no se conoce.
 * @property timeModified Última modificación en **segundos**. `0` si
 *   no está informada.
 * @property filePath Ruta relativa del archivo dentro del módulo
 *   (`"/"`, `"/tema 1/"`…). Moodle la usa, sobre todo, en los módulos
 *   de tipo carpeta para conservar sus subcarpetas. Por defecto es
 *   `"/"`, que significa "en la raíz del módulo".
 */
data class CourseFile(
    val fileName: String,
    val fileUrl: String,
    val fileSize: Long,
    val mimeType: String?,
    val timeModified: Long,
    val filePath: String = "/",
) {

    /**
     * `true` si el archivo es una página HTML.
     *
     * ## Para qué sirve
     *
     * Moodle puede subir un recurso como `.html` (por ejemplo, unos
     * apuntes interactivos). Lo natural es abrirlo en el WebView
     * autenticado y leerlo ahí.
     *
     * ## Cómo se decide
     *
     * Se comprueba primero el MIME (`text/html` o
     * `application/xhtml+xml`, ignorando parámetros como
     * `; charset=UTF-8`) y, si no viene informado o no es fiable, la
     * extensión del nombre. Así funciona aunque Moodle envíe
     * `application/octet-stream`.
     */
    val isHtml: Boolean
        get() {
            val normalizedMime = normalizedMimeType()
            if (normalizedMime == "text/html" || normalizedMime == "application/xhtml+xml") {
                return true
            }
            val normalizedName = fileName.trim().lowercase(Locale.ROOT)
            return normalizedName.endsWith(".html") ||
                normalizedName.endsWith(".htm") ||
                normalizedName.endsWith(".xhtml")
        }

    /**
     * `true` si el WebView de Android puede mostrar el archivo tal cual.
     *
     * ## Qué se considera "renderizable"
     *
     * HTML, texto plano (MIME `text/…`), imágenes (`image/…`), XML y
     * JSON. El WebView pinta esos formatos de forma nativa.
     *
     * ## Qué queda fuera
     *
     * PDF, ZIP, documentos de Office y cualquier binario: el WebView
     * no los renderiza (un PDF se queda en blanco). Para esos casos la
     * pantalla descarga el archivo a la caché y lo entrega a una app
     * externa mediante `FileProvider`.
     *
     * ## Cómo se decide
     *
     * Primero por MIME (ignorando parámetros) y, si no es fiable, por
     * la extensión. Un `.pdf` nunca es renderizable, aunque Moodle lo
     * marque como `application/octet-stream`.
     */
    val isRenderableInWebView: Boolean
        get() {
            if (isHtml) return true

            val normalizedMime = normalizedMimeType()
            if (normalizedMime != null) {
                if (normalizedMime.startsWith("text/") ||
                    normalizedMime.startsWith("image/") ||
                    normalizedMime == "application/xml" ||
                    normalizedMime == "application/json"
                ) {
                    return true
                }
            }

            val extension = fileName.trim()
                .lowercase(Locale.ROOT)
                .substringAfterLast('.', missingDelimiterValue = "")
            return extension in RENDERABLE_EXTENSIONS
        }

    /**
     * Devuelve el MIME sin parámetros (`; charset=…`) y en minúsculas.
     *
     * @return MIME normalizado, o `null` si no está informado.
     */
    private fun normalizedMimeType(): String? = mimeType
        ?.substringBefore(';')
        ?.trim()
        ?.lowercase(Locale.ROOT)
        ?.takeIf { it.isNotEmpty() }

    private companion object {

        /**
         * Extensiones que el WebView puede pintar aunque Moodle no
         * mande un MIME fiable.
         */
        val RENDERABLE_EXTENSIONS = setOf(
            "txt", "log", "csv", "md", "json", "xml",
            "png", "jpg", "jpeg", "gif", "webp", "bmp", "svg", "ico",
        )
    }
}
