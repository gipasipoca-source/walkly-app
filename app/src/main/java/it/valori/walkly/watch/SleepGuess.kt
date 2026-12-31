package it.valori.walkly.watch

import android.content.Context
import java.io.File

/**
 * Il sonno che l'orologio non ha riconosciuto, come succede a chi dorme di giorno: un lungo periodo con il battito basso,
 * senza passi e senza usare il telefono. È una stima: chi sta sveglio e fermo a lungo le sembra addormentato.
 */
internal object SleepGuess {
    /** In minuti. Sotto [LEAST] può essere un film sul divano, sopra [MOST] è altro. */
    private const val LEAST = 180
    private const val MOST = 14 * 60

    /** Fra due misure più lontane di così non si sa se l'orologio era al polso. */
    private const val SILENCE = 45

    /** Un momento calmo più corto di così, fra un segno di veglia e l'altro, non è sonno. */
    private const val CALM = 20

    /** Alzarsi per meno di così non divide il sonno. */
    private const val UP = 60

    /** Da quanti passi al minuto si è di sicuro in piedi. */
    private const val STEPS = 5

    /** Di quanti battiti un altro sonno può superare quello principale: sul divano il cuore resta di solito più veloce. */
    private const val ABOVE = 4

    /** Quanto deve cambiare il battito fra veglia e riposo perché dica qualcosa. */
    private const val SWING = 8

    /**
     * I sonni fra i minuti [from] e [to] che [mine] accetta, dal più lungo; vuoto = niente di abbastanza chiaro, o non ancora finito.
     * [used] = quando si è usato il telefono, in secondi.
     */
    fun find(minutes: Map<Long, Minute>, used: List<LongRange>, from: Long, to: Long, mine: (Sleep) -> Boolean): List<Sleep> {
        val seen = (from until to).mapNotNull { k -> minutes[k]?.let { k to it } }
        val beats = seen.mapNotNull { (k, m) -> m.bpm?.let { k to it } }
        if (beats.size < 12) return emptyList()
        val sorted = beats.map { it.second }.sorted()
        val rest = sorted[sorted.size / 10]
        val busy = sorted[sorted.size * 9 / 10]
        if (busy - rest < SWING) return emptyList()
        val limit = (rest + busy) / 2.0

        val up = HashSet<Long>()
        for ((k, m) in seen) if ((m.steps ?: 0) >= STEPS) up += k
        for (u in used) for (k in maxOf(from, u.first / 60)..minOf(to, u.last / 60)) up += k

        // I periodi col battito basso. Conta la mediana di mezz'ora: un battito alto da solo può essere un movimento nel sonno.
        val calm = ArrayList<LongRange>()
        var first = 0
        var last = 0
        var before: Long? = null
        for ((k, _) in beats) {
            while (beats[first].first < k - 15) first++
            while (last < beats.size && beats[last].first <= k + 15) last++
            val near = beats.subList(first, last).map { it.second }.sorted()
            if (near[near.size / 2] > limit) {
                before = null
                continue
            }
            if (before != null && k - before <= SILENCE) calm[calm.lastIndex] = calm.last().first..k else calm += k..k
            before = k
        }

        // Tolti i minuti in cui si era svegli di sicuro.
        val pieces = calm.flatMap { range ->
            val out = ArrayList<LongRange>()
            var start = range.first
            for (k in range) if (k in up) {
                if (k - start >= CALM) out += start until k
                start = k + 1
            }
            if (range.last - start >= CALM) out += start until range.last
            out
        }
        val nights = ArrayList<MutableList<LongRange>>()
        for (p in pieces) if (nights.isNotEmpty() && p.first - nights.last().last().last <= UP) nights.last() += p else nights += mutableListOf(p)
        val end = seen.last().first
        return nights.map { n -> Sleep(n.first().first * 60, (n.last().last + 1) * 60, n.sumOf { (it.last - it.first + 1).toInt() }, estimated = true) }
            // Se dopo non c'è ancora niente, forse si dorme ancora.
            .filter { it.minutes in LEAST..MOST && end - it.end / 60 >= CALM && mine(it) }
            .sortedByDescending { it.minutes }
    }

    /** Il battito di [other] è basso come in [main], che è di sicuro sonno? Senza battito non si può dire. */
    fun asCalm(other: Sleep, main: Sleep, minutes: Map<Long, Minute>): Boolean {
        fun middle(s: Sleep) = (s.start / 60 until s.end / 60).mapNotNull { minutes[it]?.bpm }.sorted().let { it.getOrNull(it.size / 2) }
        return (middle(other) ?: return false) <= (middle(main) ?: return false) + ABOVE
    }
}

/** Quando si è usato il telefono: solo gli orari, solo nella memoria privata di Walkly, per 35 giorni. Serve a capire quando si era svegli. */
internal object PhoneUse {
    private const val KEEP = 35 * 86_400L

    /** Uno schermo acceso per meno di così può essere una notifica. */
    private const val SHORT = 60

    private var since = 0L

    @Synchronized
    fun screen(c: Context, on: Boolean) {
        val now = System.currentTimeMillis() / 1000
        val from = since
        since = if (on) now else 0L
        if (on || from == 0L || now - from < SHORT) return
        try {
            val lines = read(c).filter { it.last > now - KEEP } + listOf(from..now)
            val draft = File(c.filesDir, "phone-use.tmp")
            draft.writeText(lines.joinToString("\n") { "${it.first} ${it.last}" })
            draft.renameTo(file(c))
        } catch (e: java.io.IOException) {
            // Non salvato: la stima farà senza.
        }
    }

    /** Dal più vecchio, in secondi. */
    fun load(c: Context): List<LongRange> = read(c)

    private fun read(c: Context): List<LongRange> = try {
        file(c).readLines().mapNotNull { l -> l.split(' ').takeIf { it.size == 2 }?.let { it[0].toLong()..it[1].toLong() } }
    } catch (e: Exception) {
        emptyList()
    }

    private fun file(c: Context) = File(c.filesDir, "phone-use")
}
