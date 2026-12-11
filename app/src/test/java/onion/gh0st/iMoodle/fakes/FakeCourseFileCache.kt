package onion.gh0st.iMoodle.fakes

import onion.gh0st.iMoodle.domain.model.course.CourseFile
import onion.gh0st.iMoodle.domain.repository.file.CourseFileCache
import java.io.File

/**
 * Implementación en memoria de [CourseFileCache] para tests.
 */
class FakeCourseFileCache : CourseFileCache {

    /** Fichero que devuelve la descarga. */
    var localFile: File = File("fake-course-file.pdf")

    /** Si no es `null`, [download] lanza esta excepción. */
    var failure: Throwable? = null

    /** Número de descargas solicitadas. */
    var downloadCalls: Int = 0
        private set

    /** Último archivo recibido. */
    var lastFile: CourseFile? = null
        private set

    override suspend fun download(file: CourseFile): File {
        downloadCalls++
        lastFile = file
        failure?.let { throw it }
        return localFile
    }
}
