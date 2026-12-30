package it.valori.walkly.watch

import android.Manifest
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import it.valori.walkly.Format
import it.valori.walkly.HealthRepository
import it.valori.walkly.Lang
import it.valori.walkly.MainActivity
import it.valori.walkly.R
import it.valori.walkly.Settings
import it.valori.walkly.Snapshot
import it.valori.walkly.widget.StepsWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Tiene vivo il collegamento con l'orologio anche con Walkly chiusa: se cade lo riapre, a ogni lettura dello storico
 * aggiorna il widget. Android chiede una notifica fissa. Si ferma quando si preme Scollega.
 */
class WatchService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var retry: Job? = null
    private var failures = 0

    private val bluetooth = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, 0) == BluetoothAdapter.STATE_ON) again(2)
        }
    }

    private val saving = Mutex()

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val unlocked = intent.action == Intent.ACTION_USER_PRESENT
            val on = unlocked || intent.action == Intent.ACTION_SCREEN_ON
            val rested = WatchLink.screen(on, !unlocked && getSystemService(KeyguardManager::class.java).isKeyguardLocked)
            if (!unlocked) scope.launch(Dispatchers.IO) { PhoneUse.screen(this@WatchService, on) }
            if (rested) WatchLink.wake(this@WatchService)
            if (on) {
                WatchTimer.set(this@WatchService)
                scope.launch { follow() }
            }
        }
    }

    /** Porta nel widget i valori in tempo reale. Falso se non serve: Walkly è aperta, o non si è scelto "Sempre". */
    private suspend fun follow(): Boolean {
        val w = WatchLink.state.value
        if (WatchLink.visible || w.liveAt == 0L || Settings.refresh(this) != Settings.REFRESH_ALWAYS) return false
        saving.withLock {
            Snapshot.load(this)?.forToday()?.live(w)?.save(this)
            StepsWidget.updateAll(this)
        }
        return true
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, Lang.s(this, R.string.watch_channel), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
        )
        // L'accensione del Bluetooth è un avviso del sistema: nessun'altra app può mandarlo.
        registerReceiver(bluetooth, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
        scope.launch {
            WatchLink.state.map { Triple(it.status, it.battery, it.syncedAt) }.distinctUntilChanged().collect { (status, _, _) ->
                show()
                when (status) {
                    WatchStatus.READY -> failures = 0
                    WatchStatus.LOST, WatchStatus.NO_CONNECTION, WatchStatus.NO_ANSWER ->
                        again(PAUSES[failures.coerceAtMost(PAUSES.lastIndex)]).also { failures++ }
                    else -> Unit
                }
            }
        }
        registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_ON).apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        })
        // Il servizio può partire quando lo schermo è già spento.
        val lit = getSystemService(PowerManager::class.java).isInteractive
        if (lit) {
            WatchLink.screen(true)
            PhoneUse.screen(this, true)
        } else WatchLink.startedDark()
        scope.launch {
            WatchLink.state.map { it.syncedAt }.distinctUntilChanged().collect {
                if (it > 0 && !WatchLink.visible) saving.withLock {
                    HealthRepository(this@WatchService).background()?.forToday()?.live(WatchLink.state.value)?.save(this@WatchService)
                    StepsWidget.updateAll(this@WatchService)
                }
                if (it > 0) GoalNotice.check(this@WatchService)
            }
        }
        scope.launch {
            WatchLink.state.map { it.steps }.distinctUntilChanged().conflate().collect {
                GoalNotice.check(this@WatchService)
                delay(LIVE_EVERY)
            }
        }
        // Con "Sempre" i valori arrivano di continuo: il widget li segue solo a schermo acceso, e si rimette in pari quando si accende.
        scope.launch {
            WatchLink.state.map { Triple(it.steps, it.heartRate, it.calories) }.distinctUntilChanged().conflate().collect {
                if (getSystemService(PowerManager::class.java).isInteractive && follow()) delay(LIVE_EVERY)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            }
        } catch (e: Exception) {
            // Permesso Bluetooth tolto, o Android non lo consente adesso: si riparte alla prossima apertura.
            stopSelf()
            return START_NOT_STICKY
        }
        if (!WatchLink.remembered(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        WatchTimer.keep(this)
        again(0)
        return START_STICKY
    }

    private fun again(seconds: Long) {
        retry?.cancel()
        retry = scope.launch {
            delay(seconds * 1000)
            WatchLink.resume(this@WatchService)
        }
    }

    private fun show() {
        getSystemService(NotificationManager::class.java).notify(ID, notification())
    }

    private fun notification(): Notification {
        val w = WatchLink.state.value
        val ready = w.status == WatchStatus.READY
        val text = listOfNotNull(
            w.battery?.takeIf { ready }?.let { Lang.s(this, R.string.watch_battery) + " $it%" },
            w.syncedAt.takeIf { it > 0 }?.let { Lang.s(this, R.string.w_time, Format.stamp(this, it)) },
        ).joinToString(" · ")
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_watch)
            .setContentTitle(Lang.s(this, if (ready) R.string.watch_on_title else R.string.watch_wait_title))
            .setContentText(text)
            .setContentIntent(PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setLocalOnly(true)
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        unregisterReceiver(bluetooth)
        unregisterReceiver(screen)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "watch"
        private const val ID = 1
        private const val LIVE_EVERY = 15_000L

        /** Attese fra un tentativo e l'altro, in secondi: sempre più lunghe per non consumare batteria. */
        private val PAUSES = longArrayOf(10, 30, 60, 120, 300, 600)

        /** Avvia il collegamento in background, se un orologio è stato collegato e Android lo consente in questo momento. */
        fun start(c: Context) {
            if (!WatchLink.remembered(c) || !WatchKey.exists(c) || !WatchLink.allowed(c)) return
            try {
                c.startForegroundService(Intent(c, WatchService::class.java))
            } catch (e: Exception) {
                // Android a volte vieta l'avvio con l'app chiusa: riprova il controllo ogni 30 minuti.
            }
        }

        fun stop(c: Context) {
            WatchTimer.cancel(c)
            c.stopService(Intent(c, WatchService::class.java))
        }
    }
}

/** Riavvia il collegamento quando il telefono si accende, Walkly si aggiorna o l'orologio torna vicino. */
class WatchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, BluetoothDevice.ACTION_ACL_CONNECTED -> WatchService.start(context)
        }
    }
}
