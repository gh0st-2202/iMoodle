package onion.gh0st.iMoodle.ui.courses.detail

import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.core.runCatchingCancellable
import onion.gh0st.iMoodle.databinding.FragmentCourseDetailBinding
import onion.gh0st.iMoodle.domain.model.course.CourseArchive
import onion.gh0st.iMoodle.domain.model.course.CourseFile
import onion.gh0st.iMoodle.domain.model.course.CourseModule
import onion.gh0st.iMoodle.domain.model.course.ModuleType
import onion.gh0st.iMoodle.ui.assignments.AssignmentDetailFragment
import onion.gh0st.iMoodle.ui.book.BookFragment
import onion.gh0st.iMoodle.ui.common.FragmentArgs
import onion.gh0st.iMoodle.ui.page.PageFragment
import onion.gh0st.iMoodle.ui.common.WebUrls
import onion.gh0st.iMoodle.ui.web.WebLinks
import onion.gh0st.iMoodle.ui.common.applySystemBarsInsets
import onion.gh0st.iMoodle.ui.common.showToast
import onion.gh0st.iMoodle.ui.common.tintOverflowIcon
import onion.gh0st.iMoodle.ui.files.CourseFileActionDialog
import onion.gh0st.iMoodle.ui.files.CourseFileOpener
import onion.gh0st.iMoodle.ui.files.CourseFilesFragment
import onion.gh0st.iMoodle.ui.forum.list.ForumFragment
import onion.gh0st.iMoodle.ui.glossary.GlossaryFragment
import onion.gh0st.iMoodle.ui.grades.GradesFragment
import onion.gh0st.iMoodle.ui.quiz.QuizDetailFragment
import onion.gh0st.iMoodle.ui.wiki.WikiFragment

/**
 * Pantalla de detalle de un curso: secciones y módulos con un filtro
 * por sección.
 *
 * Desde aquí se navega a las pantallas de detalle (tarea, carpeta,
 * foro, glosario, wiki, módulo genérico) en `R.id.detail_container`, el
 * contenedor que `MainActivity` superpone al `ViewPager2`. Los enlaces se
 * abren en el navegador del sistema y los recursos en el WebView
 * autenticado.
 * Se crea con [newInstance]; la lógica vive en [CourseDetailViewModel].
 */
@AndroidEntryPoint
class CourseDetailFragment : Fragment(R.layout.fragment_course_detail) {

    private var courseName: String = ""

    private val viewModel: CourseDetailViewModel by viewModels()

    /**
     * Indica si el diálogo de resultado de exportación ya está en
     * pantalla, para no abrirlo varias veces con cada emisión del
     * estado.
     */
    private var exportResultDialogShown: Boolean = false

