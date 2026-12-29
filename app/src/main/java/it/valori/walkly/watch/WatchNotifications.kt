package it.valori.walkly.watch

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap

/** Una notifica da mostrare sull'orologio. [id] 0 è riservato alle chiamate. */
internal class WatchNotice(val id: Int, val pkg: String, val app: String, val title: String, val body: String, val at: Long, val key: String?)

/** Cosa mandare all'orologio, scelto dall'utente: all'inizio niente. */
object NoticeSettings {
    private fun prefs(c: Context) = c.getSharedPreferences("notices", Context.MODE_PRIVATE)

    fun apps(c: Context): Set<String> = prefs(c).getStringSet("apps", null)?.toSet() ?: emptySet()
    fun setApp(c: Context, pkg: String, on: Boolean) =
        prefs(c).edit().putStringSet("apps", if (on) apps(c) + pkg else apps(c) - pkg).apply()

    fun calls(c: Context): Boolean = prefs(c).getBoolean("calls", false)
    fun setCalls(c: Context, on: Boolean) = prefs(c).edit().putBoolean("calls", on).apply()

    fun setApps(c: Context, pkgs: Set<String>) = prefs(c).edit().putStringSet("apps", pkgs).apply()

    /** Copiare tutte le notifiche del telefono, anche di app nuove: l'elenco delle app non conta. */
    fun mirror(c: Context): Boolean = prefs(c).getBoolean("mirror", false)
    fun setMirror(c: Context, on: Boolean) = prefs(c).edit().putBoolean("mirror", on).apply()

    /** Mandare anche quelle che Non disturbare ferma sul telefono. */
    fun quiet(c: Context): Boolean = prefs(c).getBoolean("quiet", false)
    fun setQuiet(c: Context, on: Boolean) = prefs(c).edit().putBoolean("quiet", on).apply()

    /** [passes] = Non disturbare la lascia passare. Quelle silenziose restano fuori sempre. */
    internal fun loud(c: Context, passes: Boolean, importance: Int): Boolean =
        (passes || quiet(c)) && importance >= NotificationManager.IMPORTANCE_DEFAULT

    /** Con quale schermo del telefono mandarle. */
    enum class Screen { ALWAYS, OFF, ON }

    fun screen(c: Context): Screen = try {
        Screen.valueOf(prefs(c).getString("screen", null) ?: if (prefs(c).getBoolean("in_use", true)) "ALWAYS" else "OFF")
    } catch (e: IllegalArgumentException) {
        Screen.ALWAYS
    }
    fun setScreen(c: Context, s: Screen) = prefs(c).edit().putString("screen", s.name).apply()

    /** Solo con l'orologio al polso. */
    fun wornOnly(c: Context): Boolean = prefs(c).getBoolean("worn_only", false)
    fun setWornOnly(c: Context, on: Boolean) = prefs(c).edit().putBoolean("worn_only", on).putBoolean("worn_pending", true).apply()

    /** La scelta non è ancora stata confermata dall'orologio. Prima della 1.4.1 non gli arrivava mai. */
    private fun wornPending(c: Context): Boolean = prefs(c).getBoolean("worn_pending", wornOnly(c))

    /**
     * L'orologio dice com'è la sua impostazione. Falso se in Walkly c'è una scelta diversa che non gli è ancora arrivata:
     * va rimandata. Senza scelte in attesa vale quella dell'orologio.
     */
    internal fun wornAgrees(c: Context, on: Boolean): Boolean {
        if (on != wornOnly(c) && wornPending(c)) return false
        prefs(c).edit().putBoolean("worn_only", on).putBoolean("worn_pending", false).apply()
        return true
    }

    /** Vero se l'utente vuole le notifiche di quest'app con lo schermo in questo stato. Mai quelle di Walkly. */
    internal fun wants(c: Context, pkg: String, screenOn: Boolean): Boolean =
        pkg != c.packageName && (mirror(c) || pkg in apps(c)) && when (screen(c)) {
            Screen.ALWAYS -> true
            Screen.OFF -> !screenOn
            Screen.ON -> screenOn
        }

