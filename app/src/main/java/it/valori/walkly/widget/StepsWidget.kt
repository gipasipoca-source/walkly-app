package it.valori.walkly.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.Icon
import android.os.Build
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color as Tint
import androidx.compose.ui.graphics.toArgb
import it.valori.walkly.Format
import it.valori.walkly.Lang
import it.valori.walkly.MainActivity
import it.valori.walkly.R
import it.valori.walkly.Settings
import it.valori.walkly.Snapshot
import it.valori.walkly.ui.DarkPalette
import it.valori.walkly.ui.LightPalette
import it.valori.walkly.ui.Palette
import it.valori.walkly.ui.RingKind
import it.valori.walkly.ui.stressColor
import it.valori.walkly.watch.WatchLink
import kotlin.math.roundToInt

/**
 * Widget ridimensionabile con la struttura di Voltly: da Android 12 il telefono sceglie da solo la disposizione adatta.
 * Lo sfondo semitrasparente viene sfocato da One UI Home. Mostra l'ultima lettura salvata; legge WidgetWorker.
 */
class StepsWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> if (hasWidgets(context)) {
                updateAll(context)
                WidgetWorker.schedule(context)
            }
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        updateAll(context)
        WidgetWorker.schedule(context)
    }

    override fun onDisabled(context: Context) {
        // Con l'orologio collegato il controllo periodico serve anche senza widget.
        if (!WatchLink.remembered(context)) WidgetWorker.cancel(context)
    }

    /** I valori da mostrare, uguali per tutte le disposizioni. */
    private class Info(c: Context) {
        val snap = Snapshot.load(c)
        val goal = Settings.goal(c)
        val steps = snap?.steps?.takeIf { it.ok }?.value
        val bpm = snap?.heart?.takeIf { it.ok && System.currentTimeMillis() - it.at < 24 * 3_600_000L }?.value
        val stepsText = steps?.let { Format.steps(c, it) } ?: "–"
        val state = Lang.s(c, R.string.w_state, Format.steps(c, goal.toDouble()))
        val sleep = snap?.sleep?.takeIf { it.ok }?.value?.let { (if (snap.sleepEstimated) "~" else "") + Format.shortDuration(it) } ?: "–"
        val heart = bpm?.roundToInt()?.toString() ?: "–"
        val stressValue = snap?.stress?.takeIf { it.ok && System.currentTimeMillis() - it.at < 24 * 3_600_000L }?.value
        val stress = stressValue?.let { Format.number(c, it) } ?: "–"
        val calories = snap?.burned?.takeIf { it.ok }?.value?.let { (if (snap.burnedEstimated) "≈ " else "") + Format.number(c, it) } ?: "–"

        /** Calorie, passi e attività rispetto agli obiettivi, dal cerchio esterno. */
        private val fractions = listOf(
            snap?.burned?.takeIf { it.ok }?.value?.let { (it / Settings.kcalGoal(c)).toFloat() },
            steps?.let { (it / goal).toFloat() },
            snap?.activity?.takeIf { it.ok }?.value?.let { (it / Settings.activeGoal(c)).toFloat() },
        )
        private val images = HashMap<Pair<Boolean, Boolean>, Bitmap>()
        private val context = c
        fun rings(night: Boolean, icons: Boolean): Bitmap = images.getOrPut(night to icons) { RingsImage.render(context, fractions, night, icons) }

        // Opacità 0–100 → alfa 1–254 (One UI sfoca solo in questo intervallo); a 0% lo sfondo sparisce del tutto.
        private val opacity = Settings.opacity(c)
        val alpha = if (opacity <= 0) 0 else 1 + (opacity * 253 / 100f).roundToInt()
        val white = WidgetInk.white(opacity)
        val manual = Settings.manualTheme(c)
        val night = Settings.night(c)
    }

    companion object {
        /** Misure in dp della disposizione larga: cerchi, numero dei passi, elenco e testo dell'elenco. */
        private class Sizes(val rings: Float, val level: Float, val list: Float, val text: Float)

        private val SMALL = Sizes(64f, 26f, 62f, 11.5f)
        private val MEDIUM = Sizes(104f, 32f, 72f, 14f)
        private val ROOMY = Sizes(114f, 36f, 80f, 14.5f)
        private val BIG = Sizes(136f, 48f, 112f, 18f)

        private val STATS = intArrayOf(R.id.w_heart, R.id.w_stress, R.id.w_calories, R.id.w_sleep)
        private val LABELS = intArrayOf(R.id.w_k_heart, R.id.w_k_stress, R.id.w_k_calories, R.id.w_k_sleep)

        private val ICONS = intArrayOf(R.id.w_c_heart, R.id.w_c_stress, R.id.w_c_calories, R.id.w_c_sleep)

        private fun ids(c: Context): IntArray =
            AppWidgetManager.getInstance(c).getAppWidgetIds(ComponentName(c, StepsWidget::class.java))

        fun hasWidgets(c: Context): Boolean = ids(c).isNotEmpty()

        fun updateAll(c: Context) {
            val ids = ids(c)
            if (ids.isNotEmpty()) AppWidgetManager.getInstance(c).updateAppWidget(ids, views(c))
        }

        private fun views(c: Context): RemoteViews {
            val i = Info(c)
            if (Build.VERSION.SDK_INT >= 31) {
                // Misure in dp: il telefono usa la disposizione più grande che ci sta.
                return RemoteViews(
                    linkedMapOf(
                        SizeF(40f, 40f) to mini(c, i, false),
                        SizeF(110f, 40f) to mini(c, i, true),
                        SizeF(200f, 40f) to strip(c, i),
                        SizeF(100f, 150f) to square(c, i, false),
                        SizeF(132f, 210f) to square(c, i, true),
                        SizeF(216f, 112f) to full(c, i, SMALL),
                        SizeF(284f, 140f) to full(c, i, MEDIUM),
                        SizeF(284f, 148f) to full(c, i, ROOMY),
                        SizeF(320f, 220f) to full(c, i, BIG),
                    )
                )
            }
            return full(c, i, MEDIUM)
        }

        /** Sfondo con velo semitrasparente e tocco che apre Walkly, uguali in ogni disposizione. */
        private fun base(c: Context, i: Info, layout: Int): RemoteViews {
            val v = RemoteViews(c.packageName, layout)
            val light = Color.argb(i.alpha, 255, 255, 255)
            val dark = Color.argb(i.alpha, 0, 0, 0)
            if (Build.VERSION.SDK_INT >= 31 && !i.manual) {
                // Automatico: lo sfondo cambia da solo con il tema di Android.
                v.setColorInt(android.R.id.background, "setBackgroundColor", light, dark)
            } else {
                v.setInt(android.R.id.background, "setBackgroundColor", if (i.night) dark else light)
            }
            v.setOnClickPendingIntent(
                android.R.id.background,
                PendingIntent.getActivity(c, 1, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE),
            )
            return v
        }

        private fun ink(v: RemoteViews, i: Info, text: IntArray, muted: IntArray) {
            val t = WidgetInk.text(i.white, i.manual, i.night)
            val m = WidgetInk.muted(i.white, i.manual, i.night)
            if (t != 0) for (id in text) v.setTextColor(id, t)
            if (m != 0) for (id in muted) v.setTextColor(id, m)
        }

        private fun rings(c: Context, v: RemoteViews, i: Info, icons: Boolean = true) {
            if (Build.VERSION.SDK_INT >= 31 && !i.manual && !i.white) {
                // Automatico: anche i colori dei cerchi seguono da soli il tema di Android.
                v.setIcon(R.id.w_rings, "setImageIcon", Icon.createWithBitmap(i.rings(false, icons)), Icon.createWithBitmap(i.rings(true, icons)))
            } else {
                v.setImageViewBitmap(R.id.w_rings, i.rings(i.night || i.white, icons))
            }
            v.setContentDescription(R.id.w_rings, Lang.s(c, R.string.steps_today) + " " + i.stepsText + " " + i.state)
        }

        private fun mini(c: Context, i: Info, dual: Boolean): RemoteViews {
            val v = base(c, i, R.layout.widget_steps_mini)
            v.setImageViewBitmap(R.id.w_gauge, Gauges.render(i.steps, i.goal, i.stepsText, i.bpm, i.night, dual, i.white))
            val spoken = Lang.s(c, R.string.steps_today) + " " + i.stepsText +
                if (dual) ", " + Lang.s(c, R.string.heart) + " " + i.heart else ""
            v.setContentDescription(R.id.w_gauge, spoken)
            return v
        }

        private fun strip(c: Context, i: Info): RemoteViews {
            val v = base(c, i, R.layout.widget_steps_strip)
            v.setTextViewText(R.id.w_level, i.stepsText)
            v.setTextViewText(R.id.w_state, i.state)
            rings(c, v, i, icons = false)
            ink(v, i, intArrayOf(R.id.w_level), intArrayOf(R.id.w_state))
            return v
        }

        private fun values(c: Context, v: RemoteViews, i: Info) {
            v.setTextViewText(R.id.w_level, i.stepsText)
            v.setTextViewText(R.id.w_state, i.state)
            rings(c, v, i)
            v.setTextViewText(R.id.w_sleep, i.sleep)
            v.setTextViewText(R.id.w_heart, i.heart)
            v.setTextViewText(R.id.w_stress, i.stress)
            v.setTextViewText(R.id.w_calories, i.calories)
            v.setTextViewText(R.id.w_k_sleep, Lang.s(c, R.string.sleep_short))
            v.setTextViewText(R.id.w_k_heart, Lang.s(c, R.string.heart_short))
            v.setTextViewText(R.id.w_k_stress, Lang.s(c, R.string.stress))
            v.setTextViewText(R.id.w_k_calories, Lang.s(c, R.string.calories_short))
            ink(v, i, STATS + R.id.w_level, LABELS + R.id.w_state)
        }

        private fun square(c: Context, i: Info, tall: Boolean): RemoteViews {
            val v = base(c, i, R.layout.widget_steps_square)
            values(c, v, i)
            if (tall) v.setViewVisibility(R.id.w_row2, View.VISIBLE)
            return v
        }

        /** Cerchi grandi a sinistra; a destra i passi e un elenco con un'icona colorata per voce. */
        private fun full(c: Context, i: Info, size: Sizes): RemoteViews {
            val v = base(c, i, R.layout.widget_steps)
            values(c, v, i)
            v.setTextViewText(R.id.w_state, Lang.s(c, R.string.steps) + " · " + i.state)
            ink(v, i, LABELS, intArrayOf())
            mark(v, i, R.id.w_c_heart) { it.heart }
            mark(v, i, R.id.w_c_stress) { p -> i.stressValue?.let { stressColor(p, it) } ?: p.muted }
            mark(v, i, R.id.w_c_calories) { Tint(RingKind.CALORIES.color) }
            mark(v, i, R.id.w_c_sleep) { it.sleep }
            if (Build.VERSION.SDK_INT >= 31) {
                v.setInt(R.id.w_rings, "setMaxHeight", (size.rings * c.resources.displayMetrics.density).roundToInt())
                v.setViewLayoutHeight(R.id.w_level, size.level, TypedValue.COMPLEX_UNIT_DIP)
                v.setViewLayoutHeight(R.id.w_list, size.list, TypedValue.COMPLEX_UNIT_DIP)
                for (id in STATS + LABELS) v.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_DIP, size.text)
                for (id in ICONS) {
                    v.setViewLayoutWidth(id, size.text + 1, TypedValue.COMPLEX_UNIT_DIP)
                    v.setViewLayoutHeight(id, size.text + 1, TypedValue.COMPLEX_UNIT_DIP)
                }
                // Nella misura più bassa non c'è posto per la riga sopra il numero.
                if (size === SMALL) v.setViewVisibility(R.id.w_state, View.GONE)
            }
            return v
        }

        /** L'icona accanto a una voce, con i colori dell'app per il tema chiaro o scuro. */
        private fun mark(v: RemoteViews, i: Info, id: Int, color: (Palette) -> Tint) {
            val light = color(LightPalette).toArgb()
            val dark = color(DarkPalette).toArgb()
            if (Build.VERSION.SDK_INT >= 31 && !i.manual && !i.white) v.setColorInt(id, "setColorFilter", light, dark)
            else v.setInt(id, "setColorFilter", if (i.night || i.white) dark else light)
        }
    }
}
