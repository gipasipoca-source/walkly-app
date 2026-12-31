// Walkly: Copyright (C) 2026 gipasipoca-source e autori di Gadgetbridge. Licenza AGPL-3.0-or-later, vedi LICENSE.
package it.valori.walkly.watch

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.CRC32
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/*
 * Il modo in cui l'orologio parla con il telefono. Xiaomi non lo documenta: è ricavato dallo studio di Gadgetbridge
 * (https://gadgetbridge.org, licenza AGPL-3.0, autori José Rebelo, Yoran Vulker e altri).
 * Se un giorno Walkly verrà distribuita ad altri, questa licenza va rispettata.
 */

/** Scrive un messaggio protobuf, solo con i tipi che servono qui. */
internal class ProtoWriter {
    private val out = ByteArrayOutputStream()

    private fun varint(v: Long) {
        var x = v
        while (x and 0x7FL.inv() != 0L) {
            out.write((x.toInt() and 0x7F) or 0x80)
            x = x ushr 7
        }
        out.write(x.toInt())
    }

    /** Un intero con segno (sint32). */
    fun signed(field: Int, value: Int) = int(field, (value shl 1) xor (value shr 31))
    fun int(field: Int, value: Int) = apply { varint((field shl 3).toLong()); varint(value.toLong()) }
    fun bytes(field: Int, value: ByteArray) = apply { varint((field shl 3 or 2).toLong()); varint(value.size.toLong()); out.write(value) }
    fun text(field: Int, value: String) = bytes(field, value.toByteArray())
    fun float(field: Int, value: Float) = apply {
        varint((field shl 3 or 5).toLong())
        out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(value).array())
    }

    fun done(): ByteArray = out.toByteArray()
}

/** Un messaggio protobuf letto: numeri e blocchi di byte per numero di campo. Lancia un'eccezione se è rovinato. */
internal class ProtoMessage(private val data: ByteArray) {
    private val numbers = HashMap<Int, Long>()
    private val blocks = HashMap<Int, ByteArray>()
    private val repeated = HashMap<Int, MutableList<ByteArray>>()
    private var pos = 0

    init {
        while (pos < data.size) {
            val tag = varint()
            val field = (tag ushr 3).toInt()
            when ((tag and 7).toInt()) {
                0 -> numbers[field] = varint()
                1 -> skip(8)
                2 -> {
                    val n = varint()
                    require(n in 0..(data.size - pos).toLong())
                    val block = data.copyOfRange(pos, pos + n.toInt())
                    blocks[field] = block
                    repeated.getOrPut(field) { ArrayList() } += block
                    pos += n.toInt()
                }
                5 -> skip(4)
                else -> throw IllegalArgumentException("protobuf")
            }
        }
    }

    private fun skip(n: Int) {
        require(pos + n <= data.size)
        pos += n
    }

    private fun varint(): Long {
        var v = 0L
        var shift = 0
        while (true) {
            require(pos < data.size && shift < 64)
            val b = data[pos++].toInt()
            v = v or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return v
            shift += 7
        }
    }

    /** Solo i numeri dei campi presenti, mai i valori: serve alla diagnostica. */
    fun fields(): String = (numbers.keys + blocks.keys).sorted().joinToString(",")

    /** Gli altri campi, riscritti com'erano. */
    fun except(vararg known: Int): ByteArray = ProtoWriter().apply {
        numbers.filterKeys { it !in known }.toSortedMap().forEach { (f, v) -> int(f, v.toInt()) }
        repeated.filterKeys { it !in known }.toSortedMap().forEach { (f, all) -> all.forEach { bytes(f, it) } }
    }.done()

    fun int(field: Int): Int? = numbers[field]?.toInt()
    fun bytes(field: Int): ByteArray? = blocks[field]
    /** Tutti i messaggi di un campo ripetuto. */
    fun messages(field: Int): List<ProtoMessage> = repeated[field].orEmpty().map { ProtoMessage(it) }
    fun text(field: Int): String? = blocks[field]?.toString(Charsets.UTF_8)
    fun message(field: Int): ProtoMessage? = blocks[field]?.let { ProtoMessage(it) }
}

internal object WatchCrypto {
    fun hmac(key: ByteArray, vararg parts: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key, "HmacSHA256"))
        parts.forEach { update(it) }
        doFinal()
    }

    /** Le chiavi della sessione: 64 byte ricavati dalla chiave dell'orologio e dai due numeri casuali. */
    fun sessionKeys(secret: ByteArray, phoneNonce: ByteArray, watchNonce: ByteArray): ByteArray {
        val key = hmac(phoneNonce + watchNonce, secret)
        val label = "miwear-auth".toByteArray()
        val first = hmac(key, label, byteArrayOf(1))
        return first + hmac(key, first, label, byteArrayOf(2))
    }

    /** AES-CTR in cui la chiave fa anche da vettore iniziale: così vuole l'orologio. Cifra e decifra. */
    fun ctr(key: ByteArray, data: ByteArray): ByteArray = Cipher.getInstance("AES/CTR/NoPadding").run {
        init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(key))
        doFinal(data)
    }

    /** AES-CCM con nonce di 12 byte e firma di 4. Android non lo offre su tutte le versioni. */
    fun ccm(key: ByteArray, nonce: ByteArray, data: ByteArray): ByteArray {
        require(nonce.size == 12 && data.size < 1 shl 16)
        val aes = Cipher.getInstance("AES/ECB/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES")) }
        fun block(flags: Int, n: Int) = ByteArray(16).also {
            it[0] = flags.toByte()
            nonce.copyInto(it, 1)
            it[14] = (n shr 8).toByte()
            it[15] = n.toByte()
        }

        var mac = aes.doFinal(block(0x0A, data.size))
        for (i in data.indices step 16) {
            for (j in i until minOf(i + 16, data.size)) mac[j - i] = (mac[j - i].toInt() xor data[j].toInt()).toByte()
            mac = aes.doFinal(mac)
        }
        val out = ByteArray(data.size + 4)
        for (i in data.indices step 16) {
            val s = aes.doFinal(block(2, i / 16 + 1))
            for (j in i until minOf(i + 16, data.size)) out[j] = (data[j].toInt() xor s[j - i].toInt()).toByte()
        }
        val s0 = aes.doFinal(block(2, 0))
        for (j in 0 until 4) out[data.size + j] = (mac[j].toInt() xor s0[j].toInt()).toByte()
        return out
    }
}

/** I pacchetti della versione 2: a5 a5, tipo, numero, lunghezza, controllo, contenuto. */
internal object Frame {
    const val NACK = 0
    const val ACK = 1
    const val SESSION = 2
    const val DATA = 3

