package it.valori.walkly.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.math.sqrt

/** I tre cerchi del giorno, dall'esterno. I colori sono gli stessi nel tema chiaro e in quello scuro. */
enum class RingKind(val color: Int, icon: String) {
    CALORIES(
        0xFFF1592A.toInt(),
        "M13.2,1.6C13.6,5.2 11.8,7.1 10,9.1C9.5,8.6 9.1,7.8 9,6.9C6.3,9.1 4.5,12 4.5,14.9C4.5,19.2 7.9,22.5 12,22.5C16.1,22.5 19.5,19.2 19.5,14.9C19.5,9.6 16.6,5 13.2,1.6Z" +
            "M12,20C10.2,20 8.8,18.6 8.8,16.8C8.8,15.1 10.1,13.8 12,11.8C13.9,13.8 15.2,15.1 15.2,16.8C15.2,18.6 13.8,20 12,20Z",
    ),
    STEPS(
        0xFF7FD13B.toInt(),
        "M1.8 9C1.8 7.6 3.3 6.8 4.4 7.6C5.7 8.5 7.2 8.2 8.2 7.1L9.6 5.6C10.2 5 11.2 5 11.8 5.6L16.2 10.6C17 11.4 18 11.9 19.1 12.1C21.2 12.5 22.4 13.8 22.4 15.4H1.8Z" +
            "M1.8 17H22.4C22.1 18.5 21.1 19.2 19.8 19.2H4.8C3.1 19.2 2 18.3 1.8 17Z",
    ),
    ACTIVITY(
        0xFF45B5E8.toInt(),
        "M12 2A10 10 0 1 1 12 22A10 10 0 1 1 12 2ZM10.7 6.4V13L15.4 15.8L16.7 13.6L13.3 11.6V6.4Z",
    );

    /** Il disegno, pieno, su una griglia 24x24. */
    val icon: Path by lazy { PathParser().parsePathString(icon).toPath().asAndroidPath().apply { fillType = Path.FillType.EVEN_ODD } }
}

/**
 * Disegna i cerchi nell'app e nel widget: tre fasce vicine, un po' allungate verso l'alto a destra, che partono in alto a
 * sinistra dalla loro icona.
 */
object RingArt {
    /** Le misure rispetto al lato: spessore di una fascia, spazio fra due fasce, quanto è allungata la forma. */
    private const val LINE = 0.110f
    private const val GAP = 0.013f
    private const val STRETCH = 0.100f

    /** Una frazione null è un dato che manca: resta solo la traccia, come per 0. */
    fun draw(c: Canvas, side: Float, fractions: List<Float?>, night: Boolean, icons: Boolean = true) {
        val line = side * LINE
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = line
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val start = FloatArray(2)
        val part = Path()
        RingKind.entries.forEachIndexed { i, kind ->
            val shape = shape(side, line / 2 + i * (line + side * GAP))
            p.color = kind.color
            p.alpha = if (night) 64 else 46
            p.strokeCap = Paint.Cap.BUTT
            c.drawPath(shape, p)

            val f = (fractions.getOrNull(i) ?: 0f).coerceIn(0f, 1f)
            val measure = PathMeasure(shape, true)
            if (f > 0f) {
                p.alpha = 255
                p.strokeCap = Paint.Cap.ROUND
                part.rewind()
                // Un punto di lunghezza zero non si disegna: il primo passo si vede comunque.
                if (f >= 1f) part.set(shape) else measure.getSegment(0f, maxOf(measure.length * f, 0.5f), part, true)
                c.drawPath(part, p)
            }
            if (!icons) return@forEachIndexed
            measure.getPosTan(0f, start, null)
            val size = line * 0.74f
            fill.color = if (f > 0f) Color.argb(185, 0, 0, 0) else kind.color
            c.save()
            c.translate(start[0] - size / 2, start[1] - size / 2)
            c.scale(size / 24, size / 24)
            c.drawPath(kind.icon, fill)
            c.restore()
        }
    }

    /** Due semicerchi uniti da due lati dritti; si parte a metà del lato in alto a sinistra, in senso orario. */
    private fun shape(side: Float, inset: Float): Path {
        val shift = side * STRETCH / 2
        val r = side / 2 - shift - inset
        val top = side / 2 + shift
        val low = side / 2 - shift
        // I centri: (top, low) in alto a destra, (low, top) in basso a sinistra.
        val k = r / sqrt(2f)
        return Path().apply {
            moveTo(side / 2 - k, side / 2 - k)
            lineTo(top - k, low - k)
            arcTo(RectF(top - r, low - r, top + r, low + r), 225f, 180f)
            lineTo(low + k, top + k)
            arcTo(RectF(low - r, top - r, low + r, top + r), 45f, 180f)
            close()
        }
    }
}
