/*
Il dialogo con i server Xiaomi è ricavato da Xiaomi Cloud Tokens Extractor
(https://github.com/PiotrMachowski/Xiaomi-cloud-tokens-extractor):

MIT License

Copyright (c) 2020 Piotr Machowski

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
*/
package it.valori.walkly.watch

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Trova la chiave dell'orologio nell'account Xiaomi, come fa Xiaomi Cloud Tokens Extractor di Piotr Machowski (licenza MIT).
 * L'accesso avviene nel browser, sul sito di Xiaomi: Walkly non vede la password. Il permesso che riceve sta solo in memoria,
 * serve a leggere l'elenco degli orologi e si butta appena finito. Qui non si scrive niente nel registro.
 */
object KeyFinder {
    enum class Problem { NETWORK, EXPIRED, NOT_FOUND, CHANGED }

    sealed interface State {
        data object Idle : State
        data object Asking : State
        /** Da aprire nel browser: la pagina di accesso di Xiaomi. */
        class Login(val url: String) : State
        data object Searching : State
        /** Più di un orologio nell'account: sceglie l'utente. */
        class Choose(val names: List<String>) : State
        data object Saved : State
        /** Una chiave c'è già: non si tocca, si dice solo se è quella trovata. */
        class Compared(val same: Boolean) : State
        class Failed(val problem: Problem) : State
    }

    internal class Found(val name: String, val key: ByteArray)

    private val mutable = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = mutable
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var found: List<Found> = emptyList()

    fun start(c: Context) {
        val app = c.applicationContext
        stop()
        mutable.value = State.Asking
        job = scope.launch {
            val end = try {
                val cloud = XiaomiCloud(::request)
                val login = cloud.ask()
                ensureActive()
                mutable.value = State.Login(login)
                val limit = SystemClock.elapsedRealtime() + cloud.seconds * 1000L
                while (!cloud.entered()) {
                    ensureActive()
                    if (SystemClock.elapsedRealtime() > limit) throw Failure(Problem.EXPIRED)
                    delay(1000)
                }
                ensureActive()
                mutable.value = State.Searching
                val list = cloud.watches()
                ensureActive()
                when (list.size) {
                    0 -> State.Failed(Problem.NOT_FOUND)
                    1 -> keep(app, list[0].key)
                    else -> State.Choose(list.map { it.name }).also { found = list }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Failure) {
                State.Failed(e.problem)
            } catch (e: IOException) {
                State.Failed(Problem.NETWORK)
            } catch (e: RuntimeException) {
                // Risposte diverse dal previsto (org.json lancia JSONException, che è controllata solo in Java).
                State.Failed(Problem.CHANGED)
            } catch (e: org.json.JSONException) {
                State.Failed(Problem.CHANGED)
            }
            ensureActive()
            mutable.value = end
        }
    }

    fun choose(c: Context, i: Int) {
        val key = found.getOrNull(i)?.key ?: return
        found = emptyList()
        mutable.value = keep(c.applicationContext, key)
    }

    /** Lascia perdere, o l'esito è stato visto. */
    fun stop() {
        job?.cancel()
        job = null
        found = emptyList()
        mutable.value = State.Idle
    }

    private fun keep(c: Context, key: ByteArray): State {
        if (WatchKey.exists(c)) WatchKey.load(c)?.let { return State.Compared(it.contentEquals(key)) }
        return if (WatchKey.save(c, key)) State.Saved else State.Failed(Problem.CHANGED)
    }

    internal class Failure(val problem: Problem) : Exception()

    internal class Reply(val code: Int, val body: String, val cookies: List<String>, val location: String?)

    /** Una richiesta HTTPS, senza seguire da sola i rinvii. */
    private fun request(method: String, url: String, headers: Map<String, String>): Reply {
        val http = URL(url).openConnection() as HttpURLConnection
        try {
            http.requestMethod = method
            http.instanceFollowRedirects = false
            http.connectTimeout = 15_000
            http.readTimeout = 15_000
            for ((k, v) in headers) http.setRequestProperty(k, v)
            if (method == "POST") http.setFixedLengthStreamingMode(0).also { http.doOutput = true; http.outputStream.close() }
            val code = http.responseCode
            val body = if (code == 200) http.inputStream.use { from -> ByteArrayOutputStream().also { from.copyTo(it) }.toString("UTF-8") } else ""
            val cookies = http.headerFields.filterKeys { it.equals("Set-Cookie", true) }.values.flatten()
            return Reply(code, body, cookies, http.getHeaderField("Location"))
        } finally {
            http.disconnect()
        }
    }
}

/** Il dialogo con i server Xiaomi. [request] fa una richiesta; tutto il resto è calcolo. */
internal class XiaomiCloud(private val request: (method: String, url: String, headers: Map<String, String>) -> KeyFinder.Reply) {
    private val random = SecureRandom()
    private val agent = List(18) { 'a' + random.nextInt(26) }.joinToString("") + "-" +
        List(13) { 'A' + random.nextInt(5) }.joinToString("") + " APP/com.xiaomi.mihome APPV/10.5.201"
    private var waiting = ""
    private var user = ""
    private var security = ""
    private var token = ""
    var seconds = 300
        private set

