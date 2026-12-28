package it.valori.walkly.ui

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.valori.walkly.Format
import it.valori.walkly.R
import it.valori.walkly.watch.Battery
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

private const val DAY = 24 * 3_600_000L
private const val LOW = 20

private fun dateOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

/** Quanto manca: giorni, o ore se è meno di due giorni. */
private fun left(c: Context, ms: Long): String {
    val hours = (ms / 3_600_000.0).roundToInt()
    return when {
        hours < 1 -> c.getString(R.string.battery_hour_less)
        hours == 1 -> c.getString(R.string.battery_hour)
        hours < 48 -> c.getString(R.string.battery_hours, hours)
        else -> c.getString(R.string.battery_days, (hours / 24.0).roundToInt())
    }
}

private fun ago(c: Context, ms: Long): String {
    val days = ChronoUnit.DAYS.between(dateOf(ms), LocalDate.now()).toInt()
    return when (days) {
        0 -> Format.stamp(c, ms).let { c.getString(R.string.today) + " · " + it }
        1 -> c.getString(R.string.battery_day_ago)
        else -> c.getString(R.string.battery_days_ago, days)
    } + if (days > 0) " · " + Format.dayLong(c, dateOf(ms)) else ""
}

/** La batteria dell'orologio: ultime due settimane, stima di quanto dura e ultima ricarica. */
@Composable
fun BatteryCard(battery: Battery, now: Long = System.currentTimeMillis()) {
    val c = LocalText.current
    val palette = colors
    val measurer = rememberTextMeasurer()
    val points = battery.points.filter { it.at in now - 14 * DAY..now }
    if (points.isEmpty()) return PadCard { Note(str(R.string.battery_none)) }
    var picked by remember { mutableStateOf<Long?>(null) }
    val last = points.last()
    val end = battery.emptyAt?.takeIf { it > now }
    val from = minOf(points.first().at, now - DAY)
    // La previsione può essere molto lunga: se ne mostra quanto basta a non schiacciare la parte misurata.
    val to = maxOf(now, minOf(end ?: now, now + maxOf(3 * (now - from), 7 * DAY)))
    fun shade(level: Int) = if (level <= LOW) palette.low else palette.ok

    PadCard {
        val chosen = picked?.let { p -> points.minBy { abs(it.at - p) } }
        val shown = chosen ?: last
        BasicText(
            buildAnnotatedString {
                append("${shown.level}%")
                withStyle(SpanStyle(color = palette.muted, fontWeight = FontWeight.Medium, fontSize = 13.sp)) {
                    append(" · " + Format.stamp(c, shown.at) + if (shown.charging) " · " + c.getString(R.string.battery_charging) else "")
                }
            },
            Modifier.padding(bottom = 10.dp), type(15.0, FontWeight.SemiBold).copy(color = palette.text),
        )
        val left = 38f
        val right = 12f
        val spoken = str(R.string.watch_battery) + " ${last.level}%"
        Canvas(
            Modifier.fillMaxWidth().aspectRatio(340f / 176f).semantics { contentDescription = spoken }
                .pointerInput(from, to) {
                    awaitEachGesture {
                        fun at(x: Float) = from + (((x / (size.width / 340f) - left) / (340f - left - right)).coerceIn(0f, 1f) * (to - from)).toLong()
                        val down = awaitFirstDown()
                        picked = at(down.position.x)
                        val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                        if (drag != null) {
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
            fun y(v: Double) = (top + (1 - v / 100) * (base - top)).toFloat()
            val small = type(10.5).copy(color = palette.muted)
            for (v in listOf(0, 50, 100)) {
                drawLine(palette.line, Offset(left * u, y(v.toDouble())), Offset(size.width - right * u, y(v.toDouble())), 1.dp.toPx())
                val label = measurer.measure("$v%", small)
                drawText(label, topLeft = Offset((left - 6) * u - label.size.width, y(v.toDouble()) - label.size.height / 2f))
            }
            // Sull'asse solo i momenti che contano, se c'è posto per scriverli.
            var free = 0f
            for (at in listOf(from, now, to).distinct()) {
                drawLine(palette.line, Offset(x(at), top), Offset(x(at), base), 1.dp.toPx())
                val label = measurer.measure(if (at == now) c.getString(R.string.battery_now) else Format.dayMonth(c, dateOf(at)), small)
                val tx = (x(at) - label.size.width / 2f).coerceIn(0f, size.width - label.size.width)
                if (tx < free) continue
                drawText(label, topLeft = Offset(tx, size.height - label.size.height))
                free = tx + label.size.width + 6 * u
            }
            val path = Path()
            points.forEachIndexed { i, p -> if (i == 0) path.moveTo(x(p.at), y(p.level.toDouble())) else path.lineTo(x(p.at), y(p.level.toDouble())) }
            path.lineTo(x(now), y(last.level.toDouble()))
            drawPath(path, shade(last.level), style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (points.size == 1) drawCircle(shade(last.level), 2.5.dp.toPx(), Offset(x(last.at), y(last.level.toDouble())))
            if (end != null) {
                val arrival = last.level * (1 - (to - now).toDouble() / (end - now))
                val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()))
                drawLine(shade(last.level).copy(alpha = 0.6f), Offset(x(now), y(last.level.toDouble())), Offset(x(to), y(arrival)), 2.dp.toPx(), pathEffect = dash)
            }
            chosen?.let {
                drawCircle(palette.card, 6.25.dp.toPx(), Offset(x(it.at), y(it.level.toDouble())))
                drawCircle(shade(it.level), 3.75.dp.toPx(), Offset(x(it.at), y(it.level.toDouble())))
            }
        }
    }
    ListCard {
        ListRow(
            str(R.string.battery_left),
            when {
                battery.charging -> str(R.string.battery_charging)
                end != null -> left(c, end - now)
                else -> str(R.string.battery_wait)
            }, true, if (end != null || battery.charging) colors.accent else colors.muted,
        )
        ListRow(
            str(R.string.battery_charged),
            if (battery.charging) str(R.string.battery_charging) else if (battery.chargedAt > 0) ago(c, battery.chargedAt) else str(R.string.battery_unseen),
            valueColor = if (battery.chargedAt > 0 || battery.charging) colors.accent else colors.muted,
        )
    }
    if (end == null && !battery.charging) PadCard { Note(str(R.string.battery_wait_note)) }
}
