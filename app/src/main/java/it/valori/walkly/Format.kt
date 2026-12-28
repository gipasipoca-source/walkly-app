package it.valori.walkly

import android.content.Context
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Numeri, durate e orari nella lingua scelta. */
object Format {
    private const val METERS_PER_MILE = 1609.344

    fun number(c: Context, v: Double, decimals: Int = 0): String =
        NumberFormat.getNumberInstance(Lang.locale(c)).apply {
            minimumFractionDigits = decimals
            maximumFractionDigits = decimals
        }.format(v)

    fun steps(c: Context, v: Double): String = number(c, v.roundToLong().toDouble())

    fun goalPercent(steps: Double, goal: Int): Int = (steps * 100 / goal).toInt()

    fun duration(minutes: Double): String {
        val m = minutes.roundToInt()
        return if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min"
    }

    fun shortDuration(minutes: Double): String {
        val m = minutes.roundToInt()
        return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
    }

    fun distance(c: Context, meters: Double): String =
        if (Settings.miles(c)) number(c, meters / METERS_PER_MILE, 2) + " mi" else number(c, meters / 1000, 2) + " km"

    /** "31:24" oppure "1:05:09". */
    fun clock(seconds: Double): String {
        val s = seconds.roundToInt()
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    /** Da secondi per chilometro a "5'32\" /km". */
    fun pace(c: Context, secondsPerKm: Double): String {
        val miles = Settings.miles(c)
        return minutesSeconds(if (miles) secondsPerKm * METERS_PER_MILE / 1000 else secondsPerKm) + if (miles) " /mi" else " /km"
    }

    /** Il passo del nuoto, ogni 100 metri. */
    fun swimPace(secondsPerKm: Double): String = minutesSeconds(secondsPerKm / 10) + " /100 m"

    private fun minutesSeconds(v: Double): String = v.roundToInt().let { "${it / 60}'%02d\"".format(it % 60) }

    fun speed(c: Context, kmh: Double): String =
        if (Settings.miles(c)) number(c, kmh * 1000 / METERS_PER_MILE, 1) + " mph" else number(c, kmh, 1) + " km/h"

    fun height(c: Context, meters: Double): String =
        if (Settings.miles(c)) number(c, meters / 0.3048) + " ft" else number(c, meters) + " m"

    /** Solo l'ora se è di oggi, altrimenti giorno e ora ("28 dic 03:51"). */
    fun stamp(c: Context, ms: Long): String {
        if (ms <= 0L) return Lang.s(c, R.string.nd)
        val t = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
        val pattern = when {
            t.toLocalDate() == LocalDate.now() -> "HH:mm"
            t.year == LocalDate.now().year -> "d MMM HH:mm"
            else -> "d MMM yyyy HH:mm"
        }
        return DateTimeFormatter.ofPattern(pattern, Lang.locale(c)).format(t)
    }

    fun dayShort(c: Context, d: LocalDate): String = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Lang.locale(c))

    /** Giorno e mese, per gli assi. */
    fun dayMonth(c: Context, d: LocalDate): String = DateTimeFormatter.ofPattern("d MMM", Lang.locale(c)).format(d)

    fun dayYear(c: Context, d: LocalDate): String = DateTimeFormatter.ofPattern("d MMMM yyyy", Lang.locale(c)).format(d)

    fun dayLong(c: Context, d: LocalDate): String =
        if (d == LocalDate.now()) Lang.s(c, R.string.today)
        else DateTimeFormatter.ofPattern("EEE d MMM", Lang.locale(c)).format(d)
}
