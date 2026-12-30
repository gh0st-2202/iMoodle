package onion.gh0st.iMoodle.data.files

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import onion.gh0st.iMoodle.api.moodle.auth.MoodleSessionProvider
import onion.gh0st.iMoodle.core.Defaults
import onion.gh0st.iMoodle.core.FileNames
import onion.gh0st.iMoodle.core.await
import onion.gh0st.iMoodle.domain.model.course.CourseFile
import onion.gh0st.iMoodle.domain.repository.file.CourseFileCache
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementación de [CourseFileCache] que descarga con `OkHttp` a
 * `cache/course_files/`.
 *
 * ## Por qué la caché y no `Descargas`
 *
 * Estos ficheros son temporales: solo existen para entregarlos a la
 * app externa que los abre (visor de PDF, gestor de archivos, Office).
 * No queremos ensuciar `Descargas` ni pedir permisos de
 * almacenamiento. Android puede borrar esta carpeta si necesita
 * espacio.
 *
 * ## Autenticación
 *
 * La descarga se hace con el cliente de la sesión activa para enviar
 * sus cookies. La URL de [CourseFile.fileUrl] ya no lleva el `wstoken`
 * de Moodle.
 *
 * ## Nombres seguros
 *
 * El nombre viene del servidor y no es de fiar. Se sanea con
 * [FileNames.sanitize] y se le añade un prefijo único para no
 * sobrescribir una descarga anterior que todavía esté abierta en otra
 * app.
 *
 * @param sessionProvider Proveedor de la sesión activa.
 * @param context Contexto de aplicación para acceder a la caché.
 */
@Singleton
class AndroidCourseFileCache @Inject constructor(
    private val sessionProvider: MoodleSessionProvider,
    @param:ApplicationContext private val context: Context,
) : CourseFileCache {

    /**
     * Descarga [file] a la caché.
     *
     * ## Escritura atómica
     *
     * Se descarga primero a un `.part` y solo se renombra cuando la
     * respuesta es correcta y el cuerpo no está vacío. Si algo falla,
     * el `.part` se borra y no queda un archivo truncado que una app
     * externa pueda intentar abrir.
     *
     * @param file Archivo de Moodle.
     * @return Fichero local descargado.
     * @throws IOException si la respuesta no es correcta, el cuerpo
     *   está vacío o no se puede escribir el fichero.
     */
    override suspend fun download(file: CourseFile): File = withContext(Dispatchers.IO) {
        val session = sessionProvider.currentSession()
            ?: throw IOException("Sin sesión activa")
        val directory = File(context.cacheDir, DIRECTORY).apply { mkdirs() }
        pruneOldFiles(directory)

        val safeName = FileNames.sanitize(file.fileName)
        val destination = uniqueFile(directory, safeName)
        val partial = File(directory, "${destination.name}.part")
        partial.delete()

        try {
            val request = Request.Builder()
                .url(file.fileUrl)
                .header("User-Agent", Defaults.USER_AGENT)
                .build()

            session.client.newCall(request).await().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code} al descargar el archivo")
                }
                val body = response.body ?: throw IOException("Respuesta sin cuerpo")
                body.byteStream().use { input ->
                    partial.outputStream().use { output -> input.copyTo(output) }
                }
            }

            if (partial.length() <= 0L) {
                throw IOException("El archivo descargado está vacío")
            }
            if (!partial.renameTo(destination)) {
                throw IOException("No se pudo guardar el archivo en la caché")
            }
            destination
        } catch (throwable: Throwable) {
            partial.delete()
            destination.delete()
            throw throwable
        }
    }

    /**
     * Crea un nombre único dentro de [directory].
     *
     * @param directory Carpeta de caché.
     * @param fileName Nombre ya saneado.
     * @return Fichero que todavía no existe.
     */
    private fun uniqueFile(directory: File, fileName: String): File {
        var candidate = File(directory, "${System.currentTimeMillis()}-$fileName")
        var suffix = 1
        while (candidate.exists()) {
            candidate = File(directory, "${System.currentTimeMillis()}-$suffix-$fileName")
            suffix++
        }
        return candidate
    }

    /**
     * Borra los archivos de más de [MAX_AGE_MS].
     *
     * ## Por qué no se borra todo al empezar
     *
     * Porque el visor externo puede seguir leyendo el PDF que se acaba
     * de abrir. Un margen amplio evita borrar un archivo en uso y, aun
     * así, impide que la caché crezca sin límite.
     *
     * @param directory Carpeta de caché.
     */
    private fun pruneOldFiles(directory: File) {
        val cutoff = System.currentTimeMillis() - MAX_AGE_MS
        directory.listFiles()?.forEach { file ->
            if (file.lastModified() < cutoff) file.delete()
        }
    }

    private companion object {

        /** Subcarpeta de la caché donde se guardan los archivos. */
        const val DIRECTORY = "course_files"

        /** Antigüedad máxima de un archivo descargado (24 horas). */
        const val MAX_AGE_MS = 24L * 60L * 60L * 1000L
    }
}
