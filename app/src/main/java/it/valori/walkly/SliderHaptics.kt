package it.valori.walkly

import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Feedback aptico dei cursori, come in Voltly: un tick leggero (CLOCK_TICK) per ogni valore cambiato dall'utente,
 * più forte (CONTEXT_CLICK) all'inizio, a metà e alla fine. Segue l'impostazione di sistema del feedback al tocco.
 */
object SliderHaptics {
    fun strong(value: Int, min: Int, max: Int): Boolean = value == min || value == max || 2 * value == min + max

    fun perform(view: View, value: Int, min: Int, max: Int) {
        val kind = if (strong(value, min, max)) HapticFeedbackConstants.CONTEXT_CLICK else HapticFeedbackConstants.CLOCK_TICK
        touch(view, kind)
    }

    /** Una vibrazione sola, fuori dai cursori: schede sollevate, spostate, ridimensionate o nascoste, e aggiornamento. */
    fun touch(view: View, kind: Int) {
        try {
            view.performHapticFeedback(kind)
        } catch (e: RuntimeException) {
            // Il telefono non può vibrare: non è un errore.
        }
    }
}
