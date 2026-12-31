package it.valori.walkly.watch

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Com'è andata una notte, ricavato da quello che l'orologio ha già riconosciuto: le fasi non le decide Walkly.
 * Il punteggio è di Walkly e non è quello di Mi Fitness, che non si conosce: i due numeri possono essere diversi.
 */
class SleepReport internal constructor(
    /** Minuti dormiti, senza i risvegli. */
    val asleep: Int,
    /** Minuti di ogni fase; vuoto = l'orologio non le ha registrate. */
    val stages: Map<Stage, Int>,
    /** Quante volte ci si è svegliati fra l'addormentarsi e l'ultimo sonno; null = non si sa. */
    val awakenings: Int?,
    /** Battito medio e minimo, e ossigeno medio, misurati mentre si dormiva. */
    val bpm: Int?,
    val lowest: Int?,
    val spo2: Int?,
    /** Di quanti minuti l'ora in cui ci si è addormentati si scosta da quella solita; null = troppe poche notti per dirlo. */
    val shift: Int?,
    /** Il sonno l'ha stimato Walkly dal battito: vedi [SleepGuess]. */
    val estimated: Boolean = false,
    /** I sonni separati di quel giorno, in ordine; vuoto se è uno solo. */
    val parts: List<Part> = emptyList(),
    /** I riposi del pomeriggio registrati dall'orologio: si mostrano, ma non entrano nel totale né nel punteggio. */
    val naps: List<Part> = emptyList(),
    /** Tutta la notte, dal primo all'ultimo sonno. */
    val whole: Part? = null,
) {
    /** Inizio e fine in secondi. */
    class Part(val start: Long, val end: Long, val minutes: Int, val estimated: Boolean)

    /** Da 0 a 100; null senza le fasi, perché con la sola durata direbbe troppo poco. */
    val score: Int? = if (stages.isEmpty()) null else score()

    /**
     * Durata 45, continuità 20, REM 15, profondo 10, regolarità 10. Quello che manca non si conta né a favore né contro:
     * il punteggio si calcola sul resto. Le soglie sono quelle indicate di solito per un adulto.
     */
    private fun score(): Int {
        val slept = stages.filterKeys { it != Stage.AWAKE }.values.sum().toDouble()
        fun share(s: Stage) = (stages[s] ?: 0) / slept
        val parts = listOfNotNull(
            // Dormire troppo è di un sonno solo: la somma di più sonni non toglie punti.
            45 to if (asleep <= 540 || parts.isNotEmpty()) rise(asleep.toDouble(), 180.0, 420.0) else 1 - rise(asleep.toDouble(), 540.0, 900.0),
            20 to rise(slept / (slept + (stages[Stage.AWAKE] ?: 0)), 0.6, 0.9),
            // Senza monitoraggio avanzato l'orologio non riconosce la fase REM: zero vuol dire non misurata.
            (15 to rise(share(Stage.REM), 0.05, 0.2)).takeIf { (stages[Stage.REM] ?: 0) > 0 },
            10 to rise(share(Stage.DEEP), 0.03, 0.13),
            shift?.let { 10 to 1 - rise(abs(it).toDouble(), 30.0, 120.0) },
        )
        return (parts.sumOf { it.first * it.second } / parts.sumOf { it.first } * 100).roundToInt()
    }

    /** 0 fino a [from], 1 da [to] in su, in proporzione nel mezzo. */
    private fun rise(v: Double, from: Double, to: Double) = ((v - from) / (to - from)).coerceIn(0.0, 1.0)

    internal companion object {
        /** Con meno notti di così non c'è un'ora solita. */
        const val USUAL_NIGHTS = 3

        private fun part(s: Sleep) = Part(s.start, s.end, s.minutes, s.estimated)

        /**
         * [night] = i sonni della notte, in ordine; [stages] = quando comincia ogni fase (null = non registrata);
         * [bedtimes] = a che minuto, rispetto alla mezzanotte, ci si è addormentati questa notte e in quelle prima.
         */
        fun of(night: List<Sleep>, stages: List<Pair<Long, Stage?>>, minutes: Map<Long, Minute>, bedtime: Int, bedtimes: List<Int>, naps: List<Sleep> = emptyList()): SleepReport? {
            if (night.isEmpty()) return null
            val stop = night.last().end
            class Span(val stage: Stage?, val seconds: Long)
            val spans = stages.mapIndexed { i, (at, stage) -> Span(stage, (stages.getOrNull(i + 1)?.first ?: stop) - at) }.filter { it.seconds > 0 }
            val total = HashMap<Stage, Long>()
            for (s in spans) if (s.stage != null) total[s.stage] = (total[s.stage] ?: 0L) + s.seconds
            // Alzarsi e riaddormentarsi poco dopo è un risveglio, anche se per l'orologio sono due sonni.
            val pauses = night.zipWithNext { a, b -> b.start - a.end }.filter { it in 60 until PAUSE }
            val known = total.any { it.key != Stage.AWAKE }
            if (known && pauses.isNotEmpty()) total[Stage.AWAKE] = (total[Stage.AWAKE] ?: 0L) + pauses.sum()

            // Le attese prima di addormentarsi e dopo l'ultimo sonno non sono risvegli.
            val inside = spans.map { it.stage }.dropWhile { it == null || it == Stage.AWAKE }.dropLastWhile { it == null || it == Stage.AWAKE }
            var woke = pauses.size
            inside.forEachIndexed { i, s -> if (s == Stage.AWAKE && inside[i - 1].let { it != null && it != Stage.AWAKE }) woke++ }

            val measured = night.flatMap { s -> (s.start / 60 until s.end / 60).mapNotNull { minutes[it] } }
            val beats = measured.mapNotNull { it.bpm }
            val air = measured.mapNotNull { it.spo2 }
            return SleepReport(
                night.sumOf { it.minutes },
                if (known) total.mapValues { (it.value / 60.0).roundToInt() } else emptyMap(),
                woke.takeIf { known },
                beats.takeIf { it.isNotEmpty() }?.average()?.roundToInt(), beats.minOrNull(),
                air.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                // Di una stima l'ora di inizio è troppo incerta per un confronto.
                if (bedtimes.size < USUAL_NIGHTS || night.first().estimated) null else (bedtime - bedtimes.average()).roundToInt(),
                night.any { it.estimated },
                // Una breve pausa resta nella stessa notte.
                if (night.none { it.estimated } && night.zipWithNext { a, b -> b.start - a.end }.none { it >= PAUSE }) emptyList()
                else night.map(::part).takeIf { it.size > 1 }.orEmpty(),
                naps.map(::part),
                Part(night.first().start, night.last().end, night.sumOf { it.minutes }, night.any { it.estimated }),
            )
        }
    }
}
