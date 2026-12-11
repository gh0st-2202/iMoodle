package onion.gh0st.iMoodle.domain.usecase.file

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.domain.model.course.CourseFile
import onion.gh0st.iMoodle.domain.model.course.CourseFileOpenException
import onion.gh0st.iMoodle.fakes.FakeCourseFileCache
import onion.gh0st.iMoodle.fakes.FakeExternalFileOpener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * Tests de [OpenCourseFileExternally].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OpenCourseFileExternallyTest {

    private val cache = FakeCourseFileCache()
    private val opener = FakeExternalFileOpener()
    private val useCase = OpenCourseFileExternally(cache, opener)

    @Test
    fun `downloads and opens the file with its mime type`() = runTest {
        val file = courseFile(mimeType = "application/pdf")

        val result = useCase(file)

        assertTrue(result.isSuccess)
        assertEquals(1, cache.downloadCalls)
        assertEquals(1, opener.openCalls)
        assertEquals(file, cache.lastFile)
        assertEquals(cache.localFile, opener.lastFile)
        assertEquals("application/pdf", opener.lastMimeType)
    }

    @Test
    fun `download failure maps to DownloadFailed`() = runTest {
        cache.failure = IOException("sin red")

        val result = useCase(courseFile())

        assertEquals(CourseFileOpenException.DownloadFailed, result.exceptionOrNull())
        assertEquals(0, opener.openCalls)
    }

    @Test
    fun `no compatible app maps to NoCompatibleApp`() = runTest {
        opener.canOpen = false

        val result = useCase(courseFile())

        assertEquals(CourseFileOpenException.NoCompatibleApp, result.exceptionOrNull())
        assertEquals(1, cache.downloadCalls)
        assertEquals(1, opener.openCalls)
    }

    private fun courseFile(
        mimeType: String? = "application/zip",
    ) = CourseFile(
        fileName = "material.zip",
        fileUrl = "https://moodle/pluginfile.php/1/material.zip",
        fileSize = 100,
        mimeType = mimeType,
        timeModified = 0,
    )
}
