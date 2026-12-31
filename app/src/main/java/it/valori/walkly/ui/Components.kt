package it.valori.walkly.ui

import android.graphics.BlurMaskFilter
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import it.valori.walkly.SliderHaptics
import kotlin.math.roundToInt
import it.valori.walkly.R

internal val CardShape = RoundedCornerShape(28.dp)

/** La curva "ease" del CSS, usata dalla barra di Voltly. */
internal val CssEase = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)

/** Ombra come box-shadow del CSS: spostamento y, sfocatura, opacità; mai sotto la scheda. */
fun Modifier.cssShadow(radius: Dp, y: Dp, blur: Dp, alpha: Float): Modifier = this.drawBehind {
    val r = radius.toPx().coerceAtMost(size.minDimension / 2)
    val hole = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r))) }
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.Black.copy(alpha = alpha).toArgb()
        // Nel CSS la deviazione è metà della sfocatura; BlurMaskFilter usa 0,57735 * raggio + 0,5.
        maskFilter = BlurMaskFilter(((blur.toPx() / 2 - 0.5f) / 0.57735f).coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL)
    }
    clipPath(hole, ClipOp.Difference) {
        drawIntoCanvas {
            it.nativeCanvas.drawRoundRect(0f, y.toPx(), size.width, size.height + y.toPx(), r, r, paint)
        }
    }
}

@Composable
private fun Modifier.surface(): Modifier = this
    .cssShadow(28.dp, 2.dp, 12.dp, 0.04f)
    .background(colors.card, CardShape)
    .border(1.dp, colors.edge, CardShape)

/** Tocco senza onda: l'elemento diventa trasparente mentre è premuto, come in Voltly. */
@Composable
fun Modifier.press(alpha: Float = 0.6f, enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    return this
        .alpha(if (pressed) alpha else 1f)
        .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
}

@Composable
fun T(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE, align: TextAlign = TextAlign.Unspecified) =
    BasicText(text, modifier, style.copy(color = color, textAlign = align, fontStyle = if (colors.sport && (style.fontWeight?.weight ?: 0) >= 700) FontStyle.Italic else style.fontStyle), overflow = TextOverflow.Ellipsis, maxLines = maxLines)

/** Scheda con imbottitura di 22 dp su ogni lato. */
@Composable
fun PadCard(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.padding(bottom = 14.dp).fillMaxWidth().surface().padding(22.dp), content = content)

/** Scheda con le righe di un elenco. */
@Composable
fun ListCard(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.padding(bottom = 14.dp).fillMaxWidth().surface().padding(horizontal = 22.dp, vertical = 6.dp), content = content)

/** Titolo di sezione. */
@Composable
fun Heading(text: String) =
    T(text, type(14.0, FontWeight.Bold), colors.muted, Modifier.padding(start = 22.dp, end = 22.dp, top = 8.dp, bottom = 9.dp))

/** Riga di un elenco: etichetta a sinistra, valore a destra, linea sopra (tranne la prima). */
@Composable
fun ListRow(label: String, value: String, first: Boolean = false, valueColor: Color = colors.accent, onClick: (() -> Unit)? = null) {
    if (!first) Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
    Row(
        (if (onClick != null) Modifier.press(0.55f, onClick = onClick) else Modifier).fillMaxWidth().padding(vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(label, type(15.0), colors.label, Modifier.weight(1f))
        T(value, type(15.0, FontWeight.SemiBold), valueColor, Modifier.widthIn(max = 190.dp), align = TextAlign.End)
    }
}

/** Riga di un elenco con un interruttore: si tocca in un punto qualsiasi. */
@Composable
fun Toggle(label: String, on: Boolean, first: Boolean, onChange: (Boolean) -> Unit) {
    if (!first) Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
    Row(
        Modifier.toggleable(on, remember { MutableInteractionSource() }, indication = null, role = Role.Switch, onValueChange = onChange)
            .fillMaxWidth().padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(label, type(15.0), colors.label, Modifier.weight(1f))
        SwitchMark(on)
    }
}

/** L'interruttore disegnato: chi lo contiene gestisce il tocco. */
@Composable
fun SwitchMark(on: Boolean) {
    val slide by animateFloatAsState(if (on) 1f else 0f, tween(200, easing = CssEase), label = "interruttore")
    val off = colors.track
    val accent = colors.fill
    val ink = colors.ink
    Canvas(Modifier.size(46.dp, 26.dp)) {
        drawRoundRect(lerp(off, accent, slide), cornerRadius = CornerRadius(size.height / 2))
        val r = size.height / 2
        drawCircle(lerp(Color.White, ink, slide), r - 3.dp.toPx(), Offset(r + (size.width - size.height) * slide, r))
    }
}

/** Riga con etichetta e valore sopra un cursore. */
@Composable
fun ValueRow(label: String, value: String) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        T(label, type(15.0), colors.label, Modifier.weight(1f))
        T(value, type(15.0, FontWeight.SemiBold), colors.accent)
    }

