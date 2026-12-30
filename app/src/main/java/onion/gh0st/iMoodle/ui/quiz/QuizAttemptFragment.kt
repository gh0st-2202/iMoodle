package onion.gh0st.iMoodle.ui.quiz

import android.annotation.SuppressLint
import android.os.Build
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isVisible
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.core.Defaults
import onion.gh0st.iMoodle.databinding.DialogQuizPasswordBinding
import onion.gh0st.iMoodle.databinding.FragmentQuizAttemptBinding
import onion.gh0st.iMoodle.domain.model.quiz.QuizAnswer
import onion.gh0st.iMoodle.domain.model.quiz.QuizAttemptPage
import onion.gh0st.iMoodle.ui.common.FragmentArgs
import onion.gh0st.iMoodle.ui.common.applyAppButtonStyle
import onion.gh0st.iMoodle.ui.common.applySystemBarsInsets
import onion.gh0st.iMoodle.ui.common.resolveColorAttr
import onion.gh0st.iMoodle.ui.common.showToast
import onion.gh0st.iMoodle.ui.web.WebLinks
import onion.gh0st.iMoodle.ui.web.WebViewCookieSync
import org.json.JSONArray
import org.json.JSONTokener
import java.util.Locale

/**
 * Pantalla de realización de un intento de cuestionario.
 *
 * ## Cómo funciona
 *
 * Moodle entrega el HTML de las preguntas de una página
 * (`mod_quiz_get_attempt_data`). La app lo muestra en un `WebView` y,
 * al guardar, avanzar o entregar, recoge los campos del formulario con
 * JavaScript y los envía por la API REST. Así se respetan los nombres
 * internos de Moodle (`q{uniqueid}:{slot}_…`, `:sequencecheck`) sin
 * reimplementar cada tipo de pregunta.
 *
 * ## Navegación
 *
 * - **Siguiente**: procesa la página y carga la siguiente. En la
 *   última, entrega el intento.
 * - **Anterior**: guarda y pide la página anterior.
 * - **Guardar**: guarda sin cambiar de página.
 * - **Atrás**: guarda y cierra.
 *
 * ## Tipos no soportados
 *
 * Si la página contiene un tipo de pregunta que la app no puede
 * recoger con controles HTML estándar, se muestra un aviso y se ofrece
 * continuar en Moodle. No se envía una página a medias.
 *
 * ## Autoguardado
 *
 * Se guarda cada `autosavePeriod` segundos, como hace Moodle en el
 * navegador.
 */
@AndroidEntryPoint
class QuizAttemptFragment : Fragment(R.layout.fragment_quiz_attempt) {

    /** ViewModel de la pantalla. */
    private val viewModel: QuizAttemptViewModel by viewModels()

    /** Nombre del cuestionario, recibido como argumento. */
    private var quizName: String = ""

    /** URL del módulo en Moodle, para el modo de respaldo. */
    private var moduleUrl: String? = null

    /** Segundos entre autoguardados (`0` = desactivado). */
    private var autosavePeriod: Int = 0

    /** Última versión de página pintada en el `WebView`. */
    private var renderedVersion: Int = -1

