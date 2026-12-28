package it.valori.walkly

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.valori.walkly.ui.PadCard
import it.valori.walkly.ui.T
import it.valori.walkly.ui.WalklyTheme
import it.valori.walkly.ui.colors
import it.valori.walkly.ui.str
import it.valori.walkly.ui.type

/** La pagina che Health Connect mostra per spiegare come Walkly usa i dati. */
class PrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WalklyTheme(Settings.theme(this), Lang.pref(this)) {
                Column(
                    Modifier.fillMaxSize().background(colors.bg).safeDrawingPadding()
                        .verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
                ) {
                    T(str(R.string.privacy_title), type(19.0, FontWeight.Bold), colors.text, Modifier.padding(start = 10.dp, top = 20.dp, bottom = 15.dp))
                    PadCard { T(str(R.string.privacy_text), type(15.0, line = 1.5), colors.label) }
                }
            }
        }
    }
}
