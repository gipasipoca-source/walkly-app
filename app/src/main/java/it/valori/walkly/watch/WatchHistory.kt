// Walkly: Copyright (C) 2026 gipasipoca-source e autori di Gadgetbridge. Licenza AGPL-3.0-or-later, vedi LICENSE.
package it.valori.walkly.watch

import android.content.Context
import it.valori.walkly.Day
import it.valori.walkly.DayLog
import it.valori.walkly.HealthRepository
import it.valori.walkly.Metric
import it.valori.walkly.PhoneShare
import it.valori.walkly.PhoneSteps
import it.valori.walkly.Snapshot
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.zip.CRC32
import kotlin.math.roundToInt

/*
 * Lo storico che l'orologio tiene in memoria, un file per giorno e per tipo di dato.
 * Il formato dei file è ricavato dallo studio di Gadgetbridge (AGPL-3.0), come il resto del protocollo.
 */

/** Il nome di un file dello storico: 7 byte con data, fuso, versione e tipo. */
internal class FileId(val bytes: ByteArray) {
    private val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    val seconds: Long = b.getInt(0).toLong() and 0xFFFFFFFFL
    val version: Int = bytes[5].toInt() and 0xFF
    private val flags = bytes[6].toInt() and 0xFF
    val sport: Boolean = flags and 0x80 != 0
    val subtype: Int = (flags and 0x7F) shr 2
    /** 0 = dettagli, 1 = riassunto, 2 = percorso. */
    val detail: Int = flags and 3
    val name: String = bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    /** Il contenuto, se Walkly lo sa usare. */
    val kind: Kind?
        get() = when {
            sport -> listOf(Kind.RECORDS, Kind.WORKOUT, Kind.TRACK).getOrNull(detail)
            subtype == 0 && detail == 0 -> Kind.MINUTES
            subtype == 0 && detail == 1 -> Kind.DAY
            subtype == 3 && detail == 0 -> Kind.STAGES
            subtype == 6 && detail == 0 -> Kind.MANUAL
            subtype == 8 -> Kind.SLEEP
            else -> null
        }

    /** Le parti dello stesso allenamento hanno in comune inizio, fuso e sport. */
    val workout: String get() = name.take(10) + "-" + subtype

    /** RECORDS sono le misure secondo per secondo di un allenamento: si conservano, ma non si leggono ancora. */
    enum class Kind { MINUTES, DAY, STAGES, MANUAL, SLEEP, RECORDS, WORKOUT, TRACK }

    companion object {
        const val SIZE = 7

        /** L'elenco dei file, senza doppioni né nomi vuoti. */
        fun list(ids: ByteArray): List<FileId> {
            if (ids.size % SIZE != 0) return emptyList()
            return (ids.indices step SIZE).map { FileId(ids.copyOfRange(it, it + SIZE)) }
                .filter { it.seconds != 0L || it.version != 0 }.distinctBy { it.name }
        }

        fun named(name: String): FileId? = name.takeIf { it.length == SIZE * 2 }?.chunked(2)
            ?.map { (it.toIntOrNull(16) ?: return null).toByte() }?.let { FileId(it.toByteArray()) }

        /** Un file intero: nome, un byte vuoto, contenuto e controllo CRC-32. null se è rovinato. */
        fun of(data: ByteArray): FileId? {
            if (data.size < 13) return null
            val crc = CRC32().apply { update(data, 0, data.size - 4) }.value.toInt()
            if (ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(data.size - 4) != crc) return null
            return FileId(data.copyOfRange(0, SIZE))
        }
    }
}

/** Un minuto misurato dall'orologio; null = non misurato. */
internal class Minute(val steps: Int?, val kcal: Int?, val meters: Int?, val bpm: Int?, val spo2: Int?, val stress: Int? = null)

/** Il riassunto di un giorno fatto dall'orologio. */
internal class DaySummary(val steps: Int?, val kcal: Int?, val restingBpm: Int?, val stress: Int?)

/** Un sonno: inizio e fine in secondi; [asleep] = minuti dormiti senza i risvegli, null se l'orologio non li ha divisi. */
internal class Sleep(
    val start: Long, val end: Long, val asleep: Int?, val stages: List<Pair<Long, Stage?>> = emptyList(),
    /** Non riconosciuto dall'orologio: vedi [SleepGuess]. */
    val estimated: Boolean = false,
) {
    val minutes: Int get() = asleep ?: ((end - start) / 60).toInt()
    fun meets(o: Sleep) = start < o.end && o.start < end
}

/**
 * I pacchetti in coda al file di un sonno. Chi si sveglia di notte ha un riassunto per ogni parte, in un pacchetto solo o in
 * più pacchetti: vanno sommati. L'orologio può anche ripetere un pacchetto aggiornato: vale l'ultimo per ogni momento.
 */
internal class SleepPackets(b: ByteBuffer) {
    class Part(val start: Long, val end: Long, val asleep: Int)

    val parts = ArrayList<Part>()
    val stages = ArrayList<Pair<Long, Stage?>>()
    /** Quanti pacchetti di ogni tipo. */
    val types = java.util.TreeMap<Int, Int>()

    init {
        while (b.remaining() >= 17) {
            if (b.getInt(b.position()) != 0xFFFCFAFB.toInt()) {
                b.get()
                continue
            }
            b.position(b.position() + 5) // segno, lunghezza
            val at = b.long
            b.get() // parità
            val type = b.get().toInt() and 0xFF
            val size = ((b.get().toInt() and 0xFF) shl 8) or (b.get().toInt() and 0xFF)
            types[type] = (types[type] ?: 0) + 1
            // Questi tipi non hanno contenuto: al posto della lunghezza ci sono altri segnali.
            if (type in EMPTY) continue
            if (size > b.remaining()) break
            val d = b.slice().order(ByteOrder.BIG_ENDIAN)
            if (type == 16) summary(at, d, size)
            if (type == 17) phases(at, d, size)
            b.position(b.position() + size)
        }
        parts.sortBy { it.start }
        stages.sortBy { it.first }
    }

