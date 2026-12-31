package it.valori.walkly

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/** Tutto quello che Walkly sa di un giorno; null = quel dato manca, non vale 0. */
data class DayLog(
    val date: LocalDate,
    val steps: Double? = null,
    /** Quanti di [steps] vengono dal telefono. */
    val phone: Double = 0.0,
    val meters: Double? = null,
    val kcal: Double? = null,
    /** Allenamenti più camminata svelta, in minuti. */
    val activity: Double? = null,
    val sleep: Double? = null,
    /** Battito medio, minimo e massimo. */
    val bpm: Double? = null,
    val bpmLow: Double? = null,
    val bpmHigh: Double? = null,
    val resting: Double? = null,
    val stress: Double? = null,
    val spo2: Double? = null,
    val metersEstimated: Boolean = false,
    val kcalEstimated: Boolean = false,
    val activityEstimated: Boolean = false,
    val sleepEstimated: Boolean = false,
    /** Minuti di sonno che l'orologio ha segnato lontano dal polso: non si salvano, tolgono quelli salvati prima. */
    val falseSleep: Double? = null,
) {
    val empty: Boolean get() = listOf(steps, meters, kcal, activity, sleep, bpm, resting, stress, spo2).all { it == null }

    fun day() = Day(date, steps, sleep, bpm, stress, phone)

    /** Questo giorno, con i dati che gli mancano presi da [older]. */
    fun over(older: DayLog?): DayLog = if (older == null) this else copy(
        steps = steps ?: older.steps, phone = if (steps == null) older.phone else phone,
        meters = meters ?: older.meters, metersEstimated = if (meters == null) older.metersEstimated else metersEstimated,
        kcal = kcal ?: older.kcal, kcalEstimated = if (kcal == null) older.kcalEstimated else kcalEstimated,
        activity = activity ?: older.activity, activityEstimated = if (activity == null) older.activityEstimated else activityEstimated,
        sleep = sleep ?: older.sleep, sleepEstimated = if (sleep == null) older.sleepEstimated else sleepEstimated,
        bpm = bpm ?: older.bpm, bpmLow = if (bpm == null) older.bpmLow else bpmLow, bpmHigh = if (bpm == null) older.bpmHigh else bpmHigh,
        resting = resting ?: older.resting, stress = stress ?: older.stress, spo2 = spo2 ?: older.spo2,
    )

    companion object {
        /** Il giorno in corso, con i valori che si vedono in Passi. */
        fun of(s: Snapshot): DayLog {
            fun v(m: Metric) = m.takeIf { it.ok }?.value
            return DayLog(
                s.day, v(s.steps), s.phone?.extra ?: 0.0, v(s.walked), v(s.burned), v(s.activity), v(s.sleep),
                metersEstimated = s.walkedEstimated, kcalEstimated = s.burnedEstimated, activityEstimated = s.activityEstimated,
                sleepEstimated = s.sleepEstimated,
            )
        }
    }
}

/**
 * La cronologia: una riga per giorno, solo nella memoria privata di Walkly. I giorni non scadono: restano anche quando
 * Health Connect e l'orologio non li hanno più.
 */
object Diary {
    /** Quanti giorni si rifanno da capo a ogni lettura: quelli che Health Connect fa ancora leggere. */
    const val DAYS = 30

    fun load(c: Context): List<DayLog> = try {
        decode(file(c).readText())
    } catch (e: Exception) {
        emptyList()
    }

    /**
     * Unisce i giorni appena letti a quelli salvati. Se la lettura non era completa ([full] falso) un giorno salvato
     * con più passi resta com'era.
     */
    fun merge(saved: List<DayLog>, read: List<DayLog>, full: Boolean): List<DayLog> {
        val days = saved.associateBy { it.date }.toMutableMap()
        for (new in read) {
            val old = days[new.date]?.let { if (new.falseSleep != null && (it.sleep ?: 0.0) <= new.falseSleep) it.copy(sleep = null, sleepEstimated = false) else it }
            days[new.date] = if (!full && old != null && (old.steps ?: 0.0) > (new.steps ?: 0.0)) old.over(new) else new.over(old).copy(falseSleep = null)
        }
        return days.values.filter { !it.empty }.sortedBy { it.date }
    }

    fun save(c: Context, days: List<DayLog>) {
        val draft = File(c.filesDir, "diary.tmp")
        draft.writeText(encode(days))
        draft.renameTo(file(c))
    }

    /** Quando è stata aggiornata l'ultima volta; 0 = mai. */
    fun savedAt(c: Context): Long = file(c).lastModified()

    fun encode(days: List<DayLog>): String = JSONArray().apply {
        for (d in days) put(JSONObject().put("d", d.date.toString()).apply {
            for ((k, v) in listOf(
                "steps" to d.steps, "phone" to d.phone.takeIf { it > 0 }, "meters" to d.meters, "kcal" to d.kcal, "activity" to d.activity,
                "sleep" to d.sleep, "bpm" to d.bpm, "low" to d.bpmLow, "high" to d.bpmHigh, "resting" to d.resting, "stress" to d.stress, "spo2" to d.spo2,
            )) if (v != null) put(k, v)
            for ((k, on) in listOf("metersE" to d.metersEstimated, "kcalE" to d.kcalEstimated, "activityE" to d.activityEstimated, "sleepE" to d.sleepEstimated)) if (on) put(k, true)
        })
    }.toString()

    fun decode(text: String): List<DayLog> {
        val all = JSONArray(text)
        return (0 until all.length()).map { i ->
            val o = all.getJSONObject(i)
            fun v(k: String): Double? = if (o.has(k)) o.getDouble(k) else null
            DayLog(
                LocalDate.parse(o.getString("d")), v("steps"), v("phone") ?: 0.0, v("meters"), v("kcal"), v("activity"), v("sleep"),
                v("bpm"), v("low"), v("high"), v("resting"), v("stress"), v("spo2"),
                o.optBoolean("metersE"), o.optBoolean("kcalE"), o.optBoolean("activityE"), o.optBoolean("sleepE"),
            )
        }
    }

    /** Gli ultimi [count] giorni fino a [today], anche quelli senza dati. Prima del primo dato non c'è niente da mostrare: si parte da lì, ma mai meno di una settimana. */
    fun last(days: List<DayLog>, count: Int, today: LocalDate): List<DayLog> {
        val byDate = days.associateBy { it.date }
        val all = (count - 1 downTo 0).map { today.minusDays(it.toLong()) }.map { byDate[it] ?: DayLog(it) }
        val first = all.indexOfFirst { !it.empty }
        return all.drop(if (first < 0) maxOf(0, count - 7) else minOf(first, maxOf(0, count - 7)))
    }

    private fun file(c: Context) = File(c.filesDir, "diary")
}
