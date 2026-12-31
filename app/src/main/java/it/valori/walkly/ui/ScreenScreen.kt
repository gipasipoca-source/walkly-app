package it.valori.walkly.ui

import androidx.compose.runtime.Composable
import it.valori.walkly.R

/**
 * Dove si cambia quando si accende lo schermo: solo sull'orologio. Il Redmi Watch 6 risponde "non supportato" al comando
 * dell'always-on (2/65) e non risponde a quello di solleva per attivare (2/24).
 */
@Composable
fun ScreenScreen() {
    PadCard { Note(str(R.string.screen_note)) }
    Heading(str(R.string.screen_always))
    PadCard { Note(str(R.string.screen_always_note)) }
    Heading(str(R.string.screen_raise))
    PadCard { Note(str(R.string.screen_raise_note)) }
    Heading(str(R.string.screen_tap))
    PadCard { Note(str(R.string.screen_tap_note)) }
}
