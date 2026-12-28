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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.valori.walkly.R
import it.valori.walkly.watch.KeyFinder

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
fun GuideScreen(
    /** true = Walkly cerca la chiave da sola, false = a mano con Termux. */
    auto: Boolean, onAuto: (Boolean) -> Unit,
    find: KeyFinder.State, onFind: () -> Unit, onStop: () -> Unit, onChoose: (Int) -> Unit,
    onWatch: () -> Unit, onLink: (String) -> Unit,
) {
    PadCard {
        Segments(listOf(true to str(R.string.guide_auto), false to str(R.string.guide_manual)), auto, Modifier.padding(bottom = 14.dp), onAuto)
        Body(str(R.string.guide_intro))
        Body(str(if (auto) R.string.guide_auto_intro else R.string.guide_manual_intro), Modifier.padding(top = 12.dp))
    }
    Step(R.string.guide_before, R.string.guide_before_text)
    if (auto) {
        Step(R.string.guide_enter, R.string.guide_enter_text) { Finder(find, onFind, onStop, onChoose, onWatch, onLink) }
        Step(R.string.guide_back, R.string.guide_back_text)
        Step(R.string.guide_auto_link, R.string.guide_link_text)
        Step(R.string.guide_out, R.string.guide_out_text)
        Step(R.string.guide_help, R.string.guide_auto_help)
        return
    }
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

/** Il pulsante che cerca la chiave, e a che punto è. */
@Composable
private fun Finder(find: KeyFinder.State, onFind: () -> Unit, onStop: () -> Unit, onChoose: (Int) -> Unit, onWatch: () -> Unit, onLink: (String) -> Unit) {
    @Composable
    fun say(text: String, tone: Color) = T(text, type(15.0, FontWeight.SemiBold, line = 1.5), tone, Modifier.padding(top = 14.dp))
    when (find) {
        KeyFinder.State.Idle -> Btn(str(R.string.find_start), onClick = onFind)
        KeyFinder.State.Asking -> say(str(R.string.find_asking), colors.text)
        is KeyFinder.State.Login -> {
            say(str(R.string.find_waiting), colors.text)
            Btn(str(R.string.find_open)) { onLink(find.url) }
            Btn(str(R.string.cancel), secondary = true, onClick = onStop)
        }
        KeyFinder.State.Searching -> say(str(R.string.find_searching), colors.text)
        is KeyFinder.State.Choose -> {
            say(str(R.string.find_choose), colors.text)
            find.names.forEachIndexed { i, name -> Btn(name, secondary = true) { onChoose(i) } }
        }
        KeyFinder.State.Saved -> {
            say(str(R.string.find_saved), colors.ok)
            Btn(str(R.string.find_go), onClick = onWatch)
        }
        is KeyFinder.State.Compared -> say(str(if (find.same) R.string.find_same else R.string.find_other), if (find.same) colors.ok else colors.low)
        is KeyFinder.State.Failed -> {
            say(
                str(
                    when (find.problem) {
                        KeyFinder.Problem.NETWORK -> R.string.find_network
                        KeyFinder.Problem.EXPIRED -> R.string.find_expired
                        KeyFinder.Problem.NOT_FOUND -> R.string.find_nothing
                        KeyFinder.Problem.CHANGED -> R.string.find_changed
                    },
                ),
                colors.low,
            )
            Btn(str(R.string.gallery_again), onClick = onFind)
        }
    }
}

@Composable
private fun Step(title: Int, text: Int, more: @Composable () -> Unit = {}) = PadCard {
    T(str(title), type(18.0, FontWeight.Bold), colors.text, Modifier.padding(bottom = 10.dp))
    Body(str(text))
    more()
}

@Composable
private fun Body(text: String, modifier: Modifier = Modifier) = T(text, type(15.0, line = 1.5), colors.label, modifier)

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
