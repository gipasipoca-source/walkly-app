package it.valori.walkly.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import it.valori.walkly.ui.RingArt

/** I tre cerchi di Passi per il widget, disegnati come nella pagina. */
object RingsImage {
    /** Una frazione null è un dato che manca: resta solo la traccia. [icons] falso dove i cerchi sono troppo piccoli. */
    fun render(context: Context, fractions: List<Float?>, night: Boolean, icons: Boolean = true): Bitmap {
        val size = (148 * context.resources.displayMetrics.density).toInt()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        RingArt.draw(Canvas(bmp), size.toFloat(), fractions, night, icons)
        return bmp
    }
}
