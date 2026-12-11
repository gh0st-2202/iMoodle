package onion.gh0st.iMoodle.ui.files

import android.content.Context
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.domain.model.course.CourseFile

/**
 * Diálogo con las acciones disponibles para un archivo de Moodle.
 *
 * ## Qué ofrece
 *
 * - **Abrir archivo**: lo muestra en el `WebView` autenticado si su
 *   formato es renderizable (HTML, texto, imágenes…) o lo entrega a
 *   una app externa en caso contrario.
 * - **Descargar archivo**: lo guarda en el almacenamiento del
 *   dispositivo mediante `DownloadManager`.
 * - **Cancelar descarga**: cierra el diálogo sin hacer nada.
 *
 * ## Por qué existe
 *
 * Antes, pulsar un archivo abría o descargaba directamente según su
 * tipo. Ahora el usuario decide: puede querer conservar el archivo en
 * Descargas o abrirlo sin ocupar espacio permanente.
 */
object CourseFileActionDialog {

    /**
     * Muestra el diálogo de acciones.
     *
     * @param context Contexto para construir el diálogo.
     * @param file Archivo sobre el que se va a actuar.
     * @param onOpen Se ejecuta si el usuario pulsa "Abrir archivo".
     * @param onDownload Se ejecuta si el usuario pulsa "Descargar
     *   archivo".
     */
    fun show(
        context: Context,
        file: CourseFile,
        onOpen: () -> Unit,
        onDownload: () -> Unit,
    ) {
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.dialog_file_action_title)
            .setMessage(context.getString(R.string.dialog_file_action_message, file.fileName))
            .setPositiveButton(R.string.action_open_file) { _, _ -> onOpen() }
            .setNeutralButton(R.string.action_download_file) { _, _ -> onDownload() }
            .setNegativeButton(R.string.action_cancel_download, null)
            .show()
    }
}
