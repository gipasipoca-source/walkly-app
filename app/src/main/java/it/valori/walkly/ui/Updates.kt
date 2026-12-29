package it.valori.walkly.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import it.valori.walkly.Format
import it.valori.walkly.R
import it.valori.walkly.Lang
import it.valori.walkly.update.Phase
import it.valori.walkly.update.Problem
import it.valori.walkly.update.ReleaseNotes
import it.valori.walkly.update.UpdateState
import it.valori.walkly.update.WhatsNew

class UpdateActions(
    val onCheck: () -> Unit, val onOpen: () -> Unit, val onNews: () -> Unit, val onAuto: (Boolean) -> Unit, val onNotify: (Boolean) -> Unit,
    /** Il permesso delle notifiche: null se c'è già. */
    val onAllow: (() -> Unit)?,
)

/** La scheda Aggiornamenti di Voltly, in Dettagli. */
@Composable
fun UpdateCard(s: UpdateState, hasNews: Boolean, act: UpdateActions) {
    Heading(str(R.string.app_updates))
    PadCard {
        T(str(R.string.update_current, s.installed), type(15.0), colors.label)
        val (text, ink) = when {
            s.checking -> str(R.string.update_checking) to colors.muted
            s.error != null -> (str(R.string.update_failed) + if (s.error.isEmpty()) "" else " (${s.error})") to colors.low
            s.available -> str(R.string.update_available, s.latest) to colors.accent
            s.checkedAt > 0 -> str(R.string.update_none) to colors.ok
            else -> "" to colors.muted
        }
        if (text.isNotEmpty()) T(text, type(15.0, FontWeight.SemiBold), ink, Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite })
        T(
            str(R.string.update_last, if (s.checkedAt > 0) Format.stamp(LocalText.current, s.checkedAt) else str(R.string.never)),
            type(13.0), colors.muted, Modifier.padding(top = 4.dp, bottom = 4.dp),
        )
        if (s.available) Btn(str(R.string.faces_install), onClick = act.onOpen)
        Btn(str(if (s.checking) R.string.update_checking else R.string.update_check), secondary = s.available, enabled = !s.checking, onClick = act.onCheck)
        if (hasNews) Btn(str(R.string.news_this), secondary = true, onClick = act.onNews)
        Column(Modifier.padding(top = 8.dp)) {
            Toggle(str(R.string.update_auto), s.auto, true, act.onAuto)
            if (s.auto) Toggle(str(R.string.update_notify), s.notify, false, act.onNotify)
        }
        Note(str(R.string.update_note))
        if (s.auto && s.notify && act.onAllow != null) Btn(str(R.string.update_allow), secondary = true, onClick = act.onAllow)
    }
}

/** L'aggiornamento: note, avanzamento, errori. I pulsanti cambiano con lo stato dello scaricamento. */
@Composable
fun UpdateDialog(
    s: UpdateState, onStart: () -> Unit, onInstall: () -> Unit, onSettings: () -> Unit, onCancel: () -> Unit, onLater: () -> Unit, onPage: () -> Unit,
) {
    val lang = Lang.get(LocalText.current)
    val back = if (s.phase == Phase.DOWNLOADING || s.phase == Phase.PERMISSION) onCancel else onLater
    val title = when (s.phase) {
        Phase.PERMISSION -> R.string.update_permission
        Phase.FAILED -> R.string.update_broken
        else -> R.string.update_title
    }
    Sheet(str(title), back, dismiss = s.phase != Phase.DOWNLOADING, body = {
        if (s.phase != Phase.PERMISSION && s.phase != Phase.FAILED) T(str(R.string.update_text, s.latest), type(15.0, line = 1.5), colors.label)
        when (s.phase) {
            Phase.IDLE -> if (s.apk == null) T(str(R.string.update_err_missing), type(15.0, line = 1.5), colors.low, Modifier.padding(top = 6.dp))
            else ReleaseNotes.of(s.notes, lang).takeIf { it.isNotEmpty() }?.let { T(it, type(14.0, line = 1.5), colors.muted, Modifier.padding(top = 12.dp)) }
            Phase.DOWNLOADING -> {
                Box(
                    Modifier.padding(top = 14.dp, bottom = 8.dp).fillMaxWidth().height(14.dp).background(colors.track, RoundedCornerShape(7.dp))
                        .semantics { progressBarRangeInfo = ProgressBarRangeInfo(s.percent / 100f, 0f..1f) },
                ) { Box(Modifier.fillMaxWidth(s.percent / 100f).fillMaxHeight().background(colors.accent, RoundedCornerShape(7.dp))) }
                T(str(R.string.update_downloading, s.percent), type(15.0, FontWeight.SemiBold), colors.label)
            }
            Phase.READY -> T(str(R.string.update_ready), type(15.0, line = 1.5), colors.label, Modifier.padding(top = 6.dp))
            Phase.PERMISSION -> T(str(R.string.update_permission_text), type(15.0, line = 1.5), colors.label)
            Phase.FAILED -> T(str(error(s.problem)), type(15.0, line = 1.5), colors.low)
        }
    }) {
        val later = str(R.string.update_later)
        when (s.phase) {
            Phase.IDLE -> if (s.apk == null) Buttons(later, onLater) else Buttons(later, onLater, str(R.string.update_get), onStart)
            Phase.DOWNLOADING -> Buttons(str(R.string.cancel), onCancel)
            Phase.READY -> Buttons(later, onLater, str(R.string.faces_install), onInstall)
            Phase.PERMISSION -> Buttons(str(R.string.cancel), onCancel, str(R.string.update_settings), onSettings)
            Phase.FAILED -> Buttons(str(R.string.close), onLater, str(R.string.update_retry), onStart)
        }
        val stuck = s.phase == Phase.IDLE && s.apk == null || s.phase == Phase.FAILED && (s.fails >= 2 || s.problem == Problem.MISSING)
        if (stuck) Box(Modifier.padding(top = 12.dp).fillMaxWidth().press(onClick = onPage).padding(12.dp), contentAlignment = Alignment.Center) {
            T(str(R.string.update_page), type(14.0, FontWeight.Bold), colors.accent)
        }
    }
}

