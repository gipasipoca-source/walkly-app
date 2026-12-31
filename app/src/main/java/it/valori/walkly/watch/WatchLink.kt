// Walkly: Copyright (C) 2026 gipasipoca-source e autori di Gadgetbridge. Licenza AGPL-3.0-or-later, vedi LICENSE.
package it.valori.walkly.watch

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.text.format.DateFormat
import it.valori.walkly.Lang
import it.valori.walkly.Settings
import it.valori.walkly.Metric
import it.valori.walkly.Snapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

enum class WatchStatus { OFF, CONNECTING, AUTHENTICATING, READY, NO_CONNECTION, NO_ANSWER, WRONG_KEY, REFUSED, OLD_PROTOCOL, LOST }

/** Un allenamento in corso sull'orologio. I valori sono null finché l'orologio non li manda. */
data class LiveSport(
    val type: Int?,
    val step: Step,
    /** Avviato da Walkly: solo allora si comanda da qui. */
    val here: Boolean,
    /** Quando è iniziato il tratto in corso, e quanto sono durati quelli prima di una pausa. */
    val since: Long,
    val before: Long = 0L,
    val heartRate: Int? = null,
    val calories: Int? = null,
    val steps: Int? = null,
    val meters: Int? = null,
) {
    /** ASKED = l'orologio non ha ancora risposto; SILENT = non ha risposto in tempo. */
    enum class Step { ASKED, SILENT, RUNNING, PAUSED, ENDING }

    fun seconds(now: Long) = ((before + if (step == Step.PAUSED) 0L else maxOf(0L, now - since)) / 1000).toInt()

    /** Dopo quello che ha detto l'orologio: 0 inizio, 1 pausa, 2 ripresa. */
    fun after(told: Int, now: Long) = when {
        step == Step.ENDING -> this
        told == 1 -> if (step == Step.PAUSED) this else copy(step = Step.PAUSED, before = before + maxOf(0L, now - since))
        step == Step.RUNNING -> this
        step == Step.PAUSED -> if (told == 2) copy(step = Step.RUNNING, since = now) else this
        else -> copy(step = Step.RUNNING, since = now)
    }
}

/** Quello che si sa dell'orologio adesso. null = non ancora ricevuto. */
data class WatchState(
    val status: WatchStatus = WatchStatus.OFF,
    val heartRate: Int? = null,
    val heartAt: Long = 0L,
    val battery: Int? = null,
    /** Le letture della batteria; null = non ancora lette in questa apertura. */
    val power: Battery? = null,
    /** Quando è arrivato l'ultimo messaggio in tempo reale; 0 = mai. */
    val liveAt: Long = 0L,
    val steps: Int? = null,
    val calories: Int? = null,
    val firmware: String? = null,
    /** Al polso o no; null = l'orologio non l'ha detto. [wornPushed] = avvisa da solo quando cambia. */
    val worn: Boolean? = null,
    val wornPushed: Boolean = false,
    val wornAt: Long = 0L,
    /** L'orologio stesso avvisa solo quando è al polso; null = non l'ha detto. */
    val wornRule: Boolean? = null,
    /** Stress misurato tutto il giorno; null = l'orologio non l'ha detto. */
    val stressAllDay: Boolean? = null,
    /** Misura automatica dell'ossigeno; null = l'orologio non l'ha detto. */
    val oxygen: OxygenSetting? = null,
    /** Le sveglie dell'orologio; null = non ancora arrivate. */
    val alarms: AlarmList? = null,
    val alarmChange: AlarmChange = AlarmChange.NONE,
    /** null = non ancora letto. */
    val faces: List<WatchFace>? = null,
    val faceChange: FaceChange = FaceChange.NONE,
    /** L'ultima installazione di una watchface; null = nessuna. */
    val faceInstall: FaceInstall? = null,
    /** Allenamento in corso; null = nessuno. */
    val sport: LiveSport? = null,
    /** Storico in arrivo: file già letti e file in tutto; 0 = nessuna lettura in corso. */
    val syncDone: Int = 0,
    val syncTotal: Int = 0,
    /** Quando è finita l'ultima lettura dello storico; 0 = mai. */
    val syncedAt: Long = 0L,
    /** I passaggi del collegamento, per capire dove si ferma. Mai chiavi, indirizzi o numeri di serie. */
    val log: List<String> = emptyList(),
    /** Come misura cuore e sonno; null = l'orologio non l'ha detto. */
    val heart: HeartSetting? = null,
    /** Promemoria per rilassarsi; null = l'orologio non l'ha detto. */
    val relax: Boolean? = null,
    /** Always-on display e solleva per attivare; null = l'orologio non l'ha detto. */
    val always: ScreenTiming? = null,
    val raise: ScreenTiming? = null,
) {
    val liveDay: LocalDate? get() = if (liveAt == 0L) null else Instant.ofEpochMilli(liveAt).atZone(ZoneId.systemDefault()).toLocalDate()
    val busy get() = status == WatchStatus.CONNECTING || status == WatchStatus.AUTHENTICATING
}

