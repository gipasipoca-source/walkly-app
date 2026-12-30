package it.valori.walkly.watch

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import it.valori.walkly.Lang
import it.valori.walkly.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Il meteo nella forma che serve all'orologio. Temperature in °C, orari in secondi. */
class WatchWeather(
    val place: String, val at: Long, val offset: Int,
    val temperature: Int, val condition: Int, val humidity: Int?, val windKmh: Double?, val windFrom: Int?, val uv: Int?, val pressure: Double?,
    val air: Air, val days: List<DayForecast>, val hours: List<HourForecast>,
    /** Cosa ha osservato la stazione più vicina; null se non c'è, e [check] dice perché. */
    val seen: Stations.Seen? = null, val check: Check = Check.SKIPPED,
) {
    /** SKIPPED: con l'app chiusa e senza pioggia prevista la stazione non si guarda. */
    enum class Check { OK, NONE, FAILED, SKIPPED }

    class DayForecast(val condition: Int, val min: Int, val max: Int, val sunrise: Long?, val sunset: Long?, val air: Air)
    class HourForecast(val condition: Int, val temperature: Int, val windKmh: Double?, val windFrom: Int?, val air: Air)

    /** Qualità dell'aria, indice americano da 0 a 500; null = non arrivata. [text] è il giudizio, nella lingua di Walkly. */
    class Air(val index: Int?, val text: String)
}

/** Un luogo trovato cercando una città. */
class Place(val name: String, val detail: String, val latitude: Double, val longitude: Double)

/**
 * Meteo da Open-Meteo.com: nessun account. È l'unica parte di Walkly che usa Internet e parte solo se la si attiva.
 * Manda le coordinate del luogo, oppure il nome della città cercata. Nient'altro.
 * È una stima: per la pioggia di adesso si guarda anche la stazione più vicina, vedi [Stations].
 */
object Weather {
    enum class Mode { OFF, CITY, NEAR }

    data class State(
        val mode: Mode, val place: String?, val weather: WatchWeather?, val loading: Boolean = false, val failed: Boolean = false,
        /** Quando è stata letta la posizione usata; 0 = mai o città scelta. */
        val locatedAt: Long = 0L,
    )

    private const val HOUR = 3_600_000L

    /** Con l'app aperta. */
    internal const val OPEN = HOUR / 3
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val busy = Mutex()
    private val mutable = MutableStateFlow(State(Mode.OFF, null, null))
    val state: StateFlow<State> = mutable.asStateFlow()

    private fun prefs(c: Context) = c.getSharedPreferences("weather", Context.MODE_PRIVATE)

    fun mode(c: Context): Mode = try {
        Mode.valueOf(prefs(c).getString("mode", null) ?: "OFF")
    } catch (e: IllegalArgumentException) {
        Mode.OFF
    }

    /** Rilegge le scelte e l'ultima previsione salvata. */
    fun load(c: Context) {
        val mode = mode(c)
        mutable.value = State(mode, prefs(c).getString("place", null), if (mode == Mode.OFF) null else saved(c), state.value.loading, state.value.failed, prefs(c).getLong("located", 0L))
    }

    /** Cambiando modo si cancellano luogo e previsioni di prima. */
    fun setMode(c: Context, mode: Mode) {
        prefs(c).edit().clear().putString("mode", mode.name).apply()
        mutable.value = State(mode, null, null)
        if (mode == Mode.NEAR) refresh(c, force = true)
    }

    fun setCity(c: Context, p: Place) {
        prefs(c).edit().clear().putString("mode", Mode.CITY.name).putString("place", p.name)
            .putString("at", coordinates(p.latitude, p.longitude, 2)).apply()
        load(c)
        refresh(c, force = true)
    }

    /** Scarica le previsioni se quelle salvate hanno più di un'ora, o di 20 minuti con Walkly aperta, poi le manda all'orologio. */
    fun refresh(c: Context, force: Boolean = false) {
        val app = c.applicationContext
        if (mode(app) != Mode.OFF) scope.launch { update(app, force) }
    }

