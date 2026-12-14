package onion.gh0st.iMoodle.core

import android.content.Context
import android.graphics.Color
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import onion.gh0st.iMoodle.R

/**
 * Tests de [ModuleIconColors].
 *
 * Comprueban que la preferencia guarda el **nombre del recurso** (no el
 * ARGB), que la resolución usa la variante clara u oscura y que los
 * valores antiguos o inválidos caen en el color por defecto.
 */
@RunWith(RobolectricTestRunner::class)
class ModuleIconColorsTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private val key = ThemePreferences.KEY_ICON_COURSES

    private val defaultRes = R.color.modulo_icon_courses

    @Before
    fun setUp() {
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun `the selector exposes the nine families and seven extra hues`() {
        assertEquals(16, ModuleIconColors.optionResIds().size)
    }

    @Test
    fun `the chosen color is stored by resource name`() {
        ModuleIconColors.save(context, key, R.color.modulo_icon_coral)

        assertEquals("modulo_icon_coral", ThemePreferences.getRaw(context, key))
        assertEquals(R.color.modulo_icon_coral, ModuleIconColors.resolveRes(context, key, defaultRes))
    }

    @Test
    fun `an unknown stored value falls back to the default`() {
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
            .edit()
            .putString(key, "modulo_icon_desconocido")
            .commit()

        assertEquals(defaultRes, ModuleIconColors.resolveRes(context, key, defaultRes))
    }

    @Test
    fun `a legacy ARGB that matches an option is migrated`() {
        val legacy = ContextCompat.getColor(context, R.color.modulo_icon_coral)
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
            .edit()
            .putInt(key, legacy)
            .commit()

        assertEquals(R.color.modulo_icon_coral, ModuleIconColors.resolveRes(context, key, defaultRes))
    }

    @Test
    fun `an unmatched legacy ARGB falls back to the default`() {
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
            .edit()
            .putInt(key, Color.parseColor("#123456"))
            .commit()

        assertEquals(defaultRes, ModuleIconColors.resolveRes(context, key, defaultRes))
    }

    @Test
    fun `the chosen color resolves to its light variant`() {
        ModuleIconColors.save(context, key, R.color.modulo_icon_coral)

        assertEquals(
            Color.parseColor("#C62828"),
            ModuleIconColors.resolveColor(context, key, defaultRes),
        )
    }

    @Test
    @Config(qualifiers = "night")
    fun `the chosen color resolves to its night variant`() {
        ModuleIconColors.save(context, key, R.color.modulo_icon_coral)

        assertEquals(
            Color.parseColor("#EF9A9A"),
            ModuleIconColors.resolveColor(context, key, defaultRes),
        )
    }

    @Test
    fun `every option has a stable resource`() {
        val names = ModuleIconColors.optionResIds().map { context.resources.getResourceEntryName(it) }

        assertEquals(16, names.distinct().size)
        assertTrue(names.all { it.startsWith("modulo_icon_") })
    }
}
