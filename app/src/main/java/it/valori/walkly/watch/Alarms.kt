// Walkly: Copyright (C) 2026 gipasipoca-source e autori di Gadgetbridge. Licenza AGPL-3.0-or-later, vedi LICENSE.
package it.valori.walkly.watch

/** Una sveglia com'è sull'orologio. [days] conta solo con [WEEKLY]: 1 lunedì, 2 martedì, 4 mercoledì… */
data class WatchAlarm(
    /** Il numero che le dà l'orologio; 0 = nuova. */
    val id: Int,
    val hour: Int,
    val minute: Int,
    val repeat: Int,
    val days: Int,
    val on: Boolean,
    /** Le altre impostazioni della sveglia, che Walkly non conosce: tornano all'orologio come sono arrivate. */
    val rest: List<Byte> = emptyList(),
    /** Suona un po' prima se trova il sonno leggero; null = l'orologio non lo dice. */
    val smart: Boolean? = null,
) {
    /** Uguale per chi la usa: stessa ora, stessi giorni, accesa o spenta. */
    fun same(o: WatchAlarm) = hour == o.hour && minute == o.minute && repeat == o.repeat && on == o.on && (smart == true) == (o.smart == true) && (repeat != WEEKLY || days == o.days)

    internal fun details(): ByteArray {
        val m = ProtoWriter().bytes(2, ProtoWriter().int(1, hour).int(2, minute).done()).int(3, repeat)
        if (repeat != ONCE && repeat != DAILY) m.int(4, days)
        m.int(5, if (on) 1 else 0)
        // 1 = intelligente, 2 = normale.
        val kind = if (smart == null && id != 0) ByteArray(0) else ProtoWriter().int(7, if (smart == true) 1 else 2).done()
        return m.done() + rest.toByteArray() + kind
    }

    companion object {
        const val ONCE = 0
        const val DAILY = 1
        const val WEEKLY = 5

        internal fun of(m: ProtoMessage): WatchAlarm? {
            val id = m.int(1) ?: return null
            val d = m.message(2) ?: return null
            val time = d.message(2) ?: return null
            return WatchAlarm(
                id, time.int(1) ?: 0, time.int(2) ?: 0, d.int(3) ?: ONCE, d.int(4) ?: 0, d.int(5) == 1,
                d.except(2, 3, 4, 5, 7).toList(), d.int(7)?.let { it == 1 },
            )
        }
    }
}

/** Le sveglie dell'orologio; [max] = quante ne tiene, null se non lo dice. */
data class AlarmList(val items: List<WatchAlarm>, val max: Int?) {
    val full get() = max != null && items.size >= max
}

/** A che punto è una modifica: vale solo quando l'elenco riletto dall'orologio la contiene. */
enum class AlarmChange { NONE, WAITING, UNCONFIRMED, OUTDATED }

/**
 * Una modifica alla volta: [before] null = nuova, [after] null = da eliminare.
 * Prima si rilegge l'elenco, perché la sveglia può essere cambiata sull'orologio; poi si manda; poi si rilegge per conferma.
 */
internal class AlarmEdit(val before: WatchAlarm?, val after: WatchAlarm?) {
    /** L'elenco di appena prima dell'invio; null = non ancora mandata. */
    var base: AlarmList? = null

    fun outdated(now: AlarmList) = if (before == null) now.full else before !in now.items

    fun done(now: AlarmList): Boolean {
        val old = base ?: return false
        return when {
            after == null -> now.items.size < old.items.size
            before == null -> now.items.count(after::same) > old.items.count(after::same)
            else -> now.items.any { it.id == before.id && after.same(it) }
        }
    }
}
