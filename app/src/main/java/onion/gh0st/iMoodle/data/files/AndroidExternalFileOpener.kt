package onion.gh0st.iMoodle.data.files

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import onion.gh0st.iMoodle.domain.repository.file.ExternalFileOpener
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementación de [ExternalFileOpener] con `Intent.ACTION_VIEW`.
 *
 * ## Qué hace
 *
 * Entrega el archivo descargado a la app del sistema adecuada: el
 * visor de PDF, el gestor de archivos o la suite de oficina. Si hay
 * varias apps compatibles, Android muestra su propio selector.
 *
 * ## Por qué hace falta `FileProvider`
 *
 * Desde Android 7 no se puede compartir una ruta `file://`. El
 * `FileProvider` genera una URI `content://` temporal con permiso de
 * lectura para la app que abra el archivo. La carpeta compartible
 * (`cache/course_files/`) está declarada en `res/xml/file_paths.xml`.
 *
 * ## Qué NO hace
 *
 * No descarga ni decide qué archivos van al WebView. Solo abre un
 * fichero local y devuelve `false` si el sistema no tiene ninguna app
 * capaz de manejarlo.
 *
 * @param context Contexto de aplicación para resolver el
 *   `FileProvider` y lanzar el `Intent`.
 */
@Singleton
class AndroidExternalFileOpener @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : ExternalFileOpener {

    /**
     * Abre [file] con la app externa correspondiente.
     *
     * @param file Archivo local dentro de `cache/course_files/`.
     * @param mimeType MIME declarado por Moodle, o `null`.
     * @return `true` si se lanzó una app; `false` si no hay ninguna
     *   compatible.
     */
    override fun open(file: File, mimeType: String?): Boolean {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val resolvedMimeType = resolveMimeType(file, mimeType)

        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, resolvedMimeType)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            context.startActivity(viewIntent)
            true
        } catch (exception: ActivityNotFoundException) {
            false
        }
    }

    /**
     * Resuelve el MIME que se le pasa al `Intent`.
     *
     * ## Orden de preferencia
     *
     * 1. La extensión del archivo, porque Moodle a veces manda
     *    `application/octet-stream` para PDFs y documentos.
     * 2. El MIME declarado, si no es genérico.
     * 3. `application/octet-stream` como último recurso.
     *
     * @param file Archivo local.
     * @param declared MIME declarado por Moodle.
     * @return MIME para el `Intent`.
     */
    private fun resolveMimeType(file: File, declared: String?): String {
        val fromExtension = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(file.extension.lowercase(Locale.ROOT))

        val normalizedDeclared = declared
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotEmpty() && it != "application/octet-stream" }

        return fromExtension ?: normalizedDeclared ?: "application/octet-stream"
    }
}
