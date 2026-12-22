package onion.gh0st.iMoodle.ui.pasenattendance

import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import androidx.core.content.ContextCompat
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
import onion.gh0st.iMoodle.databinding.FragmentPasenAttendanceBinding
import onion.gh0st.iMoodle.ui.common.PasenTwoFactorUi
import onion.gh0st.iMoodle.ui.common.animatePageChange
import onion.gh0st.iMoodle.ui.common.applySystemBarsInsets
import onion.gh0st.iMoodle.ui.common.onHorizontalFling
import onion.gh0st.iMoodle.ui.common.pageShift
import onion.gh0st.iMoodle.ui.common.showToast
import java.util.Locale

/**
 * Pantalla de faltas de asistencia de iPasen.
 *
 * ## Qué muestra
 *
 * - Una tarjeta resumen con el total y el desglose por estado.
 * - Chips de filtro: todas, sin justificar, pendientes y justificadas.
 * - La lista agrupada por fecha y asignatura.
 * - Pull-to-refresh y estados vacío/error.
 *
 * ## Cómo se abre
 *
 * Desde Perfil › Mis datos académicos. Se muestra como pantalla de
 * detalle, con su propia toolbar y flecha de volver.
 *
 * ## Solo lectura
 *
 * iPasen no documenta ningún endpoint para justificar faltas, así que
 * esta pantalla no ofrece esa acción: solo consulta.
 */
@AndroidEntryPoint
class PasenAttendanceFragment : Fragment(R.layout.fragment_pasen_attendance) {

    /** ViewModel de la pantalla. */
    private val viewModel: PasenAttendanceViewModel by viewModels()

    /** Diálogo de verificación en dos pasos de iPasen. */
    private val twoFactorUi by lazy { PasenTwoFactorUi(this) }

    /**
     * Último filtro pintado, para calcular la dirección de la transición
     * cuando cambia (deslizando o con los chips).
     */
    private var shownFilter: PasenAttendanceFilter? = null

    /**
     * Ciclo de vida de la vista.
     *
     * @param view Vista raíz.
     * @param savedInstanceState Estado previo.
     */
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentPasenAttendanceBinding.bind(view)
        binding.appBarAttendance.applySystemBarsInsets()
        binding.toolbarAttendance.setNavigationOnClickListener {
            parentFragmentManager.popBackStack()
        }
        shownFilter = null

        val adapter = PasenAttendanceAdapter()
        binding.rvAttendance.layoutManager = LinearLayoutManager(requireContext())
        binding.rvAttendance.adapter = adapter
        binding.rvAttendance.itemAnimator = null
        binding.rvAttendance.onHorizontalFling(
            onSwipeLeft = viewModel::showNextFilter,
            onSwipeRight = viewModel::showPreviousFilter,
        )
        /*
         * Con la lista filtrada vacía la RecyclerView está oculta y el
         * toque cae en el contenedor. Se escucha ahí también para que el
         * gesto siga funcionando sin datos.
         */
        binding.attendanceContent.onHorizontalFling(
            onSwipeLeft = viewModel::showNextFilter,
            onSwipeRight = viewModel::showPreviousFilter,
            consumeTouches = true,
        )
        binding.swipeRefreshAttendance.setOnRefreshListener { viewModel.refresh() }
        binding.btnAttendanceRetry.setOnClickListener { viewModel.refresh() }
        setupFilters(binding)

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
     * Conecta los chips de filtro con el ViewModel.
     *
     * @param binding Binding de la vista.
     */
    private fun setupFilters(binding: FragmentPasenAttendanceBinding) {
        binding.chipGroupAttendanceFilter.setOnCheckedStateChangeListener { _, checkedIds ->
            val filter = when (checkedIds.firstOrNull()) {
                binding.chipAttendanceUnjustified.id -> PasenAttendanceFilter.UNJUSTIFIED
                binding.chipAttendancePending.id -> PasenAttendanceFilter.PENDING
                binding.chipAttendanceJustified.id -> PasenAttendanceFilter.JUSTIFIED
                else -> PasenAttendanceFilter.ALL
            }
            viewModel.setFilter(filter)
        }
    }

