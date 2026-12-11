package onion.gh0st.iMoodle.domain.usecase.file

import onion.gh0st.iMoodle.domain.model.course.CourseFile
import onion.gh0st.iMoodle.domain.model.file.FileDownloadException
import onion.gh0st.iMoodle.domain.repository.file.FileDownloader
import onion.gh0st.iMoodle.domain.usecase.session.ObserveSession
import javax.inject.Inject

/**
 * Caso de uso: descargar un archivo de un curso al almacenamiento del
 * dispositivo.
 *
 * ## Qué comprueba antes de descargar
 *
 * Que haya una sesión activa. La URL del archivo lleva el token de
 * Moodle, y ese token solo tiene sentido mientras la sesión exista:
 * descargar sin sesión acabaría en un 401 y en un archivo vacío. Por
 * eso esta regla vive en el dominio y no en cada Fragment.
 *
 * ## Dónde acaba el trabajo
 *
 * En [FileDownloader], implementado en `data/files/` con el
 * `DownloadManager` del sistema. El dominio no conoce Android.
 *
 * ## Cuándo se llama
 *
 * Cuando el usuario elige "Descargar archivo" en el diálogo de
 * acciones de un archivo. La apertura en el WebView o en una app
 * externa es otro flujo distinto.
 *
 * @param observeSession Lectura síncrona de la sesión activa.
 * @param fileDownloader Contrato de descarga del sistema.
 */
class DownloadCourseFile @Inject constructor(
    private val observeSession: ObserveSession,
    private val fileDownloader: FileDownloader,
) {

    /**
     * Intenta encolar la descarga.
     *
     * @param file Archivo a descargar.
     * @return `Result.success(Unit)` si se ha encolado,
     *   `Result.failure(FileDownloadException.NoActiveSession)` si no hay
     *   sesión, o el error del sistema si no se pudo encolar.
     */
    operator fun invoke(file: CourseFile): Result<Unit> {
        if (observeSession.currentSession == null) {
            return Result.failure(FileDownloadException.NoActiveSession)
        }
        return fileDownloader.download(file)
    }
}
