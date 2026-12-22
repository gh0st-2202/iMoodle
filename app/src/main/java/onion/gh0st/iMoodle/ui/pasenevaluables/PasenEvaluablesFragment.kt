package onion.gh0st.iMoodle.ui.pasenevaluables

import android.os.Bundle
import android.view.View
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.chip.Chip
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.databinding.FragmentPasenEvaluablesBinding
import onion.gh0st.iMoodle.ui.common.PasenTwoFactorUi
import onion.gh0st.iMoodle.ui.common.animatePageChange
import onion.gh0st.iMoodle.ui.common.applySystemBarsInsets
import onion.gh0st.iMoodle.ui.common.onHorizontalFling
import onion.gh0st.iMoodle.ui.common.pageShift
import onion.gh0st.iMoodle.ui.common.showToast

/**
 * Pantalla de actividades evaluables de iPasen.
 *
 * ## Qué muestra
 *
 * - Chips para cambiar de convocatoria (`1ª Evaluación`, `Final`…).
 * - La lista agrupada por asignatura con fechas, tipo, profesorado y
 *   nota de cada actividad.
 * - Al pulsar una actividad, una pantalla con su detalle completo.
 * - Pull-to-refresh y estados vacío/error.
 *
 * ## Cómo se abre
 *
 * Desde Perfil › Mis datos académicos. Se muestra como pantalla de
 * detalle, con su propia toolbar y flecha de volver.
 *
 * ## Solo lectura
 *
 * El endpoint documentado no permite modificar actividades ni notas,
 * así que la pantalla solo consulta y muestra.
 */
@AndroidEntryPoint
class PasenEvaluablesFragment : Fragment(R.layout.fragment_pasen_evaluables) {

    /** ViewModel de la pantalla. */
    private val viewModel: PasenEvaluablesViewModel by viewModels()

    /** Diálogo de verificación en dos pasos de iPasen. */
    private val twoFactorUi by lazy { PasenTwoFactorUi(this) }

    /** Evita que el cambio programático de chips se confunda con un toque. */
    private var syncingChips = false

    /**
     * IDs de convocatoria pintados en el `ChipGroup`. Si cambian, hay
     * que reconstruir los chips.
     */
    private var shownEvaluationIds: List<Int>? = null

    /**
     * Convocatoria pintada en la última emisión, para calcular la
     * dirección de la transición al cambiar (deslizando o con chips).
     */
    private var shownEvaluationId: Int? = null

    /**
     * Ciclo de vida de la vista.
     *
     * @param view Vista raíz.
     * @param savedInstanceState Estado previo.
     */
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentPasenEvaluablesBinding.bind(view)
        binding.appBarPasenEvaluables.applySystemBarsInsets()
        binding.toolbarPasenEvaluables.setNavigationOnClickListener {
            parentFragmentManager.popBackStack()
        }
        shownEvaluationIds = null
        shownEvaluationId = null
        syncingChips = false