/** I valori in tempo reale sopra a quelli già letti: il battito se è più recente, i totali di oggi se sono più grandi. */
fun Snapshot.live(w: WatchState): Snapshot {
    fun bigger(m: Metric, v: Int?) = if (v == null || v <= (m.value ?: 0.0)) m else Metric.of(v.toDouble())
    val today = w.liveDay == day
    // Con i passi del telefono il contatore dell'orologio aggiorna la sua parte, non il totale.
    val share = phone?.let { p -> if (today && w.steps != null) p.copy(watch = maxOf(p.watch ?: 0.0, w.steps.toDouble())) else p }
    return copy(
        steps = if (!today) steps else if (share != null && share.extra > 0) Metric.of(share.total) else bigger(steps, w.steps),
        phone = share,
        calories = if (today) bigger(calories, w.calories) else calories,
        heart = if (w.heartRate != null && w.heartAt > heart.at) Metric.of(w.heartRate.toDouble(), w.heartAt) else heart,
        dataAt = maxOf(dataAt, w.liveAt),
    )
}

/** Collegamento diretto con l'orologio, via Bluetooth classico. Con Walkly chiusa lo tiene vivo WatchService. */
@SuppressLint("MissingPermission")
object WatchLink {
    private val SERIAL_PORT = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private const val DARK = 10 * 60_000L
    private val CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss")
    private val NAME = Regex("^redmi watch 6( nfc)?( [0-9a-f]{4})?$", RegexOption.IGNORE_CASE)

    private val mutable = MutableStateFlow(WatchState())
    val state: StateFlow<WatchState> = mutable.asStateFlow()
    private var current: Connection? = null

    /** Walkly è sullo schermo. Solo allora l'orologio misura il battito in continuo, a meno che non si scelga "Sempre": consuma la sua batteria. */
    @Volatile var visible = false
        private set

    fun visible(value: Boolean) {
        if (visible == value) return
        visible = value
        current?.follow()
    }

    /** Da quando lo schermo del telefono è spento, in millisecondi dall'accensione del telefono; 0 = è acceso. */
    @Volatile private var darkSince = 0L

    /**
     * [locked] = lo schermo è acceso ma il telefono è ancora bloccato: dopo un lungo riposo può essere una notifica o uno
     * sguardo all'ora, e il riposo continua fino allo sblocco. Vero se il riposo finisce adesso.
     */
    fun screen(on: Boolean, locked: Boolean = false): Boolean {
        val was = dark()
        if (was && (!on || locked)) return false
        if (on) darkSince = 0L else if (darkSince == 0L) darkSince = SystemClock.elapsedRealtime()
        current?.follow()
        return was
    }

    /** Il servizio parte a schermo già spento: non si sa da quanto, quindi si riposa subito. */
    internal fun startedDark() {
        darkSince = maxOf(1L, SystemClock.elapsedRealtime() - DARK)
    }

