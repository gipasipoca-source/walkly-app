package it.valori.walkly

import android.health.connect.HealthConnectManager
import android.os.Build
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import kotlinx.coroutines.CancellationException
import it.valori.walkly.watch.WatchData
import it.valori.walkly.watch.WatchFiles
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.ZoneId
import kotlin.reflect.KClass

/**
 * Legge da Health Connect i dati dell'orologio scritti da Mi Fitness o da Better Mi Fitness Sync.
 * Le due app copiano gli stessi dati: per ogni dato e ogni giorno se ne usa una sola, mai la somma.
 * Non scrive niente e non usa la rete.
 */
class HealthRepository(context: Context) {
    private val c = context.applicationContext

    /** I permessi, uno per dato, nell'ordine in cui compaiono nella schermata Collegamento. */
    enum class Access(val label: Int, val permission: String, val type: KClass<out Record>? = null) {
        STEPS(R.string.steps, HealthPermission.getReadPermission(StepsRecord::class), StepsRecord::class),
        DISTANCE(R.string.distance, HealthPermission.getReadPermission(DistanceRecord::class), DistanceRecord::class),
        CALORIES(R.string.active_calories, HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class), ActiveCaloriesBurnedRecord::class),
        EXERCISE(R.string.exercise, HealthPermission.getReadPermission(ExerciseSessionRecord::class), ExerciseSessionRecord::class),
        SLEEP(R.string.sleep, HealthPermission.getReadPermission(SleepSessionRecord::class), SleepSessionRecord::class),
        HEART(R.string.heart_rate, HealthPermission.getReadPermission(HeartRateRecord::class), HeartRateRecord::class),
        RESTING(R.string.resting_hr, HealthPermission.getReadPermission(RestingHeartRateRecord::class), RestingHeartRateRecord::class),
        SPO2(R.string.spo2, HealthPermission.getReadPermission(OxygenSaturationRecord::class), OxygenSaturationRecord::class),
        BACKGROUND(R.string.background, HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND),
    }

    fun sdkStatus(): Int = HealthConnectClient.getSdkStatus(c)
    fun available(): Boolean = sdkStatus() == HealthConnectClient.SDK_AVAILABLE

    private fun client(): HealthConnectClient? =
        if (!available()) null else try {
            HealthConnectClient.getOrCreate(c)
        } catch (e: Exception) {
            null
        }

    suspend fun granted(): Set<String> = try {
        client()?.permissionController?.getGrantedPermissions() ?: emptySet()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptySet()
    }

    fun backgroundSupported(): Boolean = try {
        client()?.features?.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND) ==
            HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
    } catch (e: Exception) {
        false
    }

    /** Legge tutto: Health Connect più i dati presi direttamente dall'orologio. */
    suspend fun read(): Snapshot {
        val hc = healthConnect()
        readPhoneSteps()
        return merge(hc, WatchFiles.syncedAt(c), ZoneId.systemDefault())
    }

    private fun merge(s: Snapshot, synced: Long, zone: ZoneId): Snapshot {
        val watch = WatchFiles.load(c)
        val (meters, kcal) = perStep(watch)
        return watch.merge(s, synced, zone, PhoneSteps.load(c)).copy(stepMeters = meters, kcalPerStep = kcal)
    }

    /** La cronologia aggiornata: rifà gli ultimi 30 giorni con quello che si può ancora leggere e tiene gli altri come sono. */
    suspend fun diary(): List<DayLog> {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val ok = granted()
        readPhoneSteps(Diary.DAYS)
        val base = healthDays(today, zone, ok)
        val watch = WatchFiles.load(c, Diary.DAYS + 2L)
        val (meters, kcal) = perStep(watch)
        val read = watch.logs(base, PhoneSteps.load(c, month = true), Instant.now().epochSecond, zone, meters, kcal)
        return Diary.merge(Diary.load(c), read, base.any { it.steps != null }).also { Diary.save(c, it) }
    }

    /** I totali e le medie di ogni giorno secondo Health Connect. Fra le due app non si somma mai: vale la più aggiornata. */
    private suspend fun healthDays(today: LocalDate, zone: ZoneId, ok: Set<String>): List<DayLog> {
        val from = today.minusDays(Diary.DAYS - 1L)
        val client = client()
        if (client == null) return (0 until Diary.DAYS).map { DayLog(from.plusDays(it.toLong())) }
        val range = TimeRangeFilter.between(from.atStartOfDay(), today.plusDays(1).atStartOfDay())
        suspend fun <T : Any> top(a: Access, metric: AggregateMetric<T>, number: (T) -> Double) =
            days(a, ok) { biggest(daily(client, metric, range, ORIGINS, number), daily(client, metric, range, SYNC_ORIGINS, number)) }
        suspend fun beat(a: Access, metric: AggregateMetric<Long>) =
            days(a, ok) { daily(client, metric, range, ORIGINS + SYNC_ORIGINS) { it.toDouble() } }

        val steps = top(Access.STEPS, StepsRecord.COUNT_TOTAL) { it.toDouble() }
        val meters = top(Access.DISTANCE, DistanceRecord.DISTANCE_TOTAL) { it.inMeters }
        val kcal = top(Access.CALORIES, ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL) { it.inKilocalories }
        val active = top(Access.EXERCISE, ExerciseSessionRecord.EXERCISE_DURATION_TOTAL) { it.toMinutes().toDouble() }
        val bpm = beat(Access.HEART, HeartRateRecord.BPM_AVG)
        val low = beat(Access.HEART, HeartRateRecord.BPM_MIN)
        val high = beat(Access.HEART, HeartRateRecord.BPM_MAX)
        val resting = beat(Access.RESTING, RestingHeartRateRecord.BPM_AVG)
        val sleep = days(Access.SLEEP, ok) {
            nights(sleepSessions(client, from, Instant.now(), zone, SYNC_ORIGINS), zone) + nights(sleepSessions(client, from, Instant.now(), zone, ORIGINS), zone)
        }
        val spo2 = days(Access.SPO2, ok) {
            val found = HashMap<LocalDate, ArrayList<Double>>()
            all(client, OxygenSaturationRecord::class, TimeRangeFilter.between(from.atStartOfDay(zone).toInstant(), Instant.now()), ORIGINS + SYNC_ORIGINS) {
                found.getOrPut(it.time.atZone(zone).toLocalDate()) { ArrayList() } += it.percentage.value
            }
            found.mapValues { it.value.average() }
        }
        return (0 until Diary.DAYS).map { from.plusDays(it.toLong()) }.map { d ->
            DayLog(
                d, steps[d], meters = meters[d], kcal = kcal[d], activity = active[d], sleep = sleep[d],
                bpm = bpm[d], bpmLow = low[d], bpmHigh = high[d], resting = resting[d], spo2 = spo2[d],
            )
        }
    }

    /** Quanti metri e quante calorie attive vale un passo; null = non si sa. */
    private fun perStep(watch: WatchData): Pair<Double?, Double?> {
        val meters = watch.stepMeters() ?: Settings.height(c)?.let { it / 100.0 * STEP_OF_HEIGHT }
        val weight = Settings.weight(c)
        return meters to (if (meters == null || weight == null) null else weight * meters / 1000 * KCAL_PER_KG_KM)
    }

    /** I passi che Android conta con questo telefono, degli ultimi [days] giorni. Se la lettura fallisce resta quella di prima. */
    private suspend fun readPhoneSteps(days: Int = WEEK) {
        if (!Settings.phoneSteps(c) || Access.STEPS.permission !in granted()) return PhoneSteps.clear(c)
        val client = client() ?: return
        try {
            val from = LocalDate.now().minusDays(days - 1L).atStartOfDay(ZoneId.systemDefault()).toInstant()
            val range = TimeRangeFilter.between(from, Instant.now())
            val pieces = ArrayList<PhoneSteps.Piece>()
            all(client, StepsRecord::class, range) { r ->
                val origin = r.metadata.dataOrigin.packageName
                if (PhoneSteps.isPhone(origin)) pieces += PhoneSteps.Piece(r.startTime.epochSecond, r.endTime.epochSecond, r.count, origin)
            }
            PhoneSteps.of(pieces).save(c, month = days > WEEK)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Restano i passi dell'ultima lettura riuscita.
        }
    }

    /**
     * La lettura con Walkly chiusa. Senza il permesso di leggere Health Connect in background aggiorna solo i dati
     * dell'orologio, sopra all'ultima lettura salvata; null se non c'è niente da aggiornare.
     */
    suspend fun background(): Snapshot? {
        if (backgroundSupported() && Access.BACKGROUND.permission in granted()) return read()
        val synced = WatchFiles.syncedAt(c)
        if (synced == 0L) return null
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val none = Metric(Status.NO_DATA)
        val last = Snapshot.load(c)?.withoutPhone() ?: Snapshot(today, 0L, 0L, none, none, none, none, none, none, none, none, emptyList())
        val days = last.history.associateBy { it.date }
        val base = last.copy(
            readAt = System.currentTimeMillis(),
            history = (6L downTo 0L).map { today.minusDays(it) }.map { days[it] ?: Day(it, null, null, null) },
        )
        return merge(base, synced, zone)
    }

    /** Ogni dato è separato: se uno manca o fallisce, gli altri si vedono lo stesso. */
    private suspend fun healthConnect(): Snapshot {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val now = Instant.now()
        val client = client()
        if (client == null) {
            val off = Metric(Status.UNAVAILABLE)
            return Snapshot(today, now.toEpochMilli(), 0L, off, off, off, off, off, off, off, off, (6L downTo 0L).map { Day(today.minusDays(it), null, null, null) })
        }
        val ok = granted()
        val from = today.minusDays(6)
        val todayRange = TimeRangeFilter.between(today.atStartOfDay(), today.plusDays(1).atStartOfDay())
        // L'ultima misura: fino a 7 giorni fa si vede il valore con la sua data, se è più vecchia solo la data.
        // Health Connect fa leggere al massimo i 30 giorni prima del permesso.
        val recent = TimeRangeFilter.between(now.minus(Duration.ofDays(29)), now)
        fun measure(value: Double?, at: Instant?): Metric = when {
            value == null || at == null -> Metric(Status.NO_DATA)
            at.isBefore(now.minus(Duration.ofDays(7))) -> Metric(Status.NO_DATA, at = at.toEpochMilli())
            else -> Metric.of(value, at.toEpochMilli())
        }
        var dataAt = 0L
        fun seen(r: Record?) {
            if (r != null) dataAt = maxOf(dataAt, r.metadata.lastModifiedTime.toEpochMilli())
        }

        val steps = metric(Access.STEPS, ok) {
            latest(client, StepsRecord::class, todayRange).forEach { seen(it) }
            Metric.of(total(client, StepsRecord.COUNT_TOTAL, todayRange) { it.toDouble() })
        }
        val distance = metric(Access.DISTANCE, ok) {
            latest(client, DistanceRecord::class, todayRange).forEach { seen(it) }
            Metric.of(total(client, DistanceRecord.DISTANCE_TOTAL, todayRange) { it.inMeters })
        }
        val calories = metric(Access.CALORIES, ok) {
            latest(client, ActiveCaloriesBurnedRecord::class, todayRange).forEach { seen(it) }
            Metric.of(total(client, ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL, todayRange) { it.inKilocalories })
        }
        val active = metric(Access.EXERCISE, ok) {
            latest(client, ExerciseSessionRecord::class, todayRange).forEach { seen(it) }
            Metric.of(total(client, ExerciseSessionRecord.EXERCISE_DURATION_TOTAL, todayRange) { it.toMinutes().toDouble() })
        }
        val heart = metric(Access.HEART, ok) {
            // Un record contiene più battiti e i record delle due app si accavallano: conta il battito più recente
            // fra gli ultimi record di ciascuna.
            val records = latest(client, HeartRateRecord::class, recent)
            records.forEach { seen(it) }
            val s = records.flatMap { it.samples }.maxByOrNull { it.time }
            measure(s?.beatsPerMinute?.toDouble(), s?.time)
        }
        val resting = metric(Access.RESTING, ok) {
            val records = latest(client, RestingHeartRateRecord::class, recent)
            records.forEach { seen(it) }
            val r = records.maxByOrNull { it.time }
            measure(r?.beatsPerMinute?.toDouble(), r?.time)
        }
        val spo2 = metric(Access.SPO2, ok) {
            val records = latest(client, OxygenSaturationRecord::class, recent)
            records.forEach { seen(it) }
            val r = records.maxByOrNull { it.time }
            measure(r?.percentage?.value, r?.time)
        }

        val week = TimeRangeFilter.between(from.atStartOfDay(), today.plusDays(1).atStartOfDay())
        var nights: Map<LocalDate, Double> = emptyMap()
        val sleep = metric(Access.SLEEP, ok) {
            // Per ogni notte vale Mi Fitness; l'altra app serve solo per le notti che Mi Fitness non ha.
            for (origins in listOf(SYNC_ORIGINS, ORIGINS)) {
                val sessions = sleepSessions(client, from, now, zone, origins)
                sessions.maxByOrNull { it.endTime }?.let { seen(it) }
                nights = nights + nights(sessions, zone)
            }
            Metric.of(nights[today])
        }
        val stepDays = days(Access.STEPS, ok) { biggest(daily(client, StepsRecord.COUNT_TOTAL, week, ORIGINS) { it.toDouble() }, daily(client, StepsRecord.COUNT_TOTAL, week, SYNC_ORIGINS) { it.toDouble() }) }
        val bpmDays = days(Access.HEART, ok) { daily(client, HeartRateRecord.BPM_AVG, week, ORIGINS + SYNC_ORIGINS) { it.toDouble() } }

        val history = (0L..6L).map { i ->
            val d = from.plusDays(i)
            Day(d, stepDays[d], nights[d], bpmDays[d])
        }
        return Snapshot(
            today, now.toEpochMilli(), dataAt, steps, distance, calories, active, sleep, heart, resting, spo2, history,
        )
    }

    private suspend fun metric(a: Access, ok: Set<String>, block: suspend () -> Metric): Metric {
        if (a.permission !in ok) return Metric(Status.NOT_GRANTED)
        return try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            Metric(Status.NOT_GRANTED)
        } catch (e: Exception) {
            Metric(Status.FAILED)
        }
    }

    private suspend fun days(a: Access, ok: Set<String>, block: suspend () -> Map<LocalDate, Double>): Map<LocalDate, Double> {
        if (a.permission !in ok) return emptyMap()
        return try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyMap()
        }
    }

    /** Il totale del giorno: fra le due app vale la più grande, cioè la più aggiornata. Sommarle conterebbe due volte. */
    private suspend fun <T : Any> total(
        client: HealthConnectClient, metric: AggregateMetric<T>, range: TimeRangeFilter, number: (T) -> Double,
    ): Double? = listOf(ORIGINS, SYNC_ORIGINS)
        .mapNotNull { client.aggregate(AggregateRequest(setOf(metric), range, it))[metric] }
        .maxOfOrNull(number)

    private fun biggest(a: Map<LocalDate, Double>, b: Map<LocalDate, Double>): Map<LocalDate, Double> =
        (a.keys + b.keys).associateWith { maxOf(a[it] ?: 0.0, b[it] ?: 0.0) }

    /** Tutti i record di un tipo, una pagina alla volta. */
    private suspend fun <T : Record> all(client: HealthConnectClient, type: KClass<T>, range: TimeRangeFilter, origins: Set<DataOrigin> = emptySet(), use: (T) -> Unit) {
        var token: String? = null
        do {
            val page = client.readRecords(ReadRecordsRequest(type, range, origins, pageSize = 5000, pageToken = token))
            page.records.forEach(use)
            token = page.pageToken
        } while (!token.isNullOrEmpty())
    }

    private suspend fun <T : Any> daily(
        client: HealthConnectClient, metric: AggregateMetric<T>, range: TimeRangeFilter, origins: Set<DataOrigin>, number: (T) -> Double,
    ): Map<LocalDate, Double> {
        val out = HashMap<LocalDate, Double>()
        for (g in client.aggregateGroupByPeriod(AggregateGroupByPeriodRequest(setOf(metric), range, Period.ofDays(1), origins))) {
            g.result[metric]?.let { out[g.startTime.toLocalDate()] = number(it) }
        }
        return out
    }

    /** L'ultimo record di ciascuna delle due app. */
    private suspend fun <T : Record> latest(client: HealthConnectClient, type: KClass<T>, range: TimeRangeFilter): List<T> =
        listOf(ORIGINS, SYNC_ORIGINS).mapNotNull {
            client.readRecords(ReadRecordsRequest(type, range, it, ascendingOrder = false, pageSize = 1)).records.firstOrNull()
        }

    private suspend fun sleepSessions(client: HealthConnectClient, from: LocalDate, now: Instant, zone: ZoneId, origins: Set<DataOrigin>): List<SleepSessionRecord> {
        val range = TimeRangeFilter.between(from.minusDays(1).atTime(12, 0).atZone(zone).toInstant(), now)
        val out = ArrayList<SleepSessionRecord>()
        var token: String? = null
        do {
            val page = client.readRecords(ReadRecordsRequest(SleepSessionRecord::class, range, origins, pageToken = token))
            out.addAll(page.records)
            token = page.pageToken
        } while (!token.isNullOrEmpty())
        return out
    }

    companion object {
        private const val WEEK = 7

        /** Costo di un chilometro in piano oltre al riposo, per kg: 0,1 ml di ossigeno al metro (formula ACSM), 5 kcal al litro. */
        private const val KCAL_PER_KG_KM = 0.5

        /** Quanto è lungo in media un passo rispetto all'altezza. */
        private const val STEP_OF_HEIGHT = 0.414

        /** Mi Fitness: versione internazionale e versione cinese. */
        val MI_FITNESS = listOf("com.xiaomi.wearable", "com.mi.health")
        private val ORIGINS = MI_FITNESS.map { DataOrigin(it) }.toSet()

        /** Better Mi Fitness Sync: copia in Health Connect gli stessi dati dell'orologio, compreso il battito. */
        const val MI_SYNC = "com.bettermifitness.sync"
        private val SYNC_ORIGINS = setOf(DataOrigin(MI_SYNC))
        private const val HC_PACKAGE = "com.google.android.apps.healthdata"

        private val AWAKE = setOf(
            SleepSessionRecord.STAGE_TYPE_AWAKE,
            SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
            SleepSessionRecord.STAGE_TYPE_OUT_OF_BED,
        )

        /** A quale notte appartiene un sonno; null se è un riposo del pomeriggio. */
        fun nightOf(start: LocalDateTime, end: LocalDateTime): LocalDate? {
            val night = if (start.hour >= 12) start.toLocalDate().plusDays(1) else start.toLocalDate()
            return night.takeUnless { end.toLocalDate() != night && start.hour in 12..17 }
        }

        /**
         * Minuti dormiti per notte. Una notte appartiene al giorno del risveglio e va da mezzogiorno a mezzogiorno,
         * così i riposi del pomeriggio non si sommano. I minuti svegli non contano.
         */
        fun nights(sessions: List<SleepSessionRecord>, zone: ZoneId): Map<LocalDate, Double> {
            val out = HashMap<LocalDate, Double>()
            for (s in sessions) {
                val night = nightOf(LocalDateTime.ofInstant(s.startTime, zone), LocalDateTime.ofInstant(s.endTime, zone)) ?: continue
                val total = Duration.between(s.startTime, s.endTime)
                val awake = s.stages.filter { it.stage in AWAKE }
                    .fold(Duration.ZERO) { sum, x -> sum.plus(Duration.between(x.startTime, x.endTime)) }
                val minutes = total.minus(awake).toMinutes()
                if (minutes > 0) out[night] = (out[night] ?: 0.0) + minutes
            }
            return out
        }

        fun healthConnectSettings(): Intent = Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)

        /** La pagina dei permessi della sola Walkly: c'è da Android 14. */
        fun walklyPermissions(c: Context): Intent? =
            if (Build.VERSION.SDK_INT < 34) null
            else Intent(HealthConnectManager.ACTION_MANAGE_HEALTH_PERMISSIONS).putExtra(Intent.EXTRA_PACKAGE_NAME, c.packageName)

        fun installHealthConnect(): Intent =
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$HC_PACKAGE&url=healthconnect%3A%2F%2Fonboarding"))
                .setPackage("com.android.vending")
    }
}
