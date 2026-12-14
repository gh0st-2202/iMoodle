package onion.gh0st.iMoodle.ui.quiz

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.databinding.DialogQuizPasswordBinding
import onion.gh0st.iMoodle.databinding.FragmentQuizDetailBinding
import onion.gh0st.iMoodle.domain.model.quiz.Quiz
import onion.gh0st.iMoodle.domain.model.quiz.QuizAttempt
import onion.gh0st.iMoodle.domain.model.quiz.QuizDetail
import onion.gh0st.iMoodle.ui.common.FormatUtils
import onion.gh0st.iMoodle.ui.common.FragmentArgs
import onion.gh0st.iMoodle.ui.common.HtmlUtils
import onion.gh0st.iMoodle.ui.common.applyAppButtonStyle
import onion.gh0st.iMoodle.ui.common.applySystemBarsInsets
import onion.gh0st.iMoodle.ui.common.showToast
import onion.gh0st.iMoodle.ui.web.WebLinks
import onion.gh0st.iMoodle.ui.web.setupModuleMoodleMenu

/**
 * Pantalla de detalle de un cuestionario de Moodle.
 *
 * ## Qué muestra
 *
 * La información del cuestionario (fechas, tiempo límite, intentos
 * permitidos), la mejor nota, la retroalimentación, las reglas de
 * acceso y el historial de intentos. Desde aquí se empieza o se
 * continúa un intento, se abre la revisión de uno entregado o se
 * continúa en Moodle cuando la app no puede reproducir el
 * cuestionario.
 *
 * ## Navegación
 *
 * Se abre con [newInstance] desde `CourseDetailFragment`, dentro de
 * `R.id.detail_container`.
 */
@AndroidEntryPoint
class QuizDetailFragment : Fragment(R.layout.fragment_quiz_detail) {

    /** ViewModel de la pantalla. */
    private val viewModel: QuizDetailViewModel by viewModels()

    /** Nombre del cuestionario, recibido como argumento. */
    private var quizName: String = ""

    /** URL del módulo en Moodle, usada para el modo de respaldo. */
    private var moduleUrl: String? = null

    /** Evita recargar en el primer `onResume`. */
    private var hasResumed = false

    companion object {

        /**
         * Crea el fragmento para un cuestionario concreto.
         *
         * @param courseId Identificador del curso.
         * @param cmId Identificador del módulo del curso.
         * @param quizName Nombre visible del cuestionario.
         * @param moduleUrl URL del módulo en Moodle, si se conoce.
         * @return El fragmento con sus argumentos configurados.
         */
        fun newInstance(
            courseId: Int,
            cmId: Int,
            quizName: String,
            moduleUrl: String?,
        ): QuizDetailFragment = QuizDetailFragment().apply {
            arguments = Bundle().apply {
                putInt(FragmentArgs.COURSE_ID, courseId)
                putInt(FragmentArgs.MODULE_ID, cmId)
                putString(FragmentArgs.MODULE_NAME, quizName)
                putString(FragmentArgs.MODULE_URL, moduleUrl)
            }
        }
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
    }

    /**
     * Ciclo de vida de la vista.
     *
     * @param view Vista raíz.
     * @param savedInstanceState Estado previo.
     */
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentQuizDetailBinding.bind(view)
        binding.appBarQuizDetail.applySystemBarsInsets()
        binding.toolbarQuizDetail.title = quizName
        binding.toolbarQuizDetail.setNavigationOnClickListener {
            parentFragmentManager.popBackStack()
        }
        binding.toolbarQuizDetail.setupModuleMoodleMenu(moduleUrl, quizName)

        val adapter = QuizAttemptAdapter { attempt -> openAttempt(attempt) }
        binding.rvQuizAttempts.layoutManager = LinearLayoutManager(requireContext())
        binding.rvQuizAttempts.adapter = adapter

        binding.btnQuizStart.setOnClickListener { onStartClicked() }
        binding.btnQuizReview.setOnClickListener { onReviewClicked() }
        binding.btnQuizMoodle.setOnClickListener { openInMoodle() }