/** Scheda piccola: etichetta e valore; sotto, se serve, il motivo per cui il dato manca o quando è stato misurato. */
@Composable
fun Tile(label: String, value: String, note: String?, modifier: Modifier = Modifier, icon: String?, onClick: (() -> Unit)? = null) {
    Column(
        (if (onClick != null) modifier.press(0.55f, onClick = onClick) else modifier)
            .surface().padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        T(label, type(13.0, FontWeight.SemiBold), colors.muted, maxLines = 1)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            T(value, type(24.0, FontWeight.Bold), colors.text, Modifier.weight(1f), maxLines = 1)
            if (icon != null) LineIcon(icon, tint(icon), Modifier.size(28.dp))
        }
        if (note != null) T(note, type(13.0), colors.muted, Modifier.padding(top = 4.dp), maxLines = 2)
    }
}

@Composable
fun Tile(label: String, value: String, note: String?, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) =
    Tile(label, value, note, modifier, null, onClick)

@Composable
fun Note(text: String, modifier: Modifier = Modifier) = T(text, type(13.0, line = 1.5), colors.muted, modifier)

/** Pulsante a tutta larghezza: 52 dp, raggio 26. */
@Composable
fun Btn(text: String, secondary: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.padding(top = 12.dp).fillMaxWidth()
            .press(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.5f)
            .heightIn(min = 52.dp)
            .background(if (secondary) colors.track else colors.fill, RoundedCornerShape(26.dp))
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        T(text, type(16.0, FontWeight.Bold), if (secondary) colors.text else colors.ink, align = TextAlign.Center)
    }
}

/** Selettore a segmenti. */
@Composable
fun <V> Segments(options: List<Pair<V, String>>, selected: V, modifier: Modifier = Modifier, onSelect: (V) -> Unit) = Segments(options, selected, false, modifier, onSelect)

/** Con [fit] le parole lunghe hanno più posto. */
@Composable
fun <V> Segments(options: List<Pair<V, String>>, selected: V, fit: Boolean, modifier: Modifier = Modifier, onSelect: (V) -> Unit) {
    val pill = RoundedCornerShape(17.dp)
    Row(
        modifier.fillMaxWidth().background(colors.track, RoundedCornerShape(20.dp)).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for ((v, text) in options) {
            val on = v == selected
            Box(
                Modifier.weight(if (fit) text.length + 3f else 1f)
                    .then(if (on) Modifier.cssShadow(17.dp, 1.dp, 4.dp, 0.14f).background(colors.card, pill) else Modifier)
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.RadioButton) { onSelect(v) }
                    .semantics { this.selected = on }
                    .padding(horizontal = 4.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                T(text, type(13.0, FontWeight.SemiBold), if (on) colors.text else colors.muted, maxLines = 1)
            }
        }
    }
}

private var androidx.compose.ui.semantics.SemanticsPropertyReceiver.selected: Boolean
    get() = throw UnsupportedOperationException()
    set(value) = set(androidx.compose.ui.semantics.SemanticsProperties.Selected, value)

