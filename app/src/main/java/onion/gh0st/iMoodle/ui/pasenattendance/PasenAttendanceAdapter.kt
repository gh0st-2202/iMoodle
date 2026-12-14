package onion.gh0st.iMoodle.ui.pasenattendance

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.databinding.ItemAttendanceAbsenceBinding
import onion.gh0st.iMoodle.databinding.ItemAttendanceHeaderBinding
import onion.gh0st.iMoodle.domain.model.pasen.PasenAbsence
import onion.gh0st.iMoodle.domain.model.pasen.PasenAbsenceState
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Item de la lista de faltas.
 *
 * La lista intercala cabeceras de fecha con las faltas de ese día.
 */
sealed interface AttendanceItem {

    /**
     * Cabecera de una fecha.
     *
     * @property date Fecha tal y como la envía iPasen. Puede estar
     *   vacía si la falta no traía fecha.
     */
    data class DateHeader(val date: String) : AttendanceItem

    /**
     * Una falta.
     *
     * @property absence Datos de la falta.
     * @property index Posición original en la lista sin filtrar. Se usa
     *   como identidad para `DiffUtil` y evita que dos faltas idénticas
     *   del mismo día se confundan.
     */
    data class Absence(val absence: PasenAbsence, val index: Int) : AttendanceItem
}

/**
 * Adapter de faltas de asistencia.
 *
 * Renderiza dos tipos de fila: cabecera de fecha y falta. El estado de
 * justificación se muestra con color (rojo para no justificada, verde
 * para justificada, azul para pendiente y ámbar para retraso).
 */
