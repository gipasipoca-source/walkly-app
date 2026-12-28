package it.valori.walkly

/** Le schede di Passi, nell'ordine iniziale. [sizes] = si può scegliere fra metà larghezza e larghezza intera. */
enum class Card(val wide: Boolean, val sizes: Boolean) {
    RINGS(true, false), HEART(false, true), STRESS(false, true), SPO2(false, true), RESTING(false, true),
    SLEEP(false, true), DISTANCE(false, true), WEATHER(true, true), CHART(true, false),
}

/** Una scheda al suo posto. */
data class Slot(val card: Card, val wide: Boolean = card.wide, val hidden: Boolean = false)

object Cards {
    val DEFAULT: List<Slot> = Card.entries.map { Slot(it) }

    fun encode(slots: List<Slot>): String = slots.joinToString(",") { "${it.card.name}:${if (it.wide) "w" else "h"}:${if (it.hidden) "0" else "1"}" }

    /** Schede sconosciute o doppie si saltano; quelle che mancano vanno in fondo, così nessuna si perde. */
    fun decode(text: String?): List<Slot> {
        val saved = text.orEmpty().split(',').mapNotNull { part ->
            val (name, size, shown) = part.split(':').takeIf { it.size == 3 } ?: return@mapNotNull null
            val card = Card.entries.firstOrNull { it.name == name } ?: return@mapNotNull null
            Slot(card, if (card.sizes) size == "w" else card.wide, card.sizes && shown == "0")
        }.distinctBy { it.card }
        return saved + DEFAULT.filter { d -> saved.none { it.card == d.card } }
    }

    fun move(slots: List<Slot>, card: Card, to: Card): List<Slot> {
        val from = slots.indexOfFirst { it.card == card }
        val at = slots.indexOfFirst { it.card == to }
        if (from < 0 || at < 0 || from == at) return slots
        return slots.toMutableList().apply { add(at, removeAt(from)) }
    }

    fun change(slots: List<Slot>, card: Card, how: (Slot) -> Slot): List<Slot> = slots.map { if (it.card == card) how(it) else it }
}
