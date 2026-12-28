package it.valori.walkly

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.lifecycleScope
import it.valori.walkly.HealthRepository.Access
import it.valori.walkly.ui.Choices
import it.valori.walkly.ui.AboutScreen
import it.valori.walkly.ui.AlarmScreen
import it.valori.walkly.ui.AlarmsScreen
import it.valori.walkly.ui.ConnectScreen
import it.valori.walkly.ui.DetailsScreen
import it.valori.walkly.ui.Icons
import it.valori.walkly.ui.LocalText
import it.valori.walkly.ui.FaceFileScreen
import it.valori.walkly.ui.FacesScreen
import it.valori.walkly.ui.HealthScreen
import it.valori.walkly.ui.GuideScreen
import it.valori.walkly.ui.NoticesScreen
import it.valori.walkly.ui.Shell
import it.valori.walkly.ui.StepsScreen
import it.valori.walkly.ui.Tab
import it.valori.walkly.ui.WalklyTheme
import it.valori.walkly.ui.WatchScreen
import it.valori.walkly.ui.WeatherScreen
import it.valori.walkly.ui.StartScreen
import it.valori.walkly.ui.WorkoutScreen
import it.valori.walkly.ui.WorkoutsScreen
import it.valori.walkly.ui.colors
import it.valori.walkly.ui.sportName
import it.valori.walkly.ui.str
import it.valori.walkly.watch.FaceFile
import it.valori.walkly.watch.NoticeSettings
import it.valori.walkly.watch.Place
import it.valori.walkly.watch.TrackPoint
import it.valori.walkly.watch.WatchFiles
import it.valori.walkly.watch.WatchKey
import it.valori.walkly.watch.WatchLink
import it.valori.walkly.watch.WatchNotice
import it.valori.walkly.watch.WatchNotifications
import it.valori.walkly.watch.WatchService
import it.valori.walkly.watch.WatchStatus
import it.valori.walkly.watch.Weather
import it.valori.walkly.watch.Battery
import it.valori.walkly.watch.Today
import it.valori.walkly.watch.Workout
import it.valori.walkly.watch.live
import it.valori.walkly.widget.StepsWidget
import it.valori.walkly.widget.WidgetWorker
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private lateinit var repo: HealthRepository
    private var job: Job? = null

    private var snap by mutableStateOf<Snapshot?>(null)
    private var phoneSteps by mutableStateOf(true)
    private var cards by mutableStateOf(Cards.DEFAULT)

    /** Si stanno spostando le schede di Passi. */
    private var editing by mutableStateOf(false)
    private var weight by mutableStateOf<Int?>(null)
    private var height by mutableStateOf<Int?>(null)
    private var granted by mutableStateOf<Set<String>>(emptySet())
    private var available by mutableStateOf(true)
    private var background by mutableStateOf(false)
    private var reading by mutableStateOf(false)

    // Allenamenti e, di quello aperto, battito e percorso.
    private var workouts by mutableStateOf<List<Workout>>(emptyList())
    /** La batteria com'era l'ultima volta, finché l'orologio non risponde. */
    private val savedBattery by lazy { Battery.load(applicationContext) }
    private var today by mutableStateOf<Today?>(null)
    private var opened by mutableStateOf<Opened?>(null)

    private companion object {
        /** Le pagine della barra in basso, in ordine. */
        val TABS = listOf(0, 6, 10, 3, 1)
    }

    private class Opened(val key: String, val beats: List<Pair<Long, Int>>, val track: List<TrackPoint>)

    private var goal by mutableIntStateOf(Settings.GOAL_DEFAULT)
    private var kcalGoal by mutableIntStateOf(Settings.KCAL_DEFAULT)
    private var activeGoal by mutableIntStateOf(Settings.ACTIVE_DEFAULT)
    private var lang by mutableStateOf("auto")
    private var theme by mutableStateOf("auto")
    private var miles by mutableStateOf(false)
    private var opacity by mutableIntStateOf(Settings.OPACITY_DEFAULT)

    private val ask = registerForActivityResult(PermissionController.createRequestPermissionResultContract()) { refresh() }

    // Orologio: null = manca il permesso Bluetooth.
    private var watches by mutableStateOf<List<BluetoothDevice>?>(null)
    private var watchKey by mutableStateOf(false)
    private var bluetoothOn by mutableStateOf(false)
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { WatchService.start(this) }
    private val askBluetooth = registerForActivityResult(ActivityResultContracts.RequestPermission()) { lookForWatch() }

    // Notifiche sull'orologio. L'elenco delle app si legge quando si apre la pagina.
    private var noticeAccess by mutableStateOf(false)
    private var noticeApps by mutableStateOf<Set<String>>(emptySet())
    private var apps by mutableStateOf<List<NoticeSettings.App>?>(null)
    private var calls by mutableStateOf(false)
    private var mirror by mutableStateOf(false)
    private var noticeScreen by mutableStateOf(NoticeSettings.Screen.ALWAYS)
    private var wornOnly by mutableStateOf(false)
    // Meteo.
    private var canLocate by mutableStateOf(false)
    private var precise by mutableStateOf(false)
    private var places by mutableStateOf<List<Place>?>(null)
    private var searchFailed by mutableStateOf(false)
    private val askLocation = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        canLocate = Weather.canLocate(this)
        precise = Weather.precise(this)
        if (canLocate) Weather.refresh(this, force = true)
    }

    // La watchface scelta dal telefono, da installare sull'orologio.
    private var faceFile by mutableStateOf<FaceFile?>(null)
    private var faceProblem by mutableStateOf<Int?>(null)
    private var facePicked by mutableIntStateOf(0)
    private val pickFace = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) readFace(uri) }

    private val askCalls = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        repo = HealthRepository(this)
        snap = Snapshot.load(this)
        goal = Settings.goal(this)
        kcalGoal = Settings.kcalGoal(this)
        activeGoal = Settings.activeGoal(this)
        lang = Lang.pref(this)
        theme = Settings.theme(this)
        miles = Settings.miles(this)
        phoneSteps = Settings.phoneSteps(this)
        cards = Settings.cards(this)
        weight = Settings.weight(this)
        height = Settings.height(this)

        setContent {
            WalklyTheme(theme, lang) {
                // 0 = Passi, 1 = Dettagli, 2 = Dati da Health Connect (da Passi o Dettagli), 3 = Orologio, 4 = Notifiche, 5 = Meteo (da Orologio), 6 = Allenamenti, 7 = un allenamento, 8 = avvio (da Allenamenti), 9 = guida al collegamento (da Dettagli), 10 = Sveglie, 11 = una sveglia, 12 = informazioni (da Dettagli), 13 = watchface (da Orologio), 14 = un file di watchface (da 13), 15 = cosa misura l'orologio (da Orologio)
                var page by rememberSaveable { mutableIntStateOf(0) }
                var tab by rememberSaveable { mutableIntStateOf(0) }
                var alarmId by rememberSaveable { mutableIntStateOf(0) }
                var workoutKey by rememberSaveable { mutableStateOf("") }
                val workout = workouts.firstOrNull { it.key == workoutKey }
                val openWorkout = { w: Workout -> workoutKey = w.key; page = 7 }
                val openWatch = { lookForWatch(); tab = 3; page = 3 }
                val scroll = rememberScrollState()
                val watch by WatchLink.state.collectAsState()
                // Finita una lettura dello storico, schermate e widget si aggiornano.
                LaunchedEffect(watch.syncedAt) { if (watch.syncedAt > (snap?.readAt ?: 0L)) refresh() }
                // Partito l'allenamento, si torna alla scheda dove lo si segue.
                LaunchedEffect(watch.sport != null) { if (watch.sport != null && page == 8) { page = 6; tab = 6 } }
                LaunchedEffect(facePicked) { if (facePicked > 0) { page = 14; tab = 3 } }
                // Il file scelto non si conserva se Android chiude l'app.
                LaunchedEffect(Unit) { if (page == 14 && facePicked == 0) page = 13 }
                // Si modifica solo la pagina Passi: andando altrove la modifica finisce.
                LaunchedEffect(page) { if (page != 0) editing = false }
                BackHandler(page != 0 || editing) {
                    if (page == 0) editing = false else if (page == 14) page = 13 else if (page !in TABS) page = tab else { page = 0; tab = 0 }
                }
                val title = when (page) {
                    0 -> str(R.string.app_name)
                    1 -> str(R.string.tab_details)
                    2 -> str(R.string.hc_page)
                    4 -> str(R.string.notices)
                    5 -> str(R.string.weather)
                    6 -> str(R.string.workouts)
                    7 -> workout?.let { sportName(LocalText.current, it.type) } ?: str(R.string.workout)
                    8 -> str(R.string.sport_start)
                    9 -> str(R.string.guide)
                    12 -> str(R.string.about)
                    13 -> str(R.string.faces)
                    14 -> str(R.string.faces_new)
                    15 -> str(R.string.health)
                    10 -> str(R.string.alarms)
                    11 -> str(if (alarmId == 0) R.string.alarm_new else R.string.alarm)
                    else -> str(R.string.watch)
                }
                Box(
                    Modifier.fillMaxSize().background(colors.bg)
                        .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)),
                ) {
                    Shell(
                        title, page,
                        listOf(Tab(str(R.string.tab_steps), Icons.STEPS), Tab(str(R.string.workouts), Icons.WORKOUTS), Tab(str(R.string.alarms), Icons.ALARM), Tab(str(R.string.watch), Icons.WATCH), Tab(str(R.string.tab_details), Icons.DETAILS)),
                        TABS.indexOf(tab), scroll, { if (TABS[it] == 3) openWatch() else { tab = TABS[it]; page = tab } },
                        refreshing = reading, onRefresh = if (page in TABS && !editing) ::refreshAll else null,
                        action = if (page == 0 && editing) str(R.string.cards_done) to { editing = false } else null,
                    ) {
                        val data = Access.entries.filter { it != Access.BACKGROUND }
                        val count = data.count { it.permission in granted }
                        when (page) {
                            0 -> StepsScreen(
                                snap?.forToday()?.live(watch), goal, kcalGoal, activeGoal, connected = snap == null || (available && count > 0) || watchKey, reading,
                                watch = if (watchKey) watch else null, today, onWatch = openWatch,
                                onConnect = { page = 2 }, onHealth = { tab = 3; page = 15 },
                                weather = Weather.state.collectAsState().value, onWeather = { page = 5 },
                                cards, editing, scroll, { editing = it }, ::changeCards,
                            )
                            1 -> DetailsScreen(
                                count, data.size, choices(), snap?.live(watch)?.dataAt ?: 0L, snap?.readAt ?: 0L, reading,
                                phoneSteps, snap?.forToday()?.live(watch)?.phone?.extra, ::usePhoneSteps,
                                onConnect = { page = 2 }, onGuide = { page = 9 }, onCards = { page = 0; tab = 0; editing = true }, onAbout = { page = 12 },
                                onLink = { open(Intent(Intent.ACTION_VIEW, Uri.parse(it)), R.string.about_no_browser) },
                            )
                            3 -> WatchScreen(
                                watch, watch.power ?: savedBattery, watchKey, watches?.map(::nameOf), bluetoothOn,
                                onAsk = { askBluetooth.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                                onKey = ::saveKey,
                                onClearKey = { WatchLink.forget(this@MainActivity); WatchKey.clear(this@MainActivity); watchKey = false },
                                onConnect = { i -> watches?.getOrNull(i)?.let(::connectWatch) },
                                onBattery = ::appInfo,
                                onDisconnect = { WatchLink.forget(this@MainActivity) },
                                onNotices = { page = 4 }, onWeather = { page = 5 }, onFaces = { page = 13 }, onHealth = { page = 15 }, onGuide = { page = 9 },
                            )
                            9 -> GuideScreen { open(Intent(Intent.ACTION_VIEW, Uri.parse(it)), R.string.about_no_browser) }
                            12 -> AboutScreen(watch.log) { open(Intent(Intent.ACTION_VIEW, Uri.parse(it)), R.string.about_no_browser) }
                            13 -> FacesScreen(
                                watch, onAsk = { WatchLink.askFaces() }, onWatch = openWatch, onPick = WatchLink::face, onFile = ::chooseFace,
                                onLink = { open(Intent(Intent.ACTION_VIEW, Uri.parse(it)), R.string.about_no_browser) },
                            )
                            14 -> FaceFileScreen(watch, faceFile, faceProblem, ::chooseFace, WatchLink::install, onList = { page = 13 })
                            15 -> HealthScreen(
                                watch, onWatch = openWatch, onHeart = { WatchLink.heart(it) }, onStress = { WatchLink.stressAllDay(it) },
                                onRelax = { WatchLink.relax(it) }, onOxygen = { WatchLink.oxygenMode(it) },
                            )
                            10 -> AlarmsScreen(
                                watch, onAsk = { WatchLink.askAlarms() }, onWatch = openWatch,
                                onOpen = { alarmId = it?.id ?: 0; page = 11 }, onChange = WatchLink::alarm,
                            )
                            11 -> AlarmScreen(
                                watch, alarmId, onChange = { before, after -> WatchLink.alarm(before, after) }, onBack = { page = 10 },
                            )
                            6 -> WorkoutsScreen(
                                if (watchKey) watch else null, workouts, openWorkout,
                                onStart = { page = 8 }, onSport = { WatchLink.changeSport(it) }, onWatch = openWatch,
                            )
                            8 -> StartScreen(watch) { WatchLink.startSport(it) }
                            7 -> workout?.let { w ->
                                LaunchedEffect(w.key, workouts) {
                                    opened = withContext(Dispatchers.IO) { Opened(w.key, WatchFiles.beats(applicationContext, w), WatchFiles.track(applicationContext, w)) }
                                }
                                val more = opened?.takeIf { it.key == w.key }
                                WorkoutScreen(w, more?.beats.orEmpty(), more?.track.orEmpty())
                            }
                            5 -> WeatherScreen(
                                Weather.state.collectAsState().value, canLocate, precise, places, searchFailed,
                                onMode = ::weatherMode, onSearch = ::searchCity,
                                onPlace = { places = null; Weather.setCity(applicationContext, it) },
                                onAsk = ::requestLocation, onAppInfo = ::appInfo,
                                onRefresh = { Weather.refresh(applicationContext, force = true) },
                                shown = cards.none { it.card == Card.WEATHER && it.hidden },
                                onShown = { on -> changeCards(Cards.change(cards, Card.WEATHER) { it.copy(hidden = !on) }) },
                            )
                            4 -> {
                                LaunchedEffect(Unit) { if (apps == null) apps = withContext(Dispatchers.IO) { NoticeSettings.installed(applicationContext) } }
                                NoticesScreen(
                                    noticeAccess, watch.status == WatchStatus.READY, calls, mirror, noticeScreen, wornOnly,
                                    watch.worn.takeIf { watch.status == WatchStatus.READY }, apps, noticeApps,
                                    onAccess = { open(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS), R.string.watch_battery_missing) },
                                    onAppInfo = ::appInfo,
                                    onCalls = { calls = it; NoticeSettings.setCalls(applicationContext, it); if (it) askCalls.launch(Manifest.permission.ANSWER_PHONE_CALLS) },
                                    onMirror = { mirror = it; NoticeSettings.setMirror(applicationContext, it) },
                                    onScreen = { noticeScreen = it; NoticeSettings.setScreen(applicationContext, it) },
                                    onWornOnly = { wornOnly = it; NoticeSettings.setWornOnly(applicationContext, it) },
                                    onAll = { on ->
                                        NoticeSettings.setApps(applicationContext, if (on) apps.orEmpty().map { it.pkg }.toSet() else emptySet())
                                        noticeApps = NoticeSettings.apps(applicationContext)
                                    },
                                    onApp = { pkg, on -> NoticeSettings.setApp(applicationContext, pkg, on); noticeApps = NoticeSettings.apps(applicationContext) },
                                    onTest = ::testNotice,
                                )
                            }
                            else -> ConnectScreen(
                                available, granted, background,
                                onAsk = ::request,
                                onRevoke = ::managePermissions,
                                onHealthConnect = { open(HealthRepository.healthConnectSettings(), R.string.hc_missing) },
                                onInstall = { open(HealthRepository.installHealthConnect(), R.string.hc_missing) },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // L'opacità può cambiare anche dalla finestra del widget.
        opacity = Settings.opacity(this)
        WatchLink.askAlarms()
        noticeAccess = NoticeSettings.access(this)
        noticeApps = NoticeSettings.apps(this)
        calls = NoticeSettings.calls(this)
        mirror = NoticeSettings.mirror(this)
        noticeScreen = NoticeSettings.screen(this)
        wornOnly = NoticeSettings.wornOnly(this)
        lookForWatch()
        WatchLink.visible(true)
        canLocate = Weather.canLocate(this)
        precise = Weather.precise(this)
        Weather.load(this)
        Weather.refresh(this)
        if (watchKey && WatchLink.remembered(this)) {
            WatchLink.resume(this)
            WatchService.start(this)
        }
        if (StepsWidget.hasWidgets(this) || WatchLink.remembered(this)) WidgetWorker.schedule(this)
        refresh()
    }

    /** Il collegamento continua in WatchService; il widget parte dagli ultimi valori visti nell'app. */
    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        WatchLink.visible(false)
        snap?.forToday()?.live(WatchLink.state.value)?.save(applicationContext)
        StepsWidget.updateAll(applicationContext)
    }

    private fun connectWatch(device: BluetoothDevice) {
        WatchLink.connect(applicationContext, device)
        WatchService.start(this)
        WidgetWorker.schedule(this)
        // La notifica fissa si può anche rifiutare: il collegamento funziona lo stesso.
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun weatherMode(mode: Weather.Mode) {
        places = null
        searchFailed = false
        if (mode == Weather.mode(this)) return
        Weather.setMode(this, mode)
        WidgetWorker.schedule(this)
        if (mode == Weather.Mode.NEAR && !precise) requestLocation()
    }

    /** Android vuole le due richieste insieme: chi risponde può comunque dare solo quella approssimata. */
    private fun requestLocation() =
        askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))

    private fun searchCity(text: String) {
        lifecycleScope.launch {
            searchFailed = false
            places = try {
                withContext(Dispatchers.IO) { Weather.search(applicationContext, text) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                searchFailed = true
                null
            }
        }
    }

    private fun appInfo() =
        open(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)), R.string.watch_battery_missing)

    private fun testNotice() {
        val now = System.currentTimeMillis()
        WatchLink.notify(WatchNotice(WatchNotifications.id("test"), packageName, "Walkly", "Walkly", Lang.s(this, R.string.notices_test_text), now, null))
    }

    private fun lookForWatch() {
        watchKey = WatchKey.exists(this)
        bluetoothOn = WatchLink.bluetoothOn(this)
        watches = if (WatchLink.allowed(this)) WatchLink.candidates(this) else null
    }

    private fun nameOf(d: BluetoothDevice): String = try {
        d.name
    } catch (e: SecurityException) {
        null
    } ?: "?"

    private fun saveKey(text: String): Boolean {
        val key = WatchKey.parse(text) ?: return false
        watchKey = WatchKey.save(this, key)
        return watchKey
    }

    /** Chiesto dall'utente: ricollega l'orologio se serve, rilegge il suo storico e Health Connect. */
    private fun refreshAll() {
        if (watchKey) {
            WatchLink.resume(this)
            WatchLink.sync()
            WatchLink.askAlarms()
        }
        Weather.refresh(this)
        refresh()
    }

    /** Rilegge Health Connect e aggiorna schermata e widget. */
    private fun refresh() {
        // I permessi si ricontrollano sempre, anche durante una lettura già partita: gli interruttori li seguono.
        if (job?.isActive == true) {
            lifecycleScope.launch { granted = repo.granted() }
            return
        }
        job = lifecycleScope.launch {
            reading = true
            try {
                available = repo.available()
                granted = repo.granted()
                background = repo.backgroundSupported()
                val s = withContext(Dispatchers.IO) { repo.read().also { it.save(applicationContext) } }
                snap = s
                workouts = withContext(Dispatchers.IO) { WatchFiles.workouts(applicationContext) }
                today = withContext(Dispatchers.IO) { WatchFiles.today(applicationContext) }
                StepsWidget.updateAll(applicationContext)
            } finally {
                reading = false
            }
        }
    }

    private fun changeCards(value: List<Slot>) {
        cards = value
        Settings.setCards(this, value)
    }

    private fun usePhoneSteps(on: Boolean) {
        phoneSteps = on
        Settings.setPhoneSteps(this, on)
        recount()
    }

    /** Rifà i conti dopo una scelta che li cambia: una lettura già partita userebbe quella di prima. */
    private fun recount() {
        job?.cancel()
        refresh()
    }

    private fun request(permissions: Set<String>) {
        try {
            ask.launch(permissions)
        } catch (e: Exception) {
            open(HealthRepository.healthConnectSettings(), R.string.hc_missing)
        }
    }

    /** I permessi di Walkly in Health Connect; se quella pagina non si apre, Health Connect. */
    private fun managePermissions() {
        try {
            startActivity(requireNotNull(HealthRepository.walklyPermissions(this)))
        } catch (e: Exception) {
            open(HealthRepository.healthConnectSettings(), R.string.hc_missing)
        }
    }

    private fun chooseFace() {
        try {
            // Android non conosce i file .face: si mostrano tutti e si controlla dopo.
            pickFace.launch(arrayOf("*/*"))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, Lang.s(this, R.string.faces_no_picker), Toast.LENGTH_SHORT).show()
        }
    }

    private fun readFace(uri: Uri) {
        // Durante un invio resta in vista il file che sta partendo.
        if (WatchLink.state.value.faceInstall?.busy == true) return
        WatchLink.installSeen()
        WatchLink.askFaces()
        faceFile = null
        faceProblem = null
        facePicked++
        lifecycleScope.launch {
            val read = withContext(Dispatchers.IO) {
                try {
                    contentResolver.openInputStream(uri)?.use { input ->
                        val out = ByteArrayOutputStream()
                        val piece = ByteArray(64 * 1024)
                        // Un byte oltre il massimo basta per dire che è troppo grande.
                        while (out.size() <= FaceFile.MAX_SIZE) {
                            val n = input.read(piece)
                            if (n < 0) break
                            out.write(piece, 0, n)
                        }
                        FaceFile.read(out.toByteArray())
                    }
                } catch (e: Exception) {
                    null
                }
            }
            faceFile = read?.face
            faceProblem = when (read?.problem) {
                null -> if (read == null) R.string.faces_unreadable else null
                FaceFile.Problem.NOT_A_FACE -> R.string.faces_not_a_face
                FaceFile.Problem.OTHER_SCREEN -> R.string.faces_other_screen
                FaceFile.Problem.TOO_BIG -> R.string.faces_too_big
            }
        }
    }

    private fun open(intent: Intent?, error: Int) {
        try {
            startActivity(requireNotNull(intent))
        } catch (e: Exception) {
            Toast.makeText(this, Lang.s(this, error), Toast.LENGTH_SHORT).show()
        }
    }

    private fun choices() = Choices(
        goal, { goal = it; Settings.setGoal(this, it); StepsWidget.updateAll(this) },
        kcalGoal, { kcalGoal = it; Settings.setKcalGoal(this, it); StepsWidget.updateAll(this) },
        activeGoal, { activeGoal = it; Settings.setActiveGoal(this, it); StepsWidget.updateAll(this) },
        lang, { lang = it; Lang.set(this, it); StepsWidget.updateAll(this) },
        theme, { theme = it; Settings.setTheme(this, it); StepsWidget.updateAll(this) },
        weight, { weight = it; Settings.setWeight(this, it); recount() },
        height, { height = it; Settings.setHeight(this, it); recount() },
        miles, { miles = it; Settings.setMiles(this, it); StepsWidget.updateAll(this) },
        opacity, { opacity = it; Settings.setOpacity(this, it); StepsWidget.updateAll(this) },
    )
}
