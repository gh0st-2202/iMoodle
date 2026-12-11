package onion.gh0st.iMoodle.ui.files

import android.content.Context
import onion.gh0st.iMoodle.domain.model.course.CourseFile
import onion.gh0st.iMoodle.ui.common.WebUrls
import onion.gh0st.iMoodle.ui.web.WebLinks

/**
 * Decide cómo abrir un archivo de Moodle según lo que el WebView puede
 * renderizar.
 *
 * ## Regla
 *
 * - **HTML, texto e imágenes** → [WebLinks.open] en
 *   `MoodleWebViewActivity`, con la sesión ya iniciada y
 *   `forcedownload=0`.
 * - **PDF, ZIP, DOCX, binarios…** → se delega en [onExternal], que
 *   descarga el archivo a la caché y lo abre con la app del sistema.
 *
 * ## Por qué no todo va al WebView
 *
 * Porque el WebView de Android no renderiza PDFs (se queda en blanco)
 * y mucho menos ZIPs o documentos de Office. Mandarlos ahí daría una
 * pantalla vacía; la app externa sí puede abrirlos.
 *
 * ## Por qué se centraliza aquí
 *
 * Porque el mismo comportamiento hace falta en el detalle del curso,
 * en la lista de archivos de una carpeta y en los adjuntos de una
 * tarea.
 */
object CourseFileOpener {

    /**
     * Abre [file] por la vía que corresponda.
     *
     * @param context Contexto desde el que se abre el WebView.
     * @param file Archivo pulsado.
     * @param onExternal Se invoca si el archivo no se puede renderizar
     *   en el WebView. La pantalla lo descarga y lo abre fuera.
     */
    fun open(
        context: Context,
        file: CourseFile,
        onExternal: (CourseFile) -> Unit,
    ) {
        if (file.isRenderableInWebView) {
            WebLinks.open(
                context = context,
                url = WebUrls.toInlineDisplayUrl(file.fileUrl),
                title = file.fileName,
            )
        } else {
            onExternal(file)
        }
    }
}
