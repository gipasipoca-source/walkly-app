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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Un cerchio: [fraction] è null se il dato manca, e allora resta solo la traccia. */
class Ring(val label: String, val color: Color, val value: String, val note: String, val fraction: Float?, val onClick: (() -> Unit)? = null)

/** I cerchi del giorno, uno dentro l'altro, con i valori accanto. Il primo è quello esterno. */
@Composable
fun Rings(rings: List<Ring>) {
    val filled = rings.map { r ->
        animateFloatAsState((r.fraction ?: 0f).coerceIn(0f, 1f), tween(400, easing = CssEase), label = r.label)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(148.dp)) {
            val line = 15.dp.toPx()
            val gap = 4.dp.toPx()
            rings.forEachIndexed { i, r ->
                val inset = line / 2 + i * (line + gap)
                val at = Offset(inset, inset)
                val box = Size(size.width - inset * 2, size.height - inset * 2)
                drawArc(r.color.copy(alpha = 0.2f), 0f, 360f, false, at, box, style = Stroke(line))
                val f = filled[i].value
                if (f > 0f) drawArc(r.color, -90f, 360f * f, false, at, box, style = Stroke(line, cap = StrokeCap.Round))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (r in rings) Column(
                (if (r.onClick != null) Modifier.press(0.55f, onClick = r.onClick) else Modifier).semantics(mergeDescendants = true) {},
            ) {
                T(r.label, type(13.0, FontWeight.SemiBold), r.color)
                T(r.value, type(21.0, FontWeight.Bold), colors.text, maxLines = 1)
                T(r.note, type(12.5), colors.muted)
            }
        }
    }
}
