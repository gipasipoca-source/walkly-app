package it.valori.walkly

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.runtime.remember
import kotlin.math.ceil
import java.io.IOException
import androidx.compose.runtime.snapshots.Snapshot as Reading
import androidx.activity.result.PickVisualMediaRequest
import android.graphics.Rect
import android.graphics.ImageDecoder
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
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
import androidx.compose.runtime.mutableLongStateOf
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
import it.valori.walkly.ui.BackgroundCard
import it.valori.walkly.ui.ConnectScreen
import it.valori.walkly.ui.DetailsScreen
import it.valori.walkly.ui.DiaryDayScreen
import it.valori.walkly.ui.DiaryScreen
import it.valori.walkly.ui.Icons
import it.valori.walkly.ui.LocalText
import it.valori.walkly.ui.FaceFileScreen
import it.valori.walkly.ui.FacesScreen
import it.valori.walkly.ui.HealthScreen
import it.valori.walkly.ui.GuideScreen
import it.valori.walkly.ui.NoticesScreen
import it.valori.walkly.ui.ScreenScreen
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
import it.valori.walkly.watch.FaceEdit
import it.valori.walkly.watch.FaceFile
import it.valori.walkly.watch.OwnFaces
import it.valori.walkly.watch.FaceKit
import it.valori.walkly.watch.FaceSources
import it.valori.walkly.watch.SleepChoice
import it.valori.walkly.watch.SleepReport
import it.valori.walkly.watch.WatchFace
import it.valori.walkly.watch.KeyFinder
import it.valori.walkly.watch.GoalNotice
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
import it.valori.walkly.watch.WatchTimer
import it.valori.walkly.watch.Weather
import it.valori.walkly.watch.Battery
import it.valori.walkly.watch.Today
import it.valori.walkly.watch.Workout
import it.valori.walkly.watch.live
import it.valori.walkly.ui.NewsDialog
import it.valori.walkly.ui.Reminder
import it.valori.walkly.ui.UpdateActions
import it.valori.walkly.ui.UpdateCard
import it.valori.walkly.ui.UpdateDialog
import it.valori.walkly.update.Phase
import it.valori.walkly.update.Updater
import it.valori.walkly.update.Window
import it.valori.walkly.widget.StepsWidget
import it.valori.walkly.widget.WidgetWorker
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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

    // La cronologia, e le misure del giorno aperto.
    private var diary by mutableStateOf<List<DayLog>?>(null)
    private var dayDetails by mutableStateOf<Today?>(null)

    private companion object {
        /** Le pagine della barra in basso, in ordine. */
        val TABS = listOf(0, 6, 10, 3, 1)

        /** Ogni quanto si aggiorna la cronologia mentre non è aperta. */
        const val DIARY_EVERY = 6 * 60 * 60 * 1000L
    }

    private class Opened(val key: String, val beats: List<Pair<Long, Int>>, val track: List<TrackPoint>)

    private var goal by mutableIntStateOf(Settings.GOAL_DEFAULT)
    private var kcalGoal by mutableIntStateOf(Settings.KCAL_DEFAULT)
    private var activeGoal by mutableIntStateOf(Settings.ACTIVE_DEFAULT)
    private var lang by mutableStateOf("auto")
    private var weatherJob: Job? = null
    private var theme by mutableStateOf("sport")
    private var miles by mutableStateOf(false)
    private var opacity by mutableIntStateOf(Settings.OPACITY_DEFAULT)

    private val ask = registerForActivityResult(PermissionController.createRequestPermissionResultContract()) { refresh() }

    // Orologio: null = manca il permesso Bluetooth.
    private var watches by mutableStateOf<List<BluetoothDevice>?>(null)
    private var watchKey by mutableStateOf(false)
    private var bluetoothOn by mutableStateOf(false)
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { WatchService.start(this) }

    // Notifica degli aggiornamenti. Se Android non mostra più la richiesta, si aprono le sue impostazioni.
    private var canNotify by mutableStateOf(true)
    private var watchEvery by mutableIntStateOf(15)
    private var unrestricted by mutableStateOf(true)
    private val askUpdates = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        canNotify = ok
        if (!ok && Build.VERSION.SDK_INT >= 33 && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) appInfo()
    }
    private val askBluetooth = registerForActivityResult(ActivityResultContracts.RequestPermission()) { lookForWatch() }

    // Notifiche sull'orologio. L'elenco delle app si legge quando si apre la pagina.
    private var noticeAccess by mutableStateOf(false)
    private var noticeApps by mutableStateOf<Set<String>>(emptySet())
    private var apps by mutableStateOf<List<NoticeSettings.App>?>(null)
    private var calls by mutableStateOf(false)
    private var goalNotice by mutableStateOf(false)
    private var quietNotices by mutableStateOf(false)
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
    // Una di quelle di Walkly; null se è un file del telefono.
    private var faceEntry by mutableStateOf<OwnFaces.Entry?>(null)
    /** Il vetro scelto; null se questa watchface non ha la scelta. */
    private var faceGlass by mutableStateOf<Boolean?>(null)
    private var faceKit by mutableStateOf<FaceKit?>(null)
    private var facePhoto by mutableStateOf<IntArray?>(null)
    private var faceJob: Job? = null
    /** La watchface già sull'orologio di cui si cambia il colore, e com'era; null = se ne sceglie una nuova. */
    private var faceAgain by mutableStateOf<Pair<WatchFace, FaceEdit>?>(null)
    private var faceSources by mutableStateOf<Map<String, FaceSources.Source>>(emptyMap())
    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) readPhoto(uri) }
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
        watchEvery = Settings.refresh(this)
        cards = Settings.cards(this)
        weight = Settings.weight(this)
        height = Settings.height(this)

        setContent {
            WalklyTheme(theme, lang) {
                // 0 = Passi, 1 = Dettagli, 2 = Dati da Health Connect (da Passi o Dettagli), 3 = Orologio, 4 = Notifiche, 5 = Meteo (da Orologio), 6 = Allenamenti, 7 = un allenamento, 8 = avvio (da Allenamenti), 9 = guida al collegamento (da Dettagli), 10 = Sveglie, 11 = una sveglia, 12 = informazioni (da Dettagli), 13 = watchface (da Orologio), 14 = un file di watchface (da 13), 15 = cosa misura l'orologio (da Orologio), 16 = cronologia (da Passi), 17 = un suo giorno, 18 = schermo dell'orologio (da Orologio)
                var page by rememberSaveable { mutableIntStateOf(0) }
                var tab by rememberSaveable { mutableIntStateOf(0) }
                var alarmId by rememberSaveable { mutableIntStateOf(0) }
                var guideAuto by rememberSaveable { mutableStateOf(true) }
                var loginShown by rememberSaveable { mutableStateOf("") }
                val keyFound by KeyFinder.state.collectAsState()
                LaunchedEffect(keyFound) { if (keyFound is KeyFinder.State.Saved) watchKey = WatchKey.exists(this@MainActivity) }
                var diaryDay by rememberSaveable { mutableLongStateOf(0L) }
                var workoutKey by rememberSaveable { mutableStateOf("") }
                val workout = workouts.firstOrNull { it.key == workoutKey }
                val openWorkout = { w: Workout -> workoutKey = w.key; page = 7 }
                val openWatch = { lookForWatch(); tab = 3; page = 3 }
                val scroll = rememberScrollState()
                val trail = remember { Trail() }
                val start = remember(page) { trail.open(page, Reading.withoutReadObservation { scroll.value }) }
                val watch by WatchLink.state.collectAsState()
                val update by Updater.state.collectAsState()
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
                    trail.back = page != 0
                    if (page == 0) editing = false else if (page == 14) page = 13 else if (page == 17) page = 16 else if (page !in TABS) page = tab else { page = 0; tab = 0 }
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
                    14 -> faceAgain?.first?.name?.ifEmpty { null } ?: faceEntry?.name ?: str(R.string.faces_new)
                    15 -> str(R.string.health)
                    16 -> str(R.string.diary)
                    18 -> str(R.string.screen)
                    17 -> Format.dayLong(LocalText.current, LocalDate.ofEpochDay(diaryDay))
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
                        start = start,
                        action = if (page == 0 && editing) str(R.string.cards_done) to { editing = false } else null,
                    ) {
                        val data = Access.entries.filter { it != Access.BACKGROUND }
                        val count = data.count { it.permission in granted }
                        if (page in TABS && !editing) {
                            if (update.remindNews) Reminder(str(R.string.news_title, BuildConfig.VERSION_NAME), str(R.string.news_open), { Updater.hide(Window.NEWS) }) { Updater.openNews(applicationContext) }
                            if (update.remindUpdate) Reminder(str(R.string.update_remind, update.latest), str(R.string.faces_install), { Updater.hide(Window.UPDATE) }) { Updater.openUpdate(applicationContext) }
                        }
                        when (page) {
                            0 -> StepsScreen(
                                snap?.forToday()?.live(watch), goal, kcalGoal, activeGoal, connected = snap == null || (available && count > 0) || watchKey, reading,
                                watch = if (watchKey) watch else null, today, onWatch = openWatch,
                                onConnect = { page = 2 }, onHealth = { tab = 3; page = 15 },
                                weather = Weather.state.collectAsState().value, onWeather = { page = 5 },
                                cards, editing, scroll, { editing = it }, ::changeCards, onDiary = { page = 16 }, onSlept = ::slept,
                            )
                            1 -> DetailsScreen(
                                count, data.size, choices(), snap?.live(watch)?.dataAt ?: 0L, snap?.readAt ?: 0L, reading,
                                phoneSteps, snap?.forToday()?.live(watch)?.phone?.extra, ::usePhoneSteps,
                                onConnect = { page = 2 }, onGuide = { page = 9 }, onCards = { page = 0; tab = 0; editing = true }, onAbout = { page = 12 },
                                onLink = { open(Intent(Intent.ACTION_VIEW, Uri.parse(it)), R.string.about_no_browser) },
                                background = { if (watchKey) BackgroundCard(watchEvery, ::changeRefresh, unrestricted, ::askUnrestricted) },
                            ) {
                                UpdateCard(update, remember { Updater.news(applicationContext).isNotEmpty() }, UpdateActions(
                                    onCheck = { Updater.check(applicationContext, true) }, onOpen = { Updater.openUpdate(applicationContext) },
                                    onNews = { Updater.openNews(applicationContext) },
                                    onAuto = { Updater.setAuto(applicationContext, it) },
                                    onNotify = { Updater.setNotify(applicationContext, it); if (it) allowNotifications() },
                                    onAllow = if (canNotify) null else ::allowNotifications,
                                ))
                            }
                            3 -> WatchScreen(
                                watch, watch.power ?: savedBattery, watchKey, watches?.map(::nameOf), bluetoothOn,
                                onAsk = { askBluetooth.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                                onKey = ::saveKey,
                                onClearKey = { WatchLink.forget(this@MainActivity); WatchKey.clear(this@MainActivity); watchKey = false },
                                onConnect = { i -> watches?.getOrNull(i)?.let(::connectWatch) },
                                onDisconnect = { WatchLink.forget(this@MainActivity) },
                                onNotices = { page = 4 }, onWeather = { page = 5 }, onFaces = { page = 13 }, onHealth = { page = 15 }, onScreen = { page = 18 }, onGuide = { guideAuto = it; page = 9 },
                            )
                            9 -> {
                                val find by KeyFinder.state.collectAsState()
                                val browse = { url: String -> open(Intent(Intent.ACTION_VIEW, Uri.parse(url)), R.string.about_no_browser) }
                                // La pagina di accesso si apre da sola una volta; poi c'è il pulsante.
                                LaunchedEffect(find) { (find as? KeyFinder.State.Login)?.let { if (loginShown != it.url) { loginShown = it.url; browse(it.url) } } }
                                GuideScreen(
                                    guideAuto, { guideAuto = it }, find, onFind = { KeyFinder.start(this@MainActivity) }, onStop = KeyFinder::stop,
                                    onChoose = { KeyFinder.choose(this@MainActivity, it) }, onWatch = { KeyFinder.stop(); openWatch() }, onLink = browse,
                                )
                            }
                            12 -> AboutScreen(watch.log) { open(Intent(Intent.ACTION_VIEW, Uri.parse(it)), R.string.about_no_browser) }
                            13 -> {
                                LaunchedEffect(watch.faces) { watch.faces?.let { all -> faceSources = withContext(Dispatchers.IO) { FaceSources.find(applicationContext, all) } } }
                                FacesScreen(
                                watch, onAsk = { WatchLink.askFaces() }, onWatch = openWatch, onPick = WatchLink::face, onRemove = WatchLink::removeFace,
                                onFile = ::chooseFace,
                                colorable = faceSources.keys, onColor = ::recolor,
                                own = OwnFaces.GALLERY, preview = { OwnFaces.preview(applicationContext, it) }, onOwn = ::openFace,
                                )
                            }
                            14 -> FaceFileScreen(
                                watch, faceFile, faceProblem, ::chooseFace, ::installFace, onList = { page = 13 },
                                faceKit, fromFile = faceEntry == null && faceAgain == null,
                                photo = facePhoto, onPhoto = ::choosePhoto, onNoPhoto = { facePhoto = null }, again = faceAgain?.second,
                                picked = facePicked, cracked = faceGlass, loading = faceGlass != faceEntry?.let(OwnFaces::cracked), onCracked = ::changeGlass,
                            )
                            15 -> HealthScreen(
                                watch, onWatch = openWatch, onHeart = { WatchLink.heart(it) }, onStress = { WatchLink.stressAllDay(it) },
                                onRelax = { WatchLink.relax(it) }, onOxygen = { WatchLink.oxygenMode(it) },
                            )
                            18 -> ScreenScreen()
                            16, 17 -> {
                                LaunchedEffect(snap?.readAt) { updateDiary() }
                                val now = snap?.forToday()?.live(watch)
                                // La riga di oggi segue i valori di Passi, che possono essere più avanti.
                                val days = diary?.let { all -> if (now == null) all else Diary.merge(all, listOf(DayLog.of(now)), true) }
                                val date = LocalDate.ofEpochDay(diaryDay)
                                if (page == 16) DiaryScreen(days, LocalDate.now()) { diaryDay = it.toEpochDay(); page = 17 }
                                else {
                                    LaunchedEffect(diaryDay, today) { dayDetails = withContext(Dispatchers.IO) { WatchFiles.day(applicationContext, date) } }
                                    DiaryDayScreen(
                                        days?.firstOrNull { it.date == date } ?: DayLog(date), goal, kcalGoal, activeGoal, dayDetails?.takeIf { it.date == date },
                                        onBefore = if (days.orEmpty().any { it.date < date }) ({ diaryDay-- }) else null,
                                        onAfter = if (date < LocalDate.now()) ({ diaryDay++ }) else null,
                                        onSlept = ::slept,
                                    )
                                }
                            }
                            10 -> AlarmsScreen(
                                watch, onAsk = { WatchLink.askAlarms() }, onWatch = openWatch,
                                onOpen = { alarmId = it?.id ?: 0; page = 11 }, onChange = WatchLink::alarm,
                            )
                            11 -> AlarmScreen(
                                watch, alarmId, onChange = { before, after -> WatchLink.alarm(before, after) }, onBack = { trail.back = true; page = 10 },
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
                                LaunchedEffect(watch.wornRule) { wornOnly = NoticeSettings.wornOnly(applicationContext) }
                                LaunchedEffect(Unit) { if (apps == null) apps = withContext(Dispatchers.IO) { NoticeSettings.installed(applicationContext) } }
                                NoticesScreen(
                                    noticeAccess, watch.status == WatchStatus.READY, calls, goalNotice, mirror, quietNotices, noticeScreen, wornOnly,
                                    watch.worn.takeIf { watch.status == WatchStatus.READY },
                                    watch.wornRule.takeIf { watch.status == WatchStatus.READY }, apps, noticeApps,
                                    onAccess = { open(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS), R.string.watch_battery_missing) },
                                    onAppInfo = ::appInfo,
                                    onCalls = { calls = it; NoticeSettings.setCalls(applicationContext, it); if (it) askCalls.launch(Manifest.permission.ANSWER_PHONE_CALLS) },
                                    onGoal = { goalNotice = it; GoalNotice.set(applicationContext, it); if (it) lifecycleScope.launch(Dispatchers.IO) { GoalNotice.check(applicationContext) } },
                                    onMirror = { mirror = it; NoticeSettings.setMirror(applicationContext, it) },
                                    onQuiet = { quietNotices = it; NoticeSettings.setQuiet(applicationContext, it) },
                                    onScreen = { noticeScreen = it; NoticeSettings.setScreen(applicationContext, it) },
                                    onWornOnly = { wornOnly = it; WatchLink.wornOnly(applicationContext, it) },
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
                if (update.window == Window.NEWS) NewsDialog(
                    remember { Updater.news(applicationContext) }, onClose = { Updater.close(applicationContext) },
                    onRead = { Updater.close(applicationContext, read = true) },
                )
                // Finito lo scaricamento si passa subito all'installazione.
                var downloading by remember { mutableStateOf(false) }
                LaunchedEffect(update.phase) {
                    if (downloading && update.phase == Phase.READY) Updater.install(this@MainActivity)
                    downloading = update.phase == Phase.DOWNLOADING
                }
                if (update.window == Window.UPDATE) UpdateDialog(
                    update, onStart = { Updater.download(applicationContext) }, onInstall = { Updater.install(this@MainActivity) },
                    onSettings = { open(Updater.settings(this@MainActivity), R.string.watch_battery_missing) },
                    onCancel = { Updater.cancel(applicationContext) }, onLater = { Updater.close(applicationContext) },
                    onPage = { open(Intent(Intent.ACTION_VIEW, Uri.parse(update.page)), R.string.about_no_browser) },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        canNotify = Updater.canNotify(this)
        val free = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        // Tolte le restrizioni, la sveglia già messa diventa puntuale.
        if (free && !unrestricted && WatchLink.remembered(this)) WatchTimer.set(this)
        unrestricted = free
        Updater.resume(this, intent.getBooleanExtra(Updater.EXTRA, false))
        intent.removeExtra(Updater.EXTRA)
        // L'opacità può cambiare anche dalla finestra del widget.
        opacity = Settings.opacity(this)
        WatchLink.askAlarms()
        noticeAccess = NoticeSettings.access(this)
        noticeApps = NoticeSettings.apps(this)
        calls = NoticeSettings.calls(this)
        goalNotice = GoalNotice.on(this)
        mirror = NoticeSettings.mirror(this)
        quietNotices = NoticeSettings.quiet(this)
        noticeScreen = NoticeSettings.screen(this)
        wornOnly = NoticeSettings.wornOnly(this)
        lookForWatch()
        WatchLink.visible(true)
        canLocate = Weather.canLocate(this)
        precise = Weather.precise(this)
        Weather.load(this)
        weatherJob?.cancel()
        weatherJob = lifecycleScope.launch {
            while (true) {
                Weather.refresh(applicationContext)
                delay(Weather.OPEN)
            }
        }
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
        weatherJob?.cancel()
        if (isChangingConfigurations) return
        WatchLink.visible(false)
        Updater.stop()
        snap?.forToday()?.live(WatchLink.state.value)?.save(applicationContext)
        StepsWidget.updateAll(applicationContext)
    }

    private fun changeRefresh(value: Int) {
        watchEvery = value
        Settings.setRefresh(this, value)
        WatchLink.follow()
        if (WatchLink.remembered(this)) WatchTimer.set(this)
    }

    /** La richiesta di Android; se il telefono non ce l'ha, le informazioni dell'app. */
    @android.annotation.SuppressLint("BatteryLife")
    private fun askUnrestricted() = try {
        startActivity(Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
    } catch (e: ActivityNotFoundException) {
        appInfo()
    }

    private fun allowNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && !Updater.canNotify(this)) askUpdates.launch(Manifest.permission.POST_NOTIFICATIONS)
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
                val s = withContext(Dispatchers.IO) { repo.read().also { it.save(applicationContext); GoalNotice.check(applicationContext) } }
                snap = s
                workouts = withContext(Dispatchers.IO) { WatchFiles.workouts(applicationContext) }
                today = withContext(Dispatchers.IO) { WatchFiles.today(applicationContext) }
                StepsWidget.updateAll(applicationContext)
            } finally {
                reading = false
            }
            // La cronologia si aggiorna anche se nessuno la apre, altrimenti i giorni che scadono altrove andrebbero persi.
            if (System.currentTimeMillis() - Diary.savedAt(applicationContext) > DIARY_EVERY) updateDiary()
        }
    }

    private suspend fun updateDiary() {
        if (diary == null) diary = withContext(Dispatchers.IO) { Diary.load(applicationContext) }.takeIf { it.isNotEmpty() }
        diary = withContext(Dispatchers.IO) { repo.diary() }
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

    /** Sceglie chi porta l'orologio: toglie un sonno che non c'è stato, o lo rimette. */
    private fun slept(p: SleepReport.Part, yes: Boolean) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { SleepChoice.set(applicationContext, p.start, p.end, yes) }
            recount()
            // Anche la cronologia salvata segue subito la scelta, senza aspettare la sua prossima volta.
            updateDiary()
        }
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

    /** Apre la pagina di una nuova watchface. false durante un invio: resta in vista quella che sta partendo. */
    private fun newFace(entry: OwnFaces.Entry?): Boolean {
        if (WatchLink.state.value.faceInstall?.busy == true) {
            facePicked++
            return false
        }
        WatchLink.installSeen()
        WatchLink.askFaces()
        faceJob?.cancel()
        faceEntry = entry
        faceGlass = entry?.let(OwnFaces::cracked)
        faceAgain = null
        faceFile = null
        faceKit = null
        facePhoto = null
        faceProblem = null
        facePicked++
        return true
    }

    /** Apre una watchface di Walkly. */
    private fun openFace(e: OwnFaces.Entry) {
        if (!newFace(e)) return
        faceJob = lifecycleScope.launch { show(withContext(Dispatchers.IO) { FaceFile.read(OwnFaces.read(applicationContext, e)) }) }
    }

    /** Passa al file con l'altro vetro: le modifiche già scelte restano. */
    private fun changeGlass(cracked: Boolean) {
        val entry = faceEntry ?: return
        if (WatchLink.state.value.faceInstall?.busy == true) return
        faceGlass = cracked
        faceJob?.cancel()
        val other = OwnFaces.glass(entry, cracked)
        if (other.key == entry.key) return
        WatchLink.installSeen()
        faceJob = lifecycleScope.launch {
            show(withContext(Dispatchers.IO) { FaceFile.read(OwnFaces.read(applicationContext, other)) })
            faceEntry = other
        }
    }

    /** Riparte dall'originale di una watchface già installata, con le modifiche che ha. */
    private fun recolor(face: WatchFace) {
        val source = faceSources[face.id] ?: return
        if (!newFace(source.own)) return
        faceAgain = face to source.edit
        faceJob = lifecycleScope.launch {
            val read = withContext(Dispatchers.IO) {
                try {
                    FaceFile.read(source.own?.let { OwnFaces.read(applicationContext, it) } ?: source.file!!.readBytes())
                } catch (x: IOException) {
                    null
                }
            }
            facePhoto = withContext(Dispatchers.IO) { read?.face?.let { FaceKit.of(it) }?.let(source::photo) }
            show(read)
        }
    }

    /** [made] è quella pronta per l'orologio, con dentro [edit]. */
    private fun installFace(made: FaceFile, edit: FaceEdit) {
        val original = faceFile
        val kit = faceKit
        val entry = faceEntry
        if (original != null && kit != null) lifecycleScope.launch(Dispatchers.IO) { FaceSources.keep(applicationContext, made.id, original, entry, kit, edit) }
        WatchLink.install(made)
    }

    private suspend fun show(read: FaceFile.Result?) {
        faceKit = withContext(Dispatchers.Default) { read?.face?.let { FaceKit.of(it, OwnFaces.icons(applicationContext, it.id)) } }
        faceFile = read?.face
        faceProblem = when (read?.problem) {
            null -> if (read == null) R.string.faces_unreadable else null
            FaceFile.Problem.NOT_A_FACE -> R.string.faces_not_a_face
            FaceFile.Problem.OTHER_SCREEN -> R.string.faces_other_screen
            FaceFile.Problem.TOO_BIG -> R.string.faces_too_big
        }
    }

    private fun choosePhoto() {
        try {
            pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, Lang.s(this, R.string.face_photo_bad), Toast.LENGTH_SHORT).show()
        }
    }

    /** La foto, ritagliata al centro nelle misure dello sfondo. Non esce da Walkly se non verso l'orologio. */
    private fun readPhoto(uri: Uri) {
        val kit = faceKit ?: return
        lifecycleScope.launch {
            val pixels = withContext(Dispatchers.IO) {
                try {
                    val photo = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { d, info, _ ->
                        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        val scale = maxOf(kit.width / info.size.width.toFloat(), kit.height / info.size.height.toFloat())
                        val w = ceil(info.size.width * scale).toInt().coerceAtLeast(kit.width)
                        val h = ceil(info.size.height * scale).toInt().coerceAtLeast(kit.height)
                        d.setTargetSize(w, h)
                        val x = (w - kit.width) / 2
                        val y = (h - kit.height) / 2
                        d.crop = Rect(x, y, x + kit.width, y + kit.height)
                    }
                    IntArray(kit.width * kit.height).also { photo.getPixels(it, 0, kit.width, 0, 0, kit.width, kit.height) }
                } catch (e: Exception) {
                    null
                }
            }
            if (pixels == null) Toast.makeText(this@MainActivity, Lang.s(this@MainActivity, R.string.face_photo_bad), Toast.LENGTH_SHORT).show()
            else if (kit === faceKit) facePhoto = pixels
        }
    }

    private fun readFace(uri: Uri) {
        if (!newFace(null)) return
        faceJob = lifecycleScope.launch {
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
            show(read)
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

/** Dove si era in ogni pagina: tornando indietro si riparte da lì, aprendone una nuova dall'inizio. */
private class Trail {
    private val spots = HashMap<Int, Int>()
    private var last: Int? = null
    var back = false

    /** Si apre [page] mentre quella di prima è scorsa di [at]: dove cominciare. */
    fun open(page: Int, at: Int): Int {
        last?.let { spots[it] = at }
        last = page
        val start = if (back) spots[page] ?: 0 else 0
        back = false
        return start
    }
}
