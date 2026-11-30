package onion.gh0st.iMoodle.ui.quiz

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.core.Logging
import onion.gh0st.iMoodle.domain.model.auth.AuthException
import onion.gh0st.iMoodle.domain.model.quiz.QuizAnswer
import onion.gh0st.iMoodle.domain.model.quiz.QuizAttempt
import onion.gh0st.iMoodle.domain.model.quiz.QuizAttemptPage
import onion.gh0st.iMoodle.domain.model.quiz.QuizOperationException
import onion.gh0st.iMoodle.domain.model.quiz.QuizPasswordRequiredException
import onion.gh0st.iMoodle.domain.model.web.WebSession
import onion.gh0st.iMoodle.domain.usecase.quiz.ManageQuizAttempt
import onion.gh0st.iMoodle.domain.usecase.web.GetWebSession
import onion.gh0st.iMoodle.ui.common.FragmentArgs
import javax.inject.Inject

/**
 * Estado observable de la pantalla de un intento.
 *
 * @property isLoading `true` mientras se carga una página.
 * @property isBusy `true` mientras se guarda, avanza o entrega.
 * @property page Página cargada, o `null` si aún no hay.
 * @property pageIndex Índice de la página actual.
 * @property totalPages Número total de páginas del intento.
 * @property remainingSeconds Segundos restantes, o `null` si no hay
 *   límite de tiempo.
 * @property unsupportedTypes Tipos de pregunta de la página que la app
 *   no puede responder.
 * @property pageVersion Contador que cambia con cada página cargada,
 *   para que la vista sepa cuándo volver a pintar el HTML.
 * @property finished `true` cuando el intento ya se ha entregado.
 */
data class QuizAttemptUiState(
    val isLoading: Boolean = true,
    val isBusy: Boolean = false,
    val page: QuizAttemptPage? = null,
    val pageIndex: Int = 0,
    val totalPages: Int = 1,
    val remainingSeconds: Long? = null,
    val unsupportedTypes: List<String> = emptyList(),
    val pageVersion: Int = 0,
    val finished: Boolean = false,
)

/** Eventos de un solo uso consumidos por `QuizAttemptFragment`. */
sealed interface QuizAttemptUiEvent {

    /**
     * Muestra un aviso de error.
     *
     * @property messageResId Recurso de texto.
     * @property arg Argumento opcional.
     */
    data class ShowError(
        @param:StringRes val messageResId: Int,
        val arg: String? = null,
    ) : QuizAttemptUiEvent

    /**
     * Muestra un aviso informativo.
     *
     * @property messageResId Recurso de texto.
     */
    data class ShowMessage(@param:StringRes val messageResId: Int) : QuizAttemptUiEvent

    /** Moodle exige la contraseña del cuestionario. */
    data object RequestPassword : QuizAttemptUiEvent

    /** El intento se ha entregado correctamente. */
    data object Submitted : QuizAttemptUiEvent

    /** Las respuestas se han guardado y la vista puede cerrarse. */
    data object LeaveAfterSave : QuizAttemptUiEvent

    /**
     * La página contiene tipos de pregunta no soportados.
     *
     * @property types Tipos detectados.
     */
    data class Unsupported(val types: List<String>) : QuizAttemptUiEvent

    /** Se ha agotado el tiempo del intento. */
    data object TimeUp : QuizAttemptUiEvent
}

/**
 * ViewModel de la pantalla de un intento en curso.
 *
 * ## Qué hace
 *
 * - Carga la página actual y cada una de las siguientes.
 * - Guarda respuestas (autoguardado y guardado manual).
 * - Avanza de página y entrega el intento.
 * - Lleva la cuenta atrás cuando el cuestionario tiene tiempo límite.
 * - Detecta tipos de pregunta que la app no puede responder y avisa
 *   para continuar en Moodle.
 *
 * ## Qué NO hace
 *
 * - **No recoge respuestas**: el HTML vive en un `WebView` y solo la
 *   vista puede leer sus controles. El Fragment llama a [save],
 *   [advance] o [submit] con los campos recogidos.
 * - **No renderiza preguntas**: entrega el HTML de Moodle tal cual.
 *
 * ## Contraseña
 *
 * Si Moodle la exige, se emite [QuizAttemptUiEvent.RequestPassword] y
 * se recuerda la acción pendiente. Cuando el alumno la escribe, la
 * vista llama a [retryWithPassword] y la acción se reintenta.
 *
 * @param savedStateHandle Handle con los argumentos del intento.
 * @param manageQuizAttempt Caso de uso del ciclo del intento.
 * @param getWebSession Caso de uso que lee la sesión web para
 *   autenticar las imágenes y recursos del HTML de las preguntas.
 */