    companion object {

        /**
         * Crea el fragmento para un intento concreto.
         *
         * @param attemptId Identificador del intento.
         * @param quizId Identificador interno del cuestionario.
         * @param quizName Nombre visible del cuestionario.
         * @param initialPage Página por la que continuar.
         * @param timeLimit Tiempo límite en segundos (`0` = sin límite).
         * @param autosavePeriod Segundos entre autoguardados.
         * @param moduleUrl URL del módulo en Moodle.
         * @return El fragmento con sus argumentos configurados.
         */
        fun newInstance(
            attemptId: Int,
            quizId: Int,
            quizName: String,
            initialPage: Int,
            timeLimit: Int,
            autosavePeriod: Int,
            moduleUrl: String?,
        ): QuizAttemptFragment = QuizAttemptFragment().apply {
            arguments = Bundle().apply {
                putInt(FragmentArgs.ATTEMPT_ID, attemptId)
                putInt(FragmentArgs.QUIZ_ID, quizId)
                putString(FragmentArgs.MODULE_NAME, quizName)
                putInt(FragmentArgs.QUIZ_INITIAL_PAGE, initialPage)
                putInt(FragmentArgs.QUIZ_TIME_LIMIT, timeLimit)
                putInt(FragmentArgs.QUIZ_AUTOSAVE_PERIOD, autosavePeriod)
                putString(FragmentArgs.MODULE_URL, moduleUrl)
            }
        }

        /** Milisegundos de un segundo. */
        const val MILLIS_PER_SECOND = 1000L

        /** Segundos de una hora. */
        const val SECONDS_PER_HOUR = 3600L

        /** Segundos de un minuto. */
        const val SECONDS_PER_MINUTE = 60L

        /**
         * Recoge los controles del formulario.
         *
         * Incluye campos ocultos (`:sequencecheck`, `:flagged`) y
         * descarta botones y controles deshabilitados. En los grupos de
         * opciones solo envía la opción marcada; en los desplegables
         * múltiples envía cada valor seleccionado.
         */
        const val COLLECT_ANSWERS_JS = """
            (function() {
                var result = [];
                var elements = document.querySelectorAll('input, select, textarea');
                for (var i = 0; i < elements.length; i++) {
                    var element = elements[i];
                    if (!element.name || element.disabled) continue;
                    var tag = element.tagName.toLowerCase();
                    var type = (element.type || '').toLowerCase();
                    if (type === 'submit' || type === 'button' || type === 'reset' ||
                        type === 'file' || type === 'image') continue;
                    if ((type === 'checkbox' || type === 'radio') && !element.checked) continue;
                    if (tag === 'select' && element.multiple) {
                        for (var j = 0; j < element.options.length; j++) {
                            if (element.options[j].selected) {
                                result.push({
                                    name: element.name,
                                    value: element.options[j].value
                                });
                            }
                        }
                    } else {
                        result.push({name: element.name, value: element.value});
                    }
                }
                return result;
            })();
        """
    }

    /**
     * Recupera los argumentos de navegación.
     *
     * @param savedInstanceState Estado previo.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        quizName = arguments?.getString(FragmentArgs.MODULE_NAME) ?: ""
        moduleUrl = arguments?.getString(FragmentArgs.MODULE_URL)
        autosavePeriod = arguments?.getInt(FragmentArgs.QUIZ_AUTOSAVE_PERIOD) ?: 0
    }

    /**
     * Ciclo de vida de la vista.
     *
     * @param view Vista raíz.
     * @param savedInstanceState Estado previo.
     */
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentQuizAttemptBinding.bind(view)
        binding.appBarQuizAttempt.applySystemBarsInsets()
        binding.toolbarQuizAttempt.title = quizName
        binding.toolbarQuizAttempt.setNavigationOnClickListener { confirmLeave() }

        configureWebView(binding)
        binding.btnQuizNext.setOnClickListener { onNextClicked() }
        binding.btnQuizPrevious.setOnClickListener { onPreviousClicked() }
        binding.btnQuizSave.setOnClickListener { saveCurrentPage(notify = true) }
        binding.btnQuizAttemptMoodle.setOnClickListener { openInMoodle() }

