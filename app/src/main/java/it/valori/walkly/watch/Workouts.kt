// Walkly: Copyright (C) 2026 gipasipoca-source e autori di Gadgetbridge. Licenza AGPL-3.0-or-later, vedi LICENSE.
package it.valori.walkly.watch

import it.valori.walkly.watch.Field.*
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/*
 * Gli allenamenti registrati dall'orologio: un file con il riassunto e, all'aperto, uno con il percorso.
 * Le disposizioni dei dati, una per sport e versione, vengono dallo studio di Gadgetbridge (AGPL-3.0).
 */

/** I dati di un allenamento. Zone del battito: 1 riscaldamento, 2 brucia grassi, 3 aerobica, 4 anaerobica, 5 massima. */
enum class Field {
    /** Secondi. */
    ACTIVE,
    METERS, METERS_FIXED, KCAL, KCAL_TOTAL,
    /** Secondi per chilometro. */
    PACE, PACE_BEST,
    /** Chilometri all'ora. */
    SPEED, SPEED_MAX,
    STEPS, CADENCE, CADENCE_MAX, BPM, BPM_MAX, BPM_MIN,
    /** Secondi in ogni zona. */
    ZONE1, ZONE2, ZONE3, ZONE4, ZONE5,
    AEROBIC, ANAEROBIC,
    /** Ore. */
    RECOVERY,
    LOAD, VO2, GAIN, LOSS, TOP, STROKES, STROKE_RATE, LAPS, SWOLF, POOL, JUMPS, JUMP_RATE,
    TYPE, START, END,
}

/** Un allenamento. [type] è il codice dello sport di Xiaomi; [values] contiene solo i dati che l'orologio ha davvero misurato. */
class Workout(val key: String, val type: Int, val start: Long, val end: Long?, val values: Map<Field, Double>) {
    operator fun get(f: Field): Double? = values[f]

    /** Sul tapis roulant vale la distanza corretta a mano, se c'è. */
    val meters: Double? get() = this[METERS_FIXED] ?: this[METERS]

    /** Quello dell'orologio, altrimenti distanza e durata divise fra loro. */
    val pace: Double? get() = this[PACE] ?: ratio { seconds, meters -> seconds / meters * 1000 }
    val speed: Double? get() = this[SPEED] ?: ratio { seconds, meters -> meters / seconds * 3.6 }
    val zones: List<Double>? get() = listOf(ZONE1, ZONE2, ZONE3, ZONE4, ZONE5).map { this[it] ?: 0.0 }.takeIf { it.sum() > 0 }

    private fun ratio(of: (Double, Double) -> Double): Double? {
        val m = meters?.takeIf { it >= 50 } ?: return null
        return this[ACTIVE]?.let { of(it, m) }
    }

    companion object {
        /** Il tapis roulant non ha un codice suo: qui è il tipo del file, con il segno meno. */
        const val TREADMILL = -3
        val CYCLING = setOf(6, 7, 206, 324)
        val SWIMMING = setOf(9, 10)
    }
}

/** Un punto del percorso. */
class TrackPoint(val at: Long, val lat: Double, val lon: Double)

internal object WorkoutFormat {
    /** Il riassunto. Se il formato non è fra quelli noti restano solo lo sport e l'inizio, senza valori. */
    fun summary(id: FileId, data: ByteArray): Workout {
        val known = try {
            Reader(id, data).run { layout(); checked() }
        } catch (e: WatchData.Unknown) {
            emptyMap()
        } catch (e: BufferUnderflowException) {
            emptyMap()
        }
        val type = known[TYPE]?.toInt() ?: when (id.subtype) {
            0x03 -> Workout.TREADMILL
            0x16 -> 0
            0x17 -> 6
            else -> id.subtype
        }
        return Workout(id.workout, type, known[START]?.toLong() ?: id.seconds, known[END]?.toLong(), known - setOf(TYPE, START, END))
    }

