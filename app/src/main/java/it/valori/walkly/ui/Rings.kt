package it.valori.walkly.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Un cerchio: [fraction] è null se il dato manca, e allora resta solo la traccia. */
class Ring(val kind: RingKind, val label: String, val value: String, val note: String, val fraction: Float?, val onClick: (() -> Unit)? = null)

/** I cerchi del giorno, uno dentro l'altro, con i valori accanto. Il primo è quello esterno: vanno nell'ordine di [RingKind]. */
@Composable
fun Rings(rings: List<Ring>) {
    val filled = rings.map { r ->
        animateFloatAsState((r.fraction ?: 0f).coerceIn(0f, 1f), tween(400, easing = CssEase), label = r.label)
    }
    val night = colors.bg.luminance() < 0.5f
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(152.dp)) {
            val fractions = filled.map { it.value }
            drawIntoCanvas { RingArt.draw(it.nativeCanvas, size.width, fractions, night) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (r in rings) Column(
                (if (r.onClick != null) Modifier.press(0.55f, onClick = r.onClick) else Modifier).semantics(mergeDescendants = true) {},
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Canvas(Modifier.size(15.dp)) {
                        scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) { drawPath(r.kind.icon.asComposePath(), Color(r.kind.color)) }
                    }
                    T(r.label, type(13.0, FontWeight.SemiBold), colors.label)
                }
                T(r.value, type(21.0, FontWeight.Bold), colors.text, maxLines = 1)
                T(r.note, type(12.5), colors.muted)
            }
        }
    }
}
