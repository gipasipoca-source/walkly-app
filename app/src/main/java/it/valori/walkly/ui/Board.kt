package it.valori.walkly.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.toOffset
import it.valori.walkly.Card
import it.valori.walkly.Cards
import it.valori.walkly.R
import it.valori.walkly.SliderHaptics
import it.valori.walkly.Slot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private const val HALF = "M9 5L4 12L9 19M15 5L20 12L15 19"
private const val WIDE = "M4 5L9 12L4 19M20 5L15 12L20 19"
private const val SHOWN = "M2 12S5.6 5.5 12 5.5S22 12 22 12S18.4 18.5 12 18.5S2 12 2 12ZM12 9A3 3 0 1 1 12 15A3 3 0 1 1 12 9Z"
private const val HIDDEN = "M2 12S5.6 5.5 12 5.5S22 12 22 12S18.4 18.5 12 18.5S2 12 2 12ZM12 9A3 3 0 1 1 12 15A3 3 0 1 1 12 9ZM4 4L20 20"

/** Dove sta ogni scheda e quale si sta trascinando. */
private class BoardState(private val scope: CoroutineScope) {
    var coordinates: LayoutCoordinates? = null
    val places = HashMap<Card, IntRect>()
    private val moving = HashMap<Card, Animatable<IntOffset, AnimationVector2D>>()

    var dragged by mutableStateOf<Card?>(null)

    /** Il dito, rispetto alla finestra: resta giusto anche mentre la pagina scorre. */
    var finger by mutableStateOf(Offset.Zero)
    private var grab = Offset.Zero

    /** La scheda su cui sta il dito: lo scambio avviene solo quando ci entra, così due schede non continuano a scambiarsi. */
    private var over: Card? = null

    /** Il dito sta sotto all'ultima scheda. */
    private var below = false
    private var settling = false

    /** Cresce a ogni nuova disposizione: dopo uno scambio si aspetta quella giusta prima di guardare dove sta il dito. */
    var laid = 0
    private var asked = 0

    fun local(): Offset = coordinates?.takeIf { it.isAttached }?.let { it.findRootCoordinates().let { root -> it.localPositionOf(root, finger) } } ?: Offset.Zero

    fun start(card: Card, at: Offset) {
        grab = at - (places[card] ?: return).topLeft.toOffset()
        over = null
        below = false
        settling = true
        asked = laid - 1
        dragged = card
    }

    fun drop() {
        val card = dragged ?: return
        moving[card] = Animatable((local() - grab).round(), IntOffset.VectorConverter)
        dragged = null
    }

    /** La scheda di cui prendere il posto, se il dito ci è appena entrato. */
    fun entered(): Card? {
        val card = dragged ?: return null
        if (settling && laid == asked) return null
        val p = local().round()
        // Sotto all'ultima scheda si va in fondo.
        val last = places.entries.maxByOrNull { it.value.bottom }
        val under = last != null && p.y >= last.value.bottom
        val now = if (under) last?.key?.takeIf { it != card }
        else places.entries.firstOrNull { it.key != card && it.value.contains(p) }?.key
        if (settling) {
            settling = false
            over = now
            below = under
            return null
        }
        if (now == over && under == below) return null
        over = now
        below = under
        settling = now != null
        asked = laid
        return now
    }

    /** Il punto in cui disegnare una scheda: sotto al dito, in viaggio verso il suo posto, o al suo posto. */
    fun position(card: Card, target: IntOffset, animate: Boolean): IntOffset {
        if (card == dragged) return (local() - grab).round()
        val a = moving.getOrPut(card) { Animatable(target, IntOffset.VectorConverter) }
        if (!animate) {
            if (a.value != target || a.targetValue != target) moving[card] = Animatable(target, IntOffset.VectorConverter)
            return target
        }
        if (a.targetValue != target) scope.launch { a.animateTo(target, tween(220, easing = CssEase)) }
        return a.value
    }
}

/**
 * Le schede di Passi. Tenendone premuta una si entra in modifica e la si trascina; in modifica ognuna ha i pulsanti
 * per la larghezza e per nasconderla. Due schede a metà larghezza vicine stanno sulla stessa riga, alte uguali.
 */
