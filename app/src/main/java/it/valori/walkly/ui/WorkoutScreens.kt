package it.valori.walkly.ui

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import it.valori.walkly.Format
import it.valori.walkly.R
import it.valori.walkly.watch.Field
import it.valori.walkly.watch.TrackPoint
import it.valori.walkly.watch.WatchState
import it.valori.walkly.watch.WatchStatus
import it.valori.walkly.watch.Workout
import kotlin.math.ceil
import kotlin.math.floor

/** Il nome dello sport; un codice sconosciuto resta un generico allenamento. */
fun sportName(c: Context, type: Int): String {
    val key = "$type|"
    return c.resources.getStringArray(R.array.sports).firstOrNull { it.startsWith(key) }?.substring(key.length) ?: c.getString(R.string.workout)
}

/** Gli allenamenti in elenco; toccandone uno si aprono i dettagli. */
@Composable
private fun WorkoutList(workouts: List<Workout>, onOpen: (Workout) -> Unit) {
    val c = LocalText.current
    ListCard {
        workouts.forEachIndexed { i, w ->
            val value = listOfNotNull(w.meters?.let { Format.distance(c, it) }, w[Field.ACTIVE]?.let { Format.clock(it) }).joinToString("\n")
            ListRow(sportName(c, w.type) + "\n" + Format.stamp(c, w.start * 1000), "$value ›".trim(), i == 0) { onOpen(w) }
        }
    }
}

/** La scheda Allenamenti: quello in corso o il pulsante per avviarne uno, poi tutti gli altri. */
@Composable
fun WorkoutsScreen(watch: WatchState?, workouts: List<Workout>, onOpen: (Workout) -> Unit, onStart: () -> Unit, onSport: (Int) -> Unit, onWatch: () -> Unit) {
    val ready = watch?.status == WatchStatus.READY
    if (watch == null) Reminder(str(R.string.connect_prompt), str(R.string.connect), onClick = onWatch)
    val sport = watch?.sport
    if (sport != null) LiveSportCard(sport, ready, onSport)
    else if (ready) {
        Btn(str(R.string.sport_start), onClick = onStart)
        Spacer(Modifier.height(14.dp))
    }
    if (workouts.isEmpty()) PadCard { Note(str(R.string.workouts_none)) } else WorkoutList(workouts, onOpen)
}

/** Dettagli di un allenamento: solo i dati che l'orologio ha misurato. */
@Composable
fun WorkoutScreen(w: Workout, beats: List<Pair<Long, Int>>, track: List<TrackPoint>) {
    val c = LocalText.current
    fun number(v: Double, unit: String = "", decimals: Int = 0) = Format.number(c, v, decimals) + unit
    val cycling = w.type in Workout.CYCLING
    val swimming = w.type in Workout.SWIMMING

    if (track.size > 1) RouteMap(track)

    PadCard {
        T(Format.stamp(c, w.start * 1000) + (w.end?.let { " – " + Format.stamp(c, it * 1000).takeLast(5) } ?: ""), type(15.0, FontWeight.SemiBold), colors.text)
        if (w.values.isEmpty()) Note(str(R.string.workout_unknown), Modifier.padding(top = 8.dp))
    }

    val tiles = listOfNotNull(
        w[Field.ACTIVE]?.let { R.string.duration to Format.clock(it) },
        w.meters?.let { R.string.distance to Format.distance(c, it) },
        w[Field.KCAL]?.let { R.string.active_calories to number(it, " kcal") },
        w[Field.BPM]?.let { R.string.heart_avg to number(it, " bpm") },
        if (cycling) w.speed?.let { R.string.speed_avg to Format.speed(c, it) }
        else w.pace?.let { R.string.pace_avg to if (swimming) Format.swimPace(it) else Format.pace(c, it) },
        w[Field.STEPS]?.let { R.string.steps to Format.steps(c, it) },
    )
    val paired = tiles.size / 2 * 2
    for (i in 0 until paired step 2) TilePair(if (i + 2 < paired) 12.dp else 14.dp, { Tile(str(tiles[i].first), tiles[i].second, null, it) }, { Tile(str(tiles[i + 1].first), tiles[i + 1].second, null, it) })

    val rows = tiles.drop(paired) + listOfNotNull(
        w[Field.KCAL_TOTAL]?.let { R.string.kcal_total to number(it, " kcal") },
        w[Field.BPM_MAX]?.let { R.string.heart_max to number(it, " bpm") },
        w[Field.BPM_MIN]?.let { R.string.heart_min to number(it, " bpm") },
        if (cycling) null else w[Field.PACE_BEST]?.let { R.string.pace_best to if (swimming) Format.swimPace(it) else Format.pace(c, it) },
        w[Field.SPEED_MAX]?.let { R.string.speed_max to Format.speed(c, it) },
        w[Field.CADENCE]?.let { R.string.cadence_avg to number(it, str(R.string.per_minute)) },
        w[Field.CADENCE_MAX]?.let { R.string.cadence_max to number(it, str(R.string.per_minute)) },
        w[Field.GAIN]?.let { R.string.climb to Format.height(c, it) },
        w[Field.LOSS]?.let { R.string.descent to Format.height(c, it) },
        w[Field.TOP]?.let { R.string.altitude_max to Format.height(c, it) },
        w[Field.STROKES]?.let { R.string.strokes to number(it) },
        w[Field.STROKE_RATE]?.let { R.string.stroke_rate to number(it, str(R.string.per_minute)) },
        w[Field.LAPS]?.let { R.string.laps to number(it) },
        w[Field.POOL]?.let { R.string.pool to number(it, " m") },
        w[Field.SWOLF]?.let { R.string.swolf to number(it) },
        w[Field.JUMPS]?.let { R.string.jumps to number(it) },
        w[Field.JUMP_RATE]?.let { R.string.jump_rate to number(it, str(R.string.per_minute)) },
        w[Field.AEROBIC]?.let { R.string.effect_aerobic to number(it, "", 1) },
        w[Field.ANAEROBIC]?.let { R.string.effect_anaerobic to number(it, "", 1) },
        w[Field.LOAD]?.let { R.string.training_load to number(it) },
        w[Field.VO2]?.let { R.string.vo2max to number(it) },
        w[Field.RECOVERY]?.let { R.string.recovery to number(it, " h") },
    )

    if (beats.size > 1) {
        Heading(str(R.string.heart))
        PadCard { Beats(beats) }
    }
    w.zones?.let { zones ->
        Heading(str(R.string.zones))
        PadCard { Zones(zones) }
    }
    if (rows.isNotEmpty()) {
        Heading(str(R.string.other_data))
        ListCard { rows.forEachIndexed { i, (label, value) -> ListRow(str(label), value, i == 0) } }
    }
}

