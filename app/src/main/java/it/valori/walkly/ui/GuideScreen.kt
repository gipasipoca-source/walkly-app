package it.valori.walkly.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.valori.walkly.R

private const val TERMUX = "https://f-droid.org/packages/com.termux/"
private const val EXTRACTOR = "https://github.com/PiotrMachowski/Xiaomi-cloud-tokens-extractor"

private const val PREPARE =
    "pkg upgrade -y && pkg install -y python python-pillow python-pycryptodomex && pip install requests==2.32.5 colorama==0.4.6"

/** Versione fissa e controllata: se il file scaricato è diverso, il comando si ferma prima di avviarlo. */
private const val RUN =
    "curl -fLo extractor.py https://raw.githubusercontent.com/PiotrMachowski/Xiaomi-cloud-tokens-extractor/" +
        "c4db715dace9806e905153c2977608873e8ab7c9/token_extractor.py && " +
        "echo \"e4eb8220df0f68c945c21cde5dbc5a0a276e7a035857b568d9423788ef192a30  extractor.py\" | sha256sum -c && python extractor.py"

private const val CLEAN = "rm -f extractor.py; exit"

/** La guida per trovare la chiave dell'orologio e collegarlo. */
@Composable
fun GuideScreen(onLink: (String) -> Unit) {
    PadCard { Body(str(R.string.guide_intro)) }
    Step(R.string.guide_before, R.string.guide_before_text)
    Step(R.string.guide_termux, R.string.guide_termux_text) {
        Btn(str(R.string.guide_termux_open), secondary = true) { onLink(TERMUX) }
    }
    Step(R.string.guide_prepare, R.string.guide_prepare_text) { Command(PREPARE) }
    Step(R.string.guide_run, R.string.guide_run_text) {
        Command(RUN)
        Btn(str(R.string.guide_run_source), secondary = true) { onLink(EXTRACTOR) }
    }
    Step(R.string.guide_login, R.string.guide_login_text)
    Step(R.string.guide_key, R.string.guide_key_text)
    Step(R.string.guide_link, R.string.guide_link_text)
    Step(R.string.guide_clean, R.string.guide_clean_text) { Command(CLEAN) }
    Step(R.string.guide_help, R.string.guide_help_text)
}

@Composable
private fun Step(title: Int, text: Int, more: @Composable () -> Unit = {}) = PadCard {
    T(str(title), type(18.0, FontWeight.Bold), colors.text, Modifier.padding(bottom = 10.dp))
    Body(str(text))
    more()
}

@Composable
private fun Body(text: String) = T(text, type(15.0, line = 1.5), colors.label)

/** Un comando da incollare in Termux, con il pulsante per copiarlo. */
@Composable
private fun Command(text: String) {
    val c = LocalText.current
    T(
        text, type(12.5, line = 1.5).copy(fontFamily = FontFamily.Monospace), colors.text,
        Modifier.padding(top = 12.dp).fillMaxWidth().background(colors.track, RoundedCornerShape(20.dp)).padding(16.dp),
    )
    Btn(str(R.string.guide_copy)) { copy(c, text) }
}

internal fun copy(c: Context, text: String) =
    c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Walkly", text))
