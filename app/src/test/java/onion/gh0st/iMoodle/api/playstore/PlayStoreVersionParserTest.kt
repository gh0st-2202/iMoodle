package onion.gh0st.iMoodle.api.playstore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Tests de [PlayStoreVersionParser].
 *
 * Fijan el formato que usa Google Play para publicar la versión y
 * documentan qué ocurre si la página cambia.
 */
class PlayStoreVersionParserTest {

    @Test
    fun `extrae la version del bloque AF_initDataCallback`() {
        val html = """
            <script>AF_initDataCallback({key: 'ds:5', hash: '1',
            data:[[["12.11.0"]]], sideChannel: {}});</script>
        """.trimIndent()

        assertEquals("12.11.0", PlayStoreVersionParser.parse(html))
    }

    @Test
    fun `devuelve null si la ficha no contiene la version`() {
        val html = "<html><body>No disponible</body></html>"

        assertNull(PlayStoreVersionParser.parse(html))
    }

    @Test
    fun `ignora cadenas que no tienen tres componentes`() {
        val html = """data:[[["12.11"]]]"""

        assertNull(PlayStoreVersionParser.parse(html))
    }
}
