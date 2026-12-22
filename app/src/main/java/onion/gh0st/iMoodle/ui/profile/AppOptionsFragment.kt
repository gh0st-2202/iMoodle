package onion.gh0st.iMoodle.ui.profile

import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.biometric.AuthenticationRequest
import androidx.biometric.AuthenticationRequest.Biometric.Fallback
import androidx.biometric.AuthenticationRequest.Companion.biometricRequest
import androidx.biometric.AuthenticationResult
import androidx.biometric.AuthenticationResultCallback
import androidx.biometric.BiometricManager
import androidx.biometric.registerForAuthenticationResult
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.color.MaterialColors
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.core.ModuleIconColors
import onion.gh0st.iMoodle.core.ThemePreferences
import onion.gh0st.iMoodle.databinding.FragmentAppOptionsBinding
import onion.gh0st.iMoodle.ui.common.ThemePalette
import onion.gh0st.iMoodle.ui.common.ThemedActivity
import onion.gh0st.iMoodle.ui.common.applyStatusBarTopInsetSynchronously
import onion.gh0st.iMoodle.ui.common.applySystemBarsInsets
import onion.gh0st.iMoodle.ui.common.showCustomToast
import onion.gh0st.iMoodle.ui.main.MainActivity

/**
 * Pantalla de opciones de la aplicación.
 *
 * ## Qué muestra
 *
 * - **Tema**: selector de paleta de color. Al cambiarla se recrea la
 *   Activity y se vuelve a abrir esta misma pantalla.
 * - **Colores de los iconos del curso**: cada fila elige el color de una
 *   familia de iconos. El diálogo muestra el icono real con cada color
 *   para poder compararlo antes de elegir.
 * - **Bloqueo biométrico**: interruptor que pide huella para activar o
 *   desactivar la protección de la app.
 *
 * ## Por qué es una pantalla aparte
 *
 * El perfil vuelve a ser una pantalla de identidad y datos del alumno,
 * con dos accesos claros. Las preferencias de la app viven aquí, de
 * modo que se pueden añadir más opciones sin recargar el perfil.
 */
@AndroidEntryPoint
class AppOptionsFragment : Fragment(R.layout.fragment_app_options) {

    /** ViewModel de la pantalla. */
    private val viewModel: AppOptionsViewModel by viewModels()

