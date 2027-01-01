package it.valori.walkly.watch

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Le modifiche a una watchface. [hue] in gradi, [color] e [light] in percento; [photo] è lo sfondo scelto, già ritagliato
 * nelle misure di [FaceKit.width] e [FaceKit.height]. [paint] è il colore RGB che prendono le parti colorate; null = i loro.
 * [hue] gira invece tutte le tinte: resta per le watchface modificate prima della 1.8.4.
 * [glow] è quanto è chiaro l'always-on, in percento della schermata accesa.
 */
class FaceEdit(val hue: Int = 0, val color: Int = 100, val light: Int = 60, val photo: IntArray? = null, val paint: Int? = null, val glow: Int = FaceKit.GLOW) {
    val none get() = hue == 0 && color == 100 && photo == null && paint == null && glow == FaceKit.GLOW
}

/** Le parti che sono icone e tengono i loro colori: le immagini [files], quelle dell'[always]-on, e quanto lo è ogni punto dello sfondo e dell'anteprima.
 * [night] è l'anteprima dell'always-on, in colori ARGB, e [nightShown] dove ci sono le icone. */
class FaceIcons(val files: Set<String>, val always: Set<Int>, val ground: IntArray?, val shown: IntArray?, val night: IntArray? = null, val nightShown: IntArray? = null)

/**
 * Una watchface aperta nei suoi pezzi (formato di EasyFace: immagini PNG e un programma Lua) per cambiarne i colori e lo
 * sfondo. Il programma resta uguale, cambiano solo i colori che ha scritti dentro.
 */
