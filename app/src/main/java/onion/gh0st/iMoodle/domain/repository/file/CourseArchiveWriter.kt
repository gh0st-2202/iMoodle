package onion.gh0st.iMoodle.domain.repository.file

import onion.gh0st.iMoodle.domain.model.course.CourseArchive
import onion.gh0st.iMoodle.domain.model.course.CourseExportPlan
import onion.gh0st.iMoodle.domain.model.course.CourseExportProgress

/**
 * Contrato para construir el ZIP de exportación de un curso.
 *
 * ## Por qué es un contrato
 *
 * Porque descargar archivos y escribir un ZIP depende de Android
 * (caché de la app, `OkHttp` con la URL autenticada, `Dispatchers.IO`).
 * El dominio decide **qué** carpetas y archivos forman la exportación;
 * la implementación de `data/` decide **cómo** descargarlos y
 * empaquetarlos.
 *
 * ## Quién la implementa
 *
 * - **Producción**: `AndroidCourseArchiveWriter` (`data/files/`).
 * - **Tests**: un doble que devuelve un ZIP simulado.
 */
interface CourseArchiveWriter {

    /**
     * Descarga los archivos del plan y los empaqueta en un ZIP.
     *
     * ## Manejo de errores
     *
     * Los fallos de un archivo concreto no abortan la exportación: se
     * cuentan en `CourseArchive.skippedCount` y se continúa con el
     * resto. Solo se devuelve un fallo si no se pudo descargar
     * **ningún** archivo o si falló la escritura del propio ZIP.
     *
     * @param plan Estructura de carpetas y archivos a exportar.
     * @param onProgress Se invoca cada vez que se termina de procesar
     *   un archivo. Puede llamarse desde un hilo de E/S.
     * @return El ZIP generado, o el motivo del fallo.
     */
    suspend fun write(
        plan: CourseExportPlan,
        onProgress: (CourseExportProgress) -> Unit,
    ): Result<CourseArchive>
}
