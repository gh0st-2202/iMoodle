package onion.gh0st.iMoodle.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests de [WebUrls.isSafeWebUrl]. */
class WebUrlsTest {

    @Test
    fun `http and https are allowed in any case`() {
        assertTrue(WebUrls.isSafeWebUrl("http://example.com"))
        assertTrue(WebUrls.isSafeWebUrl("https://example.com/a?b=1"))
        assertTrue(WebUrls.isSafeWebUrl("  HTTPS://Example.com  "))
    }

    @Test
    fun `links with spaces or non ascii characters are still allowed`() {
        assertTrue(WebUrls.isSafeWebUrl("https://example.com/mi documento ñ.pdf"))
    }

    @Test
    fun `dangerous or unknown schemes are rejected`() {
        listOf(
            "javascript:alert(1)",
            "file:///sdcard/secret.txt",
            "intent://scan/#Intent;scheme=zxing;end",
            "content://com.android.contacts/contacts",
            "tel:123456789",
            "ftp://example.com/x",
        ).forEach { assertFalse("Debía rechazar $it", WebUrls.isSafeWebUrl(it)) }
    }

    @Test
    fun `null blank and scheme less values are rejected`() {
        assertFalse(WebUrls.isSafeWebUrl(null))
        assertFalse(WebUrls.isSafeWebUrl(""))
        assertFalse(WebUrls.isSafeWebUrl("   "))
        assertFalse(WebUrls.isSafeWebUrl("example.com/path"))
    }

    @Test
    fun `forcedownload one becomes inline`() {
        assertEquals(
            "https://moodle/pluginfile.php/1/a.html?forcedownload=0",
            WebUrls.toInlineDisplayUrl("https://moodle/pluginfile.php/1/a.html?forcedownload=1"),
        )
        assertEquals(
            "https://moodle/pluginfile.php/1/a.html?token=x&forcedownload=0&otro=2",
            WebUrls.toInlineDisplayUrl(
                "https://moodle/pluginfile.php/1/a.html?token=x&forcedownload=1&otro=2",
            ),
        )
    }

    @Test
    fun `moodle course url is built from the center base`() {
        assertEquals(
            "https://moodle.example.com/centros/cordoba/course/view.php?id=7",
            WebUrls.moodleCourseUrl("https://moodle.example.com/centros/cordoba", 7),
        )
        assertEquals(
            "https://moodle.example.com/centros/cordoba/course/view.php?id=7",
            WebUrls.moodleCourseUrl("https://moodle.example.com/centros/cordoba/", 7),
        )
    }

    @Test
    fun `moodle assignment url is built from the center base`() {
        assertEquals(
            "https://moodle.example.com/centros/cordoba/mod/assign/view.php?id=21",
            WebUrls.moodleAssignmentUrl("https://moodle.example.com/centros/cordoba", 21),
        )
        assertEquals(
            "https://moodle.example.com/centros/cordoba/mod/assign/view.php?id=21",
            WebUrls.moodleAssignmentUrl("https://moodle.example.com/centros/cordoba/", 21),
        )
    }

    @Test
    fun `urls without forcedownload are left untouched`() {
        val withoutParameter = "https://moodle/pluginfile.php/1/a.html?token=x"
        assertEquals(withoutParameter, WebUrls.toInlineDisplayUrl(withoutParameter))
        val alreadyInline = "https://moodle/pluginfile.php/1/a.html?forcedownload=0"
        assertEquals(alreadyInline, WebUrls.toInlineDisplayUrl(alreadyInline))
    }
}