    /** Il telefono non si usa da un po': forse chi porta l'orologio dorme. */
    internal fun dark(): Boolean = darkSince != 0L && SystemClock.elapsedRealtime() - darkSince >= DARK

    /**
     * Durante il riposo Walkly non chiede niente all'orologio, così registra il sonno a modo suo: né storico, né battito
     * continuo, né meteo. Restano notifiche, chiamate e il collegamento. L'orologio conserva i dati, che si leggono allo sblocco.
     */
    internal fun resting(): Boolean = dark() && !visible && state.value.sport?.here != true

    /** Il riposo è finito: si legge subito tutto quello che manca. */
    internal fun wake(c: Context) {
        if (state.value.status == WatchStatus.READY) sync() else resume(c)
        Weather.refresh(c)
    }

    /** È cambiata la scelta di quanto spesso leggere. */
    fun follow() {
        current?.follow()
    }

    /** Il ricevitore delle notifiche di Android, quando è attivo. */
    @Volatile internal var phone: WatchNotifications? = null

    /** false se l'orologio non è collegato: una notifica vecchia non si manda in ritardo. */
    internal fun notify(n: WatchNotice): Boolean = whenReady { it.notify(n) }
    fun oxygenMode(mode: Int) = whenReady { it.oxygenMode(mode) }
    fun stressAllDay(on: Boolean) = whenReady { it.stressAllDay(on) }
    fun relax(on: Boolean) = whenReady { it.relax(on) }
    fun heart(edit: (HeartSetting) -> HeartSetting) = whenReady { it.heart(edit) }
    fun askScreen() = whenReady { it.askScreen() }
    fun always(t: ScreenTiming) = whenReady { it.always(t) }
    fun raise(t: ScreenTiming) = whenReady { it.raise(t) }
    fun askAlarms() = whenReady { it.askAlarms() }
    fun askFaces() = whenReady { it.askFaces() }

    /** Rende attiva una watchface già sull'orologio. */
    fun face(id: String) {
        if (state.value.status == WatchStatus.READY) current?.face(id)
    }

    /** Toglie una watchface dall'orologio, dopo la conferma dell'utente. */
    fun removeFace(id: String) {
        if (state.value.status == WatchStatus.READY) current?.removeFace(id)
    }

    /** [before] null = nuova sveglia, [after] null = da eliminare. */
    fun alarm(before: WatchAlarm?, after: WatchAlarm?) {
        if (state.value.status == WatchStatus.READY) current?.alarm(before, after)
    }

    fun startSport(type: Int) {
        if (state.value.status == WatchStatus.READY && state.value.sport == null) current?.startSport(type)
    }

    /** 1 pausa, 2 ripresa, 3 fine. */
    fun changeSport(step: Int) {
        if (state.value.status == WatchStatus.READY) current?.changeSport(step)
    }

    /** "Solo al polso" scelto dall'utente: lo fa rispettare l'orologio, appena è collegato. */
    fun wornOnly(c: Context, on: Boolean) {
        NoticeSettings.setWornOnly(c, on)
        whenReady { it.wornRule(on) }
    }
    internal fun askWorn() = whenReady { it.askWorn() }
    internal fun weather(w: WatchWeather) = whenReady { it.weather(w) }
    internal fun withdraw(id: Int, pkg: String, key: String?) = whenReady { it.withdraw(id, pkg, key) }
    internal fun call(who: String, number: String) =
        whenReady { it.notify(WatchNotice(0, "phone", "phone", who, number, System.currentTimeMillis(), null), call = true) }
    internal fun endCall() = whenReady { it.withdraw(0, "phone", null) }

    private fun whenReady(task: (WatchSession) -> Unit): Boolean {
        if (state.value.status != WatchStatus.READY) return false
        (current ?: return false).talk(task)
        return true
    }

    fun remembered(c: Context): Boolean = prefs(c).contains("device")