    /**
     * Selector de destino para guardar el ZIP exportado.
     *
     * Usa el selector de documentos del sistema (`SAF`), así que
     * funciona en todas las versiones soportadas sin pedir permisos de
     * almacenamiento.
     */
    private val saveArchiveLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri -> onArchiveDestinationChosen(uri) }

    companion object {
        /**
         * Crea el fragmento para un curso concreto.
         *
         * @param courseId Identificador del curso.
         * @param courseName Nombre del curso, que se muestra como título.
         * @return El fragmento con sus argumentos ya configurados.
         */
        fun newInstance(courseId: Int, courseName: String): CourseDetailFragment =
            CourseDetailFragment().apply {
                arguments = Bundle().apply {
                    putInt(FragmentArgs.COURSE_ID, courseId)
                    putString(FragmentArgs.COURSE_NAME, courseName)
                }
            }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        courseName = arguments?.getString(FragmentArgs.COURSE_NAME) ?: ""
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentCourseDetailBinding.bind(view)
        setupToolbar(binding)
        binding.appBarDetail.applySystemBarsInsets()
        val adapter = buildAdapter()
        setupRecyclerView(binding, adapter)
        observeState(binding, adapter)
    }

    /**
     * Pone el nombre del curso como título de la barra superior y hace que
     * la flecha de volver cierre esta pantalla.
     *
     * @param binding Vistas de la pantalla.
     */
    private fun setupToolbar(binding: FragmentCourseDetailBinding) {
        binding.toolbarDetail.title = courseName
        binding.toolbarDetail.setNavigationOnClickListener {
            parentFragmentManager.popBackStack()
        }
        binding.toolbarDetail.inflateMenu(R.menu.menu_course_detail)
        binding.toolbarDetail.tintOverflowIcon()
        binding.toolbarDetail.setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                R.id.action_course_grades -> {
                    openGrades()
                    true
                }

                R.id.action_course_moodle -> {
                    openInMoodle()
                    true
                }

                R.id.action_course_export -> {
                    confirmExportCourse()
                    true
                }

                else -> false
            }
        }
    }

    /**
     * Navega a la pantalla de notas del curso usando `detail_container`.
     */
    private fun openGrades() {
        val courseId = arguments?.getInt(FragmentArgs.COURSE_ID) ?: 0
        parentFragmentManager.commit {
            replace(
                R.id.detail_container,
                GradesFragment.newInstance(courseId, courseName),
            )
            addToBackStack(null)
        }
    }

    /**
     * Abre la portada del curso en el WebView autenticado de Moodle.
     *
     * `WebLinks.open` enruta la URL al `MoodleWebViewActivity` cuando el
     * host coincide con el de Moodle, así que la sesión y las cookies
     * las pone la propia app. Si no hay sesión web, se avisa en lugar
     * de abrir una URL incompleta.
     */
    private fun openInMoodle() {
        val url = viewModel.moodleCourseUrl()
        if (url == null) {
            showToast(R.string.error_moodle_unavailable)
            return
        }
        WebLinks.open(requireContext(), url, courseName)
    }

    /**
     * Pide confirmación antes de exportar el curso completo.
     *
     * ## Por qué confirmar
     *
     * Porque la exportación descarga todos los archivos del curso y
     * puede consumir bastantes datos y tiempo. El aviso lo deja claro
     * antes de empezar.
     */
    private fun confirmExportCourse() {
        if (viewModel.state.value.exportProgress != null) return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.dialog_export_title)
            .setMessage(R.string.dialog_export_message)
            .setPositiveButton(R.string.action_export) { _, _ ->
                viewModel.startExport(courseName)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    /**
     * Crea el adaptador de la lista de módulos. Al tocar un módulo se decide
     * qué pantalla abrir con [routeModule].
     *
     * @return El adaptador de la lista.
     */
    private fun buildAdapter() = CourseDetailAdapter(
        onModuleClick = { moduleType -> routeModule(moduleType) },
        onCompletionClick = { module -> viewModel.toggleCompletion(module) },
    )

    /**
     * Configura la lista de módulos y el gesto de arrastrar para refrescar.
     *
     * @param binding Vistas de la pantalla.
     * @param adapter Adaptador que pinta las secciones y los módulos.
     */
    private fun setupRecyclerView(
        binding: FragmentCourseDetailBinding,
        adapter: CourseDetailAdapter,
    ) {
        binding.rvCourseDetail.layoutManager = LinearLayoutManager(requireContext())
        binding.rvCourseDetail.adapter = adapter
        binding.swipeRefreshDetail.setOnRefreshListener { viewModel.refresh() }
    }

    /**
     * Pinta cada nuevo estado (lista, indicador de carga, chips de filtro y
     * progreso de exportación) y muestra un aviso si la carga del curso falla.
     *
     * Los chips solo se reconstruyen cuando cambia la lista de secciones, y se
     * marcan según la sección que el ViewModel tiene seleccionada, de modo que
     * la pantalla sigue siendo coherente tras recrear la vista.
     *
     * @param binding Vistas de la pantalla.
     * @param adapter Adaptador al que se entrega la lista.
     */
    private fun observeState(
        binding: FragmentCourseDetailBinding,
        adapter: CourseDetailAdapter,
    ) {
        var previousSections: List<String>? = null
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.state.collect { state ->
                        adapter.submitList(state.items)
                        binding.swipeRefreshDetail.isRefreshing = state.isLoading
                        if (previousSections != state.sections) {
                            previousSections = state.sections
                            populateChips(binding.chipGroupSections, state.sections, state.selectedSection)
                        }
                        renderExportProgress(binding, state)
                        state.exportedArchive?.let { archive -> showExportResultDialog(archive) }
                    }
                }
                launch {
                    viewModel.events.collect { event ->
                        when (event) {
                            CourseDetailUiEvent.LoadFailed -> showToast(R.string.error_unexpected)
                            CourseDetailUiEvent.CompletionUpdated ->
                                showToast(R.string.toast_completion_updated)
                            CourseDetailUiEvent.CompletionFailed ->
                                showToast(R.string.error_completion_update)
                            CourseDetailUiEvent.ExportNoFiles ->
                                showToast(R.string.error_export_no_files, longDuration = true)
                            CourseDetailUiEvent.ExportFailed ->
                                showToast(R.string.toast_export_error, longDuration = true)
                            is CourseDetailUiEvent.OpeningFile ->
                                showToast(R.string.toast_opening_file, event.fileName)
                            is CourseDetailUiEvent.DownloadingFile ->
                                showToast(R.string.toast_downloading, event.fileName)
                            CourseDetailUiEvent.OpenFileFailed ->
                                showToast(R.string.toast_file_open_error, longDuration = true)
                            CourseDetailUiEvent.DownloadFailed ->
                                showToast(R.string.toast_download_error, longDuration = true)
                            CourseDetailUiEvent.NoAppToOpen ->
                                showToast(R.string.toast_no_app_to_open, longDuration = true)
                        }
                    }
                }
            }
        }
    }

    /**
     * Refleja el progreso de la exportación en la barra superior.
     *
     * Mientras se prepara el plan de carpetas no se conoce el total de
     * archivos; en ese momento la barra se muestra indeterminada.
     *
     * @param binding Vistas de la pantalla.
     * @param state Estado actual de la pantalla.
     */
    private fun renderExportProgress(
        binding: FragmentCourseDetailBinding,
        state: CourseDetailUiState,
    ) {
        val progress = state.exportProgress
        binding.progressExport.isVisible = progress != null
        binding.txtExportStatus.isVisible = progress != null
        if (progress == null) return

        if (progress.totalFiles <= 0) {
            binding.progressExport.isIndeterminate = true
            binding.txtExportStatus.text = getString(R.string.export_progress_preparing)
        } else {
            binding.progressExport.isIndeterminate = false
            binding.progressExport.max = progress.totalFiles
            binding.progressExport.setProgressCompat(progress.completedFiles, true)
            binding.txtExportStatus.text = resources.getQuantityString(
                R.plurals.export_progress,
                progress.totalFiles,
                progress.completedFiles,
                progress.totalFiles,
            )
        }
    }

    /**
     * Muestra el diálogo con el resultado de la exportación.
     *
     * Ofrece guardar el ZIP con el selector de documentos del sistema.
     * Si el usuario lo cierra, se borra el fichero temporal.
     *
     * @param archive ZIP generado y pendiente de guardar.
     */
    private fun showExportResultDialog(archive: CourseArchive) {
        if (exportResultDialogShown) return
        exportResultDialogShown = true
        val message = buildString {
            append(getString(R.string.dialog_export_done_message, archive.fileCount))
            if (archive.skippedCount > 0) {
                append("\n\n")
                append(
                    resources.getQuantityString(
                        R.plurals.dialog_export_skipped,
                        archive.skippedCount,
                        archive.skippedCount,
                    ),
                )
            }
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.dialog_export_done_title)
            .setMessage(message)
            .setPositiveButton(R.string.action_save) { _, _ ->
                saveArchiveLauncher.launch(archive.fileName)
            }
            .setNegativeButton(R.string.action_close) { _, _ ->
                exportResultDialogShown = false
                viewModel.clearExportResult()
            }
            .setOnCancelListener {
                exportResultDialogShown = false
                viewModel.clearExportResult()
            }
            .show()
    }

    /**
     * Copia el ZIP temporal al destino que el usuario ha elegido.
     *
     * ## Por qué se copia en segundo plano
     *
     * Porque un ZIP de un curso puede pesar bastante y bloquear el hilo
     * principal. La copia se hace en `Dispatchers.IO`.
     *
     * ## Si el usuario cancela el selector
     *
     * Se vuelve a mostrar el diálogo de resultado para que pueda
     * intentarlo otra vez o cerrarlo sin perder el ZIP.
     *
     * @param uri Destino elegido, o `null` si el usuario canceló.
     */
    private fun onArchiveDestinationChosen(uri: Uri?) {
        val archive = viewModel.state.value.exportedArchive
        if (archive == null) {
            showToast(R.string.toast_export_save_error, longDuration = true)
            return
        }
        if (uri == null) {
            exportResultDialogShown = false
            showExportResultDialog(archive)
            return
        }
        val currentContext = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    currentContext.contentResolver.openOutputStream(uri)?.use { output ->
                        archive.file.inputStream().use { input -> input.copyTo(output) }
                    } ?: error("No se pudo abrir el destino del ZIP")
                }.isSuccess
            }
            if (saved) {
                exportResultDialogShown = false
                viewModel.clearExportResult()
                showToast(R.string.toast_export_saved)
            } else {
                exportResultDialogShown = false
                showToast(R.string.toast_export_save_error, longDuration = true)
                showExportResultDialog(archive)
            }
        }
    }

    /**
     * Reconstruye los chips de filtro: "Todos" más uno por sección.
     *
     * @param chipGroup Contenedor de los chips.
     * @param sections Nombres de las secciones del curso.
     * @param selectedSection Sección seleccionada actualmente, o `null` si se
     *   muestran todas.
     */
    private fun populateChips(chipGroup: ChipGroup, sections: List<String>, selectedSection: String?) {
        chipGroup.removeAllViews()
        chipGroup.addView(
            chip(
                text = getString(R.string.filter_all),
                selected = selectedSection == null,
                onClick = { viewModel.setSection(null) },
            ),
        )
        sections.forEach { section ->
            chipGroup.addView(
                chip(
                    text = section,
                    selected = section == selectedSection,
                    onClick = { viewModel.setSection(section) },
                ),
            )
        }
    }

    /**
     * Crea un chip seleccionable con el texto indicado.
     *
     * @param text Texto del chip.
     * @param selected `true` si debe aparecer marcado.
     * @param onClick Acción al pulsarlo.
     * @return El chip listo para añadir al grupo.
     */
    private fun chip(text: String, selected: Boolean, onClick: () -> Unit): Chip =
        Chip(requireContext()).apply {
            id = View.generateViewId()
            this.text = text
            isCheckable = true
            isCheckedIconVisible = true
            isChecked = selected
            setOnClickListener { onClick() }
        }

    /**
     * Decide qué pantalla abrir según el tipo de módulo tocado: tarea,
     * recurso, carpeta, enlace, foro, glosario, wiki o genérico. Las
     * etiquetas no hacen nada.
     *
     * Antes de navegar avisa a Moodle de que el módulo se ha abierto,
     * para que cuenten las actividades con finalización automática por
     * "ver".
     *
     * @param moduleType Módulo tocado, ya clasificado por tipo.
     */
    private fun routeModule(moduleType: ModuleType) {
        if (moduleType !is ModuleType.Label) {
            viewModel.markModuleViewed(moduleType.module)
        }
        when (moduleType) {
            is ModuleType.Assignment -> openAssignment(moduleType.module)
            is ModuleType.Resource -> openResource(moduleType.module)
            is ModuleType.Folder -> openFolder(moduleType.module)
            is ModuleType.Url -> openUrl(moduleType.module)
            is ModuleType.Page -> openPage(moduleType.module)
            is ModuleType.Book -> openBook(moduleType.module)
            is ModuleType.Scorm -> openScorm(moduleType.module)
            is ModuleType.Forum -> openForum(moduleType.module)
            is ModuleType.Glossary -> openGlossary(moduleType.module)
            is ModuleType.Wiki -> openWiki(moduleType.module)
            is ModuleType.Quiz -> openQuiz(moduleType.module)
            is ModuleType.Label -> Unit
            is ModuleType.Other -> openGeneric(moduleType.module)
        }
    }

    /**
     * Navega al detalle de la tarea usando `detail_container`.
     */
    private fun openAssignment(module: CourseModule) {
        val courseId = arguments?.getInt(FragmentArgs.COURSE_ID) ?: 0
        parentFragmentManager.commit {
            replace(
                R.id.detail_container,
                AssignmentDetailFragment.newInstance(courseId, module.instance),
            )
            addToBackStack(null)
        }
    }

    /**
     * Abre un recurso. Con un solo archivo lo abre en el WebView
     * autenticado; con varios lo abre como carpeta; sin archivos avisa
     * al usuario.
     *
     * @param module Módulo de tipo recurso.
     */
    private fun openResource(module: CourseModule) = when {
        module.files.size == 1 -> openFile(module.files.first())
        module.files.size > 1 -> openFolder(module)
        else -> showToast(R.string.error_resource_no_files)
    }

    /**
     * Navega a la pantalla de archivos usando `detail_container`.
     */
    private fun openFolder(module: CourseModule) {
        val courseId = arguments?.getInt(FragmentArgs.COURSE_ID) ?: 0
        parentFragmentManager.commit {
            replace(
                R.id.detail_container,
                CourseFilesFragment.newInstance(
                    courseId = courseId,
                    moduleId = module.id,
                    moduleName = module.name,
                    moduleDescription = module.description,
                    moduleUrl = module.url,
                ),
            )
            addToBackStack(null)
        }
    }

    /**
     * Abre un módulo de tipo enlace en el navegador del sistema.
     *
     * La URL real se pide al ViewModel; solo se abre si es una URL web segura
     * ([WebUrls.isSafeWebUrl]). Si no hay URL, no es segura o no hay navegador,
     * se avisa con un mensaje.
     *
     * @param module Módulo de tipo enlace.
     */
    private fun openUrl(module: CourseModule) {
        viewLifecycleOwner.lifecycleScope.launch {
            val externalUrl = viewModel.getExternalUrl(module.instance)
            when {
                externalUrl.isNullOrBlank() -> showToast(R.string.error_open_url)
                !WebUrls.isSafeWebUrl(externalUrl) -> showToast(R.string.error_unsafe_url)
                else -> WebLinks.open(requireContext(), externalUrl, module.name)
            }
        }
    }

    /**
     * Navega al foro usando `detail_container`.
     */
    private fun openForum(module: CourseModule) {
        parentFragmentManager.commit {
            replace(
                R.id.detail_container,
                ForumFragment.newInstance(module.instance, module.name, module.url),
            )
            addToBackStack(null)
        }
    }

    /**
     * Navega al glosario usando `detail_container`.
     *
     * @param module Módulo de tipo glosario.
     */
    private fun openGlossary(module: CourseModule) {
        parentFragmentManager.commit {
            replace(
                R.id.detail_container,
                GlossaryFragment.newInstance(module.instance, module.name, module.url),
            )
            addToBackStack(null)
        }
    }

    /**
     * Navega a la wiki usando `detail_container`.
     *
     * @param module Módulo de tipo wiki.
     */
    private fun openWiki(module: CourseModule) {
        parentFragmentManager.commit {
            replace(
                R.id.detail_container,
                WikiFragment.newInstance(module.instance, module.name, module.url),
            )
            addToBackStack(null)
        }
    }

    /**
     * Navega al detalle de un cuestionario usando `detail_container`.
     *
     * @param module Módulo de tipo cuestionario.
     */
    private fun openQuiz(module: CourseModule) {
        val courseId = arguments?.getInt(FragmentArgs.COURSE_ID) ?: 0
        parentFragmentManager.commit {
            replace(
                R.id.detail_container,
                QuizDetailFragment.newInstance(
                    courseId = courseId,
                    cmId = module.id,
                    quizName = module.name,
                    moduleUrl = module.url,
                ),
            )
            addToBackStack(null)
        }
    }

    /**
     * Navega a la pantalla de una página usando `detail_container`.
     *
     * @param module Módulo de tipo página.
     */
    private fun openPage(module: CourseModule) {
        val courseId = arguments?.getInt(FragmentArgs.COURSE_ID) ?: 0
        parentFragmentManager.commit {
            replace(
                R.id.detail_container,
                PageFragment.newInstance(courseId, module.instance, module.name, module.url),
            )
            addToBackStack(null)
        }
    }

    /**
     * Navega a la pantalla de un libro usando `detail_container`.
     *
     * @param module Módulo de tipo libro.
     */
    private fun openBook(module: CourseModule) {
        val courseId = arguments?.getInt(FragmentArgs.COURSE_ID) ?: 0
        parentFragmentManager.commit {
            replace(
                R.id.detail_container,
                BookFragment.newInstance(courseId, module.instance, module.name, module.url),
            )
            addToBackStack(null)
        }
    }

    /**
     * Abre un paquete SCORM en Moodle dentro de la app.
     *
     * @param module Módulo de tipo SCORM.
     */
    private fun openScorm(module: CourseModule) {
        WebLinks.open(requireContext(), module.url, module.name)
    }

    /**
     * Navega a la pantalla genérica usando `detail_container`.
     */
    private fun openGeneric(module: CourseModule) {        parentFragmentManager.commit {
            replace(
                R.id.detail_container,
                GenericModuleFragment.newInstance(module),
            )
            addToBackStack(null)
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
     * Abre un archivo del curso: HTML, texto e imágenes en el WebView;
     * PDF, ZIP y documentos con una app externa.
     *
     * @param file Archivo pulsado.
     */
    private fun openFileInApp(file: CourseFile) {
        CourseFileOpener.open(requireContext(), file) { externalFile ->
            viewModel.openFileExternally(externalFile)
        }
    }

}
