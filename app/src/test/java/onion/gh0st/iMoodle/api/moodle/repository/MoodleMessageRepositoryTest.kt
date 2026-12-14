package onion.gh0st.iMoodle.api.moodle.repository

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import onion.gh0st.iMoodle.api.moodle.config.MoodleConfig
import onion.gh0st.iMoodle.api.moodle.network.MoodleApiClient
import onion.gh0st.iMoodle.api.moodle.network.MoodleParams
import onion.gh0st.iMoodle.api.moodle.network.TokenRefresher
import onion.gh0st.iMoodle.fakes.FakeSessionApiProvider
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Tests de [MoodleMessageRepository].
 *
 * Cubren las dos formas en que Moodle puede devolver el contador
 * (`3` o `{"count":3}`) y que un cuerpo inesperado no rompa la
 * sincronización de fondo.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MoodleMessageRepositoryTest {

    @Test
    fun `accepts a plain integer`() = runTest {
        val api = RecordingApiClient("3")
        val repository = MoodleMessageRepository(FakeSessionApiProvider(api))

        assertEquals(3, repository.getUnreadConversationsCount(42))
    }

    @Test
    fun `accepts a json object with count`() = runTest {
        val api = RecordingApiClient("""{"count":2}""")
        val repository = MoodleMessageRepository(FakeSessionApiProvider(api))

        assertEquals(2, repository.getUnreadConversationsCount(42))
    }

    @Test
    fun `sends the user id to Moodle`() = runTest {
        val api = RecordingApiClient("0")
        val repository = MoodleMessageRepository(FakeSessionApiProvider(api))

        repository.getUnreadConversationsCount(42)

        assertEquals(
            "core_message_get_unread_conversations_count",
            api.lastFunction,
        )
        assertEquals(mapOf("useridto" to "42"), api.lastParams)
    }

    @Test
    fun `an unexpected body counts as zero`() = runTest {
        val api = RecordingApiClient("vaya")
        val repository = MoodleMessageRepository(FakeSessionApiProvider(api))

        assertEquals(0, repository.getUnreadConversationsCount(null))
    }

    @Test
    fun `a negative response is clamped to zero`() = runTest {
        val api = RecordingApiClient("-5")
        val repository = MoodleMessageRepository(FakeSessionApiProvider(api))

        assertEquals(0, repository.getUnreadConversationsCount(42))
    }

    private class RecordingApiClient(
        private val response: String,
    ) : MoodleApiClient(
        client = OkHttpClient(),
        config = MoodleConfig(provinciaSlug = "cordoba"),
        tokenRefresher = TokenRefresher { null },
        initialToken = "token-de-prueba",
    ) {
        var lastFunction: String? = null
            private set

        var lastParams: Map<String, String> = emptyMap()
            private set

        override suspend fun callREST(function: String, params: MoodleParams): String {
            lastFunction = function
            lastParams = params.build()
            return response
        }
    }
}