@HiltViewModel
class QuizAttemptViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val manageQuizAttempt: ManageQuizAttempt,
    private val getWebSession: GetWebSession,
) : ViewModel() {

    /** Identificador del intento. */
    private val attemptId: Int = savedStateHandle.get<Int>(FragmentArgs.ATTEMPT_ID) ?: 0

    /** Tiempo límite del cuestionario en segundos (`0` = sin límite). */
    private val timeLimit: Int = savedStateHandle.get<Int>(FragmentArgs.QUIZ_TIME_LIMIT) ?: 0

    /** Página por la que se reanuda el intento. */
    private val initialPage: Int = savedStateHandle.get<Int>(FragmentArgs.QUIZ_INITIAL_PAGE) ?: 0

    /** Estado interno de la pantalla. */
    private val _state = MutableStateFlow(QuizAttemptUiState())

    /** Estado observable de la pantalla. */
    val state = _state.asStateFlow()

    /** Canal interno de eventos de un solo uso. */
    private val _events = Channel<QuizAttemptUiEvent>(Channel.BUFFERED)

    /** Eventos de un solo uso. */
    val events: Flow<QuizAttemptUiEvent> = _events.receiveAsFlow()

    /**
     * Sesión web actual, para que la vista pueda autenticar las
     * imágenes y recursos del HTML de las preguntas.
     */
    val webSession: WebSession?
        get() = getWebSession()

    /** Contraseña escrita por el alumno, si Moodle la exige. */
    private var password: String? = null

    /** Acción que quedó pendiente por falta de contraseña. */
    private var pendingAction: PendingAction? = null

    /** Trabajo de la cuenta atrás, para no duplicarlo. */
    private var timerJob: Job? = null

    /** Evita emitir más de un aviso de tiempo agotado. */
    private var hasNotifiedTimeUp = false

    init {
        loadPage(initialPage)
    }

    /**
     * Guarda las respuestas de la página actual.
     *
     * @param answers Campos recogidos del formulario.
     * @param notify `true` para avisar de que se han guardado (guardado
     *   manual); el autoguardado no avisa.
     */
    fun save(answers: List<QuizAnswer>, notify: Boolean = false) {
        if (answers.isEmpty() || _state.value.isBusy) return

        viewModelScope.launch {
            _state.update { current -> current.copy(isBusy = true) }
            manageQuizAttempt.save(attemptId, answers, password)
                .onSuccess {
                    _state.update { current -> current.copy(isBusy = false) }
                    if (notify) _events.send(QuizAttemptUiEvent.ShowMessage(R.string.quiz_autosaved))
                }
                .onFailure { exception ->
                    _state.update { current -> current.copy(isBusy = false) }
                    onFailure(exception, PendingAction.Save(answers), R.string.error_quiz_save)
                }
        }
    }

    /**
     * Procesa la página y carga la siguiente. Si es la última, entrega
     * el intento.
     *
     * @param answers Campos recogidos del formulario.
     */
    fun advance(answers: List<QuizAnswer>) {
        val page = _state.value.page ?: return
        if (_state.value.isBusy || _state.value.unsupportedTypes.isNotEmpty()) return
        if (page.isLastPage) {
            submit(answers, timeUp = false)
            return
        }

        viewModelScope.launch {
            _state.update { current -> current.copy(isBusy = true) }
            manageQuizAttempt.advance(attemptId, answers, password)
                .onSuccess { loadPage(page.nextPage) }
                .onFailure { exception ->
                    _state.update { current -> current.copy(isBusy = false) }
                    onFailure(
                        exception,
                        PendingAction.Advance(answers),
                        R.string.error_quiz_attempt_load,
                    )
                }
        }
    }

    /**
     * Entrega el intento.
     *
     * @param answers Campos recogidos del formulario.
     * @param timeUp `true` si se entrega por agotamiento del tiempo.
     */
    fun submit(answers: List<QuizAnswer>, timeUp: Boolean) {
        if (_state.value.isBusy) return

        viewModelScope.launch {
            _state.update { current -> current.copy(isBusy = true) }
            manageQuizAttempt.submit(attemptId, answers, timeUp, password)
                .onSuccess {
                    timerJob?.cancel()
                    _state.update { current -> current.copy(isBusy = false, finished = true) }
                    _events.send(QuizAttemptUiEvent.Submitted)
                }
                .onFailure { exception ->
                    _state.update { current -> current.copy(isBusy = false) }
                    onFailure(
                        exception,
                        PendingAction.Submit(answers, timeUp),
                        R.string.error_quiz_submit,
                    )
                }
        }
    }

    /**
     * Guarda las respuestas y cierra la pantalla cuando Moodle las
     * acepta.
     *
     * Se usa al pulsar "atrás": si se cerrara antes de guardar, la
     * corrutina del ViewModel se cancelaría y las últimas respuestas se
     * perderían.
     *
     * @param answers Campos recogidos del formulario.
     */
    fun saveAndLeave(answers: List<QuizAnswer>) {
        if (_state.value.isBusy) return

        viewModelScope.launch {
            _state.update { current -> current.copy(isBusy = true) }
            manageQuizAttempt.save(attemptId, answers, password)
                .onSuccess {
                    _state.update { current -> current.copy(isBusy = false) }
                    _events.send(QuizAttemptUiEvent.LeaveAfterSave)
                }
                .onFailure { exception ->
                    _state.update { current -> current.copy(isBusy = false) }
                    onFailure(
                        exception,
                        PendingAction.SaveAndLeave(answers),
                        R.string.error_quiz_save,
                    )
                }
        }
    }

    /**
     * Guarda las respuestas y carga otra página.
     *
     * Se usa para volver a una página anterior. Moodle solo avanza con
     * `process_attempt`; para retroceder hay que guardar y pedir la
     * página concreta.
     *
     * @param page Página de destino.
     * @param answers Campos recogidos del formulario actual.
     */
    fun goToPage(page: Int, answers: List<QuizAnswer>) {
        if (_state.value.isBusy) return

        viewModelScope.launch {
            _state.update { current -> current.copy(isBusy = true) }
            manageQuizAttempt.save(attemptId, answers, password)
                .onSuccess { loadPage(page) }
                .onFailure { exception ->
                    _state.update { current -> current.copy(isBusy = false) }
                    onFailure(
                        exception,
                        PendingAction.GoToPage(page, answers),
                        R.string.error_quiz_save,
                    )
                }
        }
    }

    /**
     * Reintenta la acción pendiente con la contraseña escrita.
     *
     * @param password Contraseña del cuestionario.
     */
    fun retryWithPassword(password: String) {
        this.password = password
        val action = pendingAction ?: return
        pendingAction = null
        when (action) {
            is PendingAction.Load -> loadPage(action.page)
            is PendingAction.Save -> save(action.answers)
            is PendingAction.Advance -> advance(action.answers)
            is PendingAction.Submit -> submit(action.answers, action.timeUp)
            is PendingAction.SaveAndLeave -> saveAndLeave(action.answers)
            is PendingAction.GoToPage -> goToPage(action.page, action.answers)
        }
    }

    /**
     * Carga una página del intento.
     *
     * @param page Índice de la página.
     */
    private fun loadPage(page: Int) {
        viewModelScope.launch {
            _state.update { current -> current.copy(isLoading = true) }
            manageQuizAttempt.loadPage(attemptId, page, password)
                .onSuccess { loadedPage -> onPageLoaded(loadedPage) }
                .onFailure { exception ->
                    _state.update { current -> current.copy(isLoading = false) }
                    onFailure(
                        exception,
                        PendingAction.Load(page),
                        R.string.error_quiz_attempt_load,
                    )
                }
        }
    }

    /**
     * Aplica una página cargada al estado y arranca la cuenta atrás.
     *
     * @param page Página recibida de Moodle.
     */
    private fun onPageLoaded(page: QuizAttemptPage) {
        _state.update { current ->
            current.copy(
                isLoading = false,
                isBusy = false,
                page = page,
                pageIndex = page.page,
                totalPages = countPages(page.attempt.layout),
                remainingSeconds = remainingSeconds(page.attempt),
                unsupportedTypes = page.unsupportedQuestionTypes,
                pageVersion = current.pageVersion + 1,
            )
        }
        if (page.unsupportedQuestionTypes.isNotEmpty()) {
            viewModelScope.launch {
                _events.send(QuizAttemptUiEvent.Unsupported(page.unsupportedQuestionTypes))
            }
        }
        startTimer(page.attempt)
    }

    /**
     * Arranca la cuenta atrás si el cuestionario tiene tiempo límite.
     *
     * @param attempt Intento cargado.
     */
    private fun startTimer(attempt: QuizAttempt) {
        timerJob?.cancel()
        val start = attempt.timeStart ?: return
        if (timeLimit <= 0) return

        timerJob = viewModelScope.launch {
            while (isActive) {
                val remaining = (start + timeLimit - nowSeconds()).coerceAtLeast(0)
                _state.update { current -> current.copy(remainingSeconds = remaining) }
                if (remaining <= 0) {
                    notifyTimeUp()
                    return@launch
                }
                delay(TIMER_TICK_MS)
            }
        }
    }

    /** Emite un único aviso de tiempo agotado. */
    private suspend fun notifyTimeUp() {
        if (hasNotifiedTimeUp) return
        hasNotifiedTimeUp = true
        _events.send(QuizAttemptUiEvent.TimeUp)
    }

    /**
     * Calcula los segundos restantes de un intento.
     *
     * @param attempt Intento cargado.
     * @return Segundos restantes, o `null` si no hay tiempo límite.
     */
    private fun remainingSeconds(attempt: QuizAttempt): Long? {
        val start = attempt.timeStart ?: return null
        if (timeLimit <= 0) return null
        return (start + timeLimit - nowSeconds()).coerceAtLeast(0)
    }

    /**
     * Cuenta las páginas de un intento a partir de su `layout`.
     *
     * El `layout` separa páginas con `0` (`"1,2,0,3,4,0"` son dos
     * páginas). Si la cadena no termina en `0`, la última página se
     * cuenta igualmente.
     *
     * @param layout Distribución de preguntas de Moodle.
     * @return Número de páginas, mínimo `1`.
     */
    private fun countPages(layout: String): Int {
        val tokens = layout.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return 1
        val breaks = tokens.count { it == "0" }
        return (breaks + if (tokens.last() == "0") 0 else 1).coerceAtLeast(1)
    }

    /**
     * Gestiona un fallo: pide contraseña o muestra el error.
     *
     * @param exception Fallo ocurrido.
     * @param action Acción a reintentar si falta la contraseña.
     * @param messageResId Mensaje genérico de la operación.
     */
    private fun onFailure(
        exception: Throwable,
        action: PendingAction,
        messageResId: Int,
    ) {
        Logging.logError(TAG, "attemptId=$attemptId action=${action::class.simpleName}", exception)
        viewModelScope.launch {
            when {
                exception is QuizPasswordRequiredException -> {
                    pendingAction = action
                    _events.send(QuizAttemptUiEvent.RequestPassword)
                }

                exception is AuthException.Network ->
                    _events.send(QuizAttemptUiEvent.ShowError(R.string.error_network))

                exception is QuizOperationException && !exception.message.isNullOrBlank() ->
                    _events.send(
                        QuizAttemptUiEvent.ShowError(
                            R.string.error_quiz_operation,
                            exception.message,
                        ),
                    )

                else -> _events.send(QuizAttemptUiEvent.ShowError(messageResId))
            }
        }
    }

    /** Segundos actuales desde la época. */
    private fun nowSeconds(): Long = System.currentTimeMillis() / MILLIS_PER_SECOND

    /**
     * Acción que quedó pendiente por falta de contraseña.
     */
    private sealed interface PendingAction {
        data class Load(val page: Int) : PendingAction
        data class Save(val answers: List<QuizAnswer>) : PendingAction
        data class Advance(val answers: List<QuizAnswer>) : PendingAction
        data class Submit(
            val answers: List<QuizAnswer>,
            val timeUp: Boolean,
        ) : PendingAction

        data class SaveAndLeave(val answers: List<QuizAnswer>) : PendingAction

        data class GoToPage(
            val page: Int,
            val answers: List<QuizAnswer>,
        ) : PendingAction
    }

    private companion object {
        /** Etiqueta de logcat. */
        const val TAG = "QuizAttemptViewModel"

        /** Intervalo de la cuenta atrás. */
        const val TIMER_TICK_MS = 1000L

        /** Milisegundos de un segundo. */
        const val MILLIS_PER_SECOND = 1000L
    }
}
