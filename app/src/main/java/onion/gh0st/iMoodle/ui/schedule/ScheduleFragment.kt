package onion.gh0st.iMoodle.ui.schedule

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.databinding.FragmentScheduleBinding
import onion.gh0st.iMoodle.ui.common.PasenTwoFactorUi
import onion.gh0st.iMoodle.ui.common.animatePageChange
import onion.gh0st.iMoodle.ui.common.applySystemBarsInsets
import onion.gh0st.iMoodle.ui.common.onHorizontalFling
import onion.gh0st.iMoodle.ui.common.pageShift
import onion.gh0st.iMoodle.ui.common.showToast

/**
 * Pantalla de horario semanal.
 *
 * ## Qué muestra
 *
 * - **Chips de filtro por día** (Lunes, Martes, …).
 * - **Lista de franjas horarias** del día seleccionado, con color
 *   por asignatura, rango horario, asignatura y profesor.
 * - **Deslizamiento horizontal**: hacia la izquierda avanza al siguiente
 *   día con clases y hacia la derecha vuelve al anterior; en los extremos
 *   el gesto se detiene.
 * - **Pull-to-refresh** para recargar.
 *
 * ## Cómo obtiene los datos
 *
 * Delega en `ScheduleViewModel`.
 *
 * ## Manejo de errores
 *
 * Los errores se consumen como eventos de un solo uso
 * (`ScheduleUiEvent.ShowError`).
 */
@AndroidEntryPoint
class ScheduleFragment : Fragment(R.layout.fragment_schedule) {

    /** ViewModel de la pantalla. */
    private val viewModel: ScheduleViewModel by viewModels()

    /** Diálogo de verificación en dos pasos de iPasen. */
    private val twoFactorUi by lazy { PasenTwoFactorUi(this) }

    /**
     * Último día pintado, para calcular la dirección de la transición
     * cuando cambia el día (deslizando o con los chips).
     */
    private var shownDay: String = ""

    /**
     * Ciclo de vida de la vista.
     *
     * @param view Vista raíz.
     * @param savedInstanceState Estado previo.
     */
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentScheduleBinding.bind(view)
        binding.appBarSchedule.applySystemBarsInsets()
        shownDay = ""

        val adapter = ScheduleAdapter()
        setupRecyclerView(binding, adapter)

        observeUi(binding, adapter)
        twoFactorUi.bind(
            challenge = viewModel.twoFactorChallenge,
            isSubmitting = viewModel.isSubmittingTwoFactor,
            onSubmit = viewModel::submitTwoFactor,
            onCancel = viewModel::cancelTwoFactor,
        )
    }

    /**
     * Configura el `RecyclerView` y el pull-to-refresh.
     *
     * Se desactiva el animador de items: al cambiar de día, la transición
     * la hace el contenedor completo (como una página), no cada fila.
     *
     * @param binding Binding de la vista.
     * @param adapter Adapter ya construido.
     */
    private fun setupRecyclerView(
        binding: FragmentScheduleBinding,
        adapter: ScheduleAdapter,
    ) {
        binding.rvSchedule.layoutManager = LinearLayoutManager(requireContext())
        binding.rvSchedule.adapter = adapter
        binding.rvSchedule.itemAnimator = null
        binding.rvSchedule.onHorizontalFling(
            onSwipeLeft = viewModel::showNextDay,
            onSwipeRight = viewModel::showPreviousDay,
        )
        binding.scheduleContent.onHorizontalFling(
            onSwipeLeft = viewModel::showNextDay,
            onSwipeRight = viewModel::showPreviousDay,
            consumeTouches = true,
        )
        binding.swipeRefreshSchedule.setOnRefreshListener { viewModel.refresh() }
    }

    /**
     * Observa el estado y los eventos del ViewModel en paralelo.
     *
     * @param binding Binding de la vista.
     * @param adapter Adapter al que enviar la lista.
     */
    private fun observeUi(binding: FragmentScheduleBinding, adapter: ScheduleAdapter) {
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
     * Los chips se reconstruyen cuando cambian los días disponibles o el
     * día seleccionado, para que el chip marcado siga al contenido cuando
     * el día cambia deslizando.
     *
     * @param binding Binding de la vista.
     * @param adapter Adapter al que enviar la lista.
     */
    private suspend fun observeState(
        binding: FragmentScheduleBinding,
        adapter: ScheduleAdapter,
    ) {
        viewModel.state.collect { state ->
            adapter.submitList(state.items)
            binding.swipeRefreshSchedule.isRefreshing = state.isLoading
            binding.emptyStateSchedule.isVisible = !state.isLoading && state.items.isEmpty()
            binding.rvSchedule.isVisible = state.items.isNotEmpty()

            val daySelection = state.days to state.selectedDay
            if (binding.chipGroupDays.tag != daySelection) {
                binding.chipGroupDays.tag = daySelection
                populateChips(binding.chipGroupDays, state.days, state.selectedDay)
            }

            if (shownDay.isNotEmpty() && shownDay != state.selectedDay) {
                val fromIndex = state.days.indexOf(shownDay)
                val toIndex = state.days.indexOf(state.selectedDay)
                binding.scheduleContent.animatePageChange(pageShift(fromIndex, toIndex))
            }
            shownDay = state.selectedDay
        }
    }

    /**
     * Consume los eventos de un solo uso.
     */
    private suspend fun observeEvents() {
        viewModel.events.collect { event ->
            when (event) {
                is ScheduleUiEvent.ShowError -> showToast(event.messageResId)
                is ScheduleUiEvent.ShowTwoFactorError -> showToast(R.string.error_pasen_two_factor)
            }
        }
    }

    /**
     * Reconstruye los chips de filtro por día.
     *
     * @param chipGroup Grupo de chips.
     * @param days Días disponibles.
     * @param selectedDay Día actualmente seleccionado.
     */
    private fun populateChips(group: ChipGroup, days: List<String>, selectedDay: String) {
        group.removeAllViews()
        days.forEach { day ->
            val isSelected = day == selectedDay
            group.addView(createChip(day, isSelected) { viewModel.setDay(day) })
        }
    }

    /**
     * Construye un chip individual con el estilo del tema.
     *
     * @param text Texto a mostrar.
     * @param selected `true` si el chip debe estar seleccionado.
     * @param onClick Callback al pulsar el chip.
     * @return El chip configurado.
     */
    private fun createChip(text: String, selected: Boolean, onClick: () -> Unit): Chip =
        Chip(requireContext()).apply {
            id = View.generateViewId()
            this.text = text
            isCheckable = true
            isCheckedIconVisible = true
            isChecked = selected
            setOnClickListener { onClick() }
        }

}