    suspend fun update(c: Context, force: Boolean = false) = busy.withLock {
        val mode = mode(c)
        if (mode == Mode.OFF) return@withLock
        if (mode == Mode.NEAR) name(c)
        // La posizione si legge solo con Walkly aperta; in background vale l'ultima. Dopo uno spostamento la previsione si rifà subito.
        val moved = mode == Mode.NEAR && WatchLink.visible && (force || System.currentTimeMillis() - prefs(c).getLong("located", 0L) > HOUR / 4) && relocate(c)
        if (!force && !moved && System.currentTimeMillis() - prefs(c).getLong("read", 0L) < (if (WatchLink.visible) OPEN else HOUR)) return@withLock send(c)
        mutable.value = state.value.copy(loading = true, failed = false)
        val ok = try {
            val at = prefs(c).getString("at", null)
            if (at == null) false else {
                val text = withStation(withAir(get(FORECAST + at), try {
                    get(AIR + at)
                } catch (e: java.io.IOException) {
                    null
                }), at, WatchLink.visible || saved(c)?.seen?.condition != null)
                parse(text, "", 0L)
                // Nel frattempo la scelta può essere cambiata: la risposta vecchia si butta.
                if (mode(c) == mode && prefs(c).getString("at", null) == at) {
                    prefs(c).edit().putString("forecast", text).putLong("read", System.currentTimeMillis()).apply()
                }
                true
            }
        } catch (e: Exception) {
            false
        }
        load(c)
        mutable.value = state.value.copy(loading = false, failed = !ok)
        if (ok) send(c)
    }

    /** Dà un nome alla posizione usata, se non l'ha già. */
    private fun name(c: Context) {
        val p = prefs(c)
        if (p.getBoolean("named", false)) return
        val spot = p.getString("spot", null) ?: return
        val (latitude, longitude) = spot.split(' ').mapNotNull { it.toDoubleOrNull() }.takeIf { it.size == 2 } ?: return
        val found = Places.near(c, latitude, longitude) ?: Lang.s(c, R.string.weather_here)
        // Nel frattempo si può essere scelto altro.
        if (mode(c) != Mode.NEAR || p.getString("spot", null) != spot) return
        p.edit().putString("place", found).putBoolean("named", true).apply()
        load(c)
    }

    /** Rilegge la posizione; vero se è la prima o se ci si è spostati di almeno 2 km. */
    private suspend fun relocate(c: Context): Boolean {
        val here = try {
            locate(c)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            null
        } ?: return false
        // Nel frattempo si può essere scelto altro.
        if (mode(c) != Mode.NEAR) return false
        val p = prefs(c)
        val before = p.getString("spot", null)?.split(' ')?.mapNotNull { it.toDoubleOrNull() }?.takeIf { it.size == 2 }
        val distance = FloatArray(1)
        if (before != null) Location.distanceBetween(before[0], before[1], here.latitude, here.longitude, distance)
        val moved = before == null || distance[0] >= 2_000
        val edit = p.edit().putLong("located", here.time)
        if (moved) edit.putString("spot", "${here.latitude} ${here.longitude}")
            .putString("at", coordinates(here.latitude, here.longitude, 4)).remove("named")
        edit.apply()
        if (moved) name(c)
        return moved
    }

    /** Manda all'orologio l'ultima previsione, se ha meno di 6 ore. */
    fun send(c: Context) {
        val w = saved(c) ?: return
        if (System.currentTimeMillis() - w.at * 1000 < 6 * HOUR) WatchLink.weather(w)
    }

    private fun saved(c: Context): WatchWeather? {
        val p = prefs(c)
        return try {
            parse(p.getString("forecast", null) ?: return null, p.getString("place", null) ?: return null, p.getLong("read", 0L) / 1000) { Lang.s(c, airLevel(it)) }
        } catch (e: Exception) {
            null
        }
    }

