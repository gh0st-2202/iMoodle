package onion.gh0st.iMoodle.ui.pasenevaluables

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.databinding.ItemPasenEvaluableActivityBinding
import onion.gh0st.iMoodle.databinding.ItemPasenEvaluableHeaderBinding
import onion.gh0st.iMoodle.domain.model.pasen.PasenEvaluableActivity
import onion.gh0st.iMoodle.domain.model.pasen.PasenEvaluableScore
import onion.gh0st.iMoodle.ui.common.resolveColorAttr
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Item de la lista de actividades evaluables.
 *
 * La lista intercala cabeceras de asignatura con sus actividades.
 */
sealed interface EvaluableActsItem {

    /**
     * Cabecera de una asignatura.
     *
     * @property name Nombre de la asignatura.
     * @property index Posición dentro de la lista, usada como identidad
     *   para `DiffUtil`.
     */
    data class SubjectHeader(val name: String, val index: Int) : EvaluableActsItem

    /**
     * Una actividad evaluable.
     *
     * @property activity Datos de la actividad.
     * @property subjectName Asignatura a la que pertenece.
     * @property subjectProfessor Profesorado de la asignatura, usado
     *   como respaldo si la actividad no trae el suyo.
     * @property index Posición dentro de la lista.
     */
    data class Activity(
        val activity: PasenEvaluableActivity,
        val subjectName: String,
        val subjectProfessor: String,
        val index: Int,
    ) : EvaluableActsItem
}

/**
 * Adapter de actividades evaluables de iPasen.
 *
 * Renderiza dos tipos de fila: cabecera de asignatura y actividad. Al
 * pulsar una actividad se avisa a [onActivityClick] para abrir el
 * detalle.
 *
 * La nota se calcula con [PasenEvaluableScore], que replica las reglas
 * del APK oficial: nota numérica o cualitativa, desglose por
 * competencias, diario de clase y actividades de comprobación.
 *
 * @param onActivityClick Callback al pulsar una actividad.
 */
