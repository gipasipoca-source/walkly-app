package it.valori.walkly.watch

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import it.valori.walkly.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * La sveglia che legge l'orologio con lo schermo spento: allora il telefono si addormenta e i timer normali si fermano.
 * Senza restrizioni di batteria Android la rispetta al minuto, altrimenti può ritardarla. A telefono fermo da tempo ne concede
 * di solito una ogni 9-10 minuti.
 */
class WatchTimer : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val c = context.applicationContext
        if (!WatchLink.remembered(c)) return
        set(c)
        // Il telefono resta sveglio solo per il tempo della lettura.
        val lock = c.getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "walkly:lettura")
        lock?.acquire(LIMIT + 10_000)
        WatchService.start(c)
        scope.launch {
            try {
                withTimeoutOrNull(LIMIT) { read(c) }
            } finally {
                if (lock?.isHeld == true) lock.release()
            }
        }
    }

    private suspend fun read(c: Context) {
        WatchLink.state.first { it.status == WatchStatus.READY }
        val before = WatchLink.state.value.syncedAt
        // Letto da poco, per esempio perché Walkly era aperta.
        if (System.currentTimeMillis() - before < period(c) / 2) return
        WatchLink.sync()
        WatchLink.state.first { it.syncedAt > before }
        // WatchService salva i dati e ridisegna il widget.
        delay(3_000)
    }

    companion object {
        private const val LIMIT = 60_000L
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        @Volatile private var next = 0L

        private const val QUIET = 120 * 60_000L

        /**
         * Ogni quanto si legge lo storico. Con "Sempre" i valori arrivano in tempo reale e lo storico li completa.
         * Con lo schermo spento da un po' si legge di rado: forse chi porta l'orologio dorme, e chiedergli di continuo i file
         * potrebbe spezzare il sonno che sta registrando. Quando lo schermo si riaccende si torna alla scelta fatta.
         */
        fun period(c: Context): Long {
            val chosen = (Settings.refresh(c).takeIf { it != Settings.REFRESH_ALWAYS } ?: 5) * 60_000L
            return if (WatchLink.dark()) maxOf(chosen, QUIET) else chosen
        }

        private fun intent(c: Context) = PendingIntent.getBroadcast(
            c, 0, Intent(c, WatchTimer::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        /** Mette la prossima sveglia; ne esiste sempre una sola. */
        fun set(c: Context) {
            val alarms = c.getSystemService(AlarmManager::class.java)
            val at = SystemClock.elapsedRealtime() + period(c)
            next = at
            // L'ora esatta è concessa solo a chi non ha restrizioni di batteria.
            val exact = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()
            try {
                if (exact) return alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, intent(c))
            } catch (e: SecurityException) {
                // Permesso cambiato proprio ora.
            }
            alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, intent(c))
        }

        /** Come [set], se non ce n'è già una in arrivo. */
        fun keep(c: Context) {
            if (SystemClock.elapsedRealtime() >= next) set(c)
        }

        fun cancel(c: Context) {
            next = 0L
            c.getSystemService(AlarmManager::class.java).cancel(intent(c))
        }
    }
}
