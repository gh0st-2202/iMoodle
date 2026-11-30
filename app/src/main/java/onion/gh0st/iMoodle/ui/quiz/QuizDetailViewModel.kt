package onion.gh0st.iMoodle.ui.quiz

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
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
import onion.gh0st.iMoodle.domain.model.auth.AuthException
import onion.gh0st.iMoodle.domain.model.quiz.QuizDetail
import onion.gh0st.iMoodle.domain.model.quiz.QuizOperationException
import onion.gh0st.iMoodle.domain.model.quiz.QuizPasswordRequiredException
import onion.gh0st.iMoodle.domain.usecase.quiz.GetQuizDetail
import onion.gh0st.iMoodle.domain.usecase.quiz.ManageQuizAttempt
import onion.gh0st.iMoodle.ui.common.FragmentArgs
import javax.inject.Inject

/**
 * Estado observable de la pantalla de un cuestionario.
 *
 * @property isLoading `true` mientras se carga el detalle.
 * @property isStarting `true` mientras Moodle crea el intento.
 * @property detail Detalle cargado, o `null` si aún no está.
 */
data class QuizDetailUiState(
    val isLoading: Boolean = true,
    val isStarting: Boolean = false,
    val detail: QuizDetail? = null,
)

/** Eventos de un solo uso consumidos por `QuizDetailFragment`. */
sealed interface QuizDetailUiEvent {

    /**
     * Muestra un aviso de error.
     *
     * @property messageResId Recurso de texto.
     * @property arg Argumento opcional para formatear.
     */
    data class ShowError(
        @param:StringRes val messageResId: Int,
        val arg: String? = null,
    ) : QuizDetailUiEvent

    /** Moodle exige la contraseña del cuestionario para empezar. */
    data object RequestPassword : QuizDetailUiEvent

    /**
     * Abre la pantalla del intento.
     *
     * @property attemptId Identificador del intento.
     * @property page Página por la que continuar.
     */
    data class OpenAttempt(
        val attemptId: Int,
        val page: Int,
    ) : QuizDetailUiEvent

    /**
     * Abre la revisión de un intento entregado.
     *
     * @property attemptId Identificador del intento.
     */
    data class OpenReview(val attemptId: Int) : QuizDetailUiEvent
}

/**
 * ViewModel de la pantalla de un cuestionario.
 *
 * ## Qué hace
 *
 * - Carga la configuración, los intentos, la nota y los permisos.
 * - Empieza un intento nuevo cuando el alumno lo pide.
 * - Pide la contraseña si Moodle la exige y reintenta con ella.
 * - Decide si el intento se puede realizar de forma nativa o hay que
 *   abrirlo en Moodle.
 *
 * ## Por qué no navega
 *
 * Porque la navegación es responsabilidad del Fragment. El ViewModel
 * emite [QuizDetailUiEvent.OpenAttempt] u
 * [QuizDetailUiEvent.OpenReview] y la vista decide cómo abrir la
 * pantalla.
 *
 * @param savedStateHandle Handle con `COURSE_ID` y `MODULE_ID`.
 * @param getQuizDetail Caso de uso de lectura.
 * @param manageQuizAttempt Caso de uso del ciclo del intento.
 */
@HiltViewModel
class QuizDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val getQuizDetail: GetQuizDetail,
    private val manageQuizAttempt: ManageQuizAttempt,
) : ViewModel() {

    /** Curso al que pertenece el cuestionario. */
    private val courseId: Int = savedStateHandle.get<Int>(FragmentArgs.COURSE_ID) ?: 0

    /** Módulo del curso que representa el cuestionario. */
    private val cmId: Int = savedStateHandle.get<Int>(FragmentArgs.MODULE_ID) ?: 0

    /** Estado interno de la pantalla. */
    private val _state = MutableStateFlow(QuizDetailUiState())

    /** Estado observable de la pantalla. */
    val state = _state.asStateFlow()

    /** Canal interno de eventos de un solo uso. */
    private val _events = Channel<QuizDetailUiEvent>(Channel.BUFFERED)

    /** Eventos de un solo uso. */
    val events: Flow<QuizDetailUiEvent> = _events.receiveAsFlow()

    init {
        load()
    }

    /** Vuelve a cargar el cuestionario. */
    fun refresh() = load()

    /**
     * Empieza un intento nuevo.
     *
     * @param password Contraseña escrita por el alumno, o `null` si aún
     *   no se ha pedido.
     */
    fun startAttempt(password: String? = null) {
        val detail = _state.value.detail ?: return
        if (_state.value.isStarting) return

        viewModelScope.launch {
            _state.update { current -> current.copy(isStarting = true) }
            manageQuizAttempt.start(detail.quiz.id, password)
                .onSuccess { attempt ->
                    _state.update { current -> current.copy(isStarting = false) }
                    _events.send(
                        QuizDetailUiEvent.OpenAttempt(
                            attemptId = attempt.id,
                            page = attempt.currentPage,
                        ),
                    )
                }
                .onFailure { exception ->
                    _state.update { current -> current.copy(isStarting = false) }
                    Logging.logError(TAG, "startAttempt(quizId=${detail.quiz.id})", exception)
                    _events.send(exception.toEvent())
                }
        }
    }

    /** Lanza la carga del detalle. */
    private fun load() = viewModelScope.launch {
        _state.update { current -> current.copy(isLoading = true) }
        getQuizDetail(courseId, cmId)
            .onSuccess { detail ->
                _state.update { current ->
                    current.copy(isLoading = false, detail = detail)
                }
            }
            .onFailure { exception ->
                Logging.logError(TAG, "getQuizDetail(courseId=$courseId, cmId=$cmId)", exception)
                _state.update { current -> current.copy(isLoading = false) }
                _events.send(exception.toEvent())
            }
    }

    /**
     * Traduce un fallo al evento que consume la vista.
     *
     * @receiver Fallo ocurrido.
     * @return Evento listo para emitir.
     */
    private fun Throwable.toEvent(): QuizDetailUiEvent = when {
        this is QuizPasswordRequiredException -> QuizDetailUiEvent.RequestPassword
        this is AuthException.Network ->
            QuizDetailUiEvent.ShowError(R.string.error_network)
        this is QuizOperationException && !message.isNullOrBlank() ->
            QuizDetailUiEvent.ShowError(R.string.error_quiz_operation, message)
        else -> QuizDetailUiEvent.ShowError(R.string.error_quiz_load)
    }

    private companion object {
        /** Etiqueta de logcat. */
        const val TAG = "QuizDetailViewModel"
    }
}
