package onion.gh0st.iMoodle.ui.calendar

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.databinding.FragmentCalendarBinding
import onion.gh0st.iMoodle.domain.model.calendar.CalendarEvent
import onion.gh0st.iMoodle.ui.assignments.AssignmentDetailFragment
import onion.gh0st.iMoodle.ui.book.BookFragment
import onion.gh0st.iMoodle.ui.common.applySystemBarsInsets
import onion.gh0st.iMoodle.ui.common.showToast
import onion.gh0st.iMoodle.ui.forum.list.ForumFragment
import onion.gh0st.iMoodle.ui.page.PageFragment
import onion.gh0st.iMoodle.ui.quiz.QuizDetailFragment
import onion.gh0st.iMoodle.ui.web.WebLinks

/**
 * Pantalla de la agenda del alumno.
 */
@AndroidEntryPoint
class CalendarFragment : Fragment(R.layout.fragment_calendar) {

    private val viewModel: CalendarViewModel by viewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentCalendarBinding.bind(view)
        binding.appBarCalendar.applySystemBarsInsets()
        val adapter = buildAdapter()
        setupRecyclerView(binding, adapter)
        observeUi(binding, adapter)
    }

    /**
     * Crea el adaptador de la agenda. Al tocar un evento se llama a
     * [onEventClicked].
     *
     * @return El adaptador de la lista.
     */
    private fun buildAdapter() = CalendarAdapter { event -> onEventClicked(event) }

    /**
     * Configura la lista de eventos y el gesto de arrastrar para refrescar.
     *
     * @param binding Vistas de la pantalla.
     * @param adapter Adaptador de la agenda.
     */
    private fun setupRecyclerView(
        binding: FragmentCalendarBinding,
        adapter: CalendarAdapter,
    ) {
        binding.rvCalendar.layoutManager = LinearLayoutManager(requireContext())
        binding.rvCalendar.adapter = adapter
        binding.swipeRefreshCalendar.setOnRefreshListener { viewModel.refresh() }
    }

    /**
     * Empieza a observar el estado y los eventos del ViewModel mientras la
     * pantalla esté visible.
     *
     * @param binding Vistas de la pantalla.
     * @param adapter Adaptador de la agenda.
     */
    private fun observeUi(binding: FragmentCalendarBinding, adapter: CalendarAdapter) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { observeState(binding, adapter) }
                launch { observeEvents() }
            }
        }
    }

    /**
     * Pinta cada nuevo estado: lista de eventos, indicador de carga y
     * mensaje de "sin eventos".
     *
     * @param binding Vistas de la pantalla.
     * @param adapter Adaptador de la agenda.
     */
    private suspend fun observeState(binding: FragmentCalendarBinding, adapter: CalendarAdapter) {
        viewModel.state.collect { state ->
            adapter.submitList(state.items)
            binding.swipeRefreshCalendar.isRefreshing = state.isLoading
            binding.emptyStateCalendar.isVisible = !state.isLoading && state.items.isEmpty()
            binding.rvCalendar.isVisible = state.items.isNotEmpty()
        }
    }

    /**
     * Reacciona a los eventos de un solo uso: mostrar un error.
     *
     * El permiso de alarmas exactas y el de notificaciones los pide
     * `MainActivity`; esta pantalla no abre ajustes del sistema para no
     * duplicar avisos.
     */
    private suspend fun observeEvents() {
        viewModel.uiEvents.collect { event ->
            when (event) {
                is CalendarUiEvent.ShowError -> showToast(event.messageResId)
            }
        }
    }

    /**
     * Gestiona el toque en un evento.
     *
     * ## Qué abre
     *
     * - **Tarea** (`assign`): detalle nativo de la tarea.
     * - **Foro** (`forum`): lista de discusiones del foro.
     * - **Cuestionario** (`quiz`): detalle del cuestionario.
     * - **Página** (`page`) y **libro** (`book`): su lector nativo.
     * - **Cualquier otro módulo** (recurso, carpeta, enlace, SCORM,
     *   evento de curso…): el enlace del evento en el WebView
     *   autenticado, si Moodle lo proporciona.
     *
     * ## Por qué hay un último recurso en el WebView
     *
     * La agenda puede contener tipos de módulo que la app todavía no
     * tiene en nativo. En lugar de dejar al usuario sin nada, se abre
     * la página de Moodle del evento. Así la Agenda sirve para todo,
     * aunque sea con la experiencia web.
     *
     * @param event Evento tocado.
     */
    private fun onEventClicked(event: CalendarEvent) {
        val courseId = event.courseId
        val instanceId = event.instanceId
        if (courseId != null && instanceId != null) {
            when (event.eventType) {
                "assign" -> return openAssignment(courseId, instanceId)
                "forum" -> return openForum(instanceId, event.name)
                "quiz" -> return openQuiz(courseId, instanceId, event.name, event.url)
                "page" -> return openPage(courseId, instanceId, event.name)
                "book" -> return openBook(courseId, instanceId, event.name)
            }
        }
        if (!event.url.isNullOrBlank()) {
            WebLinks.open(requireContext(), event.url, event.name)
        } else {
            showToast(R.string.error_event_no_details)
        }
    }

    /**
     * Navega al detalle de una tarea en `R.id.detail_container`, el
     * contenedor que `MainActivity` superpone al `ViewPager2`.
     *
     * @param courseId Identificador del curso.
     * @param instanceId Identificador de la tarea.
     */
    private fun openAssignment(courseId: Int, instanceId: Int) {
        openDetail(AssignmentDetailFragment.newInstance(courseId, instanceId))
    }

    /**
     * Navega a la lista de discusiones de un foro.
     *
     * @param forumId ID de la instancia del foro.
     * @param forumName Nombre visible.
     */
    private fun openForum(forumId: Int, forumName: String) {
        openDetail(ForumFragment.newInstance(forumId, forumName))
    }

    /**
     * Navega al detalle de un cuestionario.
     *
     * @param courseId ID del curso.
     * @param cmId ID de la instancia del módulo (la agenda entrega
     *   `instance`).
     * @param quizName Nombre visible.
     * @param moduleUrl URL del módulo en Moodle, si existe.
     */
    private fun openQuiz(courseId: Int, cmId: Int, quizName: String, moduleUrl: String?) {
        openDetail(
            QuizDetailFragment.newInstance(
                courseId = courseId,
                cmId = cmId,
                quizName = quizName,
                moduleUrl = moduleUrl,
            ),
        )
    }

    /**
     * Navega al lector de una página.
     *
     * @param courseId ID del curso.
     * @param instanceId ID de la instancia de la página.
     * @param moduleName Nombre visible.
     */
    private fun openPage(courseId: Int, instanceId: Int, moduleName: String) {
        openDetail(PageFragment.newInstance(courseId, instanceId, moduleName))
    }

    /**
     * Navega al lector de un libro.
     *
     * @param courseId ID del curso.
     * @param instanceId ID de la instancia del libro.
     * @param moduleName Nombre visible.
     */
    private fun openBook(courseId: Int, instanceId: Int, moduleName: String) {
        openDetail(BookFragment.newInstance(courseId, instanceId, moduleName))
    }

    /**
     * Sustituye el contenido de `R.id.detail_container` por el
     * fragmento dado y lo añade a la pila de atrás.
     *
     * @param fragment Pantalla que se quiere mostrar.
     */
    private fun openDetail(fragment: Fragment) {
        parentFragmentManager.commit {
            replace(R.id.detail_container, fragment)
            addToBackStack(null)
        }
    }
}