        observeUi(binding, adapter)
    }

    /**
     * Recarga el cuestionario al volver de un intento.
     *
     * La primera vez no recarga porque el ViewModel ya lo hace en su
     * `init`.
     */
    override fun onResume() {
        super.onResume()
        if (hasResumed) {
            viewModel.refresh()
        } else {
            hasResumed = true
        }
    }

    /**
     * Observa el estado y los eventos del ViewModel.
     *
     * @param binding Vistas de la pantalla.
     * @param adapter Adaptador de intentos.
     */
    private fun observeUi(
        binding: FragmentQuizDetailBinding,
        adapter: QuizAttemptAdapter,
    ) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.state.collect { state ->
                        binding.progressQuizDetail.isVisible = state.isLoading
                        binding.btnQuizStart.text = if (state.detail?.openAttempt != null) {
                            getString(R.string.quiz_continue_attempt)
                        } else {
                            getString(R.string.quiz_start_attempt)
                        }
                        state.detail?.let { detail ->
                            renderDetail(binding, adapter, detail, state.isStarting)
                        } ?: binding.btnQuizStart.applyAppButtonStyle(enabled = false, isOutlined = false)
                    }
                }
                launch {
                    viewModel.events.collect { event -> handleEvent(event) }
                }
            }
        }
    }

    /**
     * Pinta el detalle del cuestionario.
     *
     * @param binding Vistas de la pantalla.
     * @param adapter Adaptador de intentos.
     * @param detail Detalle cargado.
     */
    private fun renderDetail(
        binding: FragmentQuizDetailBinding,
        adapter: QuizAttemptAdapter,
        detail: QuizDetail,
        isStarting: Boolean,
    ) {
        val quiz = detail.quiz
        binding.txtQuizName.text = quiz.name
        binding.txtQuizIntro.isVisible = quiz.intro.isNotBlank()
        binding.txtQuizIntro.text = HtmlUtils.stripHtmlPreservingLines(quiz.intro)
        binding.txtQuizGrade.isVisible = detail.bestGrade != null
        binding.txtQuizGrade.text = detail.bestGrade?.let { grade ->
            getString(R.string.quiz_best_grade, FormatUtils.formatGrade(grade))
        }.orEmpty()
        binding.txtQuizMeta.text = buildMeta(quiz)

        val accessMessages = buildList {
            if (!quiz.supportsNativeAttempt) {
                add(getString(R.string.quiz_behaviour_unsupported))
            }
            addAll(detail.access.preventNewAttemptReasons)
            addAll(detail.access.accessRules)
        }.distinct()
        binding.cardQuizAccess.isVisible = accessMessages.isNotEmpty()
        binding.txtQuizAccess.text = accessMessages.joinToString(separator = "\n")

        binding.cardQuizFeedback.isVisible = !detail.feedback.isNullOrBlank()
        binding.txtQuizFeedback.text = HtmlUtils.stripHtmlPreservingLines(detail.feedback.orEmpty())

        val attempts = detail.attempts.sortedByDescending { it.attemptNumber }
        adapter.submitList(attempts)
        binding.txtQuizAttemptsEmpty.isVisible = attempts.isEmpty()

        val lastFinished = detail.lastFinishedAttempt
        val hasOpenAttempt = detail.openAttempt != null
        val canStartNow = detail.canStartNewAttempt()
        val startEnabled = !isStarting && (hasOpenAttempt || (canStartNow && detail.quiz.supportsNativeAttempt))

        binding.btnQuizReview.isVisible =
            lastFinished != null && detail.access.canReviewMyAttempts
        binding.btnQuizReview.applyAppButtonStyle(enabled = true, isOutlined = true)

        binding.btnQuizMoodle.isVisible =
            moduleUrl != null && !detail.quiz.supportsNativeAttempt && (hasOpenAttempt || canStartNow)

        binding.btnQuizStart.isVisible = detail.quiz.supportsNativeAttempt || hasOpenAttempt
        binding.btnQuizStart.applyAppButtonStyle(enabled = startEnabled, isOutlined = false)
    }

    /**
     * Construye el bloque de fechas, tiempo límite e intentos.
     *
     * @param quiz Cuestionario cargado.
     * @return Texto multilínea para la tarjeta de información.
     */
    private fun buildMeta(quiz: Quiz): String = buildList {
        quiz.timeOpen?.let { time ->
            add(getString(R.string.quiz_open_date, FormatUtils.formatDateTime(time)))
        }
        quiz.timeClose?.let { time ->
            add(getString(R.string.quiz_close_date, FormatUtils.formatDateTime(time)))
        }
        add(
            if (quiz.hasTimeLimit) {
                getString(R.string.quiz_time_limit, formatMinutes(quiz.timeLimit))
            } else {
                getString(R.string.quiz_no_time_limit)
            },
        )
        add(
            if (quiz.hasUnlimitedAttempts) {
                getString(R.string.quiz_unlimited_attempts)
            } else {
                getString(R.string.quiz_attempts_allowed, quiz.attemptsAllowed)
            },
        )
    }.joinToString(separator = "\n")

    /**
     * Formatea una duración en segundos como minutos.
     *
     * @param seconds Duración en segundos.
     * @return Texto como `"60 min"`.
     */
    private fun formatMinutes(seconds: Int): String = "${seconds / 60} min"

    /**
     * Responde al botón de empezar o continuar.
     *
     * Si hay un intento abierto, lo reanuda. Si no, inicia uno nuevo.
     */
    private fun onStartClicked() {
        val detail = viewModel.state.value.detail ?: return
        val pendingAttempt = detail.openAttempt
        if (pendingAttempt != null) {
            openAttempt(pendingAttempt)
            return
        }
        if (!detail.canAttemptNatively) {
            openInMoodle()
            return
        }
        viewModel.startAttempt()
    }

    /** Abre la revisión del último intento entregado. */
    private fun onReviewClicked() {
        val detail = viewModel.state.value.detail
        val attempt = detail?.lastFinishedAttempt ?: return
        parentFragmentManager.commit {
            replace(
                R.id.detail_container,
                QuizReviewFragment.newInstance(
                    attemptId = attempt.id,
                    quizName = quizName,
                    maxGrade = detail.quiz.gradeMax,
                ),
            )
            addToBackStack(null)
        }
    }

    /** Abre el cuestionario en el WebView autenticado de Moodle. */
    private fun openInMoodle() {
        val url = moduleUrl
        if (url.isNullOrBlank()) {
            showToast(R.string.error_open_url)
            return
        }
        WebLinks.open(requireContext(), url, quizName)
    }

    /**
     * Abre la pantalla de intento.
     *
     * @param attempt Intento que se va a realizar o continuar.
     */
    private fun openAttempt(attempt: QuizAttempt) {
        val detail = viewModel.state.value.detail
        if (attempt.isFinished) {
            val detail = viewModel.state.value.detail
            parentFragmentManager.commit {
                replace(
                    R.id.detail_container,
                    QuizReviewFragment.newInstance(
                        attemptId = attempt.id,
                        quizName = quizName,
                        maxGrade = detail?.quiz?.gradeMax ?: 0.0,
                    ),
                )
                addToBackStack(null)
            }
            return
        }
        if (detail == null) return
        parentFragmentManager.commit {
            replace(
                R.id.detail_container,
                QuizAttemptFragment.newInstance(
                    attemptId = attempt.id,
                    quizId = detail.quiz.id,
                    quizName = quizName,
                    initialPage = attempt.currentPage,
                    timeLimit = detail.quiz.timeLimit,
                    autosavePeriod = detail.quiz.autosavePeriod,
                    moduleUrl = moduleUrl,
                ),
            )
            addToBackStack(null)
        }
    }

    /**
     * Ejecuta el evento de un solo uso.
     *
     * @param event Evento emitido por el ViewModel.
     */
    private fun handleEvent(event: QuizDetailUiEvent) {
        when (event) {
            is QuizDetailUiEvent.ShowError -> showToast(event.messageResId, event.arg)
            QuizDetailUiEvent.RequestPassword -> showPasswordDialog()
            is QuizDetailUiEvent.OpenAttempt -> openAttemptFromEvent(event)
            is QuizDetailUiEvent.OpenReview -> parentFragmentManager.commit {
                replace(
                    R.id.detail_container,
                    QuizReviewFragment.newInstance(
                        attemptId = event.attemptId,
                        quizName = quizName,
                        maxGrade = viewModel.state.value.detail?.quiz?.gradeMax ?: 0.0,
                    ),
                )
                addToBackStack(null)
            }
        }
    }

    /**
     * Abre la pantalla de intento desde un intento recién creado.
     *
     * @param event Evento con el intento y la página inicial.
     */
    private fun openAttemptFromEvent(event: QuizDetailUiEvent.OpenAttempt) {
        val quiz = viewModel.state.value.detail?.quiz ?: return
        parentFragmentManager.commit {
            replace(
                R.id.detail_container,
                QuizAttemptFragment.newInstance(
                    attemptId = event.attemptId,
                    quizId = quiz.id,
                    quizName = quizName,
                    initialPage = event.page,
                    timeLimit = quiz.timeLimit,
                    autosavePeriod = quiz.autosavePeriod,
                    moduleUrl = moduleUrl,
                ),
            )
            addToBackStack(null)
        }
    }

    /** Pide la contraseña del cuestionario y reintenta el inicio. */
    private fun showPasswordDialog() {
        val dialogBinding = DialogQuizPasswordBinding.inflate(layoutInflater)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.quiz_password_title)
            .setMessage(R.string.quiz_password_message)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_continue) { _, _ ->
                viewModel.startAttempt(dialogBinding.inputQuizPassword.text?.toString())
            }
            .show()
    }
}
