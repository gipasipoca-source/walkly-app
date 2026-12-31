package it.valori.walkly.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.valori.walkly.Lang
import it.valori.walkly.R
import it.valori.walkly.watch.FaceChange
import it.valori.walkly.watch.FaceEdit
import it.valori.walkly.watch.FaceFile
import it.valori.walkly.watch.FaceGallery
import it.valori.walkly.watch.FaceInstall
import it.valori.walkly.watch.FaceKit
import it.valori.walkly.watch.WatchFace
import it.valori.walkly.watch.WatchState
import it.valori.walkly.watch.WatchStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Le watchface installate sull'orologio: si tocca quella da usare. Attiva è solo quella che l'orologio dà per attiva. */
@Composable
fun FacesScreen(state: WatchState, onAsk: () -> Unit, onWatch: () -> Unit, onPick: (String) -> Unit, onRemove: (String) -> Unit, onGallery: () -> Unit, onFile: () -> Unit, onLink: (String) -> Unit,
    /** Le watchface di cui si può cambiare il colore. */
    colorable: Set<String> = emptySet(), onColor: (WatchFace) -> Unit = {},
    /** Quelle disegnate per Walkly, già nell'app. */
    own: List<FaceGallery.Entry> = emptyList(), preview: suspend (FaceGallery.Entry) -> Bitmap? = { null }, onOwn: (FaceGallery.Entry) -> Unit = {},
) {
    val ready = state.status == WatchStatus.READY
    LaunchedEffect(ready) { if (ready) onAsk() }
    if (!ready) {
        Reminder(str(if (state.busy) R.string.watch_connecting else R.string.watch_away), str(R.string.connect), onClick = onWatch)
        PadCard {
            Note(str(R.string.faces_away))
            Btn(str(R.string.gallery_open), secondary = true, onClick = onGallery)
        }
        return
    }

    val list = state.faces
    if (list.isNullOrEmpty()) {
        var late by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { delay(10_000L); late = true }
        PadCard { Note(str(if (late || list != null) R.string.faces_none else R.string.faces_reading)) }
        return
    }

    var removing by remember { mutableStateOf<WatchFace?>(null) }
    var asked by remember { mutableStateOf<String?>(null) }
    removing?.let { face ->
        val name = face.name.ifEmpty { str(R.string.faces_unnamed, face.id) }
        Confirm(str(R.string.faces_remove_title), str(R.string.faces_remove_text, name), str(R.string.faces_remove), onCancel = { removing = null }) {
            removing = null
            asked = face.id
            onRemove(face.id)
        }
    }

    val waiting = state.faceChange.busy
    // L'attesa si vede nella riga toccata: una scheda qui sopra sposterebbe l'elenco.
    if (state.faceChange != FaceChange.NONE && !(waiting && list.any { it.id == asked })) PadCard {
        T(
            str(
                when (state.faceChange) {
                    FaceChange.WAITING -> R.string.faces_waiting
                    FaceChange.REMOVING -> R.string.faces_removing
                    FaceChange.KEPT -> R.string.faces_kept
                    else -> R.string.faces_unconfirmed
                },
            ),
            type(14.0, FontWeight.SemiBold, line = 1.4), if (waiting) colors.text else colors.low,
        )
    }

    ListCard {
        list.forEachIndexed { i, face ->
            if (i > 0) Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
            Row(
                Modifier.selectable(face.active, remember { MutableInteractionSource() }, null, !waiting, Role.RadioButton) { if (!face.active) { asked = face.id; onPick(face.id) } }
                    .fillMaxWidth().heightIn(min = 60.dp).padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                T(face.name.ifEmpty { str(R.string.faces_unnamed, face.id) }, type(15.0, if (face.active) FontWeight.SemiBold else FontWeight.Normal), if (face.active) colors.text else colors.label, Modifier.weight(1f))
                if (waiting && face.id == asked) return@Row T(str(R.string.faces_wait), type(14.0, FontWeight.SemiBold), colors.muted)
                if (face.id in colorable) T(
                    str(R.string.face_hue), type(14.0, FontWeight.SemiBold), colors.accent,
                    Modifier.press(enabled = !waiting) { onColor(face) }.padding(vertical = 4.dp),
                )
                if (face.active) T(str(R.string.faces_active), type(15.0, FontWeight.SemiBold), colors.ok)
                else if (face.removable) T(
                    str(R.string.faces_remove), type(14.0, FontWeight.SemiBold), colors.low,
                    Modifier.press(enabled = !waiting && state.faceInstall?.busy != true) { removing = face }.padding(vertical = 4.dp),
                )
            }
        }
    }
    PadCard { Note(str(R.string.faces_note) + if (colorable.isEmpty()) "" else "\n\n" + str(R.string.faces_color_note)) }

    if (own.isNotEmpty()) {
        Heading(str(R.string.faces_own))
        PadCard {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { FaceCards(own, preview, onOwn) }
            Note(str(R.string.faces_own_note), Modifier.padding(top = 14.dp))
        }
    }

    Heading(str(R.string.faces_more))
    PadCard {
        Note(str(R.string.gallery_intro))
        Btn(str(R.string.gallery_open), onClick = onGallery)
    }
    PadCard {
        Note(str(R.string.faces_more_note))
        Btn(str(R.string.faces_file), secondary = true, onClick = onFile)
    }
    ListCard {
        ListRow(str(R.string.faces_site2), "GitHub ›", true) { onLink("https://github.com/christiancabrero/redmi-watch-6-watchfaces-pack/tree/main/build") }
    }
}

