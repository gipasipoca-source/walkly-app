package it.valori.walkly.ui

import android.content.Context
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import it.valori.walkly.Card
import it.valori.walkly.Cards
import it.valori.walkly.Format
import it.valori.walkly.Metric
import it.valori.walkly.R
import it.valori.walkly.Settings
import it.valori.walkly.Slot
import it.valori.walkly.Snapshot
import it.valori.walkly.Status
import it.valori.walkly.watch.SleepReport
import it.valori.walkly.watch.Today
import it.valori.walkly.watch.WatchState
import it.valori.walkly.watch.WatchStatus
import it.valori.walkly.watch.Weather
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay

/** Il motivo per cui un dato manca, in breve. */
fun missing(c: Context, m: Metric): String = if (m.status == Status.NO_DATA && m.at > 0) c.getString(R.string.last_at, Format.stamp(c, m.at)) else c.getString(
    when (m.status) {
        Status.NOT_GRANTED -> R.string.not_granted_s
        Status.FAILED -> R.string.read_failed_s
        Status.UNAVAILABLE -> R.string.hc_missing_s
        else -> R.string.no_data_s
    }
)

private fun missingLong(c: Context, m: Metric): String = c.getString(
    when (m.status) {
        Status.NOT_GRANTED -> R.string.not_granted
        Status.FAILED -> R.string.read_failed
        Status.UNAVAILABLE -> R.string.hc_missing
        else -> R.string.no_data
    }
)

/** Il valore con la sua fascia. */
fun stressText(c: Context, v: Double): String = Format.number(c, v) + " · " + c.getString(stressLevel(v))

/** Le fasce di stress di Xiaomi: l'ultimo valore di ognuna. */
internal val STRESS_LIMITS = listOf(25.0, 50.0, 80.0, 100.0)

internal fun stressLevel(v: Double): Int = when {
    v <= STRESS_LIMITS[0] -> R.string.stress_relaxed
    v <= STRESS_LIMITS[1] -> R.string.stress_mild
    v <= STRESS_LIMITS[2] -> R.string.stress_moderate
    else -> R.string.stress_high
}

/** Dal verde al rosso, in tutti i temi. */
internal fun stressColor(p: Palette, v: Double): Color = when {
    v <= STRESS_LIMITS[0] -> p.ok
    v <= STRESS_LIMITS[1] -> p.mild
    v <= STRESS_LIMITS[2] -> p.warm
    else -> p.heart
}

/** Quanto si aspetta prima di dire che l'orologio non è collegato. */
private const val AWAY_MS = 10_000L

