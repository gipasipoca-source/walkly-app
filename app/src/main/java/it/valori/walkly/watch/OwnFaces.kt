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

    val ALL = listOf("Tutto", "Cerchi", "Sport", "Lancette", "Cielo", "Parole").mapIndexed { i, name ->
        val old = setOf("${167990101 + i}", "${167990201 + i}")
        if (i == 0) entry(name, "Walkly $name 6", 167990601, old + setOf("167990301", "167990401", "167990501")) else entry(name, "Walkly $name 3", 167990301 + i, old)
    } + listOf("Terminale", "Tabellone", "Retro", "Luna", "Onda", "Romana", "Quarzo", "Resina", "Giornata", "Neon", "Classica", "Pixel", "Scala", "Classica nera").mapIndexed { i, name -> entry(name, "Walkly $name", 167990207 + i) }

    private fun entry(label: String, name: String, id: Int, old: Set<String> = emptySet()) = Entry("walkly-" + label.lowercase().replace(' ', '-'), name, label, "$id", old)

    fun read(c: Context, e: Entry): ByteArray = open(c, e.asset + ".face")

    private fun open(c: Context, name: String) = c.assets.open(name).use { it.readBytes() }

    /** Ogni file aperto occupa più di un megabyte. */
    private val few = Semaphore(4)

    suspend fun preview(c: Context, e: Entry): Bitmap? = few.withPermit {
        withContext(Dispatchers.IO) { FaceFile.read(read(c, e)).face?.let { f -> f.preview?.let { Bitmap.createBitmap(it, f.width, f.height, Bitmap.Config.ARGB_8888) } } }
    }

    /** Le icone della watchface [id]; null se non è una di queste. Le ricava tools/watchfaces/icons_mask.py. */
    fun icons(c: Context, id: String): FaceIcons? {
        val e = ALL.firstOrNull { it.id == id } ?: return null
        // Un nome per riga; quelle con # sono numeri di immagini dell'always-on.
        val (always, files) = String(open(c, e.asset + ".txt")).lines().filter { it.isNotEmpty() }.partition { it.startsWith("#") }
        return FaceIcons(files.map { "lua/$it" }.toSet(), always.map { it.drop(1).toInt() }.toSet(), mask(c, e.asset + ".bg.png"), mask(c, e.asset + ".view.png"))
    }

    /** Quanto ogni punto è icona, da 0 a 255; null se non ce ne sono. */
    private fun mask(c: Context, name: String): IntArray? = try {
        val b = open(c, name).let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }.also { for (i in it.indices) it[i] = Color.blue(it[i]) }
    } catch (e: FileNotFoundException) {
        null
    }
}
