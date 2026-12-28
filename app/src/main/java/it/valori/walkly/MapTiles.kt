package it.valori.walkly

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.tan

/** Un quadrato di mappa: ingrandimento, colonna e riga. */
data class Tile(val z: Int, val x: Int, val y: Int)

/**
 * Il riquadro di mappa che contiene tutto il percorso. Le posizioni sul mondo vanno da 0 a 1 (proiezione di Mercatore),
 * [side] è il lato di un quadrato nella stessa misura di [width] e [height].
 */
class MapFrame(points: List<Pair<Double, Double>>, val width: Float, val height: Float, pad: Float, target: Float) {
    private val xs = points.map { (_, lon) -> (lon + 180) / 360 }
    private val ys = points.map { (lat, _) ->
        val r = Math.toRadians(lat.coerceIn(-85.0, 85.0))
        (1 - ln(tan(r / 2 + PI / 4)) / PI) / 2
    }
    private val midX = (xs.min() + xs.max()) / 2
    private val midY = (ys.min() + ys.max()) / 2

    /** Quanto è largo tutto il mondo: quanto basta a farci stare il percorso, senza avvicinarsi troppo a uno molto corto. */
    private val world = min(
        min((width - 2 * pad) / max(xs.max() - xs.min(), 1e-12), (height - 2 * pad) / max(ys.max() - ys.min(), 1e-12)),
        target * 2.0.pow(CLOSEST),
    )
    private val zoom = ceil(log2(world / target) - 1e-9).toInt().coerceIn(0, CLOSEST)
    val side: Float = (world / 2.0.pow(zoom)).toFloat()

    fun spot(i: Int): Pair<Float, Float> = across(xs[i]) to down(ys[i])

    private fun across(x: Double) = (width / 2 + (x - midX) * world).toFloat()
    private fun down(y: Double) = (height / 2 + (y - midY) * world).toFloat()

    /** I quadrati che coprono il riquadro, con il loro angolo in alto a sinistra. */
    val tiles: List<Triple<Tile, Float, Float>> = run {
        val n = 1 shl zoom
        fun range(mid: Double, size: Float) =
            floor((mid - size / 2 / world) * n).toInt().coerceAtLeast(0)..floor((mid + size / 2 / world) * n).toInt().coerceAtMost(n - 1)
        range(midY, height).flatMap { y -> range(midX, width).map { x -> Triple(Tile(zoom, x, y), across(x.toDouble() / n), down(y.toDouble() / n)) } }
    }

    private companion object {
        const val CLOSEST = 17
    }
}

/**
 * I quadrati di mappa di OpenStreetMap, chiesti solo quando si apre un allenamento con un percorso.
 * Le sue regole: un nome proprio per l'app, copie tenute sul telefono almeno 7 giorni, nessuno scaricamento in anticipo.
 */
object MapTiles {
    private const val WEEK = 7 * 24 * 3_600_000L

    /** Il quadrato, dal telefono se c'è e non è vecchio, altrimenti dalla rete; senza rete vale anche una copia vecchia. */
    fun load(c: Context, t: Tile): Bitmap? {
        val dir = File(c.cacheDir, "map").apply { mkdirs() }
        val file = File(dir, "${t.z}_${t.x}_${t.y}.png")
        // La data del file è il giorno in cui la copia scade.
        if (!file.isFile || file.lastModified() < System.currentTimeMillis()) try {
            fetch(t, file, File(dir, file.name + ".tag"))
        } catch (e: IOException) {
            // Senza rete: resta la copia che c'è, o un quadrato vuoto.
        }
        return if (file.isFile) BitmapFactory.decodeFile(file.path) else null
    }

    private fun fetch(t: Tile, file: File, tag: File) {
        val http = URL("https://tile.openstreetmap.org/${t.z}/${t.x}/${t.y}.png").openConnection() as HttpURLConnection
        try {
            http.connectTimeout = 10_000
            http.readTimeout = 10_000
            http.setRequestProperty("User-Agent", "Walkly/${BuildConfig.VERSION_NAME} (+${BuildConfig.SOURCE})")
            if (file.isFile && tag.isFile) http.setRequestProperty("If-None-Match", tag.readText())
            when (http.responseCode) {
                200 -> {
                    val draft = File(file.path + ".tmp")
                    http.inputStream.use { from -> draft.outputStream().use { from.copyTo(it) } }
                    draft.renameTo(file)
                    http.getHeaderField("ETag")?.let { tag.writeText(it) } ?: tag.delete()
                }
                304 -> Unit
                else -> throw IOException("HTTP " + http.responseCode)
            }
            val age = Regex("max-age=(\\d+)").find(http.getHeaderField("Cache-Control").orEmpty())?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            file.setLastModified(System.currentTimeMillis() + max(age * 1000, WEEK))
        } finally {
            http.disconnect()
        }
    }
}