@Composable
fun Board(
    slots: List<Slot>,
    /** Le schede che adesso non hanno niente da mostrare. */
    absent: Set<Card>,
    editing: Boolean,
    scroll: ScrollState,
    onEditing: (Boolean) -> Unit,
    onSlots: (List<Slot>) -> Unit,
    name: @Composable (Card) -> String,
    content: @Composable (Slot) -> Unit,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val state = remember { BoardState(scope) }
    val shown = slots.filter { it.card !in absent && (editing || !it.hidden) }
    val current by rememberUpdatedState(slots)
    val edit by rememberUpdatedState(editing)
    val change by rememberUpdatedState(onSlots)
    val open by rememberUpdatedState(onEditing)

    fun follow() {
        val card = state.dragged ?: return
        state.entered()?.let {
            SliderHaptics.touch(view, HapticFeedbackConstants.CLOCK_TICK)
            change(Cards.move(current, card, it))
        }
    }

    // Vicino al bordo dello schermo la pagina scorre da sola, finché ce n'è.
    val edge by remember {
        derivedStateOf {
            val height = state.coordinates?.takeIf { it.isAttached }?.findRootCoordinates()?.size?.height
            if (state.dragged == null || height == null) 0
            else if (state.finger.y < height * 0.14f) -height / 130
            else if (state.finger.y > height * 0.84f) height / 130
            else 0
        }
    }
    LaunchedEffect(edge) {
        while (edge != 0) {
            withFrameNanos {}
            if (scroll.scrollBy(edge.toFloat()) == 0f) break
            follow()
        }
    }

    Layout(
        content = {
            for (slot in shown) key(slot.card) {
                Box(propagateMinConstraints = true) {
                    Box(Modifier.alpha(if (!editing || state.dragged == slot.card) 1f else if (slot.hidden) 0.2f else 0.55f), propagateMinConstraints = true) { content(slot) }
                    if (editing) Tools(
                        slot, name(slot.card), state.dragged == slot.card,
                        onWide = { onSlots(Cards.change(slots, slot.card) { it.copy(wide = !it.wide) }) },
                        onHide = { onSlots(Cards.change(slots, slot.card) { it.copy(hidden = !it.hidden) }) },
                        onStep = { by ->
                            shown.getOrNull(shown.indexOf(slot) + by)?.let { onSlots(Cards.move(slots, slot.card, it.card)) } != null
                        },
                        Modifier.matchParentSize(),
                    )
                }
            }
        },
        modifier = Modifier.padding(top = if (editing) 8.dp else 0.dp).fillMaxWidth().onGloballyPositioned { state.coordinates = it }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val card = state.places.entries.firstOrNull { it.value.contains(down.position.round()) }?.key ?: return@awaitEachGesture
                // Sul grafico un tocco o il dito che scorre leggono i valori: chi si muove prima del tempo non apre la modifica.
                val released = withTimeoutOrNull(if (edit) 220L else viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        val c = e.changes.firstOrNull { it.id == down.id } ?: break
                        if (!c.pressed || e.changes.size > 1 || (c.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                    }
                }
                if (released != null) return@awaitEachGesture
                fun point(c: PointerInputChange) {
                    val here = state.coordinates?.takeIf { it.isAttached } ?: return
                    state.finger = here.findRootCoordinates().localPositionOf(here, c.position)
                }
                point(down)
                state.start(card, down.position)
                SliderHaptics.touch(view, HapticFeedbackConstants.LONG_PRESS)
                if (!edit) open(true)
                try {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        // La pagina, i pulsanti e lo scorrimento fra le schede non vedono questo gesto.
                        e.changes.forEach { it.consume() }
                        val c = e.changes.firstOrNull { it.id == down.id } ?: break
                        if (!c.pressed) break
                        point(c)
                        follow()
                    }
                } finally {
                    state.drop()
                }
            }
        },
    ) { measurables, constraints ->
        val gap = 12.dp.roundToPx()
        val full = constraints.maxWidth
        val half = (full - gap) / 2
        val placed = ArrayList<Pair<androidx.compose.ui.layout.Placeable, IntOffset>>()
        val next = HashMap<Card, IntRect>()
        var y = 0
        var i = 0
        while (i < shown.size) {
            val pair = !shown[i].wide && i + 1 < shown.size && !shown[i + 1].wide
            val row = if (pair) listOf(i, i + 1) else listOf(i)
            val width = if (shown[i].wide) full else half
            // Due schede vicine sono alte uguali.
            val height = if (pair) row.maxOf { measurables[it].minIntrinsicHeight(width) } else null
            var tallest = 0
            row.forEachIndexed { n, k ->
                val p = measurables[k].measure(if (height == null) Constraints(width, width) else Constraints.fixed(width, height))
                val at = IntOffset(if (n == 0) 0 else full - half, y)
                placed += p to at
                next[shown[k].card] = IntRect(at, IntSize(p.width, p.height))
                tallest = maxOf(tallest, p.height)
            }
            y += tallest
            i += row.size
        }
        state.places.clear()
        state.places.putAll(next)
        state.laid++
        layout(full, y) {
            // Leggendolo qui, la scheda trascinata resta sotto al dito mentre la pagina scorre.
            if (state.dragged != null) scroll.value
            placed.forEachIndexed { n, (p, at) ->
                val card = shown[n].card
                val lifted = card == state.dragged
                p.placeWithLayer(state.position(card, at, editing), if (lifted) 1f else 0f) {
                    if (lifted) {
                        scaleX = 1.03f
                        scaleY = 1.03f
                    }
                }
            }
        }
    }
}