/**
 * La watchface scelta: [file] null = non ancora letta, oppure [problem] dice perché non va bene.
 * [kit] permette di modificarla prima di installarla; null se è fatta in un modo che Walkly non sa cambiare.
 */
@Composable
fun FaceFileScreen(
    state: WatchState, file: FaceFile?, problem: Int?, onFile: () -> Unit, onInstall: (FaceFile, FaceEdit) -> Unit, onList: () -> Unit,
    kit: FaceKit? = null,
    /** Quanto è arrivato di quella che si sta scaricando, in percento. */
    percent: Int? = null,
    /** Riprova a scaricarla; null = è un file del telefono. */
    onAgain: (() -> Unit)? = null,
    /** La foto scelta come sfondo, già ritagliata. */
    photo: IntArray? = null, onPhoto: () -> Unit = {}, onNoPhoto: () -> Unit = {},
    /** Come si parte, se se ne cambia una già sull'orologio; null = è una nuova. */
    again: FaceEdit? = null,
) {
    val c = LocalText.current
    if (file == null) {
        PadCard {
            if (problem == null) {
                Note(if (percent != null) str(R.string.gallery_loading, percent) else str(R.string.faces_file_reading))
                if (percent != null) Bar(percent)
                return@PadCard
            }
            T(str(problem), type(15.0, FontWeight.SemiBold, line = 1.5), colors.low)
            if (onAgain != null) Btn(str(R.string.gallery_again), secondary = true, onClick = onAgain)
            else Btn(str(R.string.faces_file_other), secondary = true, onClick = onFile)
        }
        return
    }

    val name = file.name.ifEmpty { str(R.string.faces_unnamed, file.id) }
    var hue by remember(file) { mutableIntStateOf(again?.hue ?: 0) }
    var color by remember(file) { mutableIntStateOf(again?.color ?: 100) }
    var light by remember(file) { mutableIntStateOf(again?.light ?: 60) }
    var paint by remember(file) { mutableStateOf(again?.paint) }
    // Personalizzabile: la barra resta aperta anche se capita su uno dei colori pronti.
    var own by remember(file) { mutableStateOf(again?.paint?.let { it !in FaceKit.PAINTS } == true) }
    var wheel by remember(file) { mutableIntStateOf(again?.paint?.takeIf { it !in FaceKit.PAINTS }?.let(::degrees) ?: 180) }
    val edit = remember(hue, color, light, photo, paint) { FaceEdit(hue, color, light, photo, paint) }
    val id = remember(edit, kit) { kit?.id(edit) ?: file.id }
    val ownName = str(R.string.faces_own_name, name)
    // Preparare il file modificato richiede qualche secondo.
    var making by remember(file) { mutableStateOf(false) }
    var broken by remember(file) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    var asking by remember { mutableStateOf(false) }
    if (asking) Confirm(str(R.string.faces_ask_title), str(R.string.faces_ask_text), str(R.string.faces_install), onCancel = { asking = false }) {
        asking = false
        broken = false
        if (kit == null || edit.none) onInstall(file, FaceEdit())
        else scope.launch {
            making = true
            val made = withContext(Dispatchers.Default) { kit.build(edit, ownName) }
            making = false
            if (made == null) broken = true else onInstall(made, edit)
        }
    }

    PadCard {
        val pixels by produceState(file.preview, file, kit, edit) { value = if (kit == null || edit.none) file.preview else withContext(Dispatchers.Default) { kit.render(edit) } }
        pixels?.let { colors ->
            val image = remember(colors) { Bitmap.createBitmap(colors, file.width, file.height, Bitmap.Config.ARGB_8888).asImageBitmap() }
            Image(
                image, str(R.string.faces_preview, name),
                Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp).width(180.dp).aspectRatio(file.width / file.height.toFloat())
                    .clip(RoundedCornerShape(42.dp)).background(Color.Black),
            )
        }
        T(if (edit.none) name else ownName, type(18.0, FontWeight.Bold, line = 1.3), colors.text)
        Note(str(R.string.faces_size, String.format(Lang.locale(c), "%.1f", file.data.size / 1_048_576.0)), Modifier.padding(top = 4.dp))
    }

    // Mentre parte, le modifiche non cambierebbero più niente.
    if (again != null) PadCard { Note(str(R.string.face_again_note)) }
    val locked = making || state.faceInstall?.busy == true
    if (kit != null && !locked) {
        Heading(str(R.string.face_edit))
        PadCard {
            val chosen = when {
                own -> R.string.tint_own
                paint != null -> TINTS[FaceKit.PAINTS.indexOf(paint)]
                hue != 0 -> R.string.tint_own
                else -> R.string.face_original
            }
            Labeled(str(R.string.face_hue), str(chosen))
            Tints(paint.takeIf { !own }, own, onOwn = { hue = 0; own = true; paint = FaceKit.wheel(wheel) }) { hue = 0; own = false; paint = it }
            if (own) Slider(wheel, 0, 360 - FaceKit.WHEEL_STEP, FaceKit.WHEEL_STEP, str(R.string.tint_own), "$wheel°", RAINBOW) { wheel = it; paint = FaceKit.wheel(it) }
            Labeled(str(R.string.face_color), "$color%", Modifier.padding(top = 18.dp))
            Slider(color, 0, 200, 10, str(R.string.face_color), "$color%") { color = it }
            if (kit.takesPhoto) {
                if (photo != null) {
                    Labeled(str(R.string.face_light), "$light%", Modifier.padding(top = 18.dp))
                    Slider(light, 10, 100, 5, str(R.string.face_light), "$light%") { light = it }
                }
                Btn(str(if (photo == null) R.string.face_photo else R.string.face_photo_other), secondary = true, onClick = onPhoto)
                if (photo != null) Btn(str(R.string.face_photo_none), secondary = true, onClick = onNoPhoto)
            }
            if (!edit.none) Btn(str(R.string.face_reset), secondary = true) { hue = 0; paint = null; own = false; color = 100; light = 60; onNoPhoto() }
            Note(str(if (kit.takesPhoto) R.string.face_edit_note else R.string.face_edit_no_photo), Modifier.padding(top = 12.dp))
        }
    } else if (kit == null) PadCard { Note(str(R.string.face_fixed)) }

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
                Bar(install.percent)
                Note(str(R.string.faces_sending_note), Modifier.padding(top = 12.dp))
                return@PadCard
            }
            if (install.step == FaceInstall.Step.DONE || install.step == FaceInstall.Step.UNCONFIRMED) return@PadCard Btn(str(R.string.faces_open_list), onClick = onList)
        }
        val low = (state.battery ?: 0) < MIN_BATTERY
        val there = state.faces?.any { it.id == id } == true
        val stop = when {
            !ready -> R.string.faces_away
            state.faces == null -> R.string.faces_reading
            there -> R.string.faces_there
            low -> R.string.faces_battery
            else -> null
        }
        Note(str(stop ?: R.string.faces_risk), if (install != null) Modifier.padding(top = 10.dp) else Modifier)
        if (broken) T(str(R.string.face_broken), type(14.0, FontWeight.SemiBold, line = 1.4), colors.low, Modifier.padding(top = 10.dp))
        Btn(str(if (making) R.string.face_making else R.string.faces_install), enabled = stop == null && !making) { asking = true }
        if (onAgain == null) Btn(str(R.string.faces_file_other), secondary = true, enabled = !making, onClick = onFile)
    }
}

