package it.valori.walkly.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.valori.walkly.Lang
import it.valori.walkly.R
import it.valori.walkly.watch.FaceChange
import it.valori.walkly.watch.FaceFile
import it.valori.walkly.watch.FaceInstall
import it.valori.walkly.watch.WatchState
import it.valori.walkly.watch.WatchStatus
import kotlinx.coroutines.delay

/** Le watchface installate sull'orologio: si tocca quella da usare. Attiva è solo quella che l'orologio dà per attiva. */
@Composable
fun FacesScreen(state: WatchState, onAsk: () -> Unit, onWatch: () -> Unit, onPick: (String) -> Unit, onFile: () -> Unit, onLink: (String) -> Unit) {
    val ready = state.status == WatchStatus.READY
    LaunchedEffect(ready) { if (ready) onAsk() }
    if (!ready) {
        Reminder(str(if (state.busy) R.string.watch_connecting else R.string.watch_away), str(R.string.connect), onWatch)
        PadCard { Note(str(R.string.faces_away)) }
        return
    }

    val list = state.faces
    if (list.isNullOrEmpty()) {
        var late by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { delay(10_000L); late = true }
        PadCard { Note(str(if (late || list != null) R.string.faces_none else R.string.faces_reading)) }
        return
    }

    val waiting = state.faceChange == FaceChange.WAITING
    if (state.faceChange != FaceChange.NONE) PadCard {
        T(
            str(if (waiting) R.string.faces_waiting else R.string.faces_unconfirmed),
            type(14.0, FontWeight.SemiBold, line = 1.4), if (waiting) colors.text else colors.low,
        )
    }

    ListCard {
        list.forEachIndexed { i, face ->
            if (i > 0) Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
            Row(
                Modifier.selectable(face.active, remember { MutableInteractionSource() }, null, !waiting, Role.RadioButton) { if (!face.active) onPick(face.id) }
                    .fillMaxWidth().padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                T(face.name.ifEmpty { str(R.string.faces_unnamed, face.id) }, type(15.0, if (face.active) FontWeight.SemiBold else FontWeight.Normal), if (face.active) colors.text else colors.label, Modifier.weight(1f))
                if (face.active) T(str(R.string.faces_active), type(15.0, FontWeight.SemiBold), colors.ok)
            }
        }
    }
    PadCard { Note(str(R.string.faces_note)) }

    Heading(str(R.string.faces_more))
    PadCard {
        Note(str(R.string.faces_more_note))
        Btn(str(R.string.faces_file), onClick = onFile)
    }
    ListCard {
        ListRow(str(R.string.faces_site1), "watchfaces.ihassn.com ›", true) { onLink("https://watchfaces.ihassn.com/") }
        ListRow(str(R.string.faces_site2), "GitHub ›") { onLink("https://github.com/christiancabrero/redmi-watch-6-watchfaces-pack/tree/main/build") }
    }
}

/** Il file scelto: [file] null = non ancora letto, oppure [problem] dice perché non va bene. */
@Composable
fun FaceFileScreen(state: WatchState, file: FaceFile?, problem: Int?, onFile: () -> Unit, onInstall: (FaceFile) -> Unit, onList: () -> Unit) {
    val c = LocalText.current
    if (file == null) {
        PadCard {
            if (problem == null) return@PadCard Note(str(R.string.faces_file_reading))
            T(str(problem), type(15.0, FontWeight.SemiBold, line = 1.5), colors.low)
            Btn(str(R.string.faces_file_other), secondary = true, onClick = onFile)
        }
        return
    }

    val name = file.name.ifEmpty { str(R.string.faces_unnamed, file.id) }
    var asking by remember { mutableStateOf(false) }
    if (asking) Confirm(str(R.string.faces_ask_title), str(R.string.faces_ask_text), str(R.string.faces_install), onCancel = { asking = false }) {
        asking = false
        onInstall(file)
    }

    PadCard {
        file.preview?.let { pixels ->
            val image = remember(file) { Bitmap.createBitmap(pixels, file.width, file.height, Bitmap.Config.ARGB_8888).asImageBitmap() }
            Image(
                image, str(R.string.faces_preview, name),
                Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp).width(180.dp).aspectRatio(file.width / file.height.toFloat())
                    .clip(RoundedCornerShape(42.dp)).background(Color.Black),
            )
        }
        T(name, type(18.0, FontWeight.Bold, line = 1.3), colors.text)
        Note(str(R.string.faces_size, String.format(Lang.locale(c), "%.1f", file.data.size / 1_048_576.0)), Modifier.padding(top = 4.dp))
    }

    val install = state.faceInstall
    val ready = state.status == WatchStatus.READY
    PadCard {
        if (install != null) {
            val (text, tone) = when (install.step) {
                FaceInstall.Step.SENDING -> str(R.string.faces_sending, install.percent) to colors.text
                FaceInstall.Step.CHECKING -> str(R.string.faces_checking) to colors.text
                FaceInstall.Step.DONE -> str(R.string.faces_done) to colors.ok
                FaceInstall.Step.REFUSED -> str(R.string.faces_refused) to colors.low
                FaceInstall.Step.FAILED -> str(R.string.faces_failed) to colors.low
                FaceInstall.Step.UNCONFIRMED -> str(R.string.faces_unlisted) to colors.low
            }
            T(text, type(15.0, FontWeight.SemiBold, line = 1.5), tone)
            if (install.busy) {
                Box(Modifier.padding(top = 14.dp).fillMaxWidth().height(8.dp).background(colors.track, CircleShape)) {
                    Box(Modifier.fillMaxWidth(install.percent / 100f).height(8.dp).background(colors.accent, CircleShape))
                }
                Note(str(R.string.faces_sending_note), Modifier.padding(top = 12.dp))
                return@PadCard
            }
            if (install.step == FaceInstall.Step.DONE || install.step == FaceInstall.Step.UNCONFIRMED) return@PadCard Btn(str(R.string.faces_open_list), onClick = onList)
        }
        val low = (state.battery ?: 0) < MIN_BATTERY
        val there = state.faces?.any { it.id == file.id } == true
        val stop = when {
            !ready -> R.string.faces_away
            state.faces == null -> R.string.faces_reading
            there -> R.string.faces_there
            low -> R.string.faces_battery
            else -> null
        }
        Note(str(stop ?: R.string.faces_risk), if (install != null) Modifier.padding(top = 10.dp) else Modifier)
        Btn(str(R.string.faces_install), enabled = stop == null) { asking = true }
        Btn(str(R.string.faces_file_other), secondary = true, onClick = onFile)
    }
}

private const val MIN_BATTERY = 30
