package it.valori.walkly.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.valori.walkly.Format
import it.valori.walkly.R
import it.valori.walkly.watch.LiveSport
import it.valori.walkly.watch.WatchState
import it.valori.walkly.watch.WatchStatus
import kotlinx.coroutines.delay

/** Gli sport che si possono avviare da qui, con i codici dell'orologio. */
private val STARTABLE = listOf(2, 1, 6, 3, 333, 7, 11, 13, 308, 16, 12, 8)

@Composable
fun StartScreen(watch: WatchState, onStart: (Int) -> Unit) {
    val c = LocalText.current
    PadCard { Note(str(if (watch.status == WatchStatus.READY) R.string.sport_note else R.string.sport_offline)) }
    if (watch.status == WatchStatus.READY && watch.sport == null) ListCard {
        STARTABLE.forEachIndexed { i, type -> ListRow(sportName(c, type), "›", i == 0) { onStart(type) } }
    }
}

/** L'allenamento in corso: il tempo dal telefono, il resto solo se lo manda l'orologio. */
@Composable
fun LiveSportCard(s: LiveSport, ready: Boolean, onStep: (Int) -> Unit) {
    val c = LocalText.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var asking by remember { mutableStateOf(false) }
    LaunchedEffect(s.step) {
        while (s.step == LiveSport.Step.RUNNING) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val started = s.step == LiveSport.Step.RUNNING || s.step == LiveSport.Step.PAUSED
    PadCard {
        T(s.type?.let { sportName(c, it) } ?: str(R.string.workout), type(15.0, FontWeight.SemiBold), colors.text)
        if (started && s.here) T(Format.clock(s.seconds(now).toDouble()), type(34.0, FontWeight.Bold), colors.text, Modifier.padding(top = 6.dp))
        val text = when {
            !ready -> R.string.sport_lost
            s.step == LiveSport.Step.ASKED -> R.string.sport_asked
            s.step == LiveSport.Step.SILENT -> R.string.sport_silent
            s.step == LiveSport.Step.ENDING -> R.string.sport_ending
            !s.here -> R.string.sport_on_watch
            s.step == LiveSport.Step.PAUSED -> R.string.sport_paused
            else -> R.string.sport_running
        }
        Note(str(text), Modifier.padding(top = 6.dp))
        val rows = listOfNotNull(
            s.heartRate?.let { R.string.heart to Format.number(c, it.toDouble()) + " bpm" },
            s.meters?.let { R.string.distance to Format.distance(c, it.toDouble()) },
            s.calories?.let { R.string.active_calories to Format.number(c, it.toDouble()) + " kcal" },
            s.steps?.let { R.string.steps to Format.steps(c, it.toDouble()) },
        )
        if (rows.isNotEmpty()) Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { ValueRow(str(it.first), it.second) }
        }
        if (s.here && ready && s.step != LiveSport.Step.ASKED && s.step != LiveSport.Step.ENDING) {
            if (s.step == LiveSport.Step.RUNNING) Btn(str(R.string.sport_pause), secondary = true) { onStep(1) }
            if (s.step == LiveSport.Step.PAUSED) Btn(str(R.string.sport_resume), secondary = true) { onStep(2) }
            Btn(str(R.string.sport_end)) { asking = true }
        }
    }
    if (asking) Confirm(str(R.string.sport_end_title), str(R.string.sport_end_text), str(R.string.sport_end), { asking = false }) { asking = false; onStep(3) }
}