/** I pulsanti sopra a una scheda in modifica. Coprono la scheda, che così non risponde ai tocchi. */
@Composable
private fun Tools(slot: Slot, name: String, lifted: Boolean, onWide: () -> Unit, onHide: () -> Unit, onStep: (Int) -> Boolean, modifier: Modifier) {
    val up = str(R.string.cards_up)
    val down = str(R.string.cards_down)
    Box(
        modifier.pointerInput(Unit) { detectTapGestures { } }.padding(bottom = 12.dp)
            .glow(colors.accent, if (slot.hidden) 0.4f else 1f, if (lifted) 3.dp else 2.dp)
            .semantics {
                contentDescription = name
                customActions = listOf(CustomAccessibilityAction(up) { onStep(-1) }, CustomAccessibilityAction(down) { onStep(1) })
            },
        contentAlignment = Alignment.BottomEnd,
    ) {
        if (slot.card.sizes) Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tool(if (slot.wide) WIDE else HALF, str(if (slot.wide) R.string.cards_half else R.string.cards_wide) + ", " + name, onWide)
            Tool(if (slot.hidden) HIDDEN else SHOWN, str(if (slot.hidden) R.string.cards_show else R.string.cards_hide) + ", " + name, onHide)
        }
    }
}

@Composable
private fun Tool(icon: String, spoken: String, action: () -> Unit) {
    val view = LocalView.current
    val onClick = {
        SliderHaptics.touch(view, HapticFeedbackConstants.CONTEXT_CLICK)
        action()
    }
    Box(
        Modifier.press(onClick = onClick).size(44.dp).background(colors.accent, RoundedCornerShape(22.dp))
            .clearAndSetSemantics { contentDescription = spoken; onClick { onClick(); true } },
        contentAlignment = Alignment.Center,
    ) { LineIcon(icon, Color.White) }
}

/** Il contorno acceso di una scheda in modifica: una linea piena e un alone che sfuma, dentro allo spazio fra le schede. */
private fun Modifier.glow(color: Color, strength: Float, line: Dp) = drawBehind {
    fun ring(width: Dp, alpha: Float) = drawRoundRect(
        color.copy(alpha = alpha * strength), cornerRadius = CornerRadius(28.dp.toPx()), style = Stroke(width.toPx()),
    )
    for (i in 6 downTo 1) ring(line + (i * 1.6f).dp, 0.10f)
    ring(line, 1f)
}
