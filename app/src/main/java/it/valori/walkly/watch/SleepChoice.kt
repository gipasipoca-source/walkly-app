package it.valori.walkly.watch

import android.content.Context
import java.io.File

/** "Non dormivo", o un sonno rimesso: vale più di quello che dicono l'orologio e Walkly. Solo nella memoria privata, orari in secondi. */
internal class SleepChoice(val start: Long, val end: Long, val slept: Boolean) {
    /** L'orologio può rimandare lo stesso sonno con orari un po' diversi: è quello se almeno metà sta qui dentro. */
    private fun about(from: Long, to: Long) = 2 * (minOf(to, end) - maxOf(from, start)) >= to - from

    companion object {
        /** Un po' più a lungo dei file dell'orologio. */
        private const val KEEP = 40 * 86_400L

        /** null = non ha detto niente. */
        fun of(all: List<SleepChoice>, s: Sleep): Boolean? = all.lastOrNull { it.about(s.start, s.end) }?.slept

        /** La scelta nuova prende il posto di quelle sullo stesso sonno. */
        fun with(all: List<SleepChoice>, new: SleepChoice, now: Long): List<SleepChoice> =
            all.filter { it.end > now - KEEP && !new.about(it.start, it.end) } + new

        @Synchronized
        fun set(c: Context, start: Long, end: Long, slept: Boolean) {
            val all = with(load(c), SleepChoice(start, end, slept), System.currentTimeMillis() / 1000)
            val draft = File(c.filesDir, "sleep-choices.tmp")
            draft.writeText(all.joinToString("\n") { "${it.start} ${it.end} ${if (it.slept) 1 else 0}" })
            draft.renameTo(file(c))
        }

        @Synchronized
        fun load(c: Context): List<SleepChoice> = try {
            file(c).readLines().mapNotNull { l -> l.split(' ').takeIf { it.size == 3 }?.let { SleepChoice(it[0].toLong(), it[1].toLong(), it[2] == "1") } }
        } catch (e: Exception) {
            emptyList()
        }

        private fun file(c: Context) = File(c.filesDir, "sleep-choices")
    }
}
