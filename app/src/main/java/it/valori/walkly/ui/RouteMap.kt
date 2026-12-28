package it.valori.walkly.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import it.valori.walkly.MapFrame
import it.valori.walkly.MapTiles
import it.valori.walkly.R
import it.valori.walkly.Tile
import it.valori.walkly.watch.TrackPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.roundToInt

/** La mappa chiara diventa scura: colori invertiti, con le tinte riportate al loro posto e un po' meno contrasto. */
private val NIGHT = ColorMatrix(
    floatArrayOf(
        0.488f, -1.216f, -0.122f, 0f, 250f,
        -0.362f, -0.366f, -0.122f, 0f, 250f,
        -0.362f, -1.216f, 0.728f, 0f, 250f,
        0f, 0f, 0f, 1f, 0f,
    )
)

/** Il percorso sulla mappa, con il nord in alto: verde la partenza, rosso l'arrivo. Senza rete resta la sua forma. */
@Composable
fun RouteMap(track: List<TrackPoint>) {
    val palette = colors
    val app = LocalContext.current.applicationContext
    val context = LocalContext.current
    val spoken = str(R.string.route)
    PadCard {
        val shape = RoundedCornerShape(20.dp)
        var failed by remember(track) { mutableStateOf(false) }
        BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1.1f).clip(shape).background(palette.track)) {
            val density = LocalDensity.current
            val frame = remember(track, maxWidth) {
                with(density) { MapFrame(track.map { it.lat to it.lon }, maxWidth.toPx(), maxHeight.toPx(), 28.dp.toPx(), 256.dp.toPx()) }
            }
            val pictures = remember(frame) { mutableStateMapOf<Tile, ImageBitmap>() }
            LaunchedEffect(frame) {
                // Al massimo due alla volta: il servizio è gratuito e tenuto da volontari.
                val turns = Semaphore(2)
                coroutineScope {
                    for ((tile) in frame.tiles) launch {
                        val picture = turns.withPermit { withContext(Dispatchers.IO) { MapTiles.load(app, tile) } }
                        if (picture != null) pictures[tile] = picture.asImageBitmap()
                    }
                }
                failed = pictures.size < frame.tiles.size
            }
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = spoken }) {
                val filter = if (palette.night) ColorFilter.colorMatrix(NIGHT) else null
                val side = ceil(frame.side).toInt()
                for ((tile, x, y) in frame.tiles) pictures[tile]?.let {
                    drawImage(it, dstOffset = IntOffset(x.roundToInt(), y.roundToInt()), dstSize = IntSize(side, side), colorFilter = filter, filterQuality = FilterQuality.Medium)
                }
                fun at(i: Int) = frame.spot(i).let { (x, y) -> Offset(x, y) }
                val path = Path()
                for (i in track.indices) at(i).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) }
                drawPath(path, Color.White, style = Stroke(7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(path, Color(0xFF0A6CFF), style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                for ((i, tint) in listOf(0 to palette.ok, track.lastIndex to palette.low)) {
                    drawCircle(Color.White, 8.dp.toPx(), at(i))
                    drawCircle(tint, 5.5.dp.toPx(), at(i))
                }
            }
            // Chi ha fatto la mappa va sempre indicato, sopra alla mappa.
            Box(
                Modifier.align(Alignment.BottomEnd).background(palette.card.copy(alpha = 0.85f), RoundedCornerShape(topStart = 10.dp))
                    .press { try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/copyright"))) } catch (e: Exception) { /* Nessun browser. */ } }
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) { T("© OpenStreetMap contributors", type(10.5), palette.label) }
        }
        if (failed) Note(str(R.string.map_failed), Modifier.padding(top = 12.dp))
        Note(str(R.string.route_note), Modifier.padding(top = 12.dp))
    }
}
