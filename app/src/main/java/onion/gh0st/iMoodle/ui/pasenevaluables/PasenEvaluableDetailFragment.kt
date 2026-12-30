package onion.gh0st.iMoodle.ui.pasenevaluables

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.os.BundleCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.databinding.FragmentPasenEvaluableDetailBinding
import onion.gh0st.iMoodle.databinding.ItemFileBinding
import onion.gh0st.iMoodle.databinding.ItemPasenEvaluableCriterionBinding
import onion.gh0st.iMoodle.databinding.ItemPasenEvaluableDetailRowBinding
import onion.gh0st.iMoodle.databinding.ItemPasenEvaluableDiaryScoreBinding
import onion.gh0st.iMoodle.domain.model.pasen.PasenDiaryScore
import onion.gh0st.iMoodle.domain.model.pasen.PasenEvaluableActivity
import onion.gh0st.iMoodle.domain.model.pasen.PasenEvaluableNote
import onion.gh0st.iMoodle.domain.model.pasen.PasenEvaluableScore
import onion.gh0st.iMoodle.ui.common.applySystemBarsInsets
import onion.gh0st.iMoodle.ui.common.resolveColorAttr
import onion.gh0st.iMoodle.ui.common.setModuleIcon
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Detalle de una actividad evaluable de iPasen.
 *
 * ## Qué muestra
 *
 * - Cabecera con el título, la nota y el visto bueno de las
 *   actividades de comprobación.
 * - Una tarjeta con profesorado, materia, fechas, horario y
 *   categoría.
 * - Descripción e información adicional, si iPasen las envía.
 * - El desglose de criterios de las actividades evaluadas por
 *   competencias.
 * - Las puntuaciones del diario de clase, con fechas, comentarios y
 *   marcas de positiva/negativa.
 * - El adjunto, que se abre con la app correspondiente.
 *
 * ## Por qué es una pantalla y no un diálogo
 *
 * El resto de detalles de la app (tarea, cuestionario, curso…) usan
 * una pantalla con su propia toolbar. Así el detalle de una actividad
 * evaluable se comporta igual: Atrás vuelve a la lista y la barra
 * superior mantiene el lenguaje visual común.
 *
 * ## Argumentos
 *
 * Se crea con [newInstance]. La actividad llega serializada porque ya
 * está cargada en la lista y no hace falta volver a consultar la red.
 */
class PasenEvaluableDetailFragment : Fragment(R.layout.fragment_pasen_evaluable_detail) {

    companion object {
        /** Actividad que se muestra. */
        private const val ARG_ACTIVITY = "ACTIVITY"

        /** Asignatura de la actividad. */
        private const val ARG_SUBJECT = "SUBJECT"

        /** Profesorado de la asignatura. */
        private const val ARG_PROFESSOR = "PROFESSOR"

        /** Formato de fecha que envía iPasen. */
        private val INPUT_DATE_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.forLanguageTag("es-ES"))

        /** Formato de fecha del detalle. */
        private val DETAIL_DATE_FORMAT =
            DateTimeFormatter.ofPattern("d 'de' MMMM", Locale.forLanguageTag("es-ES"))

        /** Formato de fecha del diario. */
        private val DIARY_DATE_FORMAT =
            DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM yyyy", Locale.forLanguageTag("es-ES"))

