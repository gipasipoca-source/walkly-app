package it.valori.walkly.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import it.valori.walkly.R
import it.valori.walkly.Settings

/** In Dettagli: ogni quanto leggere l'orologio con Walkly chiusa, e le restrizioni di batteria di Android. */
@Composable
fun BackgroundCard(refresh: Int, onRefresh: (Int) -> Unit, free: Boolean, onFree: () -> Unit) {
    Heading(str(R.string.watch_background))
    PadCard {
        T(str(R.string.refresh_label), type(15.0), colors.label, Modifier.padding(bottom = 10.dp))
        Segments(
            Settings.REFRESH.map { it to if (it == Settings.REFRESH_ALWAYS) str(R.string.refresh_always) else str(R.string.refresh_min, it) },
            refresh, onSelect = onRefresh,
        )
        Note(str(if (refresh == Settings.REFRESH_ALWAYS) R.string.refresh_always_note else R.string.refresh_note), Modifier.padding(top = 12.dp))
        if (!free) {
            Note(str(R.string.refresh_limited), Modifier.padding(top = 10.dp))
            Btn(str(R.string.refresh_free), secondary = true, onClick = onFree)
        }
    }
}