@Composable
private fun Bar(percent: Int) = Box(Modifier.padding(top = 14.dp).fillMaxWidth().height(8.dp).background(colors.track, CircleShape)) {
    Box(Modifier.fillMaxWidth(percent / 100f).height(8.dp).background(colors.fill, CircleShape))
}

/** Personalizzabile, poi i colori pronti. */
@Composable
private fun Tints(selected: Int?, own: Boolean, onOwn: () -> Unit, onSelect: (Int) -> Unit) {
    for (row in (listOf<Int?>(null) + FaceKit.PAINTS).chunked(4)) Row(Modifier.padding(top = 10.dp).fillMaxWidth()) {
        for (one in row) {
            val on = if (one == null) own else one == selected
            val name = str(if (one == null) R.string.tint_own else TINTS[FaceKit.PAINTS.indexOf(one)])
            Box(
                Modifier.weight(1f).height(48.dp)
                    .selectable(on, remember { MutableInteractionSource() }, null, true, Role.RadioButton) { if (one == null) onOwn() else onSelect(one) }
                    .semantics { contentDescription = name },
                contentAlignment = Alignment.Center,
            ) {
                if (on) Box(Modifier.size(46.dp).border(3.dp, colors.text, CircleShape))
                val round = Modifier.size(34.dp)
                Box((if (one == null) round.background(WHEEL, CircleShape) else round.background(Color(OPAQUE or one), CircleShape)).border(1.dp, colors.text.copy(alpha = 0.15f), CircleShape))
            }
        }
    }
}

/** I nomi di [FaceKit.PAINTS], nello stesso ordine. */
private val TINTS = listOf(R.string.tint_white, R.string.tint_green, R.string.tint_orange, R.string.tint_cyan, R.string.tint_red, R.string.tint_purple, R.string.tint_blue)
private const val OPAQUE = 0xFF shl 24
private val ALL = (0..360 step 60).map { Color(OPAQUE or FaceKit.wheel(it)) }
private val WHEEL = Brush.sweepGradient(ALL)
private val RAINBOW = Brush.horizontalGradient(ALL)

/** Il punto della ruota di un colore personalizzato. */
private fun degrees(paint: Int): Int {
    val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(OPAQUE or paint, it) }
    return (hsv[0] / FaceKit.WHEEL_STEP).roundToInt() * FaceKit.WHEEL_STEP % 360
}

/** Il nome di un cursore e il suo valore. */
@Composable
private fun Labeled(label: String, value: String, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth()) {
    T(label, type(15.0), colors.label, Modifier.weight(1f))
    T(value, type(15.0, FontWeight.SemiBold), colors.text)
}

private const val MIN_BATTERY = 30
