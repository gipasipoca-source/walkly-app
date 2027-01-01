package it.valori.walkly

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration

/** Scelte dell'utente, salvate solo sul telefono. */
object Settings {
    const val GOAL_MIN = 1_000
    const val GOAL_MAX = 30_000
    const val GOAL_STEP = 500
    const val GOAL_DEFAULT = 10_000
    const val KCAL_MIN = 100
    const val KCAL_MAX = 2_000
    const val KCAL_STEP = 50
    const val KCAL_DEFAULT = 400
    const val ACTIVE_MIN = 10
    const val ACTIVE_MAX = 180
    const val ACTIVE_STEP = 5
    const val ACTIVE_DEFAULT = 30
    const val OPACITY_DEFAULT = 30

    private fun app(c: Context): SharedPreferences = c.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private fun widget(c: Context): SharedPreferences = c.getSharedPreferences("widget", Context.MODE_PRIVATE)

    fun goal(c: Context): Int = app(c).getInt("goal", GOAL_DEFAULT).coerceIn(GOAL_MIN, GOAL_MAX)
    fun setGoal(c: Context, value: Int) = app(c).edit().putInt("goal", value).apply()

    /** Obiettivo di calorie attive al giorno, in kcal. */
    fun kcalGoal(c: Context): Int = app(c).getInt("goalKcal", KCAL_DEFAULT).coerceIn(KCAL_MIN, KCAL_MAX)
    fun setKcalGoal(c: Context, value: Int) = app(c).edit().putInt("goalKcal", value).apply()

    /** Obiettivo di allenamento al giorno, in minuti. */
    fun activeGoal(c: Context): Int = app(c).getInt("goalActive", ACTIVE_DEFAULT).coerceIn(ACTIVE_MIN, ACTIVE_MAX)
    fun setActiveGoal(c: Context, value: Int) = app(c).edit().putInt("goalActive", value).apply()

    const val WEIGHT_MIN = 30
    const val WEIGHT_MAX = 250
    const val HEIGHT_MIN = 100
    const val HEIGHT_MAX = 230

    /** Peso in kg e altezza in cm, solo per stimare le calorie dei passi del telefono; null = non scritti. */
    fun weight(c: Context): Int? = app(c).getInt("weight", 0).takeIf { it in WEIGHT_MIN..WEIGHT_MAX }
    fun setWeight(c: Context, value: Int?) = app(c).edit().putInt("weight", value ?: 0).apply()
    fun height(c: Context): Int? = app(c).getInt("height", 0).takeIf { it in HEIGHT_MIN..HEIGHT_MAX }
    fun setHeight(c: Context, value: Int?) = app(c).edit().putInt("height", value ?: 0).apply()

    /** Quando l'orologio non è al polso contano i passi del telefono. */
    fun phoneSteps(c: Context): Boolean = app(c).getBoolean("phoneSteps", true)
    fun setPhoneSteps(c: Context, value: Boolean) = app(c).edit().putBoolean("phoneSteps", value).apply()

    /** Le schede di Passi: ordine, larghezza e quali sono nascoste. */
    fun cards(c: Context): List<Slot> = Cards.decode(app(c).getString("cards", null))
    fun setCards(c: Context, value: List<Slot>) = app(c).edit().putString("cards", Cards.encode(value)).apply()

    /** Il grafico di Passi mostra oggi invece degli ultimi 7 giorni. */
    fun chartToday(c: Context): Boolean = app(c).getBoolean("chartToday", false)
    fun setChartToday(c: Context, value: Boolean) = app(c).edit().putBoolean("chartToday", value).apply()

    /** Il dato scelto nel grafico di Passi, e in quelli della Cronologia con i suoi giorni (0 = tutti): restano dove li si è messi. */
    fun chartSeries(c: Context): String? = app(c).getString("chartSeries", null)
    fun setChartSeries(c: Context, value: String) = app(c).edit().putString("chartSeries", value).apply()
    fun diarySeries(c: Context): String? = app(c).getString("diarySeries", null)
    fun setDiarySeries(c: Context, value: String) = app(c).edit().putString("diarySeries", value).apply()
    fun diaryDays(c: Context): Int = app(c).getInt("diaryDays", 15).takeIf { it in listOf(0, 15, 30) } ?: 15
    fun setDiaryDays(c: Context, value: Int) = app(c).edit().putInt("diaryDays", value).apply()

    /** Ogni quanti minuti leggere l'orologio con Walkly chiusa; [REFRESH_ALWAYS] = in tempo reale. */
    const val REFRESH_ALWAYS = 0
    val REFRESH = listOf(REFRESH_ALWAYS, 5, 15, 30)
    fun refresh(c: Context): Int = app(c).getInt("refresh", 15).takeIf { it in REFRESH } ?: 15
    fun setRefresh(c: Context, value: Int) = app(c).edit().putInt("refresh", value).apply()

    /** "auto" (segue Android), "light", "dark"; "sport" e "dynamic" sono chiari o scuri come Android, con colori propri solo nell'app. Chi non ha mai scelto ha "sport". */
    fun theme(c: Context): String =
        app(c).getString("theme", "sport").let { if (it == "light" || it == "dark" || it == "sport" || it == "dynamic") it else "auto" }

    fun setTheme(c: Context, value: String) = app(c).edit().putString("theme", value).apply()

    /** Vero se il chiaro o lo scuro è scelto a mano e non segue Android. */
    fun manualTheme(c: Context): Boolean = theme(c) == "light" || theme(c) == "dark"

    /** Vero se ora va usato il tema scuro. */
    fun night(c: Context): Boolean = when (theme(c)) {
        "dark" -> true
        "light" -> false
        else -> c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    }

    fun miles(c: Context): Boolean = app(c).getBoolean("miles", false)
    fun setMiles(c: Context, value: Boolean) = app(c).edit().putBoolean("miles", value).apply()

    /** Opacità dello sfondo del widget, 0–100. */
    fun opacity(c: Context): Int = widget(c).getInt("opacity", OPACITY_DEFAULT).coerceIn(0, 100)
    fun setOpacity(c: Context, value: Int) = widget(c).edit().putInt("opacity", value).apply()
}
