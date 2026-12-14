package onion.gh0st.iMoodle.data.update

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import onion.gh0st.iMoodle.domain.model.update.AppUpdate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests de [GitHubUpdateRepository].
 *
 * Redirigen las peticiones al repositorio oficial hacia un
 * `MockWebServer` con un interceptor, sin tocar la URL real.
 */
@RunWith(RobolectricTestRunner::class)
class GitHubUpdateRepositoryTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var server: MockWebServer
    private lateinit var repository: GitHubUpdateRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val rewrittenUrl = server.url("/request")
                chain.proceed(chain.request().newBuilder().url(rewrittenUrl).build())
            }
            .build()
        repository = GitHubUpdateRepository(client, context)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `a newer release with an apk is offered`() = runTest {
        server.enqueue(jsonResponse(newerRelease()))

        val update = repository.checkForUpdates().getOrThrow()

        assertEquals("99.0.0", update?.versionName)
        assertEquals("Novedades", update?.changelog)
        assertTrue(update!!.downloadUrl.startsWith(TRUSTED_DOWNLOAD_PREFIX))
    }

    @Test
    fun `a release without body has an empty changelog`() = runTest {
        server.enqueue(jsonResponse(newerRelease(body = null)))

        val update = repository.checkForUpdates().getOrThrow()

        assertEquals("", update?.changelog)
    }

    @Test
    fun `an older release is not offered`() = runTest {
        server.enqueue(
            jsonResponse(
                """
                {"tag_name":"v0.0.1","body":"","assets":[]}
                """.trimIndent(),
            ),
        )

        assertNull(repository.checkForUpdates().getOrThrow())
    }

    @Test
    fun `a release without a trusted apk is not offered`() = runTest {
        server.enqueue(
            jsonResponse(
                """
                {
                  "tag_name":"v99.0.0",
                  "body":"",
                  "assets":[{"name":"app.apk","browser_download_url":"https://evil.example/app.apk"}]
                }
                """.trimIndent(),
            ),
        )

        assertNull(repository.checkForUpdates().getOrThrow())
    }

    @Test
    fun `an http error is returned as failure`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))

        assertTrue(repository.checkForUpdates().isFailure)
    }

    @Test
    fun `an untrusted download url is rejected`() = runTest {
        val update = AppUpdate(
            versionName = "99.0.0",
            changelog = "",
            downloadUrl = "https://evil.example/app.apk",
        )

        assertTrue(repository.downloadUpdate(update).isFailure)
    }

    @Test
    fun `a trusted apk is downloaded to the cache`() = runTest {
        server.enqueue(MockResponse().setBody("apk-bytes"))
        val update = AppUpdate(
            versionName = "99.0.0",
            changelog = "",
            downloadUrl = "$TRUSTED_DOWNLOAD_PREFIX/v99/app.apk",
        )

        val file = repository.downloadUpdate(update).getOrThrow()

        assertEquals("apk-bytes", file.readText())
        assertTrue(file.exists())
        assertTrue(file.parentFile!!.name == GitHubUpdateRepository.UPDATES_DIRECTORY)
    }

    private fun jsonResponse(body: String) = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody(body)

    private fun newerRelease(body: String? = "\"Novedades\"") = """
        {
          "tag_name": "v99.0.0",
          "body": $body,
          "assets": [
            {
              "name": "iMoodle.apk",
              "browser_download_url": "${TRUSTED_DOWNLOAD_PREFIX}v99/iMoodle.apk"
            }
          ]
        }
    """.trimIndent()

    private companion object {
        const val TRUSTED_DOWNLOAD_PREFIX =
            "https://github.com/gh0st-2202/iMoodle/releases/download/"
    }
}
