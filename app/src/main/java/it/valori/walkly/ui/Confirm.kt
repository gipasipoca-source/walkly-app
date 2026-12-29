package it.valori.walkly.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import it.valori.walkly.R

/** Richiesta di conferma, con lo stile delle finestre di Voltly. Toccando fuori o tornando indietro si annulla. */
@Composable
fun Confirm(title: String, text: String, action: String, onCancel: () -> Unit, onConfirm: () -> Unit) {
    Dialog(onCancel, DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0.5f) }
        val shape = RoundedCornerShape(28.dp)
        Column(
            Modifier.padding(20.dp).widthIn(max = 420.dp).fillMaxWidth()
                .background(colors.card, shape).border(1.dp, colors.edge, shape).padding(22.dp),
        ) {
            T(title, type(18.0, FontWeight.Bold, line = 1.3), colors.text, Modifier.padding(bottom = 10.dp).semantics { heading() })
            T(text, type(15.0, line = 1.5), colors.label)
            Row(Modifier.padding(top = 16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Choice(str(R.string.cancel), colors.track, colors.text, Modifier.weight(1f), onCancel)
                Choice(action, colors.accent, Color.White, Modifier.weight(1f), onConfirm)
            }
        }
    }
}

@Composable
internal fun Choice(text: String, fill: Color, ink: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.press(onClick = onClick).heightIn(min = 48.dp).background(fill, RoundedCornerShape(24.dp)).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { T(text, type(15.0, FontWeight.Bold), ink, align = TextAlign.Center) }
}
