package it.valori.walkly.update

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONException
import org.json.JSONObject

/** L'ultima release. [apk] è null se non c'è un solo APK di questo progetto. */
class Release(val version: String, val page: String, val apk: String?, val size: Long, val notes: String)

/** Perché un aggiornamento non è riuscito. */
enum class Problem { NETWORK, SPACE, RATE, MISSING, CORRUPT, OLD, SIGNATURE, OTHER }

class UpdateException(val problem: Problem, message: String) : Exception(message)

/** Le due richieste a GitHub: qual è l'ultima release e il suo APK. Non mandano niente del telefono, nemmeno la versione dell'app. */
object GitHub {
    private const val TIMEOUT = 10_000
    private const val MAX_JSON = 1 shl 20
    private const val MAX_APK = 200L shl 20
    private const val SPARE = 8L shl 20

    /** Sostituita nelle prove. */
    internal var connect: (String) -> HttpURLConnection = { URL(it).openConnection() as HttpURLConnection }

    @Throws(IOException::class, JSONException::class)
    fun latest(): Release {
        val body = try {
            text(UpdateRules.API)
        } catch (e: HttpException) {
            throw e
        } catch (e: IOException) {
            // La rete può mancare per un attimo: una sola altra prova.
            text(UpdateRules.API)
        }
        val o = JSONObject(body)
        val version = UpdateRules.clean(o.optString("tag_name")) ?: throw IOException("tag")
        val assets = o.optJSONArray("assets")
        val apks = (0 until (assets?.length() ?: 0)).mapNotNull { assets?.optJSONObject(it) }.filter { UpdateRules.isApk(it.optString("browser_download_url")) }
        val apk = apks.singleOrNull()
        return Release(
            version, o.optString("html_url").takeIf(UpdateRules::isPage) ?: UpdateRules.PAGE,
            apk?.optString("browser_download_url"), apk?.optLong("size") ?: 0L, if (o.isNull("body")) "" else o.optString("body").take(20_000),
        )
    }

    /** GitHub ha risposto, ma con un errore. */
    class HttpException(val code: Int) : IOException("HTTP $code")

    private fun open(url: String, accept: String): HttpURLConnection = connect(url).apply {
        connectTimeout = TIMEOUT
        readTimeout = TIMEOUT
        useCaches = false
        instanceFollowRedirects = false
        setRequestProperty("User-Agent", "Walkly")
        setRequestProperty("Accept", accept)
    }

    private fun text(url: String): String {
        val http = open(url, "application/vnd.github+json")
        try {
            if (http.responseCode != 200) throw HttpException(http.responseCode)
            val out = ByteArrayOutputStream()
            http.inputStream.use { from ->
                val buffer = ByteArray(8192)
                while (true) {
                    val n = from.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > MAX_JSON) throw IOException("size")
                }
            }
            return out.toString("UTF-8")
        } finally {
            http.disconnect()
        }
    }

    /** Scarica l'APK in [dest]. Un file a metà non resta mai: si scrive accanto e si rinomina alla fine. [progress] può fermare tutto lanciando. */
    @Throws(UpdateException::class)
    fun download(url: String, dest: File, expected: Long, progress: (Int) -> Unit) {
        val part = File(dest.path + ".part")
        try {
            var at = url
            var http: HttpURLConnection
            var hops = 0
            while (true) {
                if (hops > 5 || !UpdateRules.isStep(at, hops == 0)) throw UpdateException(Problem.OTHER, "address")
                http = open(at, "application/octet-stream")
                // Senza compressione la lunghezza dichiarata è quella vera.
                http.setRequestProperty("Accept-Encoding", "identity")
                val code = http.responseCode
                if (code == 200) break
                val to = http.getHeaderField("Location")
                http.disconnect()
                at = when (code) {
                    301, 302, 303, 307, 308 -> URL(URL(at), to ?: throw UpdateException(Problem.OTHER, "address")).toString()
                    403, 429 -> throw UpdateException(Problem.RATE, "HTTP $code")
                    404, 410 -> throw UpdateException(Problem.MISSING, "HTTP $code")
                    else -> throw UpdateException(if (code >= 500) Problem.NETWORK else Problem.OTHER, "HTTP $code")
                }
                hops++
            }
            try {
                val length = http.contentLengthLong.takeIf { it > 0 } ?: expected
                if (length > MAX_APK || expected > 0 && length != expected) throw UpdateException(Problem.CORRUPT, "size")
                if (length + SPARE > (part.parentFile?.usableSpace ?: Long.MAX_VALUE)) throw UpdateException(Problem.SPACE, "space")
                var done = 0L
                http.inputStream.use { from ->
                    part.outputStream().use { to ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            val n = from.read(buffer)
                            if (n < 0) break
                            to.write(buffer, 0, n)
                            done += n
                            if (done > MAX_APK) throw UpdateException(Problem.CORRUPT, "size")
                            progress(if (length > 0) (done * 100 / length).toInt().coerceAtMost(100) else 0)
                        }
                    }
                }
                if (done == 0L) throw UpdateException(Problem.CORRUPT, "empty")
                if (length > 0 && done != length) throw UpdateException(Problem.NETWORK, "cut")
                dest.delete()
                if (!part.renameTo(dest)) throw UpdateException(Problem.OTHER, "rename")
            } finally {
                http.disconnect()
            }
        } catch (e: IOException) {
            val full = e.message.orEmpty().let { "ENOSPC" in it || "No space" in it }
            throw UpdateException(if (full) Problem.SPACE else Problem.NETWORK, e.javaClass.simpleName)
        } finally {
            part.delete()
        }
    }
}