    private fun ByteBuffer.word(at: Int) = getShort(at).toInt() and 0xFFFF

    private fun summary(from: Long, d: ByteBuffer, size: Int) {
        val found = ArrayList<Part>()
        var at = from
        for (i in 0..size - 11 step 13) {
            val asleep = d.word(i + 1).takeIf { it > 0 } ?: (5..9 step 2).sumOf { d.word(i + it) }
            val end = at + (asleep + d.word(i + 3)) * 60
            if (asleep > 0) found += Part(at, end, asleep)
            // L'ultimo byte è la pausa prima della parte dopo.
            at = end + if (i + 13 <= size) (d.get(i + 12).toInt() and 0xFF) * 60 else 0
        }
        parts.removeAll { old -> found.any { old.start < it.end && it.start < old.end } }
        parts += found
    }

    private fun phases(from: Long, d: ByteBuffer, size: Int) {
        var at = from
        val found = (0 until size / 2).map {
            val v = d.word(it * 2)
            (at to when (v shr 12) { 0 -> Stage.AWAKE; 1 -> Stage.LIGHT; 2 -> Stage.DEEP; 3 -> Stage.REM; else -> null }).also { at += (v and 0xFFF) * 60 }
        }
        if (found.isEmpty()) return
        stages.removeAll { it.first in from until maxOf(at, from + 1) }
        stages += found
    }

    companion object {
        private val EMPTY = setOf(0x2, 0x3, 0x9, 0xC, 0xD, 0xE, 0xF, 0x12)

        /** Com'è fatto il file, per il registro: tipi e quantità, mai orari o durate. */
        fun describe(id: FileId, data: ByteArray): String {
            val p = SleepPackets(ByteBuffer.wrap(data, 0, data.size - 4).slice().order(ByteOrder.LITTLE_ENDIAN).apply { position(FileId.SIZE + 1) })
            return "sonno: tipo ${id.subtype}, versione ${id.version}, pacchetti ${p.types}, parti ${p.parts.size}, " + if (p.stages.isEmpty()) "senza fasi" else "con fasi"
        }
    }
}

/** Le fasi del sonno, dalla più profonda. */
enum class Stage { DEEP, LIGHT, REM, AWAKE }

/** La giornata di [date], misura per misura: secondi e valore. */
class Today(
    val date: LocalDate,
    /** Il totale dei passi che cresce durante il giorno. */
    val steps: List<Pair<Long, Int>>,
    val heart: List<Pair<Long, Int>>,
    val stress: List<Pair<Long, Int>>,
    /** La notte scorsa: inizio, fine e quando comincia ogni fase (null = non registrata). */
    val night: LongRange?,
    val stages: List<Pair<Long, Stage?>>,
    /** Com'è andata quella notte; null = l'orologio non l'ha registrata. */
    val sleep: SleepReport? = null,
    /** I sonni di quel giorno che non contano. */
    val dropped: List<SleepReport.Part> = emptyList(),
)

/** Sotto quest'ora e mezza, in secondi, una pausa non divide la notte. */
internal const val PAUSE = 90 * 60L

/** In minuti. Senza misure per meno di così l'orologio può essere al polso lo stesso. */
private const val SILENT = 20L

/** Con meno minuti di così la notte non è il sonno principale: chi dorme di giorno. */
private const val SHORT_NIGHT = 180

/** In secondi: quanto può essere lungo un sonno breve, e per quanto si deve usare il telefono perché non sia sonno. */
private const val BRIEF = 90 * 60L
private const val USED = 5 * 60L

/** Quanti giorni prima si guardano per sapere a che ora ci si addormenta di solito. */
internal const val USUAL_DAYS = 7L

/** Tutto quello che si ricava dai file. Lancia un'eccezione se un file non ha la forma attesa: meglio nessun dato che un dato inventato. */
internal class WatchData {
    val minutes = HashMap<Long, Minute>()
    val days = HashMap<Long, DaySummary>()
    val sleeps = ArrayList<Sleep>()
    val heart = HashMap<Long, Int>()
    val spo2 = HashMap<Long, Int>()
    val stress = HashMap<Long, Int>()
    var workouts: List<Workout> = emptyList()
    /** Quando si è usato il telefono, in secondi. */
    var phoneUse: List<LongRange> = emptyList()
    /** Quello che ha detto chi porta l'orologio, tocco per tocco. */
    var choices: List<SleepChoice> = emptyList()

    fun add(id: FileId, data: ByteArray) {
        val b = ByteBuffer.wrap(data, 0, data.size - 4).slice().order(ByteOrder.LITTLE_ENDIAN)
        b.position(FileId.SIZE + 1)
        when (id.kind) {
            FileId.Kind.MINUTES -> readMinutes(id, b)
            FileId.Kind.DAY -> readDay(id, b)
            FileId.Kind.STAGES -> readStages(id, b)
            FileId.Kind.MANUAL -> readManual(id, b)
            FileId.Kind.SLEEP -> readSleep(id, b)
            else -> throw Unknown()
        }
    }

    /** Una versione del formato che Walkly non conosce. */
    class Unknown : Exception()

    private fun ByteBuffer.u8() = get().toInt() and 0xFF
    private fun ByteBuffer.u16() = short.toInt() and 0xFFFF
    private fun ByteBuffer.u32() = int.toLong() and 0xFFFFFFFFL
    private fun ByteBuffer.skip(n: Int) {
        position(position() + n)
    }
    private fun ByteArray.bit(i: Int) = this[i / 8].toInt() and (1 shl (7 - i % 8)) != 0
    private fun bpm(v: Int?) = v?.takeIf { it in 30..240 }
    private fun oxygen(v: Int?) = v?.takeIf { it in 50..100 }
    private fun tension(v: Int?) = v?.takeIf { it in 1..100 }

