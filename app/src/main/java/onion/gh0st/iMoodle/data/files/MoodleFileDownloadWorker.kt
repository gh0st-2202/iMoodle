package onion.gh0st.iMoodle.data.files

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import okhttp3.Request
import okhttp3.Response
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.api.moodle.auth.MoodleSessionProvider
import onion.gh0st.iMoodle.api.moodle.network.MoodleSession
import onion.gh0st.iMoodle.core.Defaults
import onion.gh0st.iMoodle.core.FileNames
import onion.gh0st.iMoodle.core.Logging
import onion.gh0st.iMoodle.core.await
import onion.gh0st.iMoodle.notifications.NotificationContract
import java.io.File
import java.io.IOException
import java.io.OutputStream

/**
 * Trabajador que descarga un archivo de Moodle usando el cliente HTTP de
 * la sesión activa y lo guarda en Descargas.
 *
 * ## Por qué un `CoroutineWorker`
 *
 * `WorkManager` ejecuta el trabajo aunque la app pase a segundo plano o
 * el proceso se recree. Así la descarga no depende de que una pantalla
 * siga viva, pero sí puede usar el cliente de la sesión activa para
 * enviar sus cookies.
 *
 * ## Autenticación
 *
 * La URL recibida ya viene de los repositorios sin `wstoken`; la
 * petición se hace con `session.client`, que lleva enganchadas las
 * cookies de la sesión activa.
 *
 * ## Dónde guarda
 *
 * - **Android 10 (API 29) o superior**: usa `MediaStore.Downloads`, sin
 *   permisos adicionales. El archivo se marca como pendiente mientras se
 *   escribe y se publica al terminar.
 * - **Android 9 (API 28)**: usa el directorio de Descargas propio de la
 *   app, sin permisos de almacenamiento externo.
 *
 * ## Notificaciones
 *
 * Publica el progreso y el resultado en el canal propio de descargas
 * ([NotificationContract.DOWNLOADS_CHANNEL_ID]). Si el usuario no ha
 * concedido el permiso de notificaciones, la descarga sigue funcionando
 * sin mostrar avisos.
 *
 * @param appContext Contexto de aplicación inyectado por Hilt.
 * @param params Parámetros del trabajo (`WorkManager`).
 * @param sessionProvider Proveedor de la sesión activa.
 */
