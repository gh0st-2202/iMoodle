package onion.gh0st.iMoodle.ui.pasengrades

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.databinding.ItemPasenDetailEvaluationBinding
import onion.gh0st.iMoodle.databinding.ItemPasenDetailObservationBinding
import onion.gh0st.iMoodle.databinding.ItemPasenDetailSeparatorBinding
import onion.gh0st.iMoodle.domain.model.pasen.PasenConvocatoria
import onion.gh0st.iMoodle.domain.model.pasen.PasenObservation

/**
 * Elemento del detalle de una asignatura, como `MarkDetailAdapter` de
 * iPasen.
 */
sealed interface PasenDetailItem {
    /**
     * Fila con la nota de una convocatoria.
     *
     * @property course Nombre de la convocatoria.
     * @property grade Nota formateada.
     */
    data class Evaluation(val course: String, val grade: String) : PasenDetailItem

    /**
     * Burbuja con una observación de la asignatura.
     *
     * @property observation Observación a mostrar.
     */
    data class Observation(val observation: PasenObservation) : PasenDetailItem

    /** Separador entre convocatorias. */
    data object Separator : PasenDetailItem
}

/**
 * Adapter del detalle de una asignatura de iPasen.
 */
class PasenGradeDetailAdapter :
    ListAdapter<PasenDetailItem, RecyclerView.ViewHolder>(DIFF) {

    private companion object {
        const val TYPE_SEPARATOR = 0
        const val TYPE_EVALUATION = 1
        const val TYPE_OBSERVATION = 2

        val DIFF = object : DiffUtil.ItemCallback<PasenDetailItem>() {
            override fun areItemsTheSame(oldItem: PasenDetailItem, newItem: PasenDetailItem): Boolean =
                when {
                    oldItem is PasenDetailItem.Evaluation && newItem is PasenDetailItem.Evaluation ->
                        oldItem.course == newItem.course
                    oldItem is PasenDetailItem.Observation && newItem is PasenDetailItem.Observation ->
                        oldItem.observation == newItem.observation
                    oldItem is PasenDetailItem.Separator && newItem is PasenDetailItem.Separator -> true
                    else -> false
                }

            override fun areContentsTheSame(oldItem: PasenDetailItem, newItem: PasenDetailItem): Boolean =
                oldItem == newItem
        }
    }

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is PasenDetailItem.Evaluation -> TYPE_EVALUATION
        is PasenDetailItem.Observation -> TYPE_OBSERVATION
        PasenDetailItem.Separator -> TYPE_SEPARATOR
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_EVALUATION -> EvaluationViewHolder(
                ItemPasenDetailEvaluationBinding.inflate(inflater, parent, false),
            )
            TYPE_OBSERVATION -> ObservationViewHolder(
                ItemPasenDetailObservationBinding.inflate(inflater, parent, false),
            )
            else -> SeparatorViewHolder(
                ItemPasenDetailSeparatorBinding.inflate(inflater, parent, false),
            )
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is PasenDetailItem.Evaluation -> (holder as EvaluationViewHolder).bind(item)
            is PasenDetailItem.Observation -> (holder as ObservationViewHolder).bind(item)
            PasenDetailItem.Separator -> Unit
        }
    }

    /** `ViewHolder` de una fila de convocatoria con su nota. */
    inner class EvaluationViewHolder(
        private val binding: ItemPasenDetailEvaluationBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        /**
         * Pinta la convocatoria y su insignia de nota.
         *
         * @param item Fila de evaluación.
         */
        fun bind(item: PasenDetailItem.Evaluation) = with(binding) {
            txtDetailEvaluation.text = item.course
            txtDetailMark.text = item.grade.takeIf { it.isNotBlank() }
                ?: root.context.getString(R.string.pasen_grade_empty_detail)
            val tone = PasenGradeColors.toneFor(item.grade)
            txtDetailMark.setTextColor(PasenGradeColors.markTextColor(root.context, tone))
        }
    }

    /** `ViewHolder` de una observación del detalle. */
    inner class ObservationViewHolder(
        private val binding: ItemPasenDetailObservationBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        /**
         * Pinta la burbuja de observación con profesor y fecha.
         *
         * @param item Observación a mostrar.
         */
        fun bind(item: PasenDetailItem.Observation) = with(binding) {
            val observation = item.observation
            txtDetailObservationTitle.text = root.context.getString(R.string.pasen_observation_title)
            txtDetailObservationText.text = observation.detail

            val author = observation.teacher?.takeIf { it.isNotBlank() }
            val date = formatPasenObservationDate(observation.date)
            txtDetailObservationAuthor.isVisible = author != null
            if (author != null) txtDetailObservationAuthor.text = author
            txtDetailObservationDate.isVisible = date != null
            if (date != null) txtDetailObservationDate.text = date
            txtDetailObservationSeparator.isVisible = author != null && date != null
        }
    }

    /** `ViewHolder` del separador entre convocatorias. */
    class SeparatorViewHolder(
        binding: ItemPasenDetailSeparatorBinding,
    ) : RecyclerView.ViewHolder(binding.root)
}

/**
 * Construye la lista de elementos del detalle de una asignatura.
 *
 * Reproduce `MarkDetailBottomDialogFragment.initRecyclerItems`: cada
 * convocatoria aporta su fila con la nota (o `···` si no hay), sus
 * observaciones y un separador. Se descartan las convocatorias
 * iniciales que aún no tienen nota hasta encontrar la primera con
 * calificación.
 *
 * @param convocatorias Todas las convocatorias cargadas.
 * @param subjectName Nombre de la asignatura pulsada.
 * @param subjectCode Código interno de la asignatura, si lo tiene.
 * @return Elementos en el orden de las convocatorias.
 */
internal fun buildPasenDetailItems(
    convocatorias: List<PasenConvocatoria>,
    subjectName: String,
    subjectCode: String?,
): List<PasenDetailItem> {
    val items = mutableListOf<PasenDetailItem>()
    var started = false

    convocatorias.forEach { convocatoria ->
        val subject = convocatoria.subjects.firstOrNull { candidate ->
            if (!subjectCode.isNullOrBlank() && !candidate.code.isNullOrBlank()) {
                candidate.code == subjectCode
            } else {
                candidate.name == subjectName
            }
        }
        val grade = subject?.grade?.trim().orEmpty()
        if (!started && grade.isEmpty()) return@forEach
        started = true

        items += PasenDetailItem.Evaluation(convocatoria.course, grade)

        val observations = subject?.let { gradeSubject ->
            if (gradeSubject.observations.isNotEmpty()) {
                gradeSubject.observations
            } else {
                gradeSubject.annotation?.takeIf { it.isNotBlank() }?.let { annotation ->
                    listOf(PasenObservation(date = null, detail = annotation, isTutor = false, teacher = null))
                }.orEmpty()
            }
        }.orEmpty()
        observations.forEach { observation -> items += PasenDetailItem.Observation(observation) }
        items += PasenDetailItem.Separator
    }
    return items
}
