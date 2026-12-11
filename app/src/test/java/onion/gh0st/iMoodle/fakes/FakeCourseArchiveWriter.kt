package onion.gh0st.iMoodle.fakes

import onion.gh0st.iMoodle.domain.model.course.CourseArchive
import onion.gh0st.iMoodle.domain.model.course.CourseExportPlan
import onion.gh0st.iMoodle.domain.model.course.CourseExportProgress
import onion.gh0st.iMoodle.domain.repository.file.CourseArchiveWriter
import java.io.File

/**
 * Implementación de [CourseArchiveWriter] para tests.
 *
 * No descarga ni comprime nada: guarda el plan recibido y devuelve el
 * [result] configurado. Permite comprobar qué estructura se iba a
 * exportar y qué progreso se publica.
 */
class FakeCourseArchiveWriter : CourseArchiveWriter {

    /** Último plan recibido. */
    var lastPlan: CourseExportPlan? = null
        private set

    /** Resultado que devolverá [write]. */
    var result: Result<CourseArchive> = Result.success(
        CourseArchive(
            file = File("curso.zip"),
            fileName = "curso.zip",
            fileCount = 0,
            skippedCount = 0,
        ),
    )

    /** Progreso que se emitirá antes de devolver [result]. */
    var progressToEmit: List<CourseExportProgress> = emptyList()

    override suspend fun write(
        plan: CourseExportPlan,
        onProgress: (CourseExportProgress) -> Unit,
    ): Result<CourseArchive> {
        lastPlan = plan
        progressToEmit.forEach(onProgress)
        return result
    }
}
