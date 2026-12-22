package onion.gh0st.iMoodle.ui.pasengrades

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch
import onion.gh0st.iMoodle.databinding.FragmentPasenGradeDetailBinding

/**
 * Bottom sheet con el detalle de una asignatura, como
 * `MarkDetailBottomDialogFragment` de iPasen.
 *
 * ## Qué muestra
 *
 * - Cabecera con el color de la asignatura, su nombre y el alumno.
 * - Una fila por convocatoria con la nota coloreada.
 * - Las burbujas de observaciones con profesor y fecha.
 * - Separadores entre convocatorias.
 *
 * Comparte el [PasenGradesViewModel] con [PasenGradesFragment] para
 * leer todas las convocatorias sin volver a pedirlas.
 */
class PasenGradeDetailSheet : BottomSheetDialogFragment() {

    private var _binding: FragmentPasenGradeDetailBinding? = null
    private val binding get() = _binding!!

    private val viewModel: PasenGradesViewModel by viewModels({ requireParentFragment() })

    private val subjectName: String by lazy {
        requireArguments().getString(ARG_SUBJECT_NAME).orEmpty()
    }

    private val subjectCode: String? by lazy {
        requireArguments().getString(ARG_SUBJECT_CODE)?.takeIf { it.isNotBlank() }
    }

    private val colorIndex: Int by lazy {
        requireArguments().getInt(ARG_COLOR_INDEX, 0)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentPasenGradeDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val adapter = PasenGradeDetailAdapter()
        binding.rvGradeDetail.layoutManager = LinearLayoutManager(requireContext())
        binding.rvGradeDetail.adapter = adapter
        binding.rvGradeDetail.itemAnimator = null

        binding.txtDetailTitle.text = subjectName
        binding.txtDetailTitle.isSelected = true
        binding.viewDetailAccent.setRoundedBackground(
            PasenGradeColors.subjectColorRes(colorIndex),
            radiusDp = 2f,
        )
        binding.btnDetailClose.setOnClickListener { dismiss() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    val student = state.studentName?.takeIf { it.isNotBlank() }
                    binding.txtDetailStudent.isVisible = student != null
                    if (student != null) binding.txtDetailStudent.text = student

                    adapter.submitList(
                        buildPasenDetailItems(
                            convocatorias = state.convocatorias,
                            subjectName = subjectName,
                            subjectCode = subjectCode,
                        ),
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val sheetDialog = dialog as? BottomSheetDialog ?: return
        sheetDialog.behavior.skipCollapsed = true
        sheetDialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        val screenHeight = resources.displayMetrics.heightPixels
        sheetDialog.behavior.maxHeight = (screenHeight * MAX_HEIGHT_FRACTION).toInt()
        sheetDialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            ?.setBackgroundColor(Color.TRANSPARENT)
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val ARG_SUBJECT_NAME = "subjectName"
        private const val ARG_SUBJECT_CODE = "subjectCode"
        private const val ARG_COLOR_INDEX = "colorIndex"

        /** Altura máxima del sheet respecto a la pantalla. */
        private const val MAX_HEIGHT_FRACTION = 0.92f

        /**
         * Crea el bottom sheet de detalle.
         *
         * @param subjectName Nombre de la asignatura.
         * @param subjectCode Código interno de la asignatura, o `null`.
         * @param colorIndex Índice de color estable de la asignatura.
         * @return El fragmento con sus argumentos.
         */
        fun newInstance(
            subjectName: String,
            subjectCode: String?,
            colorIndex: Int,
        ): PasenGradeDetailSheet = PasenGradeDetailSheet().apply {
            arguments = bundleOf(
                ARG_SUBJECT_NAME to subjectName,
                ARG_SUBJECT_CODE to subjectCode,
                ARG_COLOR_INDEX to colorIndex,
            )
        }
    }
}
