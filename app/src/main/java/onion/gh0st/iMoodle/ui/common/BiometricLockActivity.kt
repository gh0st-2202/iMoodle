package onion.gh0st.iMoodle.ui.common

import android.os.Bundle
import android.view.View
import android.widget.Button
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
import dagger.hilt.android.AndroidEntryPoint
import onion.gh0st.iMoodle.R

@AndroidEntryPoint
class BiometricLockActivity : ThemedActivity() {

    override val requiresAppLock: Boolean = false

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

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                moveTaskToBack(true)
            }
        })

        findViewById<Button>(R.id.btn_unlock).setOnClickListener {
            launchBiometricPrompt()
        }

        if (savedInstanceState == null) {
            window.decorView.post {
                if (!isFinishing && !isDestroyed) {
                    launchBiometricPrompt()
                }
            }
        }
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
            appLockManager.markUnlocked()
            finish()
            return
        }

        val request = biometricRequest(
            title = getString(R.string.biometric_prompt_title),
            authFallbacks = arrayOf(Fallback.DeviceCredential),
        ) {
            setSubtitle(getString(R.string.biometric_prompt_subtitle))
            setMinStrength(AuthenticationRequest.Biometric.Strength.Class3())
        }
        authLauncher.launch(request)
    }
}