    /** Un gruppo di dati per ogni minuto, dal momento scritto nel nome. L'intestazione dice quali gruppi esistono. */
    private fun readMinutes(id: FileId, b: ByteBuffer) {
        val header = ByteArray(when (id.version) { 1, 2 -> 4; 3 -> 5; 4 -> 6; else -> throw Unknown() })
        b.get(header)
        if (header.take(4).all { it.toInt() and 0x88 == 0 }) throw Unknown()
        var group = 0
        // Il valore del gruppo se esiste, e quali delle sue parti sono valide (4 = prima, 2 = seconda, 1 = terza).
        var valid = 0
        fun next(bits: Int): Int? {
            val byte = header[group / 2].toInt() and 0xFF
            val nibble = if (group % 2 == 0) byte shr 4 else byte and 0xF
            group++
            valid = nibble and 7
            if (nibble and 8 == 0) return null
            return if (bits == 8) b.u8() else b.u16()
        }

        val found = ArrayList<Minute>()
        while (b.hasRemaining()) {
            group = 0
            val a = next(16)
            val extra = a != null && valid and 2 != 0 && a and 0x4000 != 0
            val steps = a?.takeIf { valid and 1 != 0 }?.and(0x3FFF)
            val kcal = next(8)?.takeIf { valid and 2 != 0 }?.and(0x3F)
            next(8)
            val meters = next(16)?.takeIf { valid and 4 != 0 }
            val heart = next(8)?.takeIf { valid and 4 != 0 }
            next(8)
            next(16)
            var oxygen: Int? = null
            var tension: Int? = null
            if (id.version >= 3) {
                oxygen = next(8)?.takeIf { valid and 4 != 0 }
                tension = next(8)?.takeIf { valid and 4 != 0 }
            }
            if (extra) b.get()
            if (id.version >= 4) {
                next(16)
                next(16)
            }
            // Nessuno fa più di 400 passi in un minuto: se succede, il formato non è quello atteso.
            if (steps != null && steps > 400) throw Unknown()
            found += Minute(steps, kcal, meters, bpm(heart), oxygen(oxygen), tension(tension))
        }
        found.forEachIndexed { i, m -> minutes[id.seconds / 60 + i] = m }
    }

    private fun readDay(id: FileId, b: ByteBuffer) {
        val header = ByteArray(when (id.version) { 3, 4 -> 3; 5 -> 4; else -> throw Unknown() })
        b.get(header)
        val steps = b.u32().toInt().takeIf { header.bit(0) && it in 0..200_000 }
        val kcal = b.u16().takeIf { header.bit(1) }
        b.get()
        val resting = b.u8().takeIf { header.bit(3) }
        b.skip(11) // battito massimo, minimo e medio, con gli orari
        val stress = b.u8().takeIf { header.bit(9) }
        days[id.seconds] = DaySummary(steps, kcal, bpm(resting), tension(stress))
    }

    private fun readStages(id: FileId, b: ByteBuffer) {
        if (id.version != 2) throw Unknown()
        b.skip(7)
        val total = b.u16()
        val start = b.u32()
        val end = b.u32()
        b.skip(3)
        val asleep = b.u16() + b.u16() + b.u16()
        val stages = ArrayList<Pair<Long, Stage?>>()
        if (b.remaining() >= 3) b.skip(3) // minuti da svegli e un byte sconosciuto
        while (b.remaining() >= 5) {
            stages += b.u32() to when (b.u8()) { 2 -> Stage.DEEP; 3 -> Stage.LIGHT; 4 -> Stage.REM; 5 -> Stage.AWAKE; else -> null }
        }
        if (total != 0) sleep(start, end, asleep, stages)
    }

    /** Misure fatte a mano sull'orologio. */
    private fun readManual(id: FileId, b: ByteBuffer) {
        fun keep(at: Long, what: Int, value: Int) {
            if (what == 1) bpm(value)?.let { heart[at] = it }
            if (what == 2) oxygen(value)?.let { spo2[at] = it }
            if (what == 3) tension(value)?.let { stress[at] = it }
        }
        when (id.version) {
            1 -> {
                b.get()
                if (b.remaining() % 6 != 0) throw Unknown()
                while (b.hasRemaining()) keep(b.u32(), b.u8(), b.u8())
            }
            2 -> while (b.remaining() >= 5) {
                val at = b.u32()
                val type = b.u8()
                val size = type shr 4
                if (size > b.remaining()) break
                when (size) {
                    1 -> keep(at, type and 0xF, b.u8())
                    2 -> keep(at, type and 0xF, b.u16())
                    else -> b.skip(size)
                }
            }
            else -> throw Unknown()
        }
    }

    private fun readSleep(id: FileId, b: ByteBuffer) {
        b.skip(when (id.version) { in 1..4 -> 1; 5 -> 2; 6 -> 3; else -> throw Unknown() })
        b.get() // sonno finito o no: il file di un sonno in corso viene poi sostituito
        val start = b.u32()
        val end = b.u32()
        // Fra qui e i pacchetti ci sono battito, ossigeno e russamento, diversi da versione a versione: si cerca il segno del primo.
        val p = SleepPackets(b)
        // Inizio e fine del file possono essere quelli di una sola parte.
        val near = p.parts.filter { it.start > start - 86_400 && it.end < end + 86_400 }
        val from = minOf(start, near.firstOrNull()?.start ?: start)
        val to = maxOf(end, near.lastOrNull()?.end ?: end)
        sleep(from, to, p.parts.takeIf { it.isNotEmpty() }?.sumOf { it.asleep }, p.stages)
    }

    private fun sleep(start: Long, end: Long, asleep: Int?, stages: List<Pair<Long, Stage?>>) {
        val bed = (end - start) / 60
        if (start == 0L || bed !in 1..(24 * 60)) return
        sleeps += Sleep(start, end, asleep?.takeIf { it in 1..bed.toInt() },
            // Orari fuori dalla notte: il formato non è quello atteso, meglio nessuna fase.
            stages.sortedBy { it.first }.takeIf { all -> all.all { it.first in start - 7200..end + 7200 } }.orEmpty())
    }

    /** I minuti con una misura che l'orologio fa solo al polso, in ordine. */
    private val measured: List<Long> by lazy {
        (minutes.filterValues { it.bpm != null || it.spo2 != null || it.stress != null }.keys + (heart.keys + spo2.keys + stress.keys).map { it / 60 }).distinct().sorted()
    }