class PasenEvaluablesAdapter(
    private val onActivityClick: (EvaluableActsItem.Activity) -> Unit,
) : ListAdapter<EvaluableActsItem, RecyclerView.ViewHolder>(DIFF) {

    private companion object {
        /** Tipo de vista de cabecera. */
        private const val TYPE_HEADER = 0

        /** Tipo de vista de actividad. */
        private const val TYPE_ACTIVITY = 1

        /** Formato de fecha que envía iPasen. */
        private val INPUT_DATE_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.forLanguageTag("es-ES"))

        /** Formato de fecha que se muestra en la lista. */
        private val OUTPUT_DATE_FORMAT =
            DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("es-ES"))

        /** `DiffUtil` de la lista. */
        private val DIFF = object : DiffUtil.ItemCallback<EvaluableActsItem>() {
            override fun areItemsTheSame(
                oldItem: EvaluableActsItem,
                newItem: EvaluableActsItem,
            ): Boolean = when {
                oldItem is EvaluableActsItem.SubjectHeader &&
                    newItem is EvaluableActsItem.SubjectHeader ->
                    oldItem.index == newItem.index

                oldItem is EvaluableActsItem.Activity &&
                    newItem is EvaluableActsItem.Activity ->
                    oldItem.index == newItem.index

                else -> false
            }

            override fun areContentsTheSame(
                oldItem: EvaluableActsItem,
                newItem: EvaluableActsItem,
            ): Boolean = oldItem == newItem
        }
    }

    /**
     * Devuelve el tipo de vista de un item.
     *
     * @param position Posición del item.
     * @return `TYPE_HEADER` o `TYPE_ACTIVITY`.
     */
    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is EvaluableActsItem.SubjectHeader -> TYPE_HEADER
        is EvaluableActsItem.Activity -> TYPE_ACTIVITY
    }

    /**
     * Crea el `ViewHolder` correspondiente.
     *
     * @param parent Contenedor padre.
     * @param viewType Tipo de vista.
     * @return El `ViewHolder` listo.
     */
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderViewHolder(ItemPasenEvaluableHeaderBinding.inflate(inflater, parent, false))
        } else {
            ActivityViewHolder(ItemPasenEvaluableActivityBinding.inflate(inflater, parent, false))
        }
    }

    /**
     * Binde el item en la posición dada.
     *
     * @param holder `ViewHolder` a bindear.
     * @param position Posición del item.
     */
    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is EvaluableActsItem.SubjectHeader -> (holder as HeaderViewHolder).bind(item)
            is EvaluableActsItem.Activity -> (holder as ActivityViewHolder).bind(item)
        }
    }

    /**
     * `ViewHolder` de una cabecera de asignatura.
     *
     * @param binding Vistas de la cabecera.
     */
    inner class HeaderViewHolder(
        private val binding: ItemPasenEvaluableHeaderBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        /**
         * Pinta el nombre de la asignatura.
         *
         * @param item Cabecera a mostrar.
         */
        fun bind(item: EvaluableActsItem.SubjectHeader) = with(binding) {
            txtEvaluableSubjectHeader.text = item.name.ifBlank {
                root.context.getString(R.string.evaluable_subject_unknown)
            }
        }
    }

    /**
     * `ViewHolder` de una actividad evaluable.
     *
     * @param binding Vistas de la fila.
     */
    inner class ActivityViewHolder(
        private val binding: ItemPasenEvaluableActivityBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        /**
         * Pinta el título, la nota, las fechas y la categoría.
         *
         * @param item Actividad a mostrar.
         */
        fun bind(item: EvaluableActsItem.Activity) = with(binding) {
            val activity = item.activity
            val context = root.context

            txtEvaluableActivityTitle.text = activity.descriptionActivity
                .ifBlank { activity.subjectDescription }
                .ifBlank { activity.subjectActivity }
                .ifBlank { activity.typeActivity }
                .ifBlank { context.getString(R.string.evaluable_activity_untitled) }

            paintScore(PasenEvaluableScore.list(activity))

            val subtitle = buildList {
                val dateRange = formatDateRange(activity)
                if (dateRange.isNotBlank()) add(dateRange)
                val hours = formatHours(activity)
                if (hours.isNotBlank()) add(hours)
                val professor = activity.professor.ifBlank { item.subjectProfessor }
                if (professor.isNotBlank()) {
                    add(context.getString(R.string.evaluable_teacher_prefix, professor))
                }
            }
            txtEvaluableActivitySubtitle.isVisible = subtitle.isNotEmpty()
            if (subtitle.isNotEmpty()) txtEvaluableActivitySubtitle.text = subtitle.joinToString(" · ")

            val details = buildList {
                activity.typeActivity.takeIf { it.isNotBlank() }?.let(::add)
                activity.category.takeIf { it.isNotBlank() }?.let(::add)
                activity.categoryComment
                    .takeIf { it.isNotBlank() && it != activity.category }
                    ?.let(::add)
                activity.subjectDescription
                    .takeIf { it.isNotBlank() && it != item.subjectName }
                    ?.let(::add)
            }.distinct()
            txtEvaluableActivityDetails.isVisible = details.isNotEmpty()
            if (details.isNotEmpty()) {
                txtEvaluableActivityDetails.text = details.joinToString(" · ")
            }

            root.setOnClickListener { onActivityClick(item) }
        }

        /**
         * Pinta la nota con el tono que le corresponde.
         *
         * @param score Nota calculada por [PasenEvaluableScore].
         */
        private fun paintScore(score: PasenEvaluableScore.ListScore) = with(binding) {
            val context = root.context
            val hasText = score.text.isNotBlank()
            layoutEvaluableActivityBadge.isVisible = hasText || score.showCheck
            txtEvaluableActivityNote.isVisible = hasText
            txtEvaluableActivityNote.text = score.text
            txtEvaluableActivityNote.setTextColor(
                when (score.tone) {
                    PasenEvaluableScore.Tone.PASSED -> context.resolveColorAttr(R.attr.appAccent)
                    PasenEvaluableScore.Tone.FAILED ->
                        ContextCompat.getColor(context, R.color.palette_rojo)

                    PasenEvaluableScore.Tone.NEUTRAL ->
                        ContextCompat.getColor(context, R.color.texto_hint)
                },
            )
            imgEvaluableActivityCheck.isVisible = score.showCheck
            layoutEvaluableActivityBadge.contentDescription = if (hasText) {
                context.getString(R.string.evaluable_score_content_description, score.text)
            } else {
                null
            }
        }
    }

    /**
     * Compone el rango de fechas de una actividad.
     *
     * @param activity Actividad.
     * @return Texto del rango, o cadena vacía si no hay fechas.
     */
    private fun formatDateRange(activity: PasenEvaluableActivity): String = when {
        activity.startDate.isBlank() -> formatDate(activity.endDate)
        activity.endDate.isBlank() || activity.endDate == activity.startDate ->
            formatDate(activity.startDate)

        else -> "${formatDate(activity.startDate)} – ${formatDate(activity.endDate)}"
    }

    /**
     * Humaniza una fecha `dd/MM/yyyy` de iPasen.
     *
     * Si la fecha no se puede interpretar se devuelve tal cual para no
     * perder información.
     *
     * @param date Fecha original.
     * @return Fecha como «20 nov 2026».
     */
    private fun formatDate(date: String): String {
        if (date.isBlank()) return date
        return runCatching {
            LocalDate.parse(date, INPUT_DATE_FORMAT)
                .format(OUTPUT_DATE_FORMAT)
                .replaceFirstChar { char -> char.titlecase(Locale.getDefault()) }
        }.getOrDefault(date)
    }

    /**
     * Compone el rango de horas de una actividad.
     *
     * @param activity Actividad.
     * @return Texto del rango, o cadena vacía si no hay horas.
     */
    private fun formatHours(activity: PasenEvaluableActivity): String = when {
        activity.startHour.isBlank() -> activity.endHour
        activity.endHour.isBlank() || activity.endHour == activity.startHour -> activity.startHour
        else -> "${activity.startHour} – ${activity.endHour}"
    }
}
