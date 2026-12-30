package onion.gh0st.iMoodle.ui.common

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.biometric.AuthenticationRequest
import androidx.biometric.AuthenticationRequest.Biometric.Fallback
import androidx.biometric.AuthenticationRequest.Companion.biometricRequest
import androidx.biometric.AuthenticationResult
import androidx.biometric.AuthenticationResultCallback
import androidx.biometric.BiometricManager
import androidx.biometric.registerForAuthenticationResult
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.core.Logging
import onion.gh0st.iMoodle.core.runCatchingCancellable
import onion.gh0st.iMoodle.domain.usecase.session.Logout
import onion.gh0st.iMoodle.ui.login.LoginActivity
import javax.inject.Inject

@AndroidEntryPoint
class BiometricLockActivity : ThemedActivity() {

    override val requiresAppLock: Boolean = false

    @Inject
    lateinit var logout: Logout

    private lateinit var btnUnlock: Button
    private lateinit var btnLogout: Button
    private lateinit var txtLockError: TextView
    private var unavailableAttempts: Int = 0

    private val authLauncher = registerForAuthenticationResult(
        resultCallback = object : AuthenticationResultCallback {
            override fun onAuthResult(result: AuthenticationResult) {
                android.util.Log.d("BiometricLock", "onAuthResult: $result")
                when (result) {
                    is AuthenticationResult.Success -> {
                        appLockManager.markUnlocked()
                        finish()
                        @Suppress("DEPRECATION")
                        overridePendingTransition(0, 0)
                    }
                    is AuthenticationResult.Error,
                    is AuthenticationResult.CustomFallbackSelected -> Unit
                }
            }

            override fun onAuthAttemptFailed() {
                android.util.Log.d("BiometricLock", "onAuthAttemptFailed")
            }
        }
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_biometric_lock)
        setupWindowInsets()

        btnUnlock = findViewById(R.id.btn_unlock)
        btnLogout = findViewById(R.id.btn_lock_logout)
        txtLockError = findViewById(R.id.txt_lock_error)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                moveTaskToBack(true)
            }
        })

        btnUnlock.setOnClickListener {
            launchBiometricPrompt()
        }
        btnLogout.setOnClickListener {
            logoutAndOpenLogin()
        }

        unavailableAttempts = savedInstanceState?.getInt(KEY_UNAVAILABLE_ATTEMPTS, 0) ?: 0
        if (unavailableAttempts > 0) {
            renderAuthUnavailable()
        } else if (savedInstanceState == null) {
            window.decorView.post {
                if (!isFinishing && !isDestroyed) {
                    launchBiometricPrompt()
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_UNAVAILABLE_ATTEMPTS, unavailableAttempts)
    }

    private fun setupWindowInsets() {
        val root = findViewById<View>(R.id.lyt_lock_root)
        val left = root.paddingLeft
        val top = root.paddingTop
        val right = root.paddingRight
        val bottom = root.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(left + bars.left, top + bars.top, right + bars.right, bottom + bars.bottom)
            insets
        }
    }

    private fun launchBiometricPrompt() {
        val canAuth = BiometricManager.from(this).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL,
        )
        if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
            unavailableAttempts++
            renderAuthUnavailable()
            return
        }

        txtLockError.isVisible = false
        btnLogout.isVisible = false
        btnUnlock.text = getString(R.string.action_unlock_biometric)

        val request = biometricRequest(
            title = getString(R.string.biometric_prompt_title),
            authFallbacks = arrayOf(Fallback.DeviceCredential),
        ) {
            setSubtitle(getString(R.string.biometric_prompt_subtitle))
            setMinStrength(AuthenticationRequest.Biometric.Strength.Class3())
        }
        authLauncher.launch(request)
    }

    /**
     * Muestra el estado de autenticación no disponible sin desbloquear la app.
     *
     * El primer fallo ofrece reintentar. Si el reintento vuelve a fallar,
     * se ofrece además cerrar sesión para no dejar la app bloqueada sin salida.
     */
    private fun renderAuthUnavailable() {
        btnUnlock.isEnabled = true
        btnUnlock.text = getString(R.string.action_retry)
        txtLockError.setText(R.string.biometric_cannot_authenticate)
        txtLockError.isVisible = true
        btnLogout.isVisible = unavailableAttempts >= 2
    }

    /**
     * Cierra la sesión normal y abre el login limpiando la pila de tareas.
     */
    private fun logoutAndOpenLogin() {
        btnUnlock.isEnabled = false
        btnLogout.isEnabled = false
        lifecycleScope.launch {
            runCatchingCancellable { logout() }
                .onFailure { failure -> Logging.logError(TAG, "logout", failure) }
            val loginIntent = Intent(this@BiometricLockActivity, LoginActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            startActivity(loginIntent)
            finish()
        }
    }

    private companion object {
        const val TAG = "BiometricLockActivity"
        const val KEY_UNAVAILABLE_ATTEMPTS = "unavailable_attempts"
    }
}