    /**
     * Fermo su un tavolo l'orologio può segnare un sonno. Lo tradisce il silenzio: nessun battito né ossigeno molto più a lungo
     * di quanto passa di solito fra due misure. Se i dati di quel momento non sono ancora arrivati, o l'orologio non misura
     * il battito, non si può dire e il sonno resta.
     */
    private val wrong: Set<Sleep> by lazy { sleeps.filter { s -> SleepChoice.of(choices, s)?.not() ?: (!worn(s) || awake(s)) }.toSet() }

    /**
     * Un sonno breve e senza fasi può essere solo un momento seduti e fermi: non conta se intanto si usava il telefono, o se il
     * battito non è mai sceso sotto la metà fra il suo riposo e la sua veglia. Se non si può dire, resta.
     */
    private fun awake(s: Sleep): Boolean {
        val length = s.end - s.start
        if (length > BRIEF || sleeps.any { it.meets(s) && it.stages.isNotEmpty() }) return false
        val used = phoneUse.sumOf { maxOf(0L, minOf(it.last, s.end) - maxOf(it.first, s.start)) }
        if (used >= maxOf(USED, length / 5)) return true
        val beats = (s.start / 60 until s.end / 60).mapNotNull { minutes[it]?.bpm }
        val usual = (s.end / 60 - 2 * 24 * 60 until s.end / 60).mapNotNull { minutes[it]?.bpm }.sorted()
        if (beats.size < 3 || usual.size < 12) return false
        val rest = usual[usual.size / 10]
        val busy = usual[usual.size * 9 / 10]
        return busy - rest >= 8 && beats.min() > (rest + busy) / 2.0
    }

    private fun worn(s: Sleep): Boolean {
        val from = s.start / 60
        val to = s.end / 60
        val latest = minutes.keys.maxOrNull() ?: return true
        if (latest < to) return true
        val before = measured.filter { it in from - 24 * 60 until from }
        if (before.isEmpty()) return true
        val gaps = before.zipWithNext { a, b -> b - a }.sorted()
        val usual = if (gaps.size < 12) 30 else gaps[gaps.size * 3 / 4]
        // Le pause fra una misura e l'altra che toccano il sonno; l'ultima arriva fin dove ci sono dati.
        val stops = listOf(before.last()) + measured.filter { it in from..to } + (measured.firstOrNull { it > to } ?: latest)
        val (a, b) = stops.zipWithNext().maxBy { (a, b) -> minOf(b, to) - maxOf(a, from) }
        val silent = minOf(b, to) - maxOf(a, from)
        // Può averlo tolto poco dopo l'inizio, o rimesso poco prima della fine.
        return b - a < maxOf(SILENT, usual * 3) || silent * 2 < to - from || to - from - silent >= SILENT
    }

    /** I sonni che non contano, per giorno: quelli tolti a mano e quelli scartati da Walkly, una volta sola ciascuno. */
    private fun dropped(zone: ZoneId): Map<LocalDate, List<SleepReport.Part>> {
        val all = choices.filter { !it.slept }.map { Sleep(it.start, it.end, null) }.toMutableList()
        for (s in wrong.sortedByDescending { it.end - it.start }) if (all.none { it.meets(s) }) all += s
        return all.sortedBy { it.start }.groupBy { s -> HealthRepository.nightOf(local(s.start, zone), local(s.end, zone)) ?: day(s.end, zone) }
            .mapValues { (_, l) -> l.map { SleepReport.Part(it.start, it.end, it.minutes, false) } }
    }

    /**
     * Lo stesso sonno può arrivare in più file, anche presi a metà notte: ne resta uno, il più lungo. Fra quelli lunghi quasi
     * uguali vale quello con i minuti dormiti. Ogni sonno con la sua notte, dal primo; null = riposo del pomeriggio.
     * Un sonno lungo non è un riposo: conta anche dopo una vera notte.
     * Chi dorme di giorno può trovarsi il sonno diviso dall'orologio in tanti riposi: senza una vera notte si contano tutti.
     */
    private fun recorded(zone: ZoneId): List<Pair<Sleep, LocalDate?>> {
        val left = sleeps.filterNot { it in wrong }.toMutableList()
        val kept = ArrayList<Sleep>()
        while (left.isNotEmpty()) {
            val longest = left.maxBy { it.end - it.start }
            val best = left.filter { it.meets(longest) && it.end - it.start >= (longest.end - longest.start) * 0.8 }
                .maxWith(compareBy({ it.asleep ?: -1 }, { it.end }))
            kept += best
            left.removeAll { it.meets(best) || it.meets(longest) }
        }
        var before: Pair<Sleep, LocalDate?>? = null
        val all = kept.sortedBy { it.start }.map { s ->
            // Chi si riaddormenta dopo una breve pausa sta ancora dormendo la stessa notte, anche se è passato mezzogiorno.
            val same = before?.takeIf { s.start - it.first.end < PAUSE }?.second
            (s to (same ?: HealthRepository.nightOf(local(s.start, zone), local(s.end, zone)))).also { before = it }
        }
        val nights = all.filter { it.second != null }.groupBy({ it.second }, { it.first.minutes }).mapValues { it.value.sum() }
        return all.map { (s, night) -> s to (night ?: day(s.end, zone).takeIf { s.minutes >= SHORT_NIGHT || (nights[it] ?: 0) < SHORT_NIGHT }) }
    }

