package onion.gh0st.iMoodle.ui.pasenattendance

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.core.Logging
import onion.gh0st.iMoodle.core.runCatchingCancellable
import onion.gh0st.iMoodle.domain.model.pasen.PasenAbsence
import onion.gh0st.iMoodle.domain.model.pasen.PasenAbsenceState
import onion.gh0st.iMoodle.domain.usecase.pasen.GetPasenAttendance
import java.util.Locale
import javax.inject.Inject

/**
 * Filtro de la pantalla de faltas.
 */
enum class PasenAttendanceFilter {
    /** Todas las faltas y retrasos. */
    ALL,

    /** Solo las faltas que no están justificadas. */
    UNJUSTIFIED,

    /** Solo las faltas con una justificación pendiente de validar. */
    PENDING,

    /** Solo las faltas justificadas. */
    JUSTIFIED,
}

/**
 * Estado observable de la pantalla de faltas.
 *
 * @property isLoading `true` mientras se consultan las faltas.
 * @property absences Faltas cargadas.
 * @property filter Filtro activo.
 * @property hasError `true` si la última consulta falló.
 */
data class PasenAttendanceUiState(
    val isLoading: Boolean = true,
    val absences: List<PasenAbsence> = emptyList(),
    val filter: PasenAttendanceFilter = PasenAttendanceFilter.ALL,
    val hasError: Boolean = false,
) {

    /** Faltas que pasan el filtro activo. */
    val filtered: List<PasenAbsence>
        get() = when (filter) {
            PasenAttendanceFilter.ALL -> absences
            PasenAttendanceFilter.UNJUSTIFIED ->
                absences.filter { absence -> absence.state == PasenAbsenceState.UNJUSTIFIED }

            PasenAttendanceFilter.PENDING ->
                absences.filter { absence -> absence.state == PasenAbsenceState.PENDING }

            PasenAttendanceFilter.JUSTIFIED ->
                absences.filter { absence -> absence.state == PasenAbsenceState.JUSTIFIED }
        }

    /** Número total de registros cargados. */
    val total: Int
        get() = absences.size

    /** Número de faltas sin justificar (sin contar retrasos). */
    val unjustified: Int
        get() = absences.count { absence -> absence.state == PasenAbsenceState.UNJUSTIFIED }

    /** Número de faltas con justificación pendiente de validar. */
    val pending: Int
        get() = absences.count { absence -> absence.state == PasenAbsenceState.PENDING }

    /** Número de faltas justificadas (sin contar retrasos). */
    val justified: Int
        get() = absences.count { absence -> absence.state == PasenAbsenceState.JUSTIFIED }

    /** Número de retrasos. */
    val delays: Int
        get() = absences.count { absence -> absence.state == PasenAbsenceState.DELAY }

    /**
     * Items agrupados por fecha para el adapter.
     *
     * Dentro de cada fecha, las faltas se ordenan por asignatura para
     * que la lectura sea estable aunque iPasen cambie el orden.
     */
    val items: List<AttendanceItem>
        get() {
            val groupedByDate = filtered.withIndex().groupBy { (_, absence) ->
                absence.date.ifBlank { UNKNOWN_DATE }
            }
            return buildList {
                groupedByDate.forEach { (date, indexedAbsences) ->
                    add(AttendanceItem.DateHeader(date))
                    indexedAbsences
                        .sortedBy { (_, absence) -> absence.subject.lowercase(Locale.getDefault()) }
                        .forEach { (index, absence) ->
                            add(AttendanceItem.Absence(absence, index))
                        }
                }
            }
        }

    private companion object {
        /** Clave interna para agrupar faltas sin fecha. */
        const val UNKNOWN_DATE = ""
    }
}

/**
 * Eventos de un solo uso de la pantalla de faltas.
 */
sealed interface PasenAttendanceUiEvent {

    /**
     * No se pudieron cargar las faltas.
     *
     * @property messageResId ID del recurso de texto.
     */
    data class ShowError(@param:StringRes val messageResId: Int) : PasenAttendanceUiEvent
}

/**
 * ViewModel de la pantalla de faltas de iPasen.
 *
 * Pide las faltas al abrirse y en cada pull-to-refresh. El filtrado y
 * el resumen se calculan a partir del estado, sin volver a consultar
 * la red.
 *
 * @param getPasenAttendance Caso de uso de faltas.
 */
@HiltViewModel
class PasenAttendanceViewModel @Inject constructor(
    private val getPasenAttendance: GetPasenAttendance,
) : ViewModel() {

    private val _state = MutableStateFlow(PasenAttendanceUiState())

    /** Estado observable de la pantalla. */
    val state = _state.asStateFlow()

    private val _events = Channel<PasenAttendanceUiEvent>(Channel.BUFFERED)

    /** Eventos de un solo uso. */
    val events: Flow<PasenAttendanceUiEvent> = _events.receiveAsFlow()

    init {
        load(forceRefresh = false)
    }

    /** Vuelve a consultar las faltas a iPasen, ignorando la caché. */
    fun refresh() = load(forceRefresh = true)

    /**
     * Cambia el filtro activo.
     *
     * @param filter Nuevo filtro.
     */
    fun setFilter(filter: PasenAttendanceFilter) {
        _state.update { currentState -> currentState.copy(filter = filter) }
    }

    /**
     * Activa el siguiente filtro, si lo hay.
     *
     * Se usa al deslizar el dedo hacia la izquierda sobre la lista. En
     * el último filtro no hace nada: no se da la vuelta.
     */
    fun showNextFilter() = moveFilter(offset = 1)

    /**
     * Activa el filtro anterior, si lo hay.
     *
     * Se usa al deslizar el dedo hacia la derecha sobre la lista. En el
     * primer filtro no hace nada: no se da la vuelta.
     */
    fun showPreviousFilter() = moveFilter(offset = -1)

    /**
     * Cambia el filtro activo [offset] posiciones.
     *
     * El orden es el de los chips: todas, sin justificar, pendientes y
     * justificadas. Si el destino queda fuera de la lista, no hace nada.
     *
     * @param offset Posiciones a avanzar (positivo) o retroceder (negativo).
     */
    private fun moveFilter(offset: Int) {
        val filters = PasenAttendanceFilter.entries
        val currentIndex = filters.indexOf(_state.value.filter)
        val targetIndex = currentIndex + offset
        if (currentIndex < 0 || targetIndex !in filters.indices) return
        setFilter(filters[targetIndex])
    }

    /**
     * Lanza la carga en `viewModelScope`.
     *
     * @param forceRefresh Si `true`, ignora la caché.
     */
    private fun load(forceRefresh: Boolean) = viewModelScope.launch {
        _state.update { currentState -> currentState.copy(isLoading = true, hasError = false) }
        runCatchingCancellable { getPasenAttendance(forceRefresh) }
            .onSuccess { loaded ->
                _state.update { currentState ->
                    currentState.copy(
                        isLoading = false,
                        absences = loaded,
                        hasError = false,
                    )
                }
            }
            .onFailure { exception ->
                Logging.logError(TAG, "getPasenAttendance(forceRefresh=$forceRefresh)", exception)
                _state.update { currentState -> currentState.copy(isLoading = false, hasError = true) }
                _events.send(PasenAttendanceUiEvent.ShowError(R.string.error_attendance_load))
            }
    }

    private companion object {
        const val TAG = "PasenAttendanceViewModel"
    }
}
