package onion.gh0st.iMoodle.api.pasen.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests de [PasenEvaluableActsParser].
 *
 * Fijan la correspondencia con los DTO del APK
 * (`EvaluableActsActivityResponse`, `NoteResponse`,
 * `EvaluableActsDiaryScoreResponse`…) y los valores por defecto que
 * aplica `EvaluableActsResponseKt` cuando un campo falta.
 */
class PasenEvaluableActsParserTest {

    @Test
    fun `parses convocatorias subjects activities notes and diary scores`() {
        val result = PasenEvaluableActsParser.parse(VALID_JSON)

        assertEquals(1, result.size)
        with(result.single()) {
            assertEquals(7, id)
            assertEquals("1ª Evaluación", description)
            assertEquals("01/10/2026", startDate)
            assertEquals("20/12/2026", endDate)
            assertTrue(isActive)
            assertFalse(isFinal)
            assertEquals(1, criterions.size)
            assertEquals(3, criterions.single().screenCode)
            assertEquals("Criterio general", criterions.single().description)
            assertEquals(1, subjects.size)
        }

        with(result.single().subjects.single()) {
            assertEquals("Acceso a datos", name)
            assertEquals("García, Juan", professor)
            assertEquals(1, activities.size)
        }

        with(result.single().subjects.single().activities.single()) {
            assertEquals(10, id)
            assertEquals(2, order)
            assertEquals("01/10/2026", startDate)
            assertEquals("15/10/2026", endDate)
            assertEquals("08:00", startHour)
            assertEquals("09:00", endHour)
            assertEquals("Examen tema 1", descriptionActivity)
            assertEquals("Acceso a datos", subjectActivity)
            assertEquals("Examen", typeActivity)
            assertEquals("Pruebas escritas", category)
            assertEquals("Peso 30 %", categoryComment)
            assertEquals("Bases de datos", subjectDescription)
            assertEquals("Enunciado del examen", attachedDescription)
            assertEquals("Temas 1 y 2", detail)
            assertEquals("Traer calculadora", information)
            assertEquals("García, Juan", professor)
            assertEquals("8,5", note)
            assertEquals(1, notes.size)
            assertEquals("Criterio 1", notes.single().description)
            assertEquals(3, notes.single().screenCode)
            assertEquals("8,5", notes.single().note)
            assertEquals(1, diaryScores.size)
            assertEquals(4, actaOrder)
            assertTrue(isAttitude)
            assertEquals("01/09/2026", creationDate)
            assertTrue(isEvaluatedByCompetences)
            assertTrue(isFormativeProfessional)
            assertEquals("20", categoryId)
            assertEquals("30", publicationId)
            assertTrue(isCheck)
            assertTrue(isCurrent)
            assertTrue(isDiary)
            assertTrue(isForAll)
            assertTrue(isPostNote)
            assertTrue(isSchedule)
            assertTrue(usesQualificationModel)
            assertEquals("https://example.test/examen.pdf", url)
        }

        with(result.single().subjects.single().activities.single().diaryScores.single()) {
            assertEquals("9", note)
            assertEquals("Buen trabajo", comment)
            assertEquals("10/10/2026", deliveryDate)
            assertEquals("11/10/2026", informationDate)
            assertTrue(isPositive)
            assertFalse(isNegative)
            assertEquals(1, notes.size)
            assertEquals("Diario", notes.single().description)
            assertEquals("9", notes.single().note)
        }
    }