    /** I sonni dell'orologio; dove non ne ha riconosciuto uno, o quasi, quello stimato. Possono essere più d'uno al giorno. */
    private fun nightly(zone: ZoneId): List<Pair<Sleep, LocalDate?>> {
        var all = recorded(zone)
        for (date in minutes.keys.map { day(it * 60, zone) }.distinct().sorted()) {
            // Dalla sera prima: serve anche la veglia, per sapere qual è il battito a riposo.
            val from = date.minusDays(1).atTime(18, 0).atZone(zone).toEpochSecond() / 60
            val to = date.plusDays(1).atStartOfDay(zone).toEpochSecond() / 60
            val guesses = SleepGuess.find(minutes, phoneUse, from, to) { s ->
                val end = local(s.end, zone)
                (HealthRepository.nightOf(local(s.start, zone), end) ?: end.toLocalDate()) == date &&
                    all.none { it.second != null && it.second != date && it.first.meets(s) }
            }
            for (guess in guesses) {
                if (SleepChoice.of(choices, guess) == false) continue
                val known = all.filter { it.first.meets(guess) }.sumOf { it.first.minutes }
                if (known >= SHORT_NIGHT || guess.minutes < known + 60) continue
                val main = all.filter { it.second == date && !it.first.meets(guess) }.map { it.first }.maxByOrNull { it.minutes }
                if (main != null && main.minutes >= SHORT_NIGHT && !SleepGuess.asCalm(guess, main, minutes)) continue
                all = (all.filter { !it.first.meets(guess) } + (guess to date)).sortedBy { it.first.start }
            }
        }
        return all
    }

    /** I minuti dormiti di una notte. */
    private class Slept(val minutes: Double, val estimated: Boolean) {
        /** Una stima non prende il posto di un sonno vero letto altrove, in Health Connect. */
        fun over(other: Double?): Slept = if (estimated && (other ?: 0.0) >= SHORT_NIGHT) Slept(other!!, false) else this
    }

    private fun nights(zone: ZoneId): Map<LocalDate, Slept> = nightly(zone).filter { it.second != null }.groupBy({ it.second!! }, { it.first })
        .mapValues { (_, parts) -> Slept(parts.sumOf { it.minutes }.toDouble(), parts.any { it.estimated }) }

    /** I passi del telefono da contare in un giorno, per intervallo: quelli sicuri e quelli in momenti ancora senza dati dell'orologio. */
    private fun phoneSlots(d: LocalDate, phone: PhoneSteps, now: Long, zone: ZoneId): Pair<Map<Long, Double>, Map<Long, Double>> {
        val from = d.atStartOfDay(zone).toEpochSecond()
        val to = minOf(now, d.plusDays(1).atStartOfDay(zone).toEpochSecond() - 1)
        val sure = HashMap<Long, Double>()
        val open = HashMap<Long, Double>()
        for ((slot, count) in phone.slots) {
            val start = slot * PhoneSteps.SLOT
            if (count <= 0 || start !in from..to) continue
            val measured = (start / 60 until (start + PhoneSteps.SLOT) / 60).mapNotNull { minutes[it] }
            when {
                measured.isEmpty() -> open[slot] = count
                // Se c'è il battito l'orologio è al polso: conta lui.
                measured.any { it.bpm != null } -> {}
                // Senza battito ma con i passi, è la stessa camminata contata da tutti e due.
                measured.sumOf { it.steps ?: 0 } < count / 2 -> sure[slot] = count - measured.sumOf { it.steps ?: 0 }
            }
        }
        return sure to open
    }

    /** Quanto è lungo un passo secondo l'orologio, in metri; null finché non ha misurato abbastanza cammino. */
    fun stepMeters(): Double? {
        val walked = minutes.values.filter { (it.steps ?: 0) >= 20 && (it.meters ?: 0) > 0 }
        val steps = walked.sumOf { it.steps ?: 0 }
        return if (steps < 1000) null else (walked.sumOf { it.meters ?: 0 }.toDouble() / steps).takeIf { it in 0.3..1.5 }
    }

    /** I minuti di un giorno a passo svelto, fuori dagli allenamenti; null se nessuno ha misurato i passi di quel giorno. */
    private fun brisk(d: LocalDate, phone: PhoneSteps?, now: Long, zone: ZoneId): Double? {
        val sports = workouts.map { it.start..(it.end ?: (it.start + (it[Field.ACTIVE] ?: 0.0).toLong())) }
        fun free(from: Long, to: Long) = sports.none { from < it.last && it.first < to }
        val from = d.atStartOfDay(zone).toEpochSecond()
        val to = d.plusDays(1).atStartOfDay(zone).toEpochSecond()
        val seen = minutes.filter { (k, m) -> m.steps != null && k * 60 <= now && k * 60 in from until to }
        val fast = seen.filter { (k, m) -> m.steps!! >= PhoneSteps.BRISK && free(k * 60, k * 60 + 60) }.keys
        val (sure, open) = phone?.let { phoneSlots(d, it, now, zone) } ?: (emptyMap<Long, Double>() to emptyMap())
        val slots = sure.keys + open.keys
        if (seen.isEmpty() && slots.isEmpty()) return null
        val added = slots.filter { free(it * PhoneSteps.SLOT, (it + 1) * PhoneSteps.SLOT) }.sumOf { slot ->
            // Un minuto già contato dall'orologio non vale due volte.
            maxOf(0.0, (phone?.brisk?.get(slot) ?: 0.0) - fast.count { it * 60 / PhoneSteps.SLOT == slot })
        }
        return fast.size + added
    }

    private fun phoneShare(d: LocalDate, watch: Double?, counted: Double, phone: PhoneSteps, now: Long, zone: ZoneId): PhoneShare {
        val (sure, open) = phoneSlots(d, phone, now, zone)
        return PhoneShare(watch, counted, sure.values.sum(), open.values.sum())
    }

