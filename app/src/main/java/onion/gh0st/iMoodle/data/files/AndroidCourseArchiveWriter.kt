package onion.gh0st.iMoodle.data.files

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import onion.gh0st.iMoodle.api.moodle.auth.MoodleSessionProvider
import onion.gh0st.iMoodle.core.Defaults
import onion.gh0st.iMoodle.core.FileNames
import onion.gh0st.iMoodle.core.Logging
import onion.gh0st.iMoodle.core.await
import onion.gh0st.iMoodle.core.runCatchingCancellable
import onion.gh0st.iMoodle.domain.model.course.CourseArchive
import onion.gh0st.iMoodle.domain.model.course.CourseExportException
import onion.gh0st.iMoodle.domain.model.course.CourseExportNode
import onion.gh0st.iMoodle.domain.model.course.CourseExportPlan
import onion.gh0st.iMoodle.domain.model.course.CourseExportProgress
import onion.gh0st.iMoodle.domain.repository.file.CourseArchiveWriter
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementación de [CourseArchiveWriter] que descarga los archivos con
 * `OkHttp` y los empaqueta con `ZipOutputStream`.
 *
 * ## Dónde guarda el ZIP
 *
 * En `cache/exports/`. Es un fichero temporal: la pantalla de detalle
 * del curso lo entrega al selector de documentos del sistema para que
 * el usuario elija dónde guardarlo. Cuando se empieza otra
 * exportación, se borran los ZIP anteriores de esa carpeta.
 *
 * ## Cómo evita ZIP corruptos
 *
 * Primero escribe en un fichero `.part` y solo lo renombra a `.zip`
 * cuando `ZipOutputStream` se ha cerrado correctamente. Si algo falla
 * a mitad, el `.part` se borra y el usuario nunca ve un ZIP roto.
 *
 * ## Cómo descarga cada archivo
 *
 * Cada archivo se descarga a un fichero temporal pequeño y solo
 * después se copia dentro del ZIP. Así, si la conexión se corta a
 * mitad de un archivo, el ZIP no queda con una entrada truncada: ese
 * archivo se cuenta como omitido y se sigue con el siguiente.
 *
 * ## Sobre las URLs
 *
 * Las URLs llegan sin `wstoken` (`CourseFile.fileUrl`) y las descargas
 * se hacen con el cliente de la sesión activa para enviar sus cookies.
 *
 * @param sessionProvider Proveedor de la sesión activa.
 * @param context Contexto de aplicación para acceder a la caché.
 */