class FaceKit private constructor(
    private val face: FaceFile,
    private val files: List<Entry>,
    private val shown: IntArray,
    /** Lo sfondo della watchface, grande come lo schermo; null = non si può cambiare. */
    private val base: IntArray?,
    private val left: Int, private val top: Int,
    val width: Int, val height: Int,
    private val icons: FaceIcons?,
) {
    /** Se no, cambiando colore cambiano anche le icone. */
    val knowsIcons get() = icons != null

    /** [name] vuoto: un pezzo dell'always-on, che nel file sta senza nome. [blocks]: se è un'immagine, quante ne contiene. [icon]: non si ricolora. */
    private class Entry(val row: Int, val name: String, val data: ByteArray, val blocks: Int = 0, val icon: Boolean = false)

    val takesPhoto get() = base != null

    /** Se ha l'always-on di Walkly, di cui si può cambiare la luminosità. */
    val glows = files.any { it.blocks > 0 }

    /** Tutta in bianco e nero: un colore scelto si dà a tutto, altrimenti non cambierebbe niente. */
    private val plain by lazy {
        val vivid = shown.sumOf { p ->
            val r = p shr 16 and 255
            val g = p shr 8 and 255
            val b = p and 255
            val much = maxOf(r, g, b) - minOf(r, g, b)
            if (much < VIVID) 0L else much.toLong() * much
        }
        vivid < shown.size.toLong() / 1000 * VIVID * VIVID
    }

    /** Come verrà, in colori ARGB. */
    fun render(e: FaceEdit): IntArray {
        val tone = Tone(e, plain)
        val out = IntArray(shown.size) { kept(shown[it], tone, icons?.shown, it) }
        val photo = e.photo ?: return out
        val under = base ?: return out
        for (i in out.indices) {
            // Quello che nell'anteprima è diverso dallo sfondo sta sopra: ore, dati e disegni.
            val over = ((distance(shown[i], under[i]) - 6) / 40f).coerceIn(0f, 1f)
            val x = i % face.width - left
            val y = i / face.width - top
            val ground = if (x in 0 until width && y in 0 until height) lighter(photo[y * width + x], kept(under[i], tone, icons?.ground, y * width + x), e.light) else tone.of(under[i])
            out[i] = blend(ground, out[i], over)
        }
        return out
    }

    /** Come verrà l'always-on; null se non c'è. */
    fun renderAlways(e: FaceEdit): IntArray? {
        val night = icons?.night?.takeIf { glows && it.size == shown.size } ?: return null
        val tone = Tone(e, plain)
        return IntArray(night.size) { glow(kept(night[it], tone, icons.nightShown, it), e.glow) }
    }

    /** Un'impronta propria per ogni modifica: l'originale resta com'è, e la stessa modifica non si installa due volte. */
    fun id(e: FaceEdit): String {
        return id(face.id, e, knowsIcons)
    }

    /** Il file da installare, con il suo nome. null se qualcosa non torna. */
    fun build(e: FaceEdit, name: String): FaceFile? {
        if (e.none) return face
        val tone = Tone(e, plain)
        val old = ByteBuffer.wrap(face.data).order(ByteOrder.LITTLE_ENDIAN)
        val first = files.minOf { old.getInt(it.row + 8) }
        val head = ByteBuffer.wrap(face.data.copyOf(first)).order(ByteOrder.LITTLE_ENDIAN)
        val out = ByteArrayOutputStream(face.data.size)
        fun align() { while ((first + out.size()) % 4 != 0) out.write(0) }
        for (f in files) {
            val data = when {
                f.name.isEmpty() -> if (f.blocks > 0) always(f, tone, e.glow) else f.data
                e.photo != null && f.name == BACKGROUND -> ground(f.data, e, tone)
                icons != null && f.name in icons.files -> f.data
                f.name.endsWith(".png") -> image(f.data, tone, icons?.ground.takeIf { f.name == BACKGROUND })
                f.name.endsWith(".lua") -> code(f.data, tone)
                else -> f.data
            } ?: return null
            align()
            val label = f.name.toByteArray(Charsets.US_ASCII)
            head.putInt(f.row + 8, first + out.size()).putInt(f.row + 12, (if (label.isEmpty()) 0 else 20 + label.size) + data.size)
            if (label.isNotEmpty()) {
                out.write(ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN).putInt((label.size shl 24) or data.size).array())
                out.write(label)
            }
            out.write(data)
        }
        align()
        head.putInt(0x20, first + out.size()).putInt(0xAC, first + out.size())
        val packed = pack(render(e))
        out.write(ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).put(0).put(4).putShort(0).putShort(face.width.toShort()).putShort(face.height.toShort()).putInt(packed.size).array())
        out.write(packed)
        align()
        val bytes = head.array()
        text(bytes, 0x28, 0x40, id(e))
        text(bytes, 0x68, 0xA8, name)
        // Il risultato passa gli stessi controlli di un file scelto a mano.
        return FaceFile.read(bytes + out.toByteArray()).face?.takeIf { of(it, icons) != null }
    }

    /** Il colore nuovo di [p], o il suo dove [mask] dice che c'è un'icona. */
    private fun kept(p: Int, tone: Tone, mask: IntArray?, i: Int): Int {
        val much = mask?.getOrNull(i) ?: 0
        return if (much == 0) tone.of(p) else blend(tone.of(p), p, much / 255f)
    }

    private fun image(png: ByteArray, tone: Tone, mask: IntArray?): ByteArray? {
        if (tone.same) return png
        val b = BitmapFactory.decodeByteArray(png, 0, png.size) ?: return null
        val pixels = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        for (i in pixels.indices) pixels[i] = kept(pixels[i], tone, mask, i)
        return png(pixels, b.width, b.height)
    }

    private fun ground(png: ByteArray, e: FaceEdit, tone: Tone): ByteArray? {
        val b = BitmapFactory.decodeByteArray(png, 0, png.size)?.takeIf { it.width == width && it.height == height } ?: return null
        val pixels = IntArray(width * height).also { b.getPixels(it, 0, width, 0, 0, width, height) }
        for (i in pixels.indices) pixels[i] = lighter(e.photo!![i], kept(pixels[i], tone, icons?.ground, i), e.light)
        return png(pixels, width, height)
    }

    /** Le immagini dell'always-on, ricolorate sul posto: la compressione resta uguale, quindi anche le lunghezze. Le icone cambiano solo luminosità. */
    private fun always(f: Entry, tone: Tone, glow: Int): ByteArray? {
        if (glow == GLOW && (f.icon || tone.same)) return f.data
        val out = f.data.copyOf()
        val b = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        // Un'immagine sola ha la sua lunghezza in 8; un elenco le ha tutte da 12 in poi.
        val list = out[2].toInt() == 4
        var at = if (list) 12 + 4 * f.blocks else 12
        for (i in 0 until f.blocks) {
            val end = at + b.getInt(if (list) 12 + 4 * i else 8)
            at += 8
            while (at < end) {
                val control = out[at++].toInt()
                repeat(if (control and 0x80 != 0) control and 0x7F else 1) {
                    b.putInt(at, glow(b.getInt(at).let { if (f.icon) it else tone.of(it) }, glow))
                    at += 4
                }
            }
            if (at != end) return null
        }
        return out
    }

    private fun png(pixels: IntArray, w: Int, h: Int): ByteArray {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        // Con la trasparenza come nei file originali, anche dove non serve.
        b.setHasAlpha(true)
        b.setPixels(pixels, 0, w, 0, 0, w, h)
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    /** I colori scritti nel programma: come 0xB0C6DE, o in decimale nelle barre delle watchface di Walkly. */
    private fun code(lua: ByteArray, tone: Tone): ByteArray {
        if (tone.same) return lua
        val all = String(lua, Charsets.ISO_8859_1)
        val kept = if (icons == null) null else CHARGE.find(all)?.range
        val text = COLOR.replace(all) { if (kept != null && it.range.first in kept) it.value else "0x%06X".format(tone.of(it.groupValues[1].toInt(16) or OPAQUE) and 0xFFFFFF) }
        // La carica disegnata dentro la batteria fa parte dell'icona.
        val own = if (icons == null) null else CHARGE.find(text)?.range
        return PLAIN_COLOR.replace(text) { if (own != null && it.range.first in own) it.value else it.groupValues[1] + (tone.of(it.groupValues[2].toInt() or OPAQUE) and 0xFFFFFF) }.toByteArray(Charsets.ISO_8859_1)
    }

    /**
     * Tinta e intensità: le stesse formule dei filtri hue-rotate e saturate del web. Con un colore scelto invece ogni punto lo
     * prende quanto era colorato, con la sua luce: bianco e nero restano, a meno che la watchface sia tutta così ([plain]).
     */
    private class Tone(e: FaceEdit, private val plain: Boolean) {
        val same = e.hue == 0 && e.color == 100 && e.paint == null
        private val paint = e.paint
        private val strength = e.color / 100f
        private val m = FloatArray(9).also { m ->
            val s = e.color / 100f
            val cos = cos(Math.toRadians(e.hue.toDouble())).toFloat()
            val sin = sin(Math.toRadians(e.hue.toDouble())).toFloat()
            val l = floatArrayOf(0.213f, 0.715f, 0.072f)
            val turn = floatArrayOf(-0.213f, -0.715f, 0.928f, 0.143f, 0.140f, -0.283f, -0.787f, 0.715f, 0.072f)
            val hue = FloatArray(9) { i -> l[i % 3] + cos * ((if (i % 4 == 0) 1f else 0f) - l[i % 3]) + sin * turn[i] }
            for (r in 0..2) for (c in 0..2) m[r * 3 + c] = (0..2).fold(0f) { sum, k -> sum + hue[r * 3 + k] * ((if (k == c) s else 0f) + (1 - s) * l[c]) }
        }

        fun of(p: Int): Int {
            if (same || p ushr 24 == 0) return p
            val r = p shr 16 and 255
            val g = p shr 8 and 255
            val b = p and 255
            if (paint != null) {
                val top = maxOf(r, g, b)
                if (top == 0) return p
                val much = ((if (plain) 1f else (top - minOf(r, g, b)) / top.toFloat()) * strength).coerceAtMost(1f)
                // In bianco i colori si distinguono solo per la luce: uno sfondo colorato resta più scuro delle scritte bianche.
                val level = if (paint == PAINTS[0]) (top + 2 * (0.213f * r + 0.715f * g + 0.072f * b)) / 3 else top.toFloat()
                fun part(shift: Int) = (level * (1 - much * (255 - (paint shr shift and 255)) / 255f)).roundToInt() shl shift
                return (p and OPAQUE) or part(16) or part(8) or part(0)
            }
            fun row(i: Int) = (m[i] * r + m[i + 1] * g + m[i + 2] * b).roundToInt().coerceIn(0, 255)
            return (p and OPAQUE) or (row(0) shl 16) or (row(3) shl 8) or row(6)
        }
    }

    companion object {
        /** I colori pronti: bianco, verde, arancione, giallo, azzurro, rosso, viola, blu. */
        val PAINTS = listOf(0xFFFFFF, 0x2EE65C, 0xFF8A00, 0xFFE000, 0x40C4FF, 0xFF3B30, 0xA64DFF, 0x2F6BFF)

        /** Il colore personalizzato: tutta la ruota, in gradi. */
        fun wheel(degrees: Int): Int = Color.HSVToColor(floatArrayOf(degrees % 360f, 1f, 1f)) and 0xFFFFFF
        const val WHEEL_STEP = 5

        /** La luminosità con cui sono disegnati gli always-on (light in tools/watchfaces/duo.py), e quelle fra cui scegliere. */
        const val GLOW = 72
        val GLOWS = listOf(45, GLOW, 100)

        /** [p] disegnato a [GLOW], portato a [level] con la stessa tinta. Niente supera [level], neanche quello che era già al massimo. */
        private fun glow(p: Int, level: Int): Int {
            if (level == GLOW) return p
            val top = maxOf(p shr 16 and 255, p shr 8 and 255, p and 255)
            if (top == 0) return p
            val much = minOf(level / GLOW.toFloat(), 2.55f * level / top)
            fun part(shift: Int) = ((p shr shift and 255) * much).roundToInt().coerceAtMost(255) shl shift
            return (p and OPAQUE) or part(16) or part(8) or part(0)
        }

        /** [icons]: con le icone lasciate com'erano, quindi un'altra watchface rispetto a prima della 1.8.5. */
        internal fun id(original: String, e: FaceEdit, icons: Boolean): String {
            if (e.none) return original
            val print = (listOf(original, e.hue, e.color, if (e.photo == null) 0 else e.light, e.photo?.contentHashCode() ?: 0) + listOfNotNull(e.paint) + (if (icons) listOf("icone") else emptyList()) + if (e.glow == GLOW) emptyList() else listOf("always-on", e.glow)).hashCode()
            return original.take(3) + "%06d".format(abs(print % 1_000_000))
        }

        private const val BACKGROUND = "lua/bg.png"
        private const val OPAQUE = 0xFF shl 24
        private const val VIVID = 48
        private val COLOR = Regex("\\b0x([0-9A-Fa-f]{6})\\b")
        private val CHARGE = Regex("\\[\"k\"] = \"b\", \\[\"f\"] = \"bat\".*")
        private val PLAIN_COLOR = Regex("(\\[\"color\"] = )(\\d{1,8})\\b")
        /** Dove il programma mette il suo spazio di 336x480 sullo schermo. */
        private val PLACE = Regex("local S, OX, OY, SW, SH = [0-9.]+, (\\d+), (\\d+),")

        /** null se il file è fatto in un altro modo: allora si installa così com'è. */
        fun of(face: FaceFile, icons: FaceIcons? = null): FaceKit? = try {
            read(face, icons)
        } catch (e: RuntimeException) {
            null
        }

        private fun read(face: FaceFile, icons: FaceIcons?): FaceKit? {
            val shown = face.preview ?: return null
            val d = face.data
            val b = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN)
            val preview = b.getInt(0x20)
            if (d[preview + 1].toInt() != 4 || b.getInt(0xAC) != preview) return null
            if (d[0x1C].toInt() == 2) return if (icons == null) null else two(face, icons, shown, b, preview)
            var next = b.getInt(0x108)
            // La tabella dei file comincia a 0x110; i file vengono uno dopo l'altro, e subito dopo c'è l'anteprima.
            val rows = (0x110 until next step 16).map { row ->
                val at = b.getInt(row + 8)
                val head = b.getInt(at)
                val label = head ushr 24
                val size = head and 0xFFFFFF
                if (label == 0 || 20 + label + size != b.getInt(row + 12)) return null
                if (row > 0x110 && at != (next + 3) / 4 * 4) return null
                next = at + 20 + label + size
                Entry(row, String(d, at + 20, label, Charsets.US_ASCII), d.copyOfRange(at + 20 + label, next))
            }
            if ((next + 3) / 4 * 4 != preview) return null
            return open(face, icons, shown, rows)
        }

        /** Con la schermata always-on: due intestazioni, poi tutte le tabelle, poi tutti i dati (tools/watchfaces/formato-always-on.md). */
        private fun two(face: FaceFile, icons: FaceIcons, shown: IntArray, b: ByteBuffer, preview: Int): FaceKit? {
            val d = face.data
            fun table(screen: Int, kind: Int): IntProgression {
                val at = 0xA8 + 88 * screen + 8 + 8 * kind
                return b.getInt(at + 4).let { it until it + 16 * b.getInt(at) step 16 }
            }
            fun data(row: Int) = b.getInt(row + 8).let { d.copyOfRange(it, it + b.getInt(row + 12)) }
            if (d[0x1E].toInt() != 4 || b.getInt(0x104) != -1) return null
            var next = 0
            val rows = (0..1).flatMap { s -> (0..9).flatMap { k -> table(s, k).map { Triple(s, k, it) } } }.map { (screen, kind, row) ->
                val at = b.getInt(row + 8)
                if (next != 0 && at != (next + 3) / 4 * 4) return null
                next = at + b.getInt(row + 12)
                if (screen == 1 || kind != 5) {
                    val piece = data(row)
                    val blocks = if (screen == 0 || kind !in 2..3) 0 else if (kind == 2) 1 else piece[1].toInt() and 0xFF
                    return@map Entry(row, "", piece, blocks, b.getInt(row) in icons.always)
                }
                val head = b.getInt(at)
                val label = head ushr 24
                if (label == 0 || 20 + label + (head and 0xFFFFFF) != b.getInt(row + 12)) return null
                Entry(row, String(d, at + 20, label, Charsets.US_ASCII), d.copyOfRange(at + 20 + label, next))
            }
            if ((next + 3) / 4 * 4 != preview) return null
            return open(face, icons, shown, rows)
        }

        private fun open(face: FaceFile, icons: FaceIcons?, shown: IntArray, rows: List<Entry>): FaceKit? {
            val lua = rows.singleOrNull { it.name == "lua/main.lua" } ?: return null
            if (rows.any { it.name.endsWith(".png") && it.data.size < 24 }) return null

            val place = PLACE.find(String(lua.data, Charsets.ISO_8859_1))
            val ground = rows.firstOrNull { it.name == BACKGROUND }?.data?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            if (place == null || ground == null || face.width != 432) return FaceKit(face, rows, shown, null, 0, 0, 0, 0, icons)
            val (left, top) = place.destructured.toList().map { it.toInt() }
            val base = IntArray(shown.size) { OPAQUE }
            val line = IntArray(ground.width)
            var bright = 0L
            for (y in 0 until minOf(ground.height, face.height - top)) {
                ground.getPixels(line, 0, line.size, 0, y, line.size, 1)
                for (x in 0 until minOf(line.size, face.width - left)) {
                    base[(y + top) * face.width + x + left] = line[x] or OPAQUE
                    bright += (line[x] shr 16 and 255) + (line[x] shr 8 and 255) + (line[x] and 255)
                }
            }
            // Su uno sfondo chiaro la foto non si vedrebbe.
            val dark = bright / 3 / (ground.width * ground.height) < 90
            return FaceKit(face, rows, shown, base.takeIf { dark }, left, top, ground.width, ground.height, icons)
        }

        private fun distance(a: Int, b: Int) = maxOf(abs((a shr 16 and 255) - (b shr 16 and 255)), abs((a shr 8 and 255) - (b shr 8 and 255)), abs((a and 255) - (b and 255)))

        /** La foto, scurita a [light] percento, sotto le parti chiare del disegno: scritte e cornici restano leggibili. */
        private fun lighter(photo: Int, own: Int, light: Int): Int {
            fun of(shift: Int) = maxOf((photo shr shift and 255) * light / 100, own shr shift and 255) shl shift
            return OPAQUE or of(16) or of(8) or of(0)
        }

        private fun blend(a: Int, b: Int, t: Float): Int {
            if (t == 0f) return a
            fun of(shift: Int): Int {
                val from = a shr shift and 255
                return (from + ((b shr shift and 255) - from) * t).roundToInt() shl shift
            }
            return OPAQUE or of(16) or of(8) or of(0)
        }

        private fun text(d: ByteArray, from: Int, until: Int, value: String) {
            var bytes = value.toByteArray()
            // Resta almeno uno zero in fondo, senza tagliare una lettera accentata a metà.
            while (bytes.size > until - from - 1) bytes = String(bytes).dropLast(1).toByteArray()
            d.fill(0, from, until)
            bytes.copyInto(d, from)
        }

        /** La compressione a ripetizioni di LVGL, a gruppi di 4 byte: il contrario di quella che legge [FaceFile]. */
        internal fun pack(pixels: IntArray): ByteArray {
            val out = ByteArrayOutputStream()
            val size = pixels.size * 4
            out.write(byteArrayOf(0xE0.toByte(), 0x21, 0xA5.toByte(), 0x5A))
            out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt((size shl 4) or 4).array())
            fun put(p: Int) { for (s in 0..24 step 8) out.write(p ushr s) }
            var i = 0
            while (i < pixels.size) {
                var run = 1
                while (i + run < pixels.size && run < 127 && pixels[i + run] == pixels[i]) run++
                if (run > 1) {
                    out.write(run)
                    put(pixels[i])
                    i += run
                } else {
                    var n = 1
                    while (i + n < pixels.size && n < 127 && (i + n + 1 >= pixels.size || pixels[i + n] != pixels[i + n + 1])) n++
                    out.write(0x80 or n)
                    for (k in i until i + n) put(pixels[k])
                    i += n
                }
            }
            return out.toByteArray()
        }
    }
}
