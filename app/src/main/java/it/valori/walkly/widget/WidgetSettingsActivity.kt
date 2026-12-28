package it.valori.walkly.widget

import android.annotation.SuppressLint
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import it.valori.walkly.Lang
import it.valori.walkly.R
import it.valori.walkly.Settings
import it.valori.walkly.SliderHaptics
import kotlin.math.roundToInt

/** Regola la trasparenza del widget (pressione lunga sul widget), con il cursore a pillola di Voltly. */
class WidgetSettingsActivity : Activity() {
    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        // Uscendo in qualsiasi modo il widget resta sulla Home.
        setResult(
            RESULT_OK,
            Intent().putExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID),
            ),
        )

        val opacity = Settings.opacity(this)
        val night = Settings.night(this)
        val accent = if (night) 0xFF4C9AFF.toInt() else 0xFF1A73E8.toInt()

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(if (night) 0xFF1F1F23.toInt() else 0xFFFFFFFF.toInt())
                cornerRadius = dp(36).toFloat()
            }
            setPadding(dp(26), dp(28), dp(26), dp(26))
        }

        // Titolo a sinistra e valore in blu a destra.
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val label = TextView(this).apply {
            text = Lang.s(this@WidgetSettingsActivity, R.string.background_opacity)
            textSize = 17f
            setTextColor(if (night) 0xFFF2F2F5.toInt() else 0xFF242424.toInt())
        }
        row.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val value = TextView(this).apply {
            text = "$opacity%"
            textSize = 17f
            setTextColor(accent)
            typeface = Typeface.DEFAULT_BOLD
        }
        row.addView(value)
        card.addView(row)

        val slider = PillSlider(this, opacity, accent, if (night) 0xFF3A3A41.toInt() else 0xFFE6E5EA.toInt()) { v ->
            value.text = "$v%"
            Settings.setOpacity(this, v)
            StepsWidget.updateAll(this)
        }
        card.addView(slider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(32)).apply { topMargin = dp(17) })

        card.addView(
            TextView(this).apply {
                text = Lang.s(this@WidgetSettingsActivity, R.string.opacity_note)
                textSize = 14f
                setTextColor(if (night) 0xFFA6A6AE.toInt() else 0xFF696A6C.toInt())
                setLineSpacing(0f, 1.3f)
                setPadding(0, dp(17), 0, 0)
            },
        )

        val root = FrameLayout(this)
        root.setPadding(dp(12), 0, dp(12), dp(12))
        root.addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(root)
        window.setGravity(Gravity.BOTTOM)
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        StepsWidget.updateAll(this)
    }

    /** Cursore a pillola: parte blu fino al pallino, che è bianco con un anello blu. */
    @SuppressLint("ViewConstructor")
    private class PillSlider(
        c: Context,
        private var value: Int,
        private val accent: Int,
        private val track: Int,
        private val onValue: (Int) -> Unit,
    ) : View(c) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()
        private val ring = 4 * c.resources.displayMetrics.density

        init {
            contentDescription = Lang.s(c, R.string.background_opacity)
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val r = h / 2f
            // Il centro del pallino corre da r a w - r.
            val cx = r + value / 100f * (w - 2 * r)
            paint.color = track
            rect.set(0f, 0f, w, h)
            canvas.drawRoundRect(rect, r, r, paint)
            paint.color = accent
            canvas.drawCircle(r, r, r, paint)
            if (cx > r) {
                rect.set(r, 0f, cx, h)
                canvas.drawRect(rect, paint)
            }
            canvas.drawCircle(cx, r, r, paint)
            paint.color = 0xFFFFFFFF.toInt()
            canvas.drawCircle(cx, r, r - ring, paint)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    parent.requestDisallowInterceptTouchEvent(true)
                    val r = height / 2f
                    val v = (((e.x - r) / (width - 2 * r) * 20f).roundToInt() * 5).coerceIn(0, 100)
                    if (v != value) {
                        value = v
                        invalidate()
                        SliderHaptics.perform(this, v, 0, 100)
                        onValue(v)
                    }
                }
            }
            return true
        }
    }
}
