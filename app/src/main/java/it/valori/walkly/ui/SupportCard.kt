package it.valori.walkly.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import it.valori.walkly.R

/** Gli indirizzi per sostenere il progetto, gli stessi di Voltly: scritti solo qui. */
object SupportLinks {
    const val PAYPAL = "https://www.paypal.me/SimonePola92"
    const val KOFI = "https://ko-fi.com/simonepola"
}

private const val HEART =
    "M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5 2 5.42 4.42 3 7.5 3c1.74 0 3.41.81 4.5 2.09C13.09 3.81 14.76 3 16.5 3 19.58 3 22 5.42 22 8.5c0 3.78-3.4 6.86-8.55 11.54L12 21.35z"

/** La scheda "Sostieni il progetto" di Voltly. */
@Composable
fun SupportCard(onLink: (String) -> Unit) {
    val accent = colors.accent
    Column(Modifier.padding(top = 14.dp)) {
        PadCard {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(54.dp).background(accent.copy(alpha = 0.15f), CircleShape), contentAlignment = Alignment.Center) {
                    val heart = remember { PathParser().parsePathString(HEART).toPath() }
                    Canvas(Modifier.size(27.dp)) {
                        scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) { drawPath(heart, accent) }
                    }
                }
                T(str(R.string.support), type(18.0, FontWeight.Bold), colors.text, Modifier.padding(top = 12.dp), align = TextAlign.Center)
                T(str(R.string.support_text), type(14.0, line = 1.5), colors.muted, Modifier.padding(top = 8.dp), align = TextAlign.Center)
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Give("PayPal", Modifier.weight(1f)) { onLink(SupportLinks.PAYPAL) }
                    Give("Ko-fi", Modifier.weight(1f)) { onLink(SupportLinks.KOFI) }
                }
            }
        }
    }
}

@Composable
private fun Give(name: String, modifier: Modifier, onClick: () -> Unit) {
    // Come in Voltly: se il bianco sull'accento si legge poco (sotto 4,5:1), il testo prende il colore dello sfondo.
    val ink = if (colors.sport) colors.ink else if (1.05f / (colors.accent.luminance() + 0.05f) >= 4.5f) Color.White else colors.bg
    Box(
        modifier.press(onClick = onClick).heightIn(min = 52.dp).background(colors.fill, RoundedCornerShape(26.dp)).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) { T(name, type(16.0, FontWeight.Bold), ink, align = TextAlign.Center, maxLines = 1) }
}
