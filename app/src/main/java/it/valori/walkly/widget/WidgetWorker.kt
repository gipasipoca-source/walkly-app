package it.valori.walkly.widget

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import it.valori.walkly.HealthRepository
import it.valori.walkly.watch.GoalNotice
import it.valori.walkly.watch.WatchFiles
import it.valori.walkly.watch.Weather
import it.valori.walkly.watch.WatchLink
import it.valori.walkly.watch.WatchService
import it.valori.walkly.watch.WatchTimer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

/**
 * Ogni 30 minuti controlla il collegamento con l'orologio, legge i dati nuovi e ridisegna il widget.
 * Senza orologio e senza il permesso di leggere Health Connect in background non tocca i valori salvati.
 */
class WidgetWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (WatchLink.remembered(applicationContext)) {
            WatchService.start(applicationContext)
            // Finché questo lavoro è in corso il telefono resta sveglio: il tempo per leggere lo storico.
            val before = WatchFiles.syncedAt(applicationContext)
            // Di notte vale la stessa regola delle altre letture: di rado.
            if (!WatchLink.dark() || System.currentTimeMillis() - before >= WatchTimer.period(applicationContext)) {
                WatchLink.sync()
                withTimeoutOrNull(60_000) { WatchLink.state.first { it.syncedAt > before } }
            }
        }
        withTimeoutOrNull(45_000) { Weather.update(applicationContext) }
        HealthRepository(applicationContext).background()?.save(applicationContext)
        GoalNotice.check(applicationContext)
        StepsWidget.updateAll(applicationContext)
        return Result.success()
    }

    companion object {
        private const val NAME = "widget"

        fun schedule(c: Context) {
            WorkManager.getInstance(c).enqueueUniquePeriodicWork(
                NAME, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequest.Builder(WidgetWorker::class.java, 30, TimeUnit.MINUTES).build(),
            )
        }

        fun cancel(c: Context) {
            WorkManager.getInstance(c).cancelUniqueWork(NAME)
        }
    }
}