    fun allowed(c: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private fun adapter(c: Context) = c.getSystemService(BluetoothManager::class.java)?.adapter

    fun bluetoothOn(c: Context): Boolean = adapter(c)?.isEnabled == true

    /** I Redmi Watch 6 abbinati nel Bluetooth di Android; se non se ne riconosce nessuno, tutti i dispositivi abbinati. */
    fun candidates(c: Context): List<BluetoothDevice> {
        if (!allowed(c)) return emptyList()
        val all = try {
            adapter(c)?.bondedDevices?.toList() ?: emptyList()
        } catch (e: SecurityException) {
            emptyList()
        }
        return all.filter { NAME.matches(it.name ?: "") }.ifEmpty { all.sortedBy { it.name ?: "" } }
    }

    @Synchronized
    fun connect(c: Context, device: BluetoothDevice) {
        val key = WatchKey.load(c) ?: return
        current?.close()
        prefs(c).edit().putString("device", device.address).apply()
        val old = mutable.value
        // Un allenamento avviato da Walkly continua dopo una breve interruzione; degli altri non si sa più niente.
        mutable.value = old.copy(status = WatchStatus.CONNECTING, sport = old.sport?.takeIf { it.here }, worn = null, wornRule = null, stressAllDay = null, oxygen = null, heart = null, relax = null, always = null, raise = null, alarms = null, alarmChange = AlarmChange.NONE, faces = null, faceChange = FaceChange.NONE, faceInstall = old.faceInstall?.lost(), wornPushed = false, wornAt = 0L, syncDone = 0, syncTotal = 0, syncedAt = WatchFiles.syncedAt(c), log = emptyList())
        current = Connection(c.applicationContext, device, key).also { it.open() }
    }

    /** Riapre il collegamento con l'orologio usato l'ultima volta, se non è stato scollegato a mano. */
    @Synchronized
    fun resume(c: Context) {
        val address = prefs(c).getString("device", null) ?: return
        if (state.value.busy || state.value.status == WatchStatus.READY || !bluetoothOn(c)) return
        candidates(c).firstOrNull { it.address == address }?.let { connect(c, it) }
    }

    /** Scollegato a mano: Walkly non si ricollega finché non si preme di nuovo Collega. */
    fun forget(c: Context) {
        prefs(c).edit().remove("device").apply()
        WatchService.stop(c)
        disconnect()
    }

    /** Manda all'orologio una watchface scelta e confermata dall'utente. */
    fun install(face: FaceFile) {
        if (state.value.status == WatchStatus.READY) current?.install(face)
    }

    /** L'esito è stato visto, o si sceglie un altro file. */
    fun installSeen() = mutable.update { if (it.faceInstall?.busy == true) it else it.copy(faceInstall = null) }

    fun sync() {
        current?.sync()
    }

    private fun prefs(c: Context) = c.getSharedPreferences("watch", Context.MODE_PRIVATE)

    @Synchronized
    fun disconnect() {
        current?.close()
        current = null
        mutable.update { if (it.busy || it.status == WatchStatus.READY) it.copy(status = WatchStatus.OFF, faceInstall = it.faceInstall?.lost()) else it }
    }

    /** Un collegamento. Tutta la conversazione passa dal thread di [work]; [open] e la lettura ne usano un altro. */
    private class Connection(private val c: Context, private val device: BluetoothDevice, key: ByteArray) : WatchSession.Events {
        private val work: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()
        @Volatile private var closed = false
        @Volatile private var socket: BluetoothSocket? = null
        private val session = WatchSession(
            key, Build.MODEL, Build.VERSION.SDK_INT, Lang.locale(c).language.take(2).uppercase(),
            DateFormat.is24HourFormat(c), ::write, this,
        )

        private fun change(f: (WatchState) -> WatchState) {
            if (!closed) mutable.update(f)
        }

        /** Con l'ora; un passaggio uguale al precedente non si ripete. */
        override fun note(text: String) = change {
            if (it.log.lastOrNull()?.substringAfter(' ') == text) it
            else it.copy(log = (it.log + (LocalTime.now().format(CLOCK) + " " + text)).takeLast(60))
        }

        fun sync() = run {
            askedAt = System.currentTimeMillis()
            if (session.ready) session.askBattery()
            session.sync()
        }
        fun talk(task: (WatchSession) -> Unit) = run { task(session) }
        fun alarm(before: WatchAlarm?, after: WatchAlarm?) = run {
            session.alarm(before, after)?.let { e ->
                change { it.copy(alarmChange = AlarmChange.WAITING) }
                later(3) { session.checkAlarm(e, false) }
                later(6) { session.checkAlarm(e, false) }
                later(10) { session.checkAlarm(e, true) }
            }
        }
        fun face(id: String) = run {
            if (session.face(id)) {
                change { it.copy(faceChange = FaceChange.WAITING) }
                later(2) { session.checkFace(id, false) }
                later(5) { session.checkFace(id, false) }
                later(9) { session.checkFace(id, true) }
            }
        }
        fun removeFace(id: String) = run {
            if (session.removeFace(id)) {
                change { it.copy(faceChange = FaceChange.REMOVING) }
                later(2) { session.checkRemoved(id, false) }
                later(5) { session.checkRemoved(id, false) }
                later(9) { session.checkRemoved(id, true) }
            }
        }
        private var sendingLock: PowerManager.WakeLock? = null

        fun install(face: FaceFile) = run {
            if (session.install(face)) {
                // Con lo schermo spento l'invio non deve fermarsi a metà.
                sendingLock = c.getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "walkly:watchface")
                    ?.apply { acquire(20 * 60_000L) }
            } else {
                change { it.copy(faceInstall = FaceInstall(FaceInstall.Step.FAILED)) }
            }
        }

        private fun unlock() {
            sendingLock?.let { if (it.isHeld) it.release() }
            sendingLock = null
        }
        fun follow() = run { session.live(liveNeeded()) }

        /** Durante un allenamento di Walkly il battito serve anche a schermo spento. */
        private fun liveNeeded() = visible || (Settings.refresh(c) == Settings.REFRESH_ALWAYS && !dark()) || state.value.sport?.here == true

        private var pulse = 0
        private var awake: PowerManager.WakeLock? = null

        fun startSport(type: Int) = run {
            if (session.ready && state.value.sport == null) {
                change { it.copy(sport = LiveSport(type, LiveSport.Step.ASKED, true, System.currentTimeMillis())) }
                note("allenamento: avvio chiesto da Walkly, tipo $type")
                session.sportHere = true
                session.sport(type, 0)
                carry()
                later(10) {
                    if (state.value.sport?.step == LiveSport.Step.ASKED) {
                        note("allenamento: l'orologio non ha risposto")
                        change { it.copy(sport = it.sport?.copy(step = LiveSport.Step.SILENT)) }
                    }
                }
            }
        }

        /** Tiene vivo l'allenamento avviato da Walkly, anche dopo essersi ricollegati. */
        private fun carry() {
            session.sportHere = true
            session.live(true)
            // Con lo schermo spento il telefono si addormenterebbe e l'orologio resterebbe senza notizie.
            awake = c.getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "walkly:allenamento")
                ?.apply { acquire(6 * 3_600_000L) }
            beat(++pulse, 0)
        }

