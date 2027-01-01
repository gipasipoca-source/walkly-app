package it.valori.walkly.ui

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Una voce della barra in basso. */
class Tab(val label: String, val icon: String)

/** La curva "ease-out" del CSS. */
private val EaseOut = CubicBezierEasing(0f, 0f, 0.58f, 1f)

/**
 * La struttura di Voltly: titolo grande che si riduce scorrendo, contenuto, barra sospesa in basso.
 * Lo swipe orizzontale passa alla scheda accanto e il contenuto entra dal lato da cui si arriva.
 */
@Composable
fun Shell(
    title: String,
    page: Int,
    tabs: List<Tab>,
    selected: Int,
    scroll: ScrollState,
    onSelect: (Int) -> Unit,
    refreshing: Boolean = false,
    /** Tirando giù la pagina dall'inizio si aggiorna; null = questa pagina non lo fa. */
    onRefresh: (() -> Unit)? = null,
    /** Un pulsante sempre visibile sopra alla barra; null = nessuno. */
    action: Pair<String, () -> Unit>? = null,
    /** Da dove si comincia, in pixel: tornando indietro è il punto lasciato. */
    start: Int = 0,
    content: @Composable ColumnScope.() -> Unit,
) {
    val titleIn = remember { Animatable(1f) }
    val pageIn = remember { Animatable(1f) }
    var direction by remember { mutableStateOf(0) }
    var shown by remember { mutableStateOf(page) }
    LaunchedEffect(page) {
        if (shown == page) return@LaunchedEffect
        shown = page
        if (start > 0) {
            // La pagina può essere ancora corta: i suoi dati arrivano poco dopo.
            withFrameNanos { }
            withTimeoutOrNull(2_000L) { snapshotFlow { scroll.maxValue }.first { it >= start } }
        }
        scroll.scrollTo(start)
        titleIn.snapTo(0f)
        titleIn.animateTo(1f, tween(240, easing = EaseOut))
    }
    LaunchedEffect(page, direction) {
        if (direction == 0) return@LaunchedEffect
        pageIn.snapTo(0f)
        pageIn.animateTo(1f, tween(220, easing = EaseOut))
        direction = 0
    }
    val select by rememberUpdatedState(onSelect)
    val current by rememberUpdatedState(selected)

    BoxWithConstraints(Modifier.fillMaxSize().background(colors.bg)) {
        val screen = maxHeight
        val hx = (screen * 0.27f).coerceIn(190.dp, 280.dp)
        val hc = 60.dp
        val backdrop = rememberGraphicsLayer()
        val blurred = rememberGraphicsLayer()
        val bg = colors.bg
        val pull = rememberPull(scroll, refreshing, onRefresh)

        Box(
            Modifier.fillMaxSize()
                .drawWithContent {
                    backdrop.record {
                        drawRect(bg)
                        this@drawWithContent.drawContent()
                    }
                    drawLayer(backdrop)
                }
                .pointerInput(tabs.size) {
                    var total = 0f
                    var started = 0L
                    var skip = false
                    detectHorizontalDragGestures(
                        onDragStart = {
                            total = 0f
                            started = System.currentTimeMillis()
                            // I bordi restano ai gesti di Android.
                            skip = it.x < 24.dp.toPx() || it.x > size.width - 24.dp.toPx()
                        },
                        onDragEnd = {
                            val fast = System.currentTimeMillis() - started < 700
                            val next = current + if (total < 0) 1 else -1
                            if (!skip && fast && abs(total) >= 60.dp.toPx() && next in tabs.indices) {
                                direction = if (total < 0) 1 else -1
                                select(next)
                            }
                        },
                    ) { _, dx -> total += dx }
                },
        ) {
            // L'anello sta dietro alle schede, al centro dello spazio che si apre.
            if (pull.distance > 0f) PullRing(
                pull, refreshing,
                Modifier.align(Alignment.TopCenter).offset { IntOffset(0, (hx.toPx() + pull.distance / 2 - 14.dp.toPx()).roundToInt()) },
            )
            Column(
                Modifier.fillMaxSize().nestedScroll(pull).verticalScroll(scroll)
                    .heightIn(min = screen + hx - hc)
                    .padding(start = 14.dp, end = 14.dp, top = hx, bottom = if (action == null) 116.dp else 180.dp)
                    .graphicsLayer {
                        translationY = pull.distance
                        translationX = direction * 36.dp.toPx() * (1 - pageIn.value)
                        alpha = pageIn.value
                        clip = false
                    },
                content = content,
            )
            // Intestazione: si accorcia insieme alla lista.
            Header(title, hx.value, hc.value, scroll, titleIn.value)
        }

        if (action != null) Box(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 104.dp).press(onClick = action.second)
                .cssShadow(26.dp, 6.dp, 20.dp, 0.2f).background(colors.fill, RoundedCornerShape(26.dp)).padding(horizontal = 32.dp, vertical = 15.dp),
        ) { T(action.first, type(16.0, FontWeight.Bold), colors.ink) }

        // Barra in basso: vetro sfocato, come in Voltly (da Android 12; prima resta il solo colore quasi pieno).
        val shape = RoundedCornerShape(40.dp)
        // Le schede si dividono lo spazio; se un nome non ci sta (testo grande, schermo stretto) rimpiccioliscono tutti insieme.
        val wide = minOf(74.dp, (maxWidth - 28.dp - 12.dp - 4.dp * (tabs.size - 1)) / tabs.size)
        val label = type(11.5, FontWeight.SemiBold)
        val measurer = rememberTextMeasurer()
        val longest = with(LocalDensity.current) { tabs.maxOf { measurer.measure(it.label, label, maxLines = 1).size.width }.toDp() }
        val fit = minOf(1f, (wide - 4.dp) / longest)
        var at by remember { mutableStateOf(Offset.Zero) }
        Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)
                .onGloballyPositioned { at = it.positionInParent() }
                .cssShadow(40.dp, 8.dp, 30.dp, 0.2f)
                .clip(shape)
                .drawBehind {
                    if (Build.VERSION.SDK_INT >= 31) {
                        val r = (22.dp.toPx() - 0.5f) / 0.57735f
                        blurred.renderEffect = RenderEffect.createColorFilterEffect(
                            ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.8f) }),
                            RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP),
                        ).asComposeRenderEffect()
                        blurred.record { translate(-at.x, -at.y) { drawLayer(backdrop) } }
                        drawLayer(blurred)
                    }
                }
                .background(colors.glass)
                .border(1.dp, colors.edge, shape)
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            tabs.forEachIndexed { i, t ->
                val on = i == selected
                val ink = if (on) colors.text else colors.muted
                Column(
                    Modifier.width(wide)
                        .background(if (on) colors.sel else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(34.dp))
                        .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { onSelect(i) }
                        .padding(top = 9.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    LineIcon(t.icon, ink)
                    T(t.label, label.copy(fontSize = label.fontSize * fit), ink, maxLines = 1)
                }
            }
        }
    }
}