    /** Vero se Android consente a Walkly di leggere le notifiche. */
    fun access(c: Context): Boolean = Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners").orEmpty()
        .split(':').any { ComponentName.unflattenFromString(it) == ComponentName(c, WatchNotifications::class.java) }

    class App(val pkg: String, val name: String)

    /** Le app con un'icona nel telefono, in ordine alfabetico; quelle già scelte per prime. */
    fun installed(c: Context): List<App> {
        val chosen = apps(c)
        return c.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { App(it.activityInfo.packageName, it.loadLabel(c.packageManager).toString()) }
            .filter { it.pkg != c.packageName }.distinctBy { it.pkg }
            .sortedWith(compareBy({ it.pkg !in chosen }, { it.name.lowercase() }))
    }

    /** L'icona di un'app nel formato chiesto dall'orologio; null se il formato non è noto. */
    internal fun icon(c: Context, pkg: String, format: Int, size: Int): ByteArray? {
        if (size !in 1..256) return null
        val picture = c.packageManager.getApplicationIcon(pkg)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        picture.setBounds(0, 0, size, size)
        picture.draw(Canvas(bitmap))
        val pixels = IntArray(size * size)
        bitmap.getPixels(pixels, 0, size, 0, 0, size, size)
        return pixels(pixels, format)
    }

    internal fun pixels(pixels: IntArray, format: Int): ByteArray? {
        val depth = when (format) { 0, 1 -> 2; 2, 3 -> 4; 7, 8 -> 3; else -> return null }
        val out = ByteBuffer.allocate(pixels.size * depth).order(if (format == 1) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN)
        for (p in pixels) {
            val r = (p shr 19) and 0x1F
            val g = (p shr 10) and 0x3F
            val b = (p shr 3) and 0x1F
            when (depth) {
                4 -> out.putInt(p)
                else -> {
                    out.putShort((if (format == 8) (b shl 11) or (g shl 5) or r else (r shl 11) or (g shl 5) or b).toShort())
                    if (depth == 3) out.put((p ushr 24).toByte())
                }
            }
        }
        return out.array()
    }
}

/**
 * Riceve da Android le notifiche del telefono e manda all'orologio, via Bluetooth, solo quelle volute dall'utente.
 * Non le salva e non le scrive nei passaggi del collegamento.
 */
class WatchNotifications : NotificationListenerService() {
    /** Quello che l'orologio sta mostrando: chiave Android per numero della notifica. */
    private val shown = LinkedHashMap<Int, String>()
    private val texts = HashMap<String, String>()
    private var call: StatusBarNotification? = null
    private val later = Handler(Looper.getMainLooper())

    /** Le app che hanno mandato qualcosa da quando Walkly ascolta: servono per ritrovarne l'icona. */
    internal val senders: MutableSet<String> = ConcurrentHashMap.newKeySet()

    override fun onListenerConnected() {
        WatchLink.phone = this
        WatchService.start(this)
    }

    override fun onListenerDisconnected() {
        if (WatchLink.phone === this) WatchLink.phone = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, ranking: RankingMap) {
        val n = sbn.notification ?: return
        if (n.category == Notification.CATEGORY_CALL) return callPosted(sbn)
        val screenOn = getSystemService(PowerManager::class.java).isInteractive
        if (!NoticeSettings.wants(this, sbn.packageName, screenOn) || !worthSending(sbn, ranking)) return
        val title = text(n, Notification.EXTRA_TITLE)
        val body = text(n, Notification.EXTRA_BIG_TEXT).ifEmpty { text(n, Notification.EXTRA_TEXT) }
        if (title.isEmpty() && body.isEmpty()) return
        // Un'app può ripubblicare la stessa notifica senza cambiarla: non deve vibrare di nuovo.
        if (texts.put(sbn.key, "$title\n$body") == "$title\n$body") return
        senders.add(sbn.packageName)
        whenWorn(sbn.key) { send(sbn, title, body) }
    }

