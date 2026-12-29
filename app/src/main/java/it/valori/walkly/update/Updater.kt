package it.valori.walkly.update

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import it.valori.walkly.BuildConfig
import it.valori.walkly.Lang
import it.valori.walkly.MainActivity
import it.valori.walkly.R
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONException

/** A che punto è lo scaricamento. PERMISSION = scaricato, ma Android vuole prima il permesso di installare app. */
enum class Phase { IDLE, DOWNLOADING, READY, PERMISSION, FAILED }

/** La finestra aperta sopra all'app. */
enum class Window { NEWS, UPDATE }

data class UpdateState(
    val latest: String = "",
    val notes: String = "",
    val page: String = UpdateRules.PAGE,
    val apk: String? = null,
    val size: Long = 0L,
    val checkedAt: Long = 0L,
    val checking: Boolean = false,
    /** Il controllo chiesto a mano non è riuscito: il motivo in breve. */
    val error: String? = null,
    val auto: Boolean = true,
    val notify: Boolean = true,
    val phase: Phase = Phase.IDLE,
    val percent: Int = 0,
    val problem: Problem? = null,
    /** Gli errori di fila: dopo il secondo si offre la pagina della release. */
    val fails: Int = 0,
    val window: Window? = null,
    /** I promemoria in alto. */
    val remindUpdate: Boolean = false,
    val remindNews: Boolean = false,
    val installed: String = BuildConfig.VERSION_NAME,
) {
    /** Si ricalcola sempre: se nel frattempo Walkly è stata aggiornata, torna falso. */
    val available get() = latest.isNotEmpty() && UpdateRules.newer(latest, installed)
}

/**
 * Gli aggiornamenti in app, con il comportamento di Voltly: controllo ogni ora (all'apertura e in secondo piano), finestra con le
 * note, "Più tardi" per 24 ore con un promemoria in alto, scaricamento, controllo del file e installazione di Android.
 */
object Updater {
    private const val CHANNEL = "updates"
    private const val NOTICE = 7
    private const val WORK = "update-check"
    const val EXTRA = "update"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val busy = Mutex()
    private val flow = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = flow
    private var loaded = false
    private var visible = false
    private var job: Job? = null

    private fun prefs(c: Context): SharedPreferences = c.applicationContext.getSharedPreferences("updates", Context.MODE_PRIVATE)

    @Synchronized
    private fun load(c: Context) {
        if (loaded) return
        loaded = true
        val p = prefs(c)
        flow.update {
            it.copy(
                latest = p.getString("latest", "").orEmpty(), notes = p.getString("notes", "").orEmpty(),
                page = p.getString("page", "").orEmpty().takeIf(UpdateRules::isPage) ?: UpdateRules.PAGE,
                apk = p.getString("apk", "").orEmpty().takeIf(UpdateRules::isApk), size = p.getLong("size", 0L), checkedAt = p.getLong("checked", 0L),
                auto = p.getBoolean("auto", true), notify = p.getBoolean("notify", true),
            )
        }
    }

    // ---- L'app davanti

    /** L'app torna davanti. [asked]: è stata aperta toccando la notifica dell'aggiornamento. */
    fun resume(c: Context, asked: Boolean) {
        load(c)
        visible = true
        c.getSystemService(NotificationManager::class.java).cancel(NOTICE)
        schedule(c)
        if (flow.value.phase == Phase.IDLE) ApkProvider.file(c).delete()
        if (flow.value.phase == Phase.PERMISSION && c.packageManager.canRequestPackageInstalls()) flow.update { it.copy(phase = Phase.READY) }
        if (asked && flow.value.available) openUpdate(c) else decide(c)
        if (flow.value.auto) check(c, false)
    }

    /** L'app non è più davanti: i promemoria nascosti tornano alla prossima apertura. */
    fun stop() {
        visible = false
        hidden.clear()
    }

    private val hidden = mutableSetOf<Window>()

    /** Le novità ancora da leggere. Alla prima installazione non ce ne sono. */
    private fun unread(c: Context): List<WhatsNew.Entry> {
        val p = prefs(c)
        if (!p.contains("newsRead")) {
            val info = c.packageManager.getPackageInfo(c.packageName, 0)
            p.edit().putInt("newsRead", if (info.firstInstallTime == info.lastUpdateTime) BuildConfig.VERSION_CODE else 0).apply()
        }
        return WhatsNew.after(p.getInt("newsRead", 0), BuildConfig.VERSION_CODE)
    }

    /** Le novità da mostrare: quelle non lette o, se lette tutte, quelle di questa versione. */
    fun news(c: Context): List<WhatsNew.Entry> = unread(c).ifEmpty { WhatsNew.ENTRIES.filter { it.code == BuildConfig.VERSION_CODE } }

