package onion.gh0st.iMoodle.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests de [MoodleGeoPattern].
 *
 * El patrón debe ser determinista (mismo curso, mismo dibujo), variar
 * entre cursos y devolver siempre un buffer fresco para Coil.
 */
@RunWith(RobolectricTestRunner::class)
class MoodleGeoPatternTest {

    @Test
    fun `the same course always produces the same svg`() {
        val first = MoodleGeoPattern.svgBytes("Acceso a datos", 7).readText()
        val second = MoodleGeoPattern.svgBytes("Acceso a datos", 7).readText()

        assertEquals(first, second)
    }

    @Test
    fun `different courses produce different svgs`() {
        val first = MoodleGeoPattern.svgBytes("Acceso a datos", 7).readText()
        val second = MoodleGeoPattern.svgBytes("Bases de datos", 8).readText()

        assertNotEquals(first, second)
    }

    @Test
    fun `the result is a complete svg`() {
        val svg = MoodleGeoPattern.svgBytes("Acceso a datos", 7).readText()

        assertTrue(svg.startsWith("<svg"))
        assertTrue(svg.endsWith("</svg>"))
        assertTrue(svg.contains("viewBox=\"0 0 1000 500\""))
    }

    @Test
    fun `each call returns a fresh buffer`() {
        val first = MoodleGeoPattern.svgBytes("Acceso a datos", 7)
        val second = MoodleGeoPattern.svgBytes("Acceso a datos", 7)

        assertEquals(0, first.position())
        assertEquals(0, second.position())
        assertEquals(first.remaining(), second.remaining())
        // Si se compartiera el mismo buffer, leer el primero agotaría el
        // segundo y esta comprobación fallaría.
        assertTrue(first.remaining() > 0)
        val firstText = ByteArray(first.remaining()).also { first.get(it) }
        val secondText = ByteArray(second.remaining()).also { second.get(it) }
        assertTrue(firstText.contentEquals(secondText))
    }

    private fun java.nio.ByteBuffer.readText(): String =
        String(ByteArray(remaining()).also { get(it) }, Charsets.UTF_8)
}