        val adapter = PasenEvaluablesAdapter { item ->
            openDetail(item)
        }
        binding.rvPasenEvaluables.layoutManager = LinearLayoutManager(requireContext())
        binding.rvPasenEvaluables.adapter = adapter
        binding.rvPasenEvaluables.itemAnimator = null
        binding.rvPasenEvaluables.onHorizontalFling(
            onSwipeLeft = viewModel::showNextEvaluation,
            onSwipeRight = viewModel::showPreviousEvaluation,
        )
        /*
         * Con la lista vacía la RecyclerView está oculta y el toque cae
         * en el contenedor. Se escucha ahí también para que el gesto de
         * cambiar de convocatoria siga funcionando.
         */
        binding.pasenEvaluablesContent.onHorizontalFling(
            onSwipeLeft = viewModel::showNextEvaluation,
            onSwipeRight = viewModel::showPreviousEvaluation,
            consumeTouches = true,
        )
        binding.swipeRefreshPasenEvaluables.setOnRefreshListener { viewModel.refresh() }
        binding.btnPasenEvaluablesRetry.setOnClickListener { viewModel.refresh() }
        binding.chipGroupEvaluations.setOnCheckedStateChangeListener { group, checkedIds ->
            if (syncingChips) return@setOnCheckedStateChangeListener
            val chip = checkedIds.firstOrNull()?.let { id -> group.findViewById<Chip>(id) }
                ?: return@setOnCheckedStateChangeListener
            val evaluationId = chip.tag as? Int ?: return@setOnCheckedStateChangeListener
            viewModel.setEvaluation(evaluationId)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { observeState(binding, adapter) }
                launch { observeEvents() }
            }
        }

        twoFactorUi.bind(
            challenge = viewModel.twoFactorChallenge,
            isSubmitting = viewModel.isSubmittingTwoFactor,
            onSubmit = viewModel::submitTwoFactor,
            onCancel = viewModel::cancelTwoFactor,
        )
    }

    /**
     * Abre el detalle de una actividad.
     *
     * Se sustituye esta pantalla en el contenedor de detalle y se añade
     * al *back stack*, igual que el resto de pantallas de detalle de la
     * app: Atrás vuelve a la lista sin recargarla.
     *
     * @param item Actividad pulsada.
     */
    private fun openDetail(item: EvaluableActsItem.Activity) {
        parentFragmentManager.commit {
            replace(R.id.detail_container, PasenEvaluableDetailFragment.newInstance(item))
            addToBackStack(null)
        }
    }

    /**
     * Refleja el estado del ViewModel en la UI.
     *
     * @param binding Binding de la vista.
     * @param adapter Adapter al que enviar los items.
     */
    private suspend fun observeState(
        binding: FragmentPasenEvaluablesBinding,
        adapter: PasenEvaluablesAdapter,
    ) {
        viewModel.state.collect { state ->
            syncEvaluationChips(binding, state)
            adapter.submitList(state.items)
            binding.swipeRefreshPasenEvaluables.isRefreshing = state.isLoading
            binding.rvPasenEvaluables.isVisible = state.items.isNotEmpty()
            binding.evaluationsScroll.isVisible = state.evaluations.isNotEmpty()

            val isEmpty = !state.isLoading && state.items.isEmpty()
            binding.emptyStatePasenEvaluables.isVisible = isEmpty
            if (isEmpty) {
                binding.txtPasenEvaluablesEmpty.setText(
                    if (state.hasError) {
                        R.string.error_pasen_evaluables_load
                    } else {
                        R.string.empty_pasen_evaluables
                    },
                )
            }
            binding.btnPasenEvaluablesRetry.isVisible = state.hasError && state.items.isEmpty()

            val currentId = state.selectedEvaluation?.id
            val previousId = shownEvaluationId
            if (previousId != null && currentId != null && previousId != currentId) {
                val fromIndex = state.evaluations.indexOfFirst { it.id == previousId }
                val toIndex = state.evaluations.indexOfFirst { it.id == currentId }
                binding.pasenEvaluablesContent.animatePageChange(pageShift(fromIndex, toIndex))
            }
            shownEvaluationId = currentId
        }
    }

    /**
     * Reconstruye los chips si cambió la lista de convocatorias y marca
     * el que esté seleccionado.
     *
     * @param binding Binding de la vista.
     * @param state Estado actual de la pantalla.
     */
    private fun syncEvaluationChips(
        binding: FragmentPasenEvaluablesBinding,
        state: PasenEvaluablesUiState,
    ) {
        val evaluationIds = state.evaluations.map { evaluation -> evaluation.id }
        if (evaluationIds != shownEvaluationIds) {
            shownEvaluationIds = evaluationIds
            syncingChips = true
            binding.chipGroupEvaluations.removeAllViews()
            state.evaluations.forEach { evaluation ->
                val chip = Chip(requireContext()).apply {
                    id = View.generateViewId()
                    text = evaluation.description.ifBlank {
                        context.getString(R.string.title_pasen_evaluables)
                    }
                    isCheckable = true
                    isCheckedIconVisible = false
                    tag = evaluation.id
                }
                binding.chipGroupEvaluations.addView(chip)
            }
            syncingChips = false
        }

        val selectedId = state.selectedEvaluation?.id ?: return
        val selectedChip = binding.chipGroupEvaluations.children
            .filterIsInstance<Chip>()
            .firstOrNull { chip -> chip.tag == selectedId }
            ?: return
        if (binding.chipGroupEvaluations.checkedChipId != selectedChip.id) {
            syncingChips = true
            selectedChip.isChecked = true
            syncingChips = false
        }
    }

    /**
     * Consume los eventos de un solo uso.
     */
    private suspend fun observeEvents() {
        viewModel.events.collect { event ->
            when (event) {
                is PasenEvaluablesUiEvent.ShowError -> showToast(event.messageResId)
                is PasenEvaluablesUiEvent.ShowTwoFactorError -> showToast(R.string.error_pasen_two_factor)
            }
        }
    }

    companion object {
        /**
         * Crea el fragmento.
         *
         * @return El fragmento listo para añadirse al contenedor.
         */
        fun newInstance(): PasenEvaluablesFragment = PasenEvaluablesFragment()
    }
}