private fun error(p: Problem?) = when (p) {
    Problem.NETWORK -> R.string.update_err_network
    Problem.SPACE -> R.string.update_err_space
    Problem.RATE -> R.string.update_err_rate
    Problem.MISSING -> R.string.update_err_missing
    Problem.CORRUPT -> R.string.update_err_corrupt
    Problem.OLD -> R.string.update_err_old
    Problem.SIGNATURE -> R.string.update_err_signature
    else -> R.string.update_err_other
}

/** Le novità dopo un aggiornamento, dalla versione più recente. */
@Composable
fun NewsDialog(news: List<WhatsNew.Entry>, onClose: () -> Unit, onRead: () -> Unit) {
    val res = LocalText.current.resources
    Sheet(str(R.string.news_title, news.first().version), onClose, body = {
        news.forEachIndexed { i, entry ->
            if (i > 0) T(str(R.string.news_title, entry.version), type(15.0, FontWeight.Bold), colors.text, Modifier.padding(top = 6.dp, bottom = 8.dp))
            for (line in res.getStringArray(entry.items)) Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                T("•", type(15.0, line = 1.5), colors.accent)
                T(line, type(15.0, line = 1.5), colors.label)
            }
        }
    }) {
        Row(Modifier.padding(top = 16.dp)) { Choice(str(R.string.news_read), colors.accent, androidx.compose.ui.graphics.Color.White, Modifier.weight(1f), onRead) }
    }
}

@Composable
private fun Buttons(cancel: String, onCancel: () -> Unit, action: String? = null, onAction: () -> Unit = {}) =
    Row(Modifier.padding(top = 16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Choice(cancel, colors.track, colors.text, Modifier.weight(1f), onCancel)
        if (action != null) Choice(action, colors.accent, androidx.compose.ui.graphics.Color.White, Modifier.weight(1f), onAction)
    }

/** Una finestra al centro: il testo scorre se è lungo, i pulsanti restano in vista. */
@Composable
private fun Sheet(title: String, onBack: () -> Unit, dismiss: Boolean = true, body: @Composable ColumnScope.() -> Unit, buttons: @Composable ColumnScope.() -> Unit) {
    Dialog(onBack, DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = dismiss)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0.5f) }
        val shape = RoundedCornerShape(28.dp)
        Column(
            Modifier.padding(horizontal = 20.dp, vertical = 40.dp).widthIn(max = 420.dp).fillMaxWidth().heightIn(max = 680.dp)
                .background(colors.card, shape).border(1.dp, colors.edge, shape).padding(22.dp),
        ) {
            T(title, type(18.0, FontWeight.Bold, line = 1.3), colors.text, Modifier.padding(bottom = 10.dp).semantics { heading() })
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), content = body)
            buttons()
        }
    }
}
