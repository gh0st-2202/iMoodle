package onion.gh0st.iMoodle.ui.profile

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.biometric.AuthenticationRequest
import androidx.biometric.AuthenticationRequest.Biometric.Fallback
import androidx.biometric.AuthenticationRequest.Companion.biometricRequest
import androidx.biometric.AuthenticationResult
import androidx.biometric.AuthenticationResultCallback
import androidx.biometric.BiometricManager
import androidx.biometric.registerForAuthenticationResult
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import coil3.load
import coil3.request.crossfade
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.core.ThemePreferences
import onion.gh0st.iMoodle.databinding.FragmentProfileBinding
import onion.gh0st.iMoodle.domain.model.session.User
import onion.gh0st.iMoodle.ui.common.ThemePalette
import onion.gh0st.iMoodle.ui.common.ThemedActivity
import onion.gh0st.iMoodle.ui.common.showCustomToast
import onion.gh0st.iMoodle.ui.common.applySystemBarsInsets
import onion.gh0st.iMoodle.ui.main.MainActivity
import onion.gh0st.iMoodle.ui.login.LoginActivity
import java.io.File

/**
 * Pantalla de perfil del usuario.
 *
 * ## Qué muestra
 *
 * - **Identidad**: nombre completo y email (vienen de Moodle).
 * - **Avatar**: se prefiere la foto de iPasen; si no hay, se usa la
 *   de Moodle.
 * - **Datos personales**: centro, fecha de nacimiento, edad y sexo
 *   (vienen de Pasen, embebidos en el mismo `User`).
 *
 * ## Cómo obtiene los datos
 *
 * Delega en `ProfileViewModel`.
 *
 * ## Sobre los IDs de las vistas
 *
 * Los IDs del bloque de datos personales conservan el prefijo
 * `txtPasen*` en el XML por compatibilidad con layouts existentes.
 * En una futura PR se pueden renombrar a `txtProfile*`.
 */
@AndroidEntryPoint
class ProfileFragment : Fragment(R.layout.fragment_profile) {

    /** ViewModel de la pantalla. */
    private val viewModel: ProfileViewModel by viewModels()

    private var _binding: FragmentProfileBinding? = null
    private var pendingBiometricToggle: Boolean? = null

    private val biometricToggleLauncher = registerForAuthenticationResult(
        resultCallback = object : AuthenticationResultCallback {
            override fun onAuthResult(result: AuthenticationResult) {
                (activity as? ThemedActivity)?.appLockManager?.onInternalAuthFinished()
                val targetState = pendingBiometricToggle ?: return
                pendingBiometricToggle = null
                when (result) {
                    is AuthenticationResult.Success -> {
                        viewModel.setBiometricLockEnabled(targetState)
                    }
                    is AuthenticationResult.Error,
                    is AuthenticationResult.CustomFallbackSelected -> {
                        syncBiometricUi(viewModel.isBiometricLockEnabled.value)
                    }
                }
            }

            override fun onAuthAttemptFailed() = Unit
        }
    )

