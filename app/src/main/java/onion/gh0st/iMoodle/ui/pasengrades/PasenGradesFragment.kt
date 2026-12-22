package onion.gh0st.iMoodle.ui.pasengrades

import android.os.Bundle
import android.view.View
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.chip.Chip
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.databinding.FragmentPasenGradesBinding
import onion.gh0st.iMoodle.domain.model.pasen.PasenSubjectGrade
import onion.gh0st.iMoodle.ui.common.PasenTwoFactorUi
import onion.gh0st.iMoodle.ui.common.animatePageChange
import onion.gh0st.iMoodle.ui.common.applySystemBarsInsets
import onion.gh0st.iMoodle.ui.common.onHorizontalFling
import onion.gh0st.iMoodle.ui.common.pageShift
import onion.gh0st.iMoodle.ui.common.showToast

/**
 * Pantalla de calificaciones de iPasen.
 *
 * ## Qué muestra
 *
 * - **Chips de convocatorias** (1ª Evaluación, 2ª…), con el mismo
 *   estilo que el resto de pantallas de iPasen de la app.
 * - **Tarjetas de asignaturas** de la convocatoria seleccionada, con
 *   su indicador de color y su nota.
 * - **Observación general** de la convocatoria como burbuja al final.
 * - **Detalle de asignatura** tipo bottom sheet al pulsar una tarjeta.
 * - **Pull-to-refresh** para recargar.
 *
 * ## Cómo se abre
 *
 * Desde Perfil › Mis datos académicos, como pantalla de detalle con
 * su propia toolbar y flecha de volver.
 */
@AndroidEntryPoint
class PasenGradesFragment : Fragment(R.layout.fragment_pasen_grades) {

    /** ViewModel de la pantalla. */
    private val viewModel: PasenGradesViewModel by viewModels()

    /** Diálogo de verificación en dos pasos de iPasen. */
    private val twoFactorUi by lazy { PasenTwoFactorUi(this) }

    /**
     * Última convocatoria pintada, para calcular la dirección de la
     * transición cuando cambia (deslizando o con las pestañas).
     */
    private var shownConvocatoria: String? = null

    /** Evita que el cambio programático de chips se confunda con un toque. */
    private var syncingChips = false

    /**
     * Convocatorias pintadas en el `ChipGroup`. Si cambian, hay que
     * reconstruir los chips.
     */
    private var shownCourses: List<String>? = null

    /**
     * Ciclo de vida de la vista.
     *
     * @param view Vista raíz.
     * @param savedInstanceState Estado previo.
     */
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentPasenGradesBinding.bind(view)
        binding.appBarPasenGrades.applySystemBarsInsets()
        binding.toolbarPasenGrades.setNavigationOnClickListener {
            parentFragmentManager.popBackStack()
        }
        shownConvocatoria = null
        shownCourses = null
        syncingChips = false

        val adapter = PasenGradesAdapter(::showSubjectDetail)
        setupRecyclerView(binding, adapter)
        setupConvocatoriaChips(binding)

