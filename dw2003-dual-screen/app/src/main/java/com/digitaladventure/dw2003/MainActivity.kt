package com.digitaladventure.dw2003

import android.app.AlertDialog
import android.app.Dialog
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.ProgressBar
import com.digitaladventure.dw2003.emulation.HarmonyInstaller
import kotlinx.coroutines.ensureActive
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.util.Consumer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.window.java.layout.WindowInfoTrackerCallbackAdapter
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.digitaladventure.dw2003.data.AreaCatalog
import com.digitaladventure.dw2003.data.CheatCatalog
import com.digitaladventure.dw2003.data.AppRelease
import com.digitaladventure.dw2003.data.AppUpdateChecker
import com.digitaladventure.dw2003.data.AppUpdateStatus
import com.digitaladventure.dw2003.data.CustomCheatStore
import com.digitaladventure.dw2003.data.CompanionLanguage
import com.digitaladventure.dw2003.data.CompanionLanguageResolver
import com.digitaladventure.dw2003.data.CompanionLanguageSetting
import com.digitaladventure.dw2003.data.FastTravelCatalog
import com.digitaladventure.dw2003.data.MapRegionCatalog
import com.digitaladventure.dw2003.data.ServerRegion
import com.digitaladventure.dw2003.data.GameStateRepository
import com.digitaladventure.dw2003.model.GameMode
import com.digitaladventure.dw2003.model.PartyPreviewMember
import com.digitaladventure.dw2003.model.GameSnapshot
import com.digitaladventure.dw2003.ui.CompanionUiText
import com.digitaladventure.dw2003.emulation.BiosManager
import com.digitaladventure.dw2003.emulation.CrashLogStore
import com.digitaladventure.dw2003.emulation.TriggerInputState
import com.digitaladventure.dw2003.emulation.FastTravelNavigator
import com.digitaladventure.dw2003.emulation.GameMemoryController
import com.digitaladventure.dw2003.emulation.MemoryPoller
import com.digitaladventure.dw2003.emulation.RamCaptureStore
import com.digitaladventure.dw2003.emulation.PadStep
import com.digitaladventure.dw2003.emulation.RetroPadButton
import com.digitaladventure.dw2003.emulation.RomVerifier
import com.digitaladventure.dw2003.emulation.SaveManager
import com.digitaladventure.dw2003.emulation.SaveAvatarReader
import com.digitaladventure.dw2003.emulation.SavedGamePreview
import com.digitaladventure.dw2003.ui.CompanionHomeView
import com.digitaladventure.dw2003.emulation.QuickStateManager
import com.digitaladventure.dw2003.ui.AdaptiveDualPaneLayout
import com.digitaladventure.dw2003.ui.AnalogStickMath
import com.digitaladventure.dw2003.ui.BattleScale
import com.digitaladventure.dw2003.ui.CompanionIdleDelay
import com.digitaladventure.dw2003.ui.CompanionIdleMode
import com.digitaladventure.dw2003.ui.DevicePerformance
import com.digitaladventure.dw2003.ui.PerformanceMode
import com.digitaladventure.dw2003.ui.CompanionPresentation
import com.digitaladventure.dw2003.ui.DashboardActions
import com.digitaladventure.dw2003.ui.DigiviceDashboardView
import com.digitaladventure.dw2003.ui.GamePlaceholderView
import com.digitaladventure.dw2003.ui.CompanionSettingsView
import com.digitaladventure.dw2003.ui.PadDirection
import com.digitaladventure.dw2003.ui.PaneArrangement
import com.digitaladventure.dw2003.ui.QuickAction
import com.digitaladventure.dw2003.ui.VideoFilter
import com.digitaladventure.dw2003.ui.VirtualControllerView
import com.digitaladventure.dw2003.remote.RemoteCompanionServer
import com.digitaladventure.dw2003.remote.protocol.RemoteCommand
import com.digitaladventure.dw2003.remote.RemoteInputApplier
import com.digitaladventure.dw2003.remote.toRemoteTelemetry
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.libretrodroid.GLRetroViewData
import com.swordfish.libretrodroid.ShaderConfig
import com.swordfish.libretrodroid.Variable
import com.swordfish.libretrodroid.VirtualFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger

class MainActivity : ComponentActivity(), DisplayManager.DisplayListener {
    private val repository = GameStateRepository()
    private lateinit var displayManager: DisplayManager
    private lateinit var saveManager: SaveManager
    private lateinit var biosManager: BiosManager
    private val updateChecker = AppUpdateChecker()
    private var appVersionCurrent = false
    private var latestHarmonyReleaseTag: String? = null
    private var homeUpdates: java.lang.ref.WeakReference<CompanionHomeView>? = null
    private var homeHarmonyTag: String? = null
    private lateinit var customCheats: CustomCheatStore
    private lateinit var crashLog: CrashLogStore
    private lateinit var windowInfoAdapter: WindowInfoTrackerCallbackAdapter
    private var windowInfoConsumer: Consumer<androidx.window.layout.WindowLayoutInfo>? = null

