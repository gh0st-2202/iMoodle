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
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.core.Defaults
import onion.gh0st.iMoodle.databinding.FragmentQuizReviewBinding
import onion.gh0st.iMoodle.domain.model.quiz.QuizReview
import onion.gh0st.iMoodle.ui.common.FragmentArgs
import onion.gh0st.iMoodle.ui.common.FormatUtils
import onion.gh0st.iMoodle.ui.common.applySystemBarsInsets
import onion.gh0st.iMoodle.ui.common.showToast
import onion.gh0st.iMoodle.ui.web.WebLinks
import onion.gh0st.iMoodle.ui.web.WebViewCookieSync

/**
 * Pantalla de revisión de un intento entregado.
 *
 * ## Qué muestra
 *
 * La nota, los bloques adicionales de Moodle (por ejemplo, el
 * comentario general) y cada pregunta con su corrección y su
 * retroalimentación. Moodle decide qué partes se pueden revisar; la
 * app solo pinta el HTML que devuelve.
 *
 * ## Cómo se renderiza
 *
 * Todo el contenido va en un `WebView` autenticado, porque el HTML de
 * Moodle incluye imágenes y estilos propios que un `TextView` no
 * reproduciría bien. Se añaden unos estilos mínimos para que los
 * estados (`correct`, `incorrect`, `partiallycorrect`) se distingan
 * aunque no esté el tema de Moodle.
 */
@AndroidEntryPoint
class QuizReviewFragment : Fragment(R.layout.fragment_quiz_review) {

    /** ViewModel de la pantalla. */
    private val viewModel: QuizReviewViewModel by viewModels()

    /** Nombre del cuestionario, recibido como argumento. */
    private var quizName: String = ""

    /** Nota máxima del cuestionario, para formatear la nota. */
    private var maxGrade: Double = 0.0

    /** Última revisión pintada, para no recargar el `WebView`. */
    private var renderedReview: QuizReview? = null

    companion object {

        /**
         * Crea el fragmento para un intento concreto.
         *
         * @param attemptId Identificador del intento entregado.
         * @param quizName Nombre visible del cuestionario.
         * @return El fragmento con sus argumentos configurados.
         */
        fun newInstance(
            attemptId: Int,
            quizName: String,
            maxGrade: Double = 0.0,
        ): QuizReviewFragment = QuizReviewFragment().apply {
            arguments = Bundle().apply {
                putInt(FragmentArgs.ATTEMPT_ID, attemptId)
                putString(FragmentArgs.MODULE_NAME, quizName)
                putDouble(FragmentArgs.QUIZ_MAX_GRADE, maxGrade)
            }
        }
    }

