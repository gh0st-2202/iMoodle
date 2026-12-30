package onion.gh0st.iMoodle.data.files

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import onion.gh0st.iMoodle.api.moodle.auth.MoodleSessionProvider
import onion.gh0st.iMoodle.api.moodle.network.MoodleSession
import onion.gh0st.iMoodle.domain.model.course.CourseExportException
import onion.gh0st.iMoodle.domain.model.course.CourseExportNode
import onion.gh0st.iMoodle.domain.model.course.CourseExportPlan
import onion.gh0st.iMoodle.domain.model.course.CourseExportProgress
import onion.gh0st.iMoodle.fakes.TestSessions
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.zip.ZipFile

/**
 * Tests de [AndroidCourseArchiveWriter].
 *
 * Verifican que el ZIP conserva la estructura de carpetas, cuenta los
 * archivos omitidos y no deja un archivo a medias si falla todo.
 */
@RunWith(RobolectricTestRunner::class)
class AndroidCourseArchiveWriterTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var server: MockWebServer
    private lateinit var writer: AndroidCourseArchiveWriter

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val session = TestSessions.moodle()
        writer = AndroidCourseArchiveWriter(
            sessionProvider = object : MoodleSessionProvider {
                override fun currentSession(): MoodleSession = session
            },
            context = context,
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `the zip keeps folders and files`() = runTest {
        server.enqueue(MockResponse().setBody("apuntes"))
        server.enqueue(MockResponse().setBody("practica"))
        val progress = mutableListOf<CourseExportProgress>()

        val archive = writer.write(planWithTwoFiles(), progress::add).getOrThrow()

        assertEquals(2, archive.fileCount)
        assertEquals(0, archive.skippedCount)
        assertTrue(archive.file.exists())
        ZipFile(archive.file).use { zip ->
            val entries = zip.entries().toList().map { entry -> entry.name }
            assertTrue("Tema 1/" in entries)
            assertTrue("Tema 1/apuntes.pdf" in entries)
            assertTrue("Tema 1/practica.pdf" in entries)
        }
        assertEquals(0, progress.first().completedFiles)
        assertEquals(2, progress.last().completedFiles)
        assertEquals(2, progress.last().totalFiles)
    }

    @Test
    fun `a failed download is counted as skipped`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setBody("practica"))

        val archive = writer.write(planWithTwoFiles()) { }.getOrThrow()

        assertEquals(1, archive.fileCount)
        assertEquals(1, archive.skippedCount)
    }

    @Test
    fun `if every file fails the archive is not returned`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setResponseCode(500))

        val result = writer.write(planWithTwoFiles()) { }

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is CourseExportException.AllFilesFailed)
    }

    @Test
    fun `a plan without files produces a valid empty zip`() = runTest {
        val archive = writer.write(
            CourseExportPlan(
                courseName = "Acceso a datos",
                nodes = listOf(CourseExportNode.Folder("Tema 1/")),
            ),
        ) { }.getOrThrow()

        assertEquals(0, archive.fileCount)
        assertTrue(archive.file.length() > 0)
    }

    private fun planWithTwoFiles() = CourseExportPlan(
        courseName = "Acceso a datos",
        nodes = listOf(
            CourseExportNode.Folder("Tema 1/"),
            CourseExportNode.File("Tema 1/apuntes.pdf", server.url("/apuntes").toString()),
            CourseExportNode.File("Tema 1/practica.pdf", server.url("/practica").toString()),
        ),
    )
}
