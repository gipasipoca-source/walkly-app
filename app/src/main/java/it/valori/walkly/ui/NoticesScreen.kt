package it.valori.walkly.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.valori.walkly.R
import it.valori.walkly.watch.NoticeSettings

/** Notifiche sull'orologio: permesso, chiamate, app scelte. */
@Composable
fun NoticesScreen(
    access: Boolean,
    ready: Boolean,
    calls: Boolean,
    goal: Boolean,
    mirror: Boolean,
    quiet: Boolean,
    screen: NoticeSettings.Screen,
    wornOnly: Boolean,
    /** null = l'orologio non l'ha detto. */
    worn: Boolean?,
    wornRule: Boolean?,
    /** null = elenco in preparazione. */
    apps: List<NoticeSettings.App>?,
    chosen: Set<String>,
    onAccess: () -> Unit,
    onAppInfo: () -> Unit,
    onCalls: (Boolean) -> Unit,
    onGoal: (Boolean) -> Unit,
    onMirror: (Boolean) -> Unit,
    onQuiet: (Boolean) -> Unit,
    onScreen: (NoticeSettings.Screen) -> Unit,
    onWornOnly: (Boolean) -> Unit,
    onAll: (Boolean) -> Unit,
    onApp: (String, Boolean) -> Unit,
    onTest: () -> Unit,
) {
    PadCard {
        if (access) T(str(R.string.notices_allowed), type(15.0, FontWeight.SemiBold), colors.ok, Modifier.padding(bottom = 8.dp))
        Note(str(R.string.notices_note))
        if (!access) {
            Btn(str(R.string.notices_allow), onClick = onAccess)
            Note(str(R.string.notices_restricted), Modifier.padding(top = 14.dp))
            Btn(str(R.string.notices_app_info), secondary = true, onClick = onAppInfo)
        }
        Btn(str(if (ready) R.string.notices_test else R.string.notices_test_off), secondary = true, enabled = ready, onClick = onTest)
    }

    ListCard {
        Toggle(str(R.string.notices_calls), calls, true, onCalls)
        Toggle(str(R.string.notices_goal), goal, false, onGoal)
        Toggle(str(R.string.notices_mirror), mirror, false, onMirror)
        Toggle(str(R.string.notices_quiet), quiet, false, onQuiet)
    }

    Heading(str(R.string.notices_when))
    PadCard {
        val label = Modifier.padding(bottom = 10.dp)
        T(str(R.string.notices_screen), type(15.0), colors.text, label)
        Segments(
            listOf(
                NoticeSettings.Screen.ALWAYS to str(R.string.notices_always),
                NoticeSettings.Screen.OFF to str(R.string.notices_screen_off),
                NoticeSettings.Screen.ON to str(R.string.notices_screen_on),
            ),
            screen, Modifier.padding(bottom = 18.dp), onScreen,
        )
        T(str(R.string.watch), type(15.0), colors.text, label)
        Segments(
            listOf(false to str(R.string.notices_always), true to str(R.string.notices_worn)),
            wornOnly, Modifier.padding(bottom = 14.dp), onWornOnly,
        )
        if (wornOnly && wornRule == true) {
            Note(str(R.string.notices_worn_watch) + if (screen == NoticeSettings.Screen.ALWAYS) "" else "\n\n" + str(R.string.notices_when_note))
        } else if (wornOnly) Note(str(when (worn) {
            true -> R.string.notices_worn_yes
            false -> R.string.notices_worn_no
            null -> R.string.notices_worn_unknown
        }) + "\n\n" + str(R.string.notices_when_note)) else Note(str(R.string.notices_when_note))
    }

    if (mirror) {
        Heading(str(R.string.notices_apps))
        return PadCard { Note(str(R.string.notices_mirror_note)) }
    }
    Heading(str(R.string.notices_apps) + " · " + chosen.size)
    if (apps == null) PadCard { Note(str(R.string.reading)) } else ListCard {
        Toggle(str(R.string.notices_all), apps.isNotEmpty() && apps.all { it.pkg in chosen }, true, onAll)
        apps.forEach { a -> Toggle(a.name, a.pkg in chosen, false) { onApp(a.pkg, it) } }
    }
}
