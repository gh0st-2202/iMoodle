package onion.gh0st.iMoodle.ui.pasenevaluables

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
import onion.gh0st.iMoodle.domain.model.pasen.PasenEvaluableEvaluation
import onion.gh0st.iMoodle.domain.usecase.pasen.GetPasenEvaluableActs
import onion.gh0st.iMoodle.ui.common.PasenTwoFactorController
import javax.inject.Inject

/**
 * Estado observable de la pantalla de actividades evaluables.
 *
 * @property isLoading `true` mientras se consultan las actividades.
 * @property evaluations Convocatorias cargadas.
 * @property selectedEvaluationId Convocatoria seleccionada.
 * @property hasError `true` si la última consulta falló.
 */
data class PasenEvaluablesUiState(
    val isLoading: Boolean = true,
    val evaluations: List<PasenEvaluableEvaluation> = emptyList(),
    val selectedEvaluationId: Int? = null,
    val hasError: Boolean = false,
) {

    /** Convocatoria seleccionada, o la primera si aún no hay selección. */
    val selectedEvaluation: PasenEvaluableEvaluation?
        get() = evaluations.firstOrNull { evaluation -> evaluation.id == selectedEvaluationId }
            ?: evaluations.firstOrNull()

    /** `true` si alguna convocatoria trae al menos una actividad. */
    val hasAnyActivities: Boolean
        get() = evaluations.any { evaluation ->
            evaluation.subjects.any { subject -> subject.activities.isNotEmpty() }
        }

    /**
     * Items de la convocatoria seleccionada: cabecera por asignatura
     * seguida de sus actividades evaluables.
     */
    val items: List<EvaluableActsItem>
        get() {
            var index = 0
            return buildList {
                selectedEvaluation?.subjects?.forEach { subject ->
                    if (subject.activities.isNotEmpty()) {
                        add(EvaluableActsItem.SubjectHeader(subject.name, index++))
                        subject.activities.forEach { activity ->
                            add(
                                EvaluableActsItem.Activity(
                                    activity = activity,
                                    subjectName = subject.name,
                                    subjectProfessor = subject.professor,
                                    index = index++,
                                ),
                            )
                        }
                    }
                }
            }
        }
}

/**
 * Eventos de un solo uso de la pantalla de actividades evaluables.
 */
sealed interface PasenEvaluablesUiEvent {

    /**
     * No se pudieron cargar las actividades evaluables.
     *
     * @property messageResId ID del recurso de texto.
     */
    data class ShowError(@param:StringRes val messageResId: Int) : PasenEvaluablesUiEvent

    /** El código de doble factor no era válido o falló el envío. */
    data object ShowTwoFactorError : PasenEvaluablesUiEvent
}

/**
 * ViewModel de la pantalla de actividades evaluables de iPasen.
 *
 * Pide las convocatorias al abrirse y en cada pull-to-refresh. La
 * selección de convocatoria y el agrupado por asignatura se calculan a
 * partir del estado, sin volver a consultar la red.
 *
 * @param getPasenEvaluableActs Caso de uso de actividades evaluables.
 * @param twoFactor Controlador del diálogo de doble factor de iPasen.
 */
