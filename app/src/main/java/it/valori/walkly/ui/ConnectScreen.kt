package it.valori.walkly.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.valori.walkly.HealthRepository.Access
import it.valori.walkly.R

/** Dati da Health Connect: permessi di Health Connect, uno per uno. */
@Composable
fun ConnectScreen(
    available: Boolean,
    granted: Set<String>,
    backgroundSupported: Boolean,
    onAsk: (Set<String>) -> Unit,
    onRevoke: () -> Unit,
    onHealthConnect: () -> Unit,
    onInstall: () -> Unit,
) {
    if (!available) {
        PadCard {
            T(str(R.string.hc_missing), type(15.0, FontWeight.SemiBold), colors.low)
            Btn(str(R.string.install_hc), onClick = onInstall)
        }
        return
    }

    val asked = Access.entries.filter { it != Access.BACKGROUND || backgroundSupported }
    val missing = asked.filter { it.permission !in granted }
    PadCard {
        Note(str(R.string.hc_what), Modifier.padding(bottom = 8.dp))
        Note(str(R.string.hc_off_note))
    }
    Heading(str(R.string.permissions))
    ListCard {
        // L'interruttore segue sempre il permesso vero: Walkly può chiederlo, ma a toglierlo è solo Health Connect.
        Access.entries.forEachIndexed { i, a ->
            if (a in asked) Toggle(str(a.label), a.permission in granted, i == 0) { on -> if (on) onAsk(setOf(a.permission)) else onRevoke() }
            else ListRow(str(a.label), str(R.string.unsupported), i == 0, valueColor = colors.muted)
        }
    }
    if (missing.isNotEmpty()) PadCard {
        Note(str(R.string.bg_note), Modifier.padding(bottom = 8.dp))
        Note(str(R.string.perm_note))
        Btn(str(R.string.grant_all)) { onAsk(missing.map { it.permission }.toSet()) }
        Btn(str(R.string.open_hc), secondary = true, onClick = onHealthConnect)
    }
}
