package it.valori.walkly.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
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
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.valori.walkly.Day
import it.valori.walkly.Format
import it.valori.walkly.R
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

enum class Series {
    STEPS, SLEEP, HEART, STRESS;

    companion object {
        fun of(name: String?): Series = entries.firstOrNull { it.name == name } ?: STEPS
    }
}

internal fun Day.of(series: Series): Double? = when (series) {
    Series.STEPS -> steps
    Series.SLEEP -> sleepMin
    Series.HEART -> bpm
    Series.STRESS -> stress
}

internal fun valueText(c: android.content.Context, series: Series, v: Double): String = when (series) {
    Series.STEPS -> it.valori.walkly.Lang.s(c, R.string.n_steps, Format.steps(c, v))
    Series.SLEEP -> Format.duration(v)
    Series.HEART -> Format.number(c, v) + " bpm"
    Series.STRESS -> stressText(c, v)
}

/** Storico di più giorni con lo stile del grafico "Consumi" di Voltly. Un giorno senza dati resta vuoto, non vale 0; senza nessun dato resta il grafico vuoto. */
@Composable
fun HistoryChart(all: List<Day>, series: Series, none: String = str(R.string.no_data_week)) {
    val c = LocalText.current
    val palette = colors
    val measurer = rememberTextMeasurer()
    // Prima della prima lettura non c'è neanche l'elenco dei giorni.
    val days = all.ifEmpty { (6L downTo 0L).map { Day(LocalDate.now().minusDays(it), null, null, null) } }
    var picked by remember(series, days.size) { mutableStateOf<Int?>(null) }

    val values = days.map { it.of(series) }
    val known = values.filterNotNull()
    val tint = { v: Double -> tint(palette, series, v) }
    val empty = known.isEmpty()

    fun text(v: Double): String = valueText(c, series, v)

    // Lettura sopra il grafico: il giorno toccato, altrimenti l'ultimo giorno con un dato.
    val index = picked ?: values.indexOfLast { it != null }
    val average = if (empty) 0.0 else known.average()
    val averageText = when (series) {
        Series.STEPS -> str(R.string.avg_steps, Format.steps(c, average))
        Series.SLEEP -> str(R.string.avg_sleep, Format.duration(average))
        Series.HEART -> str(R.string.avg_bpm, Format.number(c, average))
        Series.STRESS -> str(R.string.avg_sleep, Format.number(c, average))
    }
    if (empty) NoData(none) else BasicText(buildAnnotatedString {
        append(values[index]?.let { text(it) } ?: str(R.string.nd))
        withStyle(SpanStyle(color = palette.muted, fontWeight = FontWeight.Medium, fontSize = 13.sp)) {
            append(" · " + Format.dayLong(c, days[index].date))
            if (picked == null) append("\n$averageText")
        }
    }, Modifier.padding(bottom = 6.dp).heightIn(min = 40.dp), type(15.0, FontWeight.SemiBold).copy(color = palette.text))

    val bounds = if (empty) 0.0 to 100.0 else scale(series, known)
    val low = bounds.first
    val high = bounds.second
    val spoken = days.indices.joinToString(", ") { i ->
        Format.dayLong(c, days[i].date) + " " + (values[i]?.let { text(it) } ?: c.getString(R.string.nd))
    }

    // Stesse proporzioni di Voltly: 340 x 176 con margini 30 (qui 38 per i numeri dei passi), 8, 8 e 22.
    val left = 38f
    val right = 12f
    Canvas(
        Modifier.fillMaxWidth().aspectRatio(340f / 176f)
            .semantics { contentDescription = spoken }
            .pointerInput(days, series) {
                if (!empty) awaitEachGesture {
                    fun at(x: Float): Int {
                        val u = size.width / 340f
                        val f = (x / u - left) / (340f - left - right)
                        return (f * (days.size - 1)).roundToInt().coerceIn(0, days.size - 1)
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
                    // Dopo un tocco semplice il giorno resta selezionato, così si legge anche senza tenere il dito.
                }
            },
    ) {
        val u = size.width / 340f
        val top = 8f * u
        val base = size.height - 22f * u
        fun x(i: Int) = (left + i / (days.size - 1f) * (340f - left - right)) * u
        fun y(v: Double) = (top + (1 - (v - low) / (high - low)) * (base - top)).toFloat()
        val small = type(10.5).copy(color = palette.muted)

        for (v in listOf(low, (low + high) / 2, high)) {
            drawLine(palette.line, Offset(left * u, y(v)), Offset(size.width - right * u, y(v)), 1.dp.toPx())
            // Senza dati la scala non si conosce, tranne quella dello stress: restano le righe, senza numeri.
            if (empty && series != Series.STRESS) continue
            val label = measurer.measure(axis(c, series, v), small)
            drawText(label, topLeft = Offset((left - 6) * u - label.size.width, y(v) - label.size.height / 2f))
        }
        // Con più di una settimana si scrive una data ogni tanto, partendo dall'ultima.
        val every = if (days.size <= 7) 1 else ceil(days.size / 5.0).toInt()
        for (i in days.indices.filter { (days.lastIndex - it) % every == 0 }) {
            drawLine(palette.line, Offset(x(i), top), Offset(x(i), base), 1.dp.toPx())
            val label = measurer.measure(if (every == 1) Format.dayShort(c, days[i].date) else Format.dayMonth(c, days[i].date), small)
            val tx = (x(i) - label.size.width / 2f).coerceAtMost(size.width - label.size.width)
            drawText(label, topLeft = Offset(tx, size.height - label.size.height))
        }

        val path = Path()
        var open = false
        values.forEachIndexed { i, v ->
            if (v == null) {
                open = false
            } else {
                if (open) path.lineTo(x(i), y(v)) else path.moveTo(x(i), y(v))
                open = true
                // Un giorno isolato fra due senza dati si vede come punto.
                if (values.getOrNull(i - 1) == null && values.getOrNull(i + 1) == null) {
                    drawCircle(tint(v), 2.5.dp.toPx(), Offset(x(i), y(v)))
                }
            }
        }
        drawPath(path, ink(palette, series, y(100.0), y(0.0)), style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

        picked?.let { i ->
            val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
            drawLine(palette.muted, Offset(x(i), top), Offset(x(i), base), 1.dp.toPx(), pathEffect = dash)
            values[i]?.let {
                drawCircle(palette.card, 6.25.dp.toPx(), Offset(x(i), y(it)))
                drawCircle(tint(it), 3.75.dp.toPx(), Offset(x(i), y(it)))
            }
        }
    }
    if (series == Series.STRESS) StressLegend()
}

/** Il colore di un valore: quello dello stress dipende dalla fascia. */
internal fun tint(p: Palette, series: Series, v: Double): Color = when (series) {
    Series.STEPS -> p.ok
    Series.SLEEP -> p.sleep
    Series.HEART -> p.heart
    Series.STRESS -> stressColor(p, v)
}

/** Il colore della linea. Quella dello stress cambia lungo l'altezza: [top] è dove sta il 100, [base] dove sta lo 0. */
internal fun ink(p: Palette, series: Series, top: Float, base: Float): Brush =
    if (series != Series.STRESS) SolidColor(tint(p, series, 0.0))
    else Brush.verticalGradient(
        // Un piccolo passaggio sfumato a ogni confine fra due fasce.
        *STRESS_LIMITS.dropLast(1).reversed().flatMap { v ->
            listOf((1 - (v + 2) / 100).toFloat() to stressColor(p, v + 1), (1 - (v - 2) / 100).toFloat() to stressColor(p, v))
        }.toTypedArray(),
        startY = top, endY = base,
    )

/** I colori delle fasce di stress, sotto al grafico. */
@Composable
internal fun StressLegend() = Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.SpaceBetween) {
    val palette = colors
    for (v in STRESS_LIMITS) Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.padding(end = 5.dp).size(8.dp)) { drawCircle(stressColor(palette, v)) }
        T(str(stressLevel(v)), type(12.0), palette.muted)
    }
}

/** Minimo e massimo dell'asse, a valori tondi. */
internal fun scale(series: Series, v: List<Double>): Pair<Double, Double> = when (series) {
    Series.STEPS -> 0.0 to maxOf(ceil(v.max() / 2000) * 2000, 2000.0)
    Series.SLEEP -> 0.0 to maxOf(ceil(v.max() / 120) * 120, 120.0)
    Series.HEART -> {
        val lo = floor((v.min() - 1) / 10) * 10
        lo to maxOf(ceil((v.max() + 1) / 10) * 10, lo + 20)
    }
    Series.STRESS -> 0.0 to 100.0
}

internal fun axis(c: android.content.Context, series: Series, v: Double): String = when (series) {
    Series.STEPS -> Format.steps(c, v)
    Series.SLEEP -> Format.number(c, v / 60) + " h"
    Series.HEART, Series.STRESS -> Format.number(c, v)
}