    /** La giornata in corso, minuto per minuto. */
    fun today(now: Long, zone: ZoneId, phone: PhoneSteps? = null): Today {
        val date = day(now, zone)
        val from = date.atStartOfDay(zone).toEpochSecond()
        val past = minutes.filterKeys { it * 60 in from..now }.toSortedMap()
        fun measures(manual: Map<Long, Int>, minute: (Minute) -> Int?) =
            (past.mapNotNull { (k, m) -> minute(m)?.let { k * 60 to it } } + manual.filterKeys { it in from..now }.toList()).sortedBy { it.first }

        val added = past.mapNotNull { (k, m) -> m.steps?.let { k * 60 + 60 to it.toDouble() } }.toMutableList()
        if (phone != null) {
            val counted = added.sumOf { it.second }
            val whole = listOfNotNull(days.entries.firstOrNull { day(it.key, zone) == date }?.value?.steps?.toDouble(), counted).max()
            val (sure, open) = phoneSlots(date, phone, now, zone)
            val share = PhoneShare(whole, counted, sure.values.sum(), open.values.sum())
            // Degli intervalli senza dati dell'orologio si disegna solo la parte che entra nel totale.
            val part = if (share.open > 0) (share.extra - share.sure) / share.open else 0.0
            fun end(slot: Long) = minOf(now, (slot + 1) * PhoneSteps.SLOT)
            sure.forEach { (slot, n) -> added += end(slot) to n }
            open.forEach { (slot, n) -> if (part > 0) added += end(slot) to n * part }
        }
        var total = 0.0
        val steps = added.sortedBy { it.first }.map { (at, n) -> total += n; at to total.roundToInt() }
        val all = nightly(zone)
        val night = all.filter { it.second == date }.map { it.first }
        val stages = night.flatMapIndexed { i, one ->
            val known = if (one.estimated) emptyList() else one.stages.ifEmpty { sleeps.filter { it.meets(one) && it.stages.isNotEmpty() }.maxByOrNull { it.end }?.stages.orEmpty() }
            // Fra un sonno e l'altro non c'è una fase.
            if (i == night.lastIndex || known.isEmpty()) known else known + (one.end to null)
        }.takeIf { all -> all.any { it.second != null } }.orEmpty()
        // A che ora ci si addormenta di solito: le vere notti della settimana prima.
        fun bedtime(s: Sleep, d: LocalDate) = Duration.between(d.atStartOfDay(), local(s.start, zone)).toMinutes().toInt()
        val before = all.groupBy({ it.second }, { it.first }).mapNotNull { (d, parts) ->
            if (d == null || d >= date || d < date.minusDays(USUAL_DAYS) || parts.sumOf { it.minutes } < SHORT_NIGHT) null else bedtime(parts.first(), d)
        }
        val naps = all.filter { it.second == null && day(it.first.end, zone) == date }.map { it.first }
        val report = night.firstOrNull()?.let { SleepReport.of(night, stages, minutes, bedtime(it, date), before, naps) }
        return Today(date, steps, measures(heart) { it.bpm }, measures(stress) { it.stress }, night.firstOrNull()?.let { it.start..night.last().end }, stages, report, dropped(zone)[date].orEmpty())
    }

    /**
     * I giorni di [base] (quelli di Health Connect) uniti a quelli dell'orologio e del telefono, con le stesse regole di [merge].
     * [stepMeters] e [kcalPerStep] servono a stimare distanza e calorie dei passi che ha contato solo il telefono.
     */
    fun logs(base: List<DayLog>, phone: PhoneSteps?, now: Long, zone: ZoneId, stepMeters: Double?, kcalPerStep: Double?): List<DayLog> {
        val past = minutes.filterKeys { it * 60 <= now }.entries.groupBy({ day(it.key * 60, zone) }, { it.value })
        val summaries = days.entries.filter { it.key <= now }.associate { day(it.key, zone) to it.value }
        fun manual(of: Map<Long, Int>) = of.entries.filter { it.key <= now }.groupBy({ day(it.key, zone) }, { it.value })
        val beats = manual(heart)
        val oxygen = manual(spo2)
        val tension = manual(stress)
        val sports = workouts.groupBy { day(it.start, zone) }
        val nights = nights(zone)
        val dropped = dropped(zone)
        return base.map { b ->
            val d = b.date
            val slept = nights[d]?.over(b.sleep)
            val mine = past[d].orEmpty()
            val sum = summaries[d]
            fun biggest(vararg v: Number?) = v.mapNotNull { it?.toDouble() }.maxOrNull()
            fun counted(of: (Minute) -> Int?) = mine.mapNotNull(of).takeIf { it.isNotEmpty() }?.sum()
            val watch = biggest(b.steps, sum?.steps, counted { it.steps })
            val extra = phone?.let { phoneShare(d, watch, (counted { m -> m.steps } ?: 0).toDouble(), it, now, zone).extra } ?: 0.0
            val addMeters = stepMeters?.let { extra * it }?.takeIf { it >= 10 }
            val addKcal = kcalPerStep?.let { extra * it }?.takeIf { it >= 1 }
            fun plus(v: Double?, more: Double?) = if (more == null) v else (v ?: 0.0) + more
            val sport = sports[d]?.mapNotNull { it[Field.ACTIVE] }?.takeIf { it.isNotEmpty() }?.sum()?.div(60)
            val active = biggest(b.activity, sport)
            val walk = brisk(d, phone, now, zone)?.let { maxOf(0.0, (sport ?: 0.0) + it - (active ?: 0.0)) }
            val pulse = mine.mapNotNull { it.bpm } + beats[d].orEmpty()
            val air = mine.mapNotNull { it.spo2 } + oxygen[d].orEmpty()
            val tense = mine.mapNotNull { it.stress } + tension[d].orEmpty()
            DayLog(
                d,
                if (extra > 0) (watch ?: 0.0) + extra else watch, extra,
                plus(biggest(b.meters, counted { it.meters }), addMeters),
                plus(biggest(b.kcal, sum?.kcal, counted { it.kcal }), addKcal),
                if (walk == null || (active != null && walk == 0.0)) active else (active ?: 0.0) + walk,
                slept?.minutes ?: b.sleep,
                // Come nel grafico dei 7 giorni, la media è quella delle misure automatiche.
                mine.mapNotNull { it.bpm }.takeIf { it.isNotEmpty() }?.average() ?: b.bpm ?: pulse.takeIf { it.isNotEmpty() }?.average(),
                if (pulse.isEmpty()) b.bpmLow else pulse.min().toDouble(),
                if (pulse.isEmpty()) b.bpmHigh else pulse.max().toDouble(),
                sum?.restingBpm?.toDouble() ?: b.resting,
                sum?.stress?.toDouble() ?: tense.takeIf { it.isNotEmpty() }?.average() ?: b.stress,
                air.takeIf { it.isNotEmpty() }?.average() ?: b.spo2,
                addMeters != null, addKcal != null, walk != null && !(active != null && walk == 0.0),
                slept?.estimated == true,
                // Serve a toglierli anche dalla cronologia già salvata.
                falseSleep = dropped[d]?.sumOf { it.minutes }?.toDouble(),
            )
        }
    }

