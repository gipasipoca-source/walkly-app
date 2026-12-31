// Walkly: Copyright (C) 2026 gipasipoca-source e autori di Gadgetbridge. Licenza AGPL-3.0-or-later, vedi LICENSE.
package it.valori.walkly.watch

/**
 * Quando vale un'impostazione dello schermo: always-on display o solleva per attivare. I messaggi vengono da
 * AstroBox-NG-Module-Pb (AGPL-3.0): TimingSetting e WristScreen.
 */
data class ScreenTiming(
    val mode: Int,
    /** L'inizio e la fine in minuti dalla mezzanotte; null = l'orologio non li ha detti. */
    val from: Int?,
    val to: Int?,
    /** Quanto è sensibile il gesto del polso; null = l'orologio non l'ha detto. */
    val sensitivity: Int? = null,
    /** Le altre voci tornano all'orologio come sono arrivate. */
    val rest: List<Byte> = emptyList(),
) {
    /** Se l'orologio ha fatto quello che gli si è chiesto: gli orari contano solo quando si usano. */
    fun same(o: ScreenTiming) = mode == o.mode && sensitivity == o.sensitivity && (mode != TIMED || from == o.from && to == o.to)

    internal fun encode(): ByteArray {
        val m = ProtoWriter().int(1, mode)
        fun time(field: Int, at: Int?) = at?.let { m.bytes(field, ProtoWriter().int(1, it / 60).int(2, it % 60).done()) }
        time(2, from)
        time(3, to)
        sensitivity?.let { m.int(4, it) }
        return m.done() + rest.toByteArray()
    }

    companion object {
        const val ALWAYS = 0
        const val TIMED = 1
        const val OFF = 2
        const val SMART = 3

        /** null se non dice quando vale. [wrist]: ha anche la sensibilità. */
        internal fun of(m: ProtoMessage, wrist: Boolean): ScreenTiming? {
            fun time(field: Int) = m.message(field)?.let { t -> (t.int(1) ?: 0) * 60 + (t.int(2) ?: 0) }?.takeIf { it in 0 until 24 * 60 }
            val rest = if (wrist) m.except(1, 2, 3, 4) else m.except(1, 2, 3)
            return ScreenTiming(m.int(1)?.takeIf { it in ALWAYS..SMART } ?: return null, time(2), time(3), if (wrist) m.int(4) else null, rest.toList())
        }
    }
}
