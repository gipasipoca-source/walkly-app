package it.valori.walkly.ui

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Tema Dinamico (Material You, Android 12 o superiore), con le stesse regole di Voltly: dai colori che Android ricava dallo
 * sfondo del telefono si prendono quelli della pagina, corretti finché testi, valori e pulsanti restano leggibili.
 * Le tinte dei dati (passi, cuore, sonno, calorie, avvisi) restano quelle solite: servono a riconoscerli.
 */
object DynamicPalette {
    /** Gruppi della tavolozza di sistema. */
    private const val ACCENT1 = 0
    private const val ACCENT2 = 1
    private const val NEUTRAL1 = 2
    private const val NEUTRAL2 = 3

    /** Toni di Android, dal più chiaro al più scuro. */
    private val TONES = listOf(0, 10, 50, 100, 200, 300, 400, 500, 600, 700, 800, 900, 1000)

    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val BLACK = 0xFF000000.toInt()

    val supported: Boolean get() = Build.VERSION.SDK_INT >= 31

    /** I colori di adesso; null se il telefono non li ha o non permettono testi leggibili: allora vale il tema chiaro o scuro. */
    fun of(c: Context, night: Boolean): Palette? {
        if (Build.VERSION.SDK_INT < 31) return null
        return try {
            build(system().map { group -> IntArray(group.size) { c.getColor(group[it]) } }, night)
        } catch (e: android.content.res.Resources.NotFoundException) {
            null
        }
    }

    /** [p] = quattro gruppi di tredici toni, colori ARGB. */
    internal fun build(p: List<IntArray>, night: Boolean): Palette? {
        if (!valid(p)) return null
        fun tone(group: Int, tone: Int) = p[group][TONES.indexOf(tone)]
        val card = tone(NEUTRAL1, if (night) 900 else 10)
        val bg = if (night) mix(card, BLACK, 0.55) else tone(NEUTRAL1, 50)
        val track = tone(NEUTRAL2, if (night) 800 else 100)
        val sel = tone(ACCENT2, if (night) 700 else 100)
        val glass = if (night) alpha(tone(NEUTRAL1, 800), 0.93) else alpha(tone(NEUTRAL1, 10), 0.92)
        val edge = if (night) alpha(tone(NEUTRAL1, 100), 0.08) else alpha(tone(NEUTRAL1, 0), 0.9)

        // Dove si appoggiano i testi: pagina, schede, tracce, selezione e barra flottante, sopra la pagina o una scheda.
        val page = listOf(bg, card, track, over(glass, bg), over(glass, card))
        val text = readable(tone(NEUTRAL1, if (night) 100 else 900), night, 7.0, page + sel) ?: return null
        val label = readable(tone(NEUTRAL1, if (night) 200 else 800), night, 4.5, page) ?: return null
        val muted = readable(tone(NEUTRAL2, if (night) 200 else 700), night, 4.5, page) ?: return null

        // L'accento fa da testo sulle schede e da fondo dei pulsanti con la scritta bianca.
        fun fits(a: Int) = contrast(a, card) >= 4.5 && contrast(a, bg) >= 4.5 && contrast(a, over(glass, bg)) >= 3 &&
            contrast(a, track) >= 3 && contrast(WHITE, a) >= if (night) 3.0 else 4.5
        val middle = tone(ACCENT1, if (night) 400 else 600)
        val accent = (if (night) listOf(300, 400, 200, 500, 600) else listOf(600, 500, 700, 800, 400)).map { tone(ACCENT1, it) }.firstOrNull(::fits)
            // Nessun tono va bene: si schiarisce o scurisce quello centrale a piccoli passi.
            ?: (2..100 step 2).flatMap { listOf(mix(middle, WHITE, it / 100.0), mix(middle, BLACK, it / 100.0)) }.firstOrNull(::fits)
            ?: return null

        return (if (night) DarkPalette else LightPalette).copy(
            bg = Color(bg), card = Color(card), text = Color(text), muted = Color(muted), label = Color(label), line = Color(track),
            edge = Color(edge), glass = Color(glass), sel = Color(sel), track = Color(track), accent = Color(accent),
        )
    }