    private fun local(seconds: Long, zone: ZoneId) = LocalDateTime.ofInstant(Instant.ofEpochSecond(seconds), zone)
    private fun day(seconds: Long, zone: ZoneId) = local(seconds, zone).toLocalDate()

    /**
     * Unisce i dati dell'orologio a quelli di Health Connect, senza mai sommarli: per i totali del giorno vale il più grande
     * (è lo stesso contatore, il più grande è il più aggiornato), per le misure la più recente, per le notti l'orologio.
     * I passi del [phone] si aggiungono solo per i momenti in cui l'orologio non era al polso.
     */
    fun merge(s: Snapshot, syncedAt: Long, zone: ZoneId, phone: PhoneSteps? = null): Snapshot {
        val now = s.readAt / 1000
        val past = minutes.filterKeys { it * 60 <= now }
        val byDay = past.entries.groupBy({ day(it.key * 60, zone) }, { it.value })
        val summaries = days.entries.filter { it.key <= now }.associate { day(it.key, zone) to it.value }

        fun total(d: LocalDate, summary: (DaySummary) -> Int?, minute: (Minute) -> Int?): Double? {
            val counted = byDay[d]?.mapNotNull(minute)?.takeIf { it.isNotEmpty() }?.sum()
            return listOfNotNull(summaries[d]?.let(summary), counted).maxOrNull()?.toDouble()
        }

        fun bigger(m: Metric, v: Double?): Metric = if (v == null || (m.value ?: -1.0) >= v) m else Metric.of(v)
        fun newer(m: Metric, at: Long?, v: Int?): Metric =
            if (at == null || v == null || at * 1000 <= m.at || at < now - Duration.ofDays(7).seconds) m else Metric.of(v.toDouble(), at * 1000)

        fun last(manual: Map<Long, Int>, minute: (Minute) -> Int?): Pair<Long, Int>? =
            (manual.filterKeys { it <= now }.map { it.key to it.value } +
                past.mapNotNull { (k, m) -> minute(m)?.let { k * 60 to it } }).maxByOrNull { it.first }

        fun share(d: LocalDate, watch: Double?) =
            phone?.let { phoneShare(d, watch, byDay[d].orEmpty().sumOf { m -> m.steps ?: 0 }.toDouble(), it, now, zone) }

        val nights = nights(zone)
        val heartLast = last(heart) { it.bpm }
        val spo2Last = last(spo2) { it.spo2 }
        val stressLast = last(stress) { it.stress }
        val restingLast = days.entries.filter { it.key <= now && it.value.restingBpm != null }.maxByOrNull { it.key }
        val measured = (stress.filterKeys { it <= now }.entries.map { day(it.key, zone) to it.value } +
            past.mapNotNull { (k, m) -> m.stress?.let { day(k * 60, zone) to it } }).groupBy({ it.first }, { it.second })
        val history = s.history.map { h ->
            val watch = listOfNotNull(h.steps, total(h.date, { it.steps }, { it.steps })).maxOrNull()
            val fromPhone = share(h.date, watch)?.extra ?: 0.0
            val beats = byDay[h.date]?.mapNotNull { it.bpm }.orEmpty()
            Day(
                h.date,
                if (fromPhone > 0) (watch ?: 0.0) + fromPhone else watch,
                nights[h.date]?.over(h.sleepMin)?.minutes ?: h.sleepMin,
                if (beats.isEmpty()) h.bpm else beats.average(),
                // La media fatta dall'orologio, altrimenti quella delle sue misure.
                summaries[h.date]?.stress?.toDouble() ?: measured[h.date]?.average() ?: h.stress,
                fromPhone,
            )
        }
        val steps = bigger(s.steps, total(s.day, { it.steps }, { it.steps }))
        val today = share(s.day, steps.value)
        val sport = workouts.filter { day(it.start, zone) == s.day }.mapNotNull { it[Field.ACTIVE] }.takeIf { it.isNotEmpty() }?.sum()?.div(60)
        val active = bigger(s.active, sport)
        val slept = nights[s.day]?.over(s.sleep.takeIf { it.ok }?.value)
        return s.copy(
            dataAt = maxOf(s.dataAt, syncedAt),
            steps = if (today != null && today.extra > 0) Metric.of(today.total) else steps,
            phone = today,
            distance = bigger(s.distance, total(s.day, { null }, { it.meters })),
            calories = bigger(s.calories, total(s.day, { it.kcal }, { it.kcal })),
            active = active,
            // Health Connect può avere allenamenti che l'orologio non ha: si aggiunge solo quello che avanza.
            walk = brisk(s.day, phone, now, zone)?.let { maxOf(0.0, (sport ?: 0.0) + it - (active.value ?: 0.0)) },
            sleep = slept?.let { Metric.of(it.minutes) } ?: s.sleep,
            sleepEstimated = slept?.estimated == true,
            heart = newer(s.heart, heartLast?.first, heartLast?.second),
            // È un dato del giorno, senza un'ora sua: a parità di giorno vale quello dell'orologio.
            resting = if (restingLast != null && s.resting.at > 0 && day(restingLast.key, zone) == day(s.resting.at / 1000, zone))
                Metric.of(restingLast.value.restingBpm!!.toDouble(), restingLast.key * 1000)
            else newer(s.resting, restingLast?.key, restingLast?.value?.restingBpm),
            spo2 = newer(s.spo2, spo2Last?.first, spo2Last?.second),
            stress = newer(s.stress, stressLast?.first, stressLast?.second),
            history = history,
        )
    }
}

/** I file dello storico, tenuti solo nella memoria privata di Walkly: per 35 giorni, gli allenamenti per sempre. */
internal object WatchFiles {
    private const val KEEP_DAYS = 35L

    /** Quanti giorni si leggono di solito: per Passi e widget bastano, e la lettura resta veloce. */
    const val RECENT_DAYS = 15L

