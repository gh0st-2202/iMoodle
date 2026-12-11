package onion.gh0st.iMoodle.domain.usecase.file

import onion.gh0st.iMoodle.core.runCatchingCancellable
import onion.gh0st.iMoodle.domain.model.course.CourseFile
import onion.gh0st.iMoodle.domain.model.course.CourseFileOpenException
import onion.gh0st.iMoodle.domain.repository.file.CourseFileCache
import onion.gh0st.iMoodle.domain.repository.file.ExternalFileOpener
import javax.inject.Inject

/**
 * Caso de uso: descargar un archivo de curso y abrirlo con una app
 * externa.
 *
 * ## Cuándo se usa
 *
 * Solo para archivos que el WebView no puede mostrar: PDF, ZIP,
 * documentos de Office, etc. Los HTML, el texto y las imágenes siguen
 * abriéndose en `MoodleWebViewActivity` sin pasar por aquí.
 *
 * ## Qué hace paso a paso
 *
 * 1. Descarga el archivo a la caché con [CourseFileCache].
 * 2. Si la descarga falla, devuelve
 *    [CourseFileOpenException.DownloadFailed].
 * 3. Entrega el fichero a [ExternalFileOpener], que lanza el `Intent`
 *    del sistema.
 * 4. Si no hay ninguna app compatible, devuelve
 *    [CourseFileOpenException.NoCompatibleApp].
 *
 * ## Por qué la descarga es silenciosa
 *
 * Cuando el usuario elige "Abrir archivo" para un PDF, ZIP o similar,
 * la app necesita una copia local para entregarla al visor externo. Esa
 * copia va a la caché temporal, no a `Descargas`, y se limpia sola. La
 * acción "Descargar archivo" es independiente y usa
 * `DownloadCourseFile` para guardar el archivo de forma permanente.
 *
 * @param fileCache Contrato que descarga el archivo.
 * @param fileOpener Contrato que lo abre con otra aplicación.
 */
class OpenCourseFileExternally @Inject constructor(
    private val fileCache: CourseFileCache,
    private val fileOpener: ExternalFileOpener,
) {

    /**
     * Descarga y abre [file].
     *
     * @param file Archivo pulsado por el usuario.
     * @return `Result.success` si se lanzó la app externa; el fallo
     *   correspondiente en caso contrario.
     */
    suspend operator fun invoke(file: CourseFile): Result<Unit> {
        val localFile = runCatchingCancellable {
            fileCache.download(file)
        }.getOrElse {
            return Result.failure(CourseFileOpenException.DownloadFailed)
        }

        return if (fileOpener.open(localFile, file.mimeType)) {
            Result.success(Unit)
        } else {
            Result.failure(CourseFileOpenException.NoCompatibleApp)
        }
    }
}
