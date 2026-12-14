package onion.gh0st.iMoodle.ui.common

import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator

/**
 * Anima una vista como el cambio de página de un carrusel.
 *
 * ## Qué hace
 *
 * En dos fases: el contenido actual sale hacia el lado contrario al
 * avance y, al terminar, el nuevo entra desde el lado del gesto. Se usa
 * en las pantallas con chips de filtro (Horario, Calificaciones y
 * Faltas) para que el cambio de día, convocatoria o filtro se sienta
 * como deslizar una página.
 *
 * ## Por qué la distancia es una fracción del ancho
 *
 * Para que el recorrido sea proporcional al tamaño de la pantalla y no
 * se vea exagerado en tablet ni demasiado corto en móvil.
 *
 * @receiver Vista que contiene el contenido a animar (normalmente un
 *   `FrameLayout` que envuelve la lista).
 * @param direction `1` si se avanza, `-1` si se retrocede y `0` si no
 *   hay que animar.
 */
internal fun View.animatePageChange(direction: Int) {
    if (direction == 0) return

    val distance = (width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels) *
        PAGE_TRANSITION_DISTANCE_FRACTION

    animate().cancel()
    animate()
        .translationX(-direction * distance)
        .alpha(0f)
        .setDuration(PAGE_TRANSITION_EXIT_MS)
        .setInterpolator(AccelerateInterpolator())
        .withEndAction {
            translationX = direction * distance
            animate()
                .translationX(0f)
                .alpha(1f)
                .setDuration(PAGE_TRANSITION_ENTER_MS)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
        .start()
}

/**
 * Calcula el sentido del cambio entre dos posiciones de una lista.
 *
 * @param fromIndex Posición actual.
 * @param toIndex Posición nueva.
 * @return `1` si se avanza, `-1` si se retrocede y `0` si no se puede
 *   determinar.
 */
internal fun pageShift(fromIndex: Int, toIndex: Int): Int = when {
    fromIndex < 0 || toIndex < 0 -> 0
    toIndex > fromIndex -> 1
    toIndex < fromIndex -> -1
    else -> 0
}

/** Fracción del ancho que recorre el contenido al cambiar de página. */
private const val PAGE_TRANSITION_DISTANCE_FRACTION = 0.18f

/** Duración de la salida del contenido anterior, en milisegundos. */
private const val PAGE_TRANSITION_EXIT_MS = 90L

/** Duración de la entrada del contenido nuevo, en milisegundos. */
private const val PAGE_TRANSITION_ENTER_MS = 160L
