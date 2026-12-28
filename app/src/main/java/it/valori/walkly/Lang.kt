package it.valori.walkly

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale

/**
 * Lingua dell'app: "auto" (italiano se il telefono è in italiano, altrimenti inglese), "it" o "en".
 * I testi sono in res/values (italiano) e res/values-en (inglese).
 */
object Lang {
    fun pref(c: Context): String =
        c.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("lang", "auto")
            .let { if (it == "it" || it == "en") it else "auto" }

    fun set(c: Context, choice: String) =
        c.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putString("lang", choice).apply()

    /** La lingua in uso: "it" o "en". */
    fun get(c: Context): String {
        val p = pref(c)
        if (p != "auto") return p
        return if (Resources.getSystem().configuration.locales[0].language == "it") "it" else "en"
    }

    /** Un contesto con la lingua in uso, che può essere diversa da quella del telefono. */
    fun ctx(c: Context): Context {
        val cfg = Configuration(c.resources.configuration)
        cfg.setLocale(Locale.forLanguageTag(get(c)))
        return c.createConfigurationContext(cfg)
    }

    fun s(c: Context, id: Int, vararg args: Any): String =
        // Senza valori da inserire il testo non va formattato: un "%" scritto nel testo resta un "%".
        if (args.isEmpty()) ctx(c).getString(id) else ctx(c).getString(id, *args)

    /** Formato di numeri e date. */
    fun locale(c: Context): Locale = if (get(c) == "it") Locale.ITALY else Locale.US
}