    /** Lancia un'eccezione se la rete manca: da usare fuori dal thread principale. */
    fun search(c: Context, city: String): List<Place> {
        val text = get(SEARCH + URLEncoder.encode(city.trim(), "UTF-8") + "&language=" + Lang.get(c))
        return places(text)
    }

    internal fun places(text: String): List<Place> {
        val found = JSONObject(text).optJSONArray("results") ?: return emptyList()
        return (0 until found.length()).map { found.getJSONObject(it) }.map { o ->
            Place(
                o.getString("name"), listOf(o.optString("admin1"), o.optString("country")).filter { it.isNotEmpty() }.joinToString(", "),
                o.getDouble("latitude"), o.getDouble("longitude"),
            )
        }
    }

    private const val SEARCH = "https://geocoding-api.open-meteo.com/v1/search?count=6&name="
    private const val FORECAST = "https://api.open-meteo.com/v1/forecast?timezone=auto&timeformat=unixtime&forecast_days=7&forecast_hours=24" +
        "&current=temperature_2m,relative_humidity_2m,weather_code,precipitation,visibility,wind_speed_10m,wind_direction_10m,pressure_msl,uv_index" +
        "&hourly=temperature_2m,weather_code,precipitation,visibility,wind_speed_10m,wind_direction_10m" +
        "&daily=weather_code,precipitation_sum,temperature_2m_max,temperature_2m_min,sunrise,sunset"

    private const val AIR = "https://air-quality-api.open-meteo.com/v1/air-quality?timezone=auto&timeformat=unixtime&forecast_days=5" +
        "&current=us_aqi&hourly=us_aqi"

    /** Le due risposte in una sola, da salvare insieme. Senza la qualità dell'aria le previsioni valgono lo stesso. */
    internal fun withAir(forecast: String, air: String?): String {
        val extra = try {
            air?.let { JSONObject(it) }
        } catch (e: org.json.JSONException) {
            null
        } ?: return forecast
        return JSONObject(forecast).put("air", extra).toString()
    }

    /** Aggiunge cosa osserva la stazione vicina. Se la stima è asciutta e non è chiesto ([always]), non si scarica niente. */
    private fun withStation(text: String, at: String, always: Boolean): String {
        val o = JSONObject(text)
        if (!always && !wet(estimate(o.getJSONObject("current")))) return text
        val spot = Regex("=(-?[0-9.]+)").findAll(at).map { it.groupValues[1].toDouble() }.toList()
        val station = try {
            Stations.near(spot[0], spot[1])?.json() ?: JSONObject()
        } catch (e: java.io.IOException) {
            JSONObject().put("failed", true)
        }
        return o.put("station", station).toString()
    }

    /** Le fasce dell'indice americano della qualità dell'aria. */
    private fun airLevel(index: Int?): Int = when {
        index == null -> R.string.nd
        index <= 50 -> R.string.air_good
        index <= 100 -> R.string.air_moderate
        index <= 150 -> R.string.air_sensitive
        index <= 200 -> R.string.air_unhealthy
        index <= 300 -> R.string.air_very_unhealthy
        else -> R.string.air_hazardous
    }

    /** Quattro decimali sono circa 10 metri: la posizione precisa. */
    internal fun coordinates(latitude: Double, longitude: Double, decimals: Int): String =
        String.format(Locale.ROOT, "&latitude=%.${decimals}f&longitude=%.${decimals}f", latitude, longitude)

    private fun get(url: String): String {
        val http = URL(url).openConnection() as HttpURLConnection
        try {
            http.connectTimeout = 15_000
            http.readTimeout = 15_000
            // Senza questo Android manderebbe da solo modello del telefono e versione.
            http.setRequestProperty("User-Agent", "Walkly")
            if (http.responseCode != 200) throw java.io.IOException("HTTP " + http.responseCode)
            return http.inputStream.bufferedReader().use { it.readText() }
        } finally {
            http.disconnect()
        }
    }