    @Test
    fun `uses the same defaults as the APK when fields are missing`() {
        val result = PasenEvaluableActsParser.parse(
            """
            {
              "success": false,
              "data": [
                {
                  "subjects": [
                    {
                      "activities": [
                        {"description_activity": "Actividad"}
                      ]
                    }
                  ]
                }
              ]
            }
            """.trimIndent(),
        )

        val evaluation = result.single()
        assertEquals(0, evaluation.id)
        assertEquals("", evaluation.description)
        assertEquals("", evaluation.startDate)
        assertEquals("", evaluation.endDate)
        assertFalse(evaluation.isActive)
        assertFalse(evaluation.isFinal)
        assertTrue(evaluation.criterions.isEmpty())
        val activity = evaluation.subjects.single().activities.single()
        assertEquals(0, activity.id)
        assertEquals(0, activity.order)
        assertEquals("Actividad", activity.descriptionActivity)
        assertEquals("", activity.note)
        assertTrue(activity.notes.isEmpty())
        assertTrue(activity.diaryScores.isEmpty())
        assertTrue(activity.isCheck)
        assertTrue(activity.isCurrent)
        assertTrue(activity.isDiary)
        assertTrue(activity.isPostNote)
        assertFalse(activity.isForAll)
        assertFalse(activity.isSchedule)
        assertFalse(activity.isAttitude)
        assertFalse(activity.isEvaluatedByCompetences)
        assertFalse(activity.isFormativeProfessional)
        assertFalse(activity.usesQualificationModel)
    }

    @Test
    fun `ignores success and returns empty when data is missing or empty`() {
        assertTrue(PasenEvaluableActsParser.parse("""{"success":false}""").isEmpty())
        assertTrue(PasenEvaluableActsParser.parse("""{"success":true,"data":[]}""").isEmpty())
    }

    @Test
    fun `skips non object entries inside arrays`() {
        val result = PasenEvaluableActsParser.parse(
            """
            {
              "data": [
                {
                  "description": "Final",
                  "subjects": [null, 3, {"name": "Programación", "activities": []}]
                },
                4
              ]
            }
            """.trimIndent(),
        )

        assertEquals(1, result.size)
        assertEquals("Final", result.single().description)
        assertEquals(1, result.single().subjects.size)
        assertEquals("Programación", result.single().subjects.single().name)
    }

    private companion object {
        const val VALID_JSON = """
            {
              "success": true,
              "data": [
                {
                  "id_announcement": 7,
                  "description": "1ª Evaluación",
                  "start_date": "01/10/2026",
                  "end_date": "20/12/2026",
                  "isActive": true,
                  "isFinal": false,
                  "criterions": [
                    {"screen_code": 3, "description": "Criterio general"}
                  ],
                  "subjects": [
                    {
                      "name": "Acceso a datos",
                      "professor": "García, Juan",
                      "activities": [
                        {
                          "id": 10,
                          "order": 2,
                          "start_date": "01/10/2026",
                          "end_date": "15/10/2026",
                          "start_hour": "08:00",
                          "end_hour": "09:00",
                          "description_activity": "Examen tema 1",
                          "subject_activity": "Acceso a datos",
                          "type_activity": "Examen",
                          "descriptionCatacteva": "Pruebas escritas",
                          "commentCatacteva": "Peso 30 %",
                          "description_materia": "Bases de datos",
                          "descriptionAttached": "Enunciado del examen",
                          "detail": "Temas 1 y 2",
                          "information": "Traer calculadora",
                          "professor": "García, Juan",
                          "note": "8,5",
                          "note_array": [
                            {"description": "Criterio 1", "screen_code": 3, "note": "8,5"}
                          ],
                          "diary_score": [
                            {
                              "note": "9",
                              "comment": "Buen trabajo",
                              "delivery_date": "10/10/2026",
                              "information_date": "11/10/2026",
                              "isPositive": true,
                              "isNegative": false,
                              "note_array": [
                                {"description": "Diario", "screen_code": 4, "note": "9"}
                              ]
                            }
                          ],
                          "acta_order": 4,
                          "attitude": true,
                          "creation_date": "01/09/2026",
                          "eva_combas": true,
                          "fp": true,
                          "idCatacteva": "20",
                          "id_pubAct": "30",
                          "isCheck": true,
                          "isCurrent": true,
                          "isDiary": true,
                          "isForAll": true,
                          "isPostNote": true,
                          "isSchedule": true,
                          "model_calification": true,
                          "url": "https://example.test/examen.pdf"
                        }
                      ]
                    }
                  ]
                }
              ]
            }
        """
    }
}
