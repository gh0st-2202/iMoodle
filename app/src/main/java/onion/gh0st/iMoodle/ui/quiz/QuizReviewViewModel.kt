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
import onion.gh0st.iMoodle.domain.model.quiz.QuizOperationException
import onion.gh0st.iMoodle.domain.model.quiz.QuizReview
import onion.gh0st.iMoodle.domain.model.web.WebSession
import onion.gh0st.iMoodle.domain.usecase.quiz.GetQuizAttemptReview
import onion.gh0st.iMoodle.domain.usecase.web.GetWebSession
import onion.gh0st.iMoodle.ui.common.FragmentArgs
import javax.inject.Inject

/**
 * Estado observable de la revisión de un intento.
 *
 * @property isLoading `true` mientras se carga la revisión.
 * @property review Revisión cargada, o `null` si aún no está.
 */
data class QuizReviewUiState(
    val isLoading: Boolean = true,
    val review: QuizReview? = null,
)

/** Eventos de un solo uso consumidos por `QuizReviewFragment`. */
sealed interface QuizReviewUiEvent {

    /**
     * Muestra un aviso de error.
     *
     * @property messageResId Recurso de texto.
     * @property arg Argumento opcional.
     */
    data class ShowError(
        @param:StringRes val messageResId: Int,
        val arg: String? = null,
    ) : QuizReviewUiEvent
}

/**
 * ViewModel de la revisión de un intento entregado.
 *
 * Moodle decide qué se puede mostrar según las opciones de revisión del
 * cuestionario; la app no duplica esas reglas, solo pinta lo que
 * devuelve `mod_quiz_get_attempt_review`.
 *
 * @param savedStateHandle Handle con `ATTEMPT_ID`.
 * @param getQuizAttemptReview Caso de uso de lectura.
 * @param getWebSession Caso de uso que lee la sesión web para
 *   autenticar las imágenes de la revisión.
 */
@HiltViewModel
class QuizReviewViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val getQuizAttemptReview: GetQuizAttemptReview,
    private val getWebSession: GetWebSession,
) : ViewModel() {

    /** Identificador del intento. */
    private val attemptId: Int = savedStateHandle.get<Int>(FragmentArgs.ATTEMPT_ID) ?: 0

    /** Estado interno de la pantalla. */
    private val _state = MutableStateFlow(QuizReviewUiState())

    /** Estado observable de la pantalla. */
    val state = _state.asStateFlow()

    /** Canal interno de eventos de un solo uso. */
    private val _events = Channel<QuizReviewUiEvent>(Channel.BUFFERED)

    /** Eventos de un solo uso. */
    val events: Flow<QuizReviewUiEvent> = _events.receiveAsFlow()

    /**
     * Sesión web actual, para que la vista autentique las imágenes de
     * la revisión.
     */
    val webSession: WebSession?
        get() = getWebSession()

    init {
        load()
    }

    /** Vuelve a cargar la revisión. */
    fun refresh() = load()

    /** Lanza la carga de la revisión. */
    private fun load() = viewModelScope.launch {
        _state.update { current -> current.copy(isLoading = true) }
        getQuizAttemptReview(attemptId)
            .onSuccess { review ->
                _state.update { current -> current.copy(isLoading = false, review = review) }
            }
            .onFailure { exception ->
                Logging.logError(TAG, "getQuizAttemptReview(attemptId=$attemptId)", exception)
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
    private fun Throwable.toEvent(): QuizReviewUiEvent = when {
        this is AuthException.Network ->
            QuizReviewUiEvent.ShowError(R.string.error_network)
        this is QuizOperationException && !message.isNullOrBlank() ->
            QuizReviewUiEvent.ShowError(R.string.error_quiz_operation, message)
        else -> QuizReviewUiEvent.ShowError(R.string.error_quiz_review)
    }

    private companion object {
        /** Etiqueta de logcat. */
        const val TAG = "QuizReviewViewModel"
    }
}