    /** Apre da sola la finestra che serve, prima le novità, e mette i promemoria di quelle già viste. */
    private fun decide(c: Context) {
        val p = prefs(c)
        val s = flow.value
        val unread = unread(c).isNotEmpty()
        val seen = p.getString("seen", "").orEmpty()
        if (visible && s.window == null) {
            if (unread && p.getInt("newsShown", 0) < BuildConfig.VERSION_CODE) return openNews(c)
            if (s.available && UpdateRules.noticeDue(s.latest, seen, p.getLong("seenAt", 0L), System.currentTimeMillis())) return openUpdate(c)
        }
        flow.update {
            it.copy(
                remindNews = unread && it.window != Window.NEWS && Window.NEWS !in hidden,
                remindUpdate = it.available && it.window != Window.UPDATE && Window.UPDATE !in hidden,
            )
        }
    }

    fun openNews(c: Context) {
        prefs(c).edit().putInt("newsShown", BuildConfig.VERSION_CODE).apply()
        flow.update { it.copy(window = Window.NEWS, remindNews = false) }
    }

    fun openUpdate(c: Context) {
        // Mostrarla vale come "Più tardi": per 24 ore non torna da sola.
        prefs(c).edit().putString("seen", flow.value.latest).putLong("seenAt", System.currentTimeMillis()).apply()
        flow.update { it.copy(window = Window.UPDATE, remindUpdate = false) }
    }

    /** Chiude la finestra. Le novità diventano lette solo con "Ho capito"; un errore di scaricamento si dimentica. */
    fun close(c: Context, read: Boolean = false) {
        if (read) prefs(c).edit().putInt("newsRead", BuildConfig.VERSION_CODE).apply()
        flow.update { it.copy(window = null, phase = if (it.phase == Phase.FAILED) Phase.IDLE else it.phase) }
        val s = flow.value
        // Scaricato ma rimandato: resta pronto, con il promemoria.
        val unread = unread(c).isNotEmpty()
        flow.update { it.copy(remindNews = unread && Window.NEWS !in hidden, remindUpdate = s.available && Window.UPDATE !in hidden) }
    }

    fun hide(which: Window) {
        hidden += which
        flow.update { if (which == Window.NEWS) it.copy(remindNews = false) else it.copy(remindUpdate = false) }
    }

    fun setAuto(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("auto", on).apply()
        flow.update { it.copy(auto = on) }
        schedule(c)
        if (on) check(c, false)
    }

    fun setNotify(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("notify", on).apply()
        flow.update { it.copy(notify = on) }
        schedule(c)
    }

    // ---- Controllo

    fun check(c: Context, manual: Boolean) {
        val app = c.applicationContext
        scope.launch { if (look(app, manual, false)) decide(app) }
    }

    /** Vero se il controllo è stato fatto ed è riuscito. */
    private suspend fun look(c: Context, manual: Boolean, background: Boolean): Boolean {
        load(c)
        val p = prefs(c)
        if (!busy.tryLock()) return false
        try {
            val now = System.currentTimeMillis()
            if (!manual && !UpdateRules.checkDue(now, p.getLong("tried", 0L), p.getBoolean("failed", false), background)) return false
            p.edit().putLong("tried", now).apply()
            flow.update { it.copy(checking = true, error = if (manual) null else it.error) }
            val r = withContext(Dispatchers.IO) { GitHub.latest() }
            p.edit().putBoolean("failed", false).putLong("checked", now).putString("latest", r.version).putString("notes", r.notes)
                .putString("page", r.page).putString("apk", r.apk.orEmpty()).putLong("size", r.size).apply()
            flow.update { it.copy(latest = r.version, notes = r.notes, page = r.page, apk = r.apk, size = r.size, checkedAt = now, error = null) }
            // Chi cerca a mano lo vede già nella scheda: resta il promemoria.
            if (manual && flow.value.available) p.edit().putString("seen", r.version).putLong("seenAt", now).apply()
            return true
        } catch (e: IOException) {
            failed(p, manual, if (e is GitHub.HttpException) e.message else null)
        } catch (e: JSONException) {
            failed(p, manual, null)
        } finally {
            flow.update { it.copy(checking = false) }
            busy.unlock()
        }
        return false
    }

    private fun failed(p: SharedPreferences, manual: Boolean, why: String?) {
        p.edit().putBoolean("failed", true).apply()
        if (manual) flow.update { it.copy(error = why.orEmpty()) }
    }

    // ---- Scaricamento e installazione

