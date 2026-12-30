package onion.gh0st.iMoodle.api.moodle.repository

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import onion.gh0st.iMoodle.api.moodle.config.MoodleConfig
import onion.gh0st.iMoodle.api.moodle.network.MoodleApiClient
import onion.gh0st.iMoodle.api.moodle.network.MoodleParams
import onion.gh0st.iMoodle.api.moodle.network.TokenRefresher
import onion.gh0st.iMoodle.data.session.UserCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Tests de [MoodleUserRepository].
 *
 * Comprueban que la URL del avatar se normaliza a `pluginfile.php` sin
 * token, que las URLs relativas se resuelven contra la base de Moodle y
 * que las URLs de hosts externos no se tocan.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MoodleUserRepositoryTest {

    @Test
    fun `relative avatar url is resolved and canonicalized without token`() = runTest {
        val repo = repoWithPicture(
            "/webservice/pluginfile.php/123/user/icon/f1?token=abc&rev=2",
        )

        val user = repo.getUser(forceRefresh = true)

        assertEquals(
            "https://educacionadistancia.juntadeandalucia.es/centros/cordoba/pluginfile.php/123/user/icon/f1?rev=2",
            user.profileImageUrl,
        )
    }

    @Test
    fun `absolute moodle avatar url is canonicalized preserving other params`() = runTest {
        val repo = repoWithPicture(
            "https://educacionadistancia.juntadeandalucia.es/centros/cordoba/webservice/pluginfile.php/123/user/icon/f1?token=abc&forcedownload=1",
        )

        val user = repo.getUser(forceRefresh = true)

        assertEquals(
            "https://educacionadistancia.juntadeandalucia.es/centros/cordoba/pluginfile.php/123/user/icon/f1?forcedownload=1",
            user.profileImageUrl,
        )
    }

    @Test
    fun `foreign avatar url is left untouched`() = runTest {
        val foreign = "https://cdn.example.com/webservice/pluginfile.php/123/avatar.jpg?token=cdn"
        val repo = repoWithPicture(foreign)

        val user = repo.getUser(forceRefresh = true)

        assertEquals(foreign, user.profileImageUrl)
    }

    @Test
    fun `blank avatar url resolves to null`() = runTest {
        val repo = repoWithPicture("")

        val user = repo.getUser(forceRefresh = true)

        assertNull(user.profileImageUrl)
    }

    private fun repoWithPicture(userPictureUrl: String): MoodleUserRepository {
        val api = object : MoodleApiClient(
            client = OkHttpClient(),
            config = MoodleConfig(provinciaSlug = "cordoba"),
            tokenRefresher = TokenRefresher { null },
            initialToken = "test_token",
        ) {
            override suspend fun callREST(function: String, params: MoodleParams): String =
                """
                {
                  "userid": 7,
                  "username": "ana",
                  "firstname": "Ana",
                  "lastname": "García",
                  "fullname": "Ana García",
                  "email": "ana@example.com",
                  "userpictureurl": "$userPictureUrl"
                }
                """.trimIndent()
        }
        return MoodleUserRepository(api, UserCache())
    }
}
