package onion.gh0st.iMoodle.ui.login

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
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
import onion.gh0st.iMoodle.domain.model.session.ActiveSession
import onion.gh0st.iMoodle.domain.model.session.CasCredentials
import onion.gh0st.iMoodle.domain.model.session.Provincia
import onion.gh0st.iMoodle.domain.repository.session.BiometricLockRepository
import onion.gh0st.iMoodle.domain.usecase.session.Login
import onion.gh0st.iMoodle.domain.usecase.session.TryAutoLogin
import javax.inject.Inject

/**
 * Estado observable de la pantalla de login.
 *
 * ## Qué contiene
 *
 * Todo lo que la UI necesita para pintar el formulario de login:
 *
 * - Si está cargando (login en curso).
 * - Si el botón de login debe estar habilitado.
 * - El alpha del botón (para el efecto visual de "deshabilitado").
 * - El texto del botón (normal o "Conectando…").
 * - La provincia seleccionada en el spinner.
 *
 * ## Por qué la provincia está en el estado
 *
 * Porque el usuario puede cambiarla antes de hacer login. El estado
 * debe reflejarlo para que, si la UI se recrea (por ejemplo, al
 * rotar), el spinner mantenga la selección.
 *
 * @property isLoading `true` mientras hay un intento de login o
 *   auto-login en curso.
 * @property isButtonEnabled `true` si el botón debe poder pulsarse
 *   (hay texto en ambos campos y no hay login en curso).
 * @property buttonAlpha Alpha del botón (0.5 deshabilitado, 1.0
 *   habilitado).
 * @property buttonTextResId ID del recurso de string del texto del
 *   botón.
 * @property selectedCentroIndex Posición del spinner de provincia
 *   (0 = "Selecciona provincia").
 */
data class LoginUiState(
    val isLoading: Boolean = false,
    val isButtonEnabled: Boolean = false,
    val buttonAlpha: Float = 0.5f,
    val buttonTextResId: Int = R.string.action_login,
    val selectedCentroIndex: Int = 0,
    val showBiometricRetry: Boolean = false,
)

/**
 * Eventos de un solo uso consumidos por `LoginActivity`.
 *
 * ## Por qué son eventos y no parte del estado
 *
 * Porque un toast o una navegación no deben repetirse al rotar la
 * pantalla ni al volver del segundo plano. Los eventos se emiten
 * una vez y se consumen una vez.
 */
sealed interface LoginEvent {

    /**
     * Muestra un toast con un texto de `strings.xml`.
     *
     * ## Por qué llega el recurso y no el texto
     *
     * Porque el ViewModel no debe tener `Context`: resolver el texto
     * es trabajo de la capa de presentación. Así la Activity decide
     * cómo mostrarlo (toast, snackbar…) y el ViewModel sigue siendo
     * comprobable en tests JVM.
     *
     * @property messageRes ID del recurso de string.
     * @property formatArg Argumento para el `%s` del recurso, o `null`
     *   si el texto no lleva formato.
     */
    data class ShowToast(
        @param:StringRes val messageRes: Int,
        val formatArg: String? = null,
    ) : LoginEvent

    /**
     * Navega a `MainActivity` cerrando la pila de login.
     */
    data object NavigateToMain : LoginEvent

    /**
     * Solicita a la UI que lance el prompt biométrico para desbloquear
     * el auto-login pendiente.
     */
    data object RequestBiometricAuth : LoginEvent

    /**
     * La autenticación biométrica no está disponible en el dispositivo.
     *
     * La sesión pendiente sigue bloqueada hasta que el usuario decida
     * reintentar, usar credenciales o cerrar sesión.
     */
    data object BiometricUnavailable : LoginEvent
}

/**
 * ViewModel de la pantalla de login, con auto-login integrado.
 *
 * ## Qué hace
 *
 * 1. Al construirse, intenta un auto-login ([TryAutoLogin]). Si hay
 *    una sesión guardada
 *    válida, navega directamente a `MainActivity`.
 * 2. Si no hay sesión guardada (o el auto-login falla), deja el
 *    formulario visible para que el usuario introduzca sus
 *    credenciales.
 * 3. Cuando el usuario pulsa "Iniciar sesión", hace el login real
 *    ([Login]) y navega a `MainActivity`.
 * 4. Traduce los errores de autenticación a mensajes genéricos
 *    para el usuario (el detalle técnico va al log).
 *
 * ## Sin `Context`
 *
 * Este ViewModel es un `ViewModel` normal: no resuelve textos ni
 * toca recursos. Emite [LoginEvent.ShowToast] con el **ID** del
 * string y es la Activity quien lo traduce con `getString`. Así la
 * misma lógica se puede probar en tests JVM sin Android.
 *
 * ## Sobre los errores de autenticación
 *
 * `AuthException` es una clase `sealed` con varios subtipos. Este
 * ViewModel traduce cada subtipo a un recurso de string genérico:
 *
 * - **Credenciales incorrectas** (`NoMoodleSession`, `LoginFailed`):
 *   `error_bad_credentials`.
 * - **Error de red** (`Network`): `error_network`.
 * - **Cualquier otro**: `error_unexpected`.
 *
 * El detalle técnico de la excepción se registra en el log con
 * `Logging.logError`, pero nunca llega al usuario.
 *
 * @param performLogin Caso de uso de login manual.
 * @param autoLogin Caso de uso de recuperación de la sesión guardada.
 */