@Singleton
class AndroidCourseArchiveWriter @Inject constructor(
    private val sessionProvider: MoodleSessionProvider,
    @param:ApplicationContext private val context: Context,
) : CourseArchiveWriter {

    /**
     * Descarga y empaqueta el curso.
     *
     * @param plan Estructura de carpetas y archivos.
     * @param onProgress Se invoca al empezar y después de cada archivo.
     * @return El ZIP generado, o el fallo ocurrido.
     */
    override suspend fun write(
        plan: CourseExportPlan,
        onProgress: (CourseExportProgress) -> Unit,
    ): Result<CourseArchive> = withContext(Dispatchers.IO) {
        runCatchingCancellable { writeArchive(plan, onProgress) }
    }

    /**
     * Ejecuta la exportación completa.
     *
     * @param plan Estructura de carpetas y archivos.
     * @param onProgress Se invoca al empezar y después de cada archivo.
     * @return El ZIP generado.
     * @throws CourseExportException.AllFilesFailed si fallaron todos
     *   los archivos.
     */
    private suspend fun writeArchive(
        plan: CourseExportPlan,
        onProgress: (CourseExportProgress) -> Unit,
    ): CourseArchive {
        val exportsDirectory = File(context.cacheDir, EXPORTS_DIRECTORY).apply { mkdirs() }
        clearDirectory(exportsDirectory)

        val suggestedFileName = buildSuggestedFileName(plan.courseName)
        val zipFile = File(exportsDirectory, "export-${System.currentTimeMillis()}-$suggestedFileName")
        val partialFile = File(exportsDirectory, "${zipFile.name}.part")
        partialFile.delete()

        val totalFiles = plan.fileCount
        var completedFiles = 0
        var downloadedFiles = 0
        var skippedFiles = 0
        val writtenDirectories = mutableSetOf<String>()
        val writtenFiles = mutableSetOf<String>()

        onProgress(CourseExportProgress(completedFiles = 0, totalFiles = totalFiles))

        try {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(partialFile))).use { zip ->
                plan.nodes.forEach { node ->
                    when (node) {
                        is CourseExportNode.Folder -> writeDirectory(
                            zip = zip,
                            path = node.path,
                            writtenDirectories = writtenDirectories,
                        )

                        is CourseExportNode.File -> {
                            val filePath = normalizePath(node.path)
                            ensureParentDirectories(
                                zip = zip,
                                path = filePath,
                                writtenDirectories = writtenDirectories,
                            )
                            val entryPath = uniqueFilePath(
                                path = filePath,
                                writtenFiles = writtenFiles,
                                writtenDirectories = writtenDirectories,
                            )
                            val downloaded = downloadIntoZip(
                                zip = zip,
                                downloadUrl = node.downloadUrl,
                                entryPath = entryPath,
                                temporaryDirectory = exportsDirectory,
                            )
                            if (downloaded) downloadedFiles++ else skippedFiles++
                            completedFiles++
                            onProgress(
                                CourseExportProgress(
                                    completedFiles = completedFiles,
                                    totalFiles = totalFiles,
                                ),
                            )
                        }
                    }
                }
            }
            check(partialFile.length() > 0L) { "El ZIP generado está vacío" }
            check(partialFile.renameTo(zipFile)) { "No se pudo guardar el ZIP exportado" }
        } catch (throwable: Throwable) {
            partialFile.delete()
            zipFile.delete()
            throw throwable
        }

        if (totalFiles > 0 && downloadedFiles == 0) {
            zipFile.delete()
            throw CourseExportException.AllFilesFailed
        }

        return CourseArchive(
            file = zipFile,
            fileName = suggestedFileName,
            fileCount = downloadedFiles,
            skippedCount = skippedFiles,
        )
    }

    /**
     * Descarga un archivo y lo escribe en el ZIP.
     *
     * @param zip ZIP abierto.
     * @param downloadUrl URL autenticada del archivo.
     * @param entryPath Ruta que tendrá dentro del ZIP.
     * @param temporaryDirectory Carpeta para el fichero temporal.
     * @return `true` si se copió correctamente; `false` si el servidor
     *   respondió con error o el cuerpo venía vacío.
     */
    private suspend fun downloadIntoZip(
        zip: ZipOutputStream,
        downloadUrl: String,
        entryPath: String,
        temporaryDirectory: File,
    ): Boolean {
        val temporaryFile = File.createTempFile("download-", ".tmp", temporaryDirectory)
        try {
            if (!downloadToFile(downloadUrl, temporaryFile)) return false

            zip.putNextEntry(ZipEntry(entryPath))
            temporaryFile.inputStream().use { input -> input.copyTo(zip) }
            zip.closeEntry()
            return true
        } finally {
            temporaryFile.delete()
        }
    }

    /**
     * Descarga una URL a un fichero temporal.
     *
     * ## Tolerancia a fallos
     *
     * Un error de red, un tiempo de espera agotado o una respuesta de
     * error del servidor **no** abortan la exportación: se registran y
     * se devuelve `false` para contar ese archivo como omitido. Así una
     * asignatura con un recurso roto se puede exportar igualmente.
     *
     * La cancelación de la corrutina sí se propaga, para que salir de
     * la pantalla detenga la exportación de verdad.
     *
     * @param downloadUrl URL autenticada del archivo.
     * @param destination Fichero donde se guarda la descarga.
     * @return `true` si la descarga se completó y no está vacía.
     */
    private suspend fun downloadToFile(
        downloadUrl: String,
        destination: File,
    ): Boolean {
        val session = sessionProvider.currentSession()
            ?: throw IOException("Sin sesión activa")
        return try {
            val request = Request.Builder()
                .url(downloadUrl)
                .header("User-Agent", Defaults.USER_AGENT)
                .build()

            session.client.newCall(request).await().use { response ->
                if (!response.isSuccessful) return false
                val body = response.body ?: return false
                body.byteStream().use { input ->
                    destination.outputStream().use { output -> input.copyTo(output) }
                }
            }
            destination.length() > 0L
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            Logging.logError(TAG, "downloadToFile", throwable)
            false
        }
    }

    /**
     * Escribe una carpeta y todos sus directorios padre en el ZIP.
     *
     * @param zip ZIP abierto.
     * @param path Ruta de la carpeta.
     * @param writtenDirectories Carpetas ya escritas, para no repetir
     *   entradas.
     */
    private fun writeDirectory(
        zip: ZipOutputStream,
        path: String,
        writtenDirectories: MutableSet<String>,
    ) {
        val normalizedPath = normalizePath(path)
        if (normalizedPath.isEmpty()) return
        var currentPath = ""
        normalizedPath.split('/').forEach { segment ->
            currentPath = joinPaths(currentPath, segment)
            if (writtenDirectories.add(currentPath)) {
                zip.putNextEntry(ZipEntry("$currentPath/"))
                zip.closeEntry()
            }
        }
    }

    /**
     * Asegura que existan las carpetas padre de un archivo.
     *
     * @param zip ZIP abierto.
     * @param path Ruta completa del archivo.
     * @param writtenDirectories Carpetas ya escritas.
     */
    private fun ensureParentDirectories(
        zip: ZipOutputStream,
        path: String,
        writtenDirectories: MutableSet<String>,
    ) {
        val parentPath = path.substringBeforeLast('/', missingDelimiterValue = "")
        if (parentPath.isEmpty()) return
        writeDirectory(
            zip = zip,
            path = parentPath,
            writtenDirectories = writtenDirectories,
        )
    }

    /**
     * Reserva una ruta de archivo única dentro del ZIP.
     *
     * El planificador ya evita duplicados, pero esta comprobación
     * protege al escritor si algún día se construye un plan a mano.
     *
     * @param path Ruta propuesta.
     * @param writtenFiles Archivos ya escritos.
     * @param writtenDirectories Carpetas ya escritas.
     * @return Una ruta que no choca con nada.
     */
    private fun uniqueFilePath(
        path: String,
        writtenFiles: MutableSet<String>,
        writtenDirectories: Set<String>,
    ): String {
        if (path !in writtenDirectories && writtenFiles.add(path)) return path

        val parentPath = path.substringBeforeLast('/', missingDelimiterValue = "")
        val fileName = path.substringAfterLast('/')
        val extensionStart = fileName.lastIndexOf('.')
        val baseName = if (extensionStart > 0) fileName.substring(0, extensionStart) else fileName
        val extension = if (extensionStart > 0) fileName.substring(extensionStart) else ""
        var suffix = 2
        while (true) {
            val candidateName = "$baseName ($suffix)$extension"
            val candidatePath = joinPaths(parentPath, candidateName)
            if (candidatePath !in writtenDirectories && writtenFiles.add(candidatePath)) {
                return candidatePath
            }
            suffix++
        }
    }

    /**
     * Normaliza una ruta para que sea segura dentro del ZIP.
     *
     * Elimina barras iniciales, tramos vacíos, `.` y `..`, y vuelve a
     * sanear cada tramo. Así un nombre malicioso no puede escapar de
     * la carpeta del curso (protección contra *zip slip*).
     *
     * @param path Ruta original.
     * @return Ruta relativa segura con `/`.
     * @throws IllegalStateException si la ruta queda vacía.
     */
    private fun normalizePath(path: String): String {
        val normalized = path.replace('\\', '/')
            .split('/')
            .map { segment -> segment.trim() }
            .filter { segment -> segment.isNotEmpty() && segment != "." && segment != ".." }
            .map { segment -> FileNames.sanitize(segment, fallback = "elemento") }
            .joinToString("/")
        check(normalized.isNotEmpty()) { "Ruta de ZIP vacía" }
        return normalized
    }

    /**
     * Une dos tramos de ruta con `/`.
     *
     * @param parentPath Ruta del padre, o cadena vacía.
     * @param childName Nombre del hijo.
     * @return Ruta unida.
     */
    private fun joinPaths(parentPath: String, childName: String): String =
        if (parentPath.isEmpty()) childName else "$parentPath/$childName"

    /**
     * Construye el nombre sugerido del ZIP.
     *
     * @param courseName Nombre del curso.
     * @return Un nombre seguro terminado en `.zip`.
     */
    private fun buildSuggestedFileName(courseName: String): String {
        val sanitizedName = FileNames.sanitize(courseName.trim(), fallback = "curso")
        val withoutExtension = if (sanitizedName.endsWith(".zip", ignoreCase = true)) {
            sanitizedName.dropLast(ZIP_EXTENSION.length)
        } else {
            sanitizedName
        }
        val safeBaseName = FileNames.sanitize(withoutExtension, fallback = "curso")
        return "$safeBaseName$ZIP_EXTENSION"
    }

    /**
     * Vacía una carpeta de la caché.
     *
     * @param directory Carpeta a vaciar.
     */
    private fun clearDirectory(directory: File) {
        directory.listFiles()?.forEach { file -> file.deleteRecursively() }
    }

    private companion object {
        /** Etiqueta de logcat de esta clase. */
        const val TAG = "AndroidCourseArchiveWriter"

        /** Subcarpeta de la caché donde se generan los ZIP. */
        const val EXPORTS_DIRECTORY = "exports"

        /** Extensión de los ZIP exportados. */
        const val ZIP_EXTENSION = ".zip"
    }
}
