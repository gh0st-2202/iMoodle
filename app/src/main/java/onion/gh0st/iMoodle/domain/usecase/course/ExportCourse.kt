package onion.gh0st.iMoodle.domain.usecase.course

import onion.gh0st.iMoodle.core.runCatchingCancellable
import onion.gh0st.iMoodle.domain.model.course.CourseArchive
import onion.gh0st.iMoodle.domain.model.course.CourseExportException
import onion.gh0st.iMoodle.domain.model.course.CourseExportProgress
import onion.gh0st.iMoodle.domain.repository.file.CourseArchiveWriter
import javax.inject.Inject

/**
 * Caso de uso: exportar todos los archivos de un curso a un ZIP.
 *
 * ## Qué hace paso a paso
 *
 * 1. Carga las secciones del curso con [GetCourseContents].
 * 2. Construye el árbol de carpetas y archivos con
 *    [CourseExportPlanner].
 * 3. Si el curso no tiene ningún archivo descargable, devuelve
 *    [CourseExportException.NoFiles].
 * 4. Delega la descarga y el empaquetado en [CourseArchiveWriter].
 *
 * ## Por qué la descarga no está aquí
 *
 * Porque el dominio debe seguir siendo independiente de Android.
 * Descargar con `OkHttp`, escribir en la caché de la app y comprimir
 * con `ZipOutputStream` es infraestructura; este caso de uso solo
 * decide **qué** se exporta y **en qué orden**.
 *
 * @param getCourseContents Caso de uso que carga el curso.
 * @param archiveWriter Contrato que descarga y empaqueta el ZIP.
 */
class ExportCourse @Inject constructor(
    private val getCourseContents: GetCourseContents,
    private val archiveWriter: CourseArchiveWriter,
) {

    /**
     * Ejecuta la exportación.
     *
     * @param courseId ID del curso.
     * @param courseName Nombre del curso, usado para nombrar el ZIP.
     * @param onProgress Se invoca cada vez que se procesa un archivo.
     * @return El ZIP generado, o el motivo del fallo (curso sin
     *   archivos, error de red, error al escribir el ZIP…).
     */
    suspend operator fun invoke(
        courseId: Int,
        courseName: String,
        onProgress: (CourseExportProgress) -> Unit = {},
    ): Result<CourseArchive> {
        val sections = runCatchingCancellable {
            getCourseContents(courseId = courseId, forceRefresh = false)
        }.getOrElse { exception -> return Result.failure(exception) }

        val plan = CourseExportPlanner.buildPlan(
            courseName = courseName,
            sections = sections,
        )
        if (plan.fileCount == 0) {
            return Result.failure(CourseExportException.NoFiles)
        }
        return archiveWriter.write(plan, onProgress)
    }
}