    /**
     * Ciclo de vida de la vista.
     *
     * El inset superior se aplica de forma síncrona antes del helper
     * habitual para que la toolbar no parpadee al recrear la Activity
     * con un tema nuevo (§7.105).
     *
     * @param view Vista raíz.
     * @param savedInstanceState Estado previo.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState?.containsKey(KEY_PENDING_TOGGLE) == true) {
            pendingBiometricToggle = savedInstanceState.getBoolean(KEY_PENDING_TOGGLE)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingBiometricToggle?.let { outState.putBoolean(KEY_PENDING_TOGGLE, it) }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentProfileBinding.bind(view)
        _binding = binding
        applyToolbarTopInsetSynchronously(binding)
        binding.appBarProfile.applySystemBarsInsets()
        binding.swipeRefreshProfile.setOnRefreshListener { viewModel.refresh() }
        observeUiState(binding)
        observeEvents()
        setupLogoutButton(binding)
        setupThemeButton(binding)
        setupBiometricSwitch(binding)
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    /**
     * Reserva el alto de la barra de estado en la toolbar sin esperar a
     * los `WindowInsets`.
     *
     * Al recrear la Activity para cambiar de tema, esperar a que Android
     * despache los insets deja un fotograma con la toolbar pegada arriba:
     * el clásico parpadeo. El recurso del sistema `status_bar_height`
     * está disponible de inmediato, así que se lee y se aplica como
     * padding superior antes de que se dibuje la vista. Si el recurso no
     * existe, se deja el padding como estaba.
     *
     * @param binding Binding de la vista.
     */
    private fun applyToolbarTopInsetSynchronously(binding: FragmentProfileBinding) {
        val statusBarHeight = try {
            val resourceId = resources.getIdentifier("status_bar_height", "dimen", "android")
            if (resourceId > 0) resources.getDimensionPixelSize(resourceId) else 0
        } catch (e: Exception) {
            0
        }
        if (statusBarHeight > 0) {
            binding.appBarProfile.setPadding(
                binding.appBarProfile.paddingLeft,
                statusBarHeight,
                binding.appBarProfile.paddingRight,
                binding.appBarProfile.paddingBottom,
            )
        }
    }