    /** I colori di sistema sono opachi e i neutri vanno dal chiaro allo scuro: altrimenti la tavolozza non è affidabile. */
    private fun valid(p: List<IntArray>): Boolean =
        p.size == 4 && p.all { g -> g.size == TONES.size && g.all { it ushr 24 == 0xFF } } &&
            listOf(NEUTRAL1, NEUTRAL2).all { light(p[it][TONES.indexOf(10)]) - light(p[it][TONES.indexOf(900)]) >= 0.3 }

    /** Il colore spostato verso il bianco o il nero finché ha il contrasto minimo su tutti i fondi. */
    private fun readable(c: Int, night: Boolean, least: Double, on: List<Int>): Int? =
        (0..100 step 4).map { mix(c, if (night) WHITE else BLACK, it / 100.0) }.firstOrNull { x -> on.all { contrast(x, it) >= least } }

    private fun light(c: Int): Double {
        fun part(shift: Int) = ((c shr shift and 0xFF) / 255.0).let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * part(16) + 0.7152 * part(8) + 0.0722 * part(0)
    }

    /** Contrasto WCAG fra due colori opachi, da 1 a 21. */
    internal fun contrast(a: Int, b: Int): Double = (max(light(a), light(b)) + 0.05) / (min(light(a), light(b)) + 0.05)

    private fun mix(a: Int, b: Int, t: Double): Int {
        fun part(shift: Int) = ((a shr shift and 0xFF) * (1 - t) + (b shr shift and 0xFF) * t).roundToInt() shl shift
        return BLACK or part(16) or part(8) or part(0)
    }

    private fun alpha(c: Int, a: Double): Int = ((a * 255).roundToInt() shl 24) or (c and 0xFFFFFF)

    /** Un colore semitrasparente sopra un fondo opaco. */
    private fun over(c: Int, on: Int): Int = mix(on, c, (c ushr 24) / 255.0)

    @RequiresApi(31)
    private fun system(): List<IntArray> = listOf(
            intArrayOf(
                android.R.color.system_accent1_0, android.R.color.system_accent1_10, android.R.color.system_accent1_50, android.R.color.system_accent1_100,
                android.R.color.system_accent1_200, android.R.color.system_accent1_300, android.R.color.system_accent1_400, android.R.color.system_accent1_500,
                android.R.color.system_accent1_600, android.R.color.system_accent1_700, android.R.color.system_accent1_800, android.R.color.system_accent1_900,
                android.R.color.system_accent1_1000,
            ),
            intArrayOf(
                android.R.color.system_accent2_0, android.R.color.system_accent2_10, android.R.color.system_accent2_50, android.R.color.system_accent2_100,
                android.R.color.system_accent2_200, android.R.color.system_accent2_300, android.R.color.system_accent2_400, android.R.color.system_accent2_500,
                android.R.color.system_accent2_600, android.R.color.system_accent2_700, android.R.color.system_accent2_800, android.R.color.system_accent2_900,
                android.R.color.system_accent2_1000,
            ),
            intArrayOf(
                android.R.color.system_neutral1_0, android.R.color.system_neutral1_10, android.R.color.system_neutral1_50, android.R.color.system_neutral1_100,
                android.R.color.system_neutral1_200, android.R.color.system_neutral1_300, android.R.color.system_neutral1_400, android.R.color.system_neutral1_500,
                android.R.color.system_neutral1_600, android.R.color.system_neutral1_700, android.R.color.system_neutral1_800, android.R.color.system_neutral1_900,
                android.R.color.system_neutral1_1000,
            ),
            intArrayOf(
                android.R.color.system_neutral2_0, android.R.color.system_neutral2_10, android.R.color.system_neutral2_50, android.R.color.system_neutral2_100,
                android.R.color.system_neutral2_200, android.R.color.system_neutral2_300, android.R.color.system_neutral2_400, android.R.color.system_neutral2_500,
                android.R.color.system_neutral2_600, android.R.color.system_neutral2_700, android.R.color.system_neutral2_800, android.R.color.system_neutral2_900,
                android.R.color.system_neutral2_1000,
            ),
    )
}
