package onion.gh0st.iMoodle.ui.profile

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import onion.gh0st.iMoodle.R
import onion.gh0st.iMoodle.databinding.FragmentAcademicDataBinding
import onion.gh0st.iMoodle.ui.common.applySystemBarsInsets
import onion.gh0st.iMoodle.ui.pasenattendance.PasenAttendanceFragment
import onion.gh0st.iMoodle.ui.pasenevaluables.PasenEvaluablesFragment
import onion.gh0st.iMoodle.ui.pasengrades.PasenGradesFragment

/**
 * Pantalla «Mis datos académicos».
 *
 * ## Qué ofrece
 *
 * Tres accesos, todos de iPasen:
 *
 * - **Calificaciones**: notas por convocatoria.
 * - **Actividades evaluables**: trabajos, exámenes y criterios.
 * - **Faltas**: faltas y retrasos registrados.
 *
 * ## Cómo navega
 *
 * Cada acceso sustituye esta pantalla en el contenedor de detalle y se
 * añade al *back stack*, de modo que Atrás vuelve aquí y, desde aquí,
 * al perfil.
 */
class AcademicDataFragment : Fragment(R.layout.fragment_academic_data) {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentAcademicDataBinding.bind(view)
        binding.appBarAcademicData.applySystemBarsInsets()
        binding.toolbarAcademicData.setNavigationOnClickListener {
            parentFragmentManager.popBackStack()
        }
        binding.cardAcademicGrades.setOnClickListener {
            openDetail(PasenGradesFragment.newInstance())
        }
        binding.cardAcademicEvaluables.setOnClickListener {
            openDetail(PasenEvaluablesFragment.newInstance())
        }
        binding.cardAcademicAttendance.setOnClickListener {
            openDetail(PasenAttendanceFragment.newInstance())
        }
    }

    /**
     * Abre una pantalla de detalle sobre la actual.
     *
     * @param fragment Fragmento que se muestra.
     */
    private fun openDetail(fragment: Fragment) {
        parentFragmentManager.commit {
            replace(R.id.detail_container, fragment)
            addToBackStack(null)
        }
    }
}