    /**
     * Observa el estado del ViewModel y lo pinta, incluido el indicador
     * del *pull-to-refresh*.
     *
     * @param binding Binding de la vista.
     */
    private fun observeUiState(binding: FragmentProfileBinding) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    renderUser(binding, state.user)
                    renderProfileDetails(binding, state.user)
                    binding.swipeRefreshProfile.isRefreshing = state.isRefreshing
                }
            }
        }
    }

    /**
     * Renderiza avatar, nombre completo y email.
     *
     * ## Comportamiento
     *
     * - **Nombre a mostrar**: se compone de `firstname` +
     *   `lastname`. Si ambos están vacíos, se usa el `username`.
     * - **Email**: se oculta si está vacío.
     * - **Iniciales**: se usan como placeholder mientras carga el
     *   avatar.
     * - **Avatar**: se carga con Coil. Se prefiere la foto local de
     *   iPasen y, si no existe, se usa la URL de Moodle.
     *
     * @param binding Binding de la vista.
     * @param user Usuario a mostrar, o `null`.
     */
    private fun renderUser(binding: FragmentProfileBinding, user: User?) {
        if (user == null) return

        val displayName = listOfNotNull(
            user.firstname.takeIf { it.isNotBlank() },
            user.lastname.takeIf { it.isNotBlank() },
        ).joinToString(" ").ifBlank { user.username }

        binding.txtProfileName.text = displayName
        binding.txtProfileEmail.isVisible = user.email.isNotBlank()
        binding.txtProfileEmail.text = user.email
        binding.txtAvatarInitials.text = initialsOf(user)
        loadAvatar(binding, user)
    }

    /**
     * Renderiza el bloque de datos personales.
     *
     * ## Comportamiento
     *
     * - Si el `User` es `null` o no tiene los cuatro campos de Pasen
     *   (porque Pasen no ha respondido o ha fallado), se muestran
     *   los valores "vacíos".
     * - Si tiene los cuatro campos, se muestran.
     *
     * ## Por qué se usa `early return`
     *
     * Para que el `if` final no necesite comprobar dos veces la
     * nulabilidad, y el código sea más lineal.
     *
     * @param binding Binding de la vista.
     * @param user Usuario a mostrar, o `null`.
     */
    private fun renderProfileDetails(binding: FragmentProfileBinding, user: User?) {
        if (user == null) {
            showEmptyProfileDetails(binding)
            return
        }
        val hasDetails = user.centerName != null ||
                user.birthDate != null ||
                user.age != null ||
                user.gender != null
        if (!hasDetails) {
            showEmptyProfileDetails(binding)
            return
        }
        binding.txtPasenCenter.text = user.centerName ?: getString(R.string.profile_no_info)
        binding.txtPasenBirthdate.text = user.birthDate ?: "-"
        binding.txtPasenAge.text = user.age ?: "-"
        binding.txtPasenGender.text = user.gender ?: "-"
    }

    /**
     * Pinta los valores "vacíos" del bloque de datos personales.
     *
     * @param binding Binding de la vista.
     */
    private fun showEmptyProfileDetails(binding: FragmentProfileBinding) {
        binding.txtPasenCenter.text = getString(R.string.profile_no_info)
        binding.txtPasenBirthdate.text = "-"
        binding.txtPasenAge.text = "-"
        binding.txtPasenGender.text = "-"
    }

    /**
     * Calcula las iniciales del usuario para el placeholder del
     * avatar.
     *
     * @param user Usuario.
     * @return Las iniciales (hasta 2 caracteres), o `"?"` si no
     *   tiene nombre.
     */
    private fun initialsOf(user: User): String = buildString {
        if (user.firstname.isNotBlank()) append(user.firstname.first().uppercase())
        if (user.lastname.isNotBlank()) append(user.lastname.first().uppercase())
    }.ifBlank { "?" }

    /**
     * Carga el avatar real si lo hay.
     *
     * ## Orden de preferencia
     *
     * 1. La foto descargada de iPasen, si existe en la caché local.
     * 2. La URL del avatar de Moodle, como respaldo.
     *
     * La clave de caché de Coil incluye la fecha de modificación del
     * fichero de iPasen para que un refresco del perfil no muestre la
     * foto antigua.
     *
     * @param binding Binding de la vista.
     * @param user Usuario.
     */
    private fun loadAvatar(binding: FragmentProfileBinding, user: User) {
        val pasenAvatarPath = user.pasenProfileImagePath
        if (!pasenAvatarPath.isNullOrBlank()) {
            val pasenAvatarFile = File(pasenAvatarPath)
            if (pasenAvatarFile.isFile) {
                val cacheKey = "pasen_avatar_${user.username}_${pasenAvatarFile.lastModified()}"
                binding.imgAvatarPhoto.load(pasenAvatarFile) {
                    memoryCacheKey(cacheKey)
                    diskCacheKey(cacheKey)
                    crossfade(true)
                    listener(onSuccess = { _, _ -> binding.txtAvatarInitials.isVisible = false })
                }
                return
            }
        }

        val avatarUrl = user.profileImageUrl
        if (avatarUrl.isNullOrBlank()) return
        binding.imgAvatarPhoto.load(avatarUrl) {
            memoryCacheKey("avatar_${user.id}")
            diskCacheKey("avatar_${user.id}")
            crossfade(true)
            listener(onSuccess = { _, _ -> binding.txtAvatarInitials.isVisible = false })
        }
    }

    /**
     * Observa los eventos de un solo uso.
     */
    private fun observeEvents() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.events.collect { event ->
                    when (event) {
                        ProfileEvent.NavigateToLogin -> navigateToLogin()
                    }
                }
            }
        }
    }

    /**
     * Vuelve al login limpiando la pila de navegación.
     */
    private fun navigateToLogin() {
        val loginIntent = Intent(requireContext(), LoginActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(loginIntent)
        requireActivity().finish()
    }

    /**
     * Configura el botón de logout con diálogo de confirmación.
     *
     * @param binding Binding de la vista.
     */
    private fun setupLogoutButton(binding: FragmentProfileBinding) {
        binding.btnLogout.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.action_logout)
                .setMessage(R.string.dialog_logout_message)
                .setPositiveButton(R.string.action_logout) { _, _ -> viewModel.logout() }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
        }
    }

    /**
     * Configura el selector de paleta de color.
     *
     * Muestra un diálogo de selección única con las paletas disponibles.
     * Al elegir una, se persiste y se recrea la Activity para aplicar
     * el nuevo tema; el icono del launcher se deja pendiente y se aplica
     * cuando la app pasa a segundo plano.
     *
     * ## Por qué el reinicio es manual
     *
     * Se usa `finish()` + `startActivity()` con transición vacía en vez
     * de `recreate()`: así no hay parpadeo de la toolbar y se puede
     * conservar la pestaña activa mediante
     * [MainActivity.STATE_CURRENT_SECTION]. Cambiar el alias del launcher
     * aquí cerraría la app al instante en algunos fabricantes, por eso
     * ese paso se retrasa hasta el segundo plano (§7.106).
     *
     * @param binding Binding de la vista.
     */
    private fun setupThemeButton(binding: FragmentProfileBinding) {
        renderCurrentTheme(binding)
        val openDialog = {
            val palettes = ThemePalette.entries
            val names = palettes.map { getString(it.displayNameRes) }.toTypedArray()
            val currentId = ThemePreferences.getPaletteId(requireContext())
            val currentIndex = palettes.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.profile_theme_dialog_title)
                .setSingleChoiceItems(names, currentIndex) { dialog, which ->
                    val selected = palettes[which]
                    ThemePreferences.setPaletteId(requireContext(), selected.id)
                    ThemePreferences.setPendingPaletteId(requireContext(), selected.id)
                    dialog.dismiss()
                    val activity = requireActivity()
                    val intent = activity.intent
                    if (activity is MainActivity) {
                        intent.putExtra(MainActivity.STATE_CURRENT_SECTION, activity.getCurrentSection())
                    }
                    activity.finish()
                    activity.overridePendingTransition(0, 0)
                    startActivity(intent)
                    activity.overridePendingTransition(0, 0)
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
        }
        binding.cardTheme.setOnClickListener { openDialog() }
        binding.txtProfileTheme.setOnClickListener { openDialog() }
    }

    private fun setupBiometricSwitch(binding: FragmentProfileBinding) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.isBiometricLockEnabled.collect { enabled ->
                    syncBiometricUi(enabled)
                }
            }
        }

        // Pulsar en cualquier punto de la tarjeta acciona el interruptor
        binding.cardBiometric.setOnClickListener {
            binding.switchBiometricLock.performClick()
        }

        binding.switchBiometricLock.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked == viewModel.isBiometricLockEnabled.value) return@setOnCheckedChangeListener

            val canAuth = BiometricManager.from(requireContext()).canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            )

            if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
                syncBiometricUi(false)
                showCustomToast(R.string.biometric_not_available)
                return@setOnCheckedChangeListener
            }

            pendingBiometricToggle = isChecked
            val subtitleRes = if (isChecked) {
                R.string.biometric_confirm_enable_subtitle
            } else {
                R.string.biometric_confirm_disable_subtitle
            }

            val request = biometricRequest(
                title = getString(R.string.biometric_prompt_title),
                authFallbacks = arrayOf(Fallback.DeviceCredential),
            ) {
                setSubtitle(getString(subtitleRes))
                setMinStrength(AuthenticationRequest.Biometric.Strength.Class3())
            }
            (activity as? ThemedActivity)?.appLockManager?.onInternalAuthStarted()
            biometricToggleLauncher.launch(request)
        }
    }

    private fun syncBiometricUi(enabled: Boolean) {
        val binding = _binding ?: return
        if (binding.switchBiometricLock.isChecked != enabled) {
            binding.switchBiometricLock.isChecked = enabled
        }
        binding.txtBiometricStatus.setText(
            if (enabled) R.string.profile_biometric_status_enabled
            else R.string.profile_biometric_status_disabled
        )
        val statusColor = if (enabled) {
            com.google.android.material.color.MaterialColors.getColor(
                binding.txtBiometricStatus,
                R.attr.appAccent,
            )
        } else {
            androidx.core.content.ContextCompat.getColor(requireContext(), R.color.texto_secundario)
        }
        binding.txtBiometricStatus.setTextColor(statusColor)
    }

    /**
     * Pinta el nombre de la paleta actualmente seleccionada.
     *
     * @param binding Binding de la vista.
     */
    private fun renderCurrentTheme(binding: FragmentProfileBinding) {
        val currentId = ThemePreferences.getPaletteId(requireContext())
        val palette = ThemePalette.fromId(currentId)
        binding.txtProfileTheme.text = getString(palette.displayNameRes)
    }

    private companion object {
        const val KEY_PENDING_TOGGLE = "pending_biometric_toggle"
    }
}