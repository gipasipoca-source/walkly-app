package it.valori.walkly.update

import java.net.URI
import java.net.URISyntaxException

/** Le regole degli aggiornamenti, le stesse di Voltly: confronto fra versioni, indirizzi ammessi, ogni quanto controllare e avvisare. */
object UpdateRules {
    private const val REPO = "/gipasipoca-source/walkly-app"
    const val PAGE = "https://github.com$REPO/releases"
    const val API = "https://api.github.com/repos$REPO/releases/latest"

    const val HOUR = 60 * 60 * 1000L
    private const val RETRY = 15 * 60 * 1000L
    private const val POSTPONE = 24 * HOUR
    /** WorkManager non è puntuale al minuto. */
    private const val SLACK = 5 * 60 * 1000L

    /** "v1.3.0" e "1.3.0" diventano "1.3.0"; null se non sono solo numeri e punti. */
    fun clean(tag: String): String? = tag.trim().removePrefix("v").removePrefix("V").takeIf { Regex("[0-9]{1,9}(\\.[0-9]{1,9})*").matches(it) }

    /** Vero se [candidate] è più recente di [installed]. Una versione di prova ("1.3.0-prova38") viene prima di quella col suo numero. */
    fun newer(candidate: String, installed: String): Boolean {
        val a = clean(candidate) ?: return false
        val b = clean(installed.substringBefore('-')) ?: return false
        val x = a.split('.').map { it.toLong() }
        val y = b.split('.').map { it.toLong() }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (d != 0) return d > 0
        }
        return '-' in installed
    }

    /** L'ultimo tentativo nel futuro (orologio del telefono spostato) non blocca i controlli. */
    fun checkDue(now: Long, last: Long, failed: Boolean, background: Boolean): Boolean =
        last <= 0 || now < last || now - last >= (if (failed) RETRY else if (background) HOUR - SLACK else HOUR)

    /** L'avviso si può mostrare: mai visto per questa versione, o rimandato da almeno 24 ore. */
    fun noticeDue(latest: String, seen: String, seenAt: Long, now: Long): Boolean =
        seen.isEmpty() || newer(latest, seen) || now < seenAt || now - seenAt >= POSTPONE

    fun isPage(url: String) = inRepo(url, "/releases", false)

    fun isApk(url: String) = inRepo(url, "/releases/download", true)

    private fun inRepo(url: String, section: String, apk: Boolean): Boolean {
        val u = safe(url) ?: return false
        val path = u.rawPath ?: return false
        if (!u.host.equals("github.com", true) || path != u.normalize().rawPath) return false
        val low = path.lowercase()
        if (listOf("%2e", "%2f", "%5c").any { it in low }) return false
        val base = REPO + section
        return if (apk) low.startsWith("$base/") && low.endsWith(".apk") else low == base || low.startsWith("$base/")
    }

    /** Lo scaricamento parte da un APK di questo progetto; GitHub rimanda alla sua rete di file, e solo lì si segue. */
    fun isStep(url: String, first: Boolean): Boolean {
        if (first) return isApk(url)
        val host = safe(url)?.host?.lowercase() ?: return false
        return host == "github.com" || host == "githubusercontent.com" || host.endsWith(".githubusercontent.com")
    }

    private fun safe(url: String): URI? = try {
        URI(url).takeIf { url.length <= 4000 && it.scheme.equals("https", true) && it.userInfo == null && it.port == -1 && it.host != null }
    } catch (e: URISyntaxException) {
        null
    }
}