    private fun send(sbn: StatusBarNotification, title: String, body: String) {
        val id = id(sbn.key)
        if (!WatchLink.notify(WatchNotice(id, sbn.packageName, name(sbn.packageName), title.take(100), body.take(600), sbn.postTime, sbn.key))) return
        shown[id] = sbn.key
        if (shown.size > 100) shown.remove(shown.keys.first())
    }

    /**
     * Con "solo al polso" si scarta solo se l'orologio dice di non essere indossato. Se non avvisa da solo dei cambiamenti,
     * quello che si sa può essere vecchio: glielo si richiede, e senza risposta la notifica parte.
     */
    private fun whenWorn(key: String, send: () -> Unit) {
        val w = WatchLink.state.value
        if (!NoticeSettings.wornOnly(this) || w.worn != false) return send()
        if (w.wornPushed) return
        val asked = System.currentTimeMillis()
        val text = texts[key]
        WatchLink.askWorn()
        later.postDelayed({
            val now = WatchLink.state.value
            val away = now.worn == false && now.wornAt >= asked
            // Nel frattempo può essere stata tolta o sostituita da una più nuova.
            if (!away && text != null && texts[key] == text) send()
        }, 3_000)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        texts.remove(sbn.key)
        if (sbn.key == call?.key) return endCall()
        val id = id(sbn.key)
        if (shown.remove(id) != null) WatchLink.withdraw(id, sbn.packageName, sbn.key)
    }

    private fun worthSending(sbn: StatusBarNotification, ranking: RankingMap): Boolean {
        val skip = Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE or
            Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_LOCAL_ONLY
        if (sbn.notification.flags and skip != 0) return false
        val r = Ranking()
        return !ranking.getRanking(sbn.key, r) || NoticeSettings.loud(this, r.matchesInterruptionFilter(), r.importance)
    }

    private fun callPosted(sbn: StatusBarNotification) {
        if (!NoticeSettings.calls(this)) return
        val n = sbn.notification
        // 1 = in arrivo, 2 = in corso; molte app non lo dicono: allora conta la suoneria.
        val type = n.extras.getInt("android.callType", 0)
        val ringing = getSystemService(AudioManager::class.java).mode == AudioManager.MODE_RINGTONE
        val incoming = type == 1 || (type == 0 && (ringing || (n.fullScreenIntent != null && call == null)))
        if (!incoming) {
            if (sbn.key == call?.key) endCall()
            return
        }
        val first = call == null
        call = sbn
        if (!first) return
        val who = text(n, Notification.EXTRA_TITLE).ifEmpty { "?" }
        WatchLink.call(who.take(100), text(n, Notification.EXTRA_TEXT).ifEmpty { name(sbn.packageName) }.take(100))
    }

    private fun endCall() {
        call = null
        WatchLink.endCall()
    }

    /** Notifica tolta dall'orologio: si toglie anche dal telefono. */
    internal fun dismissed(id: Int) {
        val key = shown.remove(id) ?: return
        texts.remove(key)
        cancelNotification(key)
    }

    /** Rifiuta premuto sull'orologio: il pulsante della notifica se c'è, altrimenti la telefonata di Android. */
    @Suppress("DEPRECATION")
    internal fun reject() {
        val decline = call?.notification?.extras?.get("android.declineIntent") as? PendingIntent
        try {
            if (decline != null) decline.send()
            else if (checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED) {
                getSystemService(TelecomManager::class.java).endCall()
            }
        } catch (e: Exception) {
            // La chiamata è già finita.
        }
    }

    private fun text(n: Notification, key: String) = n.extras.getCharSequence(key)?.toString()?.trim().orEmpty()

    private fun name(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        pkg
    }

    internal companion object {
        fun id(key: String): Int = (key.hashCode() and 0x7FFFFFFF).coerceAtLeast(1)
    }
}
