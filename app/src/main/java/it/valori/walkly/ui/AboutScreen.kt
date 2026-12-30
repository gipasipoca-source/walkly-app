package it.valori.walkly.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import it.valori.walkly.BuildConfig
import it.valori.walkly.R

/** Versione, licenza, crediti e privacy. */
@Composable
fun AboutScreen(log: List<String>, onLink: (String) -> Unit) {
    ListCard {
        ListRow(str(R.string.about_version), BuildConfig.VERSION_NAME, true)
        ListRow(str(R.string.about_license), "AGPL-3.0 ›") { onLink("https://www.gnu.org/licenses/agpl-3.0.html") }
        ListRow(str(R.string.about_source), "GitHub ›") { onLink(BuildConfig.SOURCE) }
    }
    PadCard {
        Note(str(R.string.about_unofficial), Modifier.padding(bottom = 8.dp))
        Note(str(R.string.about_warranty))
    }

    Heading(str(R.string.about_credits))
    ListCard {
        ListRow("Gadgetbridge", "AGPL-3.0 ›", true) { onLink("https://codeberg.org/Freeyourgadget/Gadgetbridge") }
        ListRow("Open-Meteo", "CC BY 4.0 ›") { onLink("https://open-meteo.com/en/licence") }
        ListRow("METAR", "aviationweather.gov ›") { onLink("https://aviationweather.gov") }
        ListRow("GeoNames", "CC BY 4.0 ›") { onLink("https://www.geonames.org") }
        ListRow(str(R.string.about_faces), "MIT ›") { onLink("https://github.com/hassan-xsf/watchfaces") }
        ListRow("Tokens Extractor", "MIT ›") { onLink("https://github.com/PiotrMachowski/Xiaomi-cloud-tokens-extractor") }
        ListRow("OpenStreetMap", "ODbL ›") { onLink("https://www.openstreetmap.org/copyright") }
    }
    PadCard { Note(str(R.string.about_gadgetbridge)) }

    Heading(str(R.string.privacy_title))
    PadCard { Note(str(R.string.privacy_text)) }

    // Il registro del collegamento non si vede: si copia da qui quando qualcosa non va.
    val c = LocalText.current
    Heading(str(R.string.log_heading))
    PadCard {
        Note(str(if (log.isEmpty()) R.string.log_none else R.string.log_note))
        Btn(str(R.string.log_copy), secondary = true, enabled = log.isNotEmpty()) {
            copy(c, "Walkly ${BuildConfig.VERSION_NAME}\n" + log.joinToString("\n"))
        }
    }
}