@HiltViewModel
class LoginViewModel @Inject constructor(
    private val performLogin: Login,
    private val autoLogin: TryAutoLogin,
    private val biometricLockRepository: BiometricLockRepository,
) : ViewModel() {

    /** Estado interno de la pantalla. */
    private val _uiState = MutableStateFlow(LoginUiState())

    /** Estado observable de la pantalla. */
    val uiState = _uiState.asStateFlow()

    /** Canal interno de eventos de un solo uso. */
    private val _events = Channel<LoginEvent>(Channel.BUFFERED)

    /** Eventos de un solo uso, expuestos como `Flow`. */
    val events: Flow<LoginEvent> = _events.receiveAsFlow()

    /**
     * `true` cuando ambos campos tienen texto.
     *
     * ## Por qué es un campo privado y no parte del estado
     *
     * Porque solo se usa internamente para calcular
     * `isButtonEnabled` y `buttonAlpha`. Exponerlo en el estado
     * público obligaría a la UI a mirarlo, y no aportaría nada (la
     * UI ya tiene `isButtonEnabled`).
     */
    private var hasInput = false

    /**
     * Trabajo de autenticación en curso (auto-login o login manual).
     *
     * ## Por qué existe
     *
     * El estado deshabilita el botón, pero entre dos pulsaciones muy
     * rápidas la UI puede no haber repintado todavía. Este guard evita
     * lanzar dos logins concurrentes, que competirían por publicar la
     * sesión y gastarían peticiones y tokens duplicados.
     */
    private var authJob: Job? = null

    /** Sesión recuperada pendiente de confirmación biométrica. */
    private var pendingBiometricSession: ActiveSession? = null

    /** Evita iniciar otra autenticación mientras se está cerrando sesión. */
    private var isBiometricLogoutInProgress = false

    /**
     * Bloque de inicialización. Se ejecuta al construir el
     * ViewModel.
     *
     * Lanza un auto-login para recuperar la sesión guardada si
     * existe.
     */
    init {
        attemptAutoLogin()
    }

    /**
     * Actualiza el estado del botón cuando cambian los inputs.
     *
     * ## Cuándo se llama
     *
     * Desde el `TextWatcher` de la Activity en cada pulsación de
     * tecla.
     *
     * ## Por qué no es `debounce`
     *
     * Porque el estado del botón debe reaccionar en tiempo real. Un
     * `debounce` retrasaría la actualización y el usuario notaría
     * un lag al escribir.
     *
     * @param user Texto actual del campo usuario.
     * @param pass Texto actual del campo contraseña.
     */
    fun onInputChanged(user: String, pass: String) {
        hasInput = user.isNotBlank() && pass.isNotBlank()
        _uiState.update { currentState ->
            currentState.copy(
                isButtonEnabled = hasInput && !currentState.isLoading,
                buttonAlpha = if (hasInput) 1.0f else 0.5f,
            )
        }
    }

    /**
     * Actualiza la provincia seleccionada en el spinner.
     *
     * ## Por qué se normaliza a 0 si es negativo
     *
     * Porque el spinner no debería tener índices negativos, pero
     * si por algún motivo llegara uno, es mejor tratarlo como 0
     * (la opción "Selecciona provincia") que dejarlo pasar.
     *
     * @param index Posición del spinner (0 = "Selecciona
     *   provincia").
     */
    fun onProvinceSelected(index: Int) {
        _uiState.update { currentState ->
            currentState.copy(selectedCentroIndex = index.coerceAtLeast(0))
        }
    }

    /**
     * Intenta recuperar la sesión guardada.
     *
     * ## Comportamiento según resultado
     *
     * - **Éxito con sesión**: navega a `MainActivity` (con toast de
     *   bienvenida).
     * - **Éxito sin sesión**: deja el formulario visible y listo.
     * - **Fallo**: muestra un toast de "recuperación fallida" y deja
     *   el formulario visible.
     *
     * ## Cuándo se llama
     *
     * - Desde el `init` (primera vez).
     * - Desde la UI, si en el futuro se añade un botón de
     *   "reintentar".
     */
    fun attemptAutoLogin() {
        if (isBiometricLogoutInProgress || authJob?.isActive == true) return

        authJob = viewModelScope.launch {
            setLoading()
            autoLogin()
                .onSuccess { activeSession -> handleAutoLoginResult(activeSession) }
                .onFailure { exception ->
                    Logging.logError(TAG, "tryAutoLogin", exception)
                    emitToast(R.string.toast_session_recovery_failed)
                }
        }
    }

    /**
     * Ejecuta el login con las credenciales introducidas.
     *
     * ## Comportamiento
     *
     * - **Éxito**: emite un toast de bienvenida y navega a
     *   `MainActivity`.
     * - **Fallo**: traduce el error a un mensaje genérico y emite un
     *   toast.
     *
     * ## Cuándo se llama
     *
     * Cuando el usuario pulsa "Iniciar sesión".
     *
     * ## Protección contra dobles pulsaciones
     *
     * Si ya hay un auto-login o un login en curso, la llamada se
     * ignora. Así no se lanzan dos autenticaciones en paralelo aunque
     * la UI todavía no haya repintado el botón deshabilitado.
     *
     * @param provincia Provincia contra la que autenticarse.
     * @param user Usuario de la Junta (NIF/NIE/IdEA).
     * @param pass Contraseña del usuario.
     */
    fun login(provincia: Provincia, user: String, pass: String) {
        if (isBiometricLogoutInProgress || authJob?.isActive == true) return

        pendingBiometricSession = null
        hasInput = true
        authJob = viewModelScope.launch {
            setLoading()
            performLogin(provincia, CasCredentials(user, pass))
                .onSuccess { activeSession -> onSessionReady(activeSession) }
                .onFailure { exception -> emitError(exception) }
        }
    }

    // --- Callbacks biométricos ---

    fun onBiometricSuccess() {
        if (isBiometricLogoutInProgress) return
        val session = pendingBiometricSession ?: return
        pendingBiometricSession = null
        viewModelScope.launch { onSessionReady(session) }
    }

    /**
     * Mantiene la sesión pendiente bloqueada y avisa a la UI para ofrecer
     * reintentar, usar credenciales o cerrar sesión.
     */
    fun onBiometricNotAvailable() {
        if (pendingBiometricSession == null || isBiometricLogoutInProgress) return
        stopLoading()
        _uiState.update { it.copy(showBiometricRetry = true) }
        viewModelScope.launch { _events.send(LoginEvent.BiometricUnavailable) }
    }

    fun onBiometricCancelled() {
        if (isBiometricLogoutInProgress) return
        stopLoading()
        _uiState.update { it.copy(showBiometricRetry = pendingBiometricSession != null) }
    }

    fun retryBiometricAuth() {
        if (pendingBiometricSession == null || isBiometricLogoutInProgress) return
        viewModelScope.launch { _events.send(LoginEvent.RequestBiometricAuth) }
    }

    /** Descarta la sesión biométrica pendiente para continuar con el login normal. */
    fun useCredentialsForLogin() {
        if (isBiometricLogoutInProgress) return
        pendingBiometricSession = null
        _uiState.update { it.copy(showBiometricRetry = false) }
        stopLoading()
    }

    /** Bloquea la UI mientras la Activity ejecuta el logout normal. */
    fun beginBiometricLogout() {
        pendingBiometricSession = null
        isBiometricLogoutInProgress = true
        _uiState.update {
            it.copy(
                isLoading = true,
                isButtonEnabled = false,
                buttonAlpha = 0.5f,
                buttonTextResId = R.string.action_login,
                showBiometricRetry = false,
            )
        }
    }

    /** Reactiva el formulario cuando termina el logout. */
    fun finishBiometricLogout() {
        isBiometricLogoutInProgress = false
        _uiState.update { it.copy(showBiometricRetry = false) }
        stopLoading()
    }

    // --- Métodos internos ---

    /**
     * Pone el estado en modo "cargando".
     *
     * ## Qué hace
     *
     * - Deshabilita el botón (`isButtonEnabled = false`).
     * - Pone el alpha a 0.5.
     * - Cambia el texto a "Conectando…".
     * - Marca `isLoading = true`.
     */
    private fun setLoading() = _uiState.update {
        it.copy(
            isLoading = true,
            isButtonEnabled = false,
            buttonAlpha = 0.5f,
            buttonTextResId = R.string.loading_connecting,
            showBiometricRetry = false,
        )
    }

    /**
     * Vuelve al estado "reposo".
     *
     * ## Qué hace
     *
     * - Desmarca `isLoading`.
     * - Reactiva el botón si había texto (`hasInput`).
     * - Restaura el texto original del botón.
     */
    private fun stopLoading() = _uiState.update {
        it.copy(
            isLoading = false,
            isButtonEnabled = hasInput,
            buttonAlpha = if (hasInput) 1.0f else 0.5f,
            buttonTextResId = R.string.action_login,
        )
    }

    /**
     * Maneja el resultado del auto-login.
     *
     * ## Comportamiento
     *
     * - **Sesión recuperada**: navega a `MainActivity`.
     * - **Sin sesión**: deja el formulario listo.
     *
     * @param activeSession Sesión recuperada, o `null` si no había.
     */
    private suspend fun handleAutoLoginResult(activeSession: ActiveSession?) {
        if (activeSession == null) {
            stopLoading()
            return
        }
        if (biometricLockRepository.isBiometricLockEnabled()) {
            pendingBiometricSession = activeSession
            _events.send(LoginEvent.RequestBiometricAuth)
        } else {
            onSessionReady(activeSession)
        }
    }

    /**
     * Emite toast de bienvenida y navega a `MainActivity`.
     *
     * ## Sobre el nombre a mostrar
     *
     * Se prioriza `user.firstname` (el nombre de pila). Si está
     * vacío (por ejemplo, en auto-login offline en el que
     * `firstname` no se pudo cargar), se cae al `username` de la
     * sesión.
     *
     * @param activeSession Sesión autenticada.
     */
    private suspend fun onSessionReady(activeSession: ActiveSession) {
        val displayName = activeSession.user?.firstname?.ifBlank { activeSession.context.user }
            ?: activeSession.context.user
        emitToastWithArg(R.string.toast_welcome_back, displayName)
        _events.send(LoginEvent.NavigateToMain)
    }

    /**
     * Convierte una excepción de login en toast de error.
     *
     * ## Qué hace
     *
     * 1. Loguea el detalle técnico con `Logging.logError`.
     * 2. Apaga `isLoading` para que el usuario pueda reintentar.
     * 3. Traduce la excepción a un recurso de string genérico con
     *    `toMessageRes`.
     * 4. Emite un toast con ese string.
     *
     * @param exception Excepción producida.
     */
    private suspend fun emitError(exception: Throwable) {
        Logging.logError(TAG, "login", exception)
        stopLoading()
        emitToast(exception.toMessageRes())
    }

    /**
     * Emite un toast simple sin argumentos de formato.
     *
     * @param resId ID del recurso de string.
     */
    private suspend fun emitToast(resId: Int) {
        stopLoading()
        _events.send(LoginEvent.ShowToast(resId))
    }

    /**
     * Emite un toast con formato (`%s`).
     *
     * @param resId ID del recurso de string (debe contener `%s`).
     * @param arg Argumento a inyectar.
     */
    private suspend fun emitToastWithArg(resId: Int, arg: String) {
        _events.send(LoginEvent.ShowToast(resId, arg))
    }

    /**
     * Traduce una excepción de autenticación a un recurso de string.
     *
     * ## Mapeo
     *
     * - **Credenciales incorrectas** (`NoMoodleSession`,
     *   `LoginFailed`): `error_bad_credentials`.
     * - **Error de red** (`Network`): `error_network`.
     * - **Error del servidor** (`ServerError`, HTTP 5xx): `error_server`.
     * - **Cualquier otra** (`NoExecutionToken`, `NoRedirectToken`,
     *   `BadTokenFormat`, `InvalidToken`, etc.): `error_unexpected`.
     *
     * ## Por qué los mensajes son genéricos
     *
     * Porque el detalle técnico no aporta al usuario y podría
     * filtrar información sensible. El detalle va al log.
     *
     * @receiver Excepción producida.
     * @return ID del recurso de string correspondiente.
     */
    private fun Throwable.toMessageRes(): Int = when (this) {
        is AuthException.NoMoodleSession,
        is AuthException.LoginFailed -> R.string.error_bad_credentials
        is AuthException.Network -> R.string.error_network
        is AuthException.ServerError -> R.string.error_server
        else -> R.string.error_unexpected
    }

    private companion object {
        /** Etiqueta de logcat para `Logging.logError`. */
        const val TAG = "LoginViewModel"
    }
}