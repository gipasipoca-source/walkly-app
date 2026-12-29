package it.valori.walkly.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.valori.walkly.R
import it.valori.walkly.watch.HeartSetting
import it.valori.walkly.watch.WatchState
import it.valori.walkly.watch.WatchStatus
import kotlinx.coroutines.delay

/** Cosa misura l'orologio da solo. Si vede sempre quello che risponde l'orologio, e solo le voci che ha. */
@Composable
fun HealthScreen(
    state: WatchState,
    onWatch: () -> Unit,
    onHeart: ((HeartSetting) -> HeartSetting) -> Unit,
    onStress: (Boolean) -> Unit,
    onRelax: (Boolean) -> Unit,
    onOxygen: (Int) -> Unit,
) {
    if (state.status != WatchStatus.READY) {
        Reminder(str(if (state.busy) R.string.watch_connecting else R.string.watch_away), str(R.string.connect), onClick = onWatch)
        PadCard { Note(str(R.string.health_away)) }
        return
    }
    if (state.heart == null && state.stressAllDay == null && state.oxygen == null) {
        var late by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { delay(10_000L); late = true }
        PadCard { Note(str(if (late) R.string.health_none else R.string.health_reading)) }
        return
    }

    state.heart?.let { heart ->
        Heading(str(R.string.heart))
        ListCard {
            // Se l'orologio usa un intervallo diverso da quelli noti, si mostra anche quello.
            val known = (HeartSetting.INTERVALS + heart.interval).distinct().sorted()
            known.forEachIndexed { i, minutes ->
                val label = if (minutes == 0) str(R.string.heart_smart) else str(R.string.heart_every, minutes)
                Pick(label, heart.on && heart.interval == minutes, i == 0) { onHeart { it.copy(on = true, interval = minutes) } }
            }
            Pick(str(R.string.heart_off), !heart.on, false) { onHeart { it.copy(on = false) } }
        }
        PadCard { Note(str(R.string.heart_note)) }
        PadCard {
            Toggle(str(R.string.heart_high), heart.highOn, true) { on -> onHeart { it.copy(highOn = on, high = it.high.takeIf { h -> h > 0 } ?: 120) } }
            if (heart.highOn) Limits(HeartSetting.HIGH, heart.high) { v -> onHeart { it.copy(high = v) } }
            heart.lowOn?.let { lowOn ->
                Toggle(str(R.string.heart_low), lowOn, false) { on -> onHeart { it.copy(lowOn = on, low = it.low.takeIf { l -> l > 0 } ?: 40) } }
                if (lowOn) Limits(HeartSetting.LOW, heart.low) { v -> onHeart { it.copy(low = v) } }
            }
            heart.irregular?.let { irregular -> Toggle(str(R.string.heart_irregular), irregular, false) { on -> onHeart { it.copy(irregular = on) } } }
            Note(str(R.string.heart_alert_note), Modifier.padding(top = 10.dp))
        }
    }

    state.stressAllDay?.let { allDay ->
        Heading(str(R.string.stress))
        PadCard {
            Toggle(str(R.string.stress_switch), allDay, true, onStress)
            state.relax?.let { Toggle(str(R.string.stress_relax), it, false, onRelax) }
            Note(str(R.string.stress_note), Modifier.padding(top = 10.dp))
        }
    }

    state.heart?.takeIf { it.advancedSleep != null || it.breathing != null || it.respiration != null }?.let { heart ->
        Heading(str(R.string.sleep))
        PadCard {
            heart.advancedSleep?.let { v -> Toggle(str(R.string.sleep_advanced), v, true) { on -> onHeart { it.copy(advancedSleep = on) } } }
            heart.breathing?.let { v -> Toggle(str(R.string.sleep_breathing), v, heart.advancedSleep == null) { on -> onHeart { it.copy(breathing = on) } } }
            heart.respiration?.let { v ->
                Toggle(str(R.string.sleep_respiration), v, heart.advancedSleep == null && heart.breathing == null) { on -> onHeart { it.copy(respiration = on) } }
            }
            Note(str(R.string.sleep_note), Modifier.padding(top = 10.dp))
        }
    }

    state.oxygen?.let { oxygen ->
        // Si offrono solo le scelte che l'orologio dice di avere.
        val modes = listOfNotNull(
            0 to str(R.string.spo2_off),
            (1 to str(R.string.spo2_sleep)).takeIf { oxygen.interval != 0 || oxygen.mode == 1 },
            (2 to str(R.string.stress_all_day)).takeIf { oxygen.allDay || oxygen.mode == 2 },
        )
        if (modes.size > 1) {
            Heading(str(R.string.spo2))
            PadCard {
                Segments(modes, oxygen.mode, Modifier.padding(bottom = 14.dp), onOxygen)
                Note(str(R.string.spo2_note))
            }
        }
    }
}

@Composable
private fun Limits(options: List<Int>, value: Int, onSelect: (Int) -> Unit) =
    Segments((options + value).distinct().sorted().map { it to it.toString() }, value, Modifier.padding(bottom = 14.dp), onSelect)

@Composable
private fun Pick(label: String, on: Boolean, first: Boolean, onPick: () -> Unit) {
    if (!first) Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
    Row(
        Modifier.selectable(on, remember { MutableInteractionSource() }, null, role = Role.RadioButton) { if (!on) onPick() }.fillMaxWidth().padding(vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(label, type(15.0, if (on) FontWeight.SemiBold else FontWeight.Normal), if (on) colors.text else colors.label, Modifier.weight(1f))
        if (on) T("✓", type(15.0, FontWeight.Bold), colors.accent)
    }
}