    /** Chiede a Xiaomi una pagina di accesso e ne dà l'indirizzo. */
    fun ask(): String {
        val query = query(mapOf(
            "_qrsize" to "480", "qs" to "%3Fsid%3Dxiaomiio%26_json%3Dtrue", "callback" to "https://sts.api.io.mi.com/sts", "_hasLogo" to "false",
            "sid" to "xiaomiio", "serviceParam" to "", "_locale" to "en_GB", "_dc" to System.currentTimeMillis().toString(),
        ))
        val r = get("https://account.xiaomi.com/longPolling/loginUrl?$query")
        if (r.code != 200) throw KeyFinder.Failure(KeyFinder.Problem.CHANGED)
        val o = json(r.body)
        waiting = checked(o.getString("lp"))
        seconds = o.optInt("timeout", 300).coerceIn(60, 900)
        return checked(o.getString("loginUrl"))
    }

    /** true quando l'utente è entrato. Va richiamato: la risposta arriva solo allora. */
    fun entered(): Boolean {
        val r = try {
            get(waiting)
        } catch (e: IOException) {
            // Attesa finita, o telefono senza rete per un momento mentre si è nel browser.
            return false
        }
        if (r.code != 200) return false
        val o = json(r.body)
        if (!o.has("ssecurity")) return false
        user = o.get("userId").toString()
        security = o.getString("ssecurity")
        token = serviceToken(checked(o.getString("location")))
        return true
    }

    private fun serviceToken(first: String): String {
        var url = first
        repeat(6) {
            val r = get(url)
            r.cookies.firstOrNull { it.startsWith("serviceToken=") }?.let { return it.substringAfter('=').substringBefore(';') }
            url = checked(URL(URL(url), r.location ?: throw KeyFinder.Failure(KeyFinder.Problem.CHANGED)).toString())
        }
        throw KeyFinder.Failure(KeyFinder.Problem.CHANGED)
    }

    /** Gli orologi con una chiave valida, dal primo server che ne ha. */
    fun watches(): List<KeyFinder.Found> {
        var answered = false
        for (server in SERVERS) {
            val homes = LinkedHashMap<String, String>()
            val own = call(server, "/v2/homeroom/gethome", """{"fg": true, "fetch_share": true, "fetch_share_dev": true, "limit": 300, "app_ver": 7}""") ?: continue
            answered = true
            for (h in own.optJSONArray("homelist").items()) homes[h.get("id").toString()] = user
            for ((id, owner) in homes) {
                val all = call(server, "/v2/home/home_device_list", """{"home_owner": $owner,"home_id": $id,  "limit": 200,  "get_split_device": true, "support_smart_home": true}""")
                val list = all?.optJSONArray("device_info").items().filter(::isWatch).mapNotNull { d ->
                    WatchKey.parse(d.optString("token"))?.let { KeyFinder.Found(d.optString("name").ifBlank { d.optString("model") }, it) }
                }
                if (list.isNotEmpty()) return list.distinctBy { it.key.toList() }
            }
        }
        if (!answered) throw KeyFinder.Failure(KeyFinder.Problem.CHANGED)
        return emptyList()
    }

    private fun isWatch(d: JSONObject) = (d.optString("model") + " " + d.optString("name")).lowercase().let { "miwear" in it || "watch" in it }