        observeUi(binding, adapter)
        twoFactorUi.bind(
            challenge = viewModel.twoFactorChallenge,
            isSubmitting = viewModel.isSubmittingTwoFactor,
            onSubmit = viewModel::submitTwoFactor,
            onCancel = viewModel::cancelTwoFactor,
        )
    }

    /**
     * Conecta los chips de convocatorias con el ViewModel.
     *
     * @param binding Binding de la vista.
     */
    private fun setupConvocatoriaChips(binding: FragmentPasenGradesBinding) {
        binding.chipGroupConvocatorias.setOnCheckedStateChangeListener { group, checkedIds ->
            if (syncingChips) return@setOnCheckedStateChangeListener
            val chip = checkedIds.firstOrNull()?.let { id -> group.findViewById<Chip>(id) }
                ?: return@setOnCheckedStateChangeListener
            val course = chip.tag as? String ?: return@setOnCheckedStateChangeListener
            viewModel.setConvocatoria(course)
        }
    }

    /**
     * Configura el `RecyclerView` y el pull-to-refresh.
     *
     * Se desactiva el animador de items: al cambiar de convocatoria, la
     * transición la hace el contenedor completo (como una página), no
     * cada fila.
     *
     * @param binding Binding de la vista.
     * @param adapter Adapter ya construido.
     */
    private fun setupRecyclerView(
        binding: FragmentPasenGradesBinding,
        adapter: PasenGradesAdapter,
    ) {
        binding.rvPasenGrades.layoutManager = LinearLayoutManager(requireContext())
        binding.rvPasenGrades.adapter = adapter
        binding.rvPasenGrades.itemAnimator = null
        binding.rvPasenGrades.onHorizontalFling(
            onSwipeLeft = viewModel::showNextConvocatoria,
            onSwipeRight = viewModel::showPreviousConvocatoria,
        )
        /*
         * Con la lista vacía la RecyclerView está oculta y el toque cae en
         * el contenedor. Se escucha ahí también para que el gesto siga
         * funcionando sin datos.
         */
        binding.pasenGradesContent.onHorizontalFling(
            onSwipeLeft = viewModel::showNextConvocatoria,
            onSwipeRight = viewModel::showPreviousConvocatoria,
            consumeTouches = true,
        )
        binding.swipeRefreshPasenGrades.setOnRefreshListener { viewModel.refresh() }
        binding.btnPasenGradesRetry.setOnClickListener { viewModel.refresh() }
    }

    /**
     * Observa el estado y los eventos del ViewModel en paralelo.
     *
     * @param binding Binding de la vista.
     * @param adapter Adapter al que enviar la lista.
     */
    private fun observeUi(
        binding: FragmentPasenGradesBinding,
        adapter: PasenGradesAdapter,
    ) {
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
        binding: FragmentPasenGradesBinding,
        adapter: PasenGradesAdapter,
    ) {
        viewModel.state.collect { state ->
            syncConvocatoriaChips(binding, state)
            val items = buildListItems(state)
            adapter.submitList(items)
            binding.swipeRefreshPasenGrades.isRefreshing = state.isLoading
            binding.rvPasenGrades.isVisible = items.isNotEmpty()
            binding.scrollConvocatorias.isVisible = state.convocatorias.isNotEmpty()

            val isEmpty = !state.isLoading && items.isEmpty()
            binding.emptyStatePasenGrades.isVisible = isEmpty
            if (isEmpty) {
                binding.txtPasenGradesEmpty.setText(
                    if (state.hasError) R.string.error_pasen_grades_load else R.string.empty_pasen_grades,
                )
            }
            binding.btnPasenGradesRetry.isVisible = state.hasError && items.isEmpty()

            val previousConvocatoria = shownConvocatoria
            if (previousConvocatoria != null && previousConvocatoria != state.selectedConvocatoria) {
                val fromIndex = state.convocatorias.indexOfFirst { it.course == previousConvocatoria }
                val toIndex = state.convocatorias.indexOfFirst { it.course == state.selectedConvocatoria }
                binding.pasenGradesContent.animatePageChange(pageShift(fromIndex, toIndex))
            }
            shownConvocatoria = state.selectedConvocatoria
        }
    }

    /**
     * Construye los elementos visibles de la convocatoria seleccionada.
     *
     * Las asignaturas se pintan en el orden recibido, con su índice de
     * color estable. La observación de la convocatoria se añade al
     * final como burbuja, igual que en iPasen.
     *
     * @param state Estado actual de la pantalla.
     * @return Elementos para el adapter.
     */
    private fun buildListItems(state: PasenGradesUiState): List<PasenGradesListItem> {
        val items = mutableListOf<PasenGradesListItem>()
        val convocatoria = state.selectedConvocatoriaData

        state.subjects.forEach { subject ->
            items += PasenGradesListItem.Subject(
                grade = subject,
                colorIndex = state.colorIndices[subject.name] ?: 0,
            )
        }

        val observation = convocatoria?.observation?.takeIf { it.isNotBlank() }
        if (observation != null && state.subjects.isNotEmpty()) {
            items += PasenGradesListItem.Observation(
                text = observation,
                author = convocatoria.tutorName,
                role = convocatoria.tutorDescription,
            )
        }
        return items
    }

    /**
     * Reconstruye los chips de convocatorias si cambia la lista y marca
     * el que esté seleccionado.
     *
     * @param binding Binding de la vista.
     * @param state Estado actual de la pantalla.
     */
    private fun syncConvocatoriaChips(
        binding: FragmentPasenGradesBinding,
        state: PasenGradesUiState,
    ) {
        val courses = state.convocatorias.map { convocatoria -> convocatoria.course }
        if (courses != shownCourses) {
            shownCourses = courses
            syncingChips = true
            binding.chipGroupConvocatorias.removeAllViews()
            state.convocatorias.forEach { convocatoria ->
                val chip = Chip(requireContext()).apply {
                    id = View.generateViewId()
                    text = convocatoria.course
                    isCheckable = true
                    isCheckedIconVisible = false
                    tag = convocatoria.course
                }
                binding.chipGroupConvocatorias.addView(chip)
            }
            syncingChips = false
        }

        val selectedCourse = state.selectedConvocatoria ?: return
        val selectedChip = binding.chipGroupConvocatorias.children
            .filterIsInstance<Chip>()
            .firstOrNull { chip -> chip.tag == selectedCourse }
            ?: return
        if (binding.chipGroupConvocatorias.checkedChipId != selectedChip.id) {
            syncingChips = true
            selectedChip.isChecked = true
            syncingChips = false
        }
    }

    /**
     * Abre el detalle de una asignatura en un bottom sheet.
     *
     * @param subject Asignatura pulsada.
     * @param colorIndex Índice de color estable de la asignatura.
     */
    private fun showSubjectDetail(subject: PasenSubjectGrade, colorIndex: Int) {
        if (childFragmentManager.findFragmentByTag(TAG_DETAIL) != null) return
        PasenGradeDetailSheet.newInstance(
            subjectName = subject.name,
            subjectCode = subject.code,
            colorIndex = colorIndex,
        ).show(childFragmentManager, TAG_DETAIL)
    }

    /**
     * Consume los eventos de un solo uso.
     */
    private suspend fun observeEvents() {
        viewModel.events.collect { event ->
            when (event) {
                is PasenGradesUiEvent.ShowError -> showToast(event.messageResId)
                is PasenGradesUiEvent.ShowTwoFactorError -> showToast(R.string.error_pasen_two_factor)
            }
        }
    }

    companion object {
        /** Tag del bottom sheet de detalle. */
        private const val TAG_DETAIL = "pasen_grade_detail"

        /**
         * Crea el fragmento.
         *
         * @return El fragmento con sus argumentos configurados.
         */
        fun newInstance(): PasenGradesFragment = PasenGradesFragment()
    }
}
