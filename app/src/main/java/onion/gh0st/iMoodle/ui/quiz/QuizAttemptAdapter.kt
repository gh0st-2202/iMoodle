package onion.gh0st.iMoodle.ui.quiz

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.databinding.ItemQuizAttemptBinding
import onion.gh0st.iMoodle.domain.model.quiz.QuizAttempt
import onion.gh0st.iMoodle.ui.common.FormatUtils

/**
 * Adaptador de la lista de intentos de un cuestionario.
 *
 * Cada fila muestra el número de intento, su estado y, si ya está
 * corregido, la nota. Al pulsar una fila se abre la revisión del
 * intento.
 *
 * @param onAttemptClick Callback al pulsar un intento.
 */
class QuizAttemptAdapter(
    private val onAttemptClick: (QuizAttempt) -> Unit,
) : ListAdapter<QuizAttempt, QuizAttemptAdapter.AttemptViewHolder>(DIFF) {

    private companion object {

        /**
         * `DiffUtil` que compara intentos por identificador y contenido.
         *
         * Dos intentos son el mismo si tienen el mismo `id`; su contenido
         * cambia cuando cambia cualquier campo (estado, nota…).
         */
        val DIFF = object : DiffUtil.ItemCallback<QuizAttempt>() {
            override fun areItemsTheSame(oldItem: QuizAttempt, newItem: QuizAttempt): Boolean =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: QuizAttempt, newItem: QuizAttempt): Boolean =
                oldItem == newItem
        }
    }

    /**
     * Crea el `ViewHolder` de una fila.
     *
     * @param parent Contenedor padre.
     * @param viewType Tipo de vista (solo hay uno).
     * @return El `ViewHolder` listo.
     */
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AttemptViewHolder =
        AttemptViewHolder(
            ItemQuizAttemptBinding.inflate(LayoutInflater.from(parent.context), parent, false),
        )

    /**
     * Binde el intento en la fila.
     *
     * @param holder `ViewHolder` de la fila.
     * @param position Posición del intento.
     */
    override fun onBindViewHolder(holder: AttemptViewHolder, position: Int) {
        holder.bind(getItem(position), onAttemptClick)
    }

    /**
     * `ViewHolder` de un intento.
     *
     * @property binding Vistas de la fila.
     */
    class AttemptViewHolder(
        private val binding: ItemQuizAttemptBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        /**
         * Pinta el número, el estado y la nota del intento.
         *
         * @param attempt Intento a mostrar.
         * @param onClick Callback al pulsar la fila.
         */
        fun bind(attempt: QuizAttempt, onClick: (QuizAttempt) -> Unit) = with(binding) {
            val context = root.context
            txtAttemptNumber.text = context.getString(
                R.string.quiz_attempt_number,
                attempt.attemptNumber,
            )
            txtAttemptState.setText(attempt.stateLabelRes())
            txtAttemptGrade.text = attempt.grade?.let { grade ->
                FormatUtils.formatGrade(grade)
            }.orEmpty()
            root.setOnClickListener { onClick(attempt) }
        }

        /**
         * Devuelve el recurso de texto del estado del intento.
         *
         * @receiver Intento de Moodle.
         * @return Recurso de texto legible.
         */
        private fun QuizAttempt.stateLabelRes(): Int = when {
            isInProgress -> R.string.quiz_attempt_state_inprogress
            isOverdue -> R.string.quiz_attempt_state_overdue
            isFinished -> R.string.quiz_attempt_state_finished
            state == "abandoned" -> R.string.quiz_attempt_state_abandoned
            else -> R.string.quiz_attempt_state_unknown
        }
    }
}
