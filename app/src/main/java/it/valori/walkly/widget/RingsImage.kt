package it.valori.walkly.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

/** I tre cerchi di Passi disegnati per il widget, con le stesse proporzioni e gli stessi colori della pagina (ui/Rings.kt). */
object RingsImage {
    /** Dall'esterno: passi, calorie, attività, come nei temi chiaro e scuro dell'app. */
    private val LIGHT = intArrayOf(0xFF179A58.toInt(), 0xFFE8730C.toInt(), 0xFF0A6CFF.toInt())
    private val DARK = intArrayOf(0xFF3DDC84.toInt(), 0xFFFF9F3D.toInt(), 0xFF3E91FF.toInt())

    /** Una frazione null è un dato che manca: resta solo la traccia. */
    fun render(context: Context, fractions: List<Float?>, night: Boolean): Bitmap {
        val dp = context.resources.displayMetrics.density
        val size = (148 * dp).toInt()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val line = 15 * dp
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = line
        }
        fractions.forEachIndexed { i, f ->
            val inset = line / 2 + i * (line + 4 * dp)
            val box = RectF(inset, inset, size - inset, size - inset)
            p.color = (if (night) DARK else LIGHT)[i]
            p.alpha = 51
            p.strokeCap = Paint.Cap.BUTT
            c.drawArc(box, 0f, 360f, false, p)
            if (f != null && f > 0f) {
                p.alpha = 255
                p.strokeCap = Paint.Cap.ROUND
                c.drawArc(box, -90f, 360f * f.coerceAtMost(1f), false, p)
            }
        }
        return bmp
    }
}
