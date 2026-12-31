package it.valori.walkly.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.valori.walkly.Lang
import it.valori.walkly.R
import it.valori.walkly.watch.AlarmChange
import it.valori.walkly.watch.WatchAlarm
import it.valori.walkly.watch.WatchState
import it.valori.walkly.watch.WatchStatus
import java.time.DayOfWeek
import java.time.format.TextStyle
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val WEEKDAYS = 31
private const val WEEKEND = 96
private const val ALL_DAYS = 127

private fun time(a: WatchAlarm) = "%02d:%02d".format(a.hour, a.minute)

private fun repeats(c: Context, a: WatchAlarm): String = when {
    a.repeat == WatchAlarm.ONCE -> Lang.s(c, R.string.alarm_once)
    a.repeat == WatchAlarm.DAILY || (a.repeat == WatchAlarm.WEEKLY && a.days == ALL_DAYS) -> Lang.s(c, R.string.alarm_daily)
    a.repeat != WatchAlarm.WEEKLY -> Lang.s(c, R.string.alarm_other)
    a.days == WEEKDAYS -> Lang.s(c, R.string.alarm_weekdays)
    a.days == WEEKEND -> Lang.s(c, R.string.alarm_weekend)
    else -> DayOfWeek.entries.filter { a.days and (1 shl it.ordinal) != 0 }.joinToString(", ") { it.getDisplayName(TextStyle.SHORT, Lang.locale(c)) }
}

/** Scheda Sveglie: quelle che l'orologio dice di avere, mai una non ancora confermata. */
@Composable
fun AlarmsScreen(
    state: WatchState,
    onAsk: () -> Unit,
    onWatch: () -> Unit,
    onOpen: (WatchAlarm?) -> Unit,
    onChange: (WatchAlarm?, WatchAlarm?) -> Unit,
) {
    val c = LocalText.current
    val ready = state.status == WatchStatus.READY
    // Possono essere cambiate sull'orologio: si rileggono ogni volta che si apre la scheda.
    LaunchedEffect(ready) { if (ready) onAsk() }
    if (!ready) {
        Reminder(str(if (state.busy) R.string.watch_connecting else R.string.watch_away), str(R.string.connect), onClick = onWatch)
        PadCard { Note(str(R.string.alarm_away)) }
        return
    }

    val list = state.alarms
    if (list == null) {
        var late by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { delay(10_000L); late = true }
        PadCard { Note(str(if (late) R.string.alarm_no_list else R.string.alarm_reading)) }
        return
    }

    // L'attesa si vede dentro la riga toccata, senza schede che spostano la pagina: l'interruttore va subito dove si è chiesto,
    // e torna indietro se l'orologio non conferma.
    val waiting = state.alarmChange == AlarmChange.WAITING
    var asked by remember { mutableStateOf<WatchAlarm?>(null) }
    // Di solito l'orologio risponde in un attimo: la scritta serve solo se tarda.
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(waiting) {
        if (waiting) { delay(1_000L); slow = true } else { slow = false; asked = null }
    }
    val pending = asked?.takeIf { waiting }
    when (state.alarmChange) {
        AlarmChange.NONE, AlarmChange.WAITING -> null
        AlarmChange.UNCONFIRMED -> R.string.alarm_unconfirmed
        AlarmChange.OUTDATED -> R.string.alarm_outdated
    }?.let { PadCard { T(str(it), type(14.0, FontWeight.SemiBold, line = 1.4), colors.low) } }

    if (list.items.isEmpty()) PadCard { Note(str(R.string.alarm_none)) } else ListCard {
        list.items.sortedBy { it.hour * 60 + it.minute }.forEachIndexed { i, a ->
            val on = if (pending?.id == a.id) pending.on else a.on
            if (i > 0) Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).press(0.55f, enabled = !waiting) { onOpen(a) }.padding(vertical = 14.dp)) {
                    T(time(a), type(28.0, FontWeight.Bold), if (on) colors.text else colors.muted)
                    T(if (slow && pending?.id == a.id) str(R.string.alarm_waiting) else repeats(c, a) + if (a.smart == true) " · " + str(R.string.alarm_smart_short) else "", type(13.0), colors.muted, Modifier.padding(top = 3.dp))
                }
                Box(
                    Modifier.toggleable(
                        on, remember { MutableInteractionSource() }, indication = null, enabled = !waiting, role = Role.Switch,
                    ) { val after = a.copy(on = it); asked = after; onChange(a, after) }.semantics { contentDescription = time(a) }.padding(vertical = 14.dp),
                ) { SwitchMark(on) }
            }
        }
    }

    PadCard {
        if (slow && pending == null) Note(str(R.string.alarm_waiting)) else list.max?.let { Note(str(R.string.alarm_max, it, list.items.size)) }
        Btn(str(R.string.alarm_add), enabled = !list.full) { onOpen(null) }
    }
}

