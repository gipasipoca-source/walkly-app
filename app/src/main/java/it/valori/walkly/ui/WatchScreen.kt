package it.valori.walkly.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import it.valori.walkly.Format
import it.valori.walkly.R
import it.valori.walkly.watch.Battery
import it.valori.walkly.watch.WatchState
import it.valori.walkly.watch.WatchStatus

/** Scheda Orologio: collegamento, batteria e impostazioni. [devices] è null se manca il permesso Bluetooth. */
@Composable
fun WatchScreen(
    state: WatchState,
    /** null = non ancora letta. */
    battery: Battery?,
    hasKey: Boolean,
    devices: List<String>?,
    bluetoothOn: Boolean,
    onAsk: () -> Unit,
    onKey: (String) -> Boolean,
    onClearKey: () -> Unit,
    onConnect: (Int) -> Unit,
    onBattery: () -> Unit,
    onDisconnect: () -> Unit,
    onNotices: () -> Unit,
    onWeather: () -> Unit,
    onFaces: () -> Unit,
    onHealth: () -> Unit,
    /** true = la guida del modo automatico, false = quella di Termux. */
    onGuide: (Boolean) -> Unit,
) {
    val c = LocalText.current
    var leaving by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    if (leaving) Confirm(
        str(R.string.watch_disconnect_title), str(R.string.watch_disconnect_text), str(R.string.watch_disconnect),
        onCancel = { leaving = false },
    ) { leaving = false; onDisconnect() }
    if (clearing) Confirm(
        str(R.string.watch_clear_title), str(R.string.watch_clear_text), str(R.string.watch_clear),
        onCancel = { clearing = false },
    ) { clearing = false; onClearKey() }

    // Le istruzioni servono solo finché non è collegato.
    if (state.status != WatchStatus.READY) PadCard {
        T(str(R.string.watch_title), type(18.0, FontWeight.Bold), colors.text, Modifier.padding(bottom = 10.dp))
        for (id in listOf(R.string.watch_step1, R.string.watch_step2, R.string.watch_step3)) {
            T(str(id), type(15.0, line = 1.5), colors.label, Modifier.padding(bottom = 8.dp))
        }
    }

    if (!hasKey) {
        Heading(str(R.string.watch_key))
        PadCard {
            T(str(R.string.key_auto), type(18.0, FontWeight.Bold), colors.text, Modifier.padding(bottom = 8.dp))
            Note(str(R.string.key_auto_text))
            Btn(str(R.string.find_start)) { onGuide(true) }
        }
        PadCard {
            T(str(R.string.key_manual), type(18.0, FontWeight.Bold), colors.text, Modifier.padding(bottom = 12.dp))
            var text by remember { mutableStateOf("") }
            var wrong by remember { mutableStateOf(false) }
            val label = str(R.string.watch_key)
            BasicTextField(
                text, { text = it; wrong = false },
                Modifier.fillMaxWidth().background(colors.track, RoundedCornerShape(20.dp))
                    .padding(horizontal = 18.dp, vertical = 16.dp).semantics { contentDescription = label },
                textStyle = type(15.0).copy(color = colors.text),
                cursorBrush = SolidColor(colors.accent),
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            )
            if (wrong) T(str(R.string.watch_key_bad), type(13.0, FontWeight.SemiBold, line = 1.5), colors.low, Modifier.padding(top = 10.dp))
            Note(str(R.string.watch_key_note), Modifier.padding(top = 10.dp))
            Btn(str(R.string.watch_key_save), enabled = text.isNotBlank()) { if (onKey(text)) text = "" else wrong = true }
            Btn(str(R.string.guide_find), secondary = true) { onGuide(false) }
        }
    }

    Heading(str(R.string.connection))
    val on = state.busy || state.status == WatchStatus.READY
    PadCard {
        val good = state.status == WatchStatus.READY
        val bad = !good && !state.busy && state.status != WatchStatus.OFF
        T(str(statusText(state.status)), type(15.0, FontWeight.SemiBold, line = 1.5), if (good) colors.ok else if (bad) colors.low else colors.text)
        when {
            on -> {}
            devices == null -> Btn(str(R.string.watch_allow), onClick = onAsk)
            !bluetoothOn -> Note(str(R.string.watch_bt_off), Modifier.padding(top = 10.dp))
            devices.isEmpty() -> Note(str(R.string.watch_none), Modifier.padding(top = 10.dp))
            !hasKey -> Note(str(R.string.watch_need_key), Modifier.padding(top = 10.dp))
            devices.size == 1 -> Btn(str(R.string.watch_connect, devices[0])) { onConnect(0) }
            else -> {
                Note(str(R.string.watch_choose), Modifier.padding(top = 10.dp))
                devices.forEachIndexed { i, name -> Btn(name, secondary = true) { onConnect(i) } }
            }
        }
    }

    battery?.takeIf { it.points.isNotEmpty() }?.let {
        Heading(str(R.string.watch_battery))
        BatteryCard(it)
    }

    Heading(str(R.string.on_watch))
    ListCard {
        ListRow(str(R.string.health), "›", true, onClick = onHealth)
        ListRow(str(R.string.notices), "›", onClick = onNotices)
        ListRow(str(R.string.weather), "›", onClick = onWeather)
        ListRow(str(R.string.faces), "›", onClick = onFaces)
    }

    if (state.status == WatchStatus.READY || state.battery != null) {
        Heading(str(R.string.other_data))
        ListCard {
            ListRow(
                str(R.string.watch_history),
                if (state.syncTotal > 0) str(R.string.watch_syncing, state.syncDone, state.syncTotal) else Format.stamp(c, state.syncedAt), true,
            )
            ListRow(str(R.string.watch_firmware), state.firmware ?: str(R.string.nd))
        }
    }

    if (on) {
        Heading(str(R.string.watch_background))
        PadCard {
            Note(str(R.string.watch_background_note))
            Btn(str(R.string.watch_background_open), secondary = true, onClick = onBattery)
        }
    }

    // Salvata la chiave, qui si torna solo per cambiarla.
    if (hasKey) KeySaved { clearing = true }

    // In fondo e con una conferma, così non si scollega per sbaglio.
    if (on) PadCard { Btn(str(R.string.watch_disconnect), secondary = true) { leaving = true } }
}

@Composable
private fun KeySaved(onChange: () -> Unit) {
    Heading(str(R.string.watch_key))
    ListCard {
        ListRow(str(R.string.watch_key), str(R.string.watch_key_saved), true, valueColor = colors.ok)
        ListRow(str(R.string.watch_key_change), "›", onClick = onChange)
    }
}

private fun statusText(s: WatchStatus): Int = when (s) {
    WatchStatus.OFF -> R.string.watch_off
    WatchStatus.CONNECTING -> R.string.watch_connecting
    WatchStatus.AUTHENTICATING -> R.string.watch_authenticating
    WatchStatus.READY -> R.string.watch_ready
    WatchStatus.NO_CONNECTION -> R.string.watch_no_connection
    WatchStatus.NO_ANSWER -> R.string.watch_no_answer
    WatchStatus.WRONG_KEY -> R.string.watch_wrong_key
    WatchStatus.REFUSED -> R.string.watch_refused
    WatchStatus.OLD_PROTOCOL -> R.string.watch_old
    WatchStatus.LOST -> R.string.watch_lost
}
