package onion.gh0st.iMoodle.ui.files

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.databinding.FragmentCourseFilesBinding
import onion.gh0st.iMoodle.domain.model.course.CourseFile
import onion.gh0st.iMoodle.ui.common.FragmentArgs
import onion.gh0st.iMoodle.ui.common.HtmlUtils
import onion.gh0st.iMoodle.ui.common.applySystemBarsInsets
import onion.gh0st.iMoodle.ui.common.showToast
import onion.gh0st.iMoodle.ui.web.setupModuleMoodleMenu

/**
 * Pantalla con la lista de archivos de un módulo de curso.
 *
 * ## Qué muestra
 *
 * - **Toolbar**: con el nombre del módulo.
 * - **Cabecera** (opcional): con el nombre y la descripción del
 *   módulo.
 * - **Lista de archivos**: cada uno se abre con un click en el
 *   WebView autenticado o se descarga, según lo que elija el usuario
 *   en el diálogo de acciones.
 * - **Pull-to-refresh**: para recargar la lista.
 *
 * ## Cuándo se abre
 *
 * Desde `CourseDetailFragment`, cuando el usuario pulsa un módulo con
 * varios archivos (o una carpeta).
 */
@AndroidEntryPoint
class CourseFilesFragment : Fragment(R.layout.fragment_course_files) {

    /** Nombre del módulo, recibido como argumento. */
    private var moduleName: String? = null

    /** Descripción del módulo, recibida como argumento. */
    private var moduleDescription: String? = null

    /** URL del módulo en Moodle, para «Abrir en Moodle». */
    private var moduleUrl: String? = null

    /** ViewModel de la pantalla. */
    private val viewModel: CourseFilesViewModel by viewModels()

    companion object {

        /**
         * Construye una instancia del Fragment con los datos del
         * módulo.
         *
         * @param courseId ID del curso.
         * @param moduleId ID de la instancia del módulo (`cmid`).
         * @param moduleName Nombre visible del módulo (opcional).
         * @param moduleDescription Descripción HTML del módulo
         *   (opcional).
         * @param moduleUrl URL del módulo en Moodle (opcional).
         * @return El Fragment listo para añadir al `FragmentManager`.
         */
        fun newInstance(
            courseId: Int,
            moduleId: Int,
            moduleName: String? = null,
            moduleDescription: String? = null,
            moduleUrl: String? = null,
        ): CourseFilesFragment = CourseFilesFragment().apply {
            arguments = Bundle().apply {
                putInt(FragmentArgs.COURSE_ID, courseId)
                putInt(FragmentArgs.MODULE_ID, moduleId)
                putString(FragmentArgs.MODULE_NAME, moduleName)
                putString(FragmentArgs.MODULE_DESCRIPTION, moduleDescription)
                putString(FragmentArgs.MODULE_URL, moduleUrl)
            }
        }
    }

