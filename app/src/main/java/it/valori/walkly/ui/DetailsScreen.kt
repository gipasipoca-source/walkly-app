package it.valori.walkly.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import it.valori.walkly.Format
import it.valori.walkly.R
import it.valori.walkly.Settings

/** Le impostazioni in uso, con le azioni per cambiarle. */
class Choices(
    val goal: Int, val onGoal: (Int) -> Unit,
    val kcalGoal: Int, val onKcalGoal: (Int) -> Unit,
    val activeGoal: Int, val onActiveGoal: (Int) -> Unit,
    val lang: String, val onLang: (String) -> Unit,
    val theme: String, val onTheme: (String) -> Unit,
    val weight: Int?, val onWeight: (Int?) -> Unit,
    val height: Int?, val onHeight: (Int?) -> Unit,
    val miles: Boolean, val onMiles: (Boolean) -> Unit,
    val opacity: Int, val onOpacity: (Int) -> Unit,
)

/** Scheda Dettagli: collegamento e impostazioni. */
@Composable
fun DetailsScreen(
    granted: Int,
    total: Int,
    choices: Choices,
    /** Quando è arrivato l'ultimo dato e quando Walkly ha letto; 0 = mai. */
    dataAt: Long,
    readAt: Long,
    reading: Boolean,
    phoneSteps: Boolean,
    /** I passi di oggi contati dal telefono; null = il telefono non ne ha. */
    fromPhone: Double?,
    onPhoneSteps: (Boolean) -> Unit,
    onConnect: () -> Unit,
    onGuide: () -> Unit,
    onCards: () -> Unit,
    onAbout: () -> Unit,
    onLink: (String) -> Unit,
    /** Quanto spesso leggere l'orologio; vuota senza orologio. */
    background: @Composable () -> Unit = {},
    /** La scheda degli aggiornamenti dell'app. */
    updates: @Composable () -> Unit = {},
) {
    val c = LocalText.current
    Heading("Health Connect")
    ListCard {
        ListRow(str(R.string.status), str(R.string.connected_n, granted, total), true)
        ListRow(str(R.string.manage), "›", onClick = onConnect)
    }

    Heading(str(R.string.data))
    ListCard {
        ListRow(str(R.string.last_data), Format.stamp(c, dataAt), true)
        ListRow(str(R.string.last_read), if (reading) str(R.string.reading) else Format.stamp(c, readAt))
    }

    background()

    Heading(str(R.string.phone_steps))
    PadCard {
        Toggle(str(R.string.phone_steps_on), phoneSteps, true, onPhoneSteps)
        if (phoneSteps) ListRow(str(R.string.phone_steps_today), fromPhone?.let { Format.steps(c, it) } ?: str(R.string.nd))
        Note(str(if (phoneSteps && fromPhone == null) R.string.phone_steps_none else R.string.phone_steps_note), Modifier.padding(top = 6.dp, bottom = if (phoneSteps) 18.dp else 0.dp))
        if (phoneSteps) {
            NumberRow(str(R.string.weight), "kg", choices.weight, Settings.WEIGHT_MIN..Settings.WEIGHT_MAX, choices.onWeight)
            NumberRow(str(R.string.height), "cm", choices.height, Settings.HEIGHT_MIN..Settings.HEIGHT_MAX, choices.onHeight)
            Note(str(R.string.body_note), Modifier.padding(top = 6.dp))
        }
    }

    Heading(str(R.string.goals))
    PadCard {
        @Composable
        fun goal(label: Int, value: Int, min: Int, max: Int, step: Int, onChange: (Int) -> Unit, last: Boolean = false, text: (Double) -> String) {
            ValueRow(str(label), text(value.toDouble()))
            Slider(value, min, max, step, str(label), text(value.toDouble()), onChange = onChange)
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = if (last) 0.dp else 20.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                T(text(min.toDouble()), type(12.0), colors.muted)
                T(text(max.toDouble()), type(12.0), colors.muted)
            }
        }
        goal(R.string.daily_goal, choices.goal, Settings.GOAL_MIN, Settings.GOAL_MAX, Settings.GOAL_STEP, choices.onGoal) { Format.steps(c, it) }
        goal(R.string.daily_kcal, choices.kcalGoal, Settings.KCAL_MIN, Settings.KCAL_MAX, Settings.KCAL_STEP, choices.onKcalGoal) { Format.number(c, it) + " kcal" }
        goal(R.string.daily_active, choices.activeGoal, Settings.ACTIVE_MIN, Settings.ACTIVE_MAX, Settings.ACTIVE_STEP, choices.onActiveGoal, true) { Format.duration(it) }
        Note(str(R.string.activity_note), Modifier.padding(top = 14.dp))
    }

    Heading("Language · Lingua")
    PadCard {
        Segments(listOf("auto" to str(R.string.auto), "it" to "Italiano", "en" to "English"), choices.lang, onSelect = choices.onLang)
    }

    Heading(str(R.string.appearance))
    PadCard {
        Segments(
            listOf("auto" to str(R.string.auto), "light" to str(R.string.light), "dark" to str(R.string.dark)),
            choices.theme, Modifier.padding(bottom = 8.dp), choices.onTheme,
        )
        Segments(listOf("dynamic" to str(R.string.dynamic), "sport" to str(R.string.theme_sport)), choices.theme, Modifier.padding(bottom = 12.dp), choices.onTheme)
        Note(str(when {
            choices.theme == "sport" -> R.string.theme_sport_note
            choices.theme != "dynamic" -> R.string.appearance_note
            DynamicPalette.supported -> R.string.dynamic_note
            else -> R.string.dynamic_old
        }))
    }

    Heading(str(R.string.units))
    PadCard {
        Segments(listOf(false to str(R.string.km), true to str(R.string.miles)), choices.miles, onSelect = choices.onMiles)
    }

    Heading(str(R.string.widget))
    PadCard {
        ValueRow(str(R.string.background_opacity), "${choices.opacity}%")
        Slider(choices.opacity, 0, 100, 5, str(R.string.background_opacity), "${choices.opacity}%", onChange = choices.onOpacity)
        Note(str(R.string.opacity_note))
    }

    updates()

    ListCard {
        ListRow(str(R.string.cards), "›", true, onClick = onCards)
        ListRow(str(R.string.guide), "›", onClick = onGuide)
        ListRow(str(R.string.about), "›", onClick = onAbout)
    }

    SupportCard(onLink)
}

/** Un numero da scrivere, che si può lasciare vuoto. Fuori dai limiti diventa rosso e non si salva. */
@Composable
private fun NumberRow(label: String, unit: String, value: Int?, limits: IntRange, onChange: (Int?) -> Unit) {
    var text by rememberSaveable { mutableStateOf(value?.toString().orEmpty()) }
    val bad = text.isNotEmpty() && text.toIntOrNull() !in limits
    val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        T(label, type(15.0), colors.label, Modifier.weight(1f))
        BasicTextField(
            text,
            { new ->
                text = new.filter { it in '0'..'9' }.take(3)
                val number = text.toIntOrNull()?.takeIf { it in limits }
                if (number != value) onChange(number)
            },
            Modifier.width(88.dp).background(colors.track, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp).semantics { contentDescription = label },
            textStyle = type(15.0, FontWeight.SemiBold).copy(color = if (bad) colors.low else colors.text, textAlign = TextAlign.End),
            cursorBrush = SolidColor(colors.accent),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        )
        T(unit, type(15.0), colors.muted, Modifier.width(26.dp))
    }
}