    /**
     * Recupera el nombre y la nota máxima del cuestionario.
     *
     * @param savedInstanceState Estado previo.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        quizName = arguments?.getString(FragmentArgs.MODULE_NAME) ?: ""
        maxGrade = arguments?.getDouble(FragmentArgs.QUIZ_MAX_GRADE) ?: 0.0
    }

    /**
     * Ciclo de vida de la vista.
     *
     * @param view Vista raíz.
     * @param savedInstanceState Estado previo.
     */
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentQuizReviewBinding.bind(view)
        binding.appBarQuizReview.applySystemBarsInsets()
        binding.toolbarQuizReview.title = quizName.ifBlank { getString(R.string.title_quiz_review) }
        binding.toolbarQuizReview.setNavigationOnClickListener {
            parentFragmentManager.popBackStack()
        }
        configureWebView(binding)
        observeUi(binding)
    }

    /** Libera el `WebView` al destruir la vista. */
    override fun onDestroyView() {
        view?.let { root ->
            FragmentQuizReviewBinding.bind(root).webviewQuizReview.apply {
                stopLoading()
                destroy()
            }
        }
        super.onDestroyView()
    }

    /**
     * Configura el `WebView` para el HTML de la revisión.
     *
     * @param binding Vistas de la pantalla.
     */
    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView(binding: FragmentQuizReviewBinding) =
        binding.webviewQuizReview.apply {
            settings.javaScriptEnabled = false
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
                    WebLinks.open(requireContext(), targetUrl, quizName)
                    return true
                }
            }
        }

    /**
     * Observa el estado y los eventos del ViewModel.
     *
     * @param binding Vistas de la pantalla.
     */
    private fun observeUi(binding: FragmentQuizReviewBinding) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.state.collect { state ->
                        binding.progressQuizReview.isVisible = state.isLoading
                        state.review?.let { review ->
                            binding.txtReviewGrade.text =
                                getString(
                                    R.string.quiz_review_grade,
                                    formatReviewScore(review.grade, maxGrade),
                                )
                            binding.txtReviewAttempt.text = getString(
                                R.string.quiz_attempt_number,
                                review.attempt.attemptNumber,
                            )
                            if (review !== renderedReview) {
                                renderedReview = review
                                renderReview(binding, review)
                            }
                        }
                    }
                }
                launch {
                    viewModel.events.collect { event ->
                        when (event) {
                            is QuizReviewUiEvent.ShowError ->
                                showToast(event.messageResId, event.arg)
                        }
                    }
                }
            }
        }
    }

    /**
     * Carga la revisión en el `WebView`, autenticada con las cookies.
     *
     * @param binding Vistas de la pantalla.
     * @param review Revisión recibida de Moodle.
     */
    private fun renderReview(binding: FragmentQuizReviewBinding, review: QuizReview) {
        viewLifecycleOwner.lifecycleScope.launch {
            val session = viewModel.webSession
            val baseUrl = session?.moodleBase?.let { base ->
                if (base.endsWith("/")) base else "$base/"
            } ?: "https://${Defaults.MOODLE_HOST}/"
            WebViewCookieSync.sync(
                cookieManager = CookieManager.getInstance(),
                webView = binding.webviewQuizReview,
                cookies = session?.cookies.orEmpty(),
                fallbackUrl = baseUrl,
            )
            CookieManager.getInstance().setAcceptThirdPartyCookies(
                binding.webviewQuizReview,
                false,
            )
            binding.webviewQuizReview.loadDataWithBaseURL(
                baseUrl,
                buildHtml(review),
                "text/html",
                "UTF-8",
                null,
            )
        }
    }

    /**
     * Construye el documento HTML de la revisión.
     *
     * @param review Revisión de Moodle.
     * @return Documento HTML completo.
     */
    private fun buildHtml(review: QuizReview): String {
        val bootstrap = QuizHtmlStyles.bootstrapCss(requireContext())
        val additionalData = review.additionalData.joinToString(separator = "\n") { block ->
            buildString {
                if (block.title.isNotBlank()) {
                    append("<h2>${QuizHtmlSanitizer.escapeBlockTitle(block.title)}</h2>")
                }
                append(QuizHtmlSanitizer.sanitizeBlockContent(block.content))
            }
        }
        val questions = review.questions.joinToString(separator = "\n") { question ->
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
                    h2 { font-size: 17px; margin: 16px 0 8px; }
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

                    /* Ocultar la retroalimentación/explicación inline junto a cada opción */
                    .que .answer .specificfeedback,
                    .que .answer .answerfeedback,
                    .que .answer [data-region="answer-feedback"],
                    .que .answer .feedback {
                        display: none !important;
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
                    .que {
                        margin-bottom: 20px;
                        padding: 12px;
                        border: 1px solid rgba(128, 128, 128, 0.35);
                        border-radius: 12px;
                    }
                    .que.correct { border-left: 5px solid #43a047; }
                    .que.incorrect { border-left: 5px solid #e53935; }
                    .que.partiallycorrect { border-left: 5px solid #fb8c00; }
                    .que.notanswered { border-left: 5px solid #9e9e9e; }
                    .feedback, .rightanswer, .outcome {
                        margin-top: 8px;
                        padding: 8px;
                        border-radius: 8px;
                        background: rgba(128, 128, 128, 0.12);
                    }
                    .state { font-weight: bold; }
                </style>
            </head>
            <body>
                $additionalData
                $questions
            </body>
            </html>
        """.trimIndent()
    }
    /**
     * Elimina el bloque "Marcar pregunta" del HTML de Moodle.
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
     * Formatea la nota de la revisión como `sacada / máxima`.
     *
     * @param rawGrade Nota recibida de Moodle.
     * @param maxScore Nota máxima del cuestionario.
     * @return Texto listo para mostrar.
     */
    private fun formatReviewScore(rawGrade: String, maxScore: Double): String {
        val cleanGrade = rawGrade.trim()
        val numericGrade = cleanGrade.replace(',', '.').toDoubleOrNull()
        val formattedEarned = numericGrade?.let(FormatUtils::formatGrade) ?: cleanGrade
        return if (maxScore > 0.0) {
            "$formattedEarned / ${FormatUtils.formatGrade(maxScore)}"
        } else {
            formattedEarned
        }
    }

}
