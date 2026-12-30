package it.valori.walkly.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.valori.walkly.Format
import it.valori.walkly.R
import it.valori.walkly.watch.WatchWeather
import it.valori.walkly.watch.Weather
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private const val CLOUD = "M7 18.5A4 4 0 0 1 6.6 10.5A5.6 5.6 0 0 1 17.4 9.7A4.4 4.4 0 0 1 17 18.5Z"
private const val HIGH_CLOUD = "M7 14.5A3.7 3.7 0 0 1 6.6 7.1A5.4 5.4 0 0 1 17.2 6.3A4.1 4.1 0 0 1 17 14.5Z"
private const val SUN = "M12 7.8A4.2 4.2 0 1 1 12 16.2A4.2 4.2 0 1 1 12 7.8ZM12 2.4V4M12 20V21.6M2.4 12H4M20 12H21.6M5.2 5.2L6.3 6.3M17.7 17.7L18.8 18.8M18.8 5.2L17.7 6.3M6.3 17.7L5.2 18.8"
private const val MOON = "M20 14.2A8.3 8.3 0 1 1 9.8 4A6.6 6.6 0 0 0 20 14.2Z"
private const val SUN_CLOUD = "M9 19.5A3.3 3.3 0 0 1 8.7 12.9A4.7 4.7 0 0 1 17.8 12.2A3.7 3.7 0 0 1 17.4 19.5ZM5.2 11.8A4 4 0 0 1 11.6 7.2M9 2.6V3.6M2.6 9H3.6M4.5 4.5L5.2 5.2M13.5 4.5L12.8 5.2"
private const val RAIN = HIGH_CLOUD + "M8 18L7.2 20.6M12.4 18L11.6 20.6M16.8 18L16 20.6"
private const val STORM = HIGH_CLOUD + "M12.8 13L10.4 17H13.6L11.4 21"
private const val SNOW = HIGH_CLOUD + "M8 18.4H8.01M12 18.4H12.01M16 18.4H16.01M10 21.2H10.01M14 21.2H14.01"
private const val FOG = HIGH_CLOUD + "M5 18H19M8 21.2H16"

/** Disegno e nome per ogni condizione che Walkly manda all'orologio, vedi [Weather.condition]. */
internal fun sky(condition: Int, night: Boolean): Pair<String, Int> = when (condition) {
    0 -> (if (night) MOON else SUN) to R.string.sky_clear
    1 -> (if (night) CLOUD else SUN_CLOUD) to R.string.sky_partly
    2 -> CLOUD to R.string.sky_cloudy
    3 -> RAIN to R.string.sky_showers
    4 -> STORM to R.string.sky_storm
    5 -> STORM to R.string.sky_hail
    7 -> RAIN to R.string.sky_light_rain
    8 -> RAIN to R.string.sky_rain
    9 -> RAIN to R.string.sky_heavy_rain
    13 -> SNOW to R.string.sky_snow_showers
    14 -> SNOW to R.string.sky_light_snow
    15 -> SNOW to R.string.sky_snow
    16 -> SNOW to R.string.sky_heavy_snow
    18 -> FOG to R.string.sky_fog
    19 -> RAIN to R.string.sky_freezing_rain
    else -> CLOUD to R.string.nd
}

/** Il meteo che vede l'orologio. Come per l'orologio, una previsione di più di 6 ore non vale più. */
@Composable
fun WeatherCard(state: Weather.State, now: Long, wide: Boolean, onOpen: () -> Unit) {
    if (state.mode == Weather.Mode.OFF) return
    val c = LocalText.current
    val saved = state.weather
    val w = saved?.takeIf { now / 1000 - it.at < 6 * 3600 }
    if (!wide) return Tile(
        w?.place ?: str(R.string.weather), w?.let { "${it.temperature}°" } ?: str(R.string.nd),
        when {
            w != null -> str(sky(w.condition, night(w, now)).second) + (range(w, now)?.let { " · $it" } ?: "")
            state.loading -> str(R.string.reading)
            else -> str(R.string.weather_late)
        },
        Modifier.padding(bottom = 12.dp).fillMaxWidth(), w?.let { sky(it.condition, night(it, now)).first },
        onOpen,
    )
    Column(Modifier.press(0.6f, onClick = onOpen)) {
        PadCard {
            if (w == null) {
                T(str(R.string.weather), type(13.0, FontWeight.SemiBold), colors.muted)
                T(str(R.string.nd), type(24.0, FontWeight.Bold), colors.text, Modifier.padding(top = 4.dp))
                Note(if (state.loading) str(R.string.reading) else str(R.string.weather_late), Modifier.padding(top = 2.dp))
                return@PadCard
            }
            val (icon, name) = sky(w.condition, night(w, now))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T(w.place, type(13.0, FontWeight.SemiBold), colors.muted)
                    T("${w.temperature}°", type(34.0, FontWeight.Bold), colors.text, Modifier.padding(top = 2.dp))
                    T(str(name) + (range(w, now)?.let { " · $it" } ?: ""), type(15.0, line = 1.4), colors.label)
                }
                LineIcon(icon, tint(icon), Modifier.size(56.dp))
            }
            Note(details(w) + "Open-Meteo · " + Format.stamp(c, w.at * 1000), Modifier.padding(top = 10.dp))
        }
    }
}

/** Le previsioni di oggi, se la prima giornata è ancora oggi. */
private fun today(w: WatchWeather, now: Long) = w.days.firstOrNull()?.takeIf { day(w.at) == day(now / 1000) }

private fun night(w: WatchWeather, now: Long): Boolean =
    today(w, now)?.let { it.sunrise != null && it.sunset != null && (now / 1000 < it.sunrise || now / 1000 > it.sunset) } == true

private fun range(w: WatchWeather, now: Long): String? = today(w, now)?.let { "${it.min}° / ${it.max}°" }

private fun day(seconds: Long): LocalDate = Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault()).toLocalDate()

@Composable
internal fun tint(icon: String): Color = when (icon) {
    SUN, SUN_CLOUD, STORM -> colors.warm
    RAIN, SNOW -> colors.accent
    else -> colors.muted
}

/** Umidità e aria, solo se sono arrivate. */
@Composable
private fun details(w: WatchWeather): String = listOfNotNull(
    w.humidity?.let { str(R.string.weather_humidity, it) },
    w.air.index?.let { str(R.string.weather_air, w.air.text.lowercase()) },
).joinToString(" · ").let { if (it.isEmpty()) "" else it + "\n" }