        /** L'orologio mostra i valori che riceve e chiude l'allenamento se non sente più il telefono. */
        private fun beat(id: Int, n: Int) {
            val s = state.value.sport
            if (id != pulse || s == null || !s.here || s.step == LiveSport.Step.ENDING) return
            if (n < 10 || n % 5 == 0) session.sportStats(s.seconds(System.currentTimeMillis()), s.heartRate, s.calories, s.meters)
            if (n > 0 && n % 24 == 0 && s.step == LiveSport.Step.RUNNING) s.type?.let { session.sport(it, 0) }
            later(1) { beat(id, n + 1) }
        }

        fun changeSport(step: Int) = run {
            val s = state.value.sport
            val type = s?.type
            if (session.ready && s != null && s.here && type != null) {
                if (step != 3) {
                    session.sport(type, step)
                } else if (s.step != LiveSport.Step.ENDING) {
                    change { it.copy(sport = s.copy(step = LiveSport.Step.ENDING)) }
                    // L'orologio ignora la fine se segue troppo da vicino il messaggio precedente.
                    session.sport(type, 1)
                    later(1) { session.sport(type, 3) }
                    later(5) { if (state.value.sport?.step == LiveSport.Step.ENDING) sportOver() }
                }
            }
        }

        private fun sportOver() {
            change { it.copy(sport = null) }
            rest()
            session.sportHere = false
            session.live(visible)
            // Il file può essere pronto qualche istante dopo la fine.
            later(20) { session.sync() }
        }

