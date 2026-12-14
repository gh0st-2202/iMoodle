package onion.gh0st.iMoodle.ui.forum.discussion

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.databinding.FragmentDiscussionBinding
import onion.gh0st.iMoodle.domain.model.forum.ForumPost
import onion.gh0st.iMoodle.ui.common.FragmentArgs
import onion.gh0st.iMoodle.ui.common.HtmlUtils
import onion.gh0st.iMoodle.ui.common.applySystemBarsInsets
import onion.gh0st.iMoodle.ui.common.showToast
import onion.gh0st.iMoodle.ui.forum.ForumPostDialog
import onion.gh0st.iMoodle.ui.web.setupModuleMoodleMenu
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Pantalla con los posts de una discusión de foro.
 *
 * ## Qué muestra
 *
 * Una lista de posts de la discusión, cada uno con:
 *
 * - Autor.
 * - Fecha.
 * - Contenido (HTML con enlaces clicables).
 *
 * ## Cómo obtiene los datos
 *
 * Delega en `DiscussionViewModel`.
 *
 * ## Manejo de errores
 *
 * Los errores se consumen como eventos de un solo uso
 * (`DiscussionUiEvent.ShowError`).
 */
@AndroidEntryPoint
class DiscussionFragment : Fragment(R.layout.fragment_discussion) {

    /** Título de la discusión, recibido como argumento. */
    private var discussionName: String = ""

    /** URL del foro en Moodle, para «Abrir en Moodle». */
    private var moduleUrl: String? = null

    /** ViewModel de la pantalla. */
    private val viewModel: DiscussionViewModel by viewModels()

    companion object {

        /**
         * Construye una instancia del Fragment.
         *
         * @param discussionId ID de la discusión.
         * @param discussionName Título visible de la discusión.
         * @param forumId ID del foro al que pertenece.
         * @param isSubscribed Estado de suscripción inicial.
         * @param moduleUrl URL del foro en Moodle, si se conoce.
         * @return El Fragment listo para añadir al `FragmentManager`.
         */
        fun newInstance(
            discussionId: Int,
            discussionName: String,
            forumId: Int = 0,
            isSubscribed: Boolean = false,
            moduleUrl: String? = null,
        ): DiscussionFragment =
            DiscussionFragment().apply {
                arguments = Bundle().apply {
                    putInt(FragmentArgs.DISCUSSION_ID, discussionId)
                    putString(FragmentArgs.DISCUSSION_NAME, discussionName)
                    putInt(FragmentArgs.FORUM_ID, forumId)
                    putBoolean(FragmentArgs.DISCUSSION_SUBSCRIBED, isSubscribed)
                    putString(FragmentArgs.MODULE_URL, moduleUrl)
                }
            }
    }

