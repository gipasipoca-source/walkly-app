package it.valori.walkly.ui

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.valori.walkly.Format
import it.valori.walkly.Metric
import it.valori.walkly.R
import it.valori.walkly.watch.Stage
import it.valori.walkly.watch.Today
import java.time.ZoneId
import kotlin.math.abs

/** Un punto della linea: quando, e quanto (null = da qui non c'è una misura). */
private class Spot(val at: Long, val value: Double?)

private fun stageName(c: Context, v: Double): String = c.getString(
    when (Stage.entries[v.toInt()]) {
        Stage.DEEP -> R.string.stage_deep
        Stage.LIGHT -> R.string.stage_light
        Stage.REM -> R.string.stage_rem
        Stage.AWAKE -> R.string.stage_awake
    }
)

/** La giornata in corso, ora per ora; per il sonno la notte scorsa, con le sue fasi. Dove manca una misura la linea si interrompe. */
@Composable
fun DayChart(today: Today?, series: Series, steps: Metric?, sleep: Metric?, fromPhone: Double = 0.0) {
    val c = LocalText.current
    val palette = colors
    val measurer = rememberTextMeasurer()
    val asleep = series == Series.SLEEP
    val zone = ZoneId.systemDefault()
    var picked by remember(series, today?.date) { mutableStateOf<Long?>(null) }
    fun hour(at: Long) = Format.stamp(c, at * 1000).takeLast(5)

    val spots = remember(today, series) {
        when (series) {
            Series.STEPS -> today?.steps.orEmpty().map { Spot(it.first, it.second.toDouble()) }
            Series.HEART -> today?.heart.orEmpty().map { Spot(it.first, it.second.toDouble()) }
            Series.STRESS -> today?.stress.orEmpty().map { Spot(it.first, it.second.toDouble()) }
            Series.SLEEP -> today?.stages.orEmpty().map { Spot(it.first, it.second?.ordinal?.toDouble()) }
        }
    }
    val known = spots.filter { it.value != null }
    val night = today?.night
    // Di un giorno passato può mancare il dettaglio anche se il totale c'è.
    val past = today != null && today.date != java.time.LocalDate.now()
    val slept = sleep?.takeIf { it.ok }?.value
    if (known.isEmpty()) {
        val why = when {
            past && today?.sleep?.estimated != true -> str(R.string.diary_no_detail)
            !asleep -> str(R.string.no_data_today)
            slept == null -> str(R.string.no_night)
            today?.sleep?.estimated == true && night != null ->
                Format.duration(slept) + " · " + str(R.string.estimate) + "\n" +
                    (if (today.sleep.parts.isEmpty()) str(R.string.day_range, hour(night.first), hour(night.last)) + "\n" else "") + "\n" + str(R.string.sleep_guess)
            else -> Format.duration(slept) + "\n" + str(R.string.no_stages)
        }
        T(why, type(13.0, line = 1.5), palette.muted, Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 14.dp), align = TextAlign.Center)
        // Senza le fasi restano battito, ossigeno e orario.
        if (asleep) today?.sleep?.let { SleepDetails(it) }
        return
    }

    fun text(v: Double): String = when (series) {
        Series.STEPS -> c.getString(R.string.n_steps, Format.steps(c, v))
        Series.SLEEP -> stageName(c, v)
        Series.HEART -> Format.number(c, v) + " bpm"
        Series.STRESS -> stressText(c, v)
    }

    val from = if (asleep) minOf(night!!.first, spots.first().at) else today!!.date.atStartOfDay(zone).toEpochSecond()
    val to = if (asleep) maxOf(night!!.last, spots.last().at) else today!!.date.plusDays(1).atStartOfDay(zone).toEpochSecond()
    // Una fase vale fino alla successiva; una misura vale per il momento in cui è stata fatta.
    val chosen = picked?.let { p -> if (asleep) spots.lastOrNull { it.at <= p } ?: spots.first() else known.minBy { abs(it.at - p) } }
    val average = known.mapNotNull { it.value }.average()
    val main: String
    val note: String
    if (chosen != null) {
        main = chosen.value?.let { text(it) } ?: str(R.string.nd)
        note = " · " + hour(chosen.at)
    } else if (asleep) {
        main = slept?.let { Format.duration(it) } ?: str(R.string.nd)
        note = " · " + str(R.string.day_range, hour(night!!.first), hour(night.last))
    } else {
        // Il contatore in tempo reale può essere più avanti dello storico.
        val live = steps?.takeIf { series == Series.STEPS && it.ok }?.value
        main = text(maxOf(live ?: 0.0, known.last().value!!))
        note = when (series) {
            Series.HEART -> " · " + hour(known.last().at) + "\n" + str(R.string.avg_bpm, Format.number(c, average))
            Series.STRESS -> " · " + hour(known.last().at) + "\n" + str(R.string.avg_sleep, Format.number(c, average))
            else -> " · " + Format.dayLong(c, today!!.date) + if (fromPhone >= 1) "\n" + str(R.string.from_phone, Format.steps(c, fromPhone)) else ""
        }
    }
    BasicText(
        buildAnnotatedString {
            append(main)
            withStyle(SpanStyle(color = palette.muted, fontWeight = FontWeight.Medium, fontSize = 13.sp)) { append(note) }
        },
        Modifier.padding(bottom = 6.dp).heightIn(min = 40.dp), type(15.0, FontWeight.SemiBold).copy(color = palette.text),
    )

    val (low, high) = if (asleep) 0.0 to Stage.entries.lastIndex.toDouble() else scale(series, known.mapNotNull { it.value })
    val left = if (asleep) 56f else 38f
    val right = 12f
    // Oltre questo silenzio fra due misure non si traccia una linea: non si sa cosa è successo in mezzo.
    val silence = if (series == Series.STRESS) 90 * 60L else 45 * 60L
    val spoken = "$main$note"
    Canvas(
        Modifier.fillMaxWidth().aspectRatio(340f / 176f)
            .semantics { contentDescription = spoken }
            .pointerInput(today, series) {
                awaitEachGesture {
                    fun at(x: Float): Long {
                        val f = (x / (size.width / 340f) - left) / (340f - left - right)
                        return from + (f.coerceIn(0f, 1f) * (to - from)).toLong()
                    }
                    val down = awaitFirstDown()
                    picked = at(down.position.x)
                    val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    if (drag != null) {
                        picked = at(drag.position.x)
                        horizontalDrag(drag.id) {
                            it.consume()
                            picked = at(it.position.x)
                        }
                        picked = null
                    }
                }
            },
    ) {
        val u = size.width / 340f
        val top = 8f * u
        val base = size.height - 22f * u
        fun x(at: Long) = (left + (at - from).toFloat() / (to - from) * (340f - left - right)) * u
        fun y(v: Double) = (top + (1 - (v - low) / (high - low)) * (base - top)).toFloat()
        val small = type(10.5).copy(color = palette.muted)

        for (v in if (asleep) listOf(0.0, 1.0, 2.0, 3.0) else listOf(low, (low + high) / 2, high)) {
            drawLine(palette.line, Offset(left * u, y(v)), Offset(size.width - right * u, y(v)), 1.dp.toPx())
            val label = measurer.measure(if (asleep) stageName(c, v) else axis(c, series, v), small)
            drawText(label, topLeft = Offset((left - 6) * u - label.size.width, y(v) - label.size.height / 2f))
        }
        for (i in 0..4) {
            val at = from + (to - from) * i / 4
            drawLine(palette.line, Offset(x(at), top), Offset(x(at), base), 1.dp.toPx())
            val label = measurer.measure(if (!asleep && i == 4) "24:00" else hour(at), small)
            val tx = (x(at) - label.size.width / 2f).coerceAtMost(size.width - label.size.width)
            drawText(label, topLeft = Offset(tx, size.height - label.size.height))
        }

        val path = Path()
        var last: Spot? = null
        spots.forEachIndexed { i, s ->
            val v = s.value
            val before = last
            if (v == null) {
                last = null
                return@forEachIndexed
            }
            if (asleep) {
                val end = spots.getOrNull(i + 1)?.at ?: to
                if (before == null) path.moveTo(x(s.at), y(v)) else path.lineTo(x(s.at), y(v))
                path.lineTo(x(end), y(v))
            } else if (series == Series.STEPS) {
                // Il totale resta fermo finché non si cammina di nuovo.
                if (before == null) path.moveTo(x(s.at), y(v)) else {
                    if (s.at - before.at > 60) path.lineTo(x(s.at - 60), y(before.value!!))
                    path.lineTo(x(s.at), y(v))
                }
            } else {
                val joined = before != null && s.at - before.at <= silence
                if (joined) path.lineTo(x(s.at), y(v)) else path.moveTo(x(s.at), y(v))
                val next = spots.getOrNull(i + 1)
                if (!joined && (next == null || next.at - s.at > silence)) drawCircle(tint(palette, series, v), 2.5.dp.toPx(), Offset(x(s.at), y(v)))
            }
            last = s
        }
        drawPath(path, ink(palette, series, y(100.0), y(0.0)), style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

        chosen?.let { s ->
            val px = if (asleep) x(picked!!) else x(s.at)
            val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
            drawLine(palette.muted, Offset(px, top), Offset(px, base), 1.dp.toPx(), pathEffect = dash)
            s.value?.let {
                drawCircle(palette.card, 6.25.dp.toPx(), Offset(px, y(it)))
                drawCircle(tint(palette, series, it), 3.75.dp.toPx(), Offset(px, y(it)))
            }
        }
    }
    if (series == Series.STRESS) StressLegend()
    if (asleep) today?.sleep?.let { SleepDetails(it) }
}