/** Una sveglia: ora e giorni. [id] 0 = nuova. */
@Composable
fun AlarmScreen(state: WatchState, id: Int, onChange: (WatchAlarm?, WatchAlarm?) -> Unit, onBack: () -> Unit) {
    // Quella che si è aperta: se intanto cambia sull'orologio, la modifica viene fermata.
    val before = remember { state.alarms?.items?.firstOrNull { it.id == id } }
    if (id != 0 && before == null) return LaunchedEffect(Unit) { onBack() }

    var hour by rememberSaveable { mutableIntStateOf(before?.hour ?: 7) }
    var minute by rememberSaveable { mutableIntStateOf(before?.minute ?: 0) }
    var repeat by rememberSaveable { mutableIntStateOf(before?.repeat ?: WatchAlarm.ONCE) }
    var days by rememberSaveable { mutableIntStateOf(before?.days ?: 0) }
    var smart by rememberSaveable { mutableStateOf(before?.smart == true) }
    var deleting by remember { mutableStateOf(false) }

    PadCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Wheel(hour, 24, str(R.string.alarm_hour)) { hour = it }
            T(":", type(30.0, FontWeight.Bold), colors.text, Modifier.padding(horizontal = 14.dp))
            Wheel(minute, 60, str(R.string.alarm_minute)) { minute = it }
        }
    }

    Heading(str(R.string.alarm_repeat))
    PadCard {
        Segments(
            listOf(
                WatchAlarm.ONCE to str(R.string.alarm_once), WatchAlarm.DAILY to str(R.string.alarm_daily),
                WatchAlarm.WEEKLY to str(R.string.alarm_days),
            ),
            repeat,
        ) { repeat = it }
        if (repeat == WatchAlarm.WEEKLY) {
            Days(days) { days = it }
            if (days == 0) Note(str(R.string.alarm_pick), Modifier.padding(top = 12.dp))
        }
    }

    PadCard {
        Toggle(str(R.string.alarm_smart), smart, true) { smart = it }
        Note(str(R.string.alarm_smart_note))
    }

    val free = state.status == WatchStatus.READY && state.alarmChange != AlarmChange.WAITING
    PadCard {
        if (state.status != WatchStatus.READY) Note(str(R.string.watch_away))
        Btn(str(R.string.alarm_save), enabled = free && (repeat != WatchAlarm.WEEKLY || days != 0)) {
            val kept = if (repeat == WatchAlarm.ONCE || repeat == WatchAlarm.DAILY) 0 else days
            val after = (before ?: WatchAlarm(0, 0, 0, 0, 0, true)).copy(hour = hour, minute = minute, repeat = repeat, days = kept, smart = if (smart) true else before?.smart?.let { false })
            // Come nell'orologio di Samsung, una sveglia modificata si accende.
            if (before == null || !after.same(before)) onChange(before, after.copy(on = true))
            onBack()
        }
        if (before != null) Btn(str(R.string.alarm_delete), secondary = true, enabled = free) { deleting = true }
    }
    if (deleting && before != null) Confirm(
        str(R.string.alarm_delete_title), str(R.string.alarm_delete_text, time(before)), str(R.string.alarm_delete),
        onCancel = { deleting = false },
    ) { deleting = false; onChange(before, null); onBack() }
}

@Composable
private fun Days(days: Int, onChange: (Int) -> Unit) {
    val locale = Lang.locale(LocalText.current)
    Row(Modifier.padding(top = 16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        DayOfWeek.entries.forEach { d ->
            val bit = 1 shl d.ordinal
            val on = days and bit != 0
            Box(
                Modifier.background(if (on) colors.fill else colors.track, CircleShape)
                    .toggleable(on, remember { MutableInteractionSource() }, indication = null, role = Role.Checkbox) { onChange(days xor bit) }
                    .semantics { contentDescription = d.getDisplayName(TextStyle.FULL, locale) }
                    .width(38.dp).height(38.dp),
                contentAlignment = Alignment.Center,
            ) { T(d.getDisplayName(TextStyle.NARROW, locale), type(14.0, FontWeight.Bold), if (on) colors.ink else colors.muted) }
        }
    }
}

private val ROW = 52.dp
private const val TURNS = 1000

/** Una ruota di numeri che gira senza fine: vale quello al centro. */
@Composable
internal fun Wheel(value: Int, count: Int, label: String, onChange: (Int) -> Unit) {
    // Sopra al numero scelto se ne vede un altro: il primo visibile è quello prima.
    val list = rememberLazyListState(count * TURNS / 2 + value - 1)
    val scope = rememberCoroutineScope()
    val change by rememberUpdatedState(onChange)
    val center by remember {
        derivedStateOf {
            val row = list.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0
            list.firstVisibleItemIndex + 1 + if (row > 0) (list.firstVisibleItemScrollOffset.toFloat() / row).roundToInt() else 0
        }
    }
    LaunchedEffect(center) { change(center % count) }
    Box(
        Modifier.width(96.dp).height(ROW * 3).clearAndSetSemantics {
            contentDescription = label
            stateDescription = "${center % count}"
            progressBarRangeInfo = ProgressBarRangeInfo((center % count).toFloat(), 0f..(count - 1).toFloat(), count - 2)
            setProgress { t ->
                scope.launch { list.scrollToItem(center - center % count + t.roundToInt().coerceIn(0, count - 1) - 1) }
                true
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        Spacer(Modifier.fillMaxWidth().height(ROW).background(colors.track, RoundedCornerShape(20.dp)))
        LazyColumn(Modifier.height(ROW * 3), list, flingBehavior = rememberSnapFlingBehavior(list)) {
            items(count * TURNS) { i ->
                Box(
                    Modifier.fillMaxWidth().height(ROW).press(1f) { scope.launch { list.animateScrollToItem(i - 1) } },
                    contentAlignment = Alignment.Center,
                ) { T("%02d".format(i % count), type(30.0, FontWeight.Bold), if (i == center) colors.text else colors.muted, maxLines = 1) }
            }
        }
    }
}