/**
 * A che punto dello scorrimento il titolo grande, alto [big] e centrato, lascia il posto a quello piccolo, che occupa gli ultimi
 * [small] dell'intestazione: prima che si tocchino. Non si vedono mai tutti e due insieme.
 */
internal fun swapAt(hx: Float, hc: Float, big: Float, small: Float): Float = ((hx - 2 * small - big) / (hx - hc)).coerceIn(0.12f, 0.4f)
private const val SMALL_BOTTOM = 15f

@Composable
private fun Header(title: String, hx: Float, hc: Float, scroll: ScrollState, enter: Float) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val y = with(density) { scroll.value.toDp().value }
    val p = (y / (hx - hc)).coerceIn(0f, 1f)
    val h = hx - (hx - hc) * p
    // Un titolo lungo va su due righe; se non ci sta nemmeno così (testo grande, schermo stretto) rimpicciolisce.
    val big = type(34.0, FontWeight.Bold, spacing = (-0.01).em, line = 1.15)
    val small = type(19.0, FontWeight.Bold)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth().height(h.dp).clipToBounds().background(colors.bg)) {
        val room = with(density) { (maxWidth - 48.dp).toPx() }
        val word = title.split(' ').maxOf { measurer.measure(it, big, maxLines = 1).size.width }
        val line = measurer.measure(title, small, maxLines = 1).size.width
        val large = big.copy(fontSize = big.fontSize * minOf(1f, room / word), lineHeight = big.lineHeight * minOf(1f, room / word))
        val little = small.copy(fontSize = small.fontSize * minOf(1f, room / line))
        val swap = remember(title, large, little, room, hx, density) {
            val tall = measurer.measure(title, large, maxLines = 2, constraints = Constraints(maxWidth = room.toInt())).size.height
            val low = measurer.measure(title, little, maxLines = 1).size.height
            with(density) { swapAt(hx, hc, tall.toDp().value, low.toDp().value + SMALL_BOTTOM + 4f) }
        }
        T(
            title, large, colors.text,
            Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 24.dp).semantics { heading() }.graphicsLayer {
                alpha = (1 - p / swap).coerceIn(0f, 1f) * enter
                val s = 0.94f + 0.06f * enter
                scaleX = s
                scaleY = s
            },
            maxLines = 2, align = TextAlign.Center,
        )
        T(
            title, little, colors.text,
            Modifier.align(Alignment.BottomStart).padding(start = 24.dp, end = 24.dp, bottom = SMALL_BOTTOM.dp)
                .graphicsLayer { alpha = ((p - swap) / 0.4f).coerceIn(0f, 1f) },
            maxLines = 1,
        )
    }
}
