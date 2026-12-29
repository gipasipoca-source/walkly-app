package it.valori.walkly.watch

import android.content.Context
import it.valori.walkly.Format
import it.valori.walkly.Lang
import it.valori.walkly.R
import it.valori.walkly.Settings
import it.valori.walkly.Snapshot
import java.time.LocalDate

/**
 * Avvisa sull'orologio, una volta al giorno, quando i passi mostrati da Walkly (orologio più telefono) arrivano all'obiettivo.
 * Se l'orologio non è collegato l'avviso parte al prossimo controllo della stessa giornata.
 */
object GoalNotice {
    private const val DAY = "goal_day"
    private fun prefs(c: Context) = c.getSharedPreferences("notices", Context.MODE_PRIVATE)

    fun on(c: Context): Boolean = prefs(c).getBoolean("goal", false)
    fun set(c: Context, on: Boolean) = prefs(c).edit().putBoolean("goal", on).apply()

    /** I valori salvati, aggiornati con quelli in tempo reale. */
    fun check(c: Context) {
        if (on(c)) Snapshot.load(c)?.forToday()?.live(WatchLink.state.value)?.let { check(c, it) }
    }

    @Synchronized
    internal fun check(c: Context, s: Snapshot, today: LocalDate = LocalDate.now(), send: (WatchNotice) -> Boolean = WatchLink::notify) {
        val steps = s.steps.takeIf { it.ok }?.value ?: return
        if (!on(c) || s.day != today || steps < Settings.goal(c) || prefs(c).getString(DAY, null) == today.toString()) return
        val phone = s.phone?.extra ?: 0.0
        val body = Lang.s(c, R.string.n_steps, Format.steps(c, steps)) +
            if (phone >= 1) " · " + Lang.s(c, R.string.goal_from_phone, Format.steps(c, phone)) else ""
        val notice = WatchNotice(WatchNotifications.id("goal"), c.packageName, "Walkly", Lang.s(c, R.string.goal_reached), body, System.currentTimeMillis(), null)
        if (send(notice)) prefs(c).edit().putString(DAY, today.toString()).apply()
    }
}
