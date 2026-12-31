package it.valori.walkly.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.valori.walkly.R
import it.valori.walkly.watch.ScreenTiming
import it.valori.walkly.watch.WatchState
import it.valori.walkly.watch.WatchStatus
import kotlinx.coroutines.delay

/** Quando si accende lo schermo dell'orologio. Vale quello che risponde l'orologio: una modifica non confermata torna indietro. */
@Composable
fun ScreenScreen(state: WatchState, onAsk: () -> Unit, onWatch: () -> Unit, onAlways: (ScreenTiming) -> Unit, onRaise: (ScreenTiming) -> Unit) {
    val ready = state.status == WatchStatus.READY
    // Si possono cambiare anche sull'orologio: si rileggono ogni volta che si apre la pagina.
    LaunchedEffect(ready) { if (ready) onAsk() }
    if (!ready) {
        Reminder(str(if (state.busy) R.string.watch_connecting else R.string.watch_away), str(R.string.connect), onClick = onWatch)
        PadCard { Note(str(R.string.screen_away)) }
        return
    }
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(10_000L); late = true }
    val missing = str(if (late) R.string.screen_none else R.string.health_reading)

    Heading(str(R.string.screen_always))
    PadCard { state.always?.let { Timing(it, str(R.string.screen_always_note), onAlways) } ?: Note(missing) }
    Heading(str(R.string.screen_raise))
    PadCard { state.raise?.let { Timing(it, str(R.string.screen_raise_note), onRaise) } ?: Note(missing) }
    Heading(str(R.string.screen_tap))
    PadCard { Note(str(R.string.screen_tap_note)) }
}

@Composable
private fun Timing(told: ScreenTiming, note: String, onChange: (ScreenTiming) -> Unit) {
    var asked by remember { mutableStateOf<ScreenTiming?>(null) }
    var refused by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    LaunchedEffect(told, asked) {
        val a = asked ?: return@LaunchedEffect
        if (!told.same(a)) { delay(6_000L); refused = true }
        asked = null
    }
    val now = asked ?: told
    fun change(t: ScreenTiming) {
        refused = false
        if (!t.same(now)) { asked = t; onChange(t) }
    }
    val modes = listOfNotNull(
        ScreenTiming.OFF to str(R.string.spo2_off),
        ScreenTiming.TIMED to str(R.string.screen_timed),
        ScreenTiming.ALWAYS to str(R.string.stress_all_day),
        (ScreenTiming.SMART to str(R.string.heart_smart)).takeIf { told.mode == ScreenTiming.SMART },
    )
    // Se l'orologio non ha ancora un orario si parte dal suo predefinito, che poi si può cambiare.
    val from = now.from ?: DAY_START
    val to = now.to ?: DAY_END
    Segments(modes, now.mode, Modifier.padding(bottom = 14.dp)) { change(now.copy(mode = it, from = from, to = to)) }
    if (now.mode == ScreenTiming.TIMED) ListRow(str(R.string.screen_hours), str(R.string.screen_span, clock(from), clock(to)), true) { editing = true }
    now.sensitivity?.takeIf { it > 0 }?.let { s ->
        T(str(R.string.screen_sense), type(15.0), colors.label, Modifier.padding(bottom = 10.dp))
        Segments(listOf(1 to str(R.string.screen_sense_normal), 2 to str(R.string.screen_sense_high)), s, Modifier.padding(bottom = 14.dp)) { change(now.copy(sensitivity = it)) }
    }
    if (refused) T(str(R.string.screen_refused), type(13.0, FontWeight.SemiBold, line = 1.5), colors.low, Modifier.padding(bottom = 10.dp))
    Note(note)
    if (editing) Hours(from, to, { editing = false }) { a, b -> editing = false; change(now.copy(from = a, to = b)) }
}

@Composable
private fun Hours(from: Int, to: Int, onClose: () -> Unit, onSave: (Int, Int) -> Unit) {
    var a by remember { mutableIntStateOf(from) }
    var b by remember { mutableIntStateOf(to) }
    Sheet(str(R.string.screen_hours), onClose, body = {
        for (end in listOf(false, true)) {
            T(str(if (end) R.string.screen_to else R.string.screen_from), type(15.0, FontWeight.SemiBold), colors.label, Modifier.padding(top = if (end) 16.dp else 0.dp, bottom = 6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Wheel((if (end) b else a) / 60, 24, str(R.string.alarm_hour)) { if (end) b = it * 60 + b % 60 else a = it * 60 + a % 60 }
                T(":", type(30.0, FontWeight.Bold), colors.text, Modifier.padding(horizontal = 14.dp))
                Wheel((if (end) b else a) % 60, 60, str(R.string.alarm_minute)) { if (end) b = b / 60 * 60 + it else a = a / 60 * 60 + it }
            }
        }
        if (a == b) Note(str(R.string.screen_same), Modifier.padding(top = 10.dp))
    }, buttons = {
        Row(Modifier.padding(top = 16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Choice(str(R.string.cancel), colors.track, colors.text, Modifier.weight(1f), onClose)
            Choice(str(R.string.alarm_save), if (a == b) colors.track else colors.fill, if (a == b) colors.muted else colors.ink, Modifier.weight(1f)) { if (a != b) onSave(a, b) }
        }
    })
}

private const val DAY_START = 8 * 60
private const val DAY_END = 22 * 60
private fun clock(at: Int) = "%02d:%02d".format(at / 60, at % 60)