        private fun rest() {
            pulse++
            awake?.let { if (it.isHeld) it.release() }
            awake = null
        }

        override fun sport(step: Int, type: Int?) {
            val now = System.currentTimeMillis()
            if (step == 3) {
                // Con la pausa e la fine appena chieste, la risposta chiude; e chiude anche se l'ha finito l'orologio.
                if (state.value.sport != null) sportOver()
            } else {
                change { it.copy(sport = (it.sport ?: LiveSport(type, LiveSport.Step.ASKED, false, now)).after(step, now)) }
            }
        }

        override fun sportStats(heartRate: Int?, calories: Int?, steps: Int?, meters: Int?) = change {
            val now = System.currentTimeMillis()
            val valid = heartRate?.takeIf { bpm -> bpm in 30..240 }
            val s = it.sport ?: LiveSport(null, LiveSport.Step.ASKED, false, now)
            val going = if (s.step == LiveSport.Step.ASKED || s.step == LiveSport.Step.SILENT) s.after(0, now) else s
            it.copy(sport = going.copy(
                heartRate = valid ?: s.heartRate, calories = calories ?: s.calories, steps = steps ?: s.steps, meters = meters ?: s.meters,
            ))
        }

        fun open() {
            Thread({
                // Appena chiuso un collegamento l'orologio ne rifiuta un altro per qualche istante: tre tentativi.
                for (attempt in 1..3) {
                    try {
                        val s = device.createRfcommSocketToServiceRecord(SERIAL_PORT)
                        socket = s
                        if (closed) return@Thread s.close()
                        s.connect()
                        break
                    } catch (e: Exception) {
                        note("Bluetooth: ${e.javaClass.simpleName} ($attempt)")
                        if (closed) return@Thread
                        if (attempt == 3) return@Thread end(WatchStatus.NO_CONNECTION)
                        Thread.sleep(2000)
                    }
                }
                note("Bluetooth collegato")
                change { it.copy(status = WatchStatus.AUTHENTICATING) }
                run {
                    session.live(liveNeeded())
                    session.start()
                }
                later(20) { if (!session.ready) end(WatchStatus.NO_ANSWER) }
                every(10) { session.tick() }
                every(600) { if (session.ready && !resting()) session.askBattery() }
                every(20) {
                    session.live(liveNeeded())
                    session.checkLive()
                }
                every(5) { session.checkSync() }
                every(5) { session.checkInstall() }
                // A schermo spento questo timer si ferma: ci pensa WatchTimer.
                every(60) { if (!resting() && sinceSync() >= (if (visible) 5 * 60_000L else WatchTimer.period(c))) sync() }
                read()
            }, "orologio").start()
        }

        @Volatile private var askedAt = 0L

        private fun sinceSync() = System.currentTimeMillis() - maxOf(state.value.syncedAt, askedAt)