        setupBackHandler()
        observeUi(binding)
        startAutosave()
    }

    /** Libera el `WebView` al destruir la vista. */
    override fun onDestroyView() {
        val binding = FragmentQuizAttemptBinding.bind(requireView())
        binding.webviewQuizAttempt.apply {
            stopLoading()
            destroy()
        }
        super.onDestroyView()
    }

    /**
     * Configura el `WebView` para el HTML de Moodle.
     *
     * @param binding Vistas de la pantalla.
     */
    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView(binding: FragmentQuizAttemptBinding) =
        binding.webviewQuizAttempt.apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                settings.safeBrowsingEnabled = true
            }
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    val targetUrl = request?.url?.toString() ?: return true
                    if (targetUrl == "about:blank") return false
                    WebLinks.open(requireContext(), targetUrl, quizName)
                    return true
                }
            }
        }

    /** Registra el botón "atrás" para guardar antes de cerrar. */
    private fun setupBackHandler() {
        val callback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = confirmLeave()
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, callback)
    }

    /**
     * Observa el estado y los eventos del ViewModel.
     *
     * @param binding Vistas de la pantalla.
     */
    private fun observeUi(binding: FragmentQuizAttemptBinding) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.state.collect { state -> renderState(binding, state) } }
                launch { viewModel.events.collect { event -> handleEvent(binding, event) } }
            }
        }
    }

    /**
     * Refleja el estado del ViewModel en la pantalla.
     *
     * @param binding Vistas de la pantalla.
     * @param state Estado actual.
     */
    private fun renderState(
        binding: FragmentQuizAttemptBinding,
        state: QuizAttemptUiState,
    ) {
        binding.progressQuizAttempt.isVisible = state.isLoading
        binding.txtQuizPage.text = getString(
            R.string.quiz_page_indicator,
            state.pageIndex + 1,
            state.totalPages,
        )
        binding.txtQuizTimer.isVisible = state.remainingSeconds != null
        binding.txtQuizTimer.text = state.remainingSeconds?.let { remaining ->
            getString(R.string.quiz_remaining_time, formatDuration(remaining))
        }.orEmpty()

        val blocked = state.unsupportedTypes.isNotEmpty()
        binding.cardQuizUnsupported.isVisible = blocked
        if (blocked) {
            binding.txtQuizUnsupported.text = getString(
                R.string.quiz_unsupported_message,
                state.unsupportedTypes.joinToString(", "),
            )
        }

        val prevEnabled = !state.isBusy && !state.isLoading && state.pageIndex > 0
        val saveEnabled = !state.isBusy && !state.isLoading
        val nextEnabled = !state.isBusy && !state.isLoading && !blocked

        binding.btnQuizPrevious.applyAppButtonStyle(enabled = prevEnabled, isOutlined = true)
        binding.btnQuizSave.isEnabled = saveEnabled
        binding.btnQuizSave.setTextColor(
            if (saveEnabled) {
                requireContext().resolveColorAttr(R.attr.appAccent)
            } else {
                ContextCompat.getColor(requireContext(), R.color.texto_secundario)
            },
        )
        binding.btnQuizNext.applyAppButtonStyle(enabled = nextEnabled, isOutlined = false)
        binding.btnQuizNext.text = if (state.page?.isLastPage == true) {
            getString(R.string.quiz_submit_attempt)
        } else {
            getString(R.string.quiz_next_page)
        }

        val page = state.page
        if (page != null && state.pageVersion != renderedVersion) {
            renderedVersion = state.pageVersion
            renderPage(binding, page)
        }
    }

    /**
     * Carga el HTML de una página en el `WebView`, autenticado con las
     * cookies de la sesión.
     *
     * @param binding Vistas de la pantalla.
     * @param page Página recibida de Moodle.
     */
    private fun renderPage(binding: FragmentQuizAttemptBinding, page: QuizAttemptPage) {
        viewLifecycleOwner.lifecycleScope.launch {
            val session = viewModel.webSession
            val baseUrl = session?.moodleBase?.let { base ->
                if (base.endsWith("/")) base else "$base/"
            } ?: "https://${Defaults.MOODLE_HOST}/"
            WebViewCookieSync.sync(
                cookieManager = CookieManager.getInstance(),
                webView = binding.webviewQuizAttempt,
                cookies = session?.cookies.orEmpty(),
                fallbackUrl = baseUrl,
            )
            CookieManager.getInstance().setAcceptThirdPartyCookies(
                binding.webviewQuizAttempt,
                false,
            )
            binding.webviewQuizAttempt.loadDataWithBaseURL(
                baseUrl,
                buildHtml(page),
                "text/html",
                "UTF-8",
                null,
            )
        }
    }

    /**
     * Construye el documento HTML que se muestra en el `WebView`.
     *
     * @param page Página de Moodle.
     * @return Documento HTML completo.
     */
    private fun buildHtml(page: QuizAttemptPage): String {
        val bootstrap = QuizHtmlStyles.bootstrapCss(requireContext())
        val questions = page.questions.joinToString(separator = "\n") { question ->
            QuizHtmlSanitizer.sanitizeQuestionHtml(stripQuestionFlag(question.html))
        }
        return """
            <!DOCTYPE html>
            <html>
            <head>
                <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
                <meta name="color-scheme" content="light dark">
                <style>
                    $bootstrap
                </style>
                <style>
                    /* Overrides para conservar modo oscuro, ocultar bandera y evitar scroll horizontal */
                    *, *::before, *::after {
                        box-sizing: border-box;
                    }
                    html, body {
                        margin: 0;
                        padding: 12px;
                        width: 100%;
                        max-width: 100%;
                        overflow-x: hidden;
                        font-family: sans-serif;
                        font-size: 16px;
                        -webkit-text-size-adjust: 100%;
                        overflow-wrap: anywhere;
                        word-wrap: break-word;
                    }
                    /* Color base legible en modo claro y oscuro */
                    html, body, p, div, span, label, h1, h2, h3, h4, h5, h6, td, th, li {
                        color: #1A1A1A;
                    }
                    body {
                        background-color: #FFFFFF;
                    }
                    a {
                        color: #1565C0;
                    }

                    @media (prefers-color-scheme: dark) {
                        html, body, p, div, span, label, h1, h2, h3, h4, h5, h6, td, th, li {
                            color: #EAEAEA;
                        }
                        body {
                            background-color: #121212;
                        }
                        a {
                            color: #64B5F6;
                        }
                        .que .feedback,
                        .que .rightanswer,
                        .que .outcome {
                            background-color: rgba(255, 255, 255, 0.08);
                        }
                        pre, code, pre *, code * {
                            color: #BDBDBD !important;
                        }
                        a, a *,
                        .que .qtext a, .que .qtext a *,
                        .que .formulation a, .que .formulation a *,
                        .que .ablock a, .que .ablock a *,
                        pre a, pre a *,
                        code a, code a * {
                            color: #64B5F6 !important;
                        }
                    }

                    .questionflag,
                    .questionflageditable,
                    .questionflagimage,
                    [id$=":flaggedlabel"],
                    [for$=":flaggedcheckbox"] {
                        display: none !important;
                    }
                    .que, .que .info, .que .content, .que .formulation, .que .ablock {
                        max-width: 100% !important;
                        overflow-x: hidden;
                    }
                    img, svg, video, iframe {
                        max-width: 100% !important;
                        height: auto !important;
                    }
                    table {
                        display: block;
                        max-width: 100% !important;
                        overflow-x: auto;
                        border-collapse: collapse;
                    }
                    pre, code {
                        max-width: 100% !important;
                        white-space: pre-wrap !important;
                        word-break: break-word !important;
                    }
                    .que { margin-bottom: 20px; }
                    .que .answer p { margin-bottom: 0; }

                    /* Separar estado ("Correcta"/"Incorrecta") y puntuación ("Se puntúa...") */
                    .que .info .d-inline-flex {
                        display: flex !important;
                        flex-wrap: wrap !important;
                        align-items: center !important;
                        gap: 8px !important;
                        margin-bottom: 6px !important;
                    }
                    .que .info .state,
                    .que .info .grade {
                        display: inline-block !important;
                        margin: 0 8px 4px 0 !important;
                    }

                    /* Respuesta en una sola línea: radio/checkbox + letra + texto */
                    .que .answer .r0,
                    .que .answer .r1 {
                        display: flex !important;
                        flex-direction: row !important;
                        align-items: flex-start !important;
                        gap: 8px !important;
                        margin-bottom: 8px !important;
                    }
                    .que .answer input[type="radio"],
                    .que .answer input[type="checkbox"] {
                        position: static !important;
                        float: none !important;
                        flex: 0 0 auto !important;
                        width: 18px !important;
                        height: 18px !important;
                        margin: 3px 4px 0 0 !important;
                    }
                    .que .answer [data-region="answer-label"],
                    .que .answer .d-flex {
                        display: flex !important;
                        flex-direction: row !important;
                        align-items: baseline !important;
                        flex: 1 1 auto !important;
                        min-width: 0 !important;
                        gap: 6px !important;
                    }
                    .que .answer .answernumber {
                        flex: 0 0 auto !important;
                        font-weight: 600;
                    }
                    .que .answer .flex-fill,
                    .que .answer .flex-fill p {
                        margin: 0 !important;
                        flex: 1 1 auto !important;
                        min-width: 0 !important;
                    }

                    /* Separar el estado ("Correcta"/"Incorrecta") y la puntuación ("Se puntúa...") */
                    .que .info .state,
                    .que .info .grade,
                    .que .info .accesshide {
                        display: block;
                    }
                    .que .info .state {
                        margin-bottom: 4px;
                    }
                    .que .info .grade {
                        margin-top: 4px;
                        margin-bottom: 4px;
                    }

                    /* Evitar que radio buttons y checkboxes se superpongan al texto */
                    .que input[type="radio"],
                    .que input[type="checkbox"] {
                        position: static !important;
                        float: none !important;
                        transform: none !important;
                        width: 18px !important;
                        height: 18px !important;
                        min-width: 18px !important;
                        min-height: 18px !important;
                        margin: 0 10px 0 0 !important;
                        padding: 0 !important;
                        vertical-align: middle !important;
                        flex: 0 0 18px !important;
                        z-index: auto !important;
                    }

                    .que .answer .r0,
                    .que .answer .r1 {
                        display: flex !important;
                        flex-direction: row !important;
                        align-items: flex-start !important;
                        gap: 10px !important;
                    }

                    .que .answer label,
                    .que .answer [data-region="answer-label"],
                    .que .answer .flex-fill {
                        position: static !important;
                        float: none !important;
                        margin-left: 0 !important;
                        padding-left: 0 !important;
                        flex: 1 1 auto !important;
                        min-width: 0 !important;
                    }
                    input[type="text"], input[type="number"], textarea, select {
                        max-width: 100%;
                        font-size: 16px;
                        padding: 8px;
                        box-sizing: border-box;
                    }
                    textarea { width: 100%; }
                    label { line-height: 1.6; }
                </style>
            </head>
            <body>
                $questions
            </body>
            </html>
        """.trimIndent()
    }

    /**
     * Elimina el bloque "Marcar pregunta" del HTML de Moodle.
     *
     * Moodle incluye un `<div class="questionflag …">` con la casilla y
     * el texto "Marcar pregunta". Quitarlo del DOM garantiza que no se
     * muestre aunque los estilos no se apliquen a tiempo.
     *
     * @param html HTML original de la pregunta.
     * @return HTML sin el bloque de marca.
     */
    private fun stripQuestionFlag(html: String): String {
        val openFlagRegex = Regex(
            """<div\b[^>]*class\s*=\s*["'][^"']*\bquestionflag\b[^"']*["'][^>]*>""",
            RegexOption.IGNORE_CASE,
        )
        val tagRegex = Regex("""<(/?)div\b[^>]*>""", RegexOption.IGNORE_CASE)

        var result = html
        while (true) {
            val startMatch = openFlagRegex.find(result) ?: break
            var depth = 1
            var endIndex = startMatch.range.last + 1

            for (tagMatch in tagRegex.findAll(result, startIndex = endIndex)) {
                val isClosing = tagMatch.groupValues[1] == "/"
                depth += if (isClosing) -1 else 1
                if (depth == 0) {
                    endIndex = tagMatch.range.last + 1
                    break
                }
            }

            if (depth != 0) break
            result = result.removeRange(startMatch.range.first, endIndex)
        }

        val flagLabelRegex = Regex(
            """<label\b[^>]*(?:id\s*=\s*["'][^"']*flaggedlabel[^"']*["']|for\s*=\s*["'][^"']*flaggedcheckbox[^"']*["'])[^>]*>.*?</label>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        return result.replace(flagLabelRegex, "")
    }


    /**
     * Recoge los campos del formulario de la página actual.
     *
     * @param onCollected Callback con las respuestas ya normalizadas.
     */
    private fun collectAnswers(onCollected: (List<QuizAnswer>) -> Unit) {
        val webView = view?.let { root -> FragmentQuizAttemptBinding.bind(root).webviewQuizAttempt }
        if (webView == null) {
            onCollected(emptyList())
            return
        }
        webView.evaluateJavascript(COLLECT_ANSWERS_JS) { result ->
            onCollected(parseAnswers(result))
        }
    }

    /**
     * Convierte el resultado de JavaScript en respuestas de dominio.
     *
     * @param result JSON devuelto por el `WebView`.
     * @return Lista de campos recogidos.
     */
    private fun parseAnswers(result: String?): List<QuizAnswer> {
        if (result.isNullOrBlank() || result == "null") return emptyList()
        return runCatching {
            val value = JSONTokener(result).nextValue()
            val array = value as JSONArray
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val name = item.optString("name")
                if (name.isBlank()) return@mapNotNull null
                QuizAnswer(name = name, value = item.optString("value"))
            }
        }.getOrDefault(emptyList())
    }

    /** Responde al botón de siguiente o entregar. */
    private fun onNextClicked() {
        val page = viewModel.state.value.page ?: return
        if (page.isLastPage) {
            confirmSubmit()
        } else {
            collectAnswers { answers -> viewModel.advance(answers) }
        }
    }

    /** Vuelve a la página anterior guardando la actual. */
    private fun onPreviousClicked() {
        val pageIndex = viewModel.state.value.pageIndex
        if (pageIndex <= 0) return
        collectAnswers { answers -> viewModel.goToPage(pageIndex - 1, answers) }
    }

    /**
     * Guarda la página actual.
     *
     * @param notify `true` para avisar de que se ha guardado.
     */
    private fun saveCurrentPage(notify: Boolean) {
        collectAnswers { answers -> viewModel.save(answers, notify) }
    }

    /** Pide confirmación y entrega el intento. */
    private fun confirmSubmit() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.quiz_confirm_submit_title)
            .setMessage(R.string.quiz_confirm_submit_message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.quiz_submit_attempt) { _, _ ->
                collectAnswers { answers -> viewModel.submit(answers, timeUp = false) }
            }
            .show()
    }

    /** Pide confirmación y sale guardando la página actual. */
    private fun confirmLeave() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.quiz_confirm_leave_title)
            .setMessage(R.string.quiz_confirm_leave_message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_leave) { _, _ ->
                collectAnswers { answers -> viewModel.saveAndLeave(answers) }
            }
            .show()
    }

    /** Abre el cuestionario en el `WebView` autenticado de Moodle. */
    private fun openInMoodle() {
        val url = moduleUrl
        if (url.isNullOrBlank()) {
            showToast(R.string.error_open_url)
            return
        }
        WebLinks.open(requireContext(), url, quizName)
    }

    /**
     * Ejecuta un evento de un solo uso.
     *
     * @param binding Vistas de la pantalla.
     * @param event Evento emitido por el ViewModel.
     */
    private fun handleEvent(binding: FragmentQuizAttemptBinding, event: QuizAttemptUiEvent) {
        when (event) {
            is QuizAttemptUiEvent.ShowError -> showToast(event.messageResId, event.arg)
            is QuizAttemptUiEvent.ShowMessage -> showToast(event.messageResId)
            QuizAttemptUiEvent.RequestPassword -> showPasswordDialog()
            QuizAttemptUiEvent.Submitted -> {
                showToast(R.string.quiz_submitted)
                parentFragmentManager.popBackStack()
            }
            QuizAttemptUiEvent.LeaveAfterSave -> parentFragmentManager.popBackStack()
            is QuizAttemptUiEvent.Unsupported -> {
                binding.cardQuizUnsupported.isVisible = true
            }
            QuizAttemptUiEvent.TimeUp -> {
                showToast(R.string.quiz_time_up, longDuration = true)
                collectAnswers { answers -> viewModel.submit(answers, timeUp = true) }
            }
        }
    }

    /** Pide la contraseña del cuestionario y reintenta la acción. */
    private fun showPasswordDialog() {
        val dialogBinding = DialogQuizPasswordBinding.inflate(layoutInflater)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.quiz_password_title)
            .setMessage(R.string.quiz_password_message)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_continue) { _, _ ->
                viewModel.retryWithPassword(dialogBinding.inputQuizPassword.text?.toString().orEmpty())
            }
            .show()
    }

    /**
     * Arranca el autoguardado periódico.
     *
     * Solo actúa mientras la vista está iniciada y el ViewModel no está
     * ocupado en otra operación.
     */
    private fun startAutosave() {
        if (autosavePeriod <= 0) return
        viewLifecycleOwner.lifecycleScope.launch {
            while (isActive) {
                delay(autosavePeriod * MILLIS_PER_SECOND)
                if (!viewModel.state.value.isBusy) {
                    saveCurrentPage(notify = false)
                }
            }
        }
    }

    /**
     * Formatea una duración en segundos como `mm:ss` o `h:mm:ss`.
     *
     * @param seconds Segundos restantes.
     * @return Texto legible.
     */
    private fun formatDuration(seconds: Long): String {
        val hours = seconds / SECONDS_PER_HOUR
        val minutes = (seconds % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE
        val remainingSeconds = seconds % SECONDS_PER_MINUTE
        return if (hours > 0) {
            String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, remainingSeconds)
        } else {
            String.format(Locale.getDefault(), "%02d:%02d", minutes, remainingSeconds)
        }
    }
}
