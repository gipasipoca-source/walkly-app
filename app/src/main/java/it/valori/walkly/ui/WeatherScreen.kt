package it.valori.walkly.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import it.valori.walkly.Format
import it.valori.walkly.R
import it.valori.walkly.watch.Place
import it.valori.walkly.watch.WatchWeather
import it.valori.walkly.watch.Weather
import kotlin.math.roundToInt

/** Meteo sull'orologio: spento, città scelta o posizione. */
@Composable
fun WeatherScreen(
    state: Weather.State,
    canLocate: Boolean,
    precise: Boolean,
    /** null = nessuna ricerca fatta. */
    found: List<Place>?,
    searchFailed: Boolean,
    onMode: (Weather.Mode) -> Unit,
    onSearch: (String) -> Unit,
    onPlace: (Place) -> Unit,
    onAsk: () -> Unit,
    onAppInfo: () -> Unit,
    onRefresh: () -> Unit,
    /** La scheda in Passi. */
    shown: Boolean,
    onShown: (Boolean) -> Unit,
) {
    val c = LocalText.current
    PadCard {
        Segments(
            listOf(Weather.Mode.OFF to str(R.string.weather_off), Weather.Mode.CITY to str(R.string.weather_city), Weather.Mode.NEAR to str(R.string.weather_near)),
            state.mode, Modifier.padding(bottom = 14.dp), onMode,
        )
        Note(str(when (state.mode) {
            Weather.Mode.OFF -> R.string.weather_off_note
            Weather.Mode.CITY -> R.string.weather_city_note
            Weather.Mode.NEAR -> R.string.weather_near_note
        }))
        if (state.mode == Weather.Mode.NEAR && !precise) {
            Note(str(if (canLocate) R.string.weather_approximate else R.string.weather_no_location), Modifier.padding(top = 10.dp))
            Btn(str(R.string.weather_allow), onClick = onAsk)
            Btn(str(R.string.notices_app_info), secondary = true, onClick = onAppInfo)
        }
        if (state.mode == Weather.Mode.CITY) {
            var text by remember { mutableStateOf("") }
            val label = str(R.string.weather_search_label)
            BasicTextField(
                text, { text = it },
                Modifier.padding(top = 14.dp).fillMaxWidth().background(colors.track, RoundedCornerShape(20.dp))
                    .padding(horizontal = 18.dp, vertical = 16.dp).semantics { contentDescription = label },
                textStyle = type(15.0).copy(color = colors.text),
                cursorBrush = SolidColor(colors.accent),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { if (text.trim().length > 1) onSearch(text) }),
            )
            Btn(str(R.string.weather_search), enabled = text.trim().length > 1) { onSearch(text) }
            if (searchFailed) Note(str(R.string.weather_failed), Modifier.padding(top = 10.dp))
            else if (found?.isEmpty() == true) Note(str(R.string.weather_none), Modifier.padding(top = 10.dp))
        }
    }

    if (state.mode == Weather.Mode.CITY && !found.isNullOrEmpty()) ListCard {
        found.forEachIndexed { i, p -> ListRow(p.name, p.detail, i == 0) { onPlace(p) } }
    }

    if (state.mode != Weather.Mode.OFF) ListCard { Toggle(str(R.string.weather_in_steps), shown, true, onShown) }

    if (state.mode != Weather.Mode.OFF && (state.place != null || state.failed)) {
        val w = state.weather
        Heading(state.place ?: str(R.string.weather))
        ListCard {
            ListRow(str(R.string.weather_temperature), w?.let { "${it.temperature} °C" } ?: str(R.string.nd), true)
            if (w != null) {
                ListRow(str(R.string.weather_sky), str(sky(w.condition, false).second))
                ListRow(str(R.string.weather_station), w.seen?.let {
                    str(R.string.weather_station_seen, it.id, it.km.roundToInt(), str(it.condition?.let { f -> sky(f, false).second } ?: R.string.weather_dry), Format.stamp(c, it.at * 1000))
                } ?: str(when (w.check) {
                    WatchWeather.Check.FAILED -> R.string.weather_station_failed
                    WatchWeather.Check.SKIPPED -> R.string.weather_station_skipped
                    else -> R.string.weather_station_none
                }))
            }
            ListRow(str(R.string.weather_range), w?.days?.firstOrNull()?.let { "${it.min} / ${it.max} °C" } ?: str(R.string.nd))
            if (state.mode == Weather.Mode.NEAR) ListRow(str(R.string.weather_located), Format.stamp(c, state.locatedAt))
            ListRow(str(R.string.weather_updated), if (state.loading) str(R.string.reading) else Format.stamp(c, (w?.at ?: 0L) * 1000))
        }
        PadCard {
            if (state.failed) T(str(R.string.weather_failed), type(13.0, FontWeight.SemiBold, line = 1.5), colors.low, Modifier.padding(bottom = 8.dp))
            Note(str(R.string.weather_credit))
            Btn(str(R.string.weather_send), secondary = true, enabled = !state.loading, onClick = onRefresh)
        }
    }
}
