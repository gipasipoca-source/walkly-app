package it.valori.walkly.watch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import it.valori.walkly.R
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale

/**
 * Da dove viene ogni watchface installata, per poterne cambiare il colore: l'orologio non sa modificarla, quindi si riparte
 * dal file originale e se ne installa un'altra. Quelle di Walkly sono dentro l'app; di un file scelto dal telefono Walkly
 * tiene una copia nella sua memoria privata finché la watchface è sull'orologio.
 */
object FaceSources {
    /** [own] = una di quelle di Walkly, altrimenti [file] è la copia. [edit] = com'era stata modificata. */
    class Source(val own: OwnFaces.Entry?, val file: File?, val edit: FaceEdit, internal val photo: File? = null) {
        /** La foto di sfondo; null se non c'era. Da leggere fuori dal thread principale. */
        fun photo(kit: FaceKit): IntArray? {
            val b = BitmapFactory.decodeFile((photo ?: return null).path)?.takeIf { it.width == kit.width && it.height == kit.height } ?: return null
            return IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        }
    }

    /** Appena mandata, una watchface può non essere ancora nell'elenco. */
    private const val FRESH = 86_400_000L

    private fun dir(c: Context) = File(c.filesDir, "faces").apply { mkdirs() }
    private fun list(c: Context) = File(dir(c), "list.json")

    private fun read(c: Context): JSONObject = try {
        JSONObject(list(c).readText())
    } catch (e: Exception) {
        JSONObject()
    }

    private fun write(c: Context, all: JSONObject) {
        val draft = File(dir(c), "list.tmp")
        draft.writeText(all.toString())
        draft.renameTo(list(c))
    }

    /** Ricorda com'è fatta la watchface [id] che si sta installando: [original] con le modifiche [edit]. */
    @Synchronized
    fun keep(c: Context, id: String, original: FaceFile, own: OwnFaces.Entry?, kit: FaceKit, edit: FaceEdit) {
        try {
            val o = JSONObject().put("hue", edit.hue).put("color", edit.color).put("light", edit.light).put("glow", edit.glow).put("at", System.currentTimeMillis())
            if (edit.paint != null) o.put("paint", edit.paint)
            if (own != null) o.put("own", own.key) else {
                val name = original.id + ".face"
                val copy = File(dir(c), name)
                if (!copy.isFile || copy.length() != original.data.size.toLong()) {
                    val draft = File(dir(c), "$name.tmp")
                    draft.writeBytes(original.data)
                    draft.renameTo(copy)
                }
                o.put("file", name)
            }
            if (edit.photo != null) {
                val name = "$id.png"
                val b = Bitmap.createBitmap(edit.photo, kit.width, kit.height, Bitmap.Config.ARGB_8888)
                File(dir(c), name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
                o.put("photo", name)
            }
            write(c, read(c).put(id, o))
        } catch (e: IOException) {
            // Non salvata: di questa non si potrà cambiare il colore.
        }
    }

    /** Le watchface di [installed] di cui c'è l'originale. Dimentica quelle che non sono più sull'orologio. */
    @Synchronized
    fun find(c: Context, installed: List<WatchFace>, entries: List<OwnFaces.Entry> = OwnFaces.ALL): Map<String, Source> {
        val all = read(c)
        val here = installed.map { it.id }.toSet()
        val now = System.currentTimeMillis()
        val gone = all.keys().asSequence().toList().filter { it !in here && now - all.getJSONObject(it).optLong("at") !in 0..FRESH }
        if (installed.isNotEmpty() && gone.isNotEmpty()) {
            gone.forEach(all::remove)
            write(c, all)
            val used = all.keys().asSequence().flatMap { k -> all.getJSONObject(k).let { listOf(it.optString("file"), it.optString("photo")) } }.toSet()
            dir(c).listFiles { f -> f.name.endsWith(".face") || f.name.endsWith(".png") }.orEmpty().filter { it.name !in used }.forEach { it.delete() }
        }
        return installed.mapNotNull { f -> (saved(c, all.optJSONObject(f.id), entries) ?: known(c, f, entries))?.let { f.id to it } }.toMap()
    }

    private fun saved(c: Context, o: JSONObject?, entries: List<OwnFaces.Entry>): Source? {
        if (o == null) return null
        val edit = FaceEdit(o.optInt("hue"), o.optInt("color", 100), o.optInt("light", 60), paint = if (o.has("paint")) o.getInt("paint") else null, glow = o.optInt("glow", FaceKit.GLOW))
        val photo = o.optString("photo").takeIf { it.isNotEmpty() }?.let { File(dir(c), it) }
        val entry = entries.firstOrNull { it.key == o.optString("own", o.optString("gallery")) }
        if (entry != null) return Source(entry, null, edit, photo)
        val file = File(dir(c), o.optString("file").ifEmpty { return null }).takeIf { it.isFile } ?: return null
        return Source(null, file, edit, photo)
    }

    /** Installata prima che Walkly tenesse nota: si riconosce dal codice o, se modificata, dal nome che le aveva dato Walkly. */
    private fun known(c: Context, f: WatchFace, entries: List<OwnFaces.Entry>): Source? {
        entries.firstOrNull { it.id == f.id || f.id in it.old }?.let { return Source(it, null, FaceEdit()) }
        val names = listOf("it", "en").map { lang ->
            c.createConfigurationContext(android.content.res.Configuration(c.resources.configuration).apply { setLocale(Locale.forLanguageTag(lang)) })
        }
        val entry = entries.firstOrNull { e -> e.id.take(3) == f.id.take(3) && names.any { it.getString(R.string.faces_own_name, e.name) == f.name } } ?: return null
        return Source(entry, null, guess(entry.id, f.id))
    }

    /** Quale modifica dà quel codice: colore, intensità e luminosità si trovano provandoli, la foto no. */
    private fun guess(original: String, id: String): FaceEdit {
        for (glow in FaceKit.GLOWS) for (icons in listOf(true, false)) for (color in 0..200 step 10) {
            for (hue in 0 until 360 step 15) FaceEdit(hue, color, glow = glow).let { if (!it.none && FaceKit.id(original, it, icons) == id) return it }
            for (paint in PAINTS) FaceEdit(color = color, paint = paint, glow = glow).let { if (FaceKit.id(original, it, icons) == id) return it }
        }
        return FaceEdit()
    }

    private val PAINTS = FaceKit.PAINTS + (0 until 360 step FaceKit.WHEEL_STEP).map(FaceKit::wheel)
}
