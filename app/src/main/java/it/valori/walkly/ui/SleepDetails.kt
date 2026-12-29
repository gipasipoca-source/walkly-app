package it.valori.walkly.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.valori.walkly.Format
import it.valori.walkly.R
import it.valori.walkly.watch.SleepReport
import it.valori.walkly.watch.Stage
import kotlin.math.abs
import kotlin.math.roundToInt

private fun scoreLevel(score: Int): Int = when {
    score >= 85 -> R.string.sleep_great
    score >= 70 -> R.string.sleep_good
    score >= 50 -> R.string.sleep_fair
    else -> R.string.sleep_poor
}

/** Sotto il grafico della notte: punteggio, minuti per fase e misure nel sonno. */
@Composable
fun SleepDetails(r: SleepReport) {
    val c = LocalText.current
    fun hour(at: Long) = Format.stamp(c, at * 1000).takeLast(5)
    Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
        r.score?.let {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                T(str(R.string.sleep_score, it), type(24.0, FontWeight.Bold), colors.text)
                T(str(scoreLevel(it)), type(13.0, FontWeight.SemiBold), colors.muted, Modifier.padding(bottom = 4.dp))
            }
            T(str(R.string.sleep_score_label), type(13.0), colors.muted, Modifier.padding(bottom = 8.dp))
        }
        Column(Modifier.padding(bottom = if (r.parts.isEmpty()) 0.dp else 8.dp)) {
            r.parts.forEachIndexed { i, p ->
                ListRow(str(R.string.sleep_part, hour(p.start), hour(p.end)), Format.duration(p.minutes.toDouble()) + if (p.estimated) " · " + str(R.string.estimate) else "", i == 0)
            }
        }
        val whole = r.stages.values.sum()
        if (whole > 0) for ((stage, label) in listOf(
            Stage.DEEP to R.string.stage_deep, Stage.LIGHT to R.string.stage_light, Stage.REM to R.string.stage_rem, Stage.AWAKE to R.string.stage_awake,
        )) {
            val minutes = r.stages[stage] ?: 0
            // Zero minuti di REM vuol dire quasi sempre che l'orologio non la misura.
            if (minutes == 0 && stage != Stage.AWAKE) continue
            StageBar(str(label), Format.duration(minutes.toDouble()), minutes.toFloat() / whole, stage)
        }
        val rows = listOfNotNull(
            r.awakenings?.let { str(R.string.sleep_awakenings) to Format.number(c, it.toDouble()) },
            r.bpm?.let { str(R.string.sleep_bpm) to str(R.string.sleep_bpm_value, it, r.lowest ?: it) },
            r.spo2?.let { str(R.string.sleep_spo2) to "$it%" },
            r.shift?.let {
                str(R.string.sleep_bedtime) to when {
                    abs(it) < 15 -> str(R.string.sleep_usual)
                    it > 0 -> str(R.string.sleep_later, Format.duration(it.toDouble()))
                    else -> str(R.string.sleep_earlier, Format.duration(-it.toDouble()))
                }
            },
        ) + r.naps.map { str(R.string.sleep_nap, hour(it.start), hour(it.end)) to Format.duration(it.minutes.toDouble()) }
        Column(Modifier.padding(top = 6.dp)) { rows.forEachIndexed { i, (label, value) -> ListRow(label, value, i == 0) } }
        if (r.score != null && r.estimated) Note(str(R.string.sleep_guess), Modifier.padding(top = 6.dp))
        if (r.score != null) Note(str(R.string.sleep_score_note), Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun StageBar(label: String, time: String, share: Float, stage: Stage) {
    val pill = RoundedCornerShape(4.dp)
    val ink = when (stage) {
        Stage.DEEP -> colors.sleep
        Stage.LIGHT -> colors.sleep.copy(alpha = 0.45f)
        Stage.REM -> colors.accent
        Stage.AWAKE -> colors.warm
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 5.dp)) {
            T(label, type(13.0, FontWeight.SemiBold), colors.label, Modifier.weight(1f))
            T(time + " · " + (share * 100).roundToInt() + "%", type(13.0), colors.muted)
        }
        Box(Modifier.fillMaxWidth().height(8.dp).background(colors.track, pill)) {
            if (share > 0) Spacer(Modifier.fillMaxWidth(share.coerceIn(0.02f, 1f)).fillMaxHeight().background(ink, pill))
        }
    }
}