    /**
     * Recupera el título de la discusión de los argumentos.
     *
     * @param savedInstanceState Estado previo.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        discussionName = arguments?.getString(FragmentArgs.DISCUSSION_NAME) ?: ""
        moduleUrl = arguments?.getString(FragmentArgs.MODULE_URL)
    }

    /**
     * Ciclo de vida de la vista.
     */
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentDiscussionBinding.bind(view)
        setupToolbar(binding)
        binding.appBarDiscussion.applySystemBarsInsets()
        setupFab(binding)
        val adapter = DiscussionAdapter(
            onEdit = { post -> showEditDialog(post) },
            onDelete = { post -> confirmDelete(post) },
        )
        setupRecyclerView(binding, adapter)
        observeUi(binding, adapter)
    }

    /**
     * Configura el toolbar con el título y botón atrás.
     */
    private fun setupToolbar(binding: FragmentDiscussionBinding) {
        binding.toolbarDiscussion.title = discussionName
        binding.toolbarDiscussion.setNavigationOnClickListener {
            parentFragmentManager.popBackStack()
        }
        binding.toolbarDiscussion.setupModuleMoodleMenu(
            moduleUrl = moduleUrl,
            moduleName = discussionName,
            menuRes = R.menu.menu_discussion,
        ) { menuItem ->
            if (menuItem.itemId != R.id.action_discussion_subscription) {
                return@setupModuleMoodleMenu false
            }
            viewModel.toggleSubscription()
            true
        }
    }

    /**
     * Configura el botón flotante para responder en la discusión.
     *
     * El asunto se rellena con "Re: …" a partir del título, pero el
     * usuario puede cambiarlo.
     *
     * @param binding Vistas de la pantalla.
     */
    private fun setupFab(binding: FragmentDiscussionBinding) {
        binding.fabReply.setOnClickListener {
            ForumPostDialog.show(
                context = requireContext(),
                titleRes = R.string.forum_reply,
                showSubject = true,
                initialSubject = getString(R.string.forum_reply_prefix, discussionName),
            ) { subject, message -> viewModel.reply(subject, message) }
        }
    }

    /**
     * Configura el `RecyclerView` y el pull-to-refresh.
     */
    private fun setupRecyclerView(
        binding: FragmentDiscussionBinding,
        adapter: DiscussionAdapter,
    ) {
        binding.rvDiscussion.layoutManager = LinearLayoutManager(requireContext())
        binding.rvDiscussion.adapter = adapter
        binding.swipeRefreshDiscussion.setOnRefreshListener { viewModel.refresh() }
    }

    /**
     * Observa el estado y los eventos del ViewModel en paralelo.
     */
    private fun observeUi(binding: FragmentDiscussionBinding, adapter: DiscussionAdapter) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { observeState(binding, adapter) }
                launch { observeEvents() }
            }
        }
    }

    /**
     * Refleja el estado del ViewModel en la UI.
     */
    private suspend fun observeState(
        binding: FragmentDiscussionBinding,
        adapter: DiscussionAdapter,
    ) {
        viewModel.state.collect { state ->
            adapter.submitList(state.posts)
            binding.swipeRefreshDiscussion.isRefreshing = state.isLoading
            binding.fabReply.isVisible = state.posts.isNotEmpty()
            binding.fabReply.isEnabled = !state.isPosting && !state.isUpdating
            val subscriptionItem = binding.toolbarDiscussion.menu
                .findItem(R.id.action_discussion_subscription)
            subscriptionItem?.title = getString(
                if (state.isSubscribed) R.string.forum_unsubscribe else R.string.forum_subscribe,
            )
            subscriptionItem?.isEnabled = !state.isUpdating
        }
    }

    /**
     * Consume los eventos de un solo uso.
     */
    private suspend fun observeEvents() {
        viewModel.events.collect { event ->
            when (event) {
                is DiscussionUiEvent.ShowError -> showToast(event.messageResId, event.arg)
                DiscussionUiEvent.ReplyPosted -> showToast(R.string.toast_forum_posted)
                DiscussionUiEvent.PostUpdated -> showToast(R.string.toast_forum_updated)
                DiscussionUiEvent.PostDeleted -> showToast(R.string.toast_forum_deleted)
                is DiscussionUiEvent.SubscriptionChanged -> showToast(
                    if (event.subscribed) R.string.toast_forum_subscribed
                    else R.string.toast_forum_unsubscribed,
                )
            }
        }
    }

    /**
     * Abre el diálogo de edición con el contenido actual del post.
     *
     * @param post Post que se va a editar.
     */
    private fun showEditDialog(post: ForumPost) {
        ForumPostDialog.show(
            context = requireContext(),
            titleRes = R.string.forum_edit_post,
            showSubject = true,
            initialSubject = post.subject,
            initialMessage = HtmlUtils.stripHtmlPreservingLines(post.message),
        ) { subject, message -> viewModel.updatePost(post.id, subject, message) }
    }

    /**
     * Pide confirmación antes de borrar un post.
     *
     * @param post Post que se va a borrar.
     */
    private fun confirmDelete(post: ForumPost) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.forum_delete_post)
            .setMessage(R.string.forum_delete_post_confirm)
            .setPositiveButton(R.string.action_delete) { _, _ -> viewModel.deletePost(post.id) }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }
}
