package onion.gh0st.iMoodle.api.moodle.network

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Tests de [MoodleUploadClient].
 *
 * Verifican que el archivo viaja como `multipart`, que el token no se
 * expone en la URL y que los errores de Moodle se convierten en
 * resultados fallidos sin romper el flujo.
 */
@RunWith(RobolectricTestRunner::class)
class MoodleUploadClientTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var server: MockWebServer
    private lateinit var client: MoodleUploadClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = MoodleUploadClient(context, OkHttpClient())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `a successful upload returns the item id`() = runTest {
        server.enqueue(MockResponse().setBody("""[{"itemid":42,"filename":"apuntes.pdf"}]"""))

        val result = client.uploadFromFile(
            baseUrl = baseUrl(),
            token = "secreto",
            itemId = 0,
            file = uploadFile(),
            fileName = "apuntes.pdf",
        )

        assertEquals(42, result.getOrThrow())
    }

    @Test
    fun `the token travels in the body and not in the url`() = runTest {
        server.enqueue(MockResponse().setBody("""[{"itemid":1}]"""))

        client.uploadFromFile(
            baseUrl = baseUrl(),
            token = "secreto",
            itemId = 0,
            file = uploadFile(),
            fileName = "apuntes.pdf",
        )

        val request = server.takeRequest()
        assertEquals("/webservice/upload.php", request.path)
        assertTrue(!request.path!!.contains("secreto"))
        val body = request.body.readUtf8()
        assertTrue(body.contains("secreto"))
        assertTrue(body.contains("filearea"))
        assertTrue(body.contains("draft"))
    }

    @Test
    fun `a moodle error object is a failure`() = runTest {
        server.enqueue(MockResponse().setBody("""{"error":"Token inválido"}"""))

        val result = client.uploadFromFile(
            baseUrl = baseUrl(),
            token = "secreto",
            itemId = 0,
            file = uploadFile(),
            fileName = "apuntes.pdf",
        )

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("Token inválido"))
    }

    @Test
    fun `a per file error is a failure`() = runTest {
        server.enqueue(MockResponse().setBody("""[{"errortype":"fileexists"}]"""))

        val result = client.uploadFromFile(
            baseUrl = baseUrl(),
            token = "secreto",
            itemId = 0,
            file = uploadFile(),
            fileName = "apuntes.pdf",
        )

        assertTrue(result.isFailure)
    }

    @Test
    fun `an http error is a failure`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))

        val result = client.uploadFromFile(
            baseUrl = baseUrl(),
            token = "secreto",
            itemId = 0,
            file = uploadFile(),
            fileName = "apuntes.pdf",
        )

        assertTrue(result.isFailure)
    }

    @Test
    fun `an empty response is a failure`() = runTest {
        server.enqueue(MockResponse().setBody("[]"))

        val result = client.uploadFromFile(
            baseUrl = baseUrl(),
            token = "secreto",
            itemId = 0,
            file = uploadFile(),
            fileName = "apuntes.pdf",
        )

        assertTrue(result.isFailure)
    }

    private fun baseUrl() = server.url("").toString().trimEnd('/')

    private fun uploadFile(): File =
        File(context.cacheDir, "upload-test.txt").apply { writeText("contenido de prueba") }
}