    /**
     * Ciclo de vida de creación del Fragment.
     *
     * Recupera el nombre y la descripción del módulo de los
     * argumentos. Se hace en `onCreate` para que sobrevivan a una
     * recreación de la vista.
     *
     * @param savedInstanceState Estado previo.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        moduleName = arguments?.getString(FragmentArgs.MODULE_NAME)
        moduleDescription = arguments?.getString(FragmentArgs.MODULE_DESCRIPTION)
        moduleUrl = arguments?.getString(FragmentArgs.MODULE_URL)
    }

    /**
     * Ciclo de vida de la vista.
     *
     * @param view Vista raíz inflada.
     * @param savedInstanceState Estado previo.
     */
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentCourseFilesBinding.bind(view)
        setupToolbar(binding)
        setupHeader(binding)
        binding.appBarFiles.applySystemBarsInsets()
        val adapter = buildAdapter()
        setupRecyclerView(binding, adapter)
        observeUi(binding, adapter)
    }

    /**
     * Configura el toolbar con el nombre del módulo y botón atrás.
     *
     * @param binding Binding de la vista.
     */
    private fun setupToolbar(binding: FragmentCourseFilesBinding) {
        binding.toolbarFiles.title = moduleName ?: getString(R.string.title_files)
        binding.toolbarFiles.setNavigationOnClickListener {
            parentFragmentManager.popBackStack()
        }
        binding.toolbarFiles.setupModuleMoodleMenu(moduleUrl, moduleName)
    }

    /**
     * Muestra u oculta la cabecera con nombre + descripción del
     * módulo.
     *
     * ## Cuándo se oculta
     *
     * Si el módulo no tiene ni nombre ni descripción. En ese caso,
     * mostrar una cabecera vacía sería ruido visual.
     *
     * ## Sobre la descripción
     *
     * Se limpia de HTML con `HtmlUtils.stripHtml` porque el
     * `TextView` de la cabecera no preserva estructura.
     *
     * @param binding Binding de la vista.
     */
    private fun setupHeader(binding: FragmentCourseFilesBinding) {
        if (moduleName.isNullOrBlank() && moduleDescription.isNullOrBlank()) {
            binding.layoutHeader.isVisible = false
            return
        }
        binding.layoutHeader.isVisible = true
        binding.txtModuleTitle.isVisible = !moduleName.isNullOrBlank()
        binding.txtModuleTitle.text = moduleName ?: ""
        val plainDescription = moduleDescription?.let(HtmlUtils::stripHtml).orEmpty()
        binding.txtModuleDescription.isVisible = plainDescription.isNotBlank()
        binding.txtModuleDescription.text = plainDescription
    }

    /**
     * Construye el adapter de archivos con el callback de apertura.
     *
     * @return Adapter listo para el `RecyclerView`.
     */
    private fun buildAdapter() = CourseFilesAdapter { file -> openFile(file) }

    /**
     * Configura el `RecyclerView` y el pull-to-refresh.
     *
     * @param binding Binding de la vista.
     * @param adapter Adapter ya construido.
     */
    private fun setupRecyclerView(
        binding: FragmentCourseFilesBinding,
        adapter: CourseFilesAdapter,
    ) {
        binding.rvFiles.layoutManager = LinearLayoutManager(requireContext())
        binding.rvFiles.adapter = adapter
        binding.swipeRefreshFiles.setOnRefreshListener { viewModel.refresh() }
    }

    /**
     * Observa el estado y los eventos del ViewModel en paralelo.
     *
     * @param binding Binding de la vista.
     * @param adapter Adapter al que enviar la lista.
     */
    private fun observeUi(binding: FragmentCourseFilesBinding, adapter: CourseFilesAdapter) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { observeState(binding, adapter) }
                launch { observeEvents() }
            }
        }
    }

    /**
     * Refleja el estado del ViewModel en la UI.
     *
     * @param binding Binding de la vista.
     * @param adapter Adapter al que enviar la lista.
     */
    private suspend fun observeState(
        binding: FragmentCourseFilesBinding,
        adapter: CourseFilesAdapter,
    ) {
        viewModel.state.collect { state ->
            adapter.submitList(state.files)
            binding.swipeRefreshFiles.isRefreshing = state.isLoading
        }
    }

    /**
     * Consume los eventos de un solo uso del ViewModel.
     */
    private suspend fun observeEvents() {
        viewModel.events.collect { event ->
            when (event) {
                is CourseFilesUiEvent.ShowError ->
                    showToast(event.messageResId, event.arg, longDuration = true)
                is CourseFilesUiEvent.OpeningFile ->
                    showToast(R.string.toast_opening_file, event.fileName)
                is CourseFilesUiEvent.DownloadingFile ->
                    showToast(R.string.toast_downloading, event.fileName)
            }
        }
    }

    /**
     * Pregunta qué hacer con el archivo pulsado y ejecuta la acción
     * elegida.
     *
     * @param file Archivo pulsado.
     */
    private fun openFile(file: CourseFile) {
        CourseFileActionDialog.show(
            context = requireContext(),
            file = file,
            onOpen = { openFileInApp(file) },
            onDownload = { viewModel.downloadFile(file) },
        )
    }

    /**
     * Abre el archivo: HTML, texto e imágenes en el WebView; PDF, ZIP
     * y documentos con una app externa.
     *
     * @param file Archivo pulsado.
     */
    private fun openFileInApp(file: CourseFile) {
        CourseFileOpener.open(requireContext(), file) { externalFile ->
            viewModel.openFileExternally(externalFile)
        }
    }
}