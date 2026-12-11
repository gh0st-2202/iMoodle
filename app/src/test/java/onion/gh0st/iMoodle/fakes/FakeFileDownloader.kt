package onion.gh0st.iMoodle.fakes

import onion.gh0st.iMoodle.domain.model.course.CourseFile
import onion.gh0st.iMoodle.domain.repository.file.FileDownloader

/**
 * Implementación en memoria de [FileDownloader] para tests.
 */
class FakeFileDownloader : FileDownloader {

    /** Resultado que devuelve [download]. */
    var result: Result<Unit> = Result.success(Unit)

    /** Número de descargas solicitadas. */
    var downloadCalls: Int = 0
        private set

    /** Último archivo recibido. */
    var lastFile: CourseFile? = null
        private set

    override fun download(file: CourseFile): Result<Unit> {
        downloadCalls++
        lastFile = file
        return result
    }
}
