package it.valori.walkly.ui

import android.content.Context
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import it.valori.walkly.Lang

/** I colori di Voltly, con gli stessi codici e gli stessi nomi. */
data class Palette(
    val night: Boolean,
    val bg: Color,
    val card: Color,
    val text: Color,
    val muted: Color,
    val label: Color,
    val line: Color,
    val edge: Color,
    val glass: Color,
    val sel: Color,
    val track: Color,
    val accent: Color,
    val ok: Color,
    val low: Color,
    /** Arancione del cerchio delle calorie: non viene da Voltly. */
    val warm: Color,
    /** Giallo dello stress leggero, fra [ok] e [warm]. */
    val mild: Color,
    /** Linee del cuore e del sonno nel grafico, come sopra. */
    val heart: Color,
    val sleep: Color,
    /** Riempimento di pulsanti, interruttori e cursori: di solito è [accent], che colora anche i testi. */
    val fill: Color = accent,
    /** Testi e segni sopra [fill]. */
    val ink: Color = Color.White,
    /** Tema Sportivo: anche numeri, titoli e pulsanti in corsivo. */
    val sport: Boolean = false,
)

val LightPalette = Palette(
    night = false,
    bg = Color(0xFFF2F2F4),
    card = Color(0xFFFCFCFE),
    text = Color(0xFF0B0B0D),
    muted = Color(0xFF6B6B74),
    label = Color(0xFF33333A),
    line = Color(0xFFE9E9ED),
    edge = Color(1f, 1f, 1f, 0.9f),
    glass = Color(250, 250, 253).copy(alpha = 0.92f),
    sel = Color(0f, 0f, 0f, 0.07f),
    track = Color(0xFFE3E3E8),
    accent = Color(0xFF0A6CFF),
    ok = Color(0xFF179A58),
    low = Color(0xFFD93F2B),
    warm = Color(0xFFE8730C),
    mild = Color(0xFFD6AE00),
    heart = Color(0xFFE02D3C),
    sleep = Color(0xFF7A4BE0),
)

val DarkPalette = Palette(
    night = true,
    bg = Color(0xFF000000),
    card = Color(0xFF17171A),
    text = Color(0xFFFAFAFF),
    muted = Color(0xFF9B9BA4),
    label = Color(0xFFD2D2D9),
    line = Color(0xFF29292E),
    edge = Color(1f, 1f, 1f, 0.06f),
    glass = Color(36, 36, 41).copy(alpha = 0.93f),
    sel = Color(1f, 1f, 1f, 0.13f),
    track = Color(0xFF2D2D33),
    accent = Color(0xFF3E91FF),
    ok = Color(0xFF3DDC84),
    low = Color(0xFFFF6B57),
    warm = Color(0xFFFF9F3D),
    mild = Color(0xFFFFDC3D),
    heart = Color(0xFFFF5560),
    sleep = Color(0xFFA588FF),
)

/** Il tema Sportivo, con il giallo lime da maglia tecnica. Non viene da Voltly. */
val SportDarkPalette = Palette(
    night = true,
    bg = Color(0xFF06080A),
    card = Color(0xFF12171B),
    text = Color(0xFFFFFFFF),
    muted = Color(0xFF9AA6B0),
    label = Color(0xFFD5DDE3),
    line = Color(0xFF242C32),
    edge = Color(0xFFC8FF2E).copy(alpha = 0.12f),
    glass = Color(24, 30, 35).copy(alpha = 0.94f),
    sel = Color(0xFFC8FF2E).copy(alpha = 0.20f),
    track = Color(0xFF262F36),
    accent = Color(0xFFC8FF2E),
    ok = Color(0xFF1FE59A),
    low = Color(0xFFFF5A4A),
    warm = Color(0xFFFF8A1F),
    mild = Color(0xFFF0EA2E),
    heart = Color(0xFFFF3D68),
    sleep = Color(0xFF9D7CFF),
    ink = Color(0xFF0B1000),
    sport = true,
)

/** Di giorno il lime resta nei riempimenti: come testo sul bianco non si leggerebbe, quindi i testi sono verde oliva scuro. */
val SportLightPalette = Palette(
    night = false,
    bg = Color(0xFFF1F4EC),
    card = Color(0xFFFDFEFB),
    text = Color(0xFF0B0F08),
    muted = Color(0xFF626B5C),
    label = Color(0xFF2D3329),
    line = Color(0xFFE6EAE0),
    edge = Color(1f, 1f, 1f, 0.9f),
    glass = Color(251, 253, 247).copy(alpha = 0.93f),
    sel = Color(0xFFBDF500).copy(alpha = 0.55f),
    track = Color(0xFFDDE3D5),
    accent = Color(0xFF4A6A00),
    ok = Color(0xFF0B8A56),
    low = Color(0xFFC23018),
    warm = Color(0xFFDB6A00),
    mild = Color(0xFFB5A800),
    heart = Color(0xFFE0224F),
    sleep = Color(0xFF6E45E0),
    fill = Color(0xFFBDF500),
    ink = Color(0xFF0B1000),
    sport = true,
)

val LocalPalette = staticCompositionLocalOf { LightPalette }

/** Contesto con la lingua scelta: solo per testi, numeri e date. */
val LocalText = staticCompositionLocalOf<Context> { error("LocalText") }

val colors: Palette
    @Composable @ReadOnlyComposable get() = LocalPalette.current

/** Un testo nella lingua scelta. */
@Composable
@ReadOnlyComposable
fun str(id: Int, vararg args: Any): String =
    // Senza valori da inserire il testo non va formattato: un "%" scritto nel testo resta un "%".
    if (args.isEmpty()) LocalText.current.getString(id) else LocalText.current.getString(id, *args)

/** Font di sistema, come Voltly. */
fun type(size: Double, weight: FontWeight = FontWeight.Normal, line: Double = 0.0, spacing: TextUnit = TextUnit.Unspecified) =
    TextStyle(
        fontSize = size.sp,
        fontWeight = weight,
        lineHeight = if (line > 0) (size * line).sp else TextUnit.Unspecified,
        letterSpacing = spacing,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )

/** Colori e lingua per tutto il contenuto; aggiorna anche le icone delle barre di sistema. */
@Composable
fun WalklyTheme(theme: String, lang: String, content: @Composable () -> Unit) {
    val night = when (theme) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val activity = LocalActivity.current
    val base = LocalContext.current
    val config = LocalConfiguration.current
    val text = remember(lang, config) { Lang.ctx(base) }
    SideEffect {
        val w = activity?.window ?: return@SideEffect
        w.isNavigationBarContrastEnforced = false
        WindowCompat.getInsetsController(w, w.decorView).apply {
            isAppearanceLightStatusBars = !night
            isAppearanceLightNavigationBars = !night
        }
    }
    // Cambiando lo sfondo del telefono Android ricrea la pagina, e i colori si rileggono.
    val own = remember(theme, night, config) { if (theme == "sport") (if (night) SportDarkPalette else SportLightPalette) else if (theme == "dynamic") DynamicPalette.of(base, night) else null }
    CompositionLocalProvider(
        LocalPalette provides (own ?: if (night) DarkPalette else LightPalette),
        LocalText provides text,
        content = content,
    )
}
