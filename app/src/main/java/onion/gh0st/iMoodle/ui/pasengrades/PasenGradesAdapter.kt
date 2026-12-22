package onion.gh0st.iMoodle.ui.pasengrades

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.databinding.ItemPasenObservationBinding
import onion.gh0st.iMoodle.databinding.ItemPasenSubjectBinding
import onion.gh0st.iMoodle.domain.model.pasen.PasenSubjectGrade

/**
 * Elemento pintable en la lista de una convocatoria de iPasen.
 */
sealed interface PasenGradesListItem {
    /**
     * Tarjeta de una asignatura con su nota.
     *
     * @property grade Asignatura.
     * @property colorIndex Índice estable para el color del indicador.
     */
    data class Subject(
        val grade: PasenSubjectGrade,
        val colorIndex: Int,
    ) : PasenGradesListItem

    /**
     * Burbuja con la observación general de la convocatoria.
     *
     * @property text Texto de la observación.
     * @property author Tutor/a que la escribió.
     * @property role Rol del autor (normalmente «Tutor/a»).
     */
    data class Observation(
        val text: String,
        val author: String?,
        val role: String?,
    ) : PasenGradesListItem
}

/**
 * Adapter de las asignaturas y la observación de una convocatoria de
 * iPasen, replicando `MarkListAdapter` de la app oficial.
 *
 * @param onSubjectClick Callback al pulsar una asignatura, con su
 *   índice de color para abrir el detalle.
 */
class PasenGradesAdapter(
    private val onSubjectClick: (PasenSubjectGrade, Int) -> Unit,
) : ListAdapter<PasenGradesListItem, RecyclerView.ViewHolder>(DIFF) {

    private companion object {
        const val TYPE_SUBJECT = 1
        const val TYPE_OBSERVATION = 2

        val DIFF = object : DiffUtil.ItemCallback<PasenGradesListItem>() {
            override fun areItemsTheSame(
                oldItem: PasenGradesListItem,
                newItem: PasenGradesListItem,
            ): Boolean = when {
                oldItem is PasenGradesListItem.Subject && newItem is PasenGradesListItem.Subject ->
                    oldItem.grade.name == newItem.grade.name && oldItem.colorIndex == newItem.colorIndex
                oldItem is PasenGradesListItem.Observation && newItem is PasenGradesListItem.Observation ->
                    oldItem == newItem
                else -> false
            }

            override fun areContentsTheSame(
                oldItem: PasenGradesListItem,
                newItem: PasenGradesListItem,
            ): Boolean = oldItem == newItem
        }
    }

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is PasenGradesListItem.Subject -> TYPE_SUBJECT
        is PasenGradesListItem.Observation -> TYPE_OBSERVATION
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_OBSERVATION) {
            ObservationViewHolder(ItemPasenObservationBinding.inflate(inflater, parent, false))
        } else {
            SubjectViewHolder(ItemPasenSubjectBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is PasenGradesListItem.Subject -> (holder as SubjectViewHolder).bind(item)
            is PasenGradesListItem.Observation -> (holder as ObservationViewHolder).bind(item)
        }
    }

    /**
     * `ViewHolder` de una asignatura, como `SubjectHolder` de iPasen.
     *
     * @param binding Vistas de la tarjeta.
     */
    inner class SubjectViewHolder(
        private val binding: ItemPasenSubjectBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        /**
         * Pinta nombre, indicador de color, icono de observación y nota.
         *
         * @param item Asignatura a mostrar.
         */
        fun bind(item: PasenGradesListItem.Subject) = with(binding) {
            val subject = item.grade
            txtSubjectName.text = subject.name
            txtSubjectGrade.text = subject.grade?.takeIf { it.isNotBlank() }
                ?: root.context.getString(R.string.pasen_grade_empty)
            viewColorIndicator.setLeftRoundedBackground(
                PasenGradeColors.subjectColorRes(item.colorIndex),
                radiusDp = 16f,
            )
            val tone = PasenGradeColors.toneFor(subject.grade)
            txtSubjectGrade.setTextColor(PasenGradeColors.markTextColor(root.context, tone))
            ivObservationIcon.isVisible = subject.hasObservations
            root.setOnClickListener { onSubjectClick(subject, item.colorIndex) }
        }
    }

    /**
     * `ViewHolder` de la observación de convocatoria, como
     * `ObservationHolder` de iPasen.
     *
     * @param binding Vistas de la burbuja.
     */
    inner class ObservationViewHolder(
        private val binding: ItemPasenObservationBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        /**
         * Pinta el texto de la observación y, si existen, autor y rol.
         *
         * @param item Observación de la convocatoria.
         */
        fun bind(item: PasenGradesListItem.Observation) = with(binding) {
            txtObservationTitle.text = root.context.getString(R.string.pasen_observation_title)
            txtObservationText.text = item.text

            val author = item.author?.takeIf { it.isNotBlank() }
            val role = item.role?.takeIf { it.isNotBlank() }
            txtObservationAuthor.isVisible = author != null
            if (author != null) txtObservationAuthor.text = author
            txtObservationRole.isVisible = role != null
            if (role != null) txtObservationRole.text = role
            txtObservationSeparator.isVisible = author != null && role != null
        }
    }
}