@HiltViewModel
class PasenEvaluablesViewModel @Inject constructor(
    private val getPasenEvaluableActs: GetPasenEvaluableActs,
    private val twoFactor: PasenTwoFactorController,
) : ViewModel() {

    /** Desafío de doble factor pendiente, si iPasen lo pide. */
    val twoFactorChallenge = twoFactor.challenge

    /** `true` mientras se envía el código de doble factor. */
    val isSubmittingTwoFactor = twoFactor.isSubmitting

    private val _state = MutableStateFlow(PasenEvaluablesUiState())

    /** Estado observable de la pantalla. */
    val state = _state.asStateFlow()

    private val _events = Channel<PasenEvaluablesUiEvent>(Channel.BUFFERED)

    /** Eventos de un solo uso. */
    val events: Flow<PasenEvaluablesUiEvent> = _events.receiveAsFlow()

    init {
        load(forceRefresh = false)
    }

    /** Vuelve a consultar las actividades a iPasen, ignorando la caché. */
    fun refresh() = load(forceRefresh = true)

    /**
     * Envía el código de doble factor y recarga las actividades.
     *
     * @param code Código introducido por el usuario.
     * @param trustDevice `true` si marcó «confiar en este dispositivo».
     */
    fun submitTwoFactor(code: String, trustDevice: Boolean) = viewModelScope.launch {
        if (twoFactor.submit(code, trustDevice)) {
            load(forceRefresh = true)
        } else {
            _events.send(PasenEvaluablesUiEvent.ShowTwoFactorError)
        }
    }

    /** Descarta el desafío de doble factor pendiente. */
    fun cancelTwoFactor() = twoFactor.cancel()

    /**
     * Cambia la convocatoria seleccionada.
     *
     * @param evaluationId ID de la convocatoria.
     */
    fun setEvaluation(evaluationId: Int) {
        _state.update { currentState ->
            currentState.copy(selectedEvaluationId = evaluationId)
        }
    }

    /**
     * Selecciona la siguiente convocatoria, si la hay.
     *
     * Se usa al deslizar el dedo hacia la izquierda sobre la lista. En
     * la última convocatoria no hace nada: no se da la vuelta.
     */
    fun showNextEvaluation() = moveEvaluation(offset = 1)

    /**
     * Selecciona la convocatoria anterior, si la hay.
     *
     * Se usa al deslizar el dedo hacia la derecha sobre la lista. En la
     * primera convocatoria no hace nada: no se da la vuelta.
     */
    fun showPreviousEvaluation() = moveEvaluation(offset = -1)

    /**
     * Cambia la convocatoria seleccionada [offset] posiciones.
     *
     * @param offset Posiciones a avanzar (positivo) o retroceder (negativo).
     */
    private fun moveEvaluation(offset: Int) {
        val state = _state.value
        val currentId = state.selectedEvaluation?.id ?: return
        val currentIndex = state.evaluations.indexOfFirst { evaluation -> evaluation.id == currentId }
        val targetIndex = currentIndex + offset
        if (currentIndex < 0 || targetIndex !in state.evaluations.indices) return
        setEvaluation(state.evaluations[targetIndex].id)
    }

    /**
     * Decide qué convocatoria debe quedar seleccionada tras una carga.
     *
     * Se conserva la que el usuario tenía elegida si sigue existiendo.
     * Si no, se usa la activa y, como último recurso, la primera.
     *
     * @param loaded Convocatorias recién cargadas.
     * @param currentId ID seleccionado antes de la carga.
     * @return El ID a seleccionar, o `null` si no hay ninguna.
     */
    private fun selectedEvaluationFor(
        loaded: List<PasenEvaluableEvaluation>,
        currentId: Int?,
    ): Int? = loaded.firstOrNull { evaluation -> evaluation.id == currentId }?.id
        ?: loaded.firstOrNull { evaluation -> evaluation.isActive }?.id
        ?: loaded.firstOrNull()?.id

    /**
     * Lanza la carga en `viewModelScope`.
     *
     * @param forceRefresh Si `true`, ignora la caché.
     */
    private fun load(forceRefresh: Boolean) = viewModelScope.launch {
        _state.update { currentState -> currentState.copy(isLoading = true, hasError = false) }
        runCatchingCancellable { getPasenEvaluableActs(forceRefresh) }
            .onSuccess { loaded ->
                _state.update { currentState ->
                    currentState.copy(
                        isLoading = false,
                        evaluations = loaded,
                        selectedEvaluationId = selectedEvaluationFor(loaded, currentState.selectedEvaluationId),
                        hasError = false,
                    )
                }
            }
            .onFailure { exception ->
                _state.update { currentState -> currentState.copy(isLoading = false, hasError = true) }
                if (twoFactor.handleFailure(exception)) return@onFailure
                Logging.logError(TAG, "getPasenEvaluableActs(forceRefresh=$forceRefresh)", exception)
                _events.send(PasenEvaluablesUiEvent.ShowError(R.string.error_pasen_evaluables_load))
            }
    }

    private companion object {
        const val TAG = "PasenEvaluablesViewModel"
    }
}
