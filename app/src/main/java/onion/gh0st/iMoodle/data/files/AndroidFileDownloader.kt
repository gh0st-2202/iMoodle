package onion.gh0st.iMoodle.data.files

import android.content.Context
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import onion.gh0st.iMoodle.domain.model.course.CourseFile
import onion.gh0st.iMoodle.domain.repository.file.FileDownloader
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementación de [FileDownloader] con `WorkManager`.
 *
 * ## Por qué `WorkManager`
 *
 * Porque la descarga debe seguir en segundo plano aunque la app pase a
 * segundo plano o se cierre la pantalla. `WorkManager` ejecuta el
 * trabajador [MoodleFileDownloadWorker], que usa el cliente HTTP de la
 * sesión activa para enviar sus cookies y guarda el archivo en
 * Descargas.
 *
 * ## Qué NO hace
 *
 * No descarga directamente ni muestra notificaciones: solo encola el
 * trabajo. El trabajador publica el progreso y el resultado. Tampoco
 * comprueba la sesión: eso es responsabilidad de
 * [onion.gh0st.iMoodle.domain.usecase.file.DownloadCourseFile].
 *
 * @param context Contexto de aplicación para obtener `WorkManager`.
 */
@Singleton
class AndroidFileDownloader @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : FileDownloader {

    /**
     * Encola la descarga con `WorkManager`.
     *
     * El nombre se sanea en el trabajador con [onion.gh0st.iMoodle.core.FileNames.sanitize]
     * antes de usarlo como ruta. La URL se pasa tal cual: ya no lleva
     * `wstoken` y la descarga se autentica con las cookies de la sesión.
     *
     * @param file Archivo a descargar.
     * @return `Result.success(Unit)` si se ha encolado; `Result.failure`
     *   con la causa si algo falla.
     */
    override fun download(file: CourseFile): Result<Unit> = runCatching {
        val request = OneTimeWorkRequestBuilder<MoodleFileDownloadWorker>()
            .setInputData(
                workDataOf(
                    MoodleFileDownloadWorker.KEY_FILE_URL to file.fileUrl,
                    MoodleFileDownloadWorker.KEY_FILE_NAME to file.fileName,
                ),
            )
            .build()
        WorkManager.getInstance(context).enqueue(request)
        Unit
    }
}