class PasenAttendanceAdapter :
    ListAdapter<AttendanceItem, RecyclerView.ViewHolder>(DIFF) {

    private companion object {
        /** Tipo de vista de cabecera. */
        private const val TYPE_HEADER = 0

        /** Tipo de vista de falta. */
        private const val TYPE_ABSENCE = 1

        /** Formato de fecha que envía iPasen. */
        private val INPUT_DATE_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.forLanguageTag("es-ES"))

        /** Formato de fecha que se muestra en la lista. */
        private val OUTPUT_DATE_FORMAT =
            DateTimeFormatter.ofPattern("EEEE, d MMM yyyy", Locale.forLanguageTag("es-ES"))

        /**
         * `DiffUtil` de la lista.
         *
         * Las cabeceras se comparan por fecha y las faltas por su índice
         * original.
         */
        private val DIFF = object : DiffUtil.ItemCallback<AttendanceItem>() {
            override fun areItemsTheSame(
                oldItem: AttendanceItem,
                newItem: AttendanceItem,
            ): Boolean = when {
                oldItem is AttendanceItem.DateHeader && newItem is AttendanceItem.DateHeader ->
                    oldItem.date == newItem.date

                oldItem is AttendanceItem.Absence && newItem is AttendanceItem.Absence ->
                    oldItem.index == newItem.index

                else -> false
            }

            override fun areContentsTheSame(
                oldItem: AttendanceItem,
                newItem: AttendanceItem,
            ): Boolean = oldItem == newItem
        }
    }

    /**
     * Devuelve el tipo de vista de un item.
     *
     * @param position Posición del item.
     * @return `TYPE_HEADER` o `TYPE_ABSENCE`.
     */
    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is AttendanceItem.DateHeader -> TYPE_HEADER
        is AttendanceItem.Absence -> TYPE_ABSENCE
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
            HeaderViewHolder(ItemAttendanceHeaderBinding.inflate(inflater, parent, false))
        } else {
            AbsenceViewHolder(ItemAttendanceAbsenceBinding.inflate(inflater, parent, false))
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
            is AttendanceItem.DateHeader -> (holder as HeaderViewHolder).bind(item.date)
            is AttendanceItem.Absence -> (holder as AbsenceViewHolder).bind(item.absence)
        }
    }

    /**
     * Humaniza una fecha `dd/MM/yyyy` de iPasen.
     *
     * Si la fecha no se puede interpretar se devuelve tal cual para no
     * perder información.
     *
     * @param date Fecha original.
     * @return Fecha como «Viernes, 20 nov 2026».
     */
    private fun formatDate(date: String): String = runCatching {
        LocalDate.parse(date, INPUT_DATE_FORMAT)
            .format(OUTPUT_DATE_FORMAT)
            .replaceFirstChar { char -> char.titlecase(Locale.getDefault()) }
    }.getOrDefault(date)

    /**
     * `ViewHolder` de una cabecera de fecha.
     *
     * @param binding Vistas de la cabecera.
     */
    inner class HeaderViewHolder(
        private val binding: ItemAttendanceHeaderBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        /**
         * Pinta la fecha.
         *
         * @param date Fecha de iPasen (puede estar vacía).
         */
        fun bind(date: String) = with(binding) {
            txtAttendanceDate.text = if (date.isBlank()) {
                root.context.getString(R.string.attendance_date_unknown)
            } else {
                formatDate(date)
            }
        }
    }

    /**
     * `ViewHolder` de una falta.
     *
     * @param binding Vistas de la fila.
     */
    inner class AbsenceViewHolder(
        private val binding: ItemAttendanceAbsenceBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        /**
         * Pinta la asignatura, el estado, los detalles y el motivo.
         *
         * @param absence Falta a mostrar.
         */
        fun bind(absence: PasenAbsence) = with(binding) {
            val context = root.context
            val fullDay = absence.isFullDay
            txtAbsenceSubject.text = absence.subject.ifBlank {
                when {
                    fullDay -> context.getString(R.string.attendance_full_day)
                    absence.type.isNotBlank() -> absence.type
                    else -> context.getString(R.string.attendance_subject_unknown)
                }
            }
            txtAbsenceStatus.text = when (absence.state) {
                PasenAbsenceState.PENDING -> context.getString(R.string.attendance_pending)
                PasenAbsenceState.DELAY -> context.getString(R.string.attendance_delay)
                PasenAbsenceState.JUSTIFIED -> context.getString(R.string.attendance_justified)
                PasenAbsenceState.UNJUSTIFIED -> context.getString(R.string.attendance_unjustified)
                PasenAbsenceState.UNKNOWN -> context.getString(R.string.attendance_status_unknown)
            }
            val statusColor = when (absence.state) {
                PasenAbsenceState.PENDING -> ContextCompat.getColor(context, R.color.palette_azul)
                PasenAbsenceState.DELAY -> ContextCompat.getColor(context, R.color.palette_ambar)
                PasenAbsenceState.JUSTIFIED -> ContextCompat.getColor(context, R.color.palette_verde)
                PasenAbsenceState.UNJUSTIFIED -> ContextCompat.getColor(context, R.color.palette_rojo)
                PasenAbsenceState.UNKNOWN -> ContextCompat.getColor(context, R.color.texto_hint)
            }
            txtAbsenceStatus.setTextColor(statusColor)
            colorIndicator.setBackgroundColor(statusColor)

            val details = buildList {
                val timeSlotUsedAsTitle = fullDay && absence.subject.isBlank()
                if (!timeSlotUsedAsTitle) {
                    absence.timeSlot?.takeIf { it.isNotBlank() }?.let(::add)
                }
                absence.type.takeIf { it.isNotBlank() }?.let(::add)
                absence.hours?.let { hours ->
                    add(context.resources.getQuantityString(R.plurals.attendance_hours, hours, hours))
                }
                absence.teacher?.let { teacher ->
                    add(context.getString(R.string.attendance_teacher_prefix, teacher))
                }
            }
            txtAbsenceDetails.isVisible = details.isNotEmpty()
            if (details.isNotEmpty()) {
                txtAbsenceDetails.text = details.joinToString(" · ")
            }

            val reason = absence.reason?.takeIf { it.isNotBlank() }
            txtAbsenceReason.isVisible = reason != null
            if (reason != null) {
                txtAbsenceReason.text = context.getString(R.string.attendance_reason_prefix, reason)
            }
        }
    }
}