    internal fun parse(text: String, place: String, at: Long, airText: (Int?) -> String = { "" }): WatchWeather {
        val o = JSONObject(text)
        fun JSONObject.number(key: String): Double? = if (isNull(key)) null else getDouble(key)
        val now = o.getJSONObject("current")
        val daily = o.getJSONObject("daily")
        val hourly = o.getJSONObject("hourly")
        fun JSONObject.list(key: String, i: Int): Double? = getJSONArray(key).let { if (i >= it.length() || it.isNull(i)) null else it.getDouble(i) }
        val quality = o.optJSONObject("air")
        val airHours = quality?.optJSONObject("hourly")?.let { h ->
            val times = h.getJSONArray("time")
            (0 until times.length()).mapNotNull { i -> h.list("us_aqi", i)?.let { times.getLong(i) to it.roundToInt() } }.toMap()
        }.orEmpty()
        fun air(index: Int?) = WatchWeather.Air(index, airText(index))
        val station = o.optJSONObject("station")
        val seen = station?.takeIf { it.has("id") }?.let { Stations.Seen.of(it) }
        val dayStarts = daily.getJSONArray("time")
        val hourStarts = hourly.getJSONArray("time")
        return WatchWeather(
            place, at, o.optInt("utc_offset_seconds"),
            now.getDouble("temperature_2m").roundToInt(), decide(estimate(now), now.number("visibility"), seen), now.number("relative_humidity_2m")?.roundToInt(),
            now.number("wind_speed_10m"), now.number("wind_direction_10m")?.roundToInt(), now.number("uv_index")?.roundToInt(), now.number("pressure_msl"),
            air(quality?.optJSONObject("current")?.number("us_aqi")?.roundToInt()),
            (0 until dayStarts.length()).mapNotNull { i ->
                WatchWeather.DayForecast(
                    fallen(
                        condition(daily.list("weather_code", i)?.toInt() ?: return@mapNotNull null),
                        if (daily.has("precipitation_sum")) daily.list("precipitation_sum", i) else null, null,
                    ),
                    daily.list("temperature_2m_min", i)?.roundToInt() ?: return@mapNotNull null,
                    daily.list("temperature_2m_max", i)?.roundToInt() ?: return@mapNotNull null,
                    daily.list("sunrise", i)?.toLong()?.takeIf { it > 0 }, daily.list("sunset", i)?.toLong()?.takeIf { it > 0 },
                    // Per un giorno intero vale l'ora peggiore.
                    air(dayStarts.getLong(i).let { from -> airHours.filterKeys { it >= from && it < from + 86_400 }.values.maxOrNull() }),
                )
            },
            (0 until hourStarts.length()).mapNotNull { i ->
                WatchWeather.HourForecast(
                    fallen(
                        condition(hourly.list("weather_code", i)?.toInt() ?: return@mapNotNull null),
                        // Per la pioggia anche il codice, come la quantità, vale per l'ora che finisce lì.
                        if (hourly.has("precipitation")) hourly.list("precipitation", i) else null,
                        if (hourly.has("visibility")) hourly.list("visibility", i) else null,
                    ),
                    hourly.list("temperature_2m", i)?.roundToInt() ?: return@mapNotNull null,
                    hourly.list("wind_speed_10m", i), hourly.list("wind_direction_10m", i)?.roundToInt(),
                    air(airHours[hourStarts.getLong(i)]),
                )
            },
            seen,
            when {
                station == null -> WatchWeather.Check.SKIPPED
                seen != null -> WatchWeather.Check.OK
                station.optBoolean("failed") -> WatchWeather.Check.FAILED
                else -> WatchWeather.Check.NONE
            },
        )
    }

    /** Pioggia, neve, temporale o grandine, nei codici dell'orologio. */
    internal fun wet(condition: Int): Boolean = condition in 3..16 || condition == 19

    private fun snow(condition: Int) = condition in 13..16

    private fun storm(condition: Int) = condition == 4 || condition == 5

    /** Senza acqua resta la nebbia, se si vede a meno di un chilometro, o il cielo coperto. */
    private fun dry(visibility: Double?) = if (visibility != null && visibility < 1_000) 18 else 2

