package onion.gh0st.iMoodle.data.files

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import onion.gh0st.iMoodle.fakes.TestSessions
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream

/**
 * Tests de la descarga extraída de [MoodleFileDownloadWorker].
 *
 * Comprueban la petición HTTP con el cliente de sesión, la copia del
 * cuerpo, el tipo MIME y el tratamiento de errores usando
 * `MockWebServer`. La escritura en `MediaStore`/Descargas queda fuera de
 * estos tests porque requiere APIs de Android; la lógica de red y copia
 * es la misma función [downloadFileTo].
 */
class MoodleFileDownloadWorkerTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `downloads the body and reports content type and progress`() = runTest {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/pdf; charset=utf-8")
                .setBody("contenido pdf"),
        )
        val url = server.url(
            "/pluginfile.php/1/mod_resource/content/0/apuntes.pdf",
        ).toString()
        val output = ByteArrayOutputStream()
        val progress = mutableListOf<Pair<Long, Long>>()

        val downloaded = downloadFileTo(
            session = TestSessions.moodle(),
            fileUrl = url,
            output = output,
            onProgress = { bytes, total -> progress += bytes to total },
        )

        assertEquals("application/pdf", downloaded.mimeType)
        assertEquals("contenido pdf".toByteArray().size.toLong(), downloaded.bytesWritten)
        assertEquals("contenido pdf", output.toString(Charsets.UTF_8.name()))
        assertEquals(
            "/pluginfile.php/1/mod_resource/content/0/apuntes.pdf",
            server.takeRequest().path,
        )
        assertTrue(progress.isNotEmpty())
        assertEquals("contenido pdf".toByteArray().size.toLong(), progress.last().first)
        assertEquals("contenido pdf".toByteArray().size.toLong(), progress.last().second)
    }

    @Test
    fun `uses application octet stream when the response has no content type`() = runTest {
        server.enqueue(MockResponse().setBody("datos"))
        val output = ByteArrayOutputStream()

        val downloaded = downloadFileTo(
            session = TestSessions.moodle(),
            fileUrl = server.url("/archivo").toString(),
            output = output,
        )

        assertEquals("application/octet-stream", downloaded.mimeType)
        assertEquals("datos", output.toString(Charsets.UTF_8.name()))
    }

    @Test
    fun `an http error fails without writing the body`() = runTest {
        server.enqueue(MockResponse().setResponseCode(404).setBody("no existe"))
        val output = ByteArrayOutputStream()

        val result = runCatching {
            downloadFileTo(
                session = TestSessions.moodle(),
                fileUrl = server.url("/archivo").toString(),
                output = output,
            )
        }

        assertTrue(result.isFailure)
        assertTrue(output.size() == 0)
    }
}