    fun crc(data: ByteArray): Int {
        var crc = 0
        for (b in data) {
            crc = crc xor (b.toInt() and 0xFF)
            repeat(8) { crc = if (crc and 1 != 0) (crc ushr 1) xor 0xA001 else crc ushr 1 }
        }
        return crc
    }

    fun encode(type: Int, seq: Int, payload: ByteArray = ByteArray(0)): ByteArray =
        ByteBuffer.allocate(8 + payload.size).order(ByteOrder.LITTLE_ENDIAN)
            .put(0xA5.toByte()).put(0xA5.toByte()).put(type.toByte()).put(seq.toByte())
            .putShort(payload.size.toShort()).putShort(crc(payload).toShort()).put(payload).array()

    /** La prima domanda, nel formato vecchio: quale versione usi? */
    val VERSION_REQUEST = byteArrayOf(
        0xBA.toByte(), 0xDC.toByte(), 0xFE.toByte(), 0, 0xC0.toByte(), 3, 0, 0, 0, 0, 0xEF.toByte(),
    )

    /** Inizio sessione: versione 1.0.0, pacchetti fino a 64512 byte, 32 in volo, attesa di 10 s. */
    val SESSION_START = byteArrayOf(
        1, 1, 3, 0, 1, 0, 0, 2, 2, 0, 0, 0xFC.toByte(), 3, 2, 0, 0x20, 0, 4, 2, 0, 0x10, 0x27,
    )
}

/** Misura automatica dell'ossigeno. [mode]: 0 spenta, 1 nel sonno, 2 tutto il giorno; [interval] 0 = l'orologio offre solo acceso o spento. */
data class OxygenSetting(val mode: Int, val allDay: Boolean, val interval: Int, internal val alarm: Int = 0, internal val threshold: Int? = null)

/**
 * La conversazione con l'orologio, senza Bluetooth: riceve byte, ne manda con [send] e racconta cosa succede a [events].
 * Va usata da un solo thread.
 */
