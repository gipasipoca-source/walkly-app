package it.valori.walkly.ui

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import it.valori.walkly.SliderHaptics
import kotlinx.coroutines.delay

private val EaseOut = CubicBezierEasing(0f, 0f, 0.58f, 1f)

/** Quanto è stata tirata giù la pagina. Il titolo si accorcia solo scorrendo in su, quindi i due gesti non si toccano. */
class Pull internal constructor(private val scroll: ScrollState, private val threshold: Float, private val view: View) : NestedScrollConnection {
    var distance by mutableFloatStateOf(0f)
        private set

    /** Lasciata oltre la soglia: resta aperta finché la lettura non finisce. */
    var held by mutableStateOf(false)
        internal set
    internal var action: (() -> Unit)? = null
    val fraction: Float get() = (distance / threshold).coerceIn(0f, 1f)

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        // Tornando su si richiude prima lo spazio aperto, poi scorre la pagina.
        if (held || distance <= 0f || available.y >= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
        val used = maxOf(available.y, -distance / PACE)
        move(distance + used * PACE)
        return Offset(0f, used)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (action == null || held || available.y <= 0f || scroll.value > 0 || source != NestedScrollSource.UserInput) return Offset.Zero
        move((distance + available.y * PACE).coerceAtMost(threshold * 1.5f))
        return Offset(0f, available.y)
    }

    private fun move(to: Float) {
        // Un solo tocco aptico, quello forte dei cursori di Voltly, quando si raggiunge il punto in cui lasciando si aggiorna.
        if (distance < threshold && to >= threshold) SliderHaptics.touch(view, HapticFeedbackConstants.CONTEXT_CLICK)
        distance = to
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (held || distance <= 0f) return Velocity.Zero
        if (distance >= threshold) {
            held = true
            action?.invoke()
            glide(threshold)
        } else glide(0f)
        return available
    }

    internal suspend fun glide(to: Float) = animate(distance, to, animationSpec = tween(220, easing = EaseOut)) { v, _ -> distance = v }

    private companion object {
        /** La pagina segue il dito a metà velocità. */
        const val PACE = 0.5f
    }
}

@Composable
internal fun rememberPull(scroll: ScrollState, refreshing: Boolean, onRefresh: (() -> Unit)?): Pull {
    val threshold = with(LocalDensity.current) { 64.dp.toPx() }
    val view = LocalView.current
    val pull = remember(scroll, threshold, view) { Pull(scroll, threshold, view) }
    SideEffect { pull.action = onRefresh }
    LaunchedEffect(pull.held, refreshing) {
        if (!pull.held || refreshing) return@LaunchedEffect
        // Anche una lettura immediata si deve vedere.
        delay(700)
        pull.glide(0f)
        pull.held = false
    }
    // Cambiando pagina lo spazio aperto si chiude.
    LaunchedEffect(onRefresh == null) {
        if (onRefresh == null && pull.distance > 0f) {
            pull.glide(0f)
            pull.held = false
        }
    }
    return pull
}

/** L'anello che si riempie tirando e gira durante la lettura: colori della barra dei passi di Voltly. */
@Composable
internal fun PullRing(pull: Pull, refreshing: Boolean, modifier: Modifier) {
    val fill = colors.ok
    val track = colors.track
    val turn by rememberInfiniteTransition(label = "lettura").animateFloat(
        0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "giro",
    )
    Box(
        modifier.size(28.dp).drawBehind {
            val line = 4.dp.toPx()
            val box = Size(size.width - line, size.height - line)
            val at = Offset(line / 2, line / 2)
            val alpha = pull.fraction
            drawArc(track, 0f, 360f, false, at, box, alpha, Stroke(line))
            val spin = pull.held || refreshing
            drawArc(fill, if (spin) turn - 90f else -90f, if (spin) 100f else 360f * pull.fraction, false, at, box, alpha, Stroke(line, cap = StrokeCap.Round))
        },
    )
}
