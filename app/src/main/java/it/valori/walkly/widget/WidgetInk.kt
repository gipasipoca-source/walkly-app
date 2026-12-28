package it.valori.walkly.widget

/**
 * Colori dei testi del widget. Con l'opacità dello sfondo a 0% i testi sono bianchi in ogni tema; sopra lo 0%
 * restano quelli del tema (0 = nessun colore forzato, lo danno le risorse).
 */
object WidgetInk {
    const val WHITE = 0xFFFFFFFF.toInt()

    /** Bianco con alfa 0,85. */
    private const val WHITE_SOFT = 0xD9FFFFFF.toInt()

    fun white(opacity: Int): Boolean = opacity <= 0

    fun text(white: Boolean, manual: Boolean, night: Boolean): Int = when {
        white -> WHITE
        !manual -> 0
        night -> 0xFFFAFAFF.toInt()
        else -> 0xFF0B0B0D.toInt()
    }

    fun muted(white: Boolean, manual: Boolean, night: Boolean): Int = when {
        white -> WHITE_SOFT
        !manual -> 0
        night -> 0xFFC2C2CB.toInt()
        else -> 0xFF4E4E57.toInt()
    }
}
