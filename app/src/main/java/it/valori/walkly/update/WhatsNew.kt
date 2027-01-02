package it.valori.walkly.update

import it.valori.walkly.R

/**
 * Le novità mostrate dopo un aggiornamento. Per ogni versione pubblica si aggiunge una riga in cima, con il versionCode di
 * app/build.gradle e un elenco nei testi (una frase per voce). Chi salta una versione le vede tutte.
 */
object WhatsNew {
    class Entry(val code: Int, val version: String, val items: Int)

    val ENTRIES = listOf(
        Entry(85, "2.2.0", R.array.news_2_2_0),
        Entry(84, "2.1.5", R.array.news_2_1_5),
        Entry(83, "2.1.4", R.array.news_2_1_4),
        Entry(82, "2.1.3", R.array.news_2_1_3),
        Entry(81, "2.1.2", R.array.news_2_1_2),
        Entry(80, "2.1.1", R.array.news_2_1_1),
        Entry(79, "2.1.0", R.array.news_2_1_0),
        Entry(78, "2.0.9", R.array.news_2_0_9),
        Entry(77, "2.0.8", R.array.news_2_0_8),
        Entry(76, "2.0.7", R.array.news_2_0_7),
        Entry(75, "2.0.6", R.array.news_2_0_6),
        Entry(74, "2.0.5", R.array.news_2_0_5),
        Entry(73, "2.0.4", R.array.news_2_0_4),
        Entry(72, "2.0.3", R.array.news_2_0_3),
        Entry(71, "2.0.2", R.array.news_2_0_2),
        Entry(70, "2.0.1", R.array.news_2_0_1),
        Entry(69, "2.0.0", R.array.news_2_0_0),
        Entry(68, "1.8.9", R.array.news_1_8_9),
        Entry(67, "1.8.8", R.array.news_1_8_8),
        Entry(66, "1.8.7", R.array.news_1_8_7),
        Entry(65, "1.8.6", R.array.news_1_8_6),
        Entry(64, "1.8.5", R.array.news_1_8_5),
        Entry(63, "1.8.4", R.array.news_1_8_4),
        Entry(62, "1.8.3", R.array.news_1_8_3),
        Entry(61, "1.8.2", R.array.news_1_8_2),
        Entry(60, "1.8.1", R.array.news_1_8_1),
        Entry(59, "1.8.0", R.array.news_1_8_0),
        Entry(58, "1.7.2", R.array.news_1_7_2),
        Entry(57, "1.7.1", R.array.news_1_7_1),
        Entry(56, "1.7.0", R.array.news_1_7_0),
        Entry(55, "1.6.3", R.array.news_1_6_3),
        Entry(54, "1.6.2", R.array.news_1_6_2),
        Entry(53, "1.6.1", R.array.news_1_6_1),
        Entry(52, "1.6.0", R.array.news_1_6_0),
        Entry(51, "1.5.1", R.array.news_1_5_1),
        Entry(50, "1.5.0", R.array.news_1_5_0),
        Entry(49, "1.4.1", R.array.news_1_4_1),
        Entry(48, "1.4.0", R.array.news_1_4_0),
        Entry(47, "1.3.1", R.array.news_1_3_1),
        Entry(46, "1.3.0", R.array.news_1_3_0),
    )

    fun after(read: Int, installed: Int) = ENTRIES.filter { it.code in (read + 1)..installed }
}
