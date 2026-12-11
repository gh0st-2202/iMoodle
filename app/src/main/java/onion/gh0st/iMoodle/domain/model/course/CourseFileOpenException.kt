package onion.gh0st.iMoodle.domain.model.course

/**
 * Motivos por los que no se pudo abrir un archivo de curso fuera del
 * WebView.
 *
 * ## Cuándo se usa
 *
 * Solo para formatos que el WebView no puede renderizar (PDF, ZIP,
 * DOCX…). El flujo es: descargar el archivo a la caché y entregarlo a
 * una app externa. Este error distingue si falló la descarga o si el
 * dispositivo no tiene ninguna app capaz de abrirlo.
 */
sealed class CourseFileOpenException(message: String) : Exception(message) {

    /** No se pudo descargar el archivo a la caché. */
    data object DownloadFailed : CourseFileOpenException(
        "No se pudo descargar el archivo",
    )

    /** El sistema no tiene ninguna aplicación para este tipo de archivo. */
    data object NoCompatibleApp : CourseFileOpenException(
        "No hay ninguna aplicación compatible",
    )
}
