package onion.gh0st.iMoodle.core

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import onion.gh0st.iMoodle.ui.common.ThemePalette
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests de [AppIconManager].
 *
 * Garantizan que solo un alias del launcher queda activo a la vez, que
 * es lo que evita iconos duplicados en el cajón de aplicaciones.
 */
@RunWith(RobolectricTestRunner::class)
class AppIconManagerTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val packageManager = context.packageManager

    @Before
    fun setUp() {
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun `selecting a palette enables its alias and disables the rest`() {
        AppIconManager.setIcon(context, ThemePalette.AZUL)

        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            setting(".LauncherBlue"),
        )
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            setting(".LauncherGreen"),
        )
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            setting(".LauncherPurple"),
        )
    }

    @Test
    fun `changing the palette moves the enabled alias`() {
        AppIconManager.setIcon(context, ThemePalette.AZUL)

        AppIconManager.setIcon(context, ThemePalette.ROJO)

        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            setting(".LauncherBlue"),
        )
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            setting(".LauncherRed"),
        )
    }

    @Test
    fun `syncing the saved palette applies the stored icon`() {
        ThemePreferences.setPaletteId(context, ThemePalette.MORADO.id)

        AppIconManager.syncSavedIcon(context)

        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            setting(".LauncherPurple"),
        )
    }

    @Test
    fun `applying the pending icon clears the pending flag`() {
        ThemePreferences.setPendingPaletteId(context, ThemePalette.TEAL.id)

        AppIconManager.applyPendingIcon(context)

        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            setting(".LauncherTeal"),
        )
        assertEquals(null, ThemePreferences.getPendingPaletteId(context))
    }

    @Test
    fun `applying without a pending icon changes nothing`() {
        AppIconManager.setIcon(context, ThemePalette.AZUL)

        AppIconManager.applyPendingIcon(context)

        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            setting(".LauncherBlue"),
        )
    }

    private fun setting(suffix: String): Int =
        packageManager.getComponentEnabledSetting(
            ComponentName(context.packageName, context.packageName + suffix),
        )
}