    private var dualLayout: AdaptiveDualPaneLayout? = null
    private var localDashboard: DigiviceDashboardView? = null
    private var presentation: CompanionPresentation? = null
    private var presentationForeground = false
    private var presentationTopResumed = false
    private var presentationRetry: Job? = null
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }
    private val powerManager by lazy { getSystemService(PowerManager::class.java) }
    private val presentationScreenEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                dismissPresentation()
            } else {
                updatePresentation()
            }
        }
    }
    private var retroView: GLRetroView? = null
    private var virtualController: VirtualControllerView? = null
    private var quickStateManager: QuickStateManager? = null
    private var memoryPoller: MemoryPoller? = null
    private var memoryController: GameMemoryController? = null
    private var emulatorEventsJob: Job? = null
    private lateinit var remoteServer: RemoteCompanionServer
    private var remoteInputApplier: RemoteInputApplier? = null
    private var remotePairingCode = 0
    private var remoteCompanionConnected = false
    private val remoteTelemetrySequence = AtomicInteger()
    private var settingsDialog: Dialog? = null
    private var settingsPage: CompanionSettingsView? = null
    private var settingsSection = CompanionSettingsView.Section.DISPLAY
    private var dualContentActive = false
    private var skipNextAutoSave = false
    private var fastForward = false
    private var playClockAnchorSeconds: Long? = null
    private var playClockAnchorElapsedMs = 0L
    private var lastPlayClockWriteMs = 0L
    private var muted = false
    private var modsEnabled = false
    private var ramProbeEnabled = false
    private var enabledCheats = linkedSetOf<String>()
    private var visitedMaps = linkedSetOf<Int>()
    private var lastRevealedMaps = emptySet<Int>()
    private var wasOnSaveScreen = false
    private var travelJob: Job? = null
    private var languageSetting = CompanionLanguageSetting.AUTO
    private var detectedLanguage: CompanionLanguage? = null
    private var battleScale = BattleScale.OFF
    private var videoFilter = VideoFilter.ANTIALIAS_PLUS
    private var performanceMode = PerformanceMode.AUTO
    private var idleMode = CompanionIdleMode.OFF
    private var idleDelay = CompanionIdleDelay.S30
    private var lastEnhancementEnabled: Boolean? = null
    private var lastAppliedShader: ShaderConfig? = null
    private val analogDpadKeys = mutableSetOf<Int>()
    private val triggerInput = TriggerInputState()
    private val auctionNotifier by lazy { AuctionNotifier(this) }
    private val driNotifier by lazy { DriNotifier(this) }

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        val latest = repository.snapshot.value
        val spanish = resolvedLanguage() == CompanionLanguage.SPANISH
        auctionNotifier.maybeNotify(latest, spanish)
        driNotifier.maybeNotify(latest, spanish)
    }

    private val harmonyInstaller by lazy { HarmonyInstaller(File(filesDir, "harmony")) }
    private var harmonyJob: Job? = null
    private var pendingHarmony: HarmonyInstaller.Release? = null
    private val openHarmonyBase = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val release = pendingHarmony
        pendingHarmony = null
        if (uri != null && release != null) installHarmony(release, uri)
    }

    private val openRom = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(::acceptRom)
    }

    private val openBios = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(::acceptBios)
    }

    private val openMemoryCard = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(::acceptMemoryCard)
    }

    private val createMemoryCard = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        uri?.let(::exportMemoryCard)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY

        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        saveManager = SaveManager(this)
        biosManager = BiosManager(this)
        customCheats = CustomCheatStore(getPreferences(MODE_PRIVATE))
        crashLog = (application as? Dw2003App)?.crashLog ?: CrashLogStore(this).also { it.install() }
        muted = getPreferences(MODE_PRIVATE).getBoolean(PREF_MUTED, false)
        modsEnabled = getPreferences(MODE_PRIVATE).getBoolean(PREF_MODS_ENABLED, false)
        ramProbeEnabled = BuildConfig.DEBUG
        enabledCheats = getPreferences(MODE_PRIVATE).getString(PREF_ENABLED_CHEATS, "")
            ?.split(',')
            ?.filter { it.isNotBlank() }
            ?.toCollection(LinkedHashSet())
            ?: linkedSetOf()
        val prefs = getPreferences(MODE_PRIVATE)
        remotePairingCode = prefs.getInt(PREF_REMOTE_PAIRING_CODE, 0).takeIf { it in 100_000..999_999 }
            ?: (100_000 + SecureRandom().nextInt(900_000)).also {
                prefs.edit().putInt(PREF_REMOTE_PAIRING_CODE, it).apply()
            }
        remoteServer = RemoteCompanionServer(
            pairingCode = remotePairingCode,
            onInput = { frame -> runOnUiThread { remoteInputApplier?.apply(frame) } },
            onCommand = { frame -> runOnUiThread { handleRemoteCommand(frame) } },
            onConnectionChanged = { connected -> runOnUiThread { setRemoteCompanionConnected(connected) } }
        )
        visitedMaps = prefs.getString(PREF_VISITED_MAPS, "")
            ?.split(',')
            ?.mapNotNull { it.toIntOrNull(16) }
            ?.toCollection(LinkedHashSet())
            ?: linkedSetOf()
        if (!prefs.getBoolean(PREF_VISITED_MAPS_MERGED, false)) {
            val legacy = prefs.getString(PREF_VISITED_MAPS_LEGACY, "")
                ?.split(',')
                ?.mapNotNull { it.toIntOrNull(16) }
                ?: emptyList()
            val recovered = FastTravelCatalog.fromLegacyPrefs(legacy)
            if (visitedMaps.addAll(recovered)) {
                prefs.edit()
                    .putString(PREF_VISITED_MAPS, visitedMaps.joinToString(",") { AreaCatalog.hex(it) })
                    .apply()
            }
            prefs.edit().putBoolean(PREF_VISITED_MAPS_MERGED, true).apply()
        }
        val prefsForImage = getPreferences(MODE_PRIVATE)
        performanceMode = PerformanceMode.fromPreference(prefsForImage.getString(PREF_PERFORMANCE, null))
        val storedScale = prefsForImage.getString(PREF_BATTLE_SCALE, null)
        val storedFilter = prefsForImage.getString(PREF_VIDEO_FILTER, null)
        battleScale = BattleScale.fromPreference(storedScale)
        videoFilter = when {
            battleScale != BattleScale.OFF -> VideoFilter.SHARP
            storedFilter != null -> VideoFilter.fromPreference(storedFilter)
            performanceMode == PerformanceMode.AUTO && DevicePerformance.isLowEnd(this) -> VideoFilter.SHARP
            else -> VideoFilter.ANTIALIAS_PLUS
        }
        idleMode = CompanionIdleMode.fromPreference(
            getPreferences(MODE_PRIVATE).getString(PREF_IDLE_MODE, null)
        )
        idleDelay = CompanionIdleDelay.fromPreference(
            getPreferences(MODE_PRIVATE).getString(PREF_IDLE_DELAY, null)
        )
        languageSetting = CompanionLanguageSetting.fromPreference(
            getPreferences(MODE_PRIVATE).getString(PREF_LANGUAGE, null)
        )
        windowInfoAdapter = WindowInfoTrackerCallbackAdapter(WindowInfoTracker.getOrCreate(this))
        displayManager.registerDisplayListener(this, null)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!dualContentActive && settingsPage?.isAttachedToWindow == true) {
                    showSetup()
                } else if (dualContentActive) {
                    showAppMenu()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        })

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                repository.snapshot.collectLatest { snapshot ->
                    synchronizePlayClock(snapshot)
                    rememberVisited(snapshot.areaId, snapshot.mapId)
                    if (snapshot.revealedMapIds != lastRevealedMaps) {
                        lastRevealedMaps = snapshot.revealedMapIds
                        if (snapshot.revealedMapIds.isNotEmpty()) {
                            Log.i(
                                TRAVEL_TAG,
                                "revealed=${snapshot.revealedMapIds.joinToString { "0x${it.toString(16)}" }}"
                            )
                        }
                    }
                    persistMemoryCardAfterSave(snapshot.areaId, snapshot.mapId)
                    notifyAuctionIfNeeded(snapshot)
                    localDashboard?.submitSnapshot(snapshot)
                    presentation?.submitSnapshot(snapshot)
                    homeUpdates?.get()?.takeIf { it.isAttachedToWindow }?.let { showLiveHome(it, snapshot) }
                    syncDashboardExtras()
                    applyImageForMode(snapshot.mode)
                }
            }
        }

        crashLog.note("activity-create")
        showSetup()
        checkForAppUpdate(manual = false) { checkHarmony(manual = false) }
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(
            this,
            presentationScreenEvents,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        remoteServer.start()
        val consumer = Consumer<androidx.window.layout.WindowLayoutInfo> { layout ->
            val feature = layout.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()
            dualLayout?.setFold(feature)
        }
        windowInfoConsumer = consumer
        windowInfoAdapter.addWindowLayoutInfoListener(this, ContextCompat.getMainExecutor(this), consumer)
    }

    override fun onStop() {
        presentationForeground = false
        dismissPresentation()
        unregisterReceiver(presentationScreenEvents)
        windowInfoConsumer?.let(windowInfoAdapter::removeWindowLayoutInfoListener)
        windowInfoConsumer = null
        memoryPoller?.stop()
        remoteInputApplier?.releaseAll()
        remoteServer.stop()
        remoteCompanionConnected = false
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        presentationForeground = true
        updatePresentation()
        applyAudioAndSpeed()
        memoryPoller?.start()
    }

    override fun onPause() {
        presentationForeground = false
        presentationTopResumed = false
        dismissPresentation()
        val releasedTriggers = triggerInput.releaseAll()
        retroView?.let { view ->
            releasedTriggers.forEach { sendTrigger(view, it) }
            analogDpadKeys.forEach { view.sendKeyEvent(KeyEvent.ACTION_UP, it, 0) }
        }
        analogDpadKeys.clear()
        resetPlayClockAnchor()
        if (!skipNextAutoSave) persistMemoryCardIfSafe()
        skipNextAutoSave = false
        super.onPause()
    }

    override fun onDestroy() {
        crashLog.note("activity-destroy")
        memoryPoller?.stop()
        memoryPoller = null
        remoteInputApplier?.releaseAll()
        remoteInputApplier = null
        remoteServer.stop()
        emulatorEventsJob?.cancel()
        emulatorEventsJob = null
        travelJob?.cancel()
        settingsDialog?.dismiss()
        presentationForeground = false
        dismissPresentation()
        retroView?.let { view ->
            lifecycle.removeObserver(view)
            runCatching { view.onDestroy() }
        }
        retroView = null
        memoryController = null
        displayManager.unregisterDisplayListener(this)
        super.onDestroy()
    }

    private fun showSetup() {
        settingsPage = null
        dualContentActive = false
        dismissPresentation()
        setContentView(createHomeView())
    }

    private fun createHomeView(onClose: (() -> Unit)? = null): CompanionHomeView {
        val prefs = getPreferences(MODE_PRIVATE)
        val language = resolvedLanguage()
        val rom = prefs.getString(PREF_ROM_URI, null)?.let(Uri::parse)
        val discName = rom?.let { prefs.getString(PREF_ROM_NAME, null) ?: it.lastPathSegment }
        val hash = prefs.getString(PREF_ROM_SHA1, null)
        val tag = storedHarmonyTag(rom)
        val harmonyVersion = if (hash == RomVerifier.HARMONY_TERRIERMON_BALANCE_SHA1) {
            CompanionUiText.pick(language, "Beta 2.6 · Prueba de Terriermon", "Beta 2.6 · Terriermon trial")
        } else tag?.removePrefix("harmony-beta")?.let {
            if (it == "2.6") "Beta 2.6 Hot Fix" else "Beta $it"
        }
        fun label(es: String, en: String) = CompanionUiText.pick(language, es, en)
        val home = CompanionHomeView(
            this, language, installedVersionName(), harmonyVersion, discName, onClose != null,
            onPlay = { if (onClose != null) onClose() else rom?.let(::bootRom) },
            onPickDisc = { openRom.launch(arrayOf("application/octet-stream", "*/*")) },
            onSettings = { showSettingsPage() },
            onUpdates = {
                showHomeActions(label("Actualizaciones", "Updates"), listOf(
                    label("Actualizar DS Companion", "Update DS Companion") to { checkForAppUpdate(manual = true) },
                    label("Instalar o actualizar Harmony", "Install or update Harmony") to { checkHarmony(manual = true) }
                ))
            },
            onMemoryCard = {
                showHomeActions("Memory Card", listOf(
                    label("Importar Memory Card", "Import Memory Card") to {
                        openMemoryCard.launch(arrayOf("application/octet-stream", "*/*"))
                    },
                    label("Exportar Memory Card", "Export Memory Card") to ::requestMemoryCardExport
                ))
            },
            onBios = { openBios.launch(arrayOf("application/octet-stream", "*/*")) },
            onSupport = {
                val actions = mutableListOf(label("Reportar problema", "Report a problem") to ::showProblemReport)
                if (crashLog.hasLog()) actions.add(label("Ver último crash", "View last crash") to ::showCrashLog)
                showHomeActions(label("Soporte", "Support"), actions)
            }
        )
        homeUpdates = java.lang.ref.WeakReference(home)
        homeHarmonyTag = tag
        refreshHomeUpdateStatus()
        if (!showLiveHome(home, repository.snapshot.value) && rom != null) {
            lifecycleScope.launch {
                val (save, avatar) = withContext(Dispatchers.IO) {
                    val fileName = when {
                        storedRomVariant() == RomVerifier.Variant.USA -> "BASLUS-01436DMW3-USA"
                        tag in setOf("harmony-beta2.0", "harmony-beta2.1", "harmony-beta2.5", "harmony-beta2.6", "harmony-beta2.7") ||
                            hash == RomVerifier.HARMONY_TERRIERMON_SHA1 -> "BESLES-03936H9PT-EUR"
                        else -> "BESLES-03936DMW3-EUR"
                    }
                    val preview = runCatching { SavedGamePreview.latest(saveManager.load(), fileName) }.getOrNull()
                    val sprite = preview?.let {
                        runCatching { SaveAvatarReader.read(contentResolver, rom, it.ivy, tag) }.getOrNull()
                    }
                    preview to sprite
                }
                if (!showLiveHome(home, repository.snapshot.value)) {
                    home.setGamePreview(save?.name, save?.mapId?.takeIf { AreaCatalog.knownName(it) != null }
                        ?.let { CompanionUiText.area(language, it) }, avatar, save?.slotNumber, save?.party.orEmpty(),
                        storedRomVariant().features.storyProgressPercent(save?.storyStage))
                }
            }
        }
        return home
    }

    private fun showLiveHome(home: CompanionHomeView, snapshot: GameSnapshot): Boolean {
        if (!home.inGame || retroView == null || !snapshot.isLive || !snapshot.gameStarted) return false
        val map = snapshot.publicMapId.takeIf { AreaCatalog.knownName(it) != null } ?: snapshot.mapId
        val location = CompanionUiText.area(resolvedLanguage(), map)
        val avatar = if (snapshot.ivyActive) playingIvySprite else playingJuniorSprite
        home.setGamePreview(snapshot.tamerName, location, avatar, null,
            snapshot.party.map { PartyPreviewMember(it.profileId, it.level) },
            storedRomVariant().features.storyProgressPercent(snapshot.storyStage))
        return true
    }

    private fun storedHarmonyTag(rom: Uri?): String? {
        val prefs = getPreferences(MODE_PRIVATE)
        return RomVerifier.harmonyReleaseTag(prefs.getString(PREF_ROM_SHA1, null))
            ?: prefs.getString("harmony_tag", null).takeIf {
                rom?.scheme == "file" && rom.path == prefs.getString("harmony_file", null)
            }
    }

    private fun refreshHomeUpdateStatus() {
        val remote = latestHarmonyReleaseTag
        val displayed = homeHarmonyTag
        homeUpdates?.get()?.showUpdateStatus(appVersionCurrent,
            remote != null && displayed != null && !HarmonyInstaller.isNewer(remote, displayed))
    }

    private fun showHomeActions(title: String, actions: List<Pair<String, () -> Unit>>) {
        AlertDialog.Builder(this).setTitle(title)
            .setItems(actions.map { it.first }.toTypedArray()) { _, index -> actions[index].second() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showDemo() {
        repository.showDemo()
        attachDualContent(GamePlaceholderView(this))
    }

    private fun acceptBios(uri: Uri) {
        toast("Importando BIOS…", "Importing BIOS…", Toast.LENGTH_SHORT)
        lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { biosManager.importBios(contentResolver, uri) }
            }.getOrElse {
                toast("BIOS rechazado: ${it.message}", "BIOS rejected: ${it.message}")
                return@launch
            }
            toast(
                "BIOS europeo instalado · SHA-1 ${result.sha1.take(10)}…",
                "European BIOS installed · SHA-1 ${result.sha1.take(10)}…"
            )
            recreate()
        }
    }

    private fun acceptMemoryCard(uri: Uri) {
        retroView?.let(saveManager::save)
        toast("Importando Memory Card…", "Importing Memory Card…", Toast.LENGTH_SHORT)
        lifecycleScope.launch {
            val size = runCatching {
                withContext(Dispatchers.IO) { saveManager.importCard(contentResolver, uri) }
            }.getOrElse {
                toast("Memory Card rechazada: ${it.message}", "Memory Card rejected: ${it.message}")
                return@launch
            }
            skipNextAutoSave = true
            toast("Memory Card importada (${size / 1024} KiB)", "Memory Card imported (${size / 1024} KiB)")
            recreate()
        }
    }

    private fun requestMemoryCardExport() {
        retroView?.let(saveManager::save)
        if (!saveManager.hasSave) {
            toast("Todavía no existe una Memory Card para exportar", "There is no Memory Card to export yet")
            return
        }
        createMemoryCard.launch("DW2003-memory-card.srm")
    }

    private fun exportMemoryCard(uri: Uri) {
        lifecycleScope.launch {
            val size = runCatching {
                withContext(Dispatchers.IO) { saveManager.exportCard(contentResolver, uri) }
            }.getOrElse {
                toast("No se pudo exportar: ${it.message}", "Could not export: ${it.message}")
                return@launch
            }
            toast("Memory Card exportada (${size / 1024} KiB)", "Memory Card exported (${size / 1024} KiB)")
        }
    }

    private fun showAppMenu() = showAppSettings()

    private fun populateSettings(page: CompanionSettingsView, section: CompanionSettingsView.Section) = with(page) {
        val language = resolvedLanguage()
        fun tr(es: String, en: String) = CompanionUiText.pick(language, es, en)
        when (section) {
            CompanionSettingsView.Section.DISPLAY -> {
                choice(tr("Distribución de pantallas", "Screen layout"),
                    tr("Elige dónde se ven el juego y el companion.", "Choose where the game and companion appear."),
                    CompanionUiText.paneArrangement(language, paneArrangement()), ::showPaneArrangementMenu)
                choice(tr("Formato de imagen", "Screen format"),
                    tr("Ajusta el juego a la pantalla principal.", "Fit the game to the main display."),
                    if (fillGameScreen()) tr("Rellenar", "Fill") else tr("Original", "Original"), ::showGameFormatMenu)
                choice(tr("Escalado y filtros", "Upscaling and filters"),
                    tr("Ajusta el filtro y la resolución del juego.", "Adjust the game filter and resolution."),
                    CompanionUiText.imageOptions(language, battleScale, videoFilter), ::showImageOptionsMenu)
            }
            CompanionSettingsView.Section.GAME -> {
                toggle(tr("HUD en el juego", "Game HUD"),
                    tr("Mueve los controles rápidos entre las pantallas.", "Move the quick controls between screens."),
                    gameHudVisible(), ::setGameHud)
                toggle(tr("Acelerar Memory Card", "Fast Forward Memory Card Access"),
                    tr("Acelera el acceso durante el guardado y la carga.", "Speed up card access during saving and loading."),
                    getPreferences(MODE_PRIVATE).getBoolean(PREF_ACCELERATE_MEMORY_CARD, false)) { enabled ->
                    getPreferences(MODE_PRIVATE).edit().putBoolean(PREF_ACCELERATE_MEMORY_CARD, enabled).apply()
                    retroView?.updateVariables(memoryCardAccelerationVariable(enabled))
                }
                toggle(tr("Pestaña de Mods", "Mods tab"),
                    tr("Muestra los códigos opcionales en el companion.", "Show optional codes in the companion."),
                    modsEnabled, ::setModsEnabled)
                choice(tr("Rendimiento", "Performance"),
                    tr("Ajusta la calidad y la fluidez del emulador.", "Adjust emulator quality and performance."),
                    CompanionUiText.performanceMode(language, performanceMode), ::showPerformanceMenu)
                if (dualContentActive) action(tr("Quitar BIN y volver a Inicio", "Clear BIN selection and return home"), onClick = ::returnToStartScreen)
                else action(tr("Explorar interfaz", "Explore interface"), onClick = ::showDemo)
            }
            CompanionSettingsView.Section.APP -> {
                choice(tr("Idioma del panel", "Companion language"),
                    tr("El modo automático sigue el idioma del juego.", "Automatic follows the game language."),
                    CompanionUiText.languageSetting(language, languageSetting), ::showLanguageMenu)
                choice(tr("Protección OLED", "OLED protection"),
                    tr("Configura qué hace el panel cuando queda inactivo.", "Choose what the companion does when idle."),
                    CompanionUiText.idleMode(language, idleMode), ::showIdleModeMenu)
                choice(tr("Espera OLED", "OLED delay"),
                    tr("Tiempo de inactividad antes de activar la protección.", "Idle time before OLED protection begins."),
                    CompanionUiText.idleDelay(language, idleDelay), ::showIdleDelayMenu)
                choice("Pocket Companion", tr("Conexión con un panel remoto por Wi-Fi.", "Connect a remote companion pane over Wi-Fi."),
                    remoteServer.connectionLabel(), ::showRemoteCompanionInfo)
                action(tr("Reportar problema", "Report a problem"), onClick = ::showProblemReport)
                if (crashLog.hasLog()) action(tr("Ver último crash", "View last crash"), onClick = ::showCrashLog)
                if (!biosManager.isInstalled) note(tr(
                    "Con el BIOS HLE, el juego puede quedarse comprobando la tarjeta al guardar. Puedes importar un BIOS PAL desde Inicio.",
                    "With HLE BIOS, the game may get stuck checking the card during a save. Import a PAL BIOS from Home."
                ))
            }
        }
    }

    private fun showAppSettings() {
        if (isFinishing || isDestroyed) return
        if (!dualContentActive) {
            showSetup()
            return
        }
        settingsDialog?.dismiss()
        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.setContentView(createHomeView { dialog.dismiss() })
        dialog.setOnDismissListener {
            settingsDialog = null
            settingsPage = null
        }
        settingsDialog = dialog
        dialog.show()
    }

    private fun showSettingsPage() {
        val dialog = settingsDialog
        val view = CompanionSettingsView(this, resolvedLanguage(), settingsSection, { settingsSection = it },
            onHome = {
                settingsPage = null
                if (dialog == null) showSetup()
                else dialog.setContentView(createHomeView { dialog.dismiss() })
            }, populate = { section -> populateSettings(this, section) })
        settingsPage = view
        if (dialog == null) setContentView(view) else dialog.setContentView(view)
    }

    private fun refreshSettingsPage() {
        if (settingsPage?.isAttachedToWindow == true) showSettingsPage()
    }

    private fun showRemoteCompanionInfo() {
        val language = resolvedLanguage()
        val emulator = remoteServer.usesEmulatorNetwork()
        val spanish = buildString {
            append("En la AYANEO abre DW2003 Pocket Companion e introduce:\n\n")
            append(remoteServer.connectionLabel())
            append("\n\nUsa la IP que empiece por 192.168 o 10., no una 172.16 (eso es red interna de un emulador).")
            if (emulator) {
                append("\n\nNox u otro emulador en el PC: activa el modo puente (bridge) en Ajustes → teléfono e internet, reinicia Nox y vuelve a abrir Dual Screen. La etiqueta debe mostrar una IP de tu Wi-Fi. En Companion escribe esa IP y este código. En el PC deja pasar UDP 37603 en el firewall.")
            } else {
                append("\n\nAmbos dispositivos deben estar en la misma red Wi-Fi. No abras el puerto a Internet.")
            }
        }
        val english = buildString {
            append("On the AYANEO open DW2003 Pocket Companion and enter:\n\n")
            append(remoteServer.connectionLabel())
            append("\n\nUse an IP that starts with 192.168 or 10., not 172.16 (that is an emulator’s private NAT).")
            if (emulator) {
                append("\n\nNox or another PC emulator: turn on network bridge in Settings → phone & internet, restart Nox, and reopen Dual Screen. The label should show a Wi-Fi IP. Type that IP and this code on Companion. Allow UDP 37603 through the PC firewall.")
            } else {
                append("\n\nBoth devices must be on the same Wi-Fi network. Do not expose the port to the internet.")
            }
        }
        AlertDialog.Builder(this)
            .setTitle(CompanionUiText.pick(language, "Pocket Companion", "Pocket Companion"))
            .setMessage(CompanionUiText.pick(language, spanish, english))
            .setPositiveButton("OK", null)
            .show()
    }

    private fun showPaneArrangementMenu() {
        val arrangements = PaneArrangement.entries
        val current = paneArrangement()
        val language = resolvedLanguage()
        AlertDialog.Builder(this)
            .setTitle(CompanionUiText.pick(language, "Distribución de pantallas", "Screen layout"))
            .setSingleChoiceItems(
                arrangements.map { CompanionUiText.paneArrangement(language, it) }.toTypedArray(),
                arrangements.indexOf(current)
            ) { dialog, index ->
                val selected = arrangements[index]
                getPreferences(MODE_PRIVATE).edit()
                    .putString(PREF_PANE_ARRANGEMENT, selected.name)
                    .apply()
                dualLayout?.setArrangement(selected)
                dialog.dismiss()
                refreshSettingsPage()
                toast(
                    CompanionUiText.paneArrangement(CompanionLanguage.SPANISH, selected),
                    CompanionUiText.paneArrangement(CompanionLanguage.ENGLISH, selected),
                    Toast.LENGTH_SHORT
                )
            }
            .setNegativeButton(CompanionUiText.pick(language, "Cancelar", "Cancel"), null)
            .show()
    }

    private fun showLanguageMenu() {
        val options = CompanionLanguageSetting.entries
        val language = resolvedLanguage()
        AlertDialog.Builder(this)
            .setTitle(CompanionUiText.pick(language, "Idioma del panel", "Companion language"))
            .setSingleChoiceItems(
                options.map { CompanionUiText.languageSetting(language, it) }.toTypedArray(),
                options.indexOf(languageSetting)
            ) { dialog, index ->
                languageSetting = options[index]
                getPreferences(MODE_PRIVATE).edit()
                    .putString(PREF_LANGUAGE, languageSetting.name)
                    .apply()
                applyCompanionLanguage()
                dialog.dismiss()
                refreshSettingsPage()
            }
            .setNegativeButton(CompanionUiText.pick(language, "Cancelar", "Cancel"), null)
            .show()
    }

    private fun resolvedLanguage(): CompanionLanguage =
        CompanionLanguageResolver.resolve(languageSetting, detectedLanguage)

    private fun notifyAuctionIfNeeded(snapshot: GameSnapshot) {
        val spanish = resolvedLanguage() == CompanionLanguage.SPANISH
        if (auctionNotifier.shouldRequestPermission(snapshot)) {
            auctionNotifier.markPermissionAsked()
            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        auctionNotifier.maybeNotify(snapshot, spanish)
        driNotifier.maybeNotify(snapshot, spanish)
    }

    private fun storedRomVariant(): RomVerifier.Variant =
        RomVerifier.Variant.fromStored(
            getPreferences(MODE_PRIVATE).getString(PREF_ROM_VARIANT, null),
            getPreferences(MODE_PRIVATE).getString(PREF_ROM_SHA1, null)
        )

    private fun applyCompanionLanguage() {
        val language = resolvedLanguage()
        localDashboard?.language = language
        presentation?.setLanguage(language)
        virtualController?.language = language
    }

    private fun toast(spanish: String, english: String, duration: Int = Toast.LENGTH_LONG) {
        Toast.makeText(this, CompanionUiText.pick(resolvedLanguage(), spanish, english), duration).show()
    }

    private fun paneArrangement(): PaneArrangement =
        PaneArrangement.fromPreference(
            getPreferences(MODE_PRIVATE).getString(PREF_PANE_ARRANGEMENT, null)
        )

    private fun acceptRom(uri: Uri) {
        runCatching {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        toast("Verificando la imagen de disco…", "Verifying the disc image…")
        lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { RomVerifier.verify(contentResolver, uri) }
            }.getOrElse {
                toast("No se pudo leer el BIN: ${it.message}", "Could not read the BIN: ${it.message}")
                return@launch
            }
            if (result.variant == RomVerifier.Variant.USA) {
                toast(
                    "Detectada: ${result.variant.label}. Viaje rápido y guía de Flawe desactivados.",
                    "Detected: ${result.variant.label}. Fast travel and Flawe walkthrough are off."
                )
                rememberAndRestart(uri, result)
            } else if (result.variant == RomVerifier.Variant.UNKNOWN) {
                val language = resolvedLanguage()
                AlertDialog.Builder(this@MainActivity)
                    .setTitle(CompanionUiText.pick(language, "ROM no verificada", "Unverified ROM"))
                    .setMessage(
                        CompanionUiText.pick(
                            language,
                            "SHA-1: ${result.sha1}\n\nLa lectura de RAM fue diseñada para SLES-03936, Flawe's Mod 2.0 y SLUS-01436 USA. Puedes continuar, pero los datos de la segunda pantalla podrían ser incorrectos.",
                            "SHA-1: ${result.sha1}\n\nRAM reading was designed for SLES-03936, Flawe's Mod 2.0 and SLUS-01436 USA. You can continue, but the second screen may be wrong."
                        )
                    )
                    .setNegativeButton(CompanionUiText.pick(language, "Cancelar", "Cancel"), null)
                    .setPositiveButton(CompanionUiText.pick(language, "Continuar", "Continue")) { _, _ ->
                        rememberAndRestart(uri, result)
                    }
                    .show()
            } else {
                toast("Detectada: ${result.variant.label}", "Detected: ${result.variant.label}")
                rememberAndRestart(uri, result)
            }
        }
    }

    private fun rememberAndRestart(uri: Uri, result: RomVerifier.Result) {
        getPreferences(MODE_PRIVATE).edit()
            .putString(PREF_ROM_URI, uri.toString())
            .putString(PREF_ROM_NAME, displayName(uri))
                            .putString(PREF_ROM_VARIANT, result.variant.name)
            .putString(PREF_ROM_SHA1, result.sha1)
            .apply()
        recreate()
    }

    private fun bootRom(uri: Uri) {
        if (retroView != null) return
        crashLog.note("boot-rom")
        val descriptor = runCatching { contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
        if (descriptor == null) {
            getPreferences(MODE_PRIVATE).edit().remove(PREF_ROM_URI).apply()
            toast("No se conserva acceso al BIN. Selecciónalo de nuevo.", "BIN access was lost. Select it again.")
            showSetup()
            return
        }

        try {
        lastEnhancementEnabled = battleScale.enhancementEnabled(GameMode.EXPLORATION)
        lastAppliedShader = videoFilter.shaderFor(GameMode.EXPLORATION, battleScale)
        val data = GLRetroViewData(this).apply {
            coreFilePath = "${applicationInfo.nativeLibraryDir}/libretro.so"
            gameVirtualFiles = listOf(VirtualFile(displayName(uri), descriptor))
            systemDirectory = biosManager.systemDirectory.absolutePath
            savesDirectory = getDir("core-saves", MODE_PRIVATE).absolutePath
            saveRAMState = saveManager.load()
            shader = videoFilter.shaderFor(GameMode.EXPLORATION, battleScale)
            preferLowLatencyAudio = true
            skipDuplicateFrames = useLowEndPerformance()
            variables = arrayOf(
                Variable("pcsx_rearmed_region", storedRomVariant().emulatorRegion),
                Variable("pcsx_rearmed_bios", "auto"),
                Variable("pcsx_rearmed_memcard1", "libretro"),
                Variable("pcsx_rearmed_memcard2", "none"),
                memoryCardAccelerationVariable(getPreferences(MODE_PRIVATE).getBoolean(PREF_ACCELERATE_MEMORY_CARD, false)),
                Variable("pcsx_rearmed_drc", "enabled"),
                Variable("pcsx_rearmed_drc_thread", "auto"),
                Variable("pcsx_rearmed_spu_thread", "disabled"),
                // A small asynchronous disc cache reduces the map load that follows
                // selecting a Memory Card slot without enabling unsafe Turbo CD hacks.
                Variable("pcsx_rearmed_cd_readahead", "128"),
                Variable("pcsx_rearmed_dithering", if (useLowEndPerformance()) "disabled" else "enabled"),
                *enhancementVariables(battleScale.enhancementEnabled(GameMode.EXPLORATION))
            )
        }
        val view = GLRetroView(this, data).apply {
            isFocusable = true
            isFocusableInTouchMode = true
            requestFocus()
        }
        view.setFillGameViewport(fillGameScreen())
        retroView = view
        remoteInputApplier?.releaseAll()
        remoteInputApplier = RemoteInputApplier(
            sendKey = { action, keyCode -> view.sendKeyEvent(action, keyCode, 0) },
            sendMotion = { source, x, y -> view.sendMotionEvent(source, x, y, 0) }
        )
        memoryController = GameMemoryController(view)
        if (!biosManager.isInstalled) {
            toast(
                "BIOS HLE activo: el guardado dentro del juego puede congelarse. Importa un BIOS europeo desde ⚙ APP.",
                "HLE BIOS is active: in-game saving can freeze. Import a European BIOS from ⚙ APP."
            )
        }
        view.frameSpeed = if (fastForward) 2 else 1
        view.audioEnabled = !muted
        lifecycle.addObserver(view)
        view.applyRuntimeOptions()
        val romKey = getPreferences(MODE_PRIVATE).getString(PREF_ROM_SHA1, null) ?: uri.toString()
        val states = QuickStateManager(this, romKey)
        quickStateManager = states
        val controller = VirtualControllerView(
            this,
            keySink = { action, keyCode -> sendGameKey(view, "touch", action, keyCode) },
            quickActionSink = ::handleQuickAction
        ).apply {
            gamepadVisible = virtualControlsVisible()
            quickBarVisible = gameHudVisible()
            gameHudVisible = gameHudVisible()
            language = resolvedLanguage()
            muted = this@MainActivity.muted
            fastForward = this@MainActivity.fastForward
            battleScale = this@MainActivity.battleScale
            videoFilter = this@MainActivity.videoFilter
            stateAvailable = states.hasState || states.hasLegacyState
        }
        virtualController = controller
        val gameSurface = FrameLayout(this).apply {
            addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            addView(controller, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }
        attachDualContent(gameSurface)
        loadGameAvatars(uri, view)

        val romVariant = storedRomVariant()
        if (romVariant == RomVerifier.Variant.USA) {
            detectedLanguage = CompanionLanguage.ENGLISH
        }
        memoryPoller = MemoryPoller(
            view,
            repository,
            lifecycleScope,
            romVariant.features,
            ramCaptures = if (BuildConfig.DEBUG) {
                RamCaptureStore(this, java.io.File(filesDir, "ram-captures"), view)
            } else {
                null
            },
            objectiveLanguageOverride = { languageSetting.language },
            onLanguageDetected = { detected ->
                if (detectedLanguage != detected) {
                    detectedLanguage = detected
                    if (languageSetting == CompanionLanguageSetting.AUTO) {
                        runOnUiThread { applyCompanionLanguage() }
                    }
                }
            }
        )
        memoryPoller?.start()
        emulatorEventsJob?.cancel()
        emulatorEventsJob = lifecycleScope.launch {
            launch {
                view.getGLRetroEvents().collect { event ->
                    if (event is GLRetroView.GLRetroEvents.SurfaceCreated) {
                        view.setControllerType(0, RETRO_DEVICE_PSE_DUALSHOCK)
                        if (enabledCheats.isNotEmpty()) applyEnabledCheats()
                    }
                    if (event is GLRetroView.GLRetroEvents.FrameRendered ||
                        event is GLRetroView.GLRetroEvents.SurfaceCreated
                    ) {
                        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) memoryPoller?.start()
                    }
                }
            }
            launch {
                view.getGLRetroErrors().collect { code ->
                    toast("Error del núcleo de emulación ($code)", "Emulation core error ($code)")
                }
            }
        }
        } catch (error: Exception) {
            crashLog.note("boot-rom-failed ${error.javaClass.simpleName}: ${error.message}")
            retroView?.let { runCatching { lifecycle.removeObserver(it) } }
            retroView = null
            memoryController = null
            toast(
                "No se pudo reabrir la emulación: ${error.message}",
                "Could not reopen emulation: ${error.message}"
            )
            showSetup()
        }
    }

    private fun handleQuickAction(action: QuickAction) {
        val view = retroView ?: return
        when (action) {
            QuickAction.SAVE_STATE -> lifecycleScope.launch {
                val snapshot = repository.snapshot.value
                if (snapshot.areaId == 0x0C01 || snapshot.mapId == 0x0C01) {
                    toast(
                        "Espera a que termine el guardado del juego antes de crear un estado rápido",
                        "Wait for the in-game save to finish before creating a quick state"
                    )
                    return@launch
                }
                toast("Guardando estado rápido…", "Saving quick state…", Toast.LENGTH_SHORT)
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        val saved = quickStateManager?.save(view) ?: error("Gestor no disponible")
                        saveManager.persistSnapshot(saved.memoryCard)
                        saved
                    }
                }
                result.onSuccess { saved ->
                    virtualController?.stateAvailable = true
                    syncDashboardExtras()
                    toast(
                        "Estado + Memory Card guardados (${saved.stateBytes / 1024} KiB)",
                        "State + Memory Card saved (${saved.stateBytes / 1024} KiB)",
                        Toast.LENGTH_SHORT
                    )
                }.onFailure {
                    toast("No se pudo guardar: ${it.message}", "Could not save: ${it.message}")
                }
            }
            QuickAction.LOAD_STATE -> lifecycleScope.launch {
                resetPlayClockAnchor()
                toast("Cargando estado rápido…", "Loading quick state…", Toast.LENGTH_SHORT)
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        quickStateManager?.load(view)?.also { saveManager.persistSnapshot(it.memoryCard) }
                    }
                }
                val loaded = result.getOrNull()
                if (loaded != null) {
                    toast("Estado y Memory Card cargados", "State and Memory Card loaded", Toast.LENGTH_SHORT)
                } else {
                    val spanish = result.exceptionOrNull()?.message
                        ?: "No hay un estado compatible o no pudo cargarse"
                    val english = result.exceptionOrNull()?.message
                        ?: "No compatible state is available or it could not be loaded"
                    toast(spanish, english)
                }
            }
            QuickAction.TOGGLE_SPEED -> {
                fastForward = !fastForward
                resetPlayClockAnchor()
                view.frameSpeed = if (fastForward) 2 else 1
                view.applyRuntimeOptions()
                virtualController?.fastForward = fastForward
                syncDashboardExtras()
                toast(
                    if (fastForward) "Velocidad 2×" else "Velocidad normal",
                    if (fastForward) "Speed 2×" else "Normal speed",
                    Toast.LENGTH_SHORT
                )
            }
            QuickAction.TOGGLE_MUTE -> {
                muted = !muted
                view.audioEnabled = !muted
                view.applyRuntimeOptions()
                getPreferences(MODE_PRIVATE).edit().putBoolean(PREF_MUTED, muted).apply()
                virtualController?.muted = muted
                syncDashboardExtras()
                toast(
                    if (muted) "Sonido desactivado" else "Sonido activado",
                    if (muted) "Sound off" else "Sound on",
                    Toast.LENGTH_SHORT
                )
            }
            QuickAction.PICK_SCALE -> showImageOptionsMenu()
            QuickAction.TOGGLE_HUD -> toggleGameHud()
        }
    }

    private fun handleRemoteCommand(frame: com.digitaladventure.dw2003.remote.protocol.RemoteCommandFrame) {
        val argument = frame.argument
        when (frame.command) {
            RemoteCommand.SAVE_STATE -> handleQuickAction(QuickAction.SAVE_STATE)
            RemoteCommand.LOAD_STATE -> handleQuickAction(QuickAction.LOAD_STATE)
            RemoteCommand.TOGGLE_SPEED -> handleQuickAction(QuickAction.TOGGLE_SPEED)
            RemoteCommand.TOGGLE_MUTE -> handleQuickAction(QuickAction.TOGGLE_MUTE)
            RemoteCommand.CYCLE_IMAGE -> cycleRemoteImageMode()
            RemoteCommand.FAST_TRAVEL -> requestFastTravel(argument)
            RemoteCommand.TOGGLE_MOD -> {
                val cheat = (CheatCatalog.all + customCheats.all()).getOrNull(argument) ?: return
                if (!modsEnabled) setModsEnabled(true)
                toggleCheat(cheat.id, cheat.id !in enabledCheats)
            }
            RemoteCommand.SET_MODS_ENABLED -> setModsEnabled(argument != 0)
            RemoteCommand.ADD_CUSTOM_MOD -> {
                val spec = customCheats.add(frame.text, frame.detail)
                if (spec == null) {
                    toast("Código personalizado inválido", "Invalid custom code")
                } else {
                    if (!modsEnabled) setModsEnabled(true)
                    crashLog.note("add-remote-custom-cheat")
                    syncDashboardExtras()
                    toast("Mod añadido desde Companion", "Mod added from Companion", Toast.LENGTH_SHORT)
                }
            }
            RemoteCommand.MOVE_PARTY -> movePartyMember(argument ushr 8 and 0xff, argument and 0xff)
        }
    }

    private fun cycleRemoteImageMode() {
        when {
            battleScale != BattleScale.OFF -> {
                battleScale = BattleScale.OFF
                videoFilter = VideoFilter.SHARP
            }
            videoFilter == VideoFilter.SHARP -> {
                battleScale = BattleScale.OFF
                videoFilter = VideoFilter.ANTIALIAS_PLUS
            }
            else -> {
                battleScale = BattleScale.BATTLE_2X
                videoFilter = VideoFilter.SHARP
            }
        }
        lastEnhancementEnabled = null
        lastAppliedShader = null
        getPreferences(MODE_PRIVATE).edit()
            .putString(PREF_BATTLE_SCALE, battleScale.name)
            .putString(PREF_VIDEO_FILTER, videoFilter.name)
            .apply()
        applyImageForMode(repository.snapshot.value.mode)
        syncDashboardExtras()
    }

    private fun attachDualContent(gameView: View) {
        val layout = AdaptiveDualPaneLayout(this).apply {
            setArrangement(paneArrangement())
        }
        val dashboard = DigiviceDashboardView(this, dashboardActions()).apply {
            controlsVisible = virtualControlsVisible()
            gameHudVisible = gameHudVisible()
        }
        dashboard.submitSnapshot(repository.snapshot.value)
        layout.addView(gameView)
        layout.addView(dashboard)
        dualLayout = layout
        localDashboard = dashboard
        dashboard.ivySprite = playingIvySprite
        dashboard.ivyFishingSprite = playingIvyFishingSprite
        syncDashboardExtras()
        dualContentActive = true
        setContentView(layout)
        updatePresentation()
    }

    private var playingIvySprite: android.graphics.Bitmap? = null
    private var playingIvyFishingSprite: android.graphics.Bitmap? = null
    private var playingJuniorSprite: android.graphics.Bitmap? = null

    private fun loadGameAvatars(uri: Uri, game: GLRetroView) {
        playingIvySprite = null
        playingIvyFishingSprite = null
        playingJuniorSprite = null
        val tag = storedHarmonyTag(uri)
        lifecycleScope.launch {
            val (junior, ivy, ivyFishing) = withContext(Dispatchers.IO) {
                fun read(ivy: Boolean, fishing: Boolean = false) = runCatching {
                    SaveAvatarReader.read(contentResolver, uri, ivy, tag, fishing)
                }.getOrNull()
                Triple(read(false), read(true), read(true, fishing = true))
            }
            if (retroView !== game) return@launch
            playingJuniorSprite = junior
            playingIvySprite = ivy
            playingIvyFishingSprite = ivyFishing
            localDashboard?.ivySprite = ivy
            localDashboard?.ivyFishingSprite = ivyFishing
            presentation?.setIvySprites(ivy, ivyFishing)
            homeUpdates?.get()?.takeIf { it.isAttachedToWindow }?.let { showLiveHome(it, repository.snapshot.value) }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val view = retroView
        if (view != null && keyCode in GAME_KEYS) {
            sendGameKey(view, "keys:${event.deviceId}", KeyEvent.ACTION_DOWN, mapPhysicalButton(keyCode))
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val view = retroView
        if (view != null && keyCode in GAME_KEYS) {
            sendGameKey(view, "keys:${event.deviceId}", KeyEvent.ACTION_UP, mapPhysicalButton(keyCode))
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        val view = retroView
        if (view != null && event.source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK && event.action == MotionEvent.ACTION_MOVE) {
            val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
            val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
            val leftX = event.getAxisValue(MotionEvent.AXIS_X)
            val leftY = event.getAxisValue(MotionEvent.AXIS_Y)
            view.sendMotionEvent(0, hatX, hatY, 0)
            view.sendMotionEvent(1, leftX, leftY, 0)
            view.sendMotionEvent(2, event.getAxisValue(MotionEvent.AXIS_Z), event.getAxisValue(MotionEvent.AXIS_RZ), 0)
            applyAnalogToDpad(view, hatX, hatY, leftX, leftY)
            val leftTrigger = maxOf(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE))
            val rightTrigger = maxOf(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS))
            triggerInput.axes(event.deviceId, leftTrigger, rightTrigger).forEach { sendTrigger(view, it) }
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    private fun dismissPresentation() {
        presentationRetry?.cancel()
        presentationRetry = null
        val previous = presentation
        presentation = null
        previous?.setOnDismissListener(null)
        previous?.dismiss()
    }

    private fun updatePresentation(retryOnFailure: Boolean = true) {
        if (!presentationForeground || !dualContentActive || isFinishing || isDestroyed) return
        if (android.os.Build.VERSION.SDK_INT >= 29 && !presentationTopResumed) {
            dismissPresentation()
            return
        }
        // Some dual-screen firmware wakes the presentation display while
        // the built-in display is still showing the lock screen.
        if (powerManager?.isInteractive != true || keyguard?.isKeyguardLocked != false ||
            keyguard?.isDeviceLocked != false) {
            dismissPresentation()
            return
        }
        val activityDisplayId = window.decorView.display?.displayId ?: android.view.Display.DEFAULT_DISPLAY
        val secondary = displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
            .firstOrNull { it.displayId != activityDisplayId && it.isValid && it.state != android.view.Display.STATE_OFF }
        if (remoteCompanionConnected || secondary == null) {
            dismissPresentation()
            dualLayout?.setGameOnly(remoteCompanionConnected)
            return
        }
        if (presentation?.let { it.isShowing && it.display.displayId == secondary.displayId } == true) return
        dismissPresentation()
        try {
            val next = CompanionPresentation(this, secondary, dashboardActions())
            next.setOnDismissListener {
                if (presentation !== next) return@setOnDismissListener
                presentation = null
                dualLayout?.setGameOnly(false)
                retryPresentation()
            }
            next.show()
            presentation = next
            next.submitSnapshot(repository.snapshot.value)
            next.setIvySprites(playingIvySprite, playingIvyFishingSprite)
            next.setControlsVisible(virtualControlsVisible())
            next.setLanguage(resolvedLanguage())
            syncDashboardExtras()
            dualLayout?.setGameOnly(true)
        } catch (error: android.view.WindowManager.InvalidDisplayException) {
            Log.w("CompanionDisplay", "Secondary display changed before show", error)
            dualLayout?.setGameOnly(false)
            if (retryOnFailure) retryPresentation()
        }
    }

    private fun retryPresentation() {
        if (!presentationForeground || !dualContentActive || presentationRetry?.isActive == true) return
        presentationRetry = lifecycleScope.launch {
            delay(350)
            presentationRetry = null
            updatePresentation(retryOnFailure = false)
        }
    }

    private fun setRemoteCompanionConnected(connected: Boolean) {
        if (remoteCompanionConnected == connected) return
        remoteCompanionConnected = connected
        updatePresentation()
        syncDashboardExtras()
    }

    override fun onDisplayAdded(displayId: Int) = updatePresentation()
    override fun onDisplayRemoved(displayId: Int) = updatePresentation()
    override fun onDisplayChanged(displayId: Int) = updatePresentation()

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) updatePresentation()
    }

    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        presentationTopResumed = isTopResumedActivity
        if (isTopResumedActivity) updatePresentation() else dismissPresentation()
    }

    private fun displayName(uri: Uri): String {
        if (uri.scheme == "file") return uri.lastPathSegment ?: "Harmony.bin"
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) return cursor.getString(0).let { if (it.endsWith(".bin", true)) it else "$it.bin" }
        }
        return "Digimon World 2003.bin"
    }

    private fun sendTrigger(view: GLRetroView, change: TriggerInputState.Change) {
        val key = if (change.button == TriggerInputState.Button.L2) KeyEvent.KEYCODE_BUTTON_L2 else KeyEvent.KEYCODE_BUTTON_R2
        view.sendKeyEvent(if (change.pressed) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, key, 0)
    }

    private fun sendGameKey(view: GLRetroView, source: String, action: Int, key: Int) {
        val trigger = when (key) {
            KeyEvent.KEYCODE_BUTTON_L2 -> TriggerInputState.Button.L2
            KeyEvent.KEYCODE_BUTTON_R2 -> TriggerInputState.Button.R2
            else -> null
        }
        if (trigger == null) view.sendKeyEvent(action, key, 0)
        else triggerInput.digital(source, trigger, action == KeyEvent.ACTION_DOWN)?.let { sendTrigger(view, it) }
    }

    private fun mapPhysicalButton(keyCode: Int) = when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_A -> KeyEvent.KEYCODE_BUTTON_B
        KeyEvent.KEYCODE_BUTTON_B -> KeyEvent.KEYCODE_BUTTON_A
        KeyEvent.KEYCODE_BUTTON_X -> KeyEvent.KEYCODE_BUTTON_Y
        KeyEvent.KEYCODE_BUTTON_Y -> KeyEvent.KEYCODE_BUTTON_X
        else -> keyCode
    }

    private fun virtualControlsVisible(): Boolean =
        getPreferences(MODE_PRIVATE).getBoolean(PREF_VIRTUAL_GAMEPAD, true)

    private fun gameHudVisible(): Boolean =
        getPreferences(MODE_PRIVATE).getBoolean(PREF_GAME_HUD, false)

    private fun showFormDetails(title: String, detail: String) {
        AlertDialog.Builder(this).setTitle(title).setMessage(detail).setPositiveButton("OK", null).show()
    }

    private fun dashboardActions() = DashboardActions(
        onAppSettings = ::showAppSettings,
        onToggleControls = ::toggleVirtualControls,
        onToggleGameHud = ::toggleGameHud,
        onQuickAction = ::handleQuickAction,
        onFastTravel = ::requestFastTravel,
        onOpenGameMap = ::openInGameMap,
        onFormDetails = ::showFormDetails,
        onPartyMove = ::movePartyMember,
        onCheatToggle = ::toggleCheat,
        onAddCustomCheat = ::showAddCustomCheat,
        onRemoveCustomCheat = ::removeCustomCheat
    )

    private fun applyAudioAndSpeed() {
        val view = retroView ?: return
        view.audioEnabled = !muted
        view.frameSpeed = if (fastForward) 2 else 1
        view.applyRuntimeOptions()
        virtualController?.muted = muted
        virtualController?.fastForward = fastForward
    }

    private fun applyAnalogToDpad(view: GLRetroView, hatX: Float, hatY: Float, leftX: Float, leftY: Float) {
        val fromHat = AnalogStickMath.dpadFromStick(hatX, hatY, 0.5f)
        val next = if (fromHat.isNotEmpty()) {
            fromHat
        } else {
            AnalogStickMath.dpadFromStick(leftX, leftY)
        }.map {
            when (it) {
                PadDirection.UP -> KeyEvent.KEYCODE_DPAD_UP
                PadDirection.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
                PadDirection.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
                PadDirection.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
            }
        }.toSet()
        (analogDpadKeys - next).forEach { view.sendKeyEvent(KeyEvent.ACTION_UP, it, 0) }
        (next - analogDpadKeys).forEach { view.sendKeyEvent(KeyEvent.ACTION_DOWN, it, 0) }
        analogDpadKeys.clear()
        analogDpadKeys += next
    }

    private fun applyImageForMode(mode: GameMode) {
        val view = retroView ?: return
        val enhance = battleScale.enhancementEnabled(mode)
        if (lastEnhancementEnabled != enhance) {
            lastEnhancementEnabled = enhance
            view.updateVariables(*enhancementVariables(enhance))
        }
        val shader = videoFilter.shaderFor(mode, battleScale)
        if (shader != lastAppliedShader) {
            lastAppliedShader = shader
            view.shader = shader
        }
    }

    private fun syncDashboardExtras() {
        val stateAvailable = virtualController?.stateAvailable ?: (quickStateManager?.hasState == true)
        val localControlsVisible = virtualControlsVisible() && !remoteCompanionConnected
        val localGameHudVisible = gameHudVisible() && !remoteCompanionConnected
        localDashboard?.modsEnabled = modsEnabled
        localDashboard?.ramProbeEnabled = BuildConfig.DEBUG
        localDashboard?.enabledCheats = enabledCheats
        localDashboard?.customCheats = customCheats.all()
        localDashboard?.visitedMaps = listedVisited()
        localDashboard?.gameHudVisible = gameHudVisible()
        localDashboard?.quickMuted = muted
        localDashboard?.quickFastForward = fastForward
        localDashboard?.quickStateAvailable = stateAvailable
        localDashboard?.battleScale = battleScale
        localDashboard?.videoFilter = videoFilter
        localDashboard?.idleMode = idleMode
        localDashboard?.idleDelay = idleDelay
        virtualController?.gamepadVisible = localControlsVisible
        virtualController?.quickBarVisible = localGameHudVisible
        virtualController?.gameHudVisible = localGameHudVisible
        virtualController?.battleScale = battleScale
        virtualController?.videoFilter = videoFilter
        applyCompanionLanguage()
        presentation?.setModsEnabled(modsEnabled)
        presentation?.setRamProbeEnabled(BuildConfig.DEBUG)
        presentation?.setEnabledCheats(enabledCheats)
        presentation?.setCustomCheats(customCheats.all())
        presentation?.setVisitedMaps(listedVisited())
        presentation?.setGameHudVisible(gameHudVisible())
        presentation?.setQuickBar(muted, fastForward, stateAvailable, battleScale, videoFilter)
        presentation?.setIdleGuard(idleMode, idleDelay)
        if (::remoteServer.isInitialized && ::customCheats.isInitialized) {
            publishRemoteTelemetry(repository.snapshot.value)
        }
    }

    private fun publishRemoteTelemetry(snapshot: GameSnapshot) {
        remoteServer.publish(
            snapshot.toRemoteTelemetry(
                remotePairingCode,
                remoteTelemetrySequence.incrementAndGet(),
                muted,
                fastForward,
                virtualController?.stateAvailable ?: (quickStateManager?.hasState == true),
                modsEnabled,
                CheatCatalog.all + customCheats.all(),
                enabledCheats,
                listedVisited()
            )
        )
    }

    private fun returnToStartScreen() {
        getPreferences(MODE_PRIVATE).edit()
            .remove(PREF_ROM_URI)
            .remove(PREF_ROM_NAME)
            .remove(PREF_ROM_VARIANT)
            .remove(PREF_ROM_SHA1)
            .apply()
        recreate()
    }

    private fun setModsEnabled(enabled: Boolean) {
        modsEnabled = enabled
        getPreferences(MODE_PRIVATE).edit().putBoolean(PREF_MODS_ENABLED, enabled).apply()
        if (!enabled) {
            enabledCheats.clear()
            persistEnabledCheats()
            memoryController?.applyCheats(emptyList())
        }
        syncDashboardExtras()
        toast(
            if (enabled) "Pestaña Mods visible" else "Pestaña Mods oculta",
            if (enabled) "Mods tab visible" else "Mods tab hidden",
            Toast.LENGTH_SHORT
        )
    }

    // The native save is authoritative: app-global history may belong to
    // another save or contain icons recorded by the old atlas heuristic.
    private fun listedVisited(): Set<Int> = lastRevealedMaps

    private fun rememberVisited(areaId: Int, mapId: Int) {
        var changed = false
        FastTravelCatalog.visitTiles(areaId, mapId).forEach { id ->
            val icon = FastTravelCatalog.iconId(id)
            if (icon in FastTravelCatalog.askmapIcons && visitedMaps.add(icon)) changed = true
        }
        if (changed) {
            getPreferences(MODE_PRIVATE).edit()
                .putString(PREF_VISITED_MAPS, visitedMaps.joinToString(",") { AreaCatalog.hex(it) })
                .apply()
        }
    }

    private fun persistMemoryCardIfSafe() {
        val snapshot = repository.snapshot.value
        if (snapshot.areaId == 0x0C01 || snapshot.mapId == 0x0C01) return
        retroView?.let(saveManager::save)
    }

    private fun persistMemoryCardAfterSave(areaId: Int, mapId: Int) {
        val onSave = areaId == 0x0C01 || mapId == 0x0C01
        if (wasOnSaveScreen && !onSave) persistMemoryCardIfSafe()
        wasOnSaveScreen = onSave
    }

    private fun requestFastTravel(areaId: Int) {
        val snapshot = repository.snapshot.value
        if (!snapshot.supportsFastTravel) {
            toast(
                "El viaje rápido de Flawe no está disponible en Digimon World 3 USA.",
                "Flawe fast travel is not available on Digimon World 3 USA."
            )
            return
        }
        if (!snapshot.canFastTravel) {
            toast("Viaje rápido bloqueado durante batalla o eventos", "Fast travel is blocked during battle or events")
            return
        }
        val controller = memoryController
        if (controller == null || retroView == null) {
            toast("El viaje rápido requiere una partida en emulación", "Fast travel needs an emulated game session")
            return
        }
        val currentIcon = FastTravelCatalog.iconId(snapshot.publicMapId)
        if (areaId !in FastTravelCatalog.rememberedIcons(listedVisited(), snapshot.publicMapId)) {
            toast("Ese destino aún no está registrado como visitado", "That destination has not been recorded as visited")
            return
        }
        if (areaId == currentIcon) return
        val destinationServer = MapRegionCatalog.resolve(areaId).server
        val currentServer = MapRegionCatalog.resolve(snapshot.publicMapId).server
        crashLog.note("fast-travel dest=0x${areaId.toString(16)} from=0x${currentIcon.toString(16)}")
        Log.i(TRAVEL_TAG, "start dest=0x${areaId.toString(16)} from=0x${currentIcon.toString(16)}")
        runTravelSequence {
            // Leftover dispatcher bytes stay in RAM after the map closes.
            // Only MAP_ID/AREA 0x1000 means the world map is actually on screen.
            if (!openWorldMap(controller)) {
                Log.i(TRAVEL_TAG, "world map did not open ${travelRam(controller)}")
                toast(
                    "No se abrió el mapa mundial de Flawe. Prueba Abrir mapa del juego o pulsa START → Mapa a mano.",
                    "Flawe's world map did not open. Try Open in-game map or press START → Map yourself."
                )
                return@runTravelSequence
            }
            delay(400)
            val selectedServer = when (controller.readFlaweMapServer()) {
                1 -> ServerRegion.ASUKA
                2 -> ServerRegion.AMATERASU
                else -> currentServer
            }
            if (destinationServer == ServerRegion.UNKNOWN || selectedServer == ServerRegion.UNKNOWN) {
                toast("No se pudo identificar el servidor del mapa", "Could not identify the map server")
                return@runTravelSequence
            }
            if (selectedServer != destinationServer) {
                playPadSteps(FastTravelNavigator.switchServer())
                delay(450)
                val expectedServer = if (destinationServer == ServerRegion.AMATERASU) 2 else 1
                if (!waitUntil(2500) {
                        worldMapOpen(controller) && controller.readFlaweMapServer() == expectedServer
                    }) {
                    toast("No se confirmó el cambio de servidor", "Server change could not be confirmed")
                    return@runTravelSequence
                }
            }
            val dispatcherReady = waitUntil(5000) {
                worldMapOpen(controller) && controller.hasFlaweDispatcher()
            }
            if (dispatcherReady) delay(800)
            if (!worldMapOpen(controller) || !controller.hasFlaweDispatcher()) {
                Log.i(TRAVEL_TAG, "atlas not ready after settle ${travelRam(controller)}")
                toast(
                    "El mapa mundial no llegó a cargar. Inténtalo otra vez.",
                    "The world map did not finish loading. Try again."
                )
                return@runTravelSequence
            }
            playPadSteps(FastTravelNavigator.primeMapCursor())
            delay(400)
            val directToken = withContext(Dispatchers.Default) { controller.beginDirectFlaweWarp(areaId) }
            Log.i(TRAVEL_TAG, "patch=${directToken != null} ${travelRam(controller)}")
            if (directToken == null) {
                toast(
                    "El mapa está abierto, pero no se pudo preparar el viaje de Flawe.",
                    "The map is open, but Flawe's travel function could not be prepared."
                )
                return@runTravelSequence
            }
            try {
                if (worldMapOpen(controller)) {
                    playPadSteps(FastTravelNavigator.confirmMapDestination())
                }
                val warped = waitUntil(2000) { warpSelected(controller, areaId) }
                Log.i(TRAVEL_TAG, "warped=$warped ${travelRam(controller)}")
                repeat(3) {
                    if (!worldMapOpen(controller)) return@repeat
                    playPadSteps(FastTravelNavigator.closeMenu())
                    delay(300)
                }
            } finally {
                if (directToken != null) controller.restoreDirectFlaweWarp(directToken)
            }
            val arrived = waitUntil(8000) { arrivedAt(controller, areaId) }
            Log.i(TRAVEL_TAG, "arrived=$arrived ${travelRam(controller)}")
            val destination = CompanionUiText.area(resolvedLanguage(), areaId)
            toast(
                if (arrived) "Llegaste a $destination" else "No se pudo confirmar el viaje a $destination. Revisa el mapa del juego.",
                if (arrived) "Arrived at $destination" else "Could not confirm travel to $destination. Check the in-game map."
            )
        }
    }

    private fun openInGameMap() {
        val snapshot = repository.snapshot.value
        if (!snapshot.supportsFastTravel) {
            toast(
                "El mapa de Flawe no está disponible en Digimon World 3 USA.",
                "Flawe's map is not available on Digimon World 3 USA."
            )
            return
        }
        if (!snapshot.canFastTravel) {
            toast("El mapa no está disponible durante batallas o eventos", "The map is unavailable during battles or events")
            return
        }
        if (retroView == null) {
            toast("El mapa del juego requiere una partida en emulación", "The in-game map needs an emulated session")
            return
        }
        crashLog.note("open-map area=0x${snapshot.areaId.toString(16)} map=0x${snapshot.mapId.toString(16)}")
        runTravelSequence {
            val controller = memoryController
            val opened = controller != null && openWorldMap(controller)
            toast(
                if (opened) "Mapa abierto" else "No se abrió el mapa mundial",
                if (opened) "Map opened" else "World map did not open"
            )
        }
    }

    private fun runTravelSequence(block: suspend () -> Unit) {
        if (travelJob?.isActive == true) {
            toast("Espera a que termine la secuencia del mapa", "Wait for the map sequence to finish", Toast.LENGTH_SHORT)
            return
        }
        travelJob = lifecycleScope.launch {
            val view = retroView ?: return@launch
            view.frameSpeed = 1
            view.applyRuntimeOptions()
            try {
                block()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                crashLog.note("fast-travel-failed ${error.javaClass.simpleName}: ${error.message}")
                android.util.Log.e("DW2003Travel", "Map/travel sequence failed", error)
                toast("No se pudo completar el viaje rápido", "Could not complete fast travel")
            } finally {
                view.frameSpeed = if (fastForward) 2 else 1
                view.applyRuntimeOptions()
            }
        }
    }

    private suspend fun steerMapCursorTo(controller: GameMemoryController, areaId: Int): Boolean {
        val directions = FastTravelNavigator.mapCursorDirections
        var dirIndex = 0
        var lastHover = -1
        var stuck = 0
        val seen = linkedSetOf<Int>()
        repeat(24) {
            if (!worldMapOpen(controller)) return false
            val hover = controller.readAreaMap().first
            if (hover == areaId) return true
            if (hover != lastHover && !seen.add(hover) && seen.size > 1) {
                Log.i(TRAVEL_TAG, "cursor cycle ${seen.joinToString { "0x${it.toString(16)}" }}")
                return false
            }
            if (hover == lastHover) {
                stuck++
                if (stuck >= 2) {
                    dirIndex = (dirIndex + 1) % directions.size
                    stuck = 0
                }
            } else {
                stuck = 0
            }
            lastHover = hover
            playPadSteps(FastTravelNavigator.nudgeMapCursor(directions[dirIndex]))
            delay(220)
        }
        return hoveredArea(controller) == areaId
    }

    private fun hoveredArea(controller: GameMemoryController): Int = controller.readAreaMap().first

    private suspend fun openWorldMap(controller: GameMemoryController): Boolean {
        // Neither the field START list nor its Map page loads STSTATUS.
        // Cancel unwinds both pages. The first × lands on START's Map page;
        // Flawe's atlas needs a second ×. Leftover dispatcher code is ignored.
        if (worldMapOpen(controller)) return true
        repeat(3) {
            playPadSteps(FastTravelNavigator.dismissMenu())
        }
        delay(350)
        playPadSteps(FastTravelNavigator.pressStart())
        val prefs = getPreferences(MODE_PRIVATE)
        val harmonyTag = RomVerifier.harmonyReleaseTag(prefs.getString(PREF_ROM_SHA1, null))
        // Harmony 2.6 can load the report bank before the first Start menu
        // accepts input. Give its cold load time before sending the tab keys.
        val deferredStart = harmonyTag in setOf("harmony-beta2.6", "harmony-beta2.7")
        delay(if (deferredStart) 2_500 else 800)
        playPadSteps(FastTravelNavigator.stepsToMapFromUnknown())
        if (waitUntil(2500) { worldMapOpen(controller) }) {
            Log.i(TRAVEL_TAG, "world map after first cross ${travelRam(controller)}")
            return true
        }
        playPadSteps(FastTravelNavigator.enterWorldMap())
        val opened = waitUntil(3500) { worldMapOpen(controller) }
        Log.i(TRAVEL_TAG, "world map after second cross opened=$opened ${travelRam(controller)}")
        return opened
    }

    private fun worldMapOpen(controller: GameMemoryController): Boolean {
        val ram = controller.readAreaMap()
        return FastTravelNavigator.isWorldMapOpen(ram.first, ram.second)
    }

    private fun warpSelected(controller: GameMemoryController, areaId: Int): Boolean {
        val ram = controller.readAreaMap()
        if (ram.first == areaId || ram.second == areaId) return true
        return FastTravelCatalog.iconId(ram.first, ram.second) == areaId
    }

    private fun arrivedAt(controller: GameMemoryController, areaId: Int): Boolean {
        val ram = controller.readAreaMap()
        return FastTravelNavigator.hasArrived(ram.first, ram.second, areaId)
    }

    private fun travelRam(controller: GameMemoryController): String {
        val ram = controller.readAreaMap()
        return "area=0x${ram.first.toString(16)} map=0x${ram.second.toString(16)} dispatcher=${controller.hasFlaweDispatcher()}"
    }

    private fun menuIsOpen(): Boolean {
        if (memoryController?.isFieldMenuVisible() == true) return true
        val overlay = memoryController?.readOverlaySignature() ?: 0L
        val ram = memoryController?.readAreaMap() ?: return false
        return FastTravelNavigator.isStatusMenu(overlay, ram.first, ram.second)
    }

    private suspend fun waitUntil(timeoutMs: Long, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            delay(40)
        }
        return condition()
    }

    private suspend fun playPadSteps(steps: List<PadStep>) {
        val view = retroView ?: return
        steps.forEach { step ->
            val keyCode = retroPadKeyCode(step.button)
            view.sendKeyEvent(KeyEvent.ACTION_DOWN, keyCode, 0)
            try {
                delay(step.holdMs)
            } finally {
                view.sendKeyEvent(KeyEvent.ACTION_UP, keyCode, 0)
            }
            delay(step.afterMs)
        }
    }

    private fun retroPadKeyCode(button: RetroPadButton): Int = when (button) {
        RetroPadButton.START -> KeyEvent.KEYCODE_BUTTON_START
        RetroPadButton.L1 -> KeyEvent.KEYCODE_BUTTON_L1
        RetroPadButton.R1 -> KeyEvent.KEYCODE_BUTTON_R1
        RetroPadButton.CROSS -> KeyEvent.KEYCODE_BUTTON_B
        RetroPadButton.TRIANGLE -> KeyEvent.KEYCODE_BUTTON_X
        RetroPadButton.SQUARE -> KeyEvent.KEYCODE_BUTTON_Y
        RetroPadButton.DPAD_UP -> KeyEvent.KEYCODE_DPAD_UP
        RetroPadButton.DPAD_DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
        RetroPadButton.DPAD_LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
        RetroPadButton.DPAD_RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
    }

    private fun movePartyMember(fromIndex: Int, toIndex: Int) {
        val snapshot = repository.snapshot.value
        if (!snapshot.canReorderParty) {
            toast(
                "El orden del equipo solo se cambia fuera de batalla o eventos",
                "Party order can only be changed outside battle or events"
            )
            return
        }
        val party = snapshot.party.map { it.profileId }.toMutableList()
        if (fromIndex !in party.indices || toIndex !in party.indices) return
        val moved = party.removeAt(fromIndex)
        party.add(toIndex, moved)
        val controller = memoryController
        if (controller == null) {
            toast("Reordenar requiere una partida en emulación", "Reordering needs an emulated game session")
            return
        }
        runCatching { controller.reorderParty(party, snapshot.supportsHarmony) }
            .onSuccess { toast("Orden de salida actualizado", "Battle order updated", Toast.LENGTH_SHORT) }
            .onFailure { toast("No se pudo reordenar: ${it.message}", "Could not reorder: ${it.message}") }
    }

    /** Keeps only the save-file play counter on wall-clock time while emulation runs at 2×. */
    private fun synchronizePlayClock(snapshot: GameSnapshot) {
        if (!fastForward || !snapshot.gameStarted || snapshot.playTimeSeconds !in 1..0xFFFF_FFFFL) {
            resetPlayClockAnchor()
            return
        }
        val now = SystemClock.elapsedRealtime()
        val anchor = playClockAnchorSeconds
        if (anchor == null || snapshot.playTimeSeconds < anchor) {
            playClockAnchorSeconds = snapshot.playTimeSeconds
            playClockAnchorElapsedMs = now
            lastPlayClockWriteMs = now
            return
        }
        val expected = anchor + (now - playClockAnchorElapsedMs) / 1_000L
        // A large forward discontinuity means the game loaded another slot; adopt its counter.
        if (snapshot.playTimeSeconds > expected + 30L) {
            playClockAnchorSeconds = snapshot.playTimeSeconds
            playClockAnchorElapsedMs = now
            lastPlayClockWriteMs = now
            return
        }
        if (snapshot.playTimeSeconds > expected + 1L && now - lastPlayClockWriteMs >= 750L) {
            memoryController?.let { controller ->
                runCatching { controller.writePlayTimeSeconds(expected) }
                    .onFailure { Log.d("DW2003PlayClock", "No se pudo compensar el reloj", it) }
            }
            lastPlayClockWriteMs = now
        }
    }

    private fun resetPlayClockAnchor() {
        playClockAnchorSeconds = null
        playClockAnchorElapsedMs = 0L
        lastPlayClockWriteMs = 0L
    }

    private fun toggleCheat(id: String, enabled: Boolean) {
        if (!modsEnabled) return
        if (enabled) enabledCheats += id else enabledCheats -= id
        persistEnabledCheats()
        applyEnabledCheats()
        syncDashboardExtras()
    }

    private fun persistEnabledCheats() {
        getPreferences(MODE_PRIVATE).edit()
            .putString(PREF_ENABLED_CHEATS, enabledCheats.joinToString(","))
            .apply()
    }

    private fun applyEnabledCheats() {
        val controller = memoryController ?: return
        val selected = enabledCheats.mapNotNull { id -> CheatCatalog.byId(id) ?: customCheats.byId(id) }
        runCatching { controller.applyCheats(selected) }
            .onFailure { toast("No se pudieron aplicar los mods: ${it.message}", "Could not apply mods: ${it.message}") }
    }

    private fun showAddCustomCheat() {
        val language = resolvedLanguage()
        val name = EditText(this).apply {
            hint = CompanionUiText.pick(language, "Nombre del mod", "Mod name")
        }
        val code = EditText(this).apply {
            hint = "800XXXXX YYYY"
            minLines = 2
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 0)
            addView(name)
            addView(code)
        }
        AlertDialog.Builder(this)
            .setTitle(CompanionUiText.pick(language, "Añadir mod personalizado", "Add custom mod"))
            .setView(body)
            .setPositiveButton(CompanionUiText.pick(language, "Guardar", "Save")) { _, _ ->
                val spec = customCheats.add(name.text.toString(), code.text.toString())
                crashLog.note("add-custom-cheat")
                if (spec == null) {
                    toast(
                        "El código debe ser pares PAL 800XXXXX YYYY",
                        "The code must be PAL 800XXXXX YYYY pairs"
                    )
                    return@setPositiveButton
                }
                syncDashboardExtras()
                toast("Mod añadido", "Mod added", Toast.LENGTH_SHORT)
            }
            .setNegativeButton(CompanionUiText.pick(language, "Cancelar", "Cancel"), null)
            .show()
    }

    private fun removeCustomCheat(id: String) {
        crashLog.note("remove-custom-cheat id=$id")
        enabledCheats -= id
        customCheats.remove(id)
        persistEnabledCheats()
        applyEnabledCheats()
        syncDashboardExtras()
        toast("Mod personalizado eliminado", "Custom mod removed", Toast.LENGTH_SHORT)
    }

    private fun installedVersionName(): String =
        packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()

    private fun checkHarmony(manual: Boolean) {
        if (isFinishing || isDestroyed || harmonyJob?.isActive == true) return
        val prefs = getPreferences(MODE_PRIVATE)
        val installedFile = prefs.getString("harmony_file", null)?.let(::File)?.takeIf { it.isFile }
        val managedTag = installedFile?.let { prefs.getString("harmony_tag", null) }
        val hasActiveRom = prefs.contains(PREF_ROM_URI)
        val activeTag = if (hasActiveRom) RomVerifier.harmonyReleaseTag(prefs.getString(PREF_ROM_SHA1, null)) else null
        val installedTag = if (activeTag != null && (managedTag == null || HarmonyInstaller.isNewer(activeTag, managedTag))) {
            activeTag
        } else managedTag
        val isPlayingHarmony = hasActiveRom && storedRomVariant() == RomVerifier.Variant.HARMONY
        if (!manual && installedTag == null && !isPlayingHarmony) return

        val language = resolvedLanguage()
        fun label(es: String, en: String) = CompanionUiText.pick(language, es, en)
        harmonyJob = lifecycleScope.launch {
            val release = try {
                withContext(Dispatchers.IO) { harmonyInstaller.latest(language == CompanionLanguage.SPANISH) }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                latestHarmonyReleaseTag = null
                refreshHomeUpdateStatus()
                if (manual) toast("No se pudo consultar Harmony: ${error.message}", "Could not check Harmony: ${error.message}")
                return@launch
            }
            latestHarmonyReleaseTag = release.tag
            refreshHomeUpdateStatus()
            val current = installedTag != null && !HarmonyInstaller.isNewer(release.tag, installedTag)
            if (!manual && (current || prefs.getString(PREF_HARMONY_DISMISSED_UPDATE, null) == release.tag)) return@launch
            val notes = withContext(Dispatchers.IO) { harmonyInstaller.notes(release) }
            if (isFinishing || isDestroyed) return@launch
            val versionDetails = buildList {
                if (installedTag != null) {
                    add(label("Instalada", "Installed") + " · " + installedTag.removePrefix("harmony-"))
                }
                add(label("En GitHub", "On GitHub") + " · " + release.tag.removePrefix("harmony-"))
                add(if (current) label("Harmony está al día.", "Harmony is up to date.") else
                    label("Selecciona tu BIN original de DW2003 PAL. Se guardará una copia con el parche aplicado.",
                        "Select your original PAL DW2003 BIN. A patched copy will be saved."))
            }.joinToString("\n")
            val dialog = AlertDialog.Builder(this@MainActivity)
                .setTitle(when {
                    current -> "Harmony"
                    installedTag != null -> label("Actualización de Harmony disponible", "Harmony update available")
                    else -> label("Versión pública de Harmony disponible", "Public Harmony release available")
                })
                .setMessage(versionDetails + "\n\n" + label("NOVEDADES", "WHAT'S NEW") + "\n\n" +
                    notes.ifBlank { label("Esta versión no incluye notas de cambios.", "No release notes were provided for this version.") })
                .setNegativeButton(if (manual) label("Cerrar", "Close") else label("Después", "Later")) { _, _ ->
                    if (!manual) prefs.edit().putString(PREF_HARMONY_DISMISSED_UPDATE, release.tag).apply()
                }
            if (current && installedFile != null && managedTag == installedTag) {
                dialog.setPositiveButton(label("Jugar Harmony", "Play Harmony")) { _, _ ->
                    rememberAndRestart(Uri.fromFile(installedFile),
                        RomVerifier.Result(RomVerifier.Variant.HARMONY, prefs.getString("harmony_sha1", "").orEmpty()))
                }
            } else if (!current) {
                dialog.setPositiveButton(label("Descargar e instalar", "Download and install")) { _, _ ->
                    val previousSource = prefs.getString("harmony_base", null)?.let(Uri::parse)
                    if (previousSource != null) {
                        AlertDialog.Builder(this@MainActivity)
                            .setTitle(label("BIN original de Harmony", "Harmony source BIN"))
                            .setPositiveButton(label("Usar BIN guardado", "Use saved BIN")) { _, _ ->
                                installHarmony(release, previousSource)
                            }
                            .setNeutralButton(label("Elegir BIN", "Select BIN")) { _, _ -> selectHarmonyBase(release) }
                            .setNegativeButton(label("Cancelar", "Cancel"), null).show()
                    } else selectHarmonyBase(release)
                }
            }
            dialog.show()
        }
    }

    private fun selectHarmonyBase(release: HarmonyInstaller.Release) {
        pendingHarmony = release
        openHarmonyBase.launch(arrayOf("application/octet-stream", "*/*"))
    }

    private fun installHarmony(release: HarmonyInstaller.Release, source: Uri) {
        if (harmonyJob?.isActive == true) return
        runCatching { contentResolver.takePersistableUriPermission(source, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val spanish = resolvedLanguage() == CompanionLanguage.SPANISH
        val stages = if (spanish) listOf("Descargando parche", "Verificando BIN original", "Aplicando parche", "Verificando Harmony")
            else listOf("Downloading patch", "Verifying original BIN", "Applying patch", "Verifying Harmony")
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        val status = TextView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = (24 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding, padding, padding)
            addView(status)
            addView(bar, LinearLayout.LayoutParams(-1, -2))
        }
        val dialog = AlertDialog.Builder(this).setTitle("Harmony · ${release.tag}")
            .setView(content).setCancelable(false).setNegativeButton(if (spanish) "Cancelar" else "Cancel", null).create()
        dialog.show()
        status.text = stages.first()
        harmonyJob = lifecycleScope.launch {
            try {
                val installed = withContext(Dispatchers.IO) {
                    val work = coroutineContext
                    var lastStage = -1
                    var lastPercent = -1
                    harmonyInstaller.install(release, { requireNotNull(contentResolver.openInputStream(source)) }) { stage, percent ->
                        work.ensureActive()
                        if (stage != lastStage || percent != lastPercent) {
                            lastStage = stage
                            lastPercent = percent
                            runOnUiThread {
                                status.text = "${stages[stage]} · $percent%"
                                bar.progress = percent
                            }
                        }
                    }
                }
                getPreferences(MODE_PRIVATE).edit().putString("harmony_tag", release.tag)
                    .putString("harmony_file", installed.file.absolutePath).putString("harmony_sha1", installed.sha1)
                    .putString("harmony_base", source.toString()).apply()
                dialog.dismiss()
                rememberAndRestart(Uri.fromFile(installed.file), RomVerifier.Result(RomVerifier.Variant.HARMONY, installed.sha1))
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                toast("No se pudo instalar Harmony: ${error.message}", "Could not install Harmony: ${error.message}", Toast.LENGTH_LONG)
            } finally {
                dialog.dismiss()
            }
        }
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener { harmonyJob?.cancel() }
    }

    private fun checkForAppUpdate(manual: Boolean, afterCheck: (() -> Unit)? = null) {
        lifecycleScope.launch {
            val installed = installedVersionName()
            val status = withContext(Dispatchers.IO) {
                runCatching { updateChecker.check(installed) }.getOrElse { error ->
                    AppUpdateStatus.Unavailable(error.message ?: error.javaClass.simpleName)
                }
            }
            if (isFinishing || isDestroyed) return@launch
            appVersionCurrent = status is AppUpdateStatus.Current
            refreshHomeUpdateStatus()
            when (status) {
                is AppUpdateStatus.Available -> {
                    val release = status.release
                    var updatingApp = false
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle(CompanionUiText.pick(resolvedLanguage(), "Actualización disponible", "Update available"))
                        .setMessage(
                            CompanionUiText.pick(
                                resolvedLanguage(),
                                "Hay ${release.tag} en GitHub. Esta instalación es $installed. ¿Descargar e instalar el APK?",
                                "${release.tag} is on GitHub. This install is $installed. Download and install the APK?"
                            ) + "\n\n" + CompanionUiText.pick(resolvedLanguage(), "NOVEDADES", "WHAT'S NEW") +
                                "\n\n" + release.changelog.ifBlank {
                                    CompanionUiText.pick(resolvedLanguage(),
                                        "Esta versión no incluye notas de cambios.",
                                        "No release notes were provided for this version.")
                                }
                        )
                        .setPositiveButton(CompanionUiText.pick(resolvedLanguage(), "Actualizar", "Update")) { _, _ ->
                            updatingApp = true
                            downloadAndInstall(release)
                        }
                        .setNegativeButton(CompanionUiText.pick(resolvedLanguage(), "Después", "Later"), null)
                        .setOnDismissListener { if (!updatingApp) afterCheck?.invoke() }
                        .show()
                    return@launch
                }
                is AppUpdateStatus.Current -> {
                    if (manual) {
                        toast(
                            "Ya tienes la última versión ($installed; GitHub ${status.remoteTag})",
                            "You already have the latest version ($installed; GitHub ${status.remoteTag})"
                        )
                    }
                }
                is AppUpdateStatus.Unavailable -> {
                    crashLog.note("app-update-check-failed ${status.reason}")
                    if (manual) {
                        toast(
                            "No se pudo consultar GitHub: ${status.reason}",
                            "Could not reach GitHub: ${status.reason}"
                        )
                    }
                }
            }
            afterCheck?.invoke()
        }
    }

    private fun downloadAndInstall(release: AppRelease) {
        lifecycleScope.launch {
            crashLog.note("app-update ${release.tag}")
            toast("Descargando ${release.tag}…", "Downloading ${release.tag}…")
            val file = File(cacheDir, "DW2003-update.apk")
            val downloaded = withContext(Dispatchers.IO) {
                runCatching {
                    URL(release.apkUrl).openStream().use { input ->
                        file.outputStream().use { input.copyTo(it) }
                    }
                    file.takeIf { it.length() > 0 }
                }.getOrElse { error ->
                    toast("No se pudo descargar: ${error.message}", "Download failed: ${error.message}")
                    null
                }
            }
            if (downloaded == null || isFinishing || isDestroyed) return@launch
            if (!packageManager.canRequestPackageInstalls()) {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:$packageName")
                    )
                )
                toast(
                    "Activa instalar apps desconocidas y pulsa Buscar actualización otra vez.",
                    "Allow unknown apps, then tap Check for update again."
                )
                return@launch
            }
            val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.files", downloaded)
            startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        }
    }

    private fun showProblemReport() {
        val language = resolvedLanguage()
        fun label(es: String, en: String) = CompanionUiText.pick(language, es, en)
        val snapshot = repository.snapshot.value
        val prefs = getPreferences(MODE_PRIVATE)
        val harmony = RomVerifier.harmonyReleaseTag(prefs.getString(PREF_ROM_SHA1, null))
        val diagnostics = buildString {
            appendLine("DS Companion ${installedVersionName()}")
            appendLine("${android.os.Build.MODEL} · Android ${android.os.Build.VERSION.RELEASE}")
            appendLine("ROM: ${harmony ?: storedRomVariant().label}")
            if (retroView != null) {
                appendLine("Map: 0x${snapshot.publicMapId.toString(16)}")
            }
            append(label("Pantalla secundaria", "Secondary display"))
            append(": ")
            append(if (presentation?.isShowing == true) label("visible", "visible") else label("oculta", "hidden"))
        }
        val input = EditText(this).apply {
            hint = label("Describe qué pasó y cómo reproducirlo", "Describe what happened and how to reproduce it")
            minLines = 3
            maxLines = 7
            filters = arrayOf(android.text.InputFilter.LengthFilter(1500))
        }
        val companionTarget = android.widget.RadioButton(this).apply {
            id = View.generateViewId()
            text = "DS Companion"
        }
        val harmonyTarget = android.widget.RadioButton(this).apply {
            id = View.generateViewId()
            text = label("Mod Harmony", "Harmony mod")
        }
        val targets = android.widget.RadioGroup(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(companionTarget)
            addView(harmonyTarget)
            check(companionTarget.id)
        }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = (20 * resources.displayMetrics.density).toInt()
            setPadding(padding, 0, padding, 0)
            addView(targets)
            addView(input)
            addView(TextView(context).apply { text = diagnostics })
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(label("Reportar problema", "Report a problem"))
            .setMessage(label(
                "Revisa los datos que se incluirán. GitHub abrirá un borrador de issue público para que lo revises y decidas si enviarlo.",
                "Review the details below. GitHub opens a public issue draft for you to review and submit."
            ))
            .setView(form)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(label("Abrir en GitHub", "Open in GitHub"), null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val description = input.text.toString().trim()
                if (description.isEmpty()) {
                    input.error = label("Describe el problema", "Describe the problem")
                    return@setOnClickListener
                }
                val forHarmony = targets.checkedRadioButtonId == harmonyTarget.id
                val repo = if (forHarmony) "dw2003-qol-patch" else "DW3-DS-Android"
                val product = if (forHarmony) "Harmony" else "DS Companion ${installedVersionName()}"
                val uri = Uri.parse("https://github.com/rsigristc/$repo/issues/new").buildUpon()
                    .appendQueryParameter("title", "$product · " +
                        description.lineSequence().first().take(72))
                    .appendQueryParameter("body", "$description\n\n---\n$diagnostics")
                    .build()
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                    dialog.dismiss()
                } catch (_: android.content.ActivityNotFoundException) {
                    toast("No hay un navegador disponible", "No browser is available")
                }
            }
        }
        dialog.show()
    }

    private fun showCrashLog() {
        val language = resolvedLanguage()
        val text = crashLog.read().orEmpty().ifBlank {
            CompanionUiText.pick(language, "Todavía no hay un crash registrado.", "No crash has been recorded yet.")
        }
        val view = ScrollView(this).apply {
            addView(TextView(this@MainActivity).apply {
                this.text = text
                setPadding(36, 24, 36, 24)
                textSize = 12f
                setTextIsSelectable(true)
            })
        }
        AlertDialog.Builder(this)
            .setTitle(CompanionUiText.pick(language, "Último crash", "Last crash"))
            .setView(view)
            .setPositiveButton(CompanionUiText.pick(language, "Cerrar", "Close"), null)
            .setNeutralButton(CompanionUiText.pick(language, "Borrar", "Clear")) { _, _ ->
                crashLog.clear()
                refreshSettingsPage()
            }
            .setNegativeButton(CompanionUiText.pick(language, "Compartir", "Share")) { _, _ ->
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "DW2003 Dual Screen crash")
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                startActivity(Intent.createChooser(send, "Crash log"))
            }
            .show()
    }

    private fun toggleGameHud() {
        val next = !gameHudVisible()
        setGameHud(next)
        refreshSettingsPage()
        toast(
            if (next) "HUD del juego visible" else "HUD del juego oculto",
            if (next) "Game HUD visible" else "Game HUD hidden",
            Toast.LENGTH_SHORT
        )
    }

    private fun setGameHud(visible: Boolean) {
        getPreferences(MODE_PRIVATE).edit().putBoolean(PREF_GAME_HUD, visible).apply()
        syncDashboardExtras()
    }

    private fun setFillGameScreen(fill: Boolean) {
        getPreferences(MODE_PRIVATE).edit().putBoolean(PREF_FILL_GAME_SCREEN, fill).apply()
        retroView?.setFillGameViewport(fill)
    }

    private fun showGameFormatMenu() {
        val language = resolvedLanguage()
        fun tr(es: String, en: String) = CompanionUiText.pick(language, es, en)
        AlertDialog.Builder(this)
            .setTitle(tr("Formato de imagen", "Screen format"))
            .setSingleChoiceItems(arrayOf(tr("Original", "Original"), tr("Rellenar (estirar)", "Fill (stretch)")),
                if (fillGameScreen()) 1 else 0) { dialog, choice ->
                setFillGameScreen(choice == 1)
                dialog.dismiss()
                refreshSettingsPage()
            }
            .setNegativeButton(tr("Cancelar", "Cancel"), null)
            .show()
    }

    private fun showImageOptionsMenu() {
        val language = resolvedLanguage()
        val labels = arrayOf(
            CompanionUiText.pick(language, "AA+ (2D+3D)", "AA+ (2D+3D)"),
            CompanionUiText.pick(language, "2× 3D (solo batalla)", "3D 2× (battle only)"),
            CompanionUiText.pick(language, "Ninguno", "None")
        )
        val selected = when {
            battleScale != BattleScale.OFF -> 1
            videoFilter == VideoFilter.SHARP -> 2
            else -> 0
        }
        val fit = android.widget.Switch(this).apply {
            text = CompanionUiText.pick(language, "Llenar pantalla (estirar)", "Fill screen (stretch)")
            isChecked = fillGameScreen()
            val margin = (24 * resources.displayMetrics.density).toInt()
            setPadding(margin, margin / 2, margin, margin / 2)
            setOnCheckedChangeListener { _, fill ->
                setFillGameScreen(fill)
            }
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(CompanionUiText.pick(language, "Imagen", "Image"))
            .setSingleChoiceItems(labels, selected) { _, which ->
                when (which) {
                    1 -> {
                        battleScale = BattleScale.BATTLE_2X
                        videoFilter = VideoFilter.SHARP
                    }
                    2 -> {
                        battleScale = BattleScale.OFF
                        videoFilter = VideoFilter.SHARP
                    }
                    else -> {
                        battleScale = BattleScale.OFF
                        videoFilter = VideoFilter.ANTIALIAS_PLUS
                    }
                }
                lastEnhancementEnabled = null
                lastAppliedShader = null
                getPreferences(MODE_PRIVATE).edit()
                    .putString(PREF_BATTLE_SCALE, battleScale.name)
                    .putString(PREF_VIDEO_FILTER, videoFilter.name)
                    .apply()
                applyImageForMode(repository.snapshot.value.mode)
                syncDashboardExtras()
            }
            .setView(fit)
            .setPositiveButton(CompanionUiText.pick(language, "Cerrar", "Close")) { _, _ ->
                refreshSettingsPage()
            }
            .create()
        dialog.show()
        dialog.window?.let { window ->
            val params = window.attributes
            params.dimAmount = 0f
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND.inv()
            window.attributes = params
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(0f)
        }
    }

    private fun fillGameScreen(): Boolean =
        getPreferences(MODE_PRIVATE).getBoolean(PREF_FILL_GAME_SCREEN, false)

    private fun showPerformanceMenu() {
        val options = PerformanceMode.entries
        val language = resolvedLanguage()
        AlertDialog.Builder(this)
            .setTitle(CompanionUiText.pick(language, "Rendimiento", "Performance"))
            .setSingleChoiceItems(
                options.map { CompanionUiText.performanceMode(language, it) }.toTypedArray(),
                options.indexOf(performanceMode)
            ) { dialog, index ->
                performanceMode = options[index]
                getPreferences(MODE_PRIVATE).edit()
                    .putString(PREF_PERFORMANCE, performanceMode.name)
                    .apply()
                retroView?.updateVariables(*enhancementVariables(battleScale.enhancementEnabled(repository.snapshot.value.mode)))
                dialog.dismiss()
                refreshSettingsPage()
                toast(
                    if (useLowEndPerformance()) {
                        "Rendimiento automático: más fluido en este móvil. Reinicia el BIN para aplicar dithering y frameskip."
                    } else {
                        "Rendimiento en calidad. Reinicia el BIN si cambiaste desde automático."
                    },
                    if (useLowEndPerformance()) {
                        "Automatic performance: smoother on this phone. Reboot the BIN to apply dithering and frameskip."
                    } else {
                        "Quality performance. Reboot the BIN if you switched from automatic."
                    }
                )
            }
            .setNegativeButton(CompanionUiText.pick(language, "Cancelar", "Cancel"), null)
            .show()
    }

    private fun showIdleModeMenu() {
        val options = CompanionIdleMode.entries
        val language = resolvedLanguage()
        AlertDialog.Builder(this)
            .setTitle(CompanionUiText.pick(language, "Protección OLED", "OLED protection"))
            .setSingleChoiceItems(
                options.map { CompanionUiText.idleMode(language, it) }.toTypedArray(),
                options.indexOf(idleMode)
            ) { dialog, index ->
                idleMode = options[index]
                getPreferences(MODE_PRIVATE).edit()
                    .putString(PREF_IDLE_MODE, idleMode.name)
                    .apply()
                syncDashboardExtras()
                dialog.dismiss()
                refreshSettingsPage()
            }
            .setNegativeButton(CompanionUiText.pick(language, "Cancelar", "Cancel"), null)
            .show()
    }

    private fun showIdleDelayMenu() {
        val options = CompanionIdleDelay.entries
        val language = resolvedLanguage()
        AlertDialog.Builder(this)
            .setTitle(CompanionUiText.pick(language, "Espera OLED", "OLED delay"))
            .setSingleChoiceItems(
                options.map { CompanionUiText.idleDelay(language, it) }.toTypedArray(),
                options.indexOf(idleDelay)
            ) { dialog, index ->
                idleDelay = options[index]
                getPreferences(MODE_PRIVATE).edit()
                    .putString(PREF_IDLE_DELAY, idleDelay.name)
                    .apply()
                syncDashboardExtras()
                dialog.dismiss()
                refreshSettingsPage()
            }
            .setNegativeButton(CompanionUiText.pick(language, "Cancelar", "Cancel"), null)
            .show()
    }

    private fun toggleVirtualControls() {
        val next = !virtualControlsVisible()
        getPreferences(MODE_PRIVATE).edit().putBoolean(PREF_VIRTUAL_GAMEPAD, next).apply()
        virtualController?.gamepadVisible = next && !remoteCompanionConnected
        localDashboard?.controlsVisible = next
        presentation?.setControlsVisible(next)
        toast(
            if (next) "Controles virtuales visibles" else "Controles virtuales ocultos",
            if (next) "Virtual controls visible" else "Virtual controls hidden",
            Toast.LENGTH_SHORT
        )
    }

    private fun useLowEndPerformance(): Boolean =
        performanceMode == PerformanceMode.AUTO && DevicePerformance.isLowEnd(this)

    private fun memoryCardAccelerationVariable(enabled: Boolean) =
        Variable("dw2003_accelerate_memory_card", if (enabled) "enabled" else "disabled")

    private fun enhancementVariables(enabled: Boolean): Array<Variable> = arrayOf(
        Variable("pcsx_rearmed_neon_enhancement_enable", if (enabled) "enabled" else "disabled"),
        Variable("pcsx_rearmed_neon_enhancement_tex_adj_v2", if (enabled) "enabled" else "disabled"),
        Variable("pcsx_rearmed_gpu_thread_rendering", if (enabled) "enabled" else "disabled"),
        Variable("pcsx_rearmed_frameskip_type", if (useLowEndPerformance()) "auto" else "disabled")
    )

    companion object {
        private const val TRAVEL_TAG = "DW2003Travel"
        private const val PREF_ROM_URI = "rom_uri"
        private const val PREF_ROM_NAME = "rom_name"
        private const val PREF_ROM_VARIANT = "rom_variant"
        private const val PREF_ROM_SHA1 = "rom_sha1"
        private const val PREF_HARMONY_DISMISSED_UPDATE = "harmony_dismissed_update"
        private const val PREF_MUTED = "muted"
        private const val PREF_VIRTUAL_GAMEPAD = "virtual_gamepad"
        private const val PREF_MODS_ENABLED = "mods_enabled"
        private const val PREF_RAM_PROBE = "ram_probe"
        private const val PREF_ENABLED_CHEATS = "enabled_cheats"
        private const val PREF_VISITED_MAPS = "visited_maps_v2"
        private const val PREF_VISITED_MAPS_LEGACY = "visited_maps"
        private const val PREF_VISITED_MAPS_MERGED = "visited_maps_merged_v1"
        private const val PREF_PANE_ARRANGEMENT = "pane_arrangement"
        private const val PREF_LANGUAGE = "companion_language"
        private const val PREF_GAME_HUD = "game_hud"
        private const val PREF_ACCELERATE_MEMORY_CARD = "accelerate_memory_card"
        private const val PREF_BATTLE_SCALE = "battle_scale"
        private const val PREF_VIDEO_FILTER = "video_filter"
        private const val PREF_FILL_GAME_SCREEN = "fill_game_screen"
        private const val PREF_PERFORMANCE = "performance_mode"
        private const val PREF_IDLE_MODE = "companion_idle_mode"
        private const val PREF_IDLE_DELAY = "companion_idle_delay"
        private const val PREF_REMOTE_PAIRING_CODE = "remote_pairing_code"
        // RETRO_DEVICE_SUBCLASS(RETRO_DEVICE_ANALOG, 1) — DualShock
        private const val RETRO_DEVICE_PSE_DUALSHOCK = (2 shl 8) or 5
        private val GAME_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y,
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_R2,
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR
        )
    }
}
