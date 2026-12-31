package it.valori.walkly.watch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import it.valori.walkly.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.Inflater

/**
 * La galleria: le watchface di Hassan Shakil (https://github.com/hassan-xsf/watchfaces, licenza MIT) per il Redmi Watch 6.
 * L'elenco è dentro Walkly (tools/faces.py); anteprime e file arrivano da GitHub solo quando si aprono.
 */
object FaceGallery {
    enum class Group { SCENIC, RETRO, MODERN, GAMING, FITNESS }

    class Entry(val key: String, val name: String, val group: Group, internal val start: Long, internal val packed: Int, val size: Int, internal val sha: String, /** Il codice con cui sta sull'orologio. */ val id: String,
        /** Il file dentro Walkly; null = si scarica. */ internal val asset: String? = null, /** I codici delle versioni di prima. */ internal val old: Set<String> = emptySet(),
        /** Il nome corto, sotto l'anteprima. */ val label: String = name)

    /** Una versione precisa: se le anteprime cambiano, qui restano quelle dei file elencati. */
    private const val PREVIEWS = "https://raw.githubusercontent.com/hassan-xsf/watchfaces/3ee1866d2466e010dc9af8e80009a260f70ba35b/faces/"
    private const val FILES = "https://github.com/hassan-xsf/watchfaces/releases/download/v1.0.0/watchfaces_redmiwatch6.zip"

    fun list(c: Context): List<Entry> = c.assets.open("faces.tsv").bufferedReader().useLines { it.map(::entry).toList() }

    private fun entry(line: String): Entry {
        val f = line.split('\t')
        return Entry(f[0], f[1], Group.valueOf(f[2].uppercase()), f[3].toLong(), f[4].toInt(), f[5].toInt(), f[6], f[7])
    }

    /** Le watchface disegnate per Walkly: sono già dentro l'app. I sorgenti sono in tools/watchfaces. */
    val OWN = listOf("Tutto", "Cerchi", "Sport", "Lancette", "Cielo", "Parole").mapIndexed { i, name ->
        own(name, "Walkly $name 3", 167990301 + i, setOf("${167990101 + i}", "${167990201 + i}"))
    } + listOf("Terminale", "Tabellone", "Retro", "Luna", "Onda", "Romana").mapIndexed { i, name -> own(name, "Walkly $name", 167990207 + i) }

    private fun own(label: String, name: String, id: Int, old: Set<String> = emptySet()) =
        Entry("walkly-" + label.lowercase(), name, Group.MODERN, 0, 0, 0, "", "$id", "watchfaces/${label.lowercase()}.face", old, label)

    private fun own(c: Context, asset: String) = c.assets.open(asset).use { it.readBytes() }

    private val few = Semaphore(4)

    /** L'anteprima, dal telefono se c'è già. null senza rete. */
    suspend fun preview(c: Context, e: Entry): Bitmap? = few.withPermit {
        withContext(Dispatchers.IO) {
            if (e.asset != null) return@withContext FaceFile.read(own(c, e.asset)).face?.let { f -> f.preview?.let { Bitmap.createBitmap(it, f.width, f.height, Bitmap.Config.ARGB_8888) } }
            val file = File(File(c.cacheDir, "faces").apply { mkdirs() }, e.key + ".png")
            try {
                if (!file.isFile) {
                    val draft = File(file.path + ".tmp")
                    open(PREVIEWS + e.key + "/preview.png", null) { http -> http.inputStream.use { from -> draft.outputStream().use { from.copyTo(it) } } }
                    draft.renameTo(file)
                }
                BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }).also { if (it == null) file.delete() }
            } catch (x: IOException) {
                null
            }
        }
    }

    /** Il file da installare. Si scarica solo il suo pezzo dell'archivio; IOException se non arriva o se non è quello previsto. */
    suspend fun download(c: Context, e: Entry, onPercent: (Int) -> Unit): ByteArray = withContext(Dispatchers.IO) {
        if (e.asset != null) return@withContext own(c, e.asset)
        val packed = ByteArray(e.packed)
        open(FILES, "bytes=${e.start}-${e.start + e.packed - 1}") { http ->
            http.inputStream.use { from ->
                var at = 0
                while (at < packed.size) {
                    ensureActive()
                    val n = from.read(packed, at, minOf(32 * 1024, packed.size - at))
                    if (n < 0) throw IOException("cut")
                    at += n
                    onPercent((at * 100L / packed.size).toInt())
                }
            }
        }
        unpack(packed, e)
    }

    internal fun unpack(packed: ByteArray, e: Entry): ByteArray {
        val out = ByteArray(e.size)
        val inflater = Inflater(true)
        try {
            inflater.setInput(packed)
            var at = 0
            while (at < out.size) {
                val n = inflater.inflate(out, at, out.size - at)
                if (n == 0) throw IOException("short")
                at += n
            }
        } catch (x: java.util.zip.DataFormatException) {
            throw IOException(x)
        } finally {
            inflater.end()
        }
        val sha = MessageDigest.getInstance("SHA-256").digest(out).joinToString("") { "%02x".format(it) }
        if (sha != e.sha) throw IOException("sha")
        return out
    }

    private inline fun <T> open(url: String, range: String?, use: (HttpURLConnection) -> T): T {
        val http = URL(url).openConnection() as HttpURLConnection
        try {
            http.connectTimeout = 15_000
            http.readTimeout = 20_000
            http.setRequestProperty("User-Agent", "Walkly/${BuildConfig.VERSION_NAME} (+${BuildConfig.SOURCE})")
            if (range != null) http.setRequestProperty("Range", range)
            // Senza il pezzo chiesto arriverebbe tutto l'archivio.
            if (http.responseCode != if (range == null) 200 else 206) throw IOException("HTTP " + http.responseCode)
            return use(http)
        } finally {
            http.disconnect()
        }
    }
}
