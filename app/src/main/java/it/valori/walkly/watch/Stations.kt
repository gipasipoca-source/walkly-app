package it.valori.walkly.watch

import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.util.zip.GZIPInputStream
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Cosa osservano le stazioni meteo degli aeroporti (METAR), per non mostrare pioggia quando fuori è asciutto.
 * Si scarica l'elenco di tutto il mondo, circa 260 kB, e la stazione vicina la trova il telefono: così aviationweather.gov
 * non riceve né la posizione né la zona.
 */
object Stations {
    /** [condition]: cosa cade, nei codici dell'orologio; null = niente. [at] in secondi. */
    class Seen(val id: String, val km: Double, val at: Long, val condition: Int?) {
        fun json(): JSONObject = JSONObject().put("id", id).put("km", km).put("at", at).put("condition", condition ?: JSONObject.NULL)

        companion object {
            fun of(o: JSONObject) = Seen(o.getString("id"), o.getDouble("km"), o.getLong("at"), if (o.isNull("condition")) null else o.getInt("condition"))
        }
    }

    private const val ALL = "https://aviationweather.gov/data/cache/metars.cache.csv.gz"
    private const val FAR = 60.0
    private const val OLD = 90 * 60L

    /** Lancia un'eccezione se l'elenco non arriva o non si capisce; null = nessuna stazione utile qui vicino. */
    fun near(latitude: Double, longitude: Double): Seen? {
        val http = URL(ALL).openConnection() as HttpURLConnection
        try {
            http.connectTimeout = 10_000
            http.readTimeout = 15_000
            http.setRequestProperty("User-Agent", "Walkly")
            if (http.responseCode != 200) throw java.io.IOException("HTTP " + http.responseCode)
            return http.inputStream.use { nearest(it, latitude, longitude, System.currentTimeMillis() / 1000) }
        } finally {
            http.disconnect()
        }
    }

    /** La più vicina, entro 60 km e 90 minuti, che sa dire se piove. */
    internal fun nearest(stream: InputStream, latitude: Double, longitude: Double, now: Long): Seen? {
        val start = BufferedInputStream(stream)
        start.mark(2)
        val zipped = start.read() == 0x1f && start.read() == 0x8b
        start.reset()
        var best: Seen? = null
        (if (zipped) GZIPInputStream(start) else start).bufferedReader().useLines { lines ->
            val rows = lines.iterator()
            if (!rows.hasNext()) throw java.io.IOException("vuoto")
            val names = cells(rows.next())
            fun column(name: String) = names.indexOf(name).also { if (it < 0) throw java.io.IOException("manca $name") }
            val raw = column("raw_text")
            val id = column("station_id")
            val time = column("observation_time")
            val lat = column("latitude")
            val lon = column("longitude")
            val off = column("present_weather_sensor_off")
            val falls = column("wx_string")
            for (line in rows) {
                val row = cells(line)
                if (row.size <= falls) continue
                val km = km(latitude, longitude, row[lat].toDoubleOrNull() ?: continue, row[lon].toDoubleOrNull() ?: continue)
                if (km > FAR || best.let { it != null && it.km < km }) continue
                val at = try {
                    Instant.parse(row[time]).epochSecond
                } catch (e: java.time.format.DateTimeParseException) {
                    continue
                }
                if (now - at !in -600..OLD || best.let { it != null && it.km == km && it.at >= at }) continue
                // Le stazioni automatiche senza sensore scrivono "//" al posto del tempo: non vuol dire che è asciutto.
                if (row[off].equals("TRUE", true) || " // " in " ${row[raw]} ") continue
                best = Seen(row[id], km, at, falling(row[falls]))
            }
        }
        return best
    }

    /** Cosa cade secondo un METAR ("-RA BR", "TSRA", "SHSN"), o null. "VC" è nei dintorni, "RE" è appena finito: non contano. */
    internal fun falling(text: String): Int? {
        var found: Int? = null
        for (w in text.trim().uppercase().split(Regex("\\s+"))) {
            if (w.startsWith("VC") || w.startsWith("RE") || !Regex("DZ|RA|SN|SG|PL|GR|GS|UP").containsMatchIn(w)) continue
            val light = w.startsWith("-")
            val heavy = w.startsWith("+")
            val kind = when {
                "TS" in w -> return 4
                "SN" in w || "SG" in w -> if ("SH" in w) 13 else if (light) 14 else if (heavy) 16 else 15
                "FZ" in w -> 19
                "SH" in w -> 3
                heavy -> 9
                light || "RA" !in w -> 7
                else -> 8
            }
            if (found == null || kind in 13..16) found = kind
        }
        return found
    }

    private fun cells(line: String): List<String> {
        val all = ArrayList<String>(45)
        val cell = StringBuilder()
        var quoted = false
        for (ch in line) when {
            ch == '"' -> quoted = !quoted
            ch == ',' && !quoted -> {
                all += cell.toString()
                cell.setLength(0)
            }
            else -> cell.append(ch)
        }
        all += cell.toString()
        return all
    }

    internal fun km(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val a = sin(Math.toRadians(lat2 - lat1) / 2)
        val b = sin(Math.toRadians(lon2 - lon1) / 2)
        return 12_742 * asin(sqrt((a * a + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * b * b).coerceAtMost(1.0)))
    }
}
