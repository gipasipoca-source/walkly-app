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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
fun SleepDetails(r: SleepReport, onAwake: ((SleepReport.Part) -> Unit)? = null) {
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
        val pieces = r.parts.ifEmpty { listOfNotNull(r.whole.takeIf { onAwake != null }) }
        Column(Modifier.padding(bottom = if (pieces.isEmpty()) 0.dp else 8.dp)) {
            pieces.forEachIndexed { i, p ->
                SleepPiece(str(R.string.sleep_part, hour(p.start), hour(p.end)), Format.duration(p.minutes.toDouble()) + if (p.estimated) " · " + str(R.string.estimate) else "", i == 0, str(R.string.sleep_awake), onAwake?.let { { it(p) } })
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
        )
        Column(Modifier.padding(top = 6.dp)) {
            rows.forEachIndexed { i, (label, value) -> ListRow(label, value, i == 0) }
            r.naps.forEachIndexed { i, p ->
                SleepPiece(str(R.string.sleep_nap, hour(p.start), hour(p.end)), Format.duration(p.minutes.toDouble()), i == 0 && rows.isEmpty(), str(R.string.sleep_awake), onAwake?.let { { it(p) } })
            }
        }
        if (r.score != null && r.estimated) Note(str(R.string.sleep_guess), Modifier.padding(top = 6.dp))
        if (r.score != null) Note(str(R.string.sleep_score_note), Modifier.padding(top = 6.dp))
    }
}

/** I sonni che non contano, con il modo di rimetterli. */
@Composable
fun DroppedSleeps(all: List<SleepReport.Part>, onSlept: (SleepReport.Part) -> Unit) {
    val c = LocalText.current
    fun hour(at: Long) = Format.stamp(c, at * 1000).takeLast(5)
    Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
        T(str(R.string.sleep_dropped), type(15.0, FontWeight.Bold), colors.text, Modifier.padding(bottom = 4.dp))
        all.forEachIndexed { i, p ->
            SleepPiece(str(R.string.sleep_part, hour(p.start), hour(p.end)), Format.duration(p.minutes.toDouble()), i == 0, str(R.string.sleep_restore), { onSlept(p) }, colors.muted)
        }
        Note(str(R.string.sleep_dropped_note), Modifier.padding(top = 6.dp))
    }
}

/** Un sonno con i suoi orari; sotto, l'azione che lo toglie o lo rimette. */
@Composable
private fun SleepPiece(label: String, value: String, first: Boolean, action: String, onAction: (() -> Unit)?, ink: Color = colors.accent) {
    if (onAction == null) return ListRow(label, value, first, ink)
    if (!first) Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            T(label, type(15.0), colors.label, Modifier.padding(top = 6.dp))
            Box(Modifier.press(0.55f, onClick = onAction).heightIn(min = 40.dp).padding(end = 20.dp).semantics { contentDescription = "$action, $label" }, contentAlignment = Alignment.CenterStart) {
                T(action, type(13.0, FontWeight.SemiBold), colors.accent)
            }
        }
        T(value, type(15.0, FontWeight.SemiBold), ink)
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
