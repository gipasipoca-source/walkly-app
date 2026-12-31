package it.valori.walkly.update

/** Le note di una release di GitHub come testo semplice, nella lingua dell'app. */
object ReleaseNotes {
    private const val MAX = 2000

    /** Solo la sezione "## Novità …" o "## What's new …"; se manca, quella dell'altra lingua, o tutto il testo. Con più versioni vale la prima, la più nuova. */
    fun of(body: String, lang: String): String {
        val text = body.replace("\r\n", "\n").replace('\r', '\n')
        val parts = Regex("(?m)^## +(.*)$").findAll(text).toList()
        val found = parts.mapIndexedNotNull { i, m ->
            val title = m.groupValues[1].trim().lowercase()
            val key = if (title.startsWith("novit")) "it" else if (Regex("what.{0,2}s new.*").matches(title)) "en" else return@mapIndexedNotNull null
            key to text.substring(m.range.last + 1, parts.getOrNull(i + 1)?.range?.first ?: text.length)
        }.distinctBy { it.first }.toMap()
        return plain(found[lang] ?: found.values.firstOrNull() ?: text)
    }

    /** Toglie il Markdown: resta solo testo, che si mostra come testo. */
    fun plain(markdown: String): String {
        val s = markdown.replace(Regex("(?s)<!--.*?-->"), "").replace(Regex("<[^>\n]{0,300}>"), "").lines()
            .filterNot { Regex("\\s*([-*_]\\s*){3,}|\\s*(```|~~~).*").matches(it) }
            .joinToString("\n") {
                it.replace(Regex("^\\s{0,3}#{1,6}\\s*"), "").replace(Regex("^\\s*>+\\s?"), "").replace(Regex("^(\\s*)[-*+]\\s+"), "$1• ")
                    .replace(Regex("!?\\[([^\\]]*)]\\([^)]*\\)"), "$1").replace(Regex("(\\*\\*|__)(.+?)\\1"), "$2")
                    .replace(Regex("(?<![\\w*])\\*(?!\\s)(.+?)(?<!\\s)\\*(?![\\w*])"), "$1").replace(Regex("`([^`]*)`"), "$1").trimEnd()
            }
            .filter { it == '\n' || !(it.isISOControl() || it.category == CharCategory.FORMAT) }
            .replace(Regex("\n{3,}"), "\n\n").trim()
        if (s.length <= MAX) return s
        val line = s.lastIndexOf('\n', MAX)
        return s.substring(0, if (line > MAX / 2) line else MAX).trimEnd() + "…"
    }
}