    fun download(c: Context) {
        val app = c.applicationContext
        val s = flow.value
        val url = s.apk
        if (s.phase == Phase.DOWNLOADING || !s.available) return
        if (url == null) return broken(Problem.MISSING)
        flow.update { it.copy(phase = Phase.DOWNLOADING, percent = 0, problem = null) }
        val before = job
        job = scope.launch {
            // Uno scaricamento annullato può impiegare qualche secondo a fermarsi: usa lo stesso file.
            before?.join()
            val file = ApkProvider.file(app)
            try {
                withContext(Dispatchers.IO) {
                    file.parentFile?.mkdirs()
                    GitHub.download(url, file, s.size) { pct ->
                        ensureActive()
                        if (pct != flow.value.percent) flow.update { if (it.phase == Phase.DOWNLOADING) it.copy(percent = pct) else it }
                    }
                    verify(app, file)?.let { throw UpdateException(it, "file") }
                }
                flow.update { it.copy(phase = Phase.READY, percent = 100, fails = 0) }
            } catch (e: UpdateException) {
                file.delete()
                ensureActive()
                broken(e.problem)
            } catch (e: CancellationException) {
                file.delete()
                throw e
            }
        }
    }

    private fun broken(problem: Problem) = flow.update { it.copy(phase = Phase.FAILED, problem = problem, fails = it.fails + 1) }

    fun cancel(c: Context) {
        job?.cancel()
        flow.update { it.copy(phase = Phase.IDLE, percent = 0, problem = null) }
        close(c)
    }

    /** Null se il file è un aggiornamento di Walkly con la stessa firma. Se la firma non si riesce a leggere, il file si rifiuta. */
    internal fun verify(c: Context, file: File): Problem? {
        val pm = c.packageManager
        @Suppress("DEPRECATION")
        val flags = PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        val new = pm.getPackageArchiveInfo(file.path, flags) ?: return Problem.CORRUPT
        val now = pm.getPackageInfo(c.packageName, flags)
        return judge(new, now, signers(new), current(now))
    }

    internal fun judge(new: PackageInfo, now: PackageInfo, signers: Set<String>, current: Set<String>): Problem? = when {
        new.packageName != now.packageName -> Problem.CORRUPT
        new.longVersionCode <= now.longVersionCode -> Problem.OLD
        // La chiave di oggi deve firmare anche il file nuovo, o esserne una precedente dichiarata.
        current.isEmpty() || !signers.containsAll(current) -> Problem.SIGNATURE
        else -> null
    }

    private fun current(p: PackageInfo): Set<String> = p.signingInfo?.apkContentsSigners.orEmpty().map { it.toCharsString() }.toSet()

    private fun signers(p: PackageInfo): Set<String> =
        current(p) + (p.signingInfo?.takeIf { !it.hasMultipleSigners() }?.signingCertificateHistory.orEmpty().map { it.toCharsString() })

    /** Passa il file ad Android, che chiede sempre conferma. */
    fun install(a: Activity) {
        if (!ApkProvider.file(a).isFile) return broken(Problem.CORRUPT)
        if (!a.packageManager.canRequestPackageInstalls()) return flow.update { it.copy(phase = Phase.PERMISSION) }
        flow.update { it.copy(phase = Phase.READY) }
        try {
            a.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(ApkProvider.uri(a), ApkProvider.MIME).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (e: RuntimeException) {
            broken(Problem.OTHER)
        }
    }

    // ---- In secondo piano

    private fun schedule(c: Context) {
        val wm = WorkManager.getInstance(c)
        if (flow.value.auto && flow.value.notify) wm.enqueueUniquePeriodicWork(
            WORK, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequest.Builder(UpdateWorker::class.java, 1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build(),
        ) else {
            wm.cancelUniqueWork(WORK)
            c.getSystemService(NotificationManager::class.java).cancel(NOTICE)
        }
    }

    internal suspend fun background(c: Context) = withContext(Dispatchers.Main.immediate) {
        load(c)
        if (!flow.value.auto || !flow.value.notify) return@withContext
        look(c, false, true)
        tell(c)
    }

    fun canNotify(c: Context) = Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Una notifica sola per ogni versione, e mai con l'app davanti: lì c'è già la finestra. */
    private fun tell(c: Context) {
        val p = prefs(c)
        val s = flow.value
        val told = p.getString("told", "").orEmpty()
        if (visible || !s.available || !canNotify(c) || told.isNotEmpty() && !UpdateRules.newer(s.latest, told)) return
        if (!UpdateRules.noticeDue(s.latest, p.getString("seen", "").orEmpty(), p.getLong("seenAt", 0L), System.currentTimeMillis())) return
        val l = Lang.ctx(c)
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, l.getString(R.string.app_updates), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val open = Intent(c, MainActivity::class.java).putExtra(EXTRA, true)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        nm.notify(
            NOTICE,
            Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_watch).setContentTitle(l.getString(R.string.update_title))
                .setContentText(l.getString(R.string.update_tap, s.latest)).setAutoCancel(true).setOnlyAlertOnce(true)
                .setContentIntent(PendingIntent.getActivity(c, NOTICE, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build(),
        )
        p.edit().putString("told", s.latest).apply()
    }

    fun settings(c: Context): Intent = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + c.packageName))
}

/** Il controllo in secondo piano, circa ogni ora, solo con la rete. */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Updater.background(applicationContext)
        return Result.success()
    }
}
