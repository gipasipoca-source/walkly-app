package it.valori.walkly

import android.content.Context
import java.io.File

/**
 * I passi contati dal telefono, divisi in intervalli di 5 minuti. Li conta Android da solo e li scrive in Health Connect:
 * Walkly li legge soltanto, senza consumare altra batteria.
 */
class PhoneSteps(
    val slots: Map<Long, Double>,
    /** I minuti di ogni intervallo camminati a passo svelto. */
    val brisk: Map<Long, Double> = emptyMap(),
) {
    /** Un pezzo di passi: da quando a quando, in secondi, e chi lo ha scritto. */
    class Piece(val from: Long, val to: Long, val count: Long, val origin: String)

    fun save(c: Context, month: Boolean = false) = file(c, month).writeText(slots.entries.joinToString("\n") { "${it.key} ${it.value} ${brisk[it.key] ?: 0.0}" })

    companion object {
        /** Quanto dura un intervallo, in secondi. */
        const val SLOT = 300L

        /** Da quanti passi al minuto una camminata vale come attività moderata: la soglia usata negli studi sugli adulti. */
        const val BRISK = 100

        /** Come Health Connect chiama questo telefono: "android" fino a giugno 2026, poi un nome suo per ogni app. */
        fun isPhone(origin: String) = origin == "android" || origin.startsWith("com.android.healthconnect.phone.")

        fun of(pieces: List<Piece>): PhoneSteps {
            val byOrigin = HashMap<String, HashMap<Long, Double>>()
            val fast = HashMap<String, HashMap<Long, Double>>()
            for (p in pieces) {
                val length = p.to - p.from
                // Pochi secondi non dicono niente sul passo.
                val quick = length >= 20 && p.count * 60.0 / length >= BRISK
                val slots = byOrigin.getOrPut(p.origin) { HashMap() }
                val end = maxOf(p.to, p.from + 1)
                for (slot in p.from / SLOT..(end - 1) / SLOT) {
                    val inside = minOf(end, (slot + 1) * SLOT) - maxOf(p.from, slot * SLOT)
                    slots[slot] = (slots[slot] ?: 0.0) + p.count * inside.toDouble() / (end - p.from)
                    if (quick) fast.getOrPut(p.origin) { HashMap() }.merge(slot, inside / 60.0, Double::plus)
                }
            }
            // Con due nomi per lo stesso telefono i passi sono gli stessi: vale il più grande, non la somma.
            fun biggest(of: Collection<Map<Long, Double>>) = HashMap<Long, Double>().apply { for (slots in of) for ((k, v) in slots) merge(k, v, ::maxOf) }
            return PhoneSteps(biggest(byOrigin.values), biggest(fast.values).mapValues { minOf(it.value, SLOT / 60.0) })
        }

        /** L'ultima lettura; null se i passi del telefono sono spenti o non ce ne sono. */
        fun load(c: Context, month: Boolean = false): PhoneSteps? {
            if (!Settings.phoneSteps(c)) return null
            return try {
                val lines = file(c, month).readLines().map { it.split(' ') }
                PhoneSteps(
                    lines.associate { it[0].toLong() to it[1].toDouble() },
                    lines.associate { it[0].toLong() to (it.getOrNull(2)?.toDouble() ?: 0.0) },
                ).takeIf { it.slots.isNotEmpty() }
            } catch (e: Exception) {
                null
            }
        }

        fun clear(c: Context) {
            file(c, false).delete()
            file(c, true).delete()
        }

        /** Gli ultimi 7 giorni si rileggono spesso; il mese intero solo per la cronologia. */
        private fun file(c: Context, month: Boolean) = File(c.filesDir, if (month) "phone-steps-month" else "phone-steps")
    }
}

/**
 * Quanti passi di un giorno vengono dal telefono. [watch] = il totale dell'orologio, null se manca;
 * [counted] = quanti di quelli sono anche nelle sue misure minuto per minuto;
 * [sure] = passi del telefono mentre l'orologio era fermo e non al polso;
 * [open] = passi del telefono in momenti di cui l'orologio non ha ancora detto niente.
 */
data class PhoneShare(val watch: Double?, val counted: Double, val sure: Double, val open: Double) {
    /** I passi [open] possono essere già nel totale dell'orologio: si aggiunge solo quello che avanza. */
    val extra: Double get() = sure + maxOf(0.0, open - maxOf(0.0, (watch ?: 0.0) - counted))
    val total: Double get() = (watch ?: 0.0) + extra
}