    private fun JSONArray?.items(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    /** Una domanda cifrata; null se quel server non risponde come previsto. */
    private fun call(server: String, path: String, data: String): JSONObject? {
        val nonce = Base64.getEncoder().encodeToString(ByteArray(8).also(random::nextBytes) + ByteBuffer.allocate(4).putInt((System.currentTimeMillis() / 60_000).toInt()).array())
        val signed = signed(security, nonce)
        val url = "https://" + (if (server == "cn") "" else "$server.") + "api.io.mi.com/app" + path
        val r = try {
            request("POST", url + "?" + query(sealed(path, signed, nonce, security, data)), mapOf(
                "Accept-Encoding" to "identity", "User-Agent" to agent, "Content-Type" to "application/x-www-form-urlencoded",
                "x-xiaomi-protocal-flag-cli" to "PROTOCAL-HTTP2", "MIOT-ENCRYPT-ALGORITHM" to "ENCRYPT-RC4",
                "Cookie" to "userId=$user; yetAnotherServiceToken=$token; serviceToken=$token; locale=en_GB; timezone=GMT+02:00; is_daylight=1; dst_offset=3600000; channel=MI_APP_STORE",
            ))
        } catch (e: SocketTimeoutException) {
            return null
        }
        if (r.code != 200) return null
        return JSONObject(String(rc4(signed, Base64.getDecoder().decode(r.body.trim())))).optJSONObject("result")
    }

    /** I cookie di ogni sito, rimandati solo a quello. */
    private val cookies = HashMap<String, LinkedHashMap<String, String>>()

    private fun get(url: String): KeyFinder.Reply {
        val own = cookies.getOrPut(URL(url).host) { LinkedHashMap() }
        val headers = mapOf("User-Agent" to agent) + if (own.isEmpty()) emptyMap() else mapOf("Cookie" to own.entries.joinToString("; ") { "${it.key}=${it.value}" })
        return request("GET", url, headers).also { r ->
            for (c in r.cookies) own[c.substringBefore('=').trim()] = c.substringAfter('=').substringBefore(';')
        }
    }

    companion object {
        /** Prima l'Europa, poi gli altri. */
        private val SERVERS = listOf("de", "sg", "us", "i2", "in", "ru", "tw", "cn")

        /** Solo indirizzi di Xiaomi, e solo cifrati. */
        internal fun checked(url: String): String {
            val u = URL(url)
            if (u.protocol != "https" || u.userInfo != null || (HOSTS.none { u.host == it || u.host.endsWith(".$it") })) throw KeyFinder.Failure(KeyFinder.Problem.CHANGED)
            return url
        }

        private val HOSTS = listOf("xiaomi.com", "mi.com")

        private fun json(text: String) = JSONObject(text.replace("&&&START&&&", ""))

        private fun query(m: Map<String, String>) = m.entries.joinToString("&") { URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8") }

        internal fun signed(security: String, nonce: String): String = Base64.getEncoder().encodeToString(
            MessageDigest.getInstance("SHA-256").digest(Base64.getDecoder().decode(security) + Base64.getDecoder().decode(nonce)),
        )

        internal fun sealed(path: String, signed: String, nonce: String, security: String, data: String): Map<String, String> {
            fun signature(m: Map<String, String>) = Base64.getEncoder().encodeToString(
                MessageDigest.getInstance("SHA-1").digest((listOf("POST", path) + m.map { "${it.key}=${it.value}" } + signed).joinToString("&").toByteArray()),
            )
            val open = linkedMapOf("data" to data)
            open["rc4_hash__"] = signature(open)
            val closed = LinkedHashMap(open.mapValues { Base64.getEncoder().encodeToString(rc4(signed, it.value.toByteArray())) })
            closed["signature"] = signature(closed)
            closed["ssecurity"] = security
            closed["_nonce"] = nonce
            return closed
        }

        /** RC4 senza i primi 1024 byte; cifrare e decifrare sono la stessa cosa. */
        internal fun rc4(password: String, data: ByteArray): ByteArray {
            val key = Base64.getDecoder().decode(password)
            val s = IntArray(256) { it }
            var j = 0
            fun swap(a: Int, b: Int) { val t = s[a]; s[a] = s[b]; s[b] = t }
            for (i in 0..255) {
                j = (j + s[i] + (key[i % key.size].toInt() and 255)) and 255
                swap(i, j)
            }
            var i = 0
            j = 0
            fun next(): Int {
                i = (i + 1) and 255
                j = (j + s[i]) and 255
                swap(i, j)
                return s[(s[i] + s[j]) and 255]
            }
            repeat(1024) { next() }
            return ByteArray(data.size) { (data[it].toInt() xor next()).toByte() }
        }
    }
}