@HiltWorker
class MoodleFileDownloadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val sessionProvider: MoodleSessionProvider,
) : CoroutineWorker(appContext, params) {

    /** Último porcentaje notificado para no saturar el sistema. */
    private var lastNotifiedPercent = -1

    /** Momento de la última notificación de progreso. */
    private var lastNotifiedAt = 0L

    /**
     * Descarga el archivo solicitado y lo guarda en Descargas.
     *
     * @return `Result.success` con la URI o ruta del archivo guardado;
     *   `Result.failure` si no hay sesión, falla la red o no se puede
     *   escribir el archivo.
     */
    override suspend fun doWork(): Result {
        val fileUrl = inputData.getString(KEY_FILE_URL)
        val rawFileName = inputData.getString(KEY_FILE_NAME)
        if (fileUrl.isNullOrBlank() || rawFileName.isNullOrBlank()) {
            Logging.logError(
                TAG,
                "doWork",
                IllegalArgumentException("Faltan datos de descarga"),
            )
            return Result.failure()
        }

        val fileName = FileNames.sanitize(rawFileName)
        val notificationId = id.hashCode()
        ensureChannel()

        val session = sessionProvider.currentSession()
        if (session == null) {
            Logging.logError(TAG, "doWork", IOException("Sin sesión activa"))
            notifyResult(notificationId, fileName, success = false)
            return Result.failure()
        }

        sendProgressNotification(notificationId, fileName, downloaded = 0L, total = -1L)
        lastNotifiedAt = SystemClock.elapsedRealtime()

        return try {
            val stored = saveToDownloads(session, fileUrl, fileName, notificationId)
            notifyResult(notificationId, fileName, success = true)
            val outputData = when (stored) {
                is StoredFile.MediaStoreUri -> workDataOf(KEY_OUTPUT_URI to stored.uri)
                is StoredFile.LegacyPath -> workDataOf(KEY_OUTPUT_PATH to stored.path)
            }
            Result.success(outputData)
        } catch (cancellation: CancellationException) {
            NotificationManagerCompat.from(applicationContext)
                .cancel(NOTIFICATION_TAG, notificationId)
            throw cancellation
        } catch (error: Throwable) {
            Logging.logError(TAG, "doWork", error)
            notifyResult(notificationId, fileName, success = false)
            Result.failure(workDataOf(KEY_ERROR_MESSAGE to error.message.orEmpty()))
        }
    }

    /**
     * Guarda el archivo en la ubicación adecuada según la versión de
     * Android.
     *
     * @param session Sesión activa con el cliente HTTP.
     * @param fileUrl URL del archivo (puede incluir el token).
     * @param fileName Nombre ya saneado.
     * @param notificationId ID de la notificación de esta descarga.
     * @return Representación del archivo guardado.
     */
    private suspend fun saveToDownloads(
        session: MoodleSession,
        fileUrl: String,
        fileName: String,
        notificationId: Int,
    ): StoredFile = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        saveToMediaStore(session, fileUrl, fileName, notificationId)
    } else {
        saveToLegacyDownloads(session, fileUrl, fileName, notificationId)
    }

    /**
     * Guarda el archivo en `MediaStore.Downloads` (API 29+).
     *
     * El tipo MIME se toma de la respuesta; si no viene, se usa
     * `application/octet-stream`.
     *
     * @param session Sesión activa con el cliente HTTP.
     * @param fileUrl URL del archivo.
     * @param fileName Nombre ya saneado.
     * @param notificationId ID de la notificación de esta descarga.
     * @return URI de `MediaStore` del archivo publicado.
     */
    private suspend fun saveToMediaStore(
        session: MoodleSession,
        fileUrl: String,
        fileName: String,
        notificationId: Int,
    ): StoredFile {
        openDownloadResponse(session, fileUrl).use { response ->
            val resolver = applicationContext.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, response.downloadMimeType())
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("No se pudo crear el archivo en Descargas")
            try {
                val output = resolver.openOutputStream(uri)
                    ?: throw IOException("No se pudo abrir el archivo de destino")
                output.use { stream ->
                    copyDownloadBody(response, stream) { downloaded, total ->
                        updateProgress(notificationId, fileName, downloaded, total)
                    }
                }
                val completedValues = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                resolver.update(uri, completedValues, null, null)
                return StoredFile.MediaStoreUri(uri.toString())
            } catch (error: Throwable) {
                resolver.delete(uri, null, null)
                throw error
            }
        }
    }

    /**
     * Guarda el archivo en el directorio de Descargas propio de la app
     * (API 28).
     *
     * @param session Sesión activa con el cliente HTTP.
     * @param fileUrl URL del archivo.
     * @param fileName Nombre ya saneado.
     * @param notificationId ID de la notificación de esta descarga.
     * @return Ruta absoluta del archivo guardado.
     */
    private suspend fun saveToLegacyDownloads(
        session: MoodleSession,
        fileUrl: String,
        fileName: String,
        notificationId: Int,
    ): StoredFile {
        val downloadsDirectory = applicationContext.getExternalFilesDir(
            Environment.DIRECTORY_DOWNLOADS,
        ) ?: throw IOException("No se pudo obtener el directorio de Descargas")
        val destination = File(downloadsDirectory, fileName)
        val partial = File(downloadsDirectory, "$fileName.part")
        partial.delete()
        try {
            openDownloadResponse(session, fileUrl).use { response ->
                partial.outputStream().use { output ->
                    copyDownloadBody(response, output) { downloaded, total ->
                        updateProgress(notificationId, fileName, downloaded, total)
                    }
                }
            }
            if (destination.exists() && !destination.delete()) {
                throw IOException("No se pudo reemplazar el archivo existente")
            }
            if (!partial.renameTo(destination)) {
                throw IOException("No se pudo guardar el archivo en Descargas")
            }
            return StoredFile.LegacyPath(destination.absolutePath)
        } catch (error: Throwable) {
            partial.delete()
            throw error
        }
    }

    /**
     * Decide si toca actualizar la notificación de progreso según el
     * porcentaje descargado.
     *
     * @param notificationId ID de la notificación.
     * @param fileName Nombre visible del archivo.
     * @param downloaded Bytes descargados hasta ahora.
     * @param total Tamaño total, o un valor negativo si se desconoce.
     */
    private fun updateProgress(
        notificationId: Int,
        fileName: String,
        downloaded: Long,
        total: Long,
    ) {
        val now = SystemClock.elapsedRealtime()
        if (total > 0L) {
            val percent = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
            val shouldNotify = percent != lastNotifiedPercent &&
                (percent == 100 || percent - lastNotifiedPercent >= PROGRESS_STEP_PERCENT)
            if (!shouldNotify) return
            lastNotifiedPercent = percent
            lastNotifiedAt = now
        } else {
            if (now - lastNotifiedAt < PROGRESS_INTERVAL_MS) return
            lastNotifiedAt = now
        }
        sendProgressNotification(notificationId, fileName, downloaded, total)
    }

    /**
     * Publica o actualiza la notificación de progreso.
     *
     * @param notificationId ID de la notificación.
     * @param fileName Nombre visible del archivo.
     * @param downloaded Bytes descargados.
     * @param total Tamaño total, o negativo si se desconoce.
     */
    @SuppressLint("MissingPermission")
    private fun sendProgressNotification(
        notificationId: Int,
        fileName: String,
        downloaded: Long,
        total: Long,
    ) {
        if (!canNotify()) return
        val context = applicationContext
        val builder = NotificationCompat.Builder(
            context,
            NotificationContract.DOWNLOADS_CHANNEL_ID,
        )
            .setSmallIcon(R.drawable.ic_attach_file)
            .setContentTitle(context.getString(R.string.notification_title_downloading))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        if (total > 0L) {
            val percent = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
            builder
                .setContentText(
                    context.getString(
                        R.string.notification_text_downloading_progress,
                        fileName,
                        percent,
                    ),
                )
                .setProgress(100, percent, false)
        } else {
            builder
                .setContentText(
                    context.getString(R.string.notification_text_downloading, fileName),
                )
                .setProgress(0, 0, true)
        }
        NotificationManagerCompat.from(context)
            .notify(NOTIFICATION_TAG, notificationId, builder.build())
    }

    /**
     * Publica la notificación final de éxito o error.
     *
     * @param notificationId ID de la notificación.
     * @param fileName Nombre visible del archivo.
     * @param success `true` si la descarga terminó bien.
     */
    @SuppressLint("MissingPermission")
    private fun notifyResult(
        notificationId: Int,
        fileName: String,
        success: Boolean,
    ) {
        if (!canNotify()) return
        val context = applicationContext
        val titleRes = if (success) {
            R.string.notification_title_download_complete
        } else {
            R.string.notification_title_download_failed
        }
        val textRes = if (success) {
            R.string.notification_text_download_complete
        } else {
            R.string.notification_text_download_failed
        }
        val text = context.getString(textRes, fileName)
        val notification = NotificationCompat.Builder(
            context,
            NotificationContract.DOWNLOADS_CHANNEL_ID,
        )
            .setSmallIcon(R.drawable.ic_attach_file)
            .setContentTitle(context.getString(titleRes))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context)
            .notify(NOTIFICATION_TAG, notificationId, notification)
    }

    /**
     * Comprueba si se pueden publicar notificaciones.
     *
     * @return `true` si las notificaciones están habilitadas y, en
     *   Android 13+, el permiso está concedido.
     */
    private fun canNotify(): Boolean {
        if (!NotificationManagerCompat.from(applicationContext).areNotificationsEnabled()) {
            return false
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            applicationContext,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Crea el canal de descargas si todavía no existe.
     */
    private fun ensureChannel() {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                NotificationContract.DOWNLOADS_CHANNEL_ID,
                applicationContext.getString(R.string.notification_channel_downloads),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    /**
     * Resultado del guardado: URI de `MediaStore` o ruta de archivo.
     */
    private sealed interface StoredFile {

        /** Archivo insertado en `MediaStore.Downloads`. */
        data class MediaStoreUri(val uri: String) : StoredFile

        /** Archivo guardado en el sistema de ficheros (API 28). */
        data class LegacyPath(val path: String) : StoredFile
    }

    companion object {

        /** Clave de entrada con la URL del archivo. */
        const val KEY_FILE_URL = "file_url"

        /** Clave de entrada con el nombre del archivo. */
        const val KEY_FILE_NAME = "file_name"

        /** Clave de salida con la URI de `MediaStore` (API 29+). */
        const val KEY_OUTPUT_URI = "output_uri"

        /** Clave de salida con la ruta del archivo (API 28). */
        const val KEY_OUTPUT_PATH = "output_path"

        /** Clave de salida con el mensaje de error, si falla. */
        const val KEY_ERROR_MESSAGE = "error_message"

        /** Etiqueta de log. */
        private const val TAG = "MoodleFileDownloadWorker"

        /** Etiqueta para distinguir las notificaciones de descarga. */
        private const val NOTIFICATION_TAG = "moodle_file_download"

        /** Paso mínimo de porcentaje entre actualizaciones de progreso. */
        private const val PROGRESS_STEP_PERCENT = 5

        /** Intervalo mínimo entre actualizaciones si no hay tamaño total. */
        private const val PROGRESS_INTERVAL_MS = 500L
    }
}

/**
 * Información de una descarga completada a un flujo de salida.
 *
 * @property mimeType Tipo MIME de la respuesta o
 *   `application/octet-stream` si faltaba.
 * @property bytesWritten Bytes escritos en el flujo de salida.
 */
internal data class DownloadedFileInfo(
    val mimeType: String,
    val bytesWritten: Long,
)

/**
 * Descarga [fileUrl] con el cliente de [session] y escribe el cuerpo en
 * [output].
 *
 * Es la parte independiente de Android del trabajador: se puede probar
 * con `MockWebServer` sin `MediaStore` ni notificaciones. No cierra
 * [output]; el llamador decide cómo gestionarlo.
 *
 * @param session Sesión activa con el cliente HTTP.
 * @param fileUrl URL del archivo.
 * @param output Flujo de salida donde escribir el contenido.
 * @param onProgress Callback con bytes descargados y tamaño total (o
 *   negativo si se desconoce).
 * @return Tipo MIME y bytes escritos.
 * @throws IOException si la respuesta no es correcta o no tiene cuerpo.
 */
internal suspend fun downloadFileTo(
    session: MoodleSession,
    fileUrl: String,
    output: OutputStream,
    onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
): DownloadedFileInfo {
    openDownloadResponse(session, fileUrl).use { response ->
        val mimeType = response.downloadMimeType()
        val bytesWritten = copyDownloadBody(response, output, onProgress)
        return DownloadedFileInfo(mimeType = mimeType, bytesWritten = bytesWritten)
    }
}

/**
 * Lanza la petición de descarga y comprueba que la respuesta sea válida.
 *
 * @param session Sesión activa con el cliente HTTP.
 * @param fileUrl URL del archivo.
 * @return Respuesta OkHttp abierta; el llamador debe cerrarla.
 * @throws IOException si el estado no es 2xx.
 */
private suspend fun openDownloadResponse(
    session: MoodleSession,
    fileUrl: String,
): Response {
    val request = Request.Builder()
        .url(fileUrl)
        .header("User-Agent", Defaults.USER_AGENT)
        .build()
    val response = session.client.newCall(request).await()
    if (!response.isSuccessful) {
        val code = response.code
        response.close()
        throw IOException("HTTP $code al descargar el archivo")
    }
    return response
}

/**
 * Obtiene el tipo MIME de la respuesta, sin parámetros de cabecera.
 *
 * @receiver Respuesta HTTP de OkHttp.
 * @return Tipo MIME o `application/octet-stream` si no viene.
 */
private fun Response.downloadMimeType(): String =
    header("Content-Type")
        ?.substringBefore(';')
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: DEFAULT_DOWNLOAD_MIME_TYPE

/**
 * Copia el cuerpo de [response] en [output], notificando el progreso.
 *
 * @param response Respuesta HTTP abierta.
 * @param output Flujo de salida destino.
 * @param onProgress Callback con bytes copiados y tamaño total.
 * @return Número de bytes copiados.
 * @throws IOException si falla la lectura o escritura.
 */
private fun copyDownloadBody(
    response: Response,
    output: OutputStream,
    onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
): Long {
    val body = response.body
    val total = body.contentLength()
    var downloaded = 0L
    body.byteStream().use { input ->
        val buffer = ByteArray(BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            output.write(buffer, 0, read)
            downloaded += read
            onProgress(downloaded, total)
        }
    }
    output.flush()
    return downloaded
}

/** Tipo MIME por defecto cuando el servidor no lo indica. */
private const val DEFAULT_DOWNLOAD_MIME_TYPE = "application/octet-stream"

/** Tamaño del búfer de copia. */
private const val BUFFER_SIZE = 8 * 1024