    private fun dir(c: Context) = File(c.filesDir, "watch").apply { mkdirs() }

    /** Un file di un giorno finito non cambia più: se c'è già non serve chiederlo di nuovo. */
    fun complete(c: Context, id: FileId): Boolean = File(dir(c), id.name + DONE).isFile

    fun old(id: FileId): Boolean = !id.sport && id.seconds < Instant.now().epochSecond - Duration.ofDays(KEEP_DAYS).seconds

    /** Le ultime 36 ore si rileggono sempre: un sonno o un giorno appena finito può ancora essere corretto. */
    fun settled(id: FileId): Boolean = id.sport || id.seconds < Instant.now().epochSecond - Duration.ofHours(36).seconds

    fun save(c: Context, id: FileId, data: ByteArray, finished: Boolean) {
        val target = File(dir(c), id.name + if (finished) DONE else OPEN)
        val draft = File(dir(c), id.name + ".tmp")
        draft.writeBytes(data)
        draft.renameTo(target)
        if (finished) File(dir(c), id.name + OPEN).delete()
    }

    fun synced(c: Context) = prefs(c).edit().putLong("synced", System.currentTimeMillis()).apply()
    fun syncedAt(c: Context): Long = prefs(c).getLong("synced", 0L)

    /** Legge tutti i file, dai più vecchi: a parità di minuto vale il più recente. */
    fun load(c: Context, days: Long = RECENT_DAYS): WatchData {
        val from = Instant.now().epochSecond - Duration.ofDays(days).seconds
        val out = WatchData()
        val files = files(c)
        val sports = files.keys.filter { it.sport }
        val read = files.filterKeys { !it.sport }.mapNotNull { (id, f) ->
            when {
                !old(id) -> if (id.seconds < from) null else read(f)?.let { id to it }
                // Il battito dei giorni con un allenamento serve ancora per il suo grafico.
                id.kind == FileId.Kind.MINUTES && sports.any { near(id, it.seconds) } -> null
                else -> {
                    f.delete()
                    null
                }
            }
        }
        out.addAll(read)
        out.phoneUse = PhoneUse.load(c)
        out.choices = SleepChoice.load(c)
        out.workouts = workouts(c)
        return out
    }

    private fun WatchData.addAll(files: List<Pair<FileId, ByteArray>>) {
        for ((id, data) in files.sortedBy { it.first.seconds }) {
            try {
                add(id, data)
            } catch (e: Exception) {
                // Formato non riconosciuto: il file resta, i suoi dati non si mostrano.
            }
        }
    }

    /** Un giorno passato, misura per misura. Legge solo i file di quei giorni, e i sonni della settimana prima. */
    fun day(c: Context, date: LocalDate): Today {
        val zone = ZoneId.systemDefault()
        val end = date.plusDays(1).atStartOfDay(zone).toEpochSecond() - 1
        val around = date.minusDays(2).atStartOfDay(zone).toEpochSecond()..end
        val week = date.minusDays(USUAL_DAYS + 2).atStartOfDay(zone).toEpochSecond()..end
        fun wanted(id: FileId) = id.seconds in if (id.kind == FileId.Kind.SLEEP || id.kind == FileId.Kind.STAGES) week else around
        val out = WatchData()
        out.addAll(files(c).filterKeys { !it.sport && wanted(it) }.mapNotNull { (id, f) -> read(f)?.let { id to it } })
        out.phoneUse = PhoneUse.load(c)
        out.choices = SleepChoice.load(c)
        return out.today(minOf(end, Instant.now().epochSecond), zone, PhoneSteps.load(c, month = true))
    }

    fun today(c: Context): Today = load(c).today(Instant.now().epochSecond, ZoneId.systemDefault(), PhoneSteps.load(c))

    /** Tutti gli allenamenti, dal più recente. */
    fun workouts(c: Context): List<Workout> = files(c).filterKeys { it.kind == FileId.Kind.WORKOUT }
        .mapNotNull { (id, f) -> read(f)?.let { WorkoutFormat.summary(id, it) } }
        .sortedByDescending { it.start }

    fun track(c: Context, w: Workout): List<TrackPoint> = files(c).entries
        .firstOrNull { (id, _) -> id.kind == FileId.Kind.TRACK && id.workout == w.key }
        ?.let { (id, f) -> read(f)?.let { WorkoutFormat.track(id, it) } }.orEmpty()

    /** Il battito durante l'allenamento, minuto per minuto: secondi e valore. */
    fun beats(c: Context, w: Workout): List<Pair<Long, Int>> {
        val end = w.end ?: return emptyList()
        val data = WatchData()
        for ((id, f) in files(c).filterKeys { it.kind == FileId.Kind.MINUTES && near(it, w.start) }.toSortedMap(compareBy { it.seconds })) {
            try {
                read(f)?.let { data.add(id, it) }
            } catch (e: Exception) {
                // Formato non riconosciuto: niente grafico.
            }
        }
        return data.minutes.mapNotNull { (minute, m) -> m.bpm?.let { minute * 60 to it } }
            .filter { it.first + 59 >= w.start && it.first <= end }.sortedBy { it.first }
    }

    private fun near(id: FileId, seconds: Long) = kotlin.math.abs(id.seconds - seconds) <= Duration.ofDays(1).seconds + 3600

    /** I file salvati; di uno ancora aperto e poi finito vale quello finito. */
    private fun files(c: Context): Map<FileId, File> = dir(c).listFiles { f -> f.name.endsWith(DONE) || f.name.endsWith(OPEN) }.orEmpty()
        .sortedBy { it.name.endsWith(DONE) }.associateBy { it.name.substringBefore('.') }
        .mapNotNull { (name, f) -> FileId.named(name)?.let { it to f } }.toMap()

    /** Il contenuto, se è intero. */
    private fun read(f: File): ByteArray? = try {
        f.readBytes().takeIf { FileId.of(it) != null }
    } catch (e: Exception) {
        null
    }

    private fun prefs(c: Context) = c.getSharedPreferences("watch", Context.MODE_PRIVATE)
    private const val DONE = ".bin"
    private const val OPEN = ".part"
}