internal class WatchSession(
    private val secret: ByteArray,
    private val phoneName: String,
    private val apiLevel: Int,
    private val region: String,
    private val hours24: Boolean,
    private val send: (ByteArray) -> Unit,
    private val events: Events,
) {
    interface Events {
        fun authenticated()
        /** [charged] = ultima ricarica secondo l'orologio, in secondi; null se non la dice. */
        fun battery(level: Int, charging: Boolean, charged: Long?)
        fun firmware(version: String)
        fun live(heartRate: Int?, steps: Int?, calories: Int?)
        /** Orologio al polso o no. [pushed] = lo ha detto lui appena è cambiato, non in risposta a una domanda. */
        fun worn(on: Boolean, pushed: Boolean)
        /** L'impostazione dell'orologio "notifiche solo al polso", come l'ha appena detta lui. */
        fun wornRule(on: Boolean)
        /** Misura dello stress durante tutto il giorno, impostata sull'orologio. */
        fun stressAllDay(on: Boolean)
        /** Il promemoria per rilassarsi quando lo stress è alto. */
        fun relaxReminder(on: Boolean)
        fun oxygen(setting: OxygenSetting)
        fun heart(setting: HeartSetting)
        /** Always-on display e solleva per attivare, come li ha appena detti l'orologio. */
        fun always(setting: ScreenTiming) {}
        fun raise(setting: ScreenTiming) {}

        fun alarms(list: AlarmList)
        /** Com'è finita la modifica chiesta con [WatchSession.alarm]. */
        fun alarmChange(result: AlarmChange)
        fun faces(list: List<WatchFace>)
        /** Com'è finito il cambio chiesto con [WatchSession.face]. */
        fun faceChange(result: FaceChange)
        fun faceInstall(state: FaceInstall)

        /** Serve questo file dello storico? [finished] = è di un periodo chiuso, non cambierà più. */
        fun wanted(id: FileId, finished: Boolean): Boolean
        fun file(id: FileId, data: ByteArray, finished: Boolean)
        fun progress(done: Int, total: Int)
        fun synced()

        /** Notifiche tolte dall'orologio. */
        fun dismissed(ids: List<Int>)
        /** Chiamata rifiutata dall'orologio. */
        fun rejected()
        /** Il nome completo di un'app: l'orologio a volte lo accorcia. null se non ha un'icona. */
        fun iconOf(pkg: String): String?
        fun icon(pkg: String, format: Int, size: Int): ByteArray?
        /** Allenamento sull'orologio: [step] come [WatchSession.sport]; [type] manca se l'orologio non lo ripete. */
        fun sport(step: Int, type: Int?)
        /** Valori dell'allenamento in corso, contati dall'inizio. */
        fun sportStats(heartRate: Int?, calories: Int?, steps: Int?, meters: Int?)
        /** Vero se adesso non si deve leggere niente: chi porta l'orologio forse dorme. */
        fun quiet(): Boolean = false
        /** L'orologio chiede il meteo. */
        fun weatherWanted()
        fun failed(reason: Failure)
        fun note(text: String)
    }

    enum class Failure { WRONG_KEY, REFUSED, OLD_PROTOCOL, NO_ANSWER }

    private val phoneNonce = ByteArray(16).also { SecureRandom().nextBytes(it) }
    private var encrypt = ByteArray(16)
    private var decrypt = ByteArray(16)
    private var buffer = ByteArray(0)
    private var seq = 0
    private val pending = ArrayDeque<Pair<Int, ByteArray>>()
    private var silentRounds = 0
    private var over = false

    private var relaxReminder = 0
    private var stressOn = false
    private var heart: HeartSetting? = null

    var ready = false
        private set

    fun start() {
        events.note("versione?")
        send(Frame.VERSION_REQUEST)
    }

    private var liveEvents = 0
    private var liveTries = 0
    private var heartSeen = false
    private var sportSeen = false
    private var batterySeen = false

    private var liveWanted = true

    /** Accende o spegne i valori in tempo reale; prima dell'accesso vale come scelta per dopo. */
    fun live(on: Boolean) {
        if (liveWanted == on) return
        liveWanted = on
        if (!ready) return
        liveEvents = 0
        liveTries = 0
        heartSeen = false
        if (on) startLive() else stopLive()
    }

    private fun startLive() {
        liveTries++
        command(8, 45)
    }

    fun stopLive() = command(8, 46)
    fun askBattery() = command(2, 1)

    /** Se il battito in tempo reale non parte, lo ferma e lo richiede: fino a quattro volte. */
    fun checkLive() {
        if (over || !ready || !liveWanted || liveEvents > 0 || liveTries >= 4) return
        events.note("tempo reale: ancora niente, riprovo")
        stopLive()
        startLive()
    }

    // Lo storico: prima i file di oggi, poi quelli dei giorni passati, uno alla volta.
    private val queue = ArrayDeque<Pair<FileId, Boolean>>()
    private var asked: Pair<FileId, Boolean>? = null
    private var chunks = ByteArrayOutputStream()
    private var chunk = 0
    private var silence = 0
    private var syncing = false
    private var waitingList = false
    private var total = 0
    private var got = 0
    private var lost = 0

    /** Chiede l'elenco dei file dello storico. Walkly li copia soltanto: sull'orologio restano. */
    fun sync() {
        if (over || !ready || syncing || installing != null) return
        syncing = true
        waitingList = true
        silence = 0
        total = 0
        got = 0
        lost = 0
        command(8, 1, 10, ProtoWriter().bytes(5, ProtoWriter().int(1, 0).done()).done())
    }

    /** Da chiamare ogni 5 s: se l'orologio smette di mandare un file, passa al successivo. */
    fun checkSync() {
        if (!syncing || over || ++silence < 2) return
        silence = 0
        if (asked != null) {
            lost++
            asked = null
            nextFile()
        } else if (waitingList) {
            events.note("storico: elenco non arrivato")
            syncing = false
            waitingList = false
        }
    }

    private fun list(m: ProtoMessage, finished: Boolean) {
        if (!syncing) return
        silence = 0
        val all = FileId.list(m.message(10)?.bytes(2) ?: ByteArray(0))
        val wanted = all.filter { events.wanted(it, finished) && queue.none { q -> q.first.name == it.name } }.sortedByDescending { it.seconds }
        events.note((if (finished) "storico passato: " else "storico di oggi: ") + "${all.size} file, ${wanted.size} da leggere")
        wanted.forEach { queue += it to finished }
        total += wanted.size
        if (finished) waitingList = false else command(8, 2)
        if (asked == null) nextFile()
    }

    private fun nextFile() {
        chunks = ByteArrayOutputStream()
        chunk = 0
        silence = 0
        events.progress(got + lost, total)
        val next = queue.removeFirstOrNull()
        asked = next
        if (next != null) return command(8, 3, 10, ProtoWriter().bytes(2, next.first.bytes).done())
        if (waitingList) return
        syncing = false
        events.note("storico: $got file letti" + if (lost > 0) ", $lost no" else "")
        events.synced()
    }

    /** Un pezzo di file: quanti pezzi in tutto, quale è questo, contenuto. */
    private fun piece(p: ByteArray) {
        val wanted = asked ?: return
        if (p.size < 4) return
        val b = ByteBuffer.wrap(p).order(ByteOrder.LITTLE_ENDIAN)
        val count = b.short.toInt() and 0xFFFF
        val number = b.short.toInt() and 0xFFFF
        silence = 0
        if (number == 1) {
            chunks = ByteArrayOutputStream()
            chunk = 0
        }
        // Un pezzo ripetuto si ignora; se ne manca uno il controllo finale scarta il file.
        if (number != chunk + 1) return
        chunk = number
        chunks.write(p, 4, p.size - 4)
        if (number < count) return
        val data = chunks.toByteArray()
        val id = FileId.of(data)
        // È arrivato un file chiesto prima e già dato per perso: si aspetta quello giusto.
        if (id != null && id.name != wanted.first.name) return
        if (id == null) lost++ else {
            got++
            events.file(id, data, wanted.second)
        }
        nextFile()
    }

    // Notifiche: testo e icone viaggiano solo su questo collegamento cifrato, l'icona dell'app in chiaro.
    /** Misura tutto il giorno e promemoria per rilassarsi viaggiano insieme: quello non toccato resta com'era. */
    fun stressAllDay(on: Boolean) {
        stressOn = on
        sendStress()
    }

    fun relax(on: Boolean) {
        relaxReminder = if (on) 1 else 0
        sendStress()
    }

    private fun sendStress() {
        if (!ready) return
        val relax = ProtoWriter().int(1, relaxReminder).int(2, 0).done()
        command(8, 15, 10, ProtoWriter().bytes(10, ProtoWriter().int(1, if (stressOn) 1 else 0).bytes(2, relax).done()).done())
        // Si mostra quello che risponde l'orologio, non quello che si è chiesto.
        command(8, 14)
    }

    /** Cambia una voce di cuore o sonno, partendo da com'è adesso. Senza averle lette non si manda niente. */
    fun heart(edit: (HeartSetting) -> HeartSetting) {
        val next = edit(heart ?: return)
        if (!ready) return
        // Un altro tocco prima della risposta parte già da qui.
        heart = next
        command(8, 11, 10, ProtoWriter().bytes(8, next.encode()).done())
        command(8, 10)
    }

    fun askScreen() {
        if (!ready) return
        command(2, 65)
        command(2, 24)
    }

    /** Dopo ogni modifica si rilegge: vale quello che risponde l'orologio. */
    fun always(t: ScreenTiming) {
        if (!ready) return
        command(2, 66, 4, ProtoWriter().bytes(11, t.encode()).done())
        command(2, 65)
    }

    fun raise(t: ScreenTiming) {
        if (!ready) return
        command(2, 25, 4, ProtoWriter().bytes(7, t.encode()).done())
        command(2, 24)
    }

    /** Come vale un'impostazione, senza gli orari. */
    private fun mode(t: ScreenTiming) = when (t.mode) { ScreenTiming.ALWAYS -> "tutto il giorno"; ScreenTiming.TIMED -> "programmato"; ScreenTiming.OFF -> "spento"; else -> "intelligente" }

    private var oxygen: OxygenSetting? = null

    /** Quando misurare l'ossigeno da solo. Avviso di valore basso e intervallo restano come li ha detti l'orologio. */
    fun oxygenMode(mode: Int) {
        val now = oxygen ?: return
        if (!ready) return
        val alarm = ProtoWriter().int(1, now.alarm)
        now.threshold?.let { alarm.int(2, it) }
        val config = ProtoWriter().int(1, if (now.allDay) 1 else 0).int(2, mode).int(3, now.interval).bytes(4, alarm.done()).done()
        command(8, 9, 10, ProtoWriter().bytes(7, config).done())
        command(8, 8)
    }

    private var wantedFace: String? = null
    private var removedFace: String? = null
    private var removeSent = false
    private var knownFaces = emptyList<WatchFace>()

    fun askFaces() {
        if (ready) command(4, 0)
    }

    /** Rende attiva una watchface già installata. false se non c'è o se un altro cambio è in corso. */
    fun face(id: String): Boolean {
        if (!ready || wantedFace != null || removedFace != null || knownFaces.none { it.id == id }) return false
        wantedFace = id
        command(4, 1, 6, ProtoWriter().text(2, id).done())
        return true
    }

    /** Come [checkAlarm]: rilegge l'elenco, e con [last] smette di aspettare. */
    fun checkFace(id: String, last: Boolean) {
        if (wantedFace != id) return
        if (last) faceOver(FaceChange.UNCONFIRMED) else command(4, 0)
    }

    /** Toglie una watchface dall'orologio. false per quella attiva, per quelle di sistema o se un altro cambio è in corso. */
    fun removeFace(id: String): Boolean {
        if (!ready || wantedFace != null || removedFace != null || installing != null) return false
        if (knownFaces.none { it.id == id && it.removable && !it.active }) return false
        removedFace = id
        removeSent = false
        // Prima si rilegge l'elenco: nel frattempo può essere stata scelta sull'orologio.
        command(4, 0)
        return true
    }

    /** Da chiamare mentre si aspetta: rilegge l'elenco, e con [last] smette di aspettare. */
    fun checkRemoved(id: String, last: Boolean) {
        if (removedFace != id) return
        if (last) removeOver(FaceChange.KEPT) else command(4, 0)
    }

    private fun removeOver(result: FaceChange) {
        removedFace = null
        events.note("watchface: " + if (result == FaceChange.NONE) "disinstallata" else "disinstallazione non confermata")
        events.faceChange(result)
    }

    private fun faceOver(result: FaceChange) {
        wantedFace = null
        events.note("watchface: " + if (result == FaceChange.NONE) "cambio confermato" else "cambio non confermato")
        events.faceChange(result)
    }

    private fun facesReceived(m: ProtoMessage) {
        val entries = m.message(6)?.message(1)?.messages(1).orEmpty()
        val list = entries.mapNotNull { WatchFace.of(it) }
        knownFaces = list
        events.note("watchface: ${list.size} su ${entries.size} lette, ${list.count { it.active }} attiva, ${list.count { it.removable }} da poter togliere")
        val removed = removedFace
        events.faces(list)
        if (installStep == FaceInstall.Step.CHECKING && list.any { it.id == installing?.id }) installNow(FaceInstall(FaceInstall.Step.DONE, 100))
        if (removed != null && list.isNotEmpty()) {
            val still = list.firstOrNull { it.id == removed }
            when {
                still == null -> removeOver(FaceChange.NONE)
                removeSent -> Unit
                still.active || !still.removable -> removeOver(FaceChange.KEPT)
                else -> {
                    removeSent = true
                    events.note("watchface: disinstallazione chiesta")
                    command(4, 2, 6, ProtoWriter().text(2, removed).done())
                }
            }
        }
        val wanted = wantedFace ?: return
        if (list.any { it.id == wanted && it.active }) faceOver(FaceChange.NONE)
    }

    private var installing: FaceFile? = null
    private var installStep: FaceInstall.Step? = null
    private var installPercent = -1
    private var stalled = 0

    /** Manda una watchface all'orologio. false se è già in corso un altro invio. */
    fun install(face: FaceFile): Boolean {
        if (!ready || installing != null || uploadBusy()) return false
        installing = face
        stalled = 0
        installPercent = -1
        installNow(FaceInstall(FaceInstall.Step.SENDING))
        events.note("watchface: invio di ${face.data.size / 1024} kB")
        val start = ProtoWriter().text(1, face.id).int(2, face.data.size).done()
        command(4, 4, 6, ProtoWriter().bytes(6, start).done())
        return true
    }

    private fun installNow(state: FaceInstall) {
        installStep = state.step
        if (!state.busy) {
            installing = null
            sending = null
            uploading = null
            events.note("watchface: installazione ${state.step.name.lowercase()}")
        }
        events.faceInstall(state)
    }

    /** L'orologio dice se vuole il file: 0 sì, 2 ce l'ha già. */
    private fun installAnswer(m: ProtoMessage) {
        val face = installing ?: return
        if (installStep != FaceInstall.Step.SENDING || installPercent >= 0) return
        val status = m.message(6)?.int(5) ?: 0
        val error = m.int(100) ?: 0
        events.note("watchface: risposta all'installazione $status/$error")
        if (status != 0 || error != 0) return installNow(FaceInstall(FaceInstall.Step.REFUSED))
        installPercent = 0
        upload(FACE, face.data)
    }

    private fun installProgress(done: Int, count: Int) {
        stalled = 0
        if (done == count) {
            events.note("watchface: file mandato")
            installNow(FaceInstall(FaceInstall.Step.CHECKING, 100))
            return command(4, 0)
        }
        val percent = done * 100 / count
        if (percent == installPercent) return
        installPercent = percent
        events.faceInstall(FaceInstall(FaceInstall.Step.SENDING, percent))
    }

    /** Da chiamare ogni 5 s: dopo mezzo minuto senza novità l'installazione finisce qui. */
    fun checkInstall() {
        if (installing == null) return
        val checking = installStep == FaceInstall.Step.CHECKING
        if (++stalled >= 7) return installNow(FaceInstall(if (checking) FaceInstall.Step.UNCONFIRMED else FaceInstall.Step.FAILED))
        if (checking) command(4, 0)
    }

    private var edit: AlarmEdit? = null
    private var alarmNote = ""

    fun askAlarms() {
        if (ready) command(17, 0)
    }

    /** Aggiunge, cambia o elimina una sveglia. null se ce n'è già una in corso. */
    fun alarm(before: WatchAlarm?, after: WatchAlarm?): AlarmEdit? {
        if (!ready || edit != null) return null
        command(17, 0)
        return AlarmEdit(before, after).also { edit = it }
    }

    /** Da chiamare mentre si aspetta: rilegge l'elenco, e con [last] smette di aspettare. */
    fun checkAlarm(e: AlarmEdit, last: Boolean) {
        if (edit !== e) return
        if (last) alarmOver(AlarmChange.UNCONFIRMED) else command(17, 0)
    }

    private fun alarmOver(result: AlarmChange) {
        edit = null
        events.note("sveglia: " + when (result) {
            AlarmChange.OUTDATED -> "elenco cambiato sull'orologio, non mandata"
            AlarmChange.UNCONFIRMED -> "non confermata"
            else -> "confermata"
        })
        events.alarmChange(result)
    }

    private fun alarmsReceived(m: ProtoMessage) {
        val all = m.message(19)?.message(1)
        val entries = all?.messages(1).orEmpty()
        val list = AlarmList(entries.mapNotNull { WatchAlarm.of(it) }, all?.int(2)?.takeIf { it > 0 })
        // Solo quante sono e quali campi hanno, mai gli orari.
        val text = "sveglie: ${entries.size} su ${list.max ?: "?"}" + (entries.firstOrNull()?.message(2)?.let { " (campi ${it.fields()})" } ?: "")
        if (text != alarmNote) events.note(text)
        alarmNote = text
        if (list.items.size < entries.size) events.note("sveglie: ${entries.size - list.items.size} non capite")
        events.alarms(list)
        val e = edit ?: return
        if (e.base != null) {
            if (e.done(list)) alarmOver(AlarmChange.NONE)
            return
        }
        if (e.outdated(list)) return alarmOver(AlarmChange.OUTDATED)
        e.base = list
        val before = e.before
        when {
            before == null -> command(17, 1, 19, ProtoWriter().bytes(2, e.after!!.details()).done())
            e.after == null -> command(17, 4, 19, ProtoWriter().bytes(5, ProtoWriter().int(1, before.id).done()).done())
            else -> command(17, 2, 19, ProtoWriter().bytes(3, ProtoWriter().int(1, before.id).bytes(2, e.after.details()).done()).done())
        }
    }

    /** L'allenamento in corso è stato avviato da Walkly. */
    var sportHere = false

    /** Avvia o cambia un allenamento sull'orologio: 0 inizio, 1 pausa, 2 ripresa, 3 fine. */
    fun sport(type: Int, step: Int) {
        if (!ready) return
        val now = ZonedDateTime.now()
        val zone = ProtoWriter().signed(1, now.offset.totalSeconds / 900).done()
        val m = ProtoWriter().int(1, now.toEpochSecond().toInt()).bytes(2, zone).int(3, type).int(4, step).int(6, 3).done()
        command(8, 26, 10, ProtoWriter().bytes(20, m).done())
    }

    /** I valori da mostrare sull'orologio mentre l'allenamento è di Walkly. Quelli che non si conoscono non si mandano. */
    fun sportStats(seconds: Int, heartRate: Int?, calories: Int?, meters: Int?) {
        if (!ready) return
        val m = ProtoWriter().int(1, seconds).int(2, heartRate ?: 255)
        calories?.let { m.int(3, it) }
        meters?.let { m.int(4, it) }
        command(8, 49, 10, ProtoWriter().bytes(41, m.done()).done())
    }

    /** Come avvisa l'orologio: schermo da accendere, solo a telefono bloccato, solo al polso (1 = sì, 2 = no). */
    private var alerts: ProtoMessage? = null

    fun askWornRule() {
        if (ready) command(2, 14, 4, ProtoWriter().bytes(34, ProtoWriter().int(1, 1).done()).done())
    }

    /** Le altre due voci tornano come le ha dette l'orologio. Senza averle lette non si manda niente. */
    fun wornRule(on: Boolean) {
        if (!ready) return
        alerts?.let {
            val m = ProtoWriter().int(1, it.int(1) ?: 0).int(2, it.int(2) ?: 0).int(3, if (on) 1 else 2).done()
            command(2, 15, 4, ProtoWriter().bytes(35, ProtoWriter().bytes(1, m).done()).done())
        }
        askWornRule()
    }

    fun askWorn() {
        if (ready) command(2, 78)
    }

    fun notify(n: WatchNotice, call: Boolean = false) {
        if (!ready) return
        val m = ProtoWriter().text(1, n.pkg).text(2, n.app).text(3, n.title).text(4, "").text(5, n.body)
            .text(6, STAMP.format(Instant.ofEpochMilli(n.at).atZone(ZoneId.systemDefault()))).int(7, n.id)
        if (call) m.int(8, 1).int(11, 0)
        if (n.key != null) m.text(12, n.key)
        command(7, 0, 9, ProtoWriter().bytes(3, ProtoWriter().bytes(1, m.done()).done()).done())
    }

    fun withdraw(id: Int, pkg: String, key: String?) {
        if (!ready) return
        val m = ProtoWriter().int(1, id).text(2, pkg)
        if (key != null) m.text(4, key)
        command(7, 1, 9, ProtoWriter().bytes(4, ProtoWriter().bytes(1, m.done()).done()).done())
    }

    private var weather: WatchWeather? = null
    private var placeSet: String? = null

    fun weather(w: WatchWeather) {
        if (!ready) return
        weather = w
        val zone = ZoneOffset.ofTotalSeconds(w.offset)
        fun stamp(seconds: Long) = ISO.format(Instant.ofEpochSecond(seconds).atOffset(zone))
        fun value(unit: String, v: Int) = ProtoWriter().text(1, unit).signed(2, v).done()
        fun range(from: Int, to: Int) = ProtoWriter().signed(1, from).signed(2, to).done()
        fun wind(kmh: Double, from: Int?) = value((from ?: 0).toString(), Weather.beaufort(kmh))
        val about = ProtoWriter().text(1, stamp(w.at)).text(2, "").text(3, w.place).text(4, Weather.code(w.place)).int(5, 1).done()
        fun forecast(entries: List<ByteArray>) = ProtoWriter()
            .bytes(2, ProtoWriter().bytes(1, about).bytes(2, ProtoWriter().apply { entries.forEach { bytes(1, it) } }.done()).done()).done()

        val code = Weather.code(w.place)
        if (placeSet != code) {
            placeSet = code
            command(10, 10, 12, ProtoWriter().bytes(6, ProtoWriter().int(1, 1).done()).done())
            command(10, 7, 12, ProtoWriter().bytes(5, place(w)).done())
            command(10, 5)
        }
        // Senza la qualità dell'aria l'orologio sembra scartare tutto il messaggio: se manca lo si dice nel testo.
        fun air(a: WatchWeather.Air) = value(a.text, a.index ?: 0)
        val now = ProtoWriter().bytes(1, about).int(2, w.condition).bytes(3, value("℃", w.temperature))
        w.humidity?.let { now.bytes(4, value("%", it)) }
        w.windKmh?.let { now.bytes(5, wind(it, w.windFrom)) }
        w.uv?.let { now.bytes(6, value("", it)) }
        now.bytes(7, air(w.air)).bytes(8, ByteArray(0))
        w.pressure?.let { now.float(9, (it * 100).toFloat()) }
        command(10, 0, 12, ProtoWriter().bytes(1, now.done()).done())
        // La qualità dell'aria arriva fino a 5 giorni: quando c'è, i giorni senza non si mandano.
        val days = w.days.filter { it.air.index != null }.ifEmpty { w.days }
        command(10, 1, 12, forecast(days.map { d ->
            ProtoWriter().bytes(1, air(d.air)).bytes(2, range(d.condition, d.condition)).bytes(3, range(d.max, d.min)).text(4, "℃")
                .bytes(5, ProtoWriter().text(1, d.sunrise?.let(::stamp) ?: "").text(2, d.sunset?.let(::stamp) ?: "").done()).done()
        }))
        command(10, 2, 12, forecast(w.hours.take(23).map { h ->
            ProtoWriter().bytes(1, air(h.air)).bytes(2, range(0, h.condition)).bytes(3, range(0, h.temperature)).text(4, "℃")
                .apply { h.windKmh?.let { bytes(6, wind(it, h.windFrom)) } }.done()
        }))
        events.note("meteo: mandato, ${days.size} giorni, ${minOf(w.hours.size, 23)} ore, aria " + (if (w.air.index != null) "sì" else "no") + ", stazione " + w.check.name.lowercase())
    }

    private fun place(w: WatchWeather) = ProtoWriter().text(1, Weather.code(w.place)).text(2, w.place).done()

    /**
     * L'orologio può avere ancora le città messe da Mi Fitness. Con Mi Fitness spenta nessuno le aggiorna più e restano scadute:
     * nell'elenco rimane solo il luogo di Walkly.
     */
    private fun placesReceived(m: ProtoMessage) {
        val w = weather ?: return
        if ((m.int(100) ?: 0) != 0) return events.note("meteo: una sola città (esito ${m.int(100)})")
        val others = m.message(12)?.message(4)?.messages(1).orEmpty().filter { it.text(1) != Weather.code(w.place) }
        events.note("meteo: altre città sull'orologio: ${others.size}")
        if (others.isEmpty()) return
        command(10, 6, 12, ProtoWriter().bytes(4, ProtoWriter().bytes(1, place(w)).done()).done())
        // Cambiato l'elenco, le previsioni si rimandano.
        weather(w)
    }

    private var iconApp: String? = null

    /** L'orologio non ha l'icona di un'app: si offre, lui dice in che formato la vuole, poi si manda. */
    private fun iconAsked(pkg: String) {
        iconApp = events.iconOf(pkg) ?: return
        command(7, 15, 9, ProtoWriter().bytes(14, ProtoWriter().text(1, pkg).done()).done())
    }

    private fun iconFormat(m: ProtoMessage) {
        val pkg = iconApp ?: return
        iconApp = null
        val format = m.int(2) ?: 0
        val size = m.int(3) ?: 0
        if ((m.int(1) ?: 0) != 0) return events.note("icona rifiutata")
        val data = events.icon(pkg, format, size)
        if (data == null) events.note("icona: formato $format, $size punti, non noto") else upload(50, data)
    }

    // Invio di un file all'orologio, uno alla volta. Se l'orologio non risponde, dopo 30 s si può mandare il prossimo.
    private var uploading: Pair<Int, ByteArray>? = null
    private var uploadAt = 0L

    /** Il file che sta partendo, un pezzo alla volta: gli altri messaggi passano prima. */
    private class Sending(val type: Int, val bytes: ByteArray, val part: Int) {
        val count = (bytes.size + part - 1) / part
        var next = 0
        var arrived = 0
        /** I numeri dei pacchetti partiti e non ancora confermati. */
        val flying = HashSet<Int>()
    }

    private var sending: Sending? = null

    private fun uploadBusy() = sending != null || (uploading != null && System.nanoTime() - uploadAt < 30_000_000_000L)

    private fun upload(type: Int, data: ByteArray) {
        // Mentre si installa una watchface le icone aspettano la notifica successiva.
        if (if (type == FACE) sending != null else uploadBusy() || installing != null) return
        uploading = type to data
        uploadAt = System.nanoTime()
        val request = ProtoWriter().int(1, type).bytes(2, md5(data)).int(3, data.size).done()
        command(22, 0, 24, ProtoWriter().bytes(1, request).done())
    }

    private fun uploadAccepted(m: ProtoMessage) {
        val (type, data) = uploading ?: return
        uploading = null
        val error = m.int(2) ?: 0
        if (error != 0) {
            events.note("invio rifiutato: $error")
            if (type == FACE) installNow(FaceInstall(FaceInstall.Step.REFUSED))
            return
        }
        val from = (m.int(4) ?: 0).coerceIn(0, data.size)
        val part = (m.int(5) ?: 2048).coerceIn(64, 60_000) - 4
        val file = ByteBuffer.allocate(22 + data.size - from + 4).order(ByteOrder.LITTLE_ENDIAN)
            .put(0).put(type.toByte()).put(md5(data)).putInt(data.size).put(data, from, data.size - from)
        file.putInt(CRC32().apply { update(file.array(), 0, file.position()) }.value.toInt())
        val s = Sending(type, file.array(), part)
        // I pezzi si contano con due byte.
        if (s.count > 0xFFFF) {
            events.note("invio: file troppo grande")
            if (type == FACE) installNow(FaceInstall(FaceInstall.Step.FAILED))
            return
        }
        sending = s
        flush()
    }

    private fun nextPart(s: Sending): ByteArray {
        val from = s.next++ * s.part
        val size = minOf(s.part, s.bytes.size - from)
        return ByteBuffer.allocate(6 + size).order(ByteOrder.LITTLE_ENDIAN)
            .put(2).put(1).putShort(s.count.toShort()).putShort(s.next.toShort()).put(s.bytes, from, size).array()
    }

    private fun md5(data: ByteArray) = MessageDigest.getInstance("MD5").digest(data)

    /** L'ora del telefono: senza Mi Fitness è Walkly a tenere giusto l'orologio. */
    private fun setClock() {
        val now = ZonedDateTime.now()
        val rules = now.zone.rules
        val standard = rules.getStandardOffset(now.toInstant()).totalSeconds
        val date = ProtoWriter().int(1, now.year).int(2, now.monthValue).int(3, now.dayOfMonth).done()
        val time = ProtoWriter().int(1, now.hour).int(2, now.minute).int(3, now.second).int(4, now.nano / 1_000_000).done()
        val zone = ProtoWriter().signed(1, standard / 900).signed(2, (now.offset.totalSeconds - standard) / 900).text(3, now.zone.id).done()
        val clock = ProtoWriter().bytes(1, date).bytes(2, time).bytes(3, zone).int(4, if (hours24) 0 else 1).done()
        command(2, 3, 4, ProtoWriter().bytes(4, clock).done())
    }

    /** Da chiamare ogni 10 s: rimanda ciò che l'orologio non ha confermato e si arrende dopo tre giri. */
    fun tick() {
        if (over || pending.isEmpty()) return
        if (++silentRounds >= 3) return fail(Failure.NO_ANSWER)
        // Durante un invio c'è sempre qualcosa in viaggio: si rimanda solo se le conferme si sono fermate.
        if (silentRounds == 1 && sending != null) return
        pending.forEach { send(it.second) }
    }

    fun received(bytes: ByteArray) {
        buffer += bytes
        while (!over && buffer.isNotEmpty()) {
            val used = when (buffer[0]) {
                0xBA.toByte() -> oldPacket()
                0xA5.toByte() -> packet()
                else -> 1
            }
            if (used == 0) return
            buffer = buffer.copyOfRange(used, buffer.size)
        }
    }

    private fun at(i: Int) = buffer[i].toInt() and 0xFF
    private fun short(i: Int) = at(i) or (at(i + 1) shl 8)

    /** Quanti byte ha consumato; 0 = il pacchetto non è ancora completo. */
    private fun oldPacket(): Int {
        if (buffer.size < 11) return 0
        if (at(1) != 0xDC || at(2) != 0xFE) return 1
        val size = short(5) + 8
        if (size < 11) return 1
        if (buffer.size < size) return 0
        if (at(3) and 0xF == 0) {
            val version = if (size > 11) at(10) else 0
            events.note("versione $version")
            if (version < 2) fail(Failure.OLD_PROTOCOL) else send(Frame.encode(Frame.SESSION, 0, Frame.SESSION_START))
        }
        return size
    }

    private fun packet(): Int {
        if (buffer.size < 8) return 0
        if (at(1) != 0xA5) return 1
        val size = 8 + short(4)
        if (buffer.size < size) return 0
        val payload = buffer.copyOfRange(8, size)
        if (Frame.crc(payload) != short(6)) return 1
        val number = at(3)
        when (at(2) and 0xF) {
            Frame.SESSION -> {
                events.note("sessione aperta")
                val verify = ProtoWriter().bytes(1, phoneNonce).done()
                command(1, 26, 3, ProtoWriter().bytes(30, verify).done())
            }
            Frame.DATA -> {
                send(Frame.encode(Frame.ACK, number))
                try {
                    data(payload)
                } catch (e: Exception) {
                    events.note("messaggio non capito")
                }
            }
            Frame.ACK -> confirmed(number)
            Frame.NACK -> {
                // L'orologio aspetta il pacchetto "number": i precedenti sono arrivati, gli altri si rimandano.
                confirmed((number - 1) and 0xFF)
                if (pending.firstOrNull()?.first == number) pending.forEach { send(it.second) }
            }
        }
        return size
    }

    private fun confirmed(number: Int) {
        if (pending.none { it.first == number }) return
        val s = sending
        val before = s?.arrived
        do {
            val first = pending.removeFirst().first
            if (s != null && s.flying.remove(first)) s.arrived++
        } while (first != number)
        silentRounds = 0
        if (s != null && s.arrived != before) {
            if (s.arrived == s.count) sending = null
            if (s.type == FACE && installing != null) installProgress(s.arrived, s.count)
        }
        flush()
    }

    private fun data(payload: ByteArray) {
        if (payload.size < 2) return
        val raw = payload.copyOfRange(2, payload.size)
        val body = if (payload[1].toInt() == 2) WatchCrypto.ctr(decrypt, raw) else raw
        when (val channel = payload[0].toInt() and 0xF) {
            1 -> handle(ProtoMessage(body))
            5 -> piece(body)
            else -> events.note("canale $channel")
        }
    }

    private fun handle(m: ProtoMessage) {
        val type = m.int(1)
        val subtype = m.int(2)
        when {
            type == 1 && subtype == 26 -> {
                val verify = m.message(3)?.message(31)
                val nonce = verify?.bytes(1)
                val proof = verify?.bytes(2)
                if (nonce == null || proof == null) fail(Failure.REFUSED) else answer(nonce, proof)
            }
            type == 1 && subtype == 27 -> {
                if (ready) return
                val status = m.int(100) ?: 0
                events.note("accesso, stato $status")
                if (encrypt.all { it.toInt() == 0 }) return
                ready = true
                events.authenticated()
                setClock()
                command(2, 2)
                command(2, 78)
                askWornRule()
                askBattery()
                command(8, 10)
                command(8, 14)
                command(8, 8)
                command(17, 0)
                if (liveWanted) startLive()
                if (events.quiet()) events.note("storico: rimandato, telefono a riposo") else sync()
            }
            type == 2 && subtype == 1 -> m.message(4)?.message(2)?.message(1)?.let {
                val charged = it.message(3)?.int(2)?.toLong()?.takeIf { at -> at > 0 }
                if (!batterySeen) events.note("batteria: ricevuta, ultima ricarica " + if (charged != null) "detta dall'orologio" else "non detta")
                batterySeen = true
                it.int(1)?.let { level -> events.battery(level, it.int(2) == 1, charged) }
            }
            type == 2 && subtype == 2 -> m.message(4)?.message(3)?.text(2)?.let { events.firmware(it) }
            type == 2 && subtype == 79 -> m.message(4)?.message(49)?.let {
                // Messo o tolto dal caricatore: si chiede subito a che punto è.
                if (it.int(1) != null) askBattery()
                when (it.int(2)) {
                    1 -> events.worn(true, true)
                    2 -> events.worn(false, true)
                    else -> {}
                }
            } ?: unknown(m)
            type == 2 && subtype == 78 -> m.message(4)?.message(48)?.let {
                it.int(3)?.let { on -> events.worn(on == 1, false) }
                events.note((if (it.int(3) == 1) "al polso" else "non al polso") + if (it.int(1) == 1) ", in carica" else "")
            } ?: unknown(m)
            type == 2 && subtype == 14 -> m.message(4)?.message(35)?.message(1)?.let {
                alerts = it
                val rule = it.int(3)
                events.note("notifiche solo al polso: " + when (rule) { 1 -> "acceso"; 2 -> "spento"; else -> "non detto" })
                if (rule == 1 || rule == 2) events.wornRule(rule == 1)
            } ?: unknown(m)
            type == 2 && subtype == 65 -> m.message(4)?.message(11)?.let { s ->
                events.note("always-on: campi ${s.fields()}")
                ScreenTiming.of(s, false)?.let { events.always(it); events.note("always-on: " + mode(it)) }
            } ?: unknown(m)
            type == 2 && subtype == 24 -> m.message(4)?.message(7)?.let { s ->
                events.note("solleva per attivare: campi ${s.fields()}")
                ScreenTiming.of(s, true)?.let { events.raise(it); events.note("solleva per attivare: " + mode(it)) }
            } ?: unknown(m)
            type == 8 && subtype == 10 -> m.message(10)?.message(8)?.let {
                val every = it.int(2) ?: 0
                val setting = HeartSetting.of(it)
                heart = setting
                events.heart(setting)
                events.note("cuore: campi ${it.fields()}")
                events.note("battito automatico: " + if (it.int(1) == 1) "spento" else if (every == 0) "intelligente" else "ogni $every min")
            } ?: unknown(m)
            type == 8 && subtype == 14 -> m.message(10)?.message(10)?.let {
                relaxReminder = it.message(2)?.int(1) ?: 0
                stressOn = it.int(1) == 1
                events.stressAllDay(stressOn)
                events.relaxReminder(relaxReminder == 1)
                events.note("stress tutto il giorno: " + if (it.int(1) == 1) "acceso" else "spento")
            } ?: unknown(m)
            type == 8 && subtype == 8 -> m.message(10)?.message(7)?.let {
                val low = it.message(4)
                val setting = OxygenSetting(it.int(2) ?: 0, (it.int(1) ?: 0) != 0, it.int(3) ?: 0, low?.int(1) ?: 0, low?.int(2))
                oxygen = setting
                events.oxygen(setting)
                events.note("ossigeno automatico: " + when (setting.mode) { 0 -> "spento"; 1 -> "nel sonno"; else -> "tutto il giorno" })
            } ?: unknown(m)
            // Prima di aprire uno sport all'aperto l'orologio chiede la posizione al telefono e aspetta: 3 = niente permesso, usa il suo GPS.
            type == 8 && subtype == 30 -> {
                // Avviato da Walkly: confermato, senza una posizione dal telefono. Avviato dall'orologio: "nessun permesso", così usa il suo GPS.
                val code = if (sportHere) 0 else 3
                command(8, 30, 10, ProtoWriter().bytes(26, ProtoWriter().int(1, code).int(2, 2).int(3, 10).done()).done())
                events.note(if (sportHere) "allenamento: confermato all'orologio" else "allenamento: l'orologio usa il suo GPS")
            }
            type == 8 && subtype == 26 -> m.message(10)?.message(20)?.let {
                val step = it.int(4) ?: 0
                events.note("allenamento: " + when (step) { 0 -> "iniziato"; 1 -> "in pausa"; 2 -> "ripreso"; else -> "finito" })
                events.sport(step, it.int(3)?.takeIf { type -> type != 0 })
                if (step == 3) sync()
            } ?: unknown(m)
            type == 8 && subtype == 50 -> m.message(10)?.message(42)?.let {
                if (!sportSeen) events.note("allenamento: valori in arrivo (campi ${it.fields()})")
                sportSeen = true
                events.sportStats(it.int(1), it.int(2), it.int(3), it.int(4))
            } ?: unknown(m)
            type == 8 && (subtype == 1 || subtype == 2) -> list(m, subtype == 2)
            type == 8 && subtype == 47 -> m.message(10)?.message(39)?.let {
                if (liveEvents++ == 0) events.note("tempo reale: arrivato (campi ${it.fields()})")
                if (!heartSeen && (it.int(4) ?: 0) > 0) {
                    heartSeen = true
                    events.note("tempo reale: primo battito")
                }
                events.live(it.int(4), it.int(1), it.int(2))
            } ?: unknown(m)
            type == 7 && subtype == 1 -> events.dismissed(m.message(9)?.message(4)?.messages(1).orEmpty().mapNotNull { it.int(1) })
            type == 7 && subtype == 2 -> events.rejected()
            type == 7 && subtype == 16 -> m.message(9)?.message(16)?.text(1)?.let { iconAsked(it) }
            type == 7 && subtype == 15 -> m.message(9)?.message(15)?.let { iconFormat(it) }
            type == 10 && subtype == 3 -> {
                val asked = m.message(12)?.message(5)?.text(1).orEmpty()
                events.note("meteo: chiesto dall'orologio, " + when (asked) {
                    "" -> "posizione attuale"
                    placeSet -> "luogo di Walkly"
                    else -> "un'altra città"
                })
                events.weatherWanted()
            }
            type == 10 && subtype == 5 -> placesReceived(m)
            type == 4 && subtype == 0 -> facesReceived(m)
            // La risposta non basta: vale quello che dice l'elenco riletto.
            type == 4 && (subtype == 1 || subtype == 2) -> events.note("watchface: risposta ${m.message(6)?.int(4) ?: "?"}")
            type == 4 && subtype == 4 -> installAnswer(m)
            type == 17 && subtype == 0 -> alarmsReceived(m)
            // Risposta a una modifica, o sveglia cambiata sull'orologio: vale quello che dice l'elenco.
            type == 17 && subtype in 1..5 -> {
                if ((m.int(100) ?: 0) != 0) events.note("sveglia: esito ${m.int(100)}")
                command(17, 0)
            }
            type == 22 && subtype == 0 -> m.message(24)?.message(2)?.let { uploadAccepted(it) } ?: unknown(m)
            else -> unknown(m)
        }
    }

    /** Per la diagnostica: tipo di messaggio, esito e quali campi contiene. Mai i valori. */
    private fun unknown(m: ProtoMessage) {
        val inside = (3..60).firstNotNullOfOrNull { f ->
            try {
                m.message(f)?.let { " $f(${it.fields()})" }
            } catch (e: Exception) {
                " $f"
            }
        }
        events.note("← ${m.int(1)}/${m.int(2)}" + (m.int(100)?.let { " esito $it" } ?: "") + (inside ?: ""))
    }

    /** L'orologio dimostra di conoscere la chiave; se la prova torna, il telefono fa lo stesso. */
    private fun answer(watchNonce: ByteArray, proof: ByteArray) {
        val keys = WatchCrypto.sessionKeys(secret, phoneNonce, watchNonce)
        val down = keys.copyOfRange(0, 16)
        val up = keys.copyOfRange(16, 32)
        if (!MessageDigest.isEqual(WatchCrypto.hmac(down, watchNonce, phoneNonce), proof)) return fail(Failure.WRONG_KEY)
        decrypt = down
        encrypt = up
        events.note("chiave giusta")
        val phone = ProtoWriter().int(1, 0).float(2, apiLevel.toFloat()).text(3, phoneName).int(4, 224).text(5, region).done()
        val confirm = ProtoWriter()
            .bytes(1, WatchCrypto.hmac(up, phoneNonce, watchNonce))
            .bytes(2, WatchCrypto.ccm(up, keys.copyOfRange(36, 40) + ByteArray(8), phone)).done()
        command(1, 27, 3, ProtoWriter().bytes(32, confirm).done())
    }

    private fun command(type: Int, subtype: Int, field: Int = 0, content: ByteArray? = null) {
        if (over) return
        val m = ProtoWriter().int(1, type).int(2, subtype)
        if (content != null) m.bytes(field, content)
        // Solo i messaggi di accesso viaggiano in chiaro.
        transmit(if (type == 1) byteArrayOf(1, 1) + m.done() else byteArrayOf(1, 2) + WatchCrypto.ctr(encrypt, m.done()))
    }

    /** Al massimo 16 pacchetti in attesa di conferma: gli altri aspettano il loro turno. */
    private val outbox = ArrayDeque<ByteArray>()

    private fun transmit(body: ByteArray) {
        outbox.addLast(body)
        flush()
    }

    private fun flush() {
        while (!over && pending.size < 16) {
            val file = sending?.takeIf { outbox.isEmpty() }
            val body = outbox.removeFirstOrNull() ?: file?.takeIf { it.next < it.count }?.let(::nextPart) ?: return
            file?.flying?.add(seq)
            val frame = Frame.encode(Frame.DATA, seq, body)
            pending.addLast(seq to frame)
            seq = (seq + 1) and 0xFF
            send(frame)
        }
    }

    private companion object {
        /** Il tipo di file "watchface" negli invii; 50 sono le icone. */
        const val FACE = 16
        val ISO: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxxx", Locale.ROOT)
        val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss", Locale.ROOT)
    }

    private fun fail(reason: Failure) {
        if (over) return
        over = true
        events.failed(reason)
    }
}