        private fun read() {
            val buffer = ByteArray(4096)
            try {
                val input = socket!!.inputStream
                while (!closed) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    val bytes = buffer.copyOf(n)
                    run { session.received(bytes) }
                }
            } catch (e: Exception) {
                note("lettura: " + e.javaClass.simpleName)
            }
            run { end(WatchStatus.LOST) }
        }

        private fun run(task: () -> Unit) = try {
            work.execute { if (!closed) task() }
        } catch (e: RejectedExecutionException) {
            // Il collegamento è già chiuso.
        }

        private fun later(seconds: Long, task: () -> Unit) = try {
            work.schedule({ if (!closed) task() }, seconds, TimeUnit.SECONDS)
            Unit
        } catch (e: RejectedExecutionException) {
        }

        private fun every(seconds: Long, task: () -> Unit) = try {
            work.scheduleWithFixedDelay({ if (!closed) task() }, seconds, seconds, TimeUnit.SECONDS)
            Unit
        } catch (e: RejectedExecutionException) {
        }

        private fun write(bytes: ByteArray) {
            try {
                socket?.outputStream?.write(bytes)
            } catch (e: Exception) {
                end(WatchStatus.LOST)
            }
        }

        private fun end(status: WatchStatus) {
            change { it.copy(status = status, faceInstall = it.faceInstall?.lost()) }
            shut()
        }

        /** Chiusura voluta: prima chiede all'orologio di non misurare più il battito in continuo. */
        fun close() {
            if (closed) return
            closed = true
            try {
                work.execute {
                    if (session.ready) session.stopLive()
                    shut()
                }
            } catch (e: RejectedExecutionException) {
                shut()
            }
            // Se il collegamento non è ancora nato, connect() si interrompe solo chiudendo il socket.
            if (!session.ready) shut()
        }

        private fun shut() {
            closed = true
            rest()
            unlock()
            try {
                socket?.close()
            } catch (e: Exception) {
                // Già chiuso.
            }
            work.shutdown()
        }

        override fun authenticated() {
            change { it.copy(status = WatchStatus.READY) }
            if (state.value.sport != null) carry()
            if (!resting()) Weather.refresh(c)
        }

        override fun quiet() = resting()
        override fun weatherWanted() = Weather.refresh(c)
        override fun battery(level: Int, charging: Boolean, charged: Long?) {
            if (level !in 0..100) return
            val all = Battery.add(c, level, charging, charged)
            change { it.copy(battery = level, power = all) }
        }
        override fun firmware(version: String) = change { it.copy(firmware = version) }

        override fun live(heartRate: Int?, steps: Int?, calories: Int?) = change {
            // Finché il sensore cerca il polso l'orologio manda 0: non è un battito.
            val valid = heartRate != null && heartRate in 30..240
            it.copy(
                liveAt = System.currentTimeMillis(),
                heartRate = if (valid) heartRate else it.heartRate,
                heartAt = if (valid) System.currentTimeMillis() else it.heartAt,
                steps = steps ?: it.steps,
                calories = calories ?: it.calories,
            )
        }

        override fun worn(on: Boolean, pushed: Boolean) = change {
            it.copy(worn = on, wornPushed = it.wornPushed || pushed, wornAt = System.currentTimeMillis())
        }

        private var ruleSent = false

        override fun wornRule(on: Boolean) {
            if (!NoticeSettings.wornAgrees(c, on) && !ruleSent) {
                ruleSent = true
                session.wornRule(!on)
            }
            change { it.copy(wornRule = on) }
        }

        override fun alarms(list: AlarmList) = change { it.copy(alarms = list) }
        override fun alarmChange(result: AlarmChange) = change { it.copy(alarmChange = result) }
        override fun faces(list: List<WatchFace>) = change { it.copy(faces = list) }
        override fun faceInstall(state: FaceInstall) {
            change { it.copy(faceInstall = state) }
            if (!state.busy) unlock()
        }
        override fun faceChange(result: FaceChange) = change { it.copy(faceChange = result) }
        override fun oxygen(setting: OxygenSetting) = change { it.copy(oxygen = setting) }
        override fun relaxReminder(on: Boolean) = change { it.copy(relax = on) }
        override fun always(setting: ScreenTiming) = change { it.copy(always = setting) }
        override fun raise(setting: ScreenTiming) = change { it.copy(raise = setting) }
        override fun heart(setting: HeartSetting) = change { it.copy(heart = setting) }
        override fun stressAllDay(on: Boolean) = change { it.copy(stressAllDay = on) }

        private val sports = HashSet<String>()
        private val naps = HashMap<String, String>()

        override fun wanted(id: FileId, finished: Boolean): Boolean {
            // Quali file di allenamento ha questo orologio, per riconoscere i formati nuovi.
            val sport = "allenamento: tipo ${id.subtype}, parte ${id.detail}, versione ${id.version}"
            if (id.sport && sports.add(sport)) note(sport)
            return id.kind != null && !WatchFiles.old(id) && !WatchFiles.complete(c, id)
        }

        override fun dismissed(ids: List<Int>) = ids.forEach { phone?.dismissed(it) }
        override fun rejected() {
            phone?.reject()
        }

        override fun iconOf(pkg: String): String? =
            (listOf(pkg) + (NoticeSettings.apps(c) + phone?.senders.orEmpty()).filter { it.startsWith(pkg) } + c.packageName.takeIf { it.startsWith(pkg) }).firstOrNull {
                try {
                    it != null && c.packageManager.getApplicationInfo(it, 0).packageName == it
                } catch (e: PackageManager.NameNotFoundException) {
                    false
                }
            }

        override fun icon(pkg: String, format: Int, size: Int): ByteArray? = try {
            NoticeSettings.icon(c, pkg, format, size)
        } catch (e: Exception) {
            null
        }

        override fun file(id: FileId, data: ByteArray, finished: Boolean) {
            try {
                WatchFiles.save(c, id, data, finished && WatchFiles.settled(id))
            } catch (e: Exception) {
                note("storico: file non salvato")
            }
            // Com'è fatto il file del sonno, una volta sola finché non cambia.
            if (id.kind == FileId.Kind.SLEEP || id.kind == FileId.Kind.STAGES) {
                val how = try {
                    if (id.kind == FileId.Kind.SLEEP) SleepPackets.describe(id, data) else "sonno: tipo ${id.subtype}, versione ${id.version}"
                } catch (e: Exception) {
                    "sonno: tipo ${id.subtype}, versione ${id.version}, non letto"
                }
                if (naps.put(id.name, how) != how) note(how)
            }
            if (id.sport) {
                if (id.kind == FileId.Kind.WORKOUT && WorkoutFormat.summary(id, data).values.isEmpty()) {
                    note("allenamento: tipo ${id.subtype} versione ${id.version} non letto (${data.size} byte)")
                }
                return
            }
            try {
                val read = WatchData().apply { add(id, data) }
                // Solo quante misure ci sono, mai i valori.
                val stress = read.stress.size + read.minutes.values.count { it.stress != null }
                if (stress > 0) note("storico: $stress misure di stress")
            } catch (e: Exception) {
                note("storico: ${id.kind} versione ${id.version} non letto (${data.size} byte)")
            }
        }

        override fun progress(done: Int, total: Int) = change { it.copy(syncDone = done, syncTotal = total) }

        private var restingTold = false

        override fun synced() {
            WatchFiles.synced(c)
            if (!restingTold) {
                restingTold = true
                val days = WatchFiles.load(c).days.values
                note("frequenza a riposo: nei riassunti di ${days.count { it.restingBpm != null }} giorni su ${days.size}")
            }
            change { it.copy(syncDone = 0, syncTotal = 0, syncedAt = WatchFiles.syncedAt(c)) }
        }

        override fun failed(reason: WatchSession.Failure) = end(
            when (reason) {
                WatchSession.Failure.WRONG_KEY -> WatchStatus.WRONG_KEY
                WatchSession.Failure.REFUSED -> WatchStatus.REFUSED
                WatchSession.Failure.OLD_PROTOCOL -> WatchStatus.OLD_PROTOCOL
                WatchSession.Failure.NO_ANSWER -> WatchStatus.NO_ANSWER
            },
        )
    }
}