    /**
     * Il codice da solo può dire "pioggia" con 0 mm caduti (succede con la nebbia fitta): conta quanta acqua cade, in mm all'ora.
     * Se la quantità non è arrivata vale il codice.
     */
    internal fun fallen(condition: Int, mm: Double?, visibility: Double?): Int =
        if (!wet(condition) || mm == null || mm >= (if (snow(condition)) 0.05 else 0.15)) condition else dry(visibility)

    private fun estimate(now: JSONObject): Int {
        val mm = now.optDouble("precipitation").takeUnless { it.isNaN() }?.let { it * 3600 / now.optDouble("interval", 3600.0).coerceAtLeast(60.0) }
        return fallen(condition(now.getInt("weather_code")), mm, now.optDouble("visibility").takeUnless { it.isNaN() })
    }

    /** Per la pioggia di adesso serve la conferma della stazione, se c'è; entro 15 km basta lei. */
    internal fun decide(estimate: Int, visibility: Double?, seen: Stations.Seen?): Int {
        if (seen == null) return estimate
        val falls = seen.condition ?: return if (wet(estimate)) dry(visibility) else estimate
        return when {
            !wet(estimate) -> if (seen.km <= 15) falls else estimate
            snow(estimate) == snow(falls) && storm(estimate) == storm(falls) -> estimate
            else -> falls
        }
    }

    /** Dal codice internazionale WMO al disegno dell'orologio. Solo valori fra 0 e 33: altri possono bloccarlo. */
    internal fun condition(wmo: Int): Int = when (wmo) {
        0 -> 0 // sereno
        1, 2 -> 1 // poco nuvoloso
        3 -> 2 // coperto
        45, 48 -> 18 // nebbia
        51, 53, 55, 61 -> 7 // pioggia leggera
        56, 57, 66, 67 -> 19 // pioggia che gela
        63 -> 8 // pioggia
        65, 82 -> 9 // pioggia forte
        71, 77 -> 14 // neve leggera
        73 -> 15 // neve
        75, 86 -> 16 // neve forte
        80, 81 -> 3 // rovesci
        85 -> 13 // rovesci di neve
        95 -> 4 // temporale
        96, 99 -> 5 // grandine
        else -> throw IllegalArgumentException("meteo $wmo")
    }

    /** Forza del vento, scala Beaufort. */
    internal fun beaufort(kmh: Double): Int = listOf(1.0, 6.0, 12.0, 20.0, 29.0, 39.0, 50.0, 62.0, 75.0, 89.0, 103.0, 118.0).count { kmh >= it }

    internal fun code(place: String): String = "accu:" + abs(place.hashCode() % 1_000_000)

    fun canLocate(c: Context) = c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun precise(c: Context) = c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** La posizione, precisa se Android lo consente: quella già nota se ha meno di dieci minuti, altrimenti una nuova, per al massimo 20 secondi. */
    @SuppressLint("MissingPermission")
    private suspend fun locate(c: Context): Location? {
        if (!canLocate(c)) return null
        val manager = c.getSystemService(LocationManager::class.java)
        val known = manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.time }
        if (known != null && System.currentTimeMillis() - known.time < HOUR / 6) return known
        if (Build.VERSION.SDK_INT < 30) return known
        val source = listOfNotNull(
            LocationManager.FUSED_PROVIDER.takeIf { Build.VERSION.SDK_INT >= 31 }, LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER.takeIf { precise(c) },
        ).firstOrNull { manager.isProviderEnabled(it) } ?: return known
        val stop = CancellationSignal()
        return kotlinx.coroutines.withTimeoutOrNull(20_000) {
            kotlinx.coroutines.suspendCancellableCoroutine<Location?> { waiting ->
                waiting.invokeOnCancellation { stop.cancel() }
                manager.getCurrentLocation(source, stop, c.mainExecutor) { if (waiting.isActive) waiting.resumeWith(Result.success(it)) }
            }
        } ?: known
    }
}