        /**
         * Crea el fragmento para una actividad concreta.
         *
         * @param item Actividad pulsada en la lista.
         * @return El fragmento con sus argumentos ya configurados.
         */
        fun newInstance(item: EvaluableActsItem.Activity) = PasenEvaluableDetailFragment().apply {
            arguments = Bundle().apply {
                putSerializable(ARG_ACTIVITY, item.activity)
                putString(ARG_SUBJECT, item.subjectName)
                putString(ARG_PROFESSOR, item.subjectProfessor)
            }
        }
    }

    /**
     * Prepara la pantalla con los datos de la actividad.
     *
     * @param view Vista raíz ya inflada.
     * @param savedInstanceState Estado guardado, o `null`.
     */
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentPasenEvaluableDetailBinding.bind(view)
        binding.appBarEvaluableDetail.applySystemBarsInsets()
        binding.toolbarEvaluableDetail.setNavigationOnClickListener {
            parentFragmentManager.popBackStack()
        }

        val activity = arguments?.let { args ->
            BundleCompat.getSerializable(args, ARG_ACTIVITY, PasenEvaluableActivity::class.java)
        } ?: return
        val subjectName = arguments?.getString(ARG_SUBJECT).orEmpty()
        val subjectProfessor = arguments?.getString(ARG_PROFESSOR).orEmpty()
        bind(binding, activity, subjectName, subjectProfessor)
    }

    /**
     * Rellena la pantalla.
     *
     * @param binding Vistas de la pantalla.
     * @param activity Actividad a mostrar.
     * @param subjectName Asignatura de la actividad.
     * @param subjectProfessor Profesorado de la asignatura.
     */
    private fun bind(
        binding: FragmentPasenEvaluableDetailBinding,
        activity: PasenEvaluableActivity,
        subjectName: String,
        subjectProfessor: String,
    ) {
        val context = requireContext()
        var hasContent = false

        binding.txtEvaluableDetailTitle.text = activity.descriptionActivity
            .ifBlank { activity.subjectDescription }
            .ifBlank { activity.subjectActivity }
            .ifBlank { activity.typeActivity }
            .ifBlank { context.getString(R.string.evaluable_activity_untitled) }

        val subtitle = subjectName
            .ifBlank { activity.subjectDescription }
            .ifBlank { activity.subjectActivity }
        binding.txtEvaluableDetailSubtitle.isVisible = subtitle.isNotBlank()
        if (subtitle.isNotBlank()) binding.txtEvaluableDetailSubtitle.text = subtitle

        paintScore(binding, activity)

        val infoRows = buildList {
            val professor = activity.professor.ifBlank { subjectProfessor }
            if (professor.isNotBlank()) add(R.string.evaluable_detail_teacher to professor)

            val dateRange = formatDateRange(activity)
            if (dateRange.isNotBlank()) add(R.string.evaluable_detail_dates to dateRange)

            val hours = formatHours(activity)
            if (hours.isNotBlank()) add(R.string.evaluable_detail_hours to hours)

            if (activity.typeActivity.isNotBlank()) {
                add(R.string.evaluable_detail_type to activity.typeActivity)
            }
            if (activity.category.isNotBlank()) {
                add(R.string.evaluable_detail_category to activity.category)
            }
            if (activity.categoryComment.isNotBlank() && activity.categoryComment != activity.category) {
                add(R.string.evaluable_detail_category_comment to activity.categoryComment)
            }
        }
        binding.cardEvaluableDetailInfo.isVisible = infoRows.isNotEmpty()
        binding.containerEvaluableDetailInfo.removeAllViews()
        infoRows.forEach { (label, value) ->
            addRow(binding.containerEvaluableDetailInfo, label, value)
        }
        if (infoRows.isNotEmpty()) hasContent = true

        if (activity.detail.isNotBlank()) {
            binding.sectionEvaluableDetailDescription.isVisible = true
            binding.txtEvaluableDetailDescription.text = activity.detail
            hasContent = true
        }
        if (activity.information.isNotBlank()) {
            binding.sectionEvaluableDetailInformation.isVisible = true
            binding.txtEvaluableDetailInformation.text = activity.information
            hasContent = true
        }

        if (bindDiary(binding, activity) || bindCriteria(binding, activity)) {
            hasContent = true
        }

        if (bindAttachment(binding, activity)) hasContent = true

        binding.txtEvaluableDetailEmpty.isVisible = !hasContent
    }

    /**
     * Pinta la nota de la cabecera.
     *
     * @param binding Vistas de la pantalla.
     * @param activity Actividad a mostrar.
     */
    private fun paintScore(
        binding: FragmentPasenEvaluableDetailBinding,
        activity: PasenEvaluableActivity,
    ) {
        val context = requireContext()
        val score = PasenEvaluableScore.detail(activity)
        val hasText = score.text.isNotBlank()
        binding.layoutEvaluableDetailBadge.isVisible = hasText || score.showCheck
        binding.txtEvaluableDetailScore.isVisible = hasText
        binding.txtEvaluableDetailScore.text = score.text
        binding.txtEvaluableDetailScore.setTextColor(toneColor(score.tone))
        binding.imgEvaluableDetailCheck.isVisible = score.showCheck
        binding.layoutEvaluableDetailBadge.contentDescription = if (hasText) {
            context.getString(R.string.evaluable_score_content_description, score.text)
        } else {
            null
        }
    }

    /**
     * Pinta el desglose de criterios de las actividades evaluadas por
     * competencias que no son del diario.
     *
     * @param binding Vistas de la pantalla.
     * @param activity Actividad a mostrar.
     * @return `true` si se ha pintado la sección.
     */
    private fun bindCriteria(
        binding: FragmentPasenEvaluableDetailBinding,
        activity: PasenEvaluableActivity,
    ): Boolean {
        val hasDiaryScores = activity.isDiary && activity.diaryScores.isNotEmpty()
        if (hasDiaryScores || !activity.isEvaluatedByCompetences || activity.notes.isEmpty()) {
            binding.sectionEvaluableDetailCriteria.isVisible = false
            return false
        }
        binding.sectionEvaluableDetailCriteria.isVisible = true
        binding.containerEvaluableDetailCriteria.removeAllViews()
        activity.notes.forEach { note ->
            addCriterion(binding.containerEvaluableDetailCriteria, note)
        }
        return true
    }

    /**
     * Pinta las puntuaciones del diario de clase, replicando las reglas
     * del APK para actitud, comprobación y competencias.
     *
     * @param binding Vistas de la pantalla.
     * @param activity Actividad a mostrar.
     * @return `true` si se ha pintado la sección.
     */
    private fun bindDiary(
        binding: FragmentPasenEvaluableDetailBinding,
        activity: PasenEvaluableActivity,
    ): Boolean {
        if (!activity.isDiary || activity.diaryScores.isEmpty()) {
            binding.sectionEvaluableDetailDiary.isVisible = false
            return false
        }

        val container = binding.containerEvaluableDetailDiary
        container.removeAllViews()
        var hasRows = false
        val attitude = activity.categoryComment == "ACTITUD"

        when {
            activity.isCheck -> {
                if (activity.diaryScores.any { it.deliveryDate.isNotBlank() }) {
                    activity.diaryScores.forEach { score ->
                        addDiaryScore(container, score, score.deliveryDate)
                        hasRows = true
                    }
                }
            }

            !attitude -> {
                val hasDeliveryDate = activity.diaryScores.any { it.deliveryDate.isNotBlank() }
                if (hasDeliveryDate) {
                    if (activity.isEvaluatedByCompetences) {
                        activity.diaryScores
                            .filter { it.deliveryDate.isNotBlank() }
                            .forEach { score ->
                                addDiaryDate(container, score.deliveryDate)
                                score.notes.forEach { note -> addCriterion(container, note) }
                                hasRows = true
                            }
                    } else {
                        activity.diaryScores
                            .filter { it.deliveryDate.isNotBlank() }
                            .forEach { score ->
                                addDiaryScore(container, score, score.deliveryDate)
                                hasRows = true
                            }
                    }
                }
            }

            else -> {
                val hasInformationDate = activity.diaryScores.any {
                    it.informationDate.isNotBlank()
                }
                if (hasInformationDate) {
                    activity.diaryScores.forEach { score ->
                        addDiaryScore(container, score, score.informationDate)
                        hasRows = true
                    }
                }
            }
        }

        binding.sectionEvaluableDetailDiary.isVisible = hasRows
        return hasRows
    }

    /**
     * Pinta el adjunto de la actividad.
     *
     * @param binding Vistas de la pantalla.
     * @param activity Actividad a mostrar.
     * @return `true` si se ha pintado la sección.
     */
    private fun bindAttachment(
        binding: FragmentPasenEvaluableDetailBinding,
        activity: PasenEvaluableActivity,
    ): Boolean {
        if (activity.attachedDescription.isBlank() && activity.url.isBlank()) {
            binding.sectionEvaluableDetailAttachment.isVisible = false
            return false
        }

        val container = binding.containerEvaluableDetailAttachment
        container.removeAllViews()
        val fileBinding = ItemFileBinding.inflate(layoutInflater, container, false)
        fileBinding.txtFileName.text = activity.attachedDescription.ifBlank { activity.url }
        fileBinding.imgFileIcon.setModuleIcon(R.drawable.ic_file_open)
        fileBinding.txtFileSize.isVisible = false
        val url = activity.url
        fileBinding.root.isClickable = url.isNotBlank()
        fileBinding.root.isFocusable = url.isNotBlank()
        if (url.isNotBlank()) {
            fileBinding.root.setOnClickListener { openUrl(url) }
        }
        container.addView(fileBinding.root)
        binding.sectionEvaluableDetailAttachment.isVisible = true
        return true
    }

    /**
     * Añade una fila etiqueta/valor a la tarjeta de información.
     *
     * @param container Contenedor de filas.
     * @param labelRes Etiqueta de la fila.
     * @param value Valor de la fila.
     */
    private fun addRow(
        container: LinearLayout,
        @StringRes labelRes: Int,
        value: String,
    ) {
        val row = ItemPasenEvaluableDetailRowBinding.inflate(
            layoutInflater,
            container,
            false,
        )
        row.txtEvaluableDetailRowLabel.setText(labelRes)
        row.txtEvaluableDetailRowValue.text = value
        container.addView(row.root)
    }

    /**
     * Añade un criterio con su nota.
     *
     * @param container Contenedor de criterios.
     * @param note Criterio a mostrar.
     */
    private fun addCriterion(
        container: LinearLayout,
        note: PasenEvaluableNote,
    ) {
        val row = ItemPasenEvaluableCriterionBinding.inflate(
            layoutInflater,
            container,
            false,
        )
        row.txtEvaluableCriterionDescription.text = note.description
        row.txtEvaluableCriterionNote.text = note.note.ifBlank { "—" }
        row.txtEvaluableCriterionNote.setTextColor(noteToneColor(note.note))
        container.addView(row.root)
    }

    /**
     * Añade un encabezado de fecha del diario.
     *
     * @param container Contenedor del diario.
     * @param date Fecha de entrega.
     */
    private fun addDiaryDate(
        container: LinearLayout,
        date: String,
    ) {
        val row = ItemPasenEvaluableDetailRowBinding.inflate(
            layoutInflater,
            container,
            false,
        )
        row.txtEvaluableDetailRowLabel.isVisible = false
        row.txtEvaluableDetailRowValue.text = formatDiaryDate(date)
        row.txtEvaluableDetailRowValue.setTextColor(
            ContextCompat.getColor(requireContext(), R.color.texto_hint),
        )
        row.txtEvaluableDetailRowValue.textSize = 13f
        container.addView(row.root)
    }

    /**
     * Añade una puntuación del diario de clase.
     *
     * @param container Contenedor del diario.
     * @param score Puntuación a mostrar.
     * @param date Fecha que se usa para la puntuación.
     */
    private fun addDiaryScore(
        container: LinearLayout,
        score: PasenDiaryScore,
        date: String,
    ) {
        val context = requireContext()
        val row = ItemPasenEvaluableDiaryScoreBinding.inflate(
            layoutInflater,
            container,
            false,
        )
        row.txtEvaluableDiaryDate.isVisible = date.isNotBlank()
        if (date.isNotBlank()) row.txtEvaluableDiaryDate.text = formatDiaryDate(date)

        row.txtEvaluableDiaryNote.isVisible = score.note.isNotBlank()
        row.txtEvaluableDiaryNote.text = score.note
        row.txtEvaluableDiaryNote.setTextColor(noteToneColor(score.note))

        val flags = buildList {
            if (score.isPositive) add(context.getString(R.string.evaluable_detail_positive))
            if (score.isNegative) add(context.getString(R.string.evaluable_detail_negative))
        }
        row.txtEvaluableDiaryFlags.isVisible = flags.isNotEmpty()
        if (flags.isNotEmpty()) row.txtEvaluableDiaryFlags.text = flags.joinToString(" · ")

        row.txtEvaluableDiaryComment.isVisible = score.comment.isNotBlank()
        if (score.comment.isNotBlank()) row.txtEvaluableDiaryComment.text = score.comment

        row.containerEvaluableDiaryCriteria.isVisible = false
        container.addView(row.root)
    }

    /**
     * Compone el rango de fechas del detalle.
     *
     * @param activity Actividad.
     * @return Texto del rango, o cadena vacía si no hay fechas.
     */
    private fun formatDateRange(activity: PasenEvaluableActivity): String = when {
        activity.startDate.isBlank() && activity.endDate.isBlank() -> ""
        activity.startDate.isBlank() -> formatDetailDate(activity.endDate)
        activity.endDate.isBlank() -> formatDetailDate(activity.startDate)
        activity.startDate == activity.endDate -> formatDetailDate(activity.startDate)
        else -> "${formatDetailDate(activity.startDate)} al ${formatDetailDate(activity.endDate)}"
    }

    /**
     * Compone el rango de horas del detalle.
     *
     * @param activity Actividad.
     * @return Texto del rango, o cadena vacía si no hay horas.
     */
    private fun formatHours(activity: PasenEvaluableActivity): String = when {
        activity.startHour.isBlank() -> activity.endHour
        activity.endHour.isBlank() || activity.endHour == activity.startHour -> activity.startHour
        else -> "${activity.startHour} – ${activity.endHour}"
    }

    /**
     * Da formato a una fecha `dd/MM/yyyy`.
     *
     * @param date Fecha original.
     * @return Fecha como «20 de noviembre».
     */
    private fun formatDetailDate(date: String): String {
        if (date.isBlank()) return date
        return runCatching {
            LocalDate.parse(date, INPUT_DATE_FORMAT).format(DETAIL_DATE_FORMAT)
        }.getOrDefault(date)
    }

    /**
     * Da formato a una fecha del diario.
     *
     * @param date Fecha original.
     * @return Fecha como «Viernes, 20 de noviembre de 2026».
     */
    private fun formatDiaryDate(date: String): String {
        if (date.isBlank()) return date
        return runCatching {
            LocalDate.parse(date, INPUT_DATE_FORMAT)
                .format(DIARY_DATE_FORMAT)
                .replaceFirstChar { char -> char.titlecase(Locale.getDefault()) }
        }.getOrDefault(date)
    }

    /**
     * Traduce el tono de una nota a un color.
     *
     * Las notas aprobadas usan el color principal de la app (el acento
     * de la paleta activa); las suspensas, el rojo semántico.
     *
     * @param tone Tono de la nota.
     * @return Color resuelto.
     */
    private fun toneColor(tone: PasenEvaluableScore.Tone): Int = when (tone) {
        PasenEvaluableScore.Tone.PASSED -> requireContext().resolveColorAttr(R.attr.appAccent)
        PasenEvaluableScore.Tone.FAILED ->
            ContextCompat.getColor(requireContext(), R.color.palette_rojo)

        PasenEvaluableScore.Tone.NEUTRAL ->
            ContextCompat.getColor(requireContext(), R.color.texto_hint)
    }

    /**
     * Calcula el color de una nota suelta (criterio o diario).
     *
     * @param note Nota tal y como la envía iPasen.
     * @return Color resuelto.
     */
    private fun noteToneColor(note: String): Int {
        val context = requireContext()
        val numeric = note.replace(',', '.').toDoubleOrNull()
            ?: return ContextCompat.getColor(context, R.color.texto_principal)
        return if (numeric >= 5.0) {
            context.resolveColorAttr(R.attr.appAccent)
        } else {
            ContextCompat.getColor(context, R.color.palette_rojo)
        }
    }

    /**
     * Abre un enlace con el navegador del sistema.
     *
     * @param url Dirección a abrir.
     */
    private fun openUrl(url: String) {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
        val intent = Intent(Intent.ACTION_VIEW, uri)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            // Sin navegador instalado: no hay nada que abrir.
        }
    }
}
