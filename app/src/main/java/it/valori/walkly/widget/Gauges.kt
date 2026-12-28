package it.valori.walkly.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.SweepGradient
import android.graphics.Typeface

/** Gli archi del widget piccolo, con le misure di Voltly: passi a sinistra, cuore a destra. */
object Gauges {
    private const val CELL = 300f
    private const val STROKE = 34f

    /** Fondo scala dell'arco del cuore, in battiti al minuto. */
    private const val BPM_FULL = 200f

    fun render(steps: Double?, goal: Int, stepsText: String, bpm: Double?, night: Boolean, dual: Boolean, white: Boolean): Bitmap {
        val bmp = Bitmap.createBitmap((if (dual) CELL * 2 else CELL).toInt(), CELL.toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val ink = if (white) WidgetInk.WHITE else if (night) 0xFFFAFAFF.toInt() else 0xFF0B0B0D.toInt()
        val track = if (night || white) 0x40FFFFFF else 0x24000000
        gauge(c, 0f, ink, track, ((steps ?: 0.0) / goal).toFloat(), 0xFF8BE05A.toInt(), 0xFF1FC85A.toInt(), stepsText, false)
        if (dual) {
            gauge(
                c, CELL, ink, track, ((bpm ?: 0.0) / BPM_FULL).toFloat(), 0xFF7FD4FF.toInt(), 0xFF2F8CF0.toInt(),
                if (bpm == null) "–" else Math.round(bpm).toString(), true,
            )
        }
        return bmp
    }

    /** Arco di 270° aperto in basso, con icona al centro e numero sotto. */
    private fun gauge(c: Canvas, left: Float, ink: Int, track: Int, frac: Float, c1: Int, c2: Int, text: String, heart: Boolean) {
        val cx = left + CELL / 2
        val cy = CELL * 0.47f
        val r = CELL / 2 - STROKE / 2 - 14
        val oval = RectF(cx - r, cy - r, cx + r, cy + r)
        val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = STROKE
            strokeCap = Paint.Cap.ROUND
            color = track
        }
        c.drawArc(oval, 135f, 270f, false, arc)
        val sweep = 270f * frac.coerceIn(0f, 1f)
        if (sweep > 0f) {
            val g = SweepGradient(cx, cy, intArrayOf(c1, c1, c2, c2), floatArrayOf(0f, 0.025f, 0.775f, 1f))
            g.setLocalMatrix(Matrix().apply { setRotate(126f, cx, cy) })
            arc.color = 0xFF000000.toInt()
            arc.shader = g
            c.drawArc(oval, 135f, maxOf(sweep, 1f), false, arc)
        }

        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink }
        if (heart) heart(c, cx, cy - 14, 84f, fill) else foot(c, cx, cy - 14, 84f, fill)

        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textAlign = Paint.Align.CENTER
            textSize = 66f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        // I passi hanno più cifre della batteria: il testo si restringe quanto basta per stare nell'apertura dell'arco.
        val max = 136f
        val w = t.measureText(text)
        if (w > max) t.textSize = 66f * max / w
        c.drawText(text, cx, cy + r * 0.72f + 24, t)
    }

    /** Due impronte sfalsate, ognuna con pianta e tallone. */
    private fun foot(c: Canvas, cx: Float, cy: Float, h: Float, p: Paint) {
        val one = h * 0.78f
        for ((x, top) in listOf(cx - h * 0.25f to cy - h / 2, cx + h * 0.25f to cy - h / 2 + h * 0.22f)) {
            val w = one * 0.48f
            c.drawRoundRect(RectF(x - w / 2, top, x + w / 2, top + one * 0.62f), w * 0.5f, w * 0.5f, p)
            c.drawRoundRect(RectF(x - w * 0.36f, top + one * 0.71f, x + w * 0.36f, top + one), w * 0.3f, w * 0.3f, p)
        }
    }

    private fun heart(c: Canvas, cx: Float, cy: Float, h: Float, p: Paint) {
        val u = h / 24f
        val x = cx - 12 * u
        val y = cy - 12 * u
        val path = Path()
        path.moveTo(x + 12 * u, y + 21.5f * u)
        path.cubicTo(x + 5 * u, y + 16 * u, x + 1.5f * u, y + 12.5f * u, x + 1.5f * u, y + 8 * u)
        path.cubicTo(x + 1.5f * u, y + 1.5f * u, x + 9 * u, y + 0.5f * u, x + 12 * u, y + 6 * u)
        path.cubicTo(x + 15 * u, y + 0.5f * u, x + 22.5f * u, y + 1.5f * u, x + 22.5f * u, y + 8 * u)
        path.cubicTo(x + 22.5f * u, y + 12.5f * u, x + 19 * u, y + 16 * u, x + 12 * u, y + 21.5f * u)
        path.close()
        c.drawPath(path, p)
    }
}