    /** Il percorso, senza i punti in cui l'orologio non aveva ancora trovato la posizione. */
    fun track(id: FileId, data: ByteArray): List<TrackPoint> {
        val size = when (id.version) { 1 -> 12; 2 -> 18; 3 -> 26; else -> return emptyList() }
        val b = body(data)
        if (!b.hasRemaining()) return emptyList()
        b.get()
        val out = ArrayList<TrackPoint>()
        while (b.remaining() >= size) {
            val next = b.position() + size
            val at = b.int.toLong() and 0xFFFFFFFFL
            val lon = b.float.toDouble()
            val lat = b.float.toDouble()
            b.position(next)
            if ((lat != 0.0 || lon != 0.0) && lat in -90.0..90.0 && lon in -180.0..180.0) out += TrackPoint(at, lat, lon)
        }
        return out
    }

    private fun body(data: ByteArray): ByteBuffer = ByteBuffer.wrap(data, 0, data.size - 4).slice().order(ByteOrder.LITTLE_ENDIAN).apply { position(FileId.SIZE + 1) }

    private class Reader(val id: FileId, data: ByteArray) {
        val version = id.version
        private val b = body(data)
        private val found = HashMap<Field, Double>()

        fun int(f: Field) = put(f, (b.int.toLong() and 0xFFFFFFFFL).toDouble())
        fun short(f: Field) = put(f, (b.short.toInt() and 0xFFFF).toDouble())
        fun byte(f: Field) = put(f, (b.get().toInt() and 0xFF).toDouble())
        fun float(f: Field) = put(f, b.float.toDouble())
        fun skip(n: Int) {
            b.position(minOf(b.position() + n, b.limit()))
        }

        /** Un byte che, se l'allenamento segue un percorso salvato, ne annuncia altri otto. */
        fun route() {
            if (b.get(b.position() - 1).toInt() and 0xFF in setOf(0xFC, 0xFD, 0xFF)) skip(8)
        }
        fun times() {
            int(START)
            int(END)
            int(ACTIVE)
        }
        fun beats() {
            byte(BPM)
            byte(BPM_MAX)
            byte(BPM_MIN)
        }
        fun zones() {
            for (f in listOf(ZONE5, ZONE4, ZONE3, ZONE2, ZONE1)) int(f)
        }

        /** L'orologio scrive 0 quando un dato manca. */
        private fun put(f: Field, v: Double) {
            if (v.isFinite() && v > 0) found[f] = v
        }

        /** Orari o durate senza senso vogliono dire che il formato non è quello atteso: meglio nessun valore. */
        fun checked(): Map<Field, Double> {
            val start = found[START] ?: throw WatchData.Unknown()
            val end = found[END] ?: throw WatchData.Unknown()
            val length = end - start
            if (start < id.seconds - DAY || start > id.seconds + DAY || length < 0 || length > 7 * DAY) throw WatchData.Unknown()
            if ((found[ACTIVE] ?: 0.0) > length + 300) throw WatchData.Unknown()
            for (f in listOf(BPM, BPM_MAX, BPM_MIN)) if ((found[f] ?: 100.0) !in 25.0..250.0) found.remove(f)
            if ((found[METERS] ?: 0.0) > 1_000_000) throw WatchData.Unknown()
            return found
        }
    }

    private const val DAY = 86_400L

    private fun Reader.layout() = when (id.subtype) {
        0x01, 0x02 -> walkingV1()
        0x03 -> treadmill()
        0x06 -> cyclingV2()
        0x07 -> indoorCycling()
        0x08 -> freestyle()
        0x09 -> swimming()
        0x0B -> elliptical()
        0x0D -> rowing()
        0x0E -> jumpRope()
        0x10 -> hiit()
        0x16 -> outdoor()
        0x17 -> cycling()
        else -> throw WatchData.Unknown()
    }

    // Prima di tutto un'intestazione, lunga secondo la versione; poi i dati, sempre nello stesso ordine.

    private fun Reader.freestyle() {
        skip(when (version) { 5 -> 3; 7 -> 5; 8, 9, 10 -> 6; else -> throw WatchData.Unknown() })
        times()
        short(KCAL)
        beats()
        if (version > 5) skip(6)
        float(AEROBIC)
        if (version > 6) skip(1)
        skip(1)
        short(RECOVERY)
        zones()
        if (version == 5) {
            skip(10)
            short(TYPE)
            skip(8)
        } else {
            short(KCAL_TOTAL)
            skip(4)
            float(ANAEROBIC)
            skip(1)
            short(TYPE)
            skip(8)
            short(LOAD)
            skip(1)
            if (version > 7) skip(16)
            if (version >= 10) skip(7)
        }
    }