    /**
     * Refleja el estado del ViewModel en la UI.
     *
     * @param binding Binding de la vista.
     * @param adapter Adapter al que enviar los items.
     */
    private suspend fun observeState(
        binding: FragmentPasenAttendanceBinding,
        adapter: PasenAttendanceAdapter,
    ) {
        viewModel.state.collect { state ->
            adapter.submitList(state.items)
            binding.swipeRefreshAttendance.isRefreshing = state.isLoading
            binding.rvAttendance.isVisible = state.items.isNotEmpty()

            binding.cardAttendanceSummary.isVisible = state.total > 0
            binding.txtAttendanceTotalNumber.text =
                String.format(Locale.getDefault(), "%d", state.total)
            binding.txtAttendanceBreakdown.text = buildBreakdown(state)

            val isEmpty = !state.isLoading && state.items.isEmpty()
            binding.emptyStateAttendance.isVisible = isEmpty
            if (isEmpty) {
                binding.txtAttendanceEmpty.setText(
                    when {
                        state.hasError -> R.string.error_attendance_load
                        state.total > 0 -> R.string.empty_attendance_filtered
                        else -> R.string.empty_attendance
                    },
                )
            }
            binding.btnAttendanceRetry.isVisible = state.hasError && state.items.isEmpty()

            syncFilterChips(binding, state.filter)

            val previousFilter = shownFilter
            if (previousFilter != null && previousFilter != state.filter) {
                val filters = PasenAttendanceFilter.entries
                binding.attendanceContent.animatePageChange(
                    pageShift(filters.indexOf(previousFilter), filters.indexOf(state.filter)),
                )
            }
            shownFilter = state.filter
        }
    }

    /**
     * Marca el chip que corresponde al filtro activo.
     *
     * @param binding Binding de la vista.
     * @param filter Filtro activo.
     */
    private fun syncFilterChips(
        binding: FragmentPasenAttendanceBinding,
        filter: PasenAttendanceFilter,
    ) {
        val chipId = when (filter) {
            PasenAttendanceFilter.ALL -> binding.chipAttendanceAll.id
            PasenAttendanceFilter.UNJUSTIFIED -> binding.chipAttendanceUnjustified.id
            PasenAttendanceFilter.PENDING -> binding.chipAttendancePending.id
            PasenAttendanceFilter.JUSTIFIED -> binding.chipAttendanceJustified.id
        }
        if (binding.chipGroupAttendanceFilter.checkedChipId != chipId) {
            binding.chipGroupAttendanceFilter.check(chipId)
        }
    }

    /**
     * Construye el desglose de la tarjeta resumen.
     *
     * Cada estado usa el mismo color que su etiqueta en la lista:
     * rojo para lo no justificado, azul para lo pendiente de validar,
     * verde para lo justificado (fijo, no el acento del tema) y ámbar
     * para los retrasos. Si no hay datos de estado, se muestra un texto
     * neutro.
     *
     * @param state Estado actual de la pantalla.
     * @return Texto con el desglose, coloreado por estado.
     */
    private fun buildBreakdown(state: PasenAttendanceUiState): CharSequence {
        val context = requireContext()
        val segments = buildList {
            if (state.unjustified > 0) {
                add(
                    resources.getQuantityString(
                        R.plurals.attendance_breakdown_unjustified,
                        state.unjustified,
                        state.unjustified,
                    ) to ContextCompat.getColor(context, R.color.palette_rojo),
                )
            }
            if (state.pending > 0) {
                add(
                    resources.getQuantityString(
                        R.plurals.attendance_breakdown_pending,
                        state.pending,
                        state.pending,
                    ) to ContextCompat.getColor(context, R.color.palette_azul),
                )
            }
            if (state.justified > 0) {
                add(
                    resources.getQuantityString(
                        R.plurals.attendance_breakdown_justified,
                        state.justified,
                        state.justified,
                    ) to ContextCompat.getColor(context, R.color.palette_verde),
                )
            }
            if (state.delays > 0) {
                add(
                    resources.getQuantityString(
                        R.plurals.attendance_breakdown_delays,
                        state.delays,
                        state.delays,
                    ) to ContextCompat.getColor(context, R.color.palette_ambar),
                )
            }
        }

        if (segments.isEmpty()) return getString(R.string.attendance_no_breakdown)

        return SpannableStringBuilder().apply {
            segments.forEachIndexed { index, (text, color) ->
                if (index > 0) append(" · ")
                val start = length
                append(text)
                setSpan(
                    ForegroundColorSpan(color),
                    start,
                    length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
        }
    }

    /**
     * Consume los eventos de un solo uso.
     */
    private suspend fun observeEvents() {
        viewModel.events.collect { event ->
            when (event) {
                is PasenAttendanceUiEvent.ShowError -> showToast(event.messageResId)
                is PasenAttendanceUiEvent.ShowTwoFactorError -> showToast(R.string.error_pasen_two_factor)
            }
        }
    }

    companion object {
        /**
         * Crea el fragmento.
         *
         * @return El fragmento listo para añadirse al contenedor.
         */
        fun newInstance(): PasenAttendanceFragment = PasenAttendanceFragment()
    }
}