/** Cursore a pillola di Voltly: 32 dp, pallino bianco con anello blu di 5 dp, un tick a ogni scatto. */
@Composable
fun Slider(value: Int, min: Int, max: Int, step: Int, label: String, spoken: String, /** Riempie tutta la barra, al posto del blu. */ paint: Brush? = null, onChange: (Int) -> Unit) {
    val view = LocalView.current
    val change by rememberUpdatedState(onChange)
    var current by remember(value) { mutableIntStateOf(value) }
    val accent = colors.fill
    val track = colors.track
    val ink = colors.ink

    fun move(x: Float, width: Float, r: Float) {
        val f = ((x - r) / (width - 2 * r)).coerceIn(0f, 1f)
        val v = (min + (f * (max - min) / step).roundToInt() * step).coerceIn(min, max)
        if (v != current) {
            current = v
            SliderHaptics.perform(view, v, min, max)
            change(v)
        }
    }

    Box(
        Modifier.padding(top = 14.dp, bottom = 4.dp).fillMaxWidth().height(32.dp)
            .semantics {
                contentDescription = label
                stateDescription = spoken
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), min.toFloat()..max.toFloat(), (max - min) / step - 1)
                setProgress { t ->
                    change((min + ((t - min) / step).roundToInt() * step).coerceIn(min, max))
                    true
                }
            }
            .pointerInput(min, max, step) {
                awaitEachGesture {
                    val r = 16.dp.toPx()
                    val down = awaitFirstDown()
                    // Un trascinamento verticale resta allo scorrimento della pagina; un tocco o uno orizzontale muove il cursore.
                    var dragging = false
                    val start = awaitHorizontalTouchSlopOrCancellation(down.id) { c, _ ->
                        c.consume()
                        dragging = true
                    }
                    if (dragging && start != null) {
                        move(start.position.x, size.width.toFloat(), r)
                        horizontalDrag(start.id) {
                            it.consume()
                            move(it.position.x, size.width.toFloat(), r)
                        }
                    } else {
                        val up = currentEvent.changes.firstOrNull { it.id == down.id }
                        if (up != null && !up.pressed && !up.isConsumed) move(up.position.x, size.width.toFloat(), r)
                    }
                }
            }
            .drawBehind {
                val r = size.height / 2
                val cx = r + (value - min) / (max - min).toFloat() * (size.width - 2 * r)
                if (paint != null) drawRoundRect(paint, cornerRadius = CornerRadius(r)) else {
                    drawRoundRect(track, cornerRadius = CornerRadius(r))
                    drawRoundRect(accent, size = Size(cx + r, size.height), cornerRadius = CornerRadius(r))
                }
                drawIntoCanvas {
                    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.Black.copy(alpha = 0.25f).toArgb()
                        maskFilter = BlurMaskFilter((4.dp.toPx() - 0.5f) / 0.57735f, BlurMaskFilter.Blur.NORMAL)
                    }
                    it.nativeCanvas.drawCircle(cx, r + 2.dp.toPx(), r, p)
                }
                drawCircle(accent, r, Offset(cx, r))
                drawCircle(ink, r - 5.dp.toPx(), Offset(cx, r))
            },
    )
}

/** Promemoria in alto, con un pulsante e, se si può nascondere, una ×. */
@Composable
fun Reminder(text: String, action: String, onHide: (() -> Unit)? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier.padding(bottom = 12.dp).fillMaxWidth()
            .cssShadow(24.dp, 2.dp, 12.dp, 0.04f)
            .background(colors.card, shape).border(1.dp, colors.edge, shape)
            .heightIn(min = 60.dp)
            .padding(PaddingValues(start = 18.dp, top = 6.dp, end = if (onHide == null) 8.dp else 0.dp, bottom = 6.dp)),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(text, type(14.0, FontWeight.SemiBold, line = 1.3), colors.text, Modifier.weight(1f), maxLines = 3)
        Box(
            Modifier.press(onClick = onClick).widthIn(min = 76.dp).height(44.dp)
                .background(colors.fill, RoundedCornerShape(22.dp)).padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) { T(action, type(14.0, FontWeight.Bold), colors.ink, maxLines = 1) }
        if (onHide != null) {
            val ink = colors.muted
            val label = str(R.string.hide_reminder)
            Canvas(Modifier.press(onClick = onHide).semantics { contentDescription = label }.size(44.dp)) {
                val a = 15.dp.toPx()
                val b = size.width - a
                drawLine(ink, Offset(a, a), Offset(b, b), 2.dp.toPx(), StrokeCap.Round)
                drawLine(ink, Offset(b, a), Offset(a, b), 2.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}

/** Due schede piccole affiancate, alte uguali. */
@Composable
fun TilePair(bottom: Dp, left: @Composable (Modifier) -> Unit, right: @Composable (Modifier) -> Unit) =
    Row(
        Modifier.padding(bottom = bottom).fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        left(Modifier.weight(1f).fillMaxHeight())
        right(Modifier.weight(1f).fillMaxHeight())
    }
