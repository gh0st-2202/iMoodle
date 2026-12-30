package onion.gh0st.iMoodle.data.files

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import onion.gh0st.iMoodle.api.moodle.auth.MoodleSessionProvider
import onion.gh0st.iMoodle.api.moodle.network.MoodleSession
import onion.gh0st.iMoodle.domain.model.course.CourseFile
import onion.gh0st.iMoodle.fakes.TestSessions
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests de [AndroidCourseFileCache].
 *
 * Comprueban la descarga atómica a la caché y que los errores no dejan
 * ficheros truncados que una app externa pueda abrir.
 */
@RunWith(RobolectricTestRunner::class)
class AndroidCourseFileCacheTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var server: MockWebServer
    private lateinit var cache: AndroidCourseFileCache

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val session = TestSessions.moodle()
        cache = AndroidCourseFileCache(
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
    fun `a file is downloaded to the cache`() = runTest {
        server.enqueue(MockResponse().setBody("contenido pdf"))

        val downloaded = cache.download(courseFile("apuntes.pdf"))

        assertEquals("contenido pdf", downloaded.readText())
        assertTrue(downloaded.exists())
        assertEquals("course_files", downloaded.parentFile!!.name)
        assertTrue(downloaded.name.endsWith("apuntes.pdf"))
    }

    @Test
    fun `an http error leaves no file`() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))

        val result = runCatching { cache.download(courseFile("apuntes.pdf")) }

        assertTrue(result.isFailure)
        assertNoPartialFiles()
    }

    @Test
    fun `an empty body leaves no file`() = runTest {
        server.enqueue(MockResponse().setBody(""))

        val result = runCatching { cache.download(courseFile("apuntes.pdf")) }

        assertTrue(result.isFailure)
        assertNoPartialFiles()
    }

    @Test
    fun `two downloads with the same name do not overwrite each other`() = runTest {
        server.enqueue(MockResponse().setBody("primero"))
        server.enqueue(MockResponse().setBody("segundo"))

        val first = cache.download(courseFile("apuntes.pdf"))
        val second = cache.download(courseFile("apuntes.pdf"))

        assertTrue(first.absolutePath != second.absolutePath)
        assertEquals("primero", first.readText())
        assertEquals("segundo", second.readText())
    }

    private fun courseFile(name: String) = CourseFile(
        fileName = name,
        fileUrl = server.url("/$name").toString(),
        fileSize = 10,
        mimeType = "application/pdf",
        timeModified = 0,
    )

    private fun assertNoPartialFiles() {
        val files = context.cacheDir.resolve("course_files").listFiles().orEmpty()
        assertTrue(files.none { file -> file.name.endsWith(".part") })
    }
}