    private fun Reader.indoorCycling() {
        skip(when (version) { 8 -> 7; 9 -> 8; else -> throw WatchData.Unknown() })
        times()
        skip(4)
        short(KCAL)
        skip(4)
        beats()
        float(AEROBIC)
        skip(2)
        short(RECOVERY)
        zones()
        skip(6)
        float(ANAEROBIC)
        skip(39)
        short(LOAD)
        skip(38)
    }

    private fun Reader.walkingV1() {
        if (version == 3) return outdoorV3(true)
        skip(when (version) { 4 -> 4; else -> throw WatchData.Unknown() })
        times()
        int(METERS)
        int(KCAL)
        skip(12)
        int(STEPS)
        skip(2)
        beats()
        skip(20)
        float(ANAEROBIC)
        skip(12)
        zones()
        skip(4)
    }

    private fun Reader.outdoor() {
        skip(when (version) { 1 -> 5; 2 -> 6; 4 -> 7; 5, 6 -> 9; 9 -> 13; else -> throw WatchData.Unknown() })
        short(TYPE)
        times()
        skip(4)
        int(METERS)
        short(KCAL_TOTAL)
        short(KCAL)
        if (version >= 5) int(PACE)
        int(PACE_BEST)
        skip(4)
        if (version >= 5) float(SPEED)
        float(SPEED_MAX)
        int(STEPS)
        if (version >= 5) {
            skip(2)
            short(CADENCE)
        }
        short(CADENCE_MAX)
        beats()
        skip(20)
        float(AEROBIC)
        if (version == 1) {
            skip(9)
        } else {
            skip(1)
            float(ANAEROBIC)
            if (version >= 9) {
                skip(6)
            } else {
                skip(1)
            }
            byte(VO2)
            skip(2)
            short(RECOVERY)
            skip(1)
        }
        zones()
        if (version == 6) {
            skip(21)
            short(LOAD)
            skip(45)
        }
        if (version >= 9) {
            skip(46)
            short(LOAD)
            skip(54)
        }
    }

    private fun Reader.cycling() {
        skip(when (version) { 4, 5 -> 6; 6 -> 7; 8 -> 8; else -> throw WatchData.Unknown() })
        short(TYPE)
        times()
        skip(4)
        int(METERS)
        short(KCAL_TOTAL)
        short(KCAL)
        int(PACE_BEST)
        skip(4)
        if (version >= 5) float(SPEED)
        float(SPEED_MAX)
        beats()
        float(GAIN)
        float(LOSS)
        skip(4)
        float(TOP)
        skip(4)
        float(AEROBIC)
        skip(1)
        float(ANAEROBIC)
        skip(1)
        if (version >= 7) skip(5)
        byte(VO2)
        skip(2)
        short(RECOVERY)
        skip(1)
        zones()
        if (version >= 6) {
            if (version >= 7) skip(5)
            skip(15)
            route()
            short(LOAD)
            skip(21)
            if (version >= 7) skip(2)
            if (version >= 8) skip(1)
        }
    }

    private fun Reader.hiit() {
        skip(when (version) { 5, 6 -> 4; else -> throw WatchData.Unknown() })
        times()
        short(KCAL)
        beats()
        float(AEROBIC)
        skip(2)
        short(RECOVERY)
        zones()
    }

    private fun Reader.swimming() {
        skip(when (version) { 6 -> 4; 7 -> 5; 8 -> 8; else -> throw WatchData.Unknown() })
        times()
        int(METERS)
        short(KCAL)
        if (version >= 7) int(PACE)
        int(PACE_BEST)
        skip(5)
        short(RECOVERY)
        short(STROKES)
        skip(1)
        if (version >= 7) byte(STROKE_RATE)
        skip(1)
        short(LAPS)
        short(SWOLF)
        skip(2)
        byte(POOL)
        short(KCAL_TOTAL)
        skip(20)
        float(AEROBIC)
        skip(1)
        float(ANAEROBIC)
        skip(1)
        short(LOAD)
        skip(2)
    }

