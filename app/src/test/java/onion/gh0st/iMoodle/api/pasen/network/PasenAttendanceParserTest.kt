package onion.gh0st.iMoodle.api.pasen.network

import onion.gh0st.iMoodle.domain.model.pasen.PasenAbsenceState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests de [PasenAttendanceParser].
 *
 * El fixture principal reproduce la respuesta real de
 * `get-faltas` capturada el 2026-12-13 (secciones mensuales con
 * `items[]`). El resto de tests cubre las variantes toleradas por
 * el parser mientras el esquema documentado no se firme.
 */
class PasenAttendanceParserTest {

    @Test
    fun `parses the captured real response with a section and items`() {
        val absences = PasenAttendanceParser.parse(readFixture())

        assertEquals(3, absences.size)
        with(absences[0]) {
            assertEquals("20/11/2026", date)
            assertEquals("Asignatura de ejemplo A", subject)
            assertEquals("", type)
            assertEquals(false, isJustified)
            assertFalse(isPending)
            assertNull(reason)
            assertNull(hours)
            assertNull(teacher)
            assertEquals("8:30 - 9:30", timeSlot)
            assertFalse(isFullDay)
            assertEquals("1001", rawFields["codeabsence"])
            assertEquals("false", rawFields["canjustified"])
            assertFalse(rawFields.containsKey("dateabsence"))
            assertFalse(rawFields.containsKey("subject"))
            assertFalse(rawFields.containsKey("section"))
            assertFalse(rawFields.containsKey("typetext"))
        }
        with(absences[1]) {
            assertEquals("Asignatura de ejemplo B", subject)
            assertEquals(true, isJustified)
            assertEquals("Cita médica", reason)
            assertEquals("13:00 - 14:00", timeSlot)
        }
        with(absences[2]) {
            assertEquals("", subject)
            assertEquals(true, isJustified)
            assertEquals("Día completo", timeSlot)
            assertTrue(isFullDay)
        }
    }

    @Test
    fun `real section items detect delays and strip status labels`() {
        val absences = PasenAttendanceParser.parse(
            """
            {
              "success": true,
              "data": [
                {
                  "section": "noviembre 2026",
                  "items": [
                    {
                      "type": "I",
                      "subject": "A",
                      "dateabsence": "20/11/2026",
                      "motive": "",
                      "typetext": "Injustificada"
                    },
                    {
                      "type": "J",
                      "subject": "B",
                      "dateabsence": "21/11/2026",
                      "motive": "Cita médica",
                      "typetext": "Justificada"
                    },
                    {
                      "type": "R",
                      "subject": "C",
                      "dateabsence": "22/11/2026",
                      "motive": "",
                      "typetext": "Retraso"
                    }
                  ]
                }
              ]
            }
            """,
        )

        assertEquals(3, absences.size)
        assertEquals("A", absences[0].subject)
        assertEquals("B", absences[1].subject)
        assertEquals("C", absences[2].subject)
        assertEquals(false, absences[0].isJustified)
        assertEquals(true, absences[1].isJustified)
        assertNull(absences[2].isJustified)
        assertEquals("Cita médica", absences[1].reason)
        assertEquals("", absences[0].type)
        assertEquals("", absences[1].type)
        assertEquals("", absences[2].type)
        assertFalse(absences[0].isDelay)
        assertFalse(absences[1].isDelay)
        assertTrue(absences[2].isDelay)
    }

    @Test
    fun `a justification code with a non justified type marks the absence as pending`() {
        val absences = PasenAttendanceParser.parse(
            """
            {
              "success": true,
              "data": [
                {
                  "type": "I",
                  "subject": "Itinerario Personal para la Empleabilidad II",
                  "dateabsence": "20/11/2026",
                  "motive": "",
                  "typetext": "Pendiente de validación",
                  "section": "8:30 - 9:30",
                  "codejustification": "1234",
                  "codemotive": "",
                  "canjustified": false
                }
              ]
            }
            """,
        )

        with(absences.single()) {
            assertTrue(isPending)
            assertNull(isJustified)
            assertEquals(PasenAbsenceState.PENDING, state)
            assertEquals("", type)
            assertEquals("8:30 - 9:30", timeSlot)
            assertFalse(rawFields.containsKey("codejustification"))
        }
    }

    @Test
    fun `a justified type wins over the justification code`() {
        val absences = PasenAttendanceParser.parse(
            """
            {
              "success": true,
              "data": [
                {
                  "type": "J",
                  "subject": "Programación",
                  "dateabsence": "21/11/2026",
                  "typetext": "Justificada",
                  "codejustification": "1234"
                }
              ]
            }
            """,
        )

        with(absences.single()) {
            assertFalse(isPending)
            assertEquals(true, isJustified)
            assertEquals(PasenAbsenceState.JUSTIFIED, state)
        }
    }

