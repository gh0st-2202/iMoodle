package onion.gh0st.iMoodle.domain.repository.file

import onion.gh0st.iMoodle.domain.model.course.CourseFile
import java.io.File

/**
 * Contrato para descargar un archivo de curso a la caché local.
 *
 * ## Por qué existe
 *
 * El WebView solo puede mostrar HTML, texto e imágenes. Para PDF,
 * ZIP, documentos de Office y demás binarios hace falta un fichero
 * local que entregar a otra aplicación mediante un `Intent`. La
 * descarga real (OkHttp, sistema de archivos) es infraestructura y
 * vive en `data/files/`.
 *
 * ## Qué NO hace
 *
 * No decide qué archivos abrir en el WebView ni lanza `Intent`s: eso
 * es responsabilidad del caso de uso y de la capa de datos de
 * apertura.
 *
 * - **Producción**: `AndroidCourseFileCache` (`data/files/`).
 * - **Tests**: `FakeCourseFileCache` (`fakes/`).
 */
interface CourseFileCache {

    /**
     * Descarga [file] a la caché de la app.
     *
     * @param file Archivo de Moodle que se quiere descargar.
     * @return El fichero local descargado.
     * @throws java.io.IOException si la descarga falla o el cuerpo
     *   viene vacío.
     */
    suspend fun download(file: CourseFile): File
}
