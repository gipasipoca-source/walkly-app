// Walkly: Copyright (C) 2026 gipasipoca-source e autori di Gadgetbridge. Licenza AGPL-3.0-or-later, vedi LICENSE.
package it.valori.walkly.watch

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Una watchface installata sull'orologio; [name] vuoto se l'orologio non lo dice. */
data class WatchFace(val id: String, val name: String, val active: Boolean, /** L'orologio permette di toglierla; quelle di sistema no. */ val removable: Boolean = false) {
    internal companion object {
        fun of(m: ProtoMessage): WatchFace? {
            val id = m.text(1)?.takeIf { it.isNotEmpty() } ?: return null
            return WatchFace(id, m.text(2).orEmpty().trim(), m.int(3) == 1, m.int(4) == 1)
        }
    }
}

/**
 * A che punto è il cambio di watchface: [WAITING] finché l'elenco riletto non la dà come attiva,
 * [REMOVING] finché una disinstallata non sparisce dall'elenco, [KEPT] se c'è ancora.
 */
enum class FaceChange {
    NONE, WAITING, UNCONFIRMED, REMOVING, KEPT;

    val busy get() = this == WAITING || this == REMOVING
}

/** Un'installazione: [FaceInstall.Step.DONE] solo quando l'orologio la mette nel suo elenco. */
data class FaceInstall(val step: Step, val percent: Int = 0) {
    enum class Step { SENDING, CHECKING, DONE, REFUSED, FAILED, UNCONFIRMED }

    val busy get() = step == Step.SENDING || step == Step.CHECKING

    /** Il collegamento è caduto. */
    fun lost() = if (busy) FaceInstall(Step.FAILED) else this
}

/**
 * Un file di watchface letto dal telefono. Un file per un altro orologio può bloccare questo:
 * si accetta solo se l'anteprima ha le misure dello schermo del Redmi Watch 6.
 */
class FaceFile private constructor(val id: String, val name: String, val data: ByteArray, val width: Int, val height: Int, /** Colori ARGB, null se non si riesce a leggerla. */ val preview: IntArray?) {
    enum class Problem { NOT_A_FACE, OTHER_SCREEN, TOO_BIG }
    class Result(val face: FaceFile?, val problem: Problem?)

    companion object {
        const val MAX_SIZE = 24 * 1024 * 1024
        private val SIZES = listOf(432 to 514, 259 to 308)

        fun read(data: ByteArray): Result = when {
            data.size > MAX_SIZE -> Result(null, Problem.TOO_BIG)
            data.size < 0x100 || data[0] != 0x5A.toByte() || data[1] != 0xA5.toByte() -> Result(null, Problem.NOT_A_FACE)
            else -> parse(data)
        }

        private fun parse(data: ByteArray): Result {
            val b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
            val id = text(data, 0x28, 0x40)
            if (id.isEmpty() || id.any { it !in '0'..'9' }) return Result(null, Problem.NOT_A_FACE)
            val at = b.getInt(0x20)
            // Senza anteprima non si può sapere per quale schermo è fatta.
            if (at < 0x24 || at > data.size - 12) return Result(null, Problem.OTHER_SCREEN)
            val width = b.getShort(at + 4).toInt() and 0xFFFF
            val height = b.getShort(at + 6).toInt() and 0xFFFF
            if ((width to height) !in SIZES) return Result(null, Problem.OTHER_SCREEN)
            // Quattro FF al posto del nome: è tradotto in più lingue in un'altra parte del file.
            val name = if (b.getInt(0x68) == -1) "" else text(data, 0x68, 0xA8)
            val size = b.getInt(at + 8)
            val pixels = if (data[at].toInt() != 0 || size < 8 || size > data.size - at - 12) null
            else colors(data.copyOfRange(at + 12, at + 12 + size), data[at + 1].toInt(), width * height)
            return Result(FaceFile(id, name, data, width, height, pixels), null)
        }

        private fun text(data: ByteArray, from: Int, until: Int): String {
            val end = (from until until).firstOrNull { data[it].toInt() == 0 } ?: until
            return String(data, from, end - from, Charsets.UTF_8).trim()
        }

        /** Colori a 32 bit, senza compressione (0) o con quella a ripetizioni di LVGL (4). */
        private fun colors(raw: ByteArray, packing: Int, count: Int): IntArray? {
            val plain = when (packing) {
                0 -> raw
                4 -> unpack(raw, count * 4)
                else -> null
            }
            if (plain == null || plain.size < count * 4) return null
            return IntArray(count).also { ByteBuffer.wrap(plain).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(it) }
        }

        private fun unpack(raw: ByteArray, size: Int): ByteArray? {
            val magic = byteArrayOf(0xE0.toByte(), 0x21, 0xA5.toByte(), 0x5A)
            if (!raw.copyOf(4).contentEquals(magic)) return null
            val unit = (raw[4].toInt() and 0xF).coerceAtLeast(1)
            val out = ByteArray(size)
            var from = 8
            var to = 0
            while (from < raw.size && to < size) {
                val control = raw[from++].toInt()
                val times = control and 0x7F
                val bytes = if (control and 0x80 != 0) unit * times else unit
                if (from + bytes > raw.size || to + unit * times > size) return null
                if (control and 0x80 != 0) {
                    raw.copyInto(out, to, from, from + bytes)
                } else {
                    for (i in 0 until times) raw.copyInto(out, to + i * unit, from, from + unit)
                }
                from += bytes
                to += unit * times
            }
            return out
        }
    }
}