    @Test
    fun `the pending label is detected even without a justification code`() {
        val absences = PasenAttendanceParser.parse(
            """
            {
              "success": true,
              "data": [
                {
                  "type": "I",
                  "subject": "Acceso a datos",
                  "dateabsence": "22/11/2026",
                  "typetext": "Falta pendiente de validar"
                }
              ]
            }
            """,
        )

        with(absences.single()) {
            assertTrue(isPending)
            assertNull(isJustified)
            assertEquals(PasenAbsenceState.PENDING, state)
            assertEquals("Falta", type)
        }
    }

    @Test
    fun `empty data returns an empty list`() {
        val absences = PasenAttendanceParser.parse("""{"success":true,"data":[]}""")

        assertTrue(absences.isEmpty())
    }

    @Test
    fun `a non successful envelope returns an empty list`() {
        val absences = PasenAttendanceParser.parse(
            """{"success":false,"message":"No tiene acceso a esta operación."}""",
        )

        assertTrue(absences.isEmpty())
    }

    @Test
    fun `data as an object with absences is supported`() {
        val absences = PasenAttendanceParser.parse(
            """
            {
              "success": true,
              "data": {
                "absences": [
                  {
                    "fecha": "05/12/2026",
                    "materia": "Programación",
                    "tipo": "Falta",
                    "justificada": false,
                    "horas": "2 horas"
                  },
                  {
                    "fecha": "06/12/2026",
                    "asignatura": "Acceso a datos",
                    "tipo": "Retraso",
                    "justificada": true
                  }
                ]
              }
            }
            """,
        )

        assertEquals(2, absences.size)
        assertEquals("05/12/2026", absences[0].date)
        assertEquals("Programación", absences[0].subject)
        assertEquals(false, absences[0].isJustified)
        assertEquals(2, absences[0].hours)
        assertTrue(absences[1].isDelay)
    }

    @Test
    fun `data as an object with faltas is supported`() {
        val absences = PasenAttendanceParser.parse(
            """
            {
              "success": true,
              "data": {
                "faltas": [
                  {
                    "date": "07/12/2026",
                    "subject": "Desarrollo de interfaces",
                    "type": "Falta",
                    "isJustified": true
                  }
                ]
              }
            }
            """,
        )

        assertEquals(1, absences.size)
        assertEquals(true, absences.single().isJustified)
    }

    @Test
    fun `unknown fields are preserved in rawFields`() {
        val absences = PasenAttendanceParser.parse(
            """
            {
              "success": true,
              "data": [
                {
                  "date": "08/12/2026",
                  "subject": "Programación",
                  "type": "Falta",
                  "justified": false,
                  "campoRaro": "Llegó tarde",
                  "extra": 42
                }
              ]
            }
            """,
        )

        assertEquals("Llegó tarde", absences.single().rawFields["campoRaro"])
        assertEquals("42", absences.single().rawFields["extra"])
        assertFalse(absences.single().rawFields.containsKey("date"))
        assertFalse(absences.single().rawFields.containsKey("subject"))
    }

    @Test
    fun `justification can be inferred from the type text`() {
        val absences = PasenAttendanceParser.parse(
            """
            {
              "success": true,
              "data": [
                {"date": "09/12/2026", "subject": "A", "type": "Falta sin justificar"},
                {"date": "10/12/2026", "subject": "B", "type": "Falta justificada"}
              ]
            }
            """,
        )

        assertEquals(false, absences[0].isJustified)
        assertEquals(true, absences[1].isJustified)
    }

    @Test
    fun `missing optional fields are restored as null or empty`() {
        val absences = PasenAttendanceParser.parse(
            """{"success":true,"data":[{"date":"11/12/2026","subject":"A"}]}""",
        )

        with(absences.single()) {
            assertEquals("", type)
            assertNull(isJustified)
            assertNull(reason)
            assertNull(hours)
            assertNull(teacher)
            assertNull(timeSlot)
            assertTrue(rawFields.isEmpty())
        }
    }

    @Test
    fun `a data object without a known array returns an empty list`() {
        val absences = PasenAttendanceParser.parse(
            """{"success":true,"data":{"enrollment":"123","meta":{}}}""",
        )

        assertTrue(absences.isEmpty())
    }

    /**
     * Lee el fixture de faltas.
     *
     * @return Contenido del JSON de prueba.
     */
    private fun readFixture(): String =
        checkNotNull(javaClass.getResourceAsStream("/fixtures/pasen_faltas.json")) {
            "No se encontró el fixture pasen_faltas.json"
        }.bufferedReader().use { reader -> reader.readText() }
}