    private var _binding: FragmentAppOptionsBinding? = null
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
        val binding = FragmentAppOptionsBinding.bind(view)
        _binding = binding
        binding.appBarAppOptions.applyStatusBarTopInsetSynchronously()
        binding.appBarAppOptions.applySystemBarsInsets()
        binding.toolbarAppOptions.setNavigationOnClickListener {
            parentFragmentManager.popBackStack()
        }
        setupThemeButton(binding)
        setupModuleIconColorRows(binding)
        setupBiometricSwitch(binding)
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    /**
     * Configura el selector de paleta de color.
     *
     * Muestra un diálogo de selección única con las paletas disponibles.
     * Al elegir una, se persiste y se recrea la Activity para aplicar el
     * nuevo tema. La nueva instancia se abre directamente en esta
     * pantalla mediante [MainActivity.EXTRA_OPEN_APP_OPTIONS].
     *
     * @param binding Binding de la vista.
     */
    private fun setupThemeButton(binding: FragmentAppOptionsBinding) {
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
                    recreateWithCurrentTheme()
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
        }
        binding.cardTheme.setOnClickListener { openDialog() }
        binding.txtProfileTheme.setOnClickListener { openDialog() }
    }

    /**
     * Recrea la Activity con transición vacía y conserva la sección y la
     * pantalla de opciones.
     *
     * Se usa `finish()` + `startActivity()` en vez de `recreate()` para
     * no parpadear al redibujar la toolbar, igual que hacía el perfil
     * antes de separar esta pantalla.
     */
    private fun recreateWithCurrentTheme() {
        val activity = requireActivity()
        val intent = activity.intent
        if (activity is MainActivity) {
            intent.putExtra(MainActivity.STATE_CURRENT_SECTION, activity.getCurrentSection())
            intent.putExtra(MainActivity.EXTRA_OPEN_APP_OPTIONS, true)
        }
        activity.finish()
        activity.overridePendingTransition(0, 0)
        startActivity(intent)
        activity.overridePendingTransition(0, 0)
    }

    /**
     * Configura el interruptor de bloqueo biométrico.
     *
     * @param binding Binding de la vista.
     */
    private fun setupBiometricSwitch(binding: FragmentAppOptionsBinding) {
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

    /**
     * Sincroniza el interruptor y el texto de estado con el valor real.
     *
     * @param enabled `true` si el bloqueo está activado.
     */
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
            MaterialColors.getColor(binding.txtBiometricStatus, R.attr.appAccent)
        } else {
            ContextCompat.getColor(requireContext(), R.color.texto_secundario)
        }
        binding.txtBiometricStatus.setTextColor(statusColor)
    }

    /**
     * Pinta el nombre de la paleta actualmente seleccionada.
     *
     * @param binding Binding de la vista.
     */
    private fun renderCurrentTheme(binding: FragmentAppOptionsBinding) {
        val currentId = ThemePreferences.getPaletteId(requireContext())
        val palette = ThemePalette.fromId(currentId)
        binding.txtProfileTheme.text = getString(palette.displayNameRes)
    }

    /**
     * Fila de cada color de icono del curso: clave de preferencia,
     * recurso de texto del nombre y recurso del icono que se pinta.
     *
     * @property key Clave de la preferencia.
     * @property labelRes Nombre visible de la familia de icono.
     * @property iconRes Icono que se muestra en la vista previa.
     */
    private data class ModuleIconColorEntry(
        val key: String,
        val labelRes: Int,
        val iconRes: Int,
    )

    /**
     * Familias de iconos cuyo color se puede configurar.
     */
    private val MODULE_ICON_COLOR_ENTRIES: List<ModuleIconColorEntry> = listOf(
        ModuleIconColorEntry(ThemePreferences.KEY_ICON_COURSES, R.string.module_icon_label_courses, R.drawable.ic_courses),
        ModuleIconColorEntry(ThemePreferences.KEY_ICON_MESSAGES, R.string.module_icon_label_messages, R.drawable.ic_messages),
        ModuleIconColorEntry(ThemePreferences.KEY_ICON_GLOSSARY, R.string.module_icon_label_glossary, R.drawable.ic_glossary),
        ModuleIconColorEntry(ThemePreferences.KEY_ICON_WIKI, R.string.module_icon_label_wiki, R.drawable.ic_wiki),
        ModuleIconColorEntry(ThemePreferences.KEY_ICON_FOLDER, R.string.module_icon_label_folder, R.drawable.ic_folder),
        ModuleIconColorEntry(ThemePreferences.KEY_ICON_WEB, R.string.module_icon_label_web, R.drawable.ic_web),
        ModuleIconColorEntry(ThemePreferences.KEY_ICON_FILE, R.string.module_icon_label_file, R.drawable.ic_file_open),
        ModuleIconColorEntry(ThemePreferences.KEY_ICON_QUIZ, R.string.module_icon_label_quiz, R.drawable.ic_quiz),
        ModuleIconColorEntry(ThemePreferences.KEY_ICON_SCRUM, R.string.module_icon_label_scrom, R.drawable.ic_scrom),
    )

    /**
     * Mapa de clave de color a la vista swatch de cada fila.
     */
    private val iconColorCardPreviews: MutableMap<String, MaterialCardView> = mutableMapOf()

    /**
     * Construye las filas de colores de los iconos del curso.
     *
     * @param binding Binding de la vista.
     */
    private fun setupModuleIconColorRows(binding: FragmentAppOptionsBinding) {
        val context = requireContext()
        val container = binding.layoutModuleIconColors
        iconColorCardPreviews.clear()
        MODULE_ICON_COLOR_ENTRIES.forEach { entry ->
            val itemView = layoutInflater.inflate(R.layout.item_module_icon_color, container, false)
            val cardPreview = itemView.findViewById<MaterialCardView>(R.id.card_icon_preview)
            val imgIcon = itemView.findViewById<ImageView>(R.id.img_module_icon)
            val txtName = itemView.findViewById<TextView>(R.id.txt_module_name)
            val txtColorName = itemView.findViewById<TextView>(R.id.txt_module_color_name)

            val currentRes = ModuleIconColors.resolveRes(context, entry.key, defaultIconColorRes(entry.key))
            ModuleIconColorPreview.bind(
                context = context,
                card = cardPreview,
                icon = imgIcon,
                iconRes = entry.iconRes,
                colorRes = currentRes,
            )
            txtName.text = context.getString(entry.labelRes)
            txtColorName.text = context.getString(iconColorNameRes(currentRes))
            itemView.setOnClickListener { openIconColorPicker(entry.key) }
            iconColorCardPreviews[entry.key] = cardPreview
            container.addView(itemView)
        }
    }

    /**
     * Abre el selector de color del icono indicado.
     *
     * Cada opción del diálogo muestra **el icono que se está
     * configurando** pintado con ese color, además de su nombre. De ese
     * modo se puede comparar cómo queda el icono con cada color sin
     * aplicarlo, volver a abrir el diálogo y repetir la operación.
     *
     * Al elegir un color se guarda, se refresca la fila y el diálogo se
     * cierra.
     *
     * @param key Clave de preferencia de la familia de icono.
     */
    private fun openIconColorPicker(key: String) {
        val context = requireContext()
        val entry = MODULE_ICON_COLOR_ENTRIES.firstOrNull { it.key == key } ?: return
        val options = ModuleIconColors.optionResIds().map { colorRes ->
            ModuleIconColorOption(
                colorRes = colorRes,
                name = getString(iconColorNameRes(colorRes)),
            )
        }
        val selectedRes = ModuleIconColors.resolveRes(
            context = context,
            key = key,
            defaultRes = defaultIconColorRes(key),
        )
        val selectedIndex = options.indexOfFirst { it.colorRes == selectedRes }.coerceAtLeast(0)
        val adapter = ModuleIconColorAdapter(
            context = context,
            iconRes = entry.iconRes,
            options = options,
            selectedColorRes = selectedRes,
        )

        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.module_icon_dialog_title)
            .setSingleChoiceItems(adapter, selectedIndex) { dialog, which ->
                val colorRes = options[which].colorRes
                ModuleIconColors.save(context, key, colorRes)
                updateIconColorRow(key, colorRes)
                dialog.dismiss()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    /**
     * Refresca el círculo y el icono de una fila con el color elegido.
     *
     * @param key Clave de preferencia de la familia.
     * @param colorRes Recurso de color seleccionado.
     */
    private fun updateIconColorRow(key: String, colorRes: Int) {
        val cardPreview = iconColorCardPreviews[key] ?: return
        ModuleIconColorPreview.bind(
            context = requireContext(),
            card = cardPreview,
            icon = cardPreview.findViewById(R.id.img_module_icon),
            iconRes = iconResForKey(key),
            colorRes = colorRes,
        )
        (cardPreview.parent as? View)
            ?.findViewById<TextView>(R.id.txt_module_color_name)
            ?.text = getString(iconColorNameRes(colorRes))
    }

    /**
     * Devuelve el icono asociado a una familia de color.
     *
     * @param key Clave de preferencia de la familia.
     * @return Recurso del icono; el de cursos si la clave no existe.
     */
    private fun iconResForKey(key: String): Int =
        MODULE_ICON_COLOR_ENTRIES.firstOrNull { it.key == key }?.iconRes
            ?: R.drawable.ic_courses

    /**
     * Devuelve el nombre visible de cada color del selector.
     *
     * @param colorRes Recurso de color.
     * @return Recurso de texto con el nombre del color.
     */
    private fun iconColorNameRes(colorRes: Int): Int = when (colorRes) {
        R.color.modulo_icon_courses -> R.string.module_icon_color_courses
        R.color.modulo_icon_messages -> R.string.module_icon_color_messages
        R.color.modulo_icon_glossary -> R.string.module_icon_color_glossary
        R.color.modulo_icon_wiki -> R.string.module_icon_color_wiki
        R.color.modulo_icon_folder -> R.string.module_icon_color_folder
        R.color.modulo_icon_web -> R.string.module_icon_color_web
        R.color.modulo_icon_file -> R.string.module_icon_color_file
        R.color.modulo_icon_quiz -> R.string.module_icon_color_quiz
        R.color.modulo_icon_scrom -> R.string.module_icon_color_scrom
        R.color.modulo_icon_coral -> R.string.module_icon_color_coral
        R.color.modulo_icon_gold -> R.string.module_icon_color_gold
        R.color.modulo_icon_emerald -> R.string.module_icon_color_emerald
        R.color.modulo_icon_cerceta -> R.string.module_icon_color_cerceta
        R.color.modulo_icon_cyan -> R.string.module_icon_color_cyan
        R.color.modulo_icon_indigo -> R.string.module_icon_color_indigo
        R.color.modulo_icon_lavender -> R.string.module_icon_color_lavender
        else -> R.string.module_icon_color_courses
    }

    /**
     * Devuelve el recurso por defecto para la clave dada.
     */
    private fun defaultIconColorRes(key: String): Int = when (key) {
        ThemePreferences.KEY_ICON_COURSES -> R.color.modulo_icon_courses
        ThemePreferences.KEY_ICON_MESSAGES -> R.color.modulo_icon_messages
        ThemePreferences.KEY_ICON_GLOSSARY -> R.color.modulo_icon_glossary
        ThemePreferences.KEY_ICON_WIKI -> R.color.modulo_icon_wiki
        ThemePreferences.KEY_ICON_FOLDER -> R.color.modulo_icon_folder
        ThemePreferences.KEY_ICON_WEB -> R.color.modulo_icon_web
        ThemePreferences.KEY_ICON_FILE -> R.color.modulo_icon_file
        ThemePreferences.KEY_ICON_QUIZ -> R.color.modulo_icon_quiz
        ThemePreferences.KEY_ICON_SCRUM -> R.color.modulo_icon_scrom
        else -> R.color.modulo_icon_courses
    }

    private companion object {
        const val KEY_PENDING_TOGGLE = "pending_biometric_toggle"
    }
}
