package onion.gh0st.iMoodle.domain.usecase.file

import onion.gh0st.iMoodle.domain.model.course.CourseFile
import onion.gh0st.iMoodle.domain.model.file.FileDownloadException
import onion.gh0st.iMoodle.domain.usecase.session.ObserveSession
import onion.gh0st.iMoodle.fakes.FakeFileDownloader
import onion.gh0st.iMoodle.fakes.FakeSessionRepository
import onion.gh0st.iMoodle.fakes.TestSessions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * Tests de [DownloadCourseFile].
 */
class DownloadCourseFileTest {

    private val downloader = FakeFileDownloader()

    @Test
    fun `enqueues the download when there is an active session`() {
        val useCase = useCase(active = true)
        val file = courseFile()

        val result = useCase(file)

        assertTrue(result.isSuccess)
        assertEquals(1, downloader.downloadCalls)
        assertEquals(file, downloader.lastFile)
    }

    @Test
    fun `does not download without an active session`() {
        val useCase = useCase(active = false)

        val result = useCase(courseFile())

        assertEquals(FileDownloadException.NoActiveSession, result.exceptionOrNull())
        assertEquals(0, downloader.downloadCalls)
    }

    @Test
    fun `propagates downloader failures`() {
        val error = IOException("sin red")
        downloader.result = Result.failure(error)
        val useCase = useCase(active = true)

        val result = useCase(courseFile())

        assertEquals(error, result.exceptionOrNull())
        assertEquals(1, downloader.downloadCalls)
    }

    private fun useCase(active: Boolean): DownloadCourseFile =
        DownloadCourseFile(
            observeSession = ObserveSession(
                FakeSessionRepository(if (active) TestSessions.active() else null),
            ),
            fileDownloader = downloader,
        )

    private fun courseFile() = CourseFile(
        fileName = "apuntes.pdf",
        fileUrl = "https://moodle/pluginfile.php/1/apuntes.pdf?token=x",
        fileSize = 1024,
        mimeType = "application/pdf",
        timeModified = 0,
    )
}
