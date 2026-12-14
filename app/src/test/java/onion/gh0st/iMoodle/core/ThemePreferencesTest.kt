package onion.gh0st.iMoodle.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests de [ThemePreferences].
 *
 * Separan la paleta activa (colores al instante) del icono pendiente
 * (se aplica al pasar a segundo plano).
 */
@RunWith(RobolectricTestRunner::class)
class ThemePreferencesTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun setUp() {
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun `the default palette is verde junta`() {
        assertEquals(ThemePreferences.DEFAULT_PALETTE, ThemePreferences.getPaletteId(context))
    }

    @Test
    fun `a palette can be saved and read back`() {
        ThemePreferences.setPaletteId(context, "azul")

        assertEquals("azul", ThemePreferences.getPaletteId(context))
    }

    @Test
    fun `an empty stored palette falls back to the default`() {
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
            .edit()
            .putString("theme_palette", "")
            .commit()

        assertEquals("", ThemePreferences.getPaletteId(context))
        assertEquals(ThemePreferences.DEFAULT_PALETTE, "verde_junta")
    }

    @Test
    fun `the pending palette is independent from the active one`() {
        ThemePreferences.setPaletteId(context, "azul")
        ThemePreferences.setPendingPaletteId(context, "morado")

        assertEquals("azul", ThemePreferences.getPaletteId(context))
        assertEquals("morado", ThemePreferences.getPendingPaletteId(context))
    }

    @Test
    fun `clearing the pending palette does not touch the active one`() {
        ThemePreferences.setPaletteId(context, "rojo")
        ThemePreferences.setPendingPaletteId(context, "teal")

        ThemePreferences.clearPendingPalette(context)

        assertNull(ThemePreferences.getPendingPaletteId(context))
        assertEquals("rojo", ThemePreferences.getPaletteId(context))
    }
}