    private fun Reader.elliptical() {
        skip(when (version) { 3, 4, 5, 6 -> 4; else -> throw WatchData.Unknown() })
        times()
        short(KCAL)
        int(STEPS)
        if (version >= 6) short(CADENCE)
        short(CADENCE_MAX)
        beats()
        float(AEROBIC)
        if (version >= 4) skip(1)
        skip(1)
        short(RECOVERY)
        zones()
        if (version >= 6) {
            short(KCAL_TOTAL)
            skip(4)
            float(ANAEROBIC)
            skip(2)
            route()
            skip(9)
            short(LOAD)
            skip(3)
        }
    }

    private fun Reader.rowing() {
        skip(when (version) { 4 -> 4; 6, 7 -> 5; 8 -> 6; else -> throw WatchData.Unknown() })
        times()
        short(KCAL)
        beats()
        if (version >= 7) {
            float(AEROBIC)
            skip(2)
            short(RECOVERY)
        } else {
            skip(7)
            if (version > 4) skip(1)
        }
        zones()
        if (version >= 8) skip(5)
        if (version >= 7) {
            short(KCAL_TOTAL)
        } else {
            skip(2)
        }
        int(STROKES)
        int(STROKE_RATE)
        if (version >= 7) {
            skip(21)
            float(ANAEROBIC)
            skip(1)
            if (version >= 8) skip(5)
            skip(10)
            short(LOAD)
            skip(2)
            if (version >= 8) skip(3)
        } else {
            skip(4)
        }
    }

    private fun Reader.treadmill() {
        skip(when (version) { 5 -> 4; 9 -> 6; 10 -> 8; 11 -> 9; else -> throw WatchData.Unknown() })
        times()
        int(METERS)
        short(KCAL)
        if (version >= 10) int(PACE)
        int(PACE_BEST)
        skip(4)
        int(STEPS)
        if (version >= 10) {
            skip(2)
            short(CADENCE)
        }
        short(CADENCE_MAX)
        beats()
        float(AEROBIC)
        if (version == 9) {
            skip(4)
        } else {
            if (version >= 10) skip(1)
            byte(VO2)
            if (version >= 10) skip(1)
            skip(1)
        }
        short(RECOVERY)
        zones()
        if (version == 9) {
            skip(39)
            short(LOAD)
            skip(8)
        }
        if (version >= 11) {
            short(KCAL_TOTAL)
            skip(4)
            float(ANAEROBIC)
            skip(25)
            int(METERS_FIXED)
            short(LOAD)
            skip(45)
        }
    }

    private fun Reader.cyclingV2() {
        if (version == 3) return outdoorV3(false)
        skip(when (version) { 4 -> 5; else -> throw WatchData.Unknown() })
        times()
        int(METERS)
        short(KCAL)
        skip(8)
        float(SPEED_MAX)
        beats()
        skip(28)
        zones()
        skip(26)
    }

    private fun Reader.outdoorV3(steps: Boolean) {
        skip(4)
        times()
        int(METERS)
        short(KCAL)
        int(PACE_BEST)
        skip(4)
        float(SPEED_MAX)
        if (steps) {
            int(STEPS)
            short(CADENCE_MAX)
        }
        beats()
        float(GAIN)
        float(LOSS)
        skip(4)
        float(TOP)
        skip(4)
        float(AEROBIC)
        byte(VO2)
        skip(1)
        short(RECOVERY)
        zones()
        short(KCAL_TOTAL)
        skip(4)
        float(ANAEROBIC)
    }

    private fun Reader.jumpRope() {
        skip(when (version) { 3, 5 -> 5; else -> throw WatchData.Unknown() })
        times()
        short(KCAL)
        beats()
        float(AEROBIC)
        if (version == 3) {
            skip(3)
        } else {
            skip(2)
            short(RECOVERY)
        }
        zones()
        skip(2)
        int(JUMPS)
        short(JUMP_RATE)
        skip(4)
        if (version == 3) {
            skip(47)
        } else {
            skip(31)
            float(ANAEROBIC)
            skip(13)
            short(LOAD)
            skip(2)
        }
    }
}
