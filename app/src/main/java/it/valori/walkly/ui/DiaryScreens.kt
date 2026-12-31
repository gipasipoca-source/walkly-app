package it.valori.walkly.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import it.valori.walkly.DayLog
import it.valori.walkly.Diary
import it.valori.walkly.Format
import it.valori.walkly.Metric
import it.valori.walkly.R
import it.valori.walkly.Settings
import it.valori.walkly.watch.SleepReport
import it.valori.walkly.watch.Today
import java.time.LocalDate

/** Le quattro serie dei grafici. */
@Composable
internal fun SeriesPicker(series: Series, onSeries: (Series) -> Unit) = Segments(
    listOf(
        Series.STEPS to str(R.string.steps), Series.HEART to str(R.string.heart),
        Series.SLEEP to str(R.string.sleep), Series.STRESS to str(R.string.stress),
    ),
    series, Modifier.padding(bottom = 14.dp), onSeries,
)

/** I giorni passati: il grafico di un dato e, sotto, il suo valore giorno per giorno. */
@Composable
fun DiaryScreen(
    /** null = si sta ancora leggendo. */
    days: List<DayLog>?,
    today: LocalDate,
    onDay: (LocalDate) -> Unit,
) {
    val c = LocalText.current
    var series by remember { mutableStateOf(Series.of(Settings.diarySeries(c))) }
    var count by remember { mutableStateOf(Settings.diaryDays(c)) }
    if (days == null) return PadCard { Note(str(R.string.reading)) }
    val oldest = days.firstOrNull { !it.empty }?.date ?: return PadCard { Note(str(R.string.diary_none)) }
    val whole = (today.toEpochDay() - oldest.toEpochDay()).toInt() + 1
    val shown = Diary.last(days, if (count == 0) maxOf(whole, 7) else count, today)
    PadCard {
        Segments(
            listOfNotNull(15 to str(R.string.diary_days, 15), 30 to str(R.string.diary_days, 30), (0 to str(R.string.diary_all)).takeIf { whole > 30 }),
            count, Modifier.padding(bottom = 10.dp),
        ) { count = it; Settings.setDiaryDays(c, it) }
        SeriesPicker(series) { series = it; Settings.setDiarySeries(c, it.name) }
        HistoryChart(shown.map { it.day() }, series, str(R.string.diary_missing))
    }
    ListCard {
        shown.reversed().forEachIndexed { i, d ->
            val v = d.day().of(series)
            ListRow(Format.dayLong(c, d.date), (v?.let { valueText(c, series, it) } ?: str(R.string.nd)) + " ›", i == 0, if (v == null) colors.muted else colors.accent) { onDay(d.date) }
        }
    }
    Note(str(R.string.diary_since, Format.dayYear(c, oldest)), Modifier.padding(horizontal = 22.dp))
}

/** Un giorno solo, con tutto quello che se ne sa. */
@Composable
fun DiaryDayScreen(
    day: DayLog,
    goal: Int, kcalGoal: Int, activeGoal: Int,
    /** Le misure di quel giorno, una per una; null = non ancora lette. */
    details: Today?,
    /** Il giorno prima e quello dopo; null = non ce ne sono altri. */
    onBefore: (() -> Unit)?, onAfter: (() -> Unit)?,
    /** Un sonno tolto (false) o rimesso (true). */
    onSlept: (SleepReport.Part, Boolean) -> Unit = { _, _ -> },
) {
    val c = LocalText.current
    PadCard {
        @Composable
        fun ring(kind: RingKind, label: Int, v: Double?, goal: Int, target: String, estimated: Boolean, text: (Double) -> String) = Ring(
            kind, str(label), v?.let(text) ?: str(R.string.nd),
            if (v == null) str(R.string.no_data) else str(R.string.of_goal, target, Format.goalPercent(v, goal)) + if (estimated) " · " + str(R.string.estimate) else "",
            v?.let { (it / goal).toFloat() },
        )
        Rings(listOf(
            ring(RingKind.CALORIES, R.string.calories, day.kcal, kcalGoal, Format.number(c, kcalGoal.toDouble()), day.kcalEstimated) { Format.number(c, it) + " kcal" },
            ring(RingKind.STEPS, R.string.steps, day.steps, goal, Format.steps(c, goal.toDouble()), false) { Format.steps(c, it) },
            ring(RingKind.ACTIVITY, R.string.activity, day.activity, activeGoal, Format.duration(activeGoal.toDouble()), day.activityEstimated) { Format.duration(it) },
        ))
        if (day.phone >= 1) Note(str(R.string.from_phone, Format.steps(c, day.phone)), Modifier.padding(top = 16.dp))
    }
    @Composable
    fun tile(label: Int, v: Double?, note: String?, modifier: Modifier, text: (Double) -> String) =
        Tile(str(label), v?.let(text) ?: str(R.string.nd), if (v == null) str(R.string.no_data) else note, modifier)

    val average = str(R.string.diary_average)
    TilePair(12.dp, { m ->
        val range = if (day.bpmLow != null && day.bpmHigh != null) str(R.string.day_range, Format.number(c, day.bpmLow), Format.number(c, day.bpmHigh)) else average
        tile(R.string.heart, day.bpm, range, m) { Format.number(c, it) + " bpm" }
    }, { m -> tile(R.string.stress, day.stress, day.stress?.let { str(stressLevel(it)) + " · " + average }, m) { Format.number(c, it) } })
    TilePair(12.dp, { m -> tile(R.string.spo2_short, day.spo2, average, m) { Format.number(c, it) + "%" } },
        { m -> tile(R.string.resting_hr, day.resting, null, m) { Format.number(c, it) + " bpm" } })
    TilePair(14.dp, { m -> tile(R.string.sleep, day.sleep, str(R.string.diary_night) + if (day.sleepEstimated) " · " + str(R.string.estimate) else "", m) { Format.shortDuration(it) } },
        { m -> tile(R.string.distance, day.meters, if (day.metersEstimated) str(R.string.estimate) else null, m) { Format.distance(c, it) } })

    var series by remember { mutableStateOf(Series.of(Settings.diarySeries(c))) }
    PadCard {
        SeriesPicker(series) { series = it; Settings.setDiarySeries(c, it.name) }
        DayChart(details, series, Metric.of(day.steps), Metric.of(day.sleep), day.phone, loading = details == null, onSlept = onSlept)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f)) { Btn(str(R.string.diary_before), secondary = true, enabled = onBefore != null) { onBefore?.invoke() } }
        Box(Modifier.weight(1f)) { Btn(str(R.string.diary_after), secondary = true, enabled = onAfter != null) { onAfter?.invoke() } }
    }
}
