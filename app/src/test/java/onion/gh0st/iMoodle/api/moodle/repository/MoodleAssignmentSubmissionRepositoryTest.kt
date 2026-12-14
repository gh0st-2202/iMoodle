package onion.gh0st.iMoodle.api.moodle.repository

import android.content.Context
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import onion.gh0st.iMoodle.api.moodle.auth.MoodleSessionProvider
import onion.gh0st.iMoodle.api.moodle.config.MoodleConfig
import onion.gh0st.iMoodle.api.moodle.network.MoodleApiClient
import onion.gh0st.iMoodle.api.moodle.network.MoodleSession
import onion.gh0st.iMoodle.api.moodle.network.TokenRefresher
import onion.gh0st.iMoodle.domain.model.assignment.AssignmentSubmission
import onion.gh0st.iMoodle.fakes.FakeHttp
import onion.gh0st.iMoodle.fakes.FakeSessionApiProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.CookieManager
import java.net.URLDecoder

/**
 * Tests de [MoodleAssignmentSubmissionRepository] centrados en el envío
 * a calificar.
 *
 * Cubren el bug por el que una tarea con «Require students click submit
 * button» desactivado (`submissiondrafts = 0`) se guardaba correctamente
 * y aun así se mostraba un error: `save_submission` ya la dejaba como
 * enviada y el `submit_for_grading` posterior devolvía un aviso de
 * «submissions closed». Ahora ese segundo paso solo se hace cuando la
 * tarea lo necesita.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MoodleAssignmentSubmissionRepositoryTest {

    @Test
    fun `submission that submits on save does not call submit for grading`() = runTest {
        val calls = mutableListOf<String>()
        val repo = repo(calls)

        val result = repo.submit(submission(requiresSubmitButton = false))

        assertTrue("La entrega debe guardarse correctamente", result.isSuccess)
        assertEquals(
            listOf("core_webservice_get_site_info", "mod_assign_save_submission"),
            calls,
        )
    }

    @Test
    fun `submission that requires the button is sent for grading`() = runTest {
        val calls = mutableListOf<String>()
        val repo = repo(calls)

        val result = repo.submit(submission(requiresSubmitButton = true))

        assertTrue("La entrega debe enviarse correctamente", result.isSuccess)
        assertEquals(
            listOf(
                "core_webservice_get_site_info",
                "mod_assign_save_submission",
                "mod_assign_submit_for_grading",
            ),
            calls,
        )
    }

    @Test
    fun `warnings from submit for grading are reported as an error`() = runTest {
        val calls = mutableListOf<String>()
        val repo = repo(calls) { function ->
            if (function == "mod_assign_submit_for_grading") {
                """[{"warningcode":"couldnotsubmitforgrading","message":"Las entregas están cerradas"}]"""
            } else {
                "[]"
            }
        }

        val result = repo.submit(submission(requiresSubmitButton = true))

        assertTrue("Moodle rechazó el envío", result.isFailure)
        assertEquals(
            "Las entregas están cerradas",
            result.exceptionOrNull()?.message,
        )
    }

    // --- Helpers ---

    /**
     * Construye el repositorio con respuestas falsas de Moodle.
     *
     * @param calls Lista donde se anota cada función llamada, en orden.
     * @param response Cuerpo que devuelve cada función (por defecto `[]`).
     */
    private fun repo(
        calls: MutableList<String>,
        response: (function: String) -> String = { "[]" },
    ): MoodleAssignmentSubmissionRepository {
        val client = FakeHttp.client { request ->
            val function = request.function()
            calls += function
            FakeHttp.response(request, response(function))
        }
        val api = MoodleApiClient(
            client = client,
            config = MoodleConfig(provinciaSlug = "cordoba"),
            tokenRefresher = TokenRefresher { null },
            initialToken = "test_token",
        )
        val sessionProvider = object : MoodleSessionProvider {
            override fun currentSession(): MoodleSession =
                MoodleSession("alumno", CookieManager(), client, api)
        }
        return MoodleAssignmentSubmissionRepository(
            context = mockk<Context>(relaxed = true),
            sessionApi = FakeSessionApiProvider(api),
            moodleSessionProvider = sessionProvider,
        )
    }

    /**
     * Extrae la función de Moodle de una petición, venga en la URL (`GET`)
     * o en el cuerpo del formulario (`POST`).
     *
     * @param request Petición HTTP.
     * @return El `wsfunction` solicitado.
     */
    private fun Request.function(): String =
        url.queryParameter("wsfunction")
            ?: body?.let { body ->
                val buffer = Buffer()
                body.writeTo(buffer)
                buffer.readUtf8()
                    .split("&")
                    .firstOrNull { part -> part.startsWith("wsfunction=") }
                    ?.substringAfter("=")
                    ?.let { value -> URLDecoder.decode(value, Charsets.UTF_8.name()) }
            }
            ?: error("Petición sin wsfunction")

    /**
     * Construye una entrega de solo texto.
     *
     * @param requiresSubmitButton Si hay que enviarla a calificar después
     *   de guardarla.
     * @return La entrega de prueba.
     */
    private fun submission(requiresSubmitButton: Boolean) = AssignmentSubmission(
        assignmentId = 500,
        courseId = 1,
        cmId = 42,
        onlineText = "hola",
        newFileUris = emptyList(),
        requiresSubmitButton = requiresSubmitButton,
    )
}
