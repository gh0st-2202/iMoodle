package onion.gh0st.iMoodle.domain.usecase.course

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import onion.gh0st.iMoodle.domain.model.course.CourseArchive
import onion.gh0st.iMoodle.domain.model.course.CourseContent
import onion.gh0st.iMoodle.domain.model.course.CourseExportException
import onion.gh0st.iMoodle.domain.model.course.CourseExportNode
import onion.gh0st.iMoodle.domain.model.course.CourseExportProgress
import onion.gh0st.iMoodle.domain.model.course.CourseFile
import onion.gh0st.iMoodle.domain.model.course.CourseModule
import onion.gh0st.iMoodle.fakes.FakeCourseArchiveWriter
import onion.gh0st.iMoodle.fakes.FakeCourseRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Tests de [ExportCourse].
 *
 * Verifican la coordinación entre `GetCourseContents`, el planificador
 * y el escritor del ZIP, sin tocar red ni sistema de archivos.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ExportCourseTest {

    private val repository = FakeCourseRepository()
    private val archiveWriter = FakeCourseArchiveWriter()
    private val useCase = ExportCourse(
        getCourseContents = GetCourseContents(repository),
        archiveWriter = archiveWriter,
    )

    @Test
    fun `exports a course with files`() = runTest {
        repository.courseContents = listOf(
            CourseContent(
                id = 1,
                name = "UD1",
                modules = listOf(
                    module(
                        type = "resource",
                        name = "Apuntes",
                        files = listOf(file("apuntes.pdf")),
                    ),
                ),
            ),
        )
        val archive = CourseArchive(
            file = File("python.zip"),
            fileName = "python.zip",
            fileCount = 1,
            skippedCount = 0,
        )
        archiveWriter.result = Result.success(archive)
        archiveWriter.progressToEmit = listOf(
            CourseExportProgress(completedFiles = 0, totalFiles = 1),
            CourseExportProgress(completedFiles = 1, totalFiles = 1),
        )

        val progress = mutableListOf<CourseExportProgress>()
        val result = useCase(
            courseId = 1,
            courseName = "Python",
            onProgress = { value -> progress += value },
        )

        assertEquals(archive, result.getOrNull())
        assertEquals(2, progress.size)
        assertEquals(
            listOf("UD1", "UD1/apuntes.pdf"),
            archiveWriter.lastPlan?.nodes?.map { node -> node.path },
        )
        assertTrue(archiveWriter.lastPlan?.nodes?.last() is CourseExportNode.File)
    }

    @Test
    fun `returns NoFiles when the course has no downloadable files`() = runTest {
        repository.courseContents = listOf(
            CourseContent(
                id = 1,
                name = "UD1",
                modules = listOf(module(type = "forum", name = "Foro", files = emptyList())),
            ),
        )

        val result = useCase(courseId = 1, courseName = "Python")

        assertTrue(result.exceptionOrNull() is CourseExportException.NoFiles)
        assertNull(archiveWriter.lastPlan)
    }

    @Test
    fun `propagates repository errors`() = runTest {
        repository.contentsError = RuntimeException("boom")

        val result = useCase(courseId = 1, courseName = "Python")

        assertEquals("boom", result.exceptionOrNull()?.message)
    }

    @Test
    fun `propagates writer errors`() = runTest {
        repository.courseContents = listOf(
            CourseContent(
                id = 1,
                name = "UD1",
                modules = listOf(
                    module(type = "resource", name = "Apuntes", files = listOf(file("apuntes.pdf"))),
                ),
            ),
        )
        archiveWriter.result = Result.failure(RuntimeException("disk full"))

        val result = useCase(courseId = 1, courseName = "Python")

        assertEquals("disk full", result.exceptionOrNull()?.message)
    }

    private fun module(type: String, name: String, files: List<CourseFile>): CourseModule =
        CourseModule(
            id = 1,
            instance = 1,
            name = name,
            modname = type,
            url = null,
            description = null,
            files = files,
        )

    private fun file(name: String): CourseFile = CourseFile(
        fileName = name,
        fileUrl = "https://example.com/$name?token=x",
        fileSize = 1024,
        mimeType = "application/pdf",
        timeModified = 0,
    )
}
