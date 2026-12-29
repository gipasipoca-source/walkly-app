package it.valori.walkly

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Perché un dato c'è o manca: un dato mancante non diventa mai uno 0. */
enum class Status { OK, NOT_GRANTED, NO_DATA, FAILED, UNAVAILABLE }

data class Metric(val status: Status, val value: Double? = null, val at: Long = 0L) {
    val ok: Boolean get() = status == Status.OK && value != null

    companion object {
        fun of(value: Double?, at: Long = 0L): Metric =
            if (value == null) Metric(Status.NO_DATA) else Metric(Status.OK, value, at)
    }
}

/** Un giorno dello storico; null = nessun dato per quel giorno. */
data class Day(
    val date: LocalDate, val steps: Double?, val sleepMin: Double?, val bpm: Double?, val stress: Double? = null,
    /** Quanti di [steps] vengono dal telefono. */
    val phone: Double = 0.0,
)

/** Tutto quello che Walkly mostra, letto in una volta sola. */
data class Snapshot(
    val day: LocalDate,
    val readAt: Long,
    /** Quando è stato scritto in Health Connect il dato più recente fra quelli letti; 0 = non noto. */
    val dataAt: Long,
    val steps: Metric,
    val distance: Metric,
    val calories: Metric,
    val active: Metric,
    val sleep: Metric,
    val heart: Metric,
    val resting: Metric,
    val spo2: Metric,
    val history: List<Day>,
    /** Da 1 a 100; arriva solo dall'orologio, Health Connect non lo prevede. */
    val stress: Metric = Metric(Status.NO_DATA),
    /** Come è fatto [steps]; null = solo orologio. */
    val phone: PhoneShare? = null,
    /** Minuti di oggi a passo svelto che non sono già in [active]; null = nessun passo misurato minuto per minuto. */
    val walk: Double? = null,
    /** Quanto è lungo un passo, in metri; null = non si sa ancora. */
    val stepMeters: Double? = null,
    /** Quante calorie attive vale un passo del telefono; null = manca il peso o la lunghezza del passo. */
    val kcalPerStep: Double? = null,
    /** [sleep] è una stima di Walkly: l'orologio non ha riconosciuto quel sonno. */
    val sleepEstimated: Boolean = false,
) {
    /** Allenamenti più camminata svelta. */
    val activity: Metric get() = if (walk == null || (active.ok && walk == 0.0)) active else Metric.of((active.takeIf { it.ok }?.value ?: 0.0) + walk)
    val activityEstimated: Boolean get() = activity != active

    /** Le calorie dell'orologio più quelle stimate per i passi che ha contato solo il telefono. */
    val burned: Metric get() = phoneKcal.let { if (it == null) calories else Metric.of((calories.takeIf { m -> m.ok }?.value ?: 0.0) + it, calories.at) }
    val burnedEstimated: Boolean get() = phoneKcal != null
    private val phoneKcal: Double? get() = kcalPerStep?.let { (phone?.extra ?: 0.0) * it }?.takeIf { it >= 1 }

    /** La distanza dell'orologio più quella stimata per i passi che ha contato solo il telefono. */
    val walked: Metric get() = phoneMeters.let { if (it == null) distance else Metric.of((distance.takeIf { m -> m.ok }?.value ?: 0.0) + it, distance.at) }
    val walkedEstimated: Boolean get() = phoneMeters != null
    private val phoneMeters: Double? get() = stepMeters?.let { (phone?.extra ?: 0.0) * it }?.takeIf { it >= 10 }

    /** Dopo mezzanotte i valori salvati ieri non sono più "di oggi": si mostrano come mancanti, non come 0. */
    fun forToday(today: LocalDate = LocalDate.now()): Snapshot {
        if (day == today) return this
        val none = Metric(Status.NO_DATA)
        fun old(m: Metric) = if (m.ok) none else m
        return copy(
            day = today, steps = old(steps), distance = old(distance), calories = old(calories),
            active = old(active), sleep = old(sleep), spo2 = old(spo2), stress = old(stress), phone = null, walk = null, sleepEstimated = false,
        )
    }

    /** Solo i passi dell'orologio, per rifare i conti da capo. */
    fun withoutPhone(): Snapshot = copy(
        steps = if (phone == null) steps else Metric.of(phone.watch),
        history = history.map { if (it.phone == 0.0) it else it.copy(steps = ((it.steps ?: 0.0) - it.phone).takeIf { s -> s >= 1 }, phone = 0.0) },
        phone = null,
    )

    fun withoutPermissions(): Snapshot {
        fun none(m: Metric) = if (m.status == Status.NOT_GRANTED) Metric(Status.NO_DATA) else m
        return copy(
            steps = none(steps), distance = none(distance), calories = none(calories), active = none(active), sleep = none(sleep),
            heart = none(heart), resting = none(resting), spo2 = none(spo2), stress = none(stress),
        )
    }

    fun save(c: Context) {
        val o = JSONObject().put("day", day.toString()).put("readAt", readAt).put("dataAt", dataAt)
        for ((k, m) in metrics()) o.put(k, JSONObject().put("s", m.status.name).put("v", m.value ?: JSONObject.NULL).put("at", m.at))
        val h = JSONArray()
        for (d in history) {
            h.put(
                JSONObject().put("d", d.date.toString()).put("steps", d.steps ?: JSONObject.NULL)
                    .put("sleep", d.sleepMin ?: JSONObject.NULL).put("bpm", d.bpm ?: JSONObject.NULL)
                    .put("stress", d.stress ?: JSONObject.NULL).put("phone", d.phone)
            )
        }
        o.put("sleepE", sleepEstimated).put("history", h).put("walk", walk ?: JSONObject.NULL).put("stepMeters", stepMeters ?: JSONObject.NULL).put("kcalPerStep", kcalPerStep ?: JSONObject.NULL)
        phone?.let {
            o.put("phone", JSONObject().put("watch", it.watch ?: JSONObject.NULL).put("counted", it.counted).put("sure", it.sure).put("open", it.open))
        }
        c.getSharedPreferences("snapshot", Context.MODE_PRIVATE).edit().putString("json", o.toString()).apply()
    }

    private fun metrics() = listOf(
        "steps" to steps, "distance" to distance, "calories" to calories, "active" to active,
        "sleep" to sleep, "heart" to heart, "resting" to resting, "spo2" to spo2, "stress" to stress,
    )

    companion object {
        private fun num(o: JSONObject, key: String): Double? = if (o.isNull(key)) null else o.getDouble(key)

        /** L'ultima lettura salvata, già adattata al giorno di oggi; null se non c'è o non è leggibile. */
        fun load(c: Context): Snapshot? {
            val text = c.getSharedPreferences("snapshot", Context.MODE_PRIVATE).getString("json", null) ?: return null
            return try {
                val o = JSONObject(text)
                fun m(k: String): Metric = o.getJSONObject(k).let { Metric(Status.valueOf(it.getString("s")), num(it, "v"), it.getLong("at")) }
                val h = o.getJSONArray("history")
                Snapshot(
                    LocalDate.parse(o.getString("day")), o.getLong("readAt"), o.getLong("dataAt"),
                    m("steps"), m("distance"), m("calories"), m("active"), m("sleep"), m("heart"), m("resting"), m("spo2"),
                    (0 until h.length()).map { i ->
                        h.getJSONObject(i).let { Day(LocalDate.parse(it.getString("d")), num(it, "steps"), num(it, "sleep"), num(it, "bpm"), num(it, "stress"), it.optDouble("phone", 0.0)) }
                    },
                    if (o.has("stress")) m("stress") else Metric(Status.NO_DATA),
                    o.optJSONObject("phone")?.let { PhoneShare(num(it, "watch"), it.getDouble("counted"), it.getDouble("sure"), it.getDouble("open")) },
                    num(o, "walk"), num(o, "stepMeters"), num(o, "kcalPerStep"), o.optBoolean("sleepE"),
                ).forToday()
            } catch (e: Exception) {
                null
            }
        }
    }
}