/** Il tempo passato in ogni zona del battito, dalla più intensa. */
@Composable
private fun Zones(seconds: List<Double>) {
    val tints = listOf(colors.muted, colors.accent, colors.ok, colors.warm, colors.low)
    val names = listOf(R.string.zone1, R.string.zone2, R.string.zone3, R.string.zone4, R.string.zone5)
    val total = seconds.sum()
    for (i in 4 downTo 0) {
        val share = seconds[i] / total
        Row(Modifier.padding(top = if (i == 4) 0.dp else 16.dp, bottom = 6.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            T(str(names[i]), type(14.0), colors.label, Modifier.weight(1f))
            T(Format.clock(seconds[i]) + " · " + Format.goalPercent(seconds[i], total.toInt()) + "%", type(14.0, FontWeight.SemiBold), colors.text)
        }
        Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(colors.track)) {
            if (share > 0) Box(Modifier.fillMaxWidth(share.toFloat()).fillMaxHeight().background(tints[i], RoundedCornerShape(5.dp)))
        }
    }
}

/** Il battito nel tempo, con lo stile del grafico dei 7 giorni. */
@Composable
private fun Beats(beats: List<Pair<Long, Int>>) {
    val palette = colors
    val measurer = rememberTextMeasurer()
    val c = LocalText.current
    val low = floor((beats.minOf { it.second } - 1) / 10.0) * 10
    val high = maxOf(ceil((beats.maxOf { it.second } + 1) / 10.0) * 10, low + 20)
    val first = beats.first().first
    val span = (beats.last().first - first).toFloat()
    val spoken = str(R.string.heart) + ": ${beats.minOf { it.second }}–${beats.maxOf { it.second }} bpm"
    Canvas(Modifier.fillMaxWidth().aspectRatio(340f / 176f).semantics { contentDescription = spoken }) {
        val u = size.width / 340f
        val left = 30f * u
        val right = size.width - 8f * u
        val top = 8f * u
        val base = size.height - 22f * u
        fun y(v: Double) = (top + (1 - (v - low) / (high - low)) * (base - top)).toFloat()
        fun x(at: Long) = left + (at - first) / span * (right - left)
        val small = type(10.5).copy(color = palette.muted)
        for (v in listOf(low, (low + high) / 2, high)) {
            drawLine(palette.line, Offset(left, y(v)), Offset(right, y(v)), 1.dp.toPx())
            val label = measurer.measure(Format.number(c, v), small)
            drawText(label, topLeft = Offset(left - 6 * u - label.size.width, y(v) - label.size.height / 2f))
        }
        for ((i, at) in listOf(first, first + span.toLong() / 2, beats.last().first).withIndex()) {
            val label = measurer.measure(Format.stamp(c, at * 1000).takeLast(5), small)
            drawText(label, topLeft = Offset(x(at) - label.size.width * i / 2f, size.height - label.size.height))
        }
        val path = Path()
        var last = 0L
        for ((at, bpm) in beats) {
            // Dove l'orologio non ha misurato per più di due minuti la linea si interrompe.
            if (last == 0L || at - last > 150) path.moveTo(x(at), y(bpm.toDouble())) else path.lineTo(x(at), y(bpm.toDouble()))
            last = at
        }
        drawPath(path, palette.heart, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
