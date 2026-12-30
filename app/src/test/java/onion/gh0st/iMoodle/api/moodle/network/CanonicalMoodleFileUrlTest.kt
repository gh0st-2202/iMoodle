package onion.gh0st.iMoodle.api.moodle.network

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Tests de [canonicalMoodleFileUrl].
 *
 * Lo importante es que el token desaparezca de las URLs de Moodle, que
 * `/webservice/pluginfile.php` se convierta en `/pluginfile.php` y que
 * nunca se toquen URLs de otros hosts ni URLs mal formadas.
 */
class CanonicalMoodleFileUrlTest {

    private val host = "aulas.example.es"

    @Test
    fun `converts webservice pluginfile and removes token preserving other params`() {
        assertEquals(
            "https://aulas.example.es/pluginfile.php/1/apuntes.pdf?forcedownload=1&rev=2",
            (
                "https://aulas.example.es/webservice/pluginfile.php/1/apuntes.pdf" +
                    "?token=T&forcedownload=1&rev=2"
                ).canonicalMoodleFileUrl(host),
        )
    }

    @Test
    fun `removes token from pluginfile and keeps the path`() {
        assertEquals(
            "https://aulas.example.es/pluginfile.php/1/apuntes.pdf?rev=3",
            "https://aulas.example.es/pluginfile.php/1/apuntes.pdf?token=T&rev=3"
                .canonicalMoodleFileUrl(host),
        )
    }

    @Test
    fun `removes token when it is the only query parameter`() {
        assertEquals(
            "https://aulas.example.es/pluginfile.php/1/apuntes.pdf",
            "https://aulas.example.es/pluginfile.php/1/apuntes.pdf?token=T"
                .canonicalMoodleFileUrl(host),
        )
    }

    @Test
    fun `never touches a foreign host`() {
        val url = "https://evil.example.com/webservice/pluginfile.php/malware.pdf?token=T"
        assertEquals(url, url.canonicalMoodleFileUrl(host))
    }

    @Test
    fun `userinfo trick does not pass as the moodle host`() {
        val url = "https://aulas.example.es@evil.example.com/x?token=T"
        assertEquals(url, url.canonicalMoodleFileUrl(host))
    }

    @Test
    fun `host with port and different case still matches`() {
        assertEquals(
            "http://localhost:8080/pluginfile.php/f.pdf",
            "http://Localhost:8080/webservice/pluginfile.php/f.pdf?token=T"
                .canonicalMoodleFileUrl("localhost:8080"),
        )
    }

    @Test
    fun `malformed url is left untouched when a host is required`() {
        val url = "ftp://aulas.example.es/con?token=T"
        assertEquals(url, url.canonicalMoodleFileUrl(host))
    }

    @Test
    fun `without allowed host the url is canonicalized regardless of host`() {
        assertEquals(
            "https://x.test/pluginfile.php/a?forcedownload=1",
            "https://x.test/webservice/pluginfile.php/a?token=T&forcedownload=1"
                .canonicalMoodleFileUrl(),
        )
    }
}
