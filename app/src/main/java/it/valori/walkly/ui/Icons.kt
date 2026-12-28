package it.valori.walkly.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Icone a linea su griglia 24x24: tratto 2, estremità e angoli tondi, come in Voltly. */
object Icons {
    /** Due impronte (non c'è in Voltly: disegnata con lo stesso tratto). */
    const val STEPS =
        "M4.5 12.5C3.6 10.4 3 8.6 3 6.9C3 4.6 4.3 3 6.2 3C8.2 3 9.5 4.7 9.5 7C9.5 9 9 10.6 8.8 12.5Z" +
            "M4.9 15.8H8.6V16.6A1.85 1.85 0 0 1 4.9 16.6Z" +
            "M19.5 16.5C20.4 14.4 21 12.6 21 10.9C21 8.6 19.7 7 17.8 7C15.8 7 14.5 8.7 14.5 11C14.5 13 15 14.6 15.2 16.5Z" +
            "M19.1 19.8H15.4V20.6A1.85 1.85 0 0 0 19.1 20.6Z"

    /** Chi corre: disegnato con lo stesso tratto. */
    const val WORKOUTS =
        "M15.5 3a1.7 1.7 0 1 0 0.01 0Z" +
            "M13.2 9L10.6 14.2L14.2 17L12.8 21.5" +
            "M10.6 14.2L8.8 17.8H4.8" +
            "M6.6 12.4L8.9 9H13.2L15.8 12.2H19.4"

    /** L'orologio: cassa squadrata e cinturino. */
    const val WATCH =
        "M9 6.5H15A2.5 2.5 0 0 1 17.5 9V15A2.5 2.5 0 0 1 15 17.5H9A2.5 2.5 0 0 1 6.5 15V9A2.5 2.5 0 0 1 9 6.5Z" +
            "M9 6.5L9.6 2.5H14.4L15 6.5M9 17.5L9.6 21.5H14.4L15 17.5M12 9.8V12.2L13.6 13.4"

    /** La sveglia: quadrante e due campanelle. */
    const val ALARM = "M12 6A7.3 7.3 0 1 1 12 20.6A7.3 7.3 0 1 1 12 6ZM12 9.4V13.3L14.5 14.9M5.6 3.2L2.6 6M18.4 3.2L21.4 6"

    /** L'icona "Dettagli" di Voltly. */
    const val DETAILS = "M9 7h11M9 12h11M9 17h11M4 7h.01M4 12h.01M4 17h.01"
}

@Composable
fun LineIcon(path: String, color: Color, modifier: Modifier = Modifier) {
    val shape = remember(path) { PathParser().parsePathString(path).toPath() }
    Canvas(modifier.size(22.dp)) {
        scale(size.width / 24f, size.height / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(shape, color, style = Stroke(width = 2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
