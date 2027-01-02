package it.valori.walkly.watch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException

/** Le watchface disegnate per Walkly: sono dentro l'app. I sorgenti sono in tools/watchfaces. */
object OwnFaces {
    class Entry(
        val key: String, val name: String, /** Il nome corto, sotto l'anteprima. */ val label: String,
        /** Il codice con cui sta sull'orologio. */ val id: String, /** I codici delle versioni di prima. */ internal val old: Set<String> = emptySet(),
    ) {
        internal val asset get() = "watchfaces/" + label.lowercase().replace(' ', '-')
    }

    /**
     * Nome, versione, codice e codici delle versioni pubblicate prima (senza [FIRST]). Ogni modifica vuole un codice nuovo: l'orologio
     * rifiuta quelli che ha già. Dalla 2.0.0 hanno tutte l'always-on.
     */
    val ALL = listOf(
        entry("Tutto", 11, 2001, 101, 201, 301, 401, 501, 601, 801, 901, 1001),
        entry("Cerchi", 5, 1002, 102, 202, 302, 702),
        entry("Sport", 5, 1003, 103, 203, 303, 703),
        entry("Lancette", 7, 2004, 104, 204, 304, 704, 804, 1004),
        entry("Cielo", 5, 1005, 105, 205, 305, 705),
        entry("Parole", 6, 2006, 106, 206, 306, 706, 1006),
        entry("Terminale", 3, 807, 207, 707),
        entry("Tabellone", 5, 2008, 208, 708, 808, 1008),
        entry("Retro", 5, 2009, 209, 709, 809, 1009),
        entry("Luna", 3, 1010, 210, 710),
        entry("Onda", 3, 1011, 211, 711),
        entry("Romana", 4, 2012, 212, 712, 1012),
        entry("Quarzo", 4, 2013, 213, 713, 813),
        entry("Resina", 3, 2014, 214, 714),
        entry("Giornata", 4, 1015, 215, 815),
        entry("Neon", 4, 2016, 216, 716, 1016),
        entry("Classica", 4, 1017, 217, 717, 817),
        entry("Pixel", 3, 1018, 218, 718),
        entry("Scala", 8, 2019, 219, 719, 819, 1019, 1319),
        entry("Classica nera", 4, 1020, 220, 720, 820),
        entry("Classica romana", 2, 3123, 3023),
        entry("Rugged", 2, 3121, 3021),
        entry("Rugged crepe", 3, 3222, 3022),
        entry("Radar", 1, 3024),
        entry("Ghiera", 1, 3025),
    )

    /** Le watchface che hanno anche il vetro crepato: nella galleria c'è solo quella normale, l'altra si sceglie nella sua pagina. */
    private val GLASS = mapOf("walkly-rugged" to "walkly-rugged-crepe")
    val GALLERY = ALL.filter { it.key !in GLASS.values }

    /** Se ha il vetro crepato; null se non si può scegliere. */
    fun cracked(e: Entry): Boolean? = if (e.key in GLASS.values) true else if (e.key in GLASS) false else null

    /** La stessa watchface con l'altro vetro. */
    fun glass(e: Entry, cracked: Boolean): Entry {
        val (normal, broken) = GLASS.entries.firstOrNull { e.key == it.key || e.key == it.value } ?: return e
        return ALL.first { it.key == if (cracked) broken else normal }
    }

    private const val FIRST = 167_990_000

    private fun entry(label: String, version: Int, id: Int, vararg old: Int) =
        Entry("walkly-" + label.lowercase().replace(' ', '-'), "Walkly $label $version", label, "${FIRST + id}", old.map { "${FIRST + it}" }.toSet())

    fun read(c: Context, e: Entry): ByteArray = open(c, e.asset + ".face")

    private fun open(c: Context, name: String) = c.assets.open(name).use { it.readBytes() }

    /** Ogni file aperto occupa più di un megabyte. */
    private val few = Semaphore(4)

    suspend fun preview(c: Context, e: Entry): Bitmap? = few.withPermit {
        withContext(Dispatchers.IO) { FaceFile.read(read(c, e)).face?.let { f -> f.preview?.let { Bitmap.createBitmap(it, f.width, f.height, Bitmap.Config.ARGB_8888) } } }
    }

    /** Le icone della watchface [id]; null se non è una di queste. Le ricava tools/watchfaces/icons_mask.py; quelle dell'always-on sempre_app.py. */
    fun icons(c: Context, id: String): FaceIcons? {
        val e = ALL.firstOrNull { it.id == id } ?: return null
        // Un nome per riga; quelle con # sono numeri di immagini dell'always-on.
        val (always, files) = String(open(c, e.asset + ".txt")).lines().filter { it.isNotEmpty() }.partition { it.startsWith("#") }
        return FaceIcons(files.map { "lua/$it" }.toSet(), always.map { it.drop(1).toInt() }.toSet(), mask(c, e.asset + ".bg.png"), mask(c, e.asset + ".view.png"), pixels(c, e.asset + ".always.webp"), mask(c, e.asset + ".always.png"))
    }

    /** Quanto ogni punto è icona, da 0 a 255; null se non ce ne sono. */
    private fun mask(c: Context, name: String): IntArray? = pixels(c, name)?.also { for (i in it.indices) it[i] = Color.blue(it[i]) }

    private fun pixels(c: Context, name: String): IntArray? = try {
        val b = open(c, name).let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
    } catch (e: FileNotFoundException) {
        null
    }
}
