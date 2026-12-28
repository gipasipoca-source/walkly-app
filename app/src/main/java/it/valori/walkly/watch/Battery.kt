package it.valori.walkly.watch

import android.content.Context

/** Una lettura della batteria dell'orologio, in millisecondi. */
class BatteryPoint(val at: Long, val level: Int, val charging: Boolean)

/** Le letture della batteria e quello che se ne ricava. */
class Battery(val points: List<BatteryPoint>, told: Long) {
    /** L'ultima ricarica: detta dall'orologio, o vista da Walkly se è più recente; 0 = non ancora nota. */
    val chargedAt: Long = maxOf(told, points.zipWithNext().lastOrNull { (a, b) -> a.charging || b.level >= a.level + RISE }?.second?.at ?: 0L)

    val charging: Boolean get() = points.lastOrNull()?.charging == true

    /** Quanto scende in un millisecondo, dal periodo fra due ricariche più recente con abbastanza letture; null = non si sa ancora. */
    private val pace: Double? = periods().asReversed().firstNotNullOfOrNull(::pace)

    /** Quando si scaricherà, se continua così; null = in carica o troppo presto per dirlo. */
    val emptyAt: Long? = points.lastOrNull()?.takeIf { !it.charging }?.let { last ->
        pace?.let { p ->
            // Il livello attuale è cominciato quando è comparso, non all'ultima lettura.
            val since = periods().last().first { it.level <= last.level }.at
            since + (last.level / p).toLong()
        }
    }

    /** Le letture divise a ogni ricarica, senza quelle fatte mentre era in carica. */
    private fun periods(): List<List<BatteryPoint>> {
        val out = arrayListOf(arrayListOf<BatteryPoint>())
        var before: BatteryPoint? = null
        for (p in points) {
            val b = before
            if (b != null && (b.charging || p.level >= b.level + RISE) && out.last().isNotEmpty()) out.add(ArrayList())
            if (!p.charging) out.last().add(p)
            before = p
        }
        return out.filter { it.isNotEmpty() }
    }

    private fun pace(period: List<BatteryPoint>): Double? {
        // Contano solo i momenti in cui il numero cambia: prima del primo cambio non si sa da quanto era a quel livello.
        val steps = ArrayList<BatteryPoint>()
        for (p in period) if (p.level < (steps.lastOrNull()?.level ?: Int.MAX_VALUE)) steps += p
        if (steps.size < 3) return null
        val first = steps[1]
        val last = steps.last()
        if (first.level - last.level < MIN_DROP || last.at - first.at < MIN_SPAN) return null
        return (first.level - last.level).toDouble() / (last.at - first.at)
    }

    companion object {
        private const val RISE = 2
        private const val MIN_DROP = 2
        private const val MIN_SPAN = 12 * 3_600_000L
        private const val HOUR = 3_600_000L
        private const val KEEP = 60 * 24 * HOUR

        private fun prefs(c: Context) = c.getSharedPreferences("battery", Context.MODE_PRIVATE)

        fun load(c: Context): Battery = Battery(
            prefs(c).getString("points", "")!!.split(';').mapNotNull { row ->
                val v = row.split(',').mapNotNull { it.toLongOrNull() }
                if (v.size == 3) BatteryPoint(v[0], v[1].toInt(), v[2] == 1L) else null
            },
            prefs(c).getLong("charged", 0L),
        )

        /** Aggiunge una lettura. [told] = ultima ricarica secondo l'orologio, in secondi; null se non la dice. */
        @Synchronized
        fun add(c: Context, level: Int, charging: Boolean, told: Long?, now: Long = System.currentTimeMillis()): Battery {
            val old = load(c).points.filter { it.at in now - KEEP..now }
            val last = old.lastOrNull()
            // Una lettura uguale serve solo ogni tanto, per sapere fin dove arriva la linea.
            val same = last != null && last.level == level && last.charging == charging
            val all = if (same && now - last!!.at < HOUR) old else old + BatteryPoint(now, level, charging)
            val e = prefs(c).edit().putString("points", all.joinToString(";") { "${it.at},${it.level},${if (it.charging) 1 else 0}" })
            // Un orario futuro o di più di un anno fa non può essere quello dell'ultima ricarica.
            told?.times(1000)?.takeIf { it in now - 365 * 24 * HOUR..now }?.let { e.putLong("charged", it) }
            e.apply()
            return load(c)
        }
    }
}
