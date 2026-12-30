package onion.gh0st.iMoodle.api.moodle.repository

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import onion.gh0st.iMoodle.api.moodle.config.MoodleConfig
import onion.gh0st.iMoodle.api.moodle.network.MoodleApiClient
import onion.gh0st.iMoodle.api.moodle.network.MoodleApiException
import onion.gh0st.iMoodle.api.moodle.network.TokenRefresher
import onion.gh0st.iMoodle.fakes.FakeHttp
import onion.gh0st.iMoodle.fakes.FakeSessionApiProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * Tests de [MoodleAssignmentRepository].
 *
 * Cubre especialmente el bug P0 #3: si `get_submission_status` falla,
 * el detalle se construye igualmente con `statusUnknown = true` para
 * que la UI muestre "Estado desconocido" en lugar de "Sin entregar".
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MoodleAssignmentRepositoryTest {

    @Test
    fun `detail with submission status fills grade and submission fields`() = runTest {
        val repo = repo(assignments = ASSIGNMENTS_JSON, submission = SUBMISSION_JSON)

        val detail = repo.getAssignmentDetail(courseId = 1, assignmentId = 500)

        assertNotNull(detail)
        detail!!
        assertEquals(500, detail.id)
        assertEquals("Tarea 1", detail.name)
        assertEquals("submitted", detail.submissionStatus)
        assertEquals(7.5, detail.submissionGrade!!, 0.001)
        assertEquals("7,5 / 10", detail.gradeDisplay)
        assertTrue(detail.submissionGraded)
        assertFalse(detail.statusUnknown)
        assertEquals("<p>Buen trabajo</p>", detail.feedbackComment)
        assertEquals(1, detail.gradedFiles.size)
        assertEquals("corregido.pdf", detail.gradedFiles.single().fileName)
        assertEquals(
            "https://educacionadistancia.juntadeandalucia.es/pluginfile.php/1/corregido.pdf?forcedownload=1",
            detail.gradedFiles.single().fileUrl,
        )
        assertEquals("enunciado.pdf", detail.files.single().fileName)
        assertEquals(
            "https://educacionadistancia.juntadeandalucia.es/pluginfile.php/1/enunciado.pdf?rev=4",
            detail.files.single().fileUrl,
        )
        assertEquals("entrega.pdf", detail.submissionFiles.single().fileName)
        assertEquals(
            "https://educacionadistancia.juntadeandalucia.es/pluginfile.php/1/entrega.pdf",
            detail.submissionFiles.single().fileUrl,
        )
    }

    @Test
    fun `submission status failure marks the detail as statusUnknown`() = runTest {
        val repo = repo(assignments = ASSIGNMENTS_JSON, submission = null)

        val detail = repo.getAssignmentDetail(courseId = 1, assignmentId = 500)

        assertNotNull(detail)
        detail!!
        assertEquals(500, detail.id)
        assertNull(detail.submissionStatus)
        assertNull(detail.submissionGrade)
        assertNull(detail.gradeDisplay)
        assertFalse(detail.submissionGraded)
        assertTrue("El estado debe marcarse como desconocido", detail.statusUnknown)
    }

    @Test
    fun `unknown assignment returns null`() = runTest {
        val repo = repo(assignments = ASSIGNMENTS_JSON, submission = SUBMISSION_JSON)

        assertNull(repo.getAssignmentDetail(courseId = 1, assignmentId = 999))
    }

    @Test
    fun `due date in the past without cutoff still allows submission`() = runTest {
        val now = System.currentTimeMillis() / 1000
        val repo = repo(
            assignments = assignmentsJson(dueDate = now - 3600),
            submission = submissionJson(),
        )

        val detail = repo.getAssignmentDetail(courseId = 1, assignmentId = 500)

        assertTrue(detail!!.canSubmit)
    }

    @Test
    fun `cutoff date in the past blocks submission`() = runTest {
        val now = System.currentTimeMillis() / 1000
        val repo = repo(
            assignments = assignmentsJson(dueDate = now - 7200, cutoffDate = now - 3600),
            submission = submissionJson(),
        )

        val detail = repo.getAssignmentDetail(courseId = 1, assignmentId = 500)

        assertFalse(detail!!.canSubmit)
    }

    @Test
    fun `extension after cutoff allows submission`() = runTest {
        val now = System.currentTimeMillis() / 1000
        val repo = repo(
            assignments = assignmentsJson(dueDate = now - 7200, cutoffDate = now - 3600),
            submission = submissionJson(extensionDueDate = now + 3600),
        )

        val detail = repo.getAssignmentDetail(courseId = 1, assignmentId = 500)

        assertTrue(detail!!.canSubmit)
    }

    @Test
    fun `submission before allow from date is blocked`() = runTest {
        val now = System.currentTimeMillis() / 1000
        val repo = repo(
            assignments = assignmentsJson(dueDate = now + 3600, allowFrom = now + 1800),
            submission = submissionJson(),
        )

        val detail = repo.getAssignmentDetail(courseId = 1, assignmentId = 500)

        assertFalse(detail!!.canSubmit)
    }

    @Test
    fun `locked submission blocks even with open dates`() = runTest {
        val now = System.currentTimeMillis() / 1000
        val repo = repo(
            assignments = assignmentsJson(dueDate = now - 3600),
            submission = submissionJson(locked = true),
        )

        val detail = repo.getAssignmentDetail(courseId = 1, assignmentId = 500)

        assertFalse(detail!!.canSubmit)
    }

    @Test
    fun `http error on assignments propagates as MoodleApiException`() = runTest {
        val client = FakeHttp.client { request ->
            FakeHttp.response(request, "<html>oops</html>", code = 500)
        }
        val repo = MoodleAssignmentRepository(FakeSessionApiProvider(api(client)))

        val exception = runCatching {
            repo.getAssignmentDetail(courseId = 1, assignmentId = 500)
        }.exceptionOrNull()

        assertTrue(exception is MoodleApiException)
    }

    @Test
    fun `assignment with submit button requires submit for grading`() = runTest {
        val repo = repo(
            assignments = assignmentsJson(submissionDrafts = 1),
            submission = submissionJson(),
        )

        val detail = repo.getAssignmentDetail(courseId = 1, assignmentId = 500)

        assertTrue(detail!!.requiresSubmitButton)
    }

    @Test
    fun `assignment that submits on save does not require submit for grading`() = runTest {
        val repo = repo(
            assignments = assignmentsJson(submissionDrafts = 0),
            submission = submissionJson(),
        )

        val detail = repo.getAssignmentDetail(courseId = 1, assignmentId = 500)

        assertFalse(detail!!.requiresSubmitButton)
    }

    // --- Helpers ---

    /**
     * Construye el repositorio con respuestas pregrabadas.
     *
     * @param assignments JSON a devolver para `mod_assign_get_assignments`
     *   (o `null` para simular error de red).
     * @param submission JSON a devolver para
     *   `mod_assign_get_submission_status` (o `null` para simular error
     *   de red).
     */
    private fun repo(
        assignments: String?,
        submission: String?,
    ): MoodleAssignmentRepository {
        val client = FakeHttp.client { request ->
            check(request.method == "POST") { "Se esperaba POST: ${request.url}" }
            val token = formValue(request, "wstoken")
            val function = formValue(request, "wsfunction")
            val format = formValue(request, "moodlewsrestformat")
            check(token == "test_token") { "wstoken inesperado: $token" }
            check(format == "json") { "moodlewsrestformat inesperado: $format" }
            when (function) {
                "mod_assign_get_assignments" ->
                    if (assignments == null) throw IOException("offline")
                    else FakeHttp.response(request, assignments)

                "mod_assign_get_submission_status" ->
                    if (submission == null) throw IOException("offline")
                    else FakeHttp.response(request, submission)

                else -> error("wsfunction inesperado: $function")
            }
        }
        return MoodleAssignmentRepository(FakeSessionApiProvider(api(client)))
    }

    /**
     * Lee el valor de un campo del cuerpo de una petición `POST`.
     *
     * @param request Petición con cuerpo `application/x-www-form-urlencoded`.
     * @param name Nombre del campo.
     * @return El valor enviado, o `null` si no existe.
     */
    private fun formValue(request: Request, name: String): String? {
        val form = request.body as? FormBody ?: return null
        val index = (0 until form.size).firstOrNull { form.name(it) == name } ?: return null
        return form.value(index)
    }

    private fun api(client: OkHttpClient): MoodleApiClient = MoodleApiClient(
        client = client,
        config = MoodleConfig(provinciaSlug = "cordoba"),
        tokenRefresher = TokenRefresher { null },
        initialToken = "test_token",
    )

    /**
     * Construye la respuesta de `mod_assign_get_assignments` con las
     * fechas indicadas.
     *
     * @param dueDate Fecha límite en segundos, o `0` si no hay.
     * @param allowFrom Apertura de entregas en segundos, o `0`.
     * @param cutoffDate Cierre duro en segundos, o `0`.
     * @param submissionDrafts `1` si la tarea exige pulsar «Entregar», `0` si se envía al guardar.
     */
    private fun assignmentsJson(
        dueDate: Long = 0,
        allowFrom: Long = 0,
        cutoffDate: Long = 0,
        submissionDrafts: Int = 1,
    ): String = """
        {
          "courses": [
            {
              "id": 1,
              "assignments": [
                {
                  "id": 500, "course": 1, "name": "Tarea 1",
                  "intro": "<p>Enunciado</p>",
                  "duedate": $dueDate,
                  "allowsubmissionsfromdate": $allowFrom,
                  "cutoffdate": $cutoffDate,
                  "submissiondrafts": $submissionDrafts,
                  "grade": 10.0
                }
              ]
            }
          ]
        }
    """

    /**
     * Construye una respuesta de `mod_assign_get_submission_status` sin
     * entrega previa, para probar el cálculo de `canSubmit`.
     *
     * @param canSubmit Valor de `lastattempt.cansubmit`.
     * @param locked Valor de `lastattempt.locked`.
     * @param extensionDueDate Extensión concedida en segundos, o `0`.
     */
    private fun submissionJson(
        canSubmit: Boolean = false,
        locked: Boolean = false,
        extensionDueDate: Long = 0,
    ): String = """
        {
          "lastattempt": {
            "graded": false,
            "locked": $locked,
            "cansubmit": $canSubmit,
            "extensionduedate": $extensionDueDate
          }
        }
    """

    private companion object {
        const val ASSIGNMENTS_JSON = """
            {
              "courses": [
                {
                  "id": 1,
                  "assignments": [
                    {
                      "id": 500, "course": 1, "name": "Tarea 1",
                      "intro": "<p>Enunciado</p>",
                      "duedate": 1800000000,
                      "allowsubmissionsfromdate": 1700000000,
                      "cutoffdate": 0,
                      "grade": 10.0,
                      "introattachments": [
                        {
                          "filename": "enunciado.pdf",
                          "fileurl": "https://educacionadistancia.juntadeandalucia.es/webservice/pluginfile.php/1/enunciado.pdf?token=legacy-token&rev=4",
                          "filesize": 1111,
                          "mimetype": "application/pdf",
                          "timemodified": 1790000000
                        }
                      ]
                    }
                  ]
                }
              ]
            }
        """

        const val SUBMISSION_JSON = """
            {
              "lastattempt": {
                "submission": {
                  "id": 9001,
                  "status": "submitted",
                  "timemodified": 1790000000,
                  "plugins": [
                    {
                      "type": "file",
                      "name": "Archivos",
                      "fileareas": [
                        {
                          "area": "submission_files",
                          "files": [
                            {
                              "filename": "entrega.pdf",
                              "fileurl": "https://educacionadistancia.juntadeandalucia.es/webservice/pluginfile.php/1/entrega.pdf?token=legacy-token",
                              "filesize": 2222,
                              "mimetype": "application/pdf",
                              "timemodified": 1790000000
                            }
                          ]
                        }
                      ]
                    }
                  ]
                },
                "graded": true,
                "cansubmit": false
              },
              "feedback": {
                "grade": {"grade": 7.5},
                "gradefordisplay": "7,5 / 10",
                "plugins": [
                  {
                    "type": "comments",
                    "name": "Comentarios",
                    "editorfields": [
                      {
                        "name": "comments",
                        "description": "Comentarios",
                        "text": "<p>Buen trabajo</p>",
                        "format": 1
                      }
                    ]
                  },
                  {
                    "type": "file",
                    "name": "Archivos",
                    "fileareas": [
                      {
                        "area": "feedback_files",
                        "files": [
                          {
                            "filename": "corregido.pdf",
                            "fileurl": "https://educacionadistancia.juntadeandalucia.es/webservice/pluginfile.php/1/corregido.pdf?token=legacy-token&forcedownload=1",
                            "filesize": 1234,
                            "mimetype": "application/pdf",
                            "timemodified": 1790000000
                          }
                        ]
                      }
                    ]
                  }
                ]
              }
            }
        """
    }
}