/** Schermata principale: i tre cerchi di oggi, le schede e il grafico, nell'ordine scelto. */
@Composable
fun StepsScreen(
    data: Snapshot?,
    goal: Int,
    kcalGoal: Int,
    activeGoal: Int,
    connected: Boolean,
    reading: Boolean,
    /** null = nessuna chiave salvata: Walkly legge solo Health Connect. */
    watch: WatchState?,
    /** La giornata misura per misura; null = non ancora letta. */
    today: Today?,
    onWatch: () -> Unit,
    onConnect: () -> Unit,
    /** Dove si sceglie cosa misura l'orologio. */
    onHealth: () -> Unit = onWatch,
    weather: Weather.State? = null,
    onWeather: () -> Unit = {},
    slots: List<Slot> = Cards.DEFAULT,
    editing: Boolean = false,
    scroll: ScrollState = rememberScrollState(),
    onEditing: (Boolean) -> Unit = {},
    onSlots: (List<Slot>) -> Unit = {},
    onDiary: () -> Unit = {},
    /** Un sonno tolto (false) o rimesso (true). */
    onSlept: (SleepReport.Part, Boolean) -> Unit = { _, _ -> },
) {
    val c = LocalText.current
    // Chi si addormenta di giorno non ha dormito "la notte scorsa".
    val byDay = today?.night?.let { Instant.ofEpochSecond(it.first).atZone(ZoneId.systemDefault()).hour in 6..17 } == true
    // I permessi di Health Connect contano solo per chi legge da lì: con l'orologio un dato che manca è solo un dato che manca.
    val snap = if (watch != null || !connected) data?.withoutPermissions() else data
    // Collegato: niente da dire. Se manca da qualche secondo, un avviso; all'apertura il collegamento ha il tempo di farsi.
    val away = watch != null && watch.status != WatchStatus.READY
    var warn by remember { mutableStateOf(false) }
    LaunchedEffect(away) {
        if (away) delay(AWAY_MS)
        warn = away
    }
    if (!connected) Reminder(str(R.string.connect_prompt), str(R.string.connect), onClick = onWatch)
    else if (away && warn) Reminder(str(R.string.watch_away), str(R.string.connect), onClick = onWatch)

    @Composable
    fun tile(label: Int, m: Metric?, note: String?, waiting: Boolean = false, text: (Double) -> String) {
        val v = m?.takeIf { it.ok }?.value
        Tile(
            str(label),
            v?.let(text) ?: str(R.string.nd),
            if (m == null) null else if (v == null && waiting && m.status == Status.NO_DATA) str(R.string.not_yet)
            else if (v == null) missing(c, m) else note,
            TileSpace,
            if (m?.status == Status.NOT_GRANTED) onConnect else null,
        )
    }
    // Il punteggio di oggi, non quello di ieri rimasto in memoria dopo mezzanotte.
    val score = today?.takeIf { it.date == LocalDate.now() }?.sleep?.score?.let { " · " + str(R.string.sleep_score, it) }.orEmpty()
    var series by remember { mutableStateOf(Series.of(Settings.chartSeries(c))) }
    var onlyToday by remember { mutableStateOf(Settings.chartToday(c)) }
    Board(
        slots, if (weather == null || weather.mode == Weather.Mode.OFF) setOf(Card.WEATHER) else emptySet(),
        editing, scroll, onEditing, onSlots,
        name = {
            str(when (it) {
                Card.RINGS -> R.string.cards_rings
                Card.HEART -> R.string.heart
                Card.STRESS -> R.string.stress
                Card.SPO2 -> R.string.spo2_short
                Card.RESTING -> R.string.resting_hr
                Card.SLEEP -> R.string.sleep
                Card.DISTANCE -> R.string.distance
                Card.WEATHER -> R.string.weather
                Card.CHART -> R.string.history
            })
        },
    ) { slot ->
        when (slot.card) {
            Card.RINGS -> PadCard {
                @Composable
                fun ring(kind: RingKind, label: Int, m: Metric?, goal: Int, value: (Double) -> String, target: String, estimated: Boolean = false): Ring {
                    val v = m?.takeIf { it.ok }?.value
                    return Ring(
                        kind, str(label), v?.let(value) ?: str(R.string.nd),
                        when {
                            m == null -> str(R.string.reading)
                            v == null -> missing(c, m)
                            else -> str(R.string.of_goal, target, Format.goalPercent(v, goal)) + if (estimated) " · " + str(R.string.estimate) else ""
                        },
                        v?.let { (it / goal).toFloat() },
                        if (m?.status == Status.NOT_GRANTED) onConnect else null,
                    )
                }
                Rings(listOf(
                    ring(RingKind.CALORIES, R.string.calories, snap?.burned, kcalGoal, { Format.number(c, it) + " kcal" }, Format.number(c, kcalGoal.toDouble()), snap?.burnedEstimated == true),
                    ring(RingKind.STEPS, R.string.steps, snap?.steps, goal, { Format.steps(c, it) }, Format.steps(c, goal.toDouble())),
                    ring(RingKind.ACTIVITY, R.string.activity, snap?.activity, activeGoal, { Format.duration(it) }, Format.duration(activeGoal.toDouble()), snap?.activityEstimated == true),
                ))
                // Appena dopo mezzanotte è normale non avere ancora passi: si dice, con l'ultimo giorno disponibile.
                val m = snap?.steps
                val last = snap?.history?.lastOrNull { it.steps != null }
                if (m != null && !m.ok) T(
                    if (m.status == Status.NO_DATA && last != null) str(R.string.none_today, Format.dayLong(c, last.date), Format.steps(c, last.steps ?: 0.0)) else missingLong(c, m),
                    type(13.0, line = 1.5), colors.muted, Modifier.padding(top = 16.dp),
                )
            }
            Card.HEART -> tile(R.string.heart, snap?.heart, snap?.heart?.let { m -> str(R.string.last_at, Format.stamp(c, m.at)) }) { v ->
                Format.number(c, v) + " bpm"
            }
            Card.STRESS -> {
                val stress = snap?.stress
                val v = stress?.takeIf { m -> m.ok }?.value
                when {
                    v != null -> Tile(str(R.string.stress), Format.number(c, v), str(stressLevel(v)) + " · " + Format.stamp(c, stress.at), TileSpace)
                    // Senza misure perché quella automatica è spenta: si accende in Orologio, Monitoraggio.
                    watch?.stressAllDay == false -> Tile(str(R.string.stress), str(R.string.nd), str(R.string.stress_off), TileSpace, onHealth)
                    else -> tile(R.string.stress, stress, null) { v -> Format.number(c, v) }
                }
            }
            Card.SPO2 -> tile(R.string.spo2_short, snap?.spo2, snap?.spo2?.let { m -> str(R.string.last_at, Format.stamp(c, m.at)) }) { v -> Format.number(c, v) + "%" }
            Card.RESTING -> tile(
                R.string.resting_hr, snap?.resting,
                snap?.resting?.let { m -> Format.dayLong(c, Instant.ofEpochMilli(m.at).atZone(ZoneId.systemDefault()).toLocalDate()) },
            ) { v -> Format.number(c, v) + " bpm" }
            Card.SLEEP -> tile(R.string.sleep, snap?.sleep, str(if (byDay) R.string.today else R.string.last_night) + (if (snap?.sleepEstimated == true) " · " + str(R.string.estimate) else score), snap?.history?.any { d -> d.sleepMin != null } == true) { v -> Format.shortDuration(v) }
            Card.DISTANCE -> tile(
                R.string.distance, snap?.walked, str(R.string.today) + if (snap?.walkedEstimated == true) " · " + str(R.string.estimate) else "",
            ) { v -> Format.distance(c, v) }
            Card.WEATHER -> weather?.let { WeatherCard(it, System.currentTimeMillis(), slot.wide, onWeather) }
            Card.CHART -> Column {
                Heading(str(if (onlyToday) R.string.today else R.string.history))
                PadCard {
                    Segments(
                        listOf(true to str(R.string.today), false to str(R.string.week)),
                        onlyToday, Modifier.padding(bottom = 10.dp),
                    ) { onlyToday = it; Settings.setChartToday(c, it) }
                    SeriesPicker(series) { series = it; Settings.setChartSeries(c, it.name) }
                    if (onlyToday) DayChart(today?.takeIf { it.date == LocalDate.now() }, series, snap?.steps, snap?.sleep, snap?.phone?.extra ?: 0.0, loading = reading && today == null, onSlept = onSlept)
                    else HistoryChart(snap?.history ?: emptyList(), series)
                    Btn(str(R.string.diary), secondary = true, onClick = onDiary)
                }
            }
        }
    }
    if (editing) {
        Note(str(R.string.cards_note), Modifier.padding(horizontal = 22.dp))
        Btn(str(R.string.cards_reset), secondary = true, enabled = slots != Cards.DEFAULT) { onSlots(Cards.DEFAULT) }
    }
}

/** Lo spazio sotto a una scheda piccola. */
private val TileSpace = Modifier.padding(bottom = 12.dp).fillMaxWidth()
