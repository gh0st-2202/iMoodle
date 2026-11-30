package onion.gh0st.iMoodle.ui.common

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.ContextThemeWrapper
import androidx.appcompat.app.AppCompatActivity
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.core.ThemePreferences
import onion.gh0st.iMoodle.data.auth.AppLockManager
import onion.gh0st.iMoodle.ui.login.LoginActivity

abstract class ThemedActivity : AppCompatActivity() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface AppLockEntryPoint {
        fun appLockManager(): AppLockManager
    }

    private var themeResId: Int = R.style.Theme_MiMoodleAndalucia

    /** Excluye LoginActivity automáticamente sin tener que modificarla. */
    protected open val requiresAppLock: Boolean
        get() = this !is LoginActivity

    internal val appLockManager: AppLockManager
        get() = EntryPointAccessors.fromApplication(
            applicationContext,
            AppLockEntryPoint::class.java,
        ).appLockManager()

    override fun attachBaseContext(newBase: Context) {
        val paletteId = ThemePreferences.getPaletteId(newBase)
        val palette = ThemePalette.fromId(paletteId)
        themeResId = if (palette.overlayResId != 0) {
            palette.overlayResId
        } else {
            R.style.Theme_MiMoodleAndalucia
        }
        val wrapped = ContextThemeWrapper(newBase, themeResId)
        super.attachBaseContext(wrapped)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(themeResId)
        super.onCreate(savedInstanceState)
    }

    override fun onResume() {
        super.onResume()
        if (requiresAppLock) {
            appLockManager.checkBackgroundTimeout()
            if (appLockManager.isLocked) {
                startActivity(
                    Intent(this, BiometricLockActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
                @Suppress("DEPRECATION")
                overridePendingTransition(0, 0)
            }
        }
    }
}