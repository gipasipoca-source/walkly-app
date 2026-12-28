// Walkly: Copyright (C) 2026 gipasipoca-source e autori di Gadgetbridge. Licenza AGPL-3.0-or-later, vedi LICENSE.
package it.valori.walkly.watch

/**
 * Misura del cuore e del sonno, com'è impostata sull'orologio: viaggiano in un solo messaggio.
 * Le voci null sono quelle che questo orologio non ha.
 */
data class HeartSetting(
    val on: Boolean,
    /** Ogni quanti minuti; 0 = decide l'orologio. */
    val interval: Int,
    /** Avviso di battito alto e basso a riposo: acceso, e la soglia in battiti al minuto (0 = mai scelta). */
    val highOn: Boolean,
    val high: Int,
    val lowOn: Boolean?,
    val low: Int,
    val irregular: Boolean?,
    /** Fasi del sonno più precise, qualità del respiro e respiri al minuto nel sonno. */
    val advancedSleep: Boolean?,
    val breathing: Boolean?,
    val respiration: Boolean?,
    /** Le altre voci, che Walkly non conosce: tornano all'orologio come sono arrivate. */
    val rest: List<Byte> = emptyList(),
) {
    internal fun encode(): ByteArray {
        val m = ProtoWriter().int(1, if (on) 0 else 1).int(2, interval).int(3, if (highOn) 1 else 0).int(4, high)
        advancedSleep?.let { m.bytes(5, ProtoWriter().int(1, if (it) 1 else 0).done()) }
        lowOn?.let { m.bytes(8, ProtoWriter().int(1, if (it) 1 else 0).int(2, low).done()) }
        for ((field, value) in listOf(9 to breathing, 10 to irregular, 11 to respiration)) value?.let { m.int(field, if (it) 1 else 2) }
        return m.done() + rest.toByteArray()
    }

    companion object {
        val INTERVALS = listOf(0, 1, 10, 30)
        val HIGH = listOf(100, 110, 120, 130, 140, 150)
        val LOW = listOf(40, 45, 50)

        internal fun of(m: ProtoMessage): HeartSetting {
            // 1 acceso, 2 spento; 0 o assente = l'orologio non ce l'ha.
            fun choice(field: Int) = when (m.int(field)) { 1 -> true; 2 -> false; else -> null }
            val low = m.message(8)
            return HeartSetting(
                m.int(1) != 1, m.int(2) ?: 0, m.int(3) == 1, m.int(4) ?: 0, low?.let { it.int(1) == 1 }, low?.int(2) ?: 0,
                choice(10), m.message(5)?.let { it.int(1) == 1 }, choice(9), choice(11), m.except(1, 2, 3, 4, 5, 8, 9, 10, 11).toList(),
            )
        }
    }
}
