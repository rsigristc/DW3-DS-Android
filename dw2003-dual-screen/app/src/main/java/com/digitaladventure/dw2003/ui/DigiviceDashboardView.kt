package com.digitaladventure.dw2003.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import com.digitaladventure.dw2003.data.HarmonyCatalog
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.random.Random
import com.digitaladventure.dw2003.R
import com.digitaladventure.dw2003.data.AreaCatalog
import com.digitaladventure.dw2003.data.CheatCatalog
import com.digitaladventure.dw2003.data.CheatSpec
import com.digitaladventure.dw2003.data.CompanionLanguage
import com.digitaladventure.dw2003.data.FastTravelCatalog
import com.digitaladventure.dw2003.data.LocationResolver
import com.digitaladventure.dw2003.data.OverlaySignatures
import com.digitaladventure.dw2003.data.RadarPosition
import com.digitaladventure.dw2003.data.MapRegionCatalog
import com.digitaladventure.dw2003.data.ServerRegion
import com.digitaladventure.dw2003.data.SectorRegion
import com.digitaladventure.dw2003.data.WalkthroughCatalog
import com.digitaladventure.dw2003.model.BattleEnemy
import com.digitaladventure.dw2003.model.DigimonState
import com.digitaladventure.dw2003.model.GameMode
import com.digitaladventure.dw2003.model.GameSnapshot
import com.digitaladventure.dw2003.model.OverlayScene
import java.text.NumberFormat
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

@SuppressLint("ViewConstructor")
class DigiviceDashboardView(
    context: Context,
    private val actions: DashboardActions
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dashboardOutline = Path()
    private val dashboardBackground = CompanionHomeView.HomeDecoration(CompanionHomeView.Decoration.BACKGROUND)
    private val hitTargets = mutableListOf<Pair<RectF, () -> Unit>>()
    private var snapshot = GameSnapshot.waiting()
    private val dashboardPreferences = context.getSharedPreferences("dw2003_dashboard", Context.MODE_PRIVATE)
    private var selectedMode = dashboardPreferences.getString("selected_mode", null)
        ?.let { stored -> GameMode.entries.firstOrNull { it.name == stored } }
        ?: GameMode.EXPLORATION
    private var selectedPartyIndex = 0
    private var routeMember: Int? = null
    private var routeForm: Int? = null
    private var expandedRouteSection: RouteSection? = null
    private var routeDetailViewport: RectF? = null
    private var routeDetailScroll = 0f
    private var routeDetailScrollMax = 0f
    private var draggingRouteDetail = false
    private var dashboardDetail: Pair<String, String>? = null
    private var dashboardDetailReturnScroll = 0f
    private val routesCatalogs by lazy { HarmonyCatalog.loadAll(context.assets).associateBy { it.revision } }
    private var travelMenuOpen = false
    private var pageScroll = 0f
    private var pageScrollMax = 0f
    private var pageScrollKey = ""
    private var pageViewport: RectF? = null
    private var battleTeamScroll = 0f
    private var battleTeamScrollMax = 0f
    private var battleEnemyScroll = 0f
    private var battleEnemyScrollMax = 0f
    private var battleTeamViewport: RectF? = null
    private var battleEnemyViewport: RectF? = null
    private var activeBattleScroll = 0
    private var localHitViewport: RectF? = null
    private var localHitOffset = 0f
    private var gestureDragging = false
    private var gestureStartY = 0f
    private var lastTouchY = 0f
    private var selectedTab = dashboardPreferences.getString("selected_tab", null)
        ?: GameMode.EXPLORATION.name
    var controlsVisible: Boolean = true
        set(value) { if (field == value) return; field = value; invalidate() }
    var gameHudVisible: Boolean = false
        set(value) { if (field == value) return; field = value; invalidate() }
    var quickFastForward: Boolean = false
        set(value) { if (field == value) return; field = value; invalidate() }
    var quickMuted: Boolean = false
        set(value) { if (field == value) return; field = value; invalidate() }
    var quickStateAvailable: Boolean = false
        set(value) { if (field == value) return; field = value; invalidate() }
    var battleScale: BattleScale = BattleScale.ALWAYS_2X
        set(value) { if (field == value) return; field = value; invalidate() }
    var videoFilter: VideoFilter = VideoFilter.ANTIALIAS_PLUS
        set(value) { if (field == value) return; field = value; invalidate() }
    var idleMode: CompanionIdleMode = CompanionIdleMode.OFF
        set(value) {
            if (field == value) return
            field = value
            noteCompanionActivity()
            invalidate()
        }
    var idleDelay: CompanionIdleDelay = CompanionIdleDelay.S30
        set(value) {
            if (field == value) return
            field = value
            noteCompanionActivity()
            invalidate()
        }
    private val idleHandler = Handler(Looper.getMainLooper())
    private val idleTicker = object : Runnable {
        override fun run() {
            refreshIdleGuard()
            if (isAttachedToWindow && idleMode != CompanionIdleMode.OFF) {
                idleHandler.postDelayed(this, 250L)
            }
        }
    }
    private var lastActivityAt = SystemClock.elapsedRealtime()
    private var dimmed = false
    private var shiftUntil = 0L
    var ramProbeEnabled: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (!value && selectedTab == TAB_RAM) {
                selectedTab = GameMode.EXPLORATION.name
                selectedMode = GameMode.EXPLORATION
                pageScroll = 0f
                pageScrollKey = selectedTab
            }
            invalidate()
        }
    var modsEnabled: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (!value && selectedTab == TAB_MODS) {
                selectedTab = GameMode.EXPLORATION.name
                selectedMode = GameMode.EXPLORATION
                pageScroll = 0f
                pageScrollKey = selectedTab
            }
            invalidate()
        }
    private var battlePane = dashboardPreferences.getString("battle_pane", PANE_TEAM) ?: PANE_TEAM
    private var expandedEnemy: Int? = null
    private var allyResistancesExpanded = false
    var enabledCheats: Set<String> = emptySet()
        set(value) { if (field == value) return; field = value.toSet(); invalidate() }
    var customCheats: List<CheatSpec> = emptyList()
        set(value) { if (field == value) return; field = value; invalidate() }
    var visitedMaps: Set<Int> = emptySet()
        set(value) { if (field == value) return; field = value.toSet(); invalidate() }
    var language: CompanionLanguage = CompanionLanguage.SPANISH
        set(value) {
            if (field == value) return
            field = value
            contentDescription = tr(
                "Panel complementario de Digimon World 2003",
                "Digimon World 2003 companion panel"
            )
            invalidate()
        }
    private val tamerIdle: Bitmap by lazy { transparentSprite(R.drawable.tamer_idle) }
    private val tamerFishing: Bitmap by lazy { transparentSprite(R.drawable.tamer_fishing) }
    var ivySprite: Bitmap? = null
        set(value) {
            if (field === value) return
            field = value
            invalidate()
        }
    var ivyFishingSprite: Bitmap? = null
        set(value) {
            if (field === value) return
            field = value
            invalidate()
        }
    private val digimonSprites = PartnerSprites(resources)
    private val radarBitmaps: Map<Pair<ServerRegion, SectorRegion>, Bitmap> by lazy {
        mapOf(
            (ServerRegion.ASUKA to SectorRegion.UNKNOWN) to bitmap(R.drawable.map_asuka_overview),
            (ServerRegion.ASUKA to SectorRegion.CENTRAL) to bitmap(R.drawable.map_asuka_central),
            (ServerRegion.ASUKA to SectorRegion.EAST) to bitmap(R.drawable.map_asuka_east),
            (ServerRegion.ASUKA to SectorRegion.SOUTH) to bitmap(R.drawable.map_asuka_south),
            (ServerRegion.ASUKA to SectorRegion.WEST) to bitmap(R.drawable.map_asuka_west),
            (ServerRegion.ASUKA to SectorRegion.NORTH) to bitmap(R.drawable.map_asuka_north),
            (ServerRegion.AMATERASU to SectorRegion.UNKNOWN) to bitmap(R.drawable.map_amaterasu_overview),
            (ServerRegion.AMATERASU to SectorRegion.CENTRAL) to bitmap(R.drawable.map_amaterasu_central),
            (ServerRegion.AMATERASU to SectorRegion.EAST) to bitmap(R.drawable.map_amaterasu_east),
            (ServerRegion.AMATERASU to SectorRegion.SOUTH) to bitmap(R.drawable.map_amaterasu_south),
            (ServerRegion.AMATERASU to SectorRegion.WEST) to bitmap(R.drawable.map_amaterasu_west),
            (ServerRegion.AMATERASU to SectorRegion.NORTH) to bitmap(R.drawable.map_amaterasu_north)
        )
    }

    init {
        isClickable = true
        isFocusable = true
        contentDescription = tr(
            "Panel complementario de Digimon World 2003",
            "Digimon World 2003 companion panel"
        )
    }

    private fun tr(spanish: String, english: String): String =
        CompanionUiText.pick(language, spanish, english)

    private val numberFormat: NumberFormat
        get() = NumberFormat.getIntegerInstance(
            language.locale
        )

    fun submitSnapshot(value: GameSnapshot) {
        val selectedProfile = snapshot.party.getOrNull(selectedPartyIndex)?.profileId
        if (value.enemies.map { it.enemyId } != snapshot.enemies.map { it.enemyId }) {
            expandedEnemy = null
            battleEnemyScroll = 0f
        }
        snapshot = value
        selectedPartyIndex = selectedProfile
            ?.let { profile -> value.party.indexOfFirst { it.profileId == profile }.takeIf { it >= 0 } }
            ?: selectedPartyIndex.coerceIn(0, max(0, value.party.lastIndex))
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        noteCompanionActivity()
        if (idleMode != CompanionIdleMode.OFF) {
            idleHandler.removeCallbacks(idleTicker)
            idleHandler.post(idleTicker)
        }
    }

    override fun onDetachedFromWindow() {
        idleHandler.removeCallbacks(idleTicker)
        super.onDetachedFromWindow()
    }

    private fun noteCompanionActivity() {
        lastActivityAt = SystemClock.elapsedRealtime()
        val wasAsleep = dimmed || shiftUntil != 0L
        dimmed = false
        shiftUntil = 0L
        if (isAttachedToWindow && idleMode != CompanionIdleMode.OFF) {
            idleHandler.removeCallbacks(idleTicker)
            idleHandler.post(idleTicker)
        }
        if (wasAsleep) invalidate()
    }

    private fun refreshIdleGuard() {
        if (idleMode == CompanionIdleMode.OFF) {
            if (dimmed || shiftUntil != 0L) {
                dimmed = false
                shiftUntil = 0L
                invalidate()
            }
            return
        }
        val now = SystemClock.elapsedRealtime()
        val idle = now - lastActivityAt >= idleDelay.millis
        when (idleMode) {
            CompanionIdleMode.DIM, CompanionIdleMode.SLEEP -> {
                if (dimmed != idle) {
                    dimmed = idle
                    invalidate()
                }
            }
            CompanionIdleMode.PIXEL_SHIFT -> {
                if (idle && shiftUntil == 0L) {
                    shiftUntil = now + 2800L
                    invalidate()
                } else if (shiftUntil != 0L && now >= shiftUntil) {
                    lastActivityAt = now
                    shiftUntil = 0L
                    invalidate()
                } else if (shiftUntil != 0L) {
                    invalidate()
                }
            }
            CompanionIdleMode.OFF -> Unit
        }
    }

    @SuppressLint("DrawAllocation")
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        hitTargets.clear()
        pageViewport = null
        battleTeamViewport = null
        battleEnemyViewport = null
        routeDetailViewport = null
        localHitViewport = null
        val shift = pixelShiftOffset()
        canvas.save()
        canvas.drawColor(BACKGROUND)
        if (shift != 0f) canvas.translate(shift, -shift * 0.35f)
        if (selectedTab in styledTabs) {
            dashboardBackground.setBounds(0, 0, width, height)
            dashboardBackground.draw(canvas)
        } else {
            drawGrid(canvas)
        }

        val margin = dp(12f)
        val headerBottom = if (gameHudVisible) dp(68f) else dp(104f)
        val tabTop = height - dp(52f)
        drawHeader(canvas, margin, headerBottom)

        val content = RectF(margin, headerBottom + dp(6f), width - margin, tabTop - dp(7f))
        val detail = dashboardDetail
        if (detail != null) {
            drawDashboardDetail(canvas, content, detail)
        } else if (travelMenuOpen) {
            drawFastTravelMenu(canvas, content)
        } else if (!snapshot.gameStarted && selectedTab != TAB_MODS && selectedTab != TAB_RAM) {
            drawWaitingForGame(canvas, content)
        } else {
            when (selectedTab) {
                TAB_MODS -> drawMods(canvas, content)
                TAB_RAM -> drawRamProbe(canvas, content)
                TAB_ROUTES -> drawRoutes(canvas, content)
                GameMode.BATTLE.name -> drawBattle(canvas, content)
                GameMode.MANAGEMENT.name -> drawManagement(canvas, content)
                else -> drawExploration(canvas, content)
            }
        }
        drawTabs(canvas, tabTop)
        if (idleMode == CompanionIdleMode.PIXEL_SHIFT && shiftUntil != 0L) {
            drawPixelRain(canvas)
        }
        canvas.restore()
        if (dimmed && idleMode == CompanionIdleMode.DIM) {
            paint.color = Color.argb(214, 0, 0, 0)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        } else if (dimmed && idleMode == CompanionIdleMode.SLEEP) {
            paint.color = Color.BLACK
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        }
    }

    private fun pixelShiftOffset(): Float {
        if (idleMode != CompanionIdleMode.PIXEL_SHIFT || shiftUntil == 0L) return 0f
        val t = (SystemClock.elapsedRealtime() % 900L) / 900f
        return (sin(t * Math.PI.toFloat() * 2f) * dp(6f))
    }

    private fun drawPixelRain(canvas: Canvas) {
        paint.color = Color.argb(90, 200, 230, 240)
        repeat(48) {
            val x = Random.nextFloat() * width
            val y = Random.nextFloat() * height
            canvas.drawCircle(x, y, dp(1.2f), paint)
        }
    }

    private fun drawHeader(canvas: Canvas, margin: Float, bottom: Float) {
        val appButton = RectF(width - margin - dp(58f), dp(8f), width - margin, dp(35f))
        val hudButton = RectF(appButton.left - dp(64f), dp(8f), appButton.left - dp(6f), dp(35f))
        val padButton = RectF(hudButton.left - dp(64f), dp(8f), hudButton.left - dp(6f), dp(35f))
        paint.color = Color.rgb(8, 43, 56)
        canvas.drawRoundRect(appButton, dp(6f), dp(6f), paint)
        canvas.drawRoundRect(padButton, dp(6f), dp(6f), paint)
        paint.color = if (gameHudVisible) Color.rgb(8, 105, 126) else Color.rgb(8, 43, 56)
        canvas.drawRoundRect(hudButton, dp(6f), dp(6f), paint)
        drawText(canvas, "⚙ APP", appButton.centerX(), appButton.centerY() + dp(4f), dp(9f), CYAN, true, Paint.Align.CENTER)
        drawText(canvas, if (controlsVisible) "PAD ON" else "PAD OFF", padButton.centerX(), padButton.centerY() + dp(4f), dp(8f), if (controlsVisible) CYAN else MUTED, true, Paint.Align.CENTER)
        drawText(canvas, if (gameHudVisible) "HUD ON" else "HUD OFF", hudButton.centerX(), hudButton.centerY() + dp(4f), dp(8f), if (gameHudVisible) CYAN else MUTED, true, Paint.Align.CENTER)
        hitTargets += appButton to actions.onAppSettings
        hitTargets += padButton to actions.onToggleControls
        hitTargets += hudButton to actions.onToggleGameHud
        val statusDot = when {
            !snapshot.gameStarted -> "○"
            snapshot.isLive -> "●"
            else -> "◇"
        }
        val areaName = CompanionUiText.area(language, snapshot.publicMapId)
        val sceneLabel = CompanionUiText.scene(language, snapshot.scene)
        val title = if (snapshot.scene == OverlayScene.FIELD) {
            "$statusDot $areaName"
        } else {
            "$statusDot $sceneLabel · $areaName"
        }
        val titleMax = (padButton.left - margin - dp(10f)).coerceAtLeast(dp(48f))
        drawText(
            canvas,
            ellipsize(displayCase(title), titleMax, dp(16f), true),
            margin,
            dp(27f),
            dp(16f),
            WHITE,
            true
        )
        val tabLabel = when (selectedTab) {
            TAB_MODS -> "Mods"
            TAB_RAM -> "RAM"
            TAB_ROUTES -> tr("Rutas", "Routes")
            else -> CompanionUiText.mode(language, selectedMode)
        }.let(::displayCase)
        val tabWidth = measureText(tabLabel, dp(10f), true)
        drawText(canvas, tabLabel, width - margin, dp(49f), dp(10f), CYAN, true, Paint.Align.RIGHT)
        val detail = "${CompanionUiText.locationDetail(language, snapshot.publicMapId, snapshot.publicMapId)} · ${tr("HISTORIA", "STORY")} ${snapshot.storyStage}"
        val detailMax = (width - margin * 2 - tabWidth - dp(12f)).coerceAtLeast(dp(48f))
        drawText(
            canvas,
            ellipsize(displayCase(detail), detailMax, dp(9f), false),
            margin,
            dp(49f),
            dp(9f),
            MUTED
        )
        if (!gameHudVisible) {
            drawCompanionQuickBar(canvas, margin, dp(58f), bottom - dp(6f))
        }
        paint.color = CYAN_DARK
        canvas.drawRect(margin, bottom - dp(2f), width - margin, bottom, paint)
    }

    private fun drawCompanionQuickBar(canvas: Canvas, margin: Float, top: Float, bottom: Float) {
        val gap = dp(5f)
        val actionsToDraw = listOf(
            QuickAction.SAVE_STATE,
            QuickAction.LOAD_STATE,
            QuickAction.TOGGLE_SPEED,
            QuickAction.TOGGLE_MUTE,
            QuickAction.PICK_SCALE
        )
        val available = width - margin * 2 - gap * (actionsToDraw.size - 1)
        val itemWidth = available / actionsToDraw.size
        actionsToDraw.forEachIndexed { index, action ->
            val left = margin + index * (itemWidth + gap)
            val rect = RectF(left, top, left + itemWidth, bottom)
            val active = (action == QuickAction.TOGGLE_SPEED && quickFastForward) ||
                (action == QuickAction.TOGGLE_MUTE && quickMuted) ||
                (action == QuickAction.PICK_SCALE && (battleScale != BattleScale.OFF || videoFilter != VideoFilter.SHARP))
            paint.color = if (active) Color.rgb(8, 105, 126) else Color.rgb(8, 43, 56)
            canvas.drawRoundRect(rect, dp(6f), dp(6f), paint)
            val dimmed = action == QuickAction.LOAD_STATE && !quickStateAvailable
            val label = if (action == QuickAction.PICK_SCALE) {
                CompanionUiText.imageOptionsShort(language, battleScale, videoFilter)
            } else {
                CompanionUiText.quickAction(language, action, quickStateAvailable, quickFastForward, quickMuted)
            }
            drawText(
                canvas,
                label,
                rect.centerX(),
                rect.centerY() + dp(3.5f),
                dp(if (width < dp(420f)) 7f else 8.5f),
                if (dimmed) MUTED else WHITE,
                true,
                Paint.Align.CENTER
            )
            if (!dimmed) {
                hitTargets += rect to { actions.onQuickAction(action) }
            }
        }
    }

    private fun drawWaitingForGame(canvas: Canvas, bounds: RectF) {
        drawPanel(canvas, bounds, tr("SESIÓN DE JUEGO", "GAME SESSION"))
        drawText(
            canvas,
            tr("PARTIDA AÚN NO INICIADA", "GAME NOT STARTED YET"),
            bounds.centerX(),
            bounds.centerY() - dp(16f),
            dp(18f),
            WHITE,
            true,
            Paint.Align.CENTER
        )
        drawWrapped(
            canvas,
            tr(
                "Completa la introducción o carga una partida. El área, el objetivo y la formación aparecerán cuando la RAM contenga una sesión válida.",
                "Finish the intro or load a save. Area, objective and party appear once RAM holds a valid session."
            ),
            bounds.left + dp(24f),
            bounds.centerY() + dp(15f),
            bounds.width() - dp(48f),
            dp(11f),
            MUTED,
            4
        )
    }

    private fun isSideColumn(): Boolean = height > width

    private fun drawExploration(canvas: Canvas, bounds: RectF) {
        val available = RectF(bounds)
        val tamerHeight = dp(96f)
        val gap = dp(7f)
        val stacked = isSideColumn()
        var radarInGuide = false
        if (stacked) {
            val guideHeight = bounds.height() - tamerHeight - gap
            if (guideHeight >= dp(148f)) {
                val radarHeight = min(radarPanelHeight(bounds.width()), max(dp(105f), guideHeight * .44f))
                val radar = RectF(bounds.left, bounds.top, bounds.right, bounds.top + radarHeight)
                drawRadar(canvas, radar)
                available.top = radar.bottom + gap
            } else {
                radarInGuide = true
            }
        } else {
            val left = RectF(bounds.left, bounds.top, bounds.left + bounds.width() * .53f, bounds.bottom)
            drawRadar(canvas, left)
            available.left = left.right + dp(8f)
        }
        val tamer = RectF(available).apply { bottom = min(bottom, top + tamerHeight) }
        val guide = RectF(available).apply { top = tamer.bottom + gap }
        drawTamer(canvas, tamer)
        if (!guide.isEmpty) withScrollablePage(canvas, guide) { markBottom ->
            val objectivesBottom = drawExplorationGuide(canvas, guide)
            if (radarInGuide) {
                val radarTop = objectivesBottom + gap
                val radar = RectF(guide.left, radarTop, guide.right, radarTop + radarPanelHeight(guide.width()))
                drawRadar(canvas, radar)
                markBottom(radar.bottom)
            } else {
                markBottom(objectivesBottom)
            }
        }
    }

    private fun currentRadarBitmap(): Bitmap? {
        val location = LocationResolver.resolve(snapshot.publicMapId, snapshot.publicMapId)
        val mapRegion = MapRegionCatalog.resolve(location.publicMapId)
        val region = if (mapRegion.server == ServerRegion.UNKNOWN) MapRegionCatalog.resolve(snapshot.areaId) else mapRegion
        return radarBitmaps[region.server to region.sector]
            ?: radarBitmaps[region.server to SectorRegion.UNKNOWN]
    }

    private fun radarPanelHeight(panelWidth: Float): Float {
        val innerWidth = max(dp(80f), panelWidth - dp(26f))
        val radar = currentRadarBitmap()
        val mapHeight = if (radar != null && radar.width > 0) {
            innerWidth * radar.height / radar.width
        } else {
            innerWidth * 0.72f
        }
        return mapHeight + dp(if (snapshot.supportsFastTravel) 80f else 56f)
    }

    private fun drawRadar(canvas: Canvas, bounds: RectF) {
        val location = LocationResolver.resolve(snapshot.publicMapId, snapshot.publicMapId)
        val mapRegion = MapRegionCatalog.resolve(location.publicMapId)
        val region = if (mapRegion.server == ServerRegion.UNKNOWN) MapRegionCatalog.resolve(snapshot.areaId) else mapRegion
        val server = CompanionUiText.server(language, region.server)
        drawPanel(canvas, bounds, "${tr("RADAR REGIONAL", "REGIONAL RADAR")} · ${displayCase(server)}")
        val showTravel = snapshot.gameStarted && snapshot.supportsFastTravel
        val footer = bounds.bottom - dp(if (showTravel) 36f else 4f)
        val available = RectF(bounds.left + dp(8f), bounds.top + dp(25f), bounds.right - dp(8f), footer - dp(15f))
        if (available.isEmpty) return
        drawDashboardPlate(canvas, available, DASH_TILE, DASH_BORDER)
        val mapArea = RectF(available).apply { inset(dp(2f), dp(2f)) }
        val radar = currentRadarBitmap()
        val map = if (radar != null && radar.width > 0 && radar.height > 0) {
            fittedBitmapRect(mapArea, radar.width.toFloat(), radar.height.toFloat())
        } else {
            mapArea
        }
        if (radar != null) {
            paint.isFilterBitmap = true
            paint.color = Color.WHITE
            canvas.drawBitmap(radar, null, map, paint)
            paint.color = Color.argb(55, 0, 20, 28)
            canvas.drawRect(map, paint)
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(2f)
        paint.color = CYAN
        RadarPosition.forStage(snapshot.publicMapId)?.let { point ->
            val x = map.left + map.width() * point.x
            val y = map.top + map.height() * point.y
            canvas.drawCircle(x, y, dp(7f), paint)
            canvas.drawLine(x - dp(12f), y, x + dp(12f), y, paint)
            canvas.drawLine(x, y - dp(12f), x, y + dp(12f), paint)
        }
        paint.style = Paint.Style.FILL
        val locationLabel = displayCase(CompanionUiText.locationRadar(language, snapshot.publicMapId, snapshot.publicMapId))
        drawText(
            canvas,
            ellipsize(locationLabel, bounds.width() - dp(16f), dp(7.5f), true),
            bounds.centerX(),
            footer - dp(5f),
            dp(7.5f),
            MUTED,
            true,
            Paint.Align.CENTER
        )
        if (showTravel) {
            val openTravel = {
                travelMenuOpen = true
                pageScroll = 0f
                invalidate()
            }
            val button = RectF(available.left, footer + dp(2f), available.right, bounds.bottom - dp(6f))
            drawDashboardButton(canvas, button, tr("Viaje rápido", "Fast travel"), selected = true, onClick = openTravel)
            hitContent(map, openTravel)
        }
    }

    private fun drawExplorationGuide(canvas: Canvas, bounds: RectF): Float {
        val objectiveText = WalkthroughCatalog.localized(
            snapshot.objective, snapshot.storyStage, language,
            snapshot.mapId.takeIf { it != 0 } ?: snapshot.areaId
        )
        val objectiveLines = wrappedLines(objectiveText, bounds.width() - dp(24f), dp(11f))
        val objectiveHeight = max(dp(64f), dp(33f) + objectiveLines.size * dp(11f) * 1.35f)
        val objective = RectF(bounds.left, bounds.top, bounds.right, bounds.top + objectiveHeight)
        drawPanel(canvas, objective, tr("OBJETIVO ACTUAL", "CURRENT OBJECTIVE"))
        drawWrapped(
            canvas,
            objectiveText,
            objective.left + dp(12f),
            objective.top + dp(32f),
            objective.width() - dp(24f),
            dp(11f),
            WHITE,
            objectiveLines.size
        )

        var bottom = objective.bottom
        snapshot.auction?.let { notice ->
            val spanish = language == CompanionLanguage.SPANISH
            val auctionText = notice.label(spanish)
            val auctionLines = wrappedLines(auctionText, bounds.width() - dp(24f), dp(11f))
            val auctionHeight = max(dp(72f), dp(44f) + auctionLines.size * dp(11f) * 1.35f)
            val top = bottom + dp(7f)
            val auctionBox = RectF(bounds.left, top, bounds.right, top + auctionHeight)
            drawPanel(canvas, auctionBox, tr("SUBASTA · EL DORADO", "AUCTION · EL DORADO"))
            drawWrapped(
                canvas,
                auctionText,
                auctionBox.left + dp(12f),
                auctionBox.top + dp(38f),
                auctionBox.width() - dp(24f),
                dp(11f),
                AMBER,
                auctionLines.size
            )
            bottom = auctionBox.bottom
        }

        val driNotices = snapshot.dri.filter { it.ready }.ifEmpty { snapshot.dri.take(2) }
        if (driNotices.isNotEmpty()) {
            val spanish = language == CompanionLanguage.SPANISH
            val driText = driNotices.joinToString("\n") { it.label(spanish) }
            val driLines = wrappedLines(driText, bounds.width() - dp(24f), dp(10f))
            val driHeight = max(dp(72f), dp(44f) + driLines.size * dp(10f) * 1.35f)
            val top = bottom + dp(7f)
            val driBox = RectF(bounds.left, top, bounds.right, top + driHeight)
            drawPanel(canvas, driBox, tr("DRI · AGENTES", "DRI · AGENTS"))
            drawWrapped(
                canvas,
                driText,
                driBox.left + dp(12f),
                driBox.top + dp(38f),
                driBox.width() - dp(24f),
                dp(10f),
                if (driNotices.any { it.ready }) CYAN else MUTED,
                driLines.size
            )
            bottom = driBox.bottom
        }
        return bottom
    }

    private fun drawTamer(canvas: Canvas, bounds: RectF) {
        if (bounds.isEmpty) return
        val state = canvas.save()
        canvas.clipRect(bounds)
        drawPanel(canvas, bounds, tr("ESTADO DEL TAMER", "TAMER STATUS"))
        val sprite = when {
            snapshot.ivyActive && snapshot.isFishing -> ivyFishingSprite ?: ivySprite
            snapshot.ivyActive -> ivySprite
            snapshot.isFishing -> tamerFishing
            else -> tamerIdle
        }
        val spriteBounds = RectF(
            bounds.left + dp(10f),
            bounds.top + dp(25f),
            bounds.left + min(bounds.width() * .34f, dp(84f)),
            bounds.bottom - dp(5f)
        )
        if (sprite != null && !spriteBounds.isEmpty) drawPixelBitmap(canvas, sprite, spriteBounds, dp(66f))
        val textX = spriteBounds.right + dp(8f)
        val textWidth = bounds.right - textX - dp(8f)
        if (textWidth > 0f) {
            val name = snapshot.tamerName
            val activity = if (snapshot.isFishing) tr("PESCANDO", "FISHING") else tr("EXPLORANDO", "EXPLORING")
            val bits = "BITS · ${formatNumber(snapshot.bits)}"
            drawText(canvas, ellipsize(name, textWidth, dp(14f), true), textX, bounds.top + dp(41f), dp(14f), WHITE, true)
            val activityWidth = min(textWidth, measureText(activity, dp(9f), true) + dp(14f))
            val badge = RectF(textX, bounds.top + dp(46f), textX + activityWidth, bounds.top + dp(63f))
            drawDashboardPlate(canvas, badge, DASH_SELECTED, DASH_BORDER)
            drawText(canvas, ellipsize(activity, activityWidth - dp(10f), dp(9f), true),
                badge.centerX(), bounds.top + dp(58f), dp(9f), CYAN, true, Paint.Align.CENTER)
            drawText(canvas, bits, textX, bounds.top + dp(80f), fitTextSize(bits, dp(14f), textWidth), AMBER, true)
        }
        canvas.restoreToCount(state)
    }

    private fun drawBattle(canvas: Canvas, bounds: RectF) {
        val compact = bounds.width() < dp(380f)
        val top = if (compact) drawBattlePaneTabs(canvas, bounds, bounds.top) else bounds.top
        val middle = bounds.left + bounds.width() * .55f
        if (!compact || battlePane == PANE_TEAM) {
            val team = RectF(bounds.left, top, if (compact) bounds.right else middle - dp(4f), bounds.bottom)
            drawBattleColumn(canvas, team, true, tr("EQUIPO", "PARTY")) { body ->
                var y = body.top
                if (snapshot.party.isEmpty()) {
                    drawWrapped(canvas, tr("Carga una partida para ver tu equipo.", "Load a save to view your party."),
                        body.left + dp(5f), y + dp(12f), body.width() - dp(10f), dp(9f), MUTED, 3)
                    y += dp(45f)
                }
                for ((index, digimon) in snapshot.party.withIndex()) {
                    val row = RectF(body.left, y, body.right, y + dp(53f))
                    drawBattlePartner(canvas, row, digimon, index)
                    y = row.bottom + dp(5f)
                }
                val selected = snapshot.party.getOrNull(selectedPartyIndex)
                if (selected != null) {
                    y = drawLoadedForms(canvas, RectF(body.left, y, body.right, y), selected, false) + dp(5f)
                    if (compact) y = drawAllyResistances(canvas, body, y, selected)
                }
                y
            }
        }
        if (!compact || battlePane == PANE_ENEMIES) {
            val foes = RectF(if (compact) bounds.left else middle + dp(4f), top, bounds.right, bounds.bottom)
            drawBattleColumn(canvas, foes, false, tr("ENEMIGOS", "ENEMIES")) { body ->
                var y = body.top
                if (snapshot.enemies.isEmpty()) {
                    drawWrapped(canvas, emptyEnemiesMessage(), body.left + dp(5f), y + dp(12f),
                        body.width() - dp(10f), dp(9f), MUTED, 3)
                    y += dp(45f)
                }
                for ((index, enemy) in snapshot.enemies.withIndex()) {
                    val card = RectF(body.left, y, body.right, y + dp(46f))
                    drawDashboardPlate(canvas, card, DASH_TILE, DASH_BORDER)
                    val name = "${enemy.name} · ${tr("Nv.", "Lv.")} ${enemy.level}"
                    drawText(canvas, ellipsize(name, card.width() - dp(16f), dp(11f), true),
                        card.left + dp(8f), card.top + dp(15f), dp(11f), WHITE, true)
                    val hp = if (enemy.liveHp) "HP ${enemy.currentHp}/${enemy.maxHp}" else tr("HP máx. ${enemy.maxHp}", "Max HP ${enemy.maxHp}")
                    drawText(canvas, hp, card.left + dp(8f), card.top + dp(29f), dp(8f), MUTED, true)
                    drawBar(canvas, card.left + dp(8f), card.top + dp(35f), card.width() - dp(16f), dp(4f), enemy.hpFraction, RED)
                    val button = RectF(card.left, card.bottom + dp(3f), card.right, card.bottom + dp(28f))
                    val expanded = expandedEnemy == index
                    drawDashboardButton(canvas, button, if (expanded) tr("Ocultar detalles", "Hide details")
                        else tr("Resistencias y detalles ›", "Resistances and details ›")) {
                        expandedEnemy = if (expanded) null else index
                        invalidate()
                    }
                    y = button.bottom + dp(5f)
                    if (expanded) {
                        val details = RectF(body.left, y, body.right, y + dp(204f))
                        drawBattleEnemyDetails(canvas, details, enemy)
                        y = details.bottom + dp(5f)
                    }
                }
                if (!compact) snapshot.party.getOrNull(selectedPartyIndex)?.let { y = drawAllyResistances(canvas, body, y, it) }
                y
            }
        }
    }

    private fun drawBattleColumn(canvas: Canvas, bounds: RectF, team: Boolean, title: String, draw: (RectF) -> Float) {
        if (bounds.height() <= dp(34f)) return
        drawPanel(canvas, bounds, title)
        val body = RectF(bounds.left + dp(6f), bounds.top + dp(26f), bounds.right - dp(6f), bounds.bottom - dp(5f))
        if (team) battleTeamViewport = body else battleEnemyViewport = body
        val offset = if (team) battleTeamScroll else battleEnemyScroll
        val saved = canvas.save()
        canvas.clipRect(body)
        canvas.translate(0f, -offset)
        localHitViewport = body
        localHitOffset = offset
        val bottom = draw(body)
        localHitViewport = null
        canvas.restoreToCount(saved)
        val limit = max(0f, bottom - body.bottom)
        if (team) {
            battleTeamScrollMax = limit
            battleTeamScroll = offset.coerceIn(0f, limit)
        } else {
            battleEnemyScrollMax = limit
            battleEnemyScroll = offset.coerceIn(0f, limit)
        }
        if (offset > limit) invalidate()
        if (limit > 0f) drawScrollThumb(canvas, body, min(offset, limit), limit)
    }

    private fun drawBattlePartner(canvas: Canvas, bounds: RectF, partner: DigimonState, index: Int) {
        val selected = index == selectedPartyIndex
        drawDashboardPlate(canvas, bounds, if (selected) DASH_SELECTED else DASH_TILE, if (selected) CYAN else DASH_BORDER)
        val portrait = RectF(bounds.left + dp(5f), bounds.top + dp(5f), bounds.left + dp(32f), bounds.top + dp(33f))
        digimonSprites[partner.profileId]?.let { drawPixelBitmap(canvas, it, portrait, dp(27f)) }
        val labelX = portrait.right + dp(4f)
        val metricsX = max(labelX + dp(30f), bounds.left + bounds.width() * .48f)
        val metricWidth = bounds.right - metricsX - dp(6f)
        val name = ellipsize(partner.name, metricsX - labelX - dp(4f), dp(10f), true)
        drawText(canvas, name, labelX, bounds.top + dp(16f), dp(10f), WHITE, true)
        drawText(canvas, "${tr("Nv.", "Lv.")} ${partner.level}", labelX, bounds.top + dp(29f), dp(8f), MUTED)
        hitContent(bounds) {
            selectedPartyIndex = index
            invalidate()
        }
        if (snapshot.canReorderParty && snapshot.party.size > 1) {
            val up = RectF(labelX, bounds.top + dp(31f), labelX + dp(20f), bounds.bottom - dp(2f))
            val down = RectF(up.right + dp(2f), up.top, up.right + dp(22f), up.bottom)
            if (index > 0) drawDashboardButton(canvas, up, "↑") { actions.onPartyMove(index, index - 1) }
            if (index < snapshot.party.lastIndex) drawDashboardButton(canvas, down, "↓") { actions.onPartyMove(index, index + 1) }
        }
        if (metricWidth <= 0f) return
        val values = listOf(
            Triple("HP ${partner.currentHp}/${partner.maxHp}", partner.hpFraction, GREEN),
            Triple("MP ${partner.currentMp}/${partner.maxMp}", partner.mpFraction, BLUE),
            Triple(partner.nextLevelExperience?.let { "EXP ${partner.experience}/$it" }
                ?: "EXP ${tr("Máx.", "Max")}", partner.experienceFraction, AMBER)
        )
        for ((i, metric) in values.withIndex()) {
            val baseline = bounds.top + dp(12f + i * 15f)
            drawText(canvas, ellipsize(metric.first, metricWidth, dp(7.5f), true), metricsX, baseline, dp(7.5f), WHITE, true)
            drawBar(canvas, metricsX, baseline + dp(2f), metricWidth, dp(3f), metric.second, metric.third)
        }
    }

    private fun drawAllyResistances(canvas: Canvas, body: RectF, y: Float, partner: DigimonState): Float {
        val panel = RectF(body.left, y, body.right, y + dp(if (allyResistancesExpanded) 158f else 106f))
        drawPanel(canvas, panel, "${tr("RESISTENCIAS", "RESISTANCES")} · ${partner.name}")
        drawBattleValueGroup(canvas, panel, y + dp(30f), tr("ELEMENTALES", "ELEMENTAL"),
            elementalShortNames(), partner.totalResistances, 4, true)
        val toggle = RectF(panel.left + dp(6f), y + dp(82f), panel.right - dp(6f), y + dp(102f))
        val label = if (allyResistancesExpanded) tr("Ocultar detalles", "Hide details")
            else tr("Ver todas ›", "View all ›")
        drawDashboardButton(canvas, toggle, label) {
            allyResistancesExpanded = !allyResistancesExpanded
            invalidate()
        }
        if (allyResistancesExpanded) {
            drawBattleValueGroup(canvas, panel, toggle.bottom + dp(13f), tr("RESISTENCIAS DE ESTADO", "STATUS RESISTANCES"),
                statusShortNames(), partner.statusResistances, 3, true)
        }
        return panel.bottom
    }

    private fun drawBattleEnemyDetails(canvas: Canvas, bounds: RectF, enemy: BattleEnemy) {
        drawDashboardPlate(canvas, bounds, DASH_TILE, DASH_BORDER)
        var sectionY = bounds.top + dp(17f)
        sectionY = drawBattleValueGroup(
            canvas, bounds, sectionY, tr("PARÁMETROS", "PARAMETERS"),
            listOf(tr("FUE", "STR"), tr("DEF", "DEF"), tr("ESP", "SPR"), tr("SAB", "WIS"), tr("VEL", "SPD")),
            listOf(enemy.strength, enemy.defense, enemy.spirit, enemy.wisdom, enemy.speed), 3, false
        )
        sectionY = drawBattleValueGroup(canvas, bounds, sectionY, tr("ELEMENTALES", "ELEMENTAL"), elementalShortNames(), enemy.resistances, 4, true)
        sectionY = drawBattleValueGroup(canvas, bounds, sectionY, tr("ESTADOS", "STATUS"), statusShortNames(), enemy.statusResistances, 3, true)
        val attacks = enemy.attacks.joinToString(" · ").ifBlank { tr("Sin técnicas catalogadas", "No catalogued techniques") }
        drawText(canvas, ellipsize(attacks, bounds.width() - dp(16f), dp(7.5f), false), bounds.left + dp(8f), sectionY + dp(5f), dp(7.5f), WHITE)
        drawText(canvas, ellipsize(tr("BOTÍN: ${enemy.loot}", "LOOT: ${enemy.loot}"), bounds.width() - dp(16f), dp(7.5f), false), bounds.left + dp(8f), sectionY + dp(21f), dp(7.5f), MUTED)
    }

    private fun drawBattlePaneTabs(canvas: Canvas, bounds: RectF, top: Float): Float {
        val header = RectF(bounds.left, top, bounds.right, top + dp(30f))
        paint.color = PANEL
        canvas.drawRoundRect(header, dp(7f), dp(7f), paint)
        val mid = header.centerX()
        val team = RectF(header.left + dp(3f), header.top + dp(3f), mid - dp(2f), header.bottom - dp(3f))
        val foes = RectF(mid + dp(2f), header.top + dp(3f), header.right - dp(3f), header.bottom - dp(3f))
        drawPaneTab(canvas, team, tr("EQUIPO", "PARTY"), battlePane == PANE_TEAM) { battlePane = PANE_TEAM }
        drawPaneTab(canvas, foes, tr("ENEMIGOS", "ENEMIES"), battlePane == PANE_ENEMIES) { battlePane = PANE_ENEMIES }
        return header.bottom + dp(7f)
    }

    private fun drawPaneTab(canvas: Canvas, bounds: RectF, label: String, selected: Boolean, onClick: () -> Unit) {
        drawDashboardPlate(canvas, bounds, if (selected) DASH_SELECTED else DASH_TILE, if (selected) CYAN else DASH_BORDER)
        drawText(
            canvas,
            label,
            bounds.centerX(),
            bounds.centerY() + dp(4f),
            dp(9f),
            if (selected) WHITE else MUTED,
            true,
            Paint.Align.CENTER
        )
        hitTargets += bounds to {
            onClick()
            dashboardPreferences.edit().putString("battle_pane", battlePane).apply()
            pageScroll = 0f
            invalidate()
        }
    }

    private fun emptyEnemiesMessage(): String =
        CompanionUiText.emptyEnemies(language)

    private fun drawManagement(canvas: Canvas, bounds: RectF) {
        val selected = snapshot.party.getOrNull(selectedPartyIndex)
        if (selected == null) {
            drawPanel(canvas, bounds, tr("EQUIPO", "PARTY"))
            drawWrapped(canvas, tr("Carga una partida para ver tu equipo.", "Load a save to view your party."),
                bounds.left + dp(10f), bounds.top + dp(34f), bounds.width() - dp(20f), dp(10f), MUTED, 3)
            return
        }
        val gap = dp(7f)
        val picker = RectF(bounds.left, bounds.top, bounds.right, bounds.top + dp(29f))
        drawPartnerPicker(canvas, picker, selected.profileId) { index ->
            selectedPartyIndex = index
            pageScroll = 0f
            invalidate()
        }
        val viewport = RectF(bounds.left, picker.bottom + gap, bounds.right, bounds.bottom)
        if (viewport.isEmpty) return
        withScrollablePage(canvas, viewport) { markBottom ->
            val wide = viewport.width() >= dp(380f)
            val split = if (wide) viewport.left + viewport.width() * .52f else viewport.right
            val params = RectF(viewport.left, viewport.top, split, viewport.top + dp(112f))
            drawParameters(canvas, params, selected)
            val resists = RectF(params.left, params.bottom + gap, params.right, params.bottom + gap + dp(132f))
            drawResists(canvas, resists, selected)
            val status = RectF(resists.left, resists.bottom + gap, resists.right, resists.bottom + gap + dp(106f))
            drawStatusResists(canvas, status, selected)

            val right = if (wide) split + gap else viewport.left
            val top = if (wide) viewport.top else status.bottom + gap
            val identity = RectF(right, top, viewport.right, top + dp(39f))
            drawDashboardPlate(canvas, identity, DASH_TILE, DASH_BORDER)
            digimonSprites[selected.profileId]?.let {
                drawPixelBitmap(canvas, it, RectF(identity.left + dp(5f), top + dp(4f), identity.left + dp(35f), top + dp(35f)), dp(29f))
            }
            val summary = "${selected.name} · ${tr("Nv.", "Lv.")} ${selected.level}"
            drawText(canvas, ellipsize(summary, identity.width() - dp(48f), dp(12f), true),
                identity.left + dp(40f), top + dp(17f), dp(12f), WHITE, true)
            drawText(canvas, tr("PT ${selected.trainingPoints}", "TP ${selected.trainingPoints}"),
                identity.left + dp(40f), top + dp(30f), dp(8f), MUTED)
            val skills = RectF(right, identity.bottom + gap, viewport.right, identity.bottom + gap + dp(32f))
            drawDashboardButton(canvas, skills, tr("Técnicas ›", "Techniques ›")) {
                val text = selected.harmonyData?.details ?: selected.activeSkills.joinToString("\n") { skill ->
                    "${skill.name} · MP ${skill.mp ?: "—"} · ${tr("Poder", "Power")} ${skill.power ?: "—"}"
                }.ifBlank { tr("Sin técnicas identificadas.", "No known techniques.") }
                openDashboardDetail(selected.activeDigievolutionName, text)
            }
            val equipment = RectF(right, skills.bottom + gap, viewport.right, skills.bottom + gap + dp(32f))
            drawDashboardButton(canvas, equipment, tr("Equipo ›", "Equipment ›")) {
                val slots = listOf(tr("Cabeza", "Head"), tr("Cuerpo", "Body"), tr("Mano der.", "Right hand"),
                    tr("Mano izq.", "Left hand"), tr("Accesorio 1", "Accessory 1"), tr("Accesorio 2", "Accessory 2"))
                val items = selected.equippedItems
                val text = slots.mapIndexed { index, slot ->
                    val item = items.getOrNull(index)
                    val stats = item?.let { CompanionUiText.equipmentStats(language, it.stats) }.orEmpty()
                    listOfNotNull("$slot · ${item?.name ?: "—"}", stats.takeIf { it.isNotBlank() }).joinToString("\n")
                }.joinToString("\n\n")
                openDashboardDetail(tr("Equipo", "Equipment"), text)
            }
            val formsTop = equipment.bottom + gap
            val formsBottom = drawLoadedForms(canvas, RectF(right, formsTop, viewport.right, formsTop), selected, true)
            markBottom(max(status.bottom, formsBottom))
        }
    }

    private fun drawPartnerPicker(canvas: Canvas, bounds: RectF, selectedProfile: Int, onSelect: (Int) -> Unit) {
        val party = snapshot.party
        if (party.isEmpty() || bounds.isEmpty) return
        val gap = dp(5f)
        val cell = (bounds.width() - gap * (party.size - 1)) / party.size
        party.forEachIndexed { index, member ->
            val left = bounds.left + (cell + gap) * index
            drawDashboardButton(canvas, RectF(left, bounds.top, left + cell, bounds.bottom),
                member.name, member.profileId == selectedProfile) { onSelect(index) }
        }
    }

    private fun drawLoadedForms(canvas: Canvas, anchor: RectF, partner: DigimonState, showRoutes: Boolean): Float {
        val forms = partner.equippedForms
        val hasRoutes = routesCatalogs[snapshot.harmonyRevision] != null
        val horizontal = !showRoutes && forms.isNotEmpty()
        val rows = if (horizontal) 1 else max(1, forms.size)
        val panel = RectF(anchor.left, anchor.top, anchor.right,
            anchor.top + dp(30f + rows * 22f + if (showRoutes && hasRoutes) 30f else 0f))
        val title = if (hasRoutes && !showRoutes) tr("FORMAS CARGADAS ›", "EQUIPPED FORMS ›")
            else tr("FORMAS CARGADAS", "EQUIPPED FORMS")
        drawPanel(canvas, panel, title)
        val innerLeft = panel.left + dp(6f)
        val innerRight = panel.right - dp(6f)
        if (forms.isEmpty()) {
            drawText(canvas, tr("Ninguna cargada", "None equipped"), innerLeft, panel.top + dp(39f), dp(9f), MUTED)
        }
        val count = if (horizontal) forms.size else 1
        val cell = (innerRight - innerLeft) / count
        forms.forEachIndexed { index, form ->
            val x = if (horizontal) innerLeft + index * cell else innerLeft
            val y = panel.top + dp(25f + if (horizontal) 0f else index * 22f)
            val chip = RectF(x, y, x + cell - dp(3f), y + dp(20f))
            drawDashboardPlate(canvas, chip, if (form.active) DASH_ACTIVE else DASH_TILE, if (form.active) BLUE else DASH_BORDER)
            drawText(canvas, ellipsize(form.name, chip.width() - dp(8f), dp(8.5f), true),
                chip.centerX(), chip.centerY() + dp(3f), dp(8.5f), WHITE, true, Paint.Align.CENTER)
            form.details?.let { detail -> hitContent(chip) { openDashboardDetail(form.name, detail) } }
        }
        if (hasRoutes) {
            val openRoutes = {
                routeMember = partner.profileId
                routeForm = partner.activeDigievolutionId.takeUnless { partner.isRookieForm }
                expandedRouteSection = null
                selectedTab = TAB_ROUTES
                pageScroll = 0f
                invalidate()
            }
            if (showRoutes) {
                val routes = RectF(innerLeft, panel.bottom - dp(29f), innerRight, panel.bottom - dp(5f))
                drawDashboardButton(canvas, routes, tr("Ver rutas ›", "View routes ›"), onClick = openRoutes)
            } else {
                hitContent(RectF(panel.left, panel.top, panel.right, panel.top + dp(23f)), openRoutes)
            }
        }
        return panel.bottom
    }

    private fun elementalShortNames(): List<String> = listOf(
        tr("FUE", "FIR"), tr("AGU", "WAT"), tr("HIE", "ICE"), tr("VIE", "WND"),
        tr("RAY", "THD"), tr("MAQ", "MCH"), tr("OSC", "DRK")
    )

    private fun statusShortNames(): List<String> = listOf(
        tr("VEN", "PSN"), tr("PAR", "PAR"), tr("CON", "CNF"), tr("SUE", "SLP"), "K.O."
    )

    private fun drawBattleValueGroup(
        canvas: Canvas,
        bounds: RectF,
        top: Float,
        title: String,
        names: List<String>,
        values: List<Int>,
        columns: Int,
        highlightExtremes: Boolean,
        bonuses: List<Int> = emptyList()
    ): Float {
        if (values.isEmpty()) return top
        drawText(canvas, title, bounds.left + dp(9f), top, dp(6.5f), CYAN, true)
        val count = min(names.size, values.size)
        val minimum = values.take(count).minOrNull()
        val maximum = values.take(count).maxOrNull()
        val spread = highlightExtremes && minimum != maximum
        val inset = dp(9f)
        val cellWidth = (bounds.width() - inset * 2) / columns
        val rowHeight = dp(16f)
        repeat(count) { index ->
            val value = values[index]
            val bonus = bonuses.getOrElse(index) { 0 }
            val color = when {
                bonus != 0 -> bonusColor(bonus)
                spread && value == maximum -> GREEN
                spread && value == minimum -> RED
                else -> WHITE
            }
            val cellLeft = bounds.left + inset + (index % columns) * cellWidth
            val y = top + dp(17f) + (index / columns) * rowHeight
            val number = value.toString()
            val numberSize = fitTextSize(number, dp(7f), cellWidth * .50f - dp(2f))
            val labelWidth = cellWidth - measureText(number, numberSize, true) - dp(6f)
            drawText(canvas, ellipsize(names[index], labelWidth, dp(7f), true), cellLeft, y, dp(7f), MUTED, true)
            drawText(canvas, number, cellLeft + cellWidth - dp(3f), y, numberSize, color, true, Paint.Align.RIGHT)
        }
        val rows = (count + columns - 1) / columns
        return top + dp(20f) + rows * rowHeight
    }

    private fun drawParameters(canvas: Canvas, bounds: RectF, digimon: DigimonState) {
        drawPanel(canvas, bounds, tr("PARÁMETROS", "PARAMETERS"))
        val bonuses = digimon.parameterBonuses
        val values = listOf(
            Triple(tr("FUERZA", "STRENGTH"), digimon.totalStrength, bonuses[0]),
            Triple(tr("DEFENSA", "DEFENSE"), digimon.totalDefense, bonuses[1]),
            Triple(tr("ESPÍRITU", "SPIRIT"), digimon.totalSpirit, bonuses[2]),
            Triple(tr("SABIDURÍA", "WISDOM"), digimon.totalWisdom, bonuses[3]),
            Triple(tr("VELOCIDAD", "SPEED"), digimon.totalSpeed, bonuses[4]),
            Triple(tr("CARISMA", "CHARISMA"), digimon.totalCharisma, bonuses[5])
        )
        drawBonusGrid(canvas, bounds, values, columns = 2, valueSize = dp(15f))
    }

    private fun elementalNames(): List<String> = listOf(
            tr("FUEGO", "FIRE"),
            tr("AGUA", "WATER"),
            tr("HIELO", "ICE"),
            tr("VIENTO", "WIND"),
            tr("RAYO", "THUNDER"),
            tr("MÁQUINA", "MACHINE"),
            tr("OSCURIDAD", "DARKNESS")
        )

    private fun drawResists(canvas: Canvas, bounds: RectF, digimon: DigimonState) {
        drawPanel(canvas, bounds, tr("RESISTENCIAS ELEMENTALES", "ELEMENTAL RESISTS"))
        val totals = digimon.totalResistances
        val values = elementalNames().mapIndexed { index, name ->
            Triple(name, totals.getOrElse(index) { 0 }, digimon.resistanceBonus(index))
        }
        drawBonusGrid(canvas, bounds, values, columns = 2, valueSize = dp(13f), labelSize = dp(7f), highlightExtremes = true)
    }

    private fun drawStatusResists(canvas: Canvas, bounds: RectF, digimon: DigimonState) {
        drawPanel(canvas, bounds, tr("RESISTENCIAS DE ESTADO", "STATUS RESISTS"))
        val names = listOf(
            tr("VENENO", "POISON"),
            tr("PARÁLISIS", "PARALYSIS"),
            tr("CONFUSIÓN", "CONFUSION"),
            tr("SUEÑO", "SLEEP"),
            "K.O."
        )
        val values = names.mapIndexed { index, name ->
            Triple(name, digimon.statusResistances.getOrElse(index) { 0 }, 0)
        }
        drawBonusGrid(canvas, bounds, values, columns = 2, valueSize = dp(13f), labelSize = dp(7f), highlightExtremes = true)
    }

    private fun drawBonusGrid(
        canvas: Canvas,
        bounds: RectF,
        values: List<Triple<String, Int, Int>>,
        columns: Int,
        valueSize: Float,
        labelSize: Float = dp(7.5f),
        highlightExtremes: Boolean = false
    ) {
        val rows = (values.size + columns - 1) / columns
        val cellW = (bounds.width() - dp(20f)) / columns
        val textWidth = cellW - dp(6f)
        if (textWidth <= 0f) return
        val headerHeight = dp(26f)
        val cellH = (bounds.height() - headerHeight - dp(8f)) / rows
        if (cellH <= 0f) return
        val labelPx = min(labelSize, cellH * .29f)
        val valuePx = min(valueSize, cellH * .48f)
        val minimum = values.minOfOrNull { it.second }
        val maximum = values.maxOfOrNull { it.second }
        val hasSpread = highlightExtremes && minimum != maximum
        canvas.save()
        canvas.clipRect(bounds.left, bounds.top + headerHeight - dp(2f), bounds.right, bounds.bottom - dp(4f))
        values.forEachIndexed { index, value ->
            val cellLeft = bounds.left + dp(10f) + (index % columns) * cellW
            val cellTop = bounds.top + headerHeight + (index / columns) * cellH
            val color = when {
                hasSpread && value.second == maximum -> GREEN
                hasSpread && value.second == minimum -> RED
                else -> bonusColor(value.third)
            }
            val labelColor = if (hasSpread && (value.second == maximum || value.second == minimum)) color else if (value.third == 0) MUTED else color
            val label = ellipsize(value.first, textWidth, labelPx, true)
            val number = value.second.toString()
            val fittedValuePx = fitTextSize(number, valuePx, textWidth)
            drawText(canvas, label, cellLeft, cellTop + cellH * .28f, labelPx, labelColor, true)
            drawText(canvas, number, cellLeft, cellTop + cellH * .87f, fittedValuePx, color, true)
        }
        canvas.restore()
    }

    private fun bonusColor(delta: Int): Int = when {
        delta > 0 -> BLUE
        delta < 0 -> RED
        else -> WHITE
    }

    private fun drawTabs(canvas: Canvas, top: Float) {
        val tabs = visibleTabs()
        val itemWidth = width / tabs.size.toFloat()
        tabs.forEachIndexed { index, tab ->
            val rect = RectF(index * itemWidth, top, (index + 1) * itemWidth, height.toFloat())
            val selected = tab.first == selectedTab
            val styled = selectedTab in styledTabs
            if (styled) {
                val plate = RectF(rect).apply { inset(dp(1f), dp(3f)) }
                drawDashboardPlate(canvas, plate, if (selected) CYAN else DASH_TILE, if (selected) CYAN else DASH_BORDER)
            } else {
                paint.color = if (selected) Color.rgb(9, 65, 82) else Color.rgb(3, 21, 29)
                canvas.drawRect(rect, paint)
                if (selected) {
                    paint.color = CYAN
                    canvas.drawRect(rect.left, rect.top, rect.right, rect.top + dp(3f), paint)
                }
            }
            val label = ellipsize(displayCase(tab.second), rect.width() - dp(8f), dp(10f), true)
            val color = if (selected && styled) BACKGROUND else if (selected) WHITE else MUTED
            drawText(canvas, label, rect.centerX(), rect.centerY() + dp(5f), dp(10f), color, true, Paint.Align.CENTER)
            hitTargets += rect to {
                travelMenuOpen = false
                dashboardDetail = null
                selectedTab = tab.first
                pageScroll = 0f
                pageScrollKey = tab.first
                GameMode.entries.firstOrNull { it.name == tab.first }?.let { selectedMode = it }
                dashboardPreferences.edit()
                    .putString("selected_tab", if (tab.first == TAB_ROUTES) GameMode.MANAGEMENT.name else tab.first)
                    .putString("selected_mode", selectedMode.name)
                    .apply()
                noteCompanionActivity()
                invalidate()
            }
        }
    }

    private fun visibleTabs(): List<Pair<String, String>> {
        val tabs = GameMode.entries.map { it.name to CompanionUiText.mode(language, it) }.toMutableList()
        if (snapshot.supportsHarmony) tabs += TAB_ROUTES to tr("Rutas", "Routes")
        if (ramProbeEnabled) tabs += TAB_RAM to "RAM"
        if (modsEnabled) tabs += TAB_MODS to "Mods"
        return tabs
    }

    private fun drawRoutes(canvas: Canvas, bounds: RectF) {
        val catalog = routesCatalogs[snapshot.harmonyRevision] ?: return
        val partner = snapshot.party.firstOrNull { it.profileId == routeMember }
            ?: snapshot.party.getOrNull(selectedPartyIndex) ?: return
        val rookie = catalog.rookieId(partner.profileId)?.let(catalog::profile) ?: return
        val routes = (listOf(rookie) + catalog.routes(partner.profileId) +
            partner.displayedForms.mapNotNull { catalog.profile(it.id) }).distinctBy { it.id }
        val byId = routes.associateBy { it.id }
        val learned = partner.displayedForms.associateBy { if (it.id == 0) rookie.id else it.id }
        val active = if (partner.isRookieForm) rookie.id else
            partner.equippedForms.firstOrNull { it.active }?.id ?: partner.activeDigievolutionId
        val selected = byId[routeForm] ?: byId[active] ?: rookie
        val prerequisites = routes.associate { profile ->
            profile.id to profile.rules[partner.profileId].orEmpty()
                .filter { it.kind % 4 == 1 || it.kind in 24..31 }
                .map { it.id }.filter { it != profile.id && it in byId }.distinct()
        }
        val ranks = mutableMapOf(rookie.id to 0)
        repeat(routes.size) {
            routes.forEach { profile ->
                val sources = prerequisites.getValue(profile.id)
                if (profile.id !in ranks && sources.all { it in ranks }) {
                    ranks[profile.id] = 1 + (sources.maxOfOrNull(ranks::getValue) ?: 0)
                }
            }
        }
        val levels = routes.groupBy { ranks[it.id] ?: 1 }.toSortedMap()
        val picker = RectF(bounds.left, bounds.top, bounds.right, bounds.top + dp(29f))
        drawPartnerPicker(canvas, picker, partner.profileId) { index ->
            routeMember = snapshot.party[index].profileId
            routeForm = null
            expandedRouteSection = null
            pageScroll = 0f
            invalidate()
        }

        val top = picker.bottom + dp(7f)
        val wide = bounds.width() >= dp(390f)
        val split = if (wide) bounds.left + bounds.width() * .62f else bounds.right
        val compactDetailHeight = if (expandedRouteSection == null) dp(90f)
            else max(dp(126f), (bounds.bottom - top) * .52f)
        val detail = if (wide) RectF(split + dp(7f), top, bounds.right, bounds.bottom)
            else RectF(bounds.left, top, bounds.right, min(bounds.bottom, top + compactDetailHeight))
        drawRouteDetail(canvas, detail, catalog, partner, selected)
        val graph = RectF(bounds.left, if (wide) top else detail.bottom + dp(7f), split, bounds.bottom)
        if (graph.height() <= dp(32f)) return
        drawPanel(canvas, graph, tr("DIGIEVOLUCIONES", "DIGIVOLUTIONS"))
        val viewport = RectF(graph.left + dp(6f), graph.top + dp(25f), graph.right - dp(6f), graph.bottom - dp(5f))
        var y = viewport.top + dp(4f)
        val columns = if (viewport.width() >= dp(260f)) 3 else if (viewport.width() >= dp(145f)) 2 else 1
        val gap = dp(7f)
        val cell = (viewport.width() - gap * (columns - 1)) / columns
        val cards = mutableMapOf<Int, RectF>()
        levels.forEach { (_, forms) ->
            forms.forEachIndexed { index, profile ->
                val x = viewport.left + index % columns * (cell + gap)
                val rowTop = y + index / columns * dp(47f)
                cards[profile.id] = RectF(x, rowTop, x + cell, rowTop + dp(39f))
            }
            y += ((forms.size + columns - 1) / columns) * dp(47f) + dp(6f)
        }
        withScrollablePage(canvas, viewport, y) { _ ->
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1f)
            paint.color = DASH_BORDER
            prerequisites.forEach { (id, sources) ->
                val to = cards.getValue(id)
                sources.forEach { source ->
                    val from = cards.getValue(source)
                    if (from.bottom < to.top) {
                        val bend = (from.bottom + to.top) / 2f
                        canvas.drawLine(from.centerX(), from.bottom, from.centerX(), bend, paint)
                        canvas.drawLine(from.centerX(), bend, to.centerX(), bend, paint)
                        canvas.drawLine(to.centerX(), bend, to.centerX(), to.top, paint)
                    }
                }
            }
            paint.style = Paint.Style.FILL
            routes.forEach { profile ->
                val node = cards.getValue(profile.id)
                if (node.bottom <= viewport.top + pageScroll || node.top >= viewport.bottom + pageScroll) return@forEach
                val isActive = profile.id == active
                val unlocked = profile.id == rookie.id || learned.containsKey(profile.id)
                val border = when {
                    selected.id == profile.id -> WHITE
                    isActive -> BLUE
                    else -> DASH_BORDER
                }
                drawDashboardPlate(canvas, node, if (isActive) DASH_ACTIVE else DASH_TILE, border)
                val textWidth = node.width() - dp(12f)
                val color = if (unlocked) WHITE else MUTED
                drawText(canvas, ellipsize(profile.name, textWidth, dp(10f), true),
                    node.left + dp(6f), node.top + dp(15f), dp(10f), color, true)
                val level = learned[profile.id]?.level
                val state = when {
                    isActive -> tr("Activa", "Active")
                    level != null -> "DV $level"
                    unlocked -> tr("Desbloqueada", "Unlocked")
                    else -> tr("Bloqueada", "Locked")
                }
                drawText(canvas, ellipsize(state, textWidth, dp(8f), false), node.left + dp(6f),
                    node.top + dp(30f), dp(8f), if (isActive) CYAN else color)
                hitInPage(node) {
                    if (selected.id != profile.id) expandedRouteSection = null
                    routeForm = profile.id
                    invalidate()
                }
            }
        }
    }

    private fun drawRouteDetail(
        canvas: Canvas, bounds: RectF, catalog: HarmonyCatalog, partner: DigimonState, profile: HarmonyCatalog.Profile
    ) {
        if (bounds.isEmpty) return
        drawPanel(canvas, bounds, profile.name)
        val left = bounds.left + dp(7f)
        val right = bounds.right - dp(7f)
        val buttonHeight = dp(25f)
        val gap = dp(5f)
        val top = bounds.top + dp(25f)
        val space = max(0f, bounds.bottom - top - buttonHeight * 2 - gap * 4)
        var y = top
        for (section in RouteSection.entries) {
            val button = RectF(left, y, right, min(y + buttonHeight, bounds.bottom - gap))
            val expanded = expandedRouteSection == section
            val label = when (section) {
                RouteSection.REQUIREMENTS -> tr("Ver requisitos ›", "View requirements ›")
                RouteSection.TECHNIQUES -> tr("Ver técnicas ›", "View techniques ›")
            }
            drawDashboardButton(canvas, button, if (expanded) label.removeSuffix("›") + "⌄" else label, expanded) {
                routeForm = profile.id
                expandedRouteSection = if (expanded) null else section
                routeDetailScroll = 0f
                invalidate()
            }
            y = button.bottom + gap
            if (expanded && space > 0f) {
                val text = routeSectionText(catalog, partner, profile, section)
                val lines = text.lineSequence().flatMap { line ->
                    wrappedLines(line, right - left - dp(19f), dp(9f)).asSequence()
                }.toList()
                val stride = dp(13f)
                val contentHeight = lines.size * stride + dp(8f)
                val viewport = RectF(left, y, right, y + min(space, contentHeight))
                drawDashboardPlate(canvas, viewport, DASH_TILE, DASH_BORDER)
                val textViewport = RectF(viewport).apply { inset(dp(3f), dp(2f)) }
                if (!textViewport.isEmpty) {
                    routeDetailViewport = textViewport
                    routeDetailScrollMax = max(0f, contentHeight - viewport.height())
                    routeDetailScroll = routeDetailScroll.coerceIn(0f, routeDetailScrollMax)
                    val saved = canvas.save()
                    canvas.clipRect(textViewport)
                    lines.forEachIndexed { index, line ->
                        val baseline = viewport.top + dp(13f) + index * stride - routeDetailScroll
                        if (baseline >= textViewport.top && baseline - stride < textViewport.bottom) {
                            drawText(canvas, line, textViewport.left + dp(5f), baseline, dp(9f), WHITE)
                        }
                    }
                    canvas.restoreToCount(saved)
                    if (routeDetailScrollMax > 0f) {
                        drawScrollThumb(canvas, textViewport, routeDetailScroll, routeDetailScrollMax)
                    }
                }
                y = viewport.bottom + gap
            }
        }
    }

    private fun routeSectionText(
        catalog: HarmonyCatalog, partner: DigimonState, profile: HarmonyCatalog.Profile, section: RouteSection
    ): String {
        val spanish = language == CompanionLanguage.SPANISH
        val text = catalog.details(partner.profileId, profile.id, spanish).orEmpty()
        val techniqueStart = text.indexOf(if (spanish) "TÉCNICAS (" else "TECHNIQUES (")
        return when (section) {
            RouteSection.REQUIREMENTS -> {
                val requirements = if (techniqueStart >= 0) {
                    text.substring(0, techniqueStart).substringAfter("\n\n").trim()
                } else ""
                requirements.ifBlank { tr("Sin requisitos registrados.", "No requirements recorded.") }
            }
            RouteSection.TECHNIQUES -> if (profile.skills.isEmpty() || techniqueStart < 0) {
                tr("Sin técnicas registradas.", "No techniques recorded.")
            } else text.substring(techniqueStart).trim()
        }
    }

    private fun openDashboardDetail(title: String, text: String) {
        dashboardDetailReturnScroll = pageScroll
        dashboardDetail = title to text
        pageScroll = 0f
        invalidate()
    }

    private fun drawDashboardDetail(canvas: Canvas, bounds: RectF, detail: Pair<String, String>) {
        drawDashboardPlate(canvas, bounds, DASH_PANEL, DASH_BORDER)
        val close = RectF(bounds.right - dp(72f), bounds.top + dp(5f), bounds.right - dp(6f), bounds.top + dp(30f))
        drawDashboardButton(canvas, close, tr("Cerrar", "Close")) {
            dashboardDetail = null
            pageScroll = dashboardDetailReturnScroll
            pageScrollKey = selectedTab
            invalidate()
        }
        drawText(canvas, ellipsize(detail.first, close.left - bounds.left - dp(20f), dp(12f), true),
            bounds.left + dp(10f), bounds.top + dp(22f), dp(12f), CYAN, true)
        val viewport = RectF(bounds.left + dp(10f), bounds.top + dp(36f), bounds.right - dp(10f), bounds.bottom - dp(6f))
        if (viewport.isEmpty) return
        val lines = detail.second.lineSequence().flatMap {
            if (it.isBlank()) sequenceOf("") else wrappedLines(it, viewport.width() - dp(7f), dp(10f)).asSequence()
        }.toList()
        val stride = dp(15f)
        withScrollablePage(canvas, viewport, viewport.top + lines.size * stride, key = PAGE_DETAIL) { _ ->
            lines.forEachIndexed { index, line ->
                drawText(canvas, line, viewport.left, viewport.top + dp(11f) + index * stride, dp(10f), WHITE)
            }
        }
    }

    private fun drawRamProbe(canvas: Canvas, bounds: RectF) {
        withScrollablePage(canvas, bounds) { markBottom ->
            var y = bounds.top
            val header = RectF(bounds.left, y, bounds.right, y + dp(30f))
            drawPanel(canvas, header, tr("SONDA RAM", "RAM PROBE"))
            y = header.bottom + dp(8f)
            val probe = snapshot.ramProbe
            if (probe == null) {
                drawWrapped(
                    canvas,
                    tr(
                        "Arranca una partida. En menú, mapa o viaje rápido se leen 0x8000B200, el widget Flawe y los dispatchers. En combate, 0x80042B1C y 0x800A4460.",
                        "Start a game. Menu, map and fast travel watch 0x8000B200, the Flawe widget and dispatchers. Battle still uses 0x80042B1C and 0x800A4460."
                    ),
                    bounds.left + dp(12f),
                    y,
                    bounds.width() - dp(24f),
                    dp(11f),
                    MUTED,
                    4
                )
                markBottom(y + dp(64f))
                return@withScrollablePage
            }
            val hookLabel = OverlaySignatures.label(probe.hookWord, language != CompanionLanguage.ENGLISH)
            val slotLabel = OverlaySignatures.label(probe.slotWord, language != CompanionLanguage.ENGLISH)
            drawWrapped(
                canvas,
                tr(
                    "${CompanionUiText.scene(language, snapshot.scene)} · 0x80080000 $hookLabel · slot 0x80082CB0 $slotLabel",
                    "${CompanionUiText.scene(language, snapshot.scene)} · 0x80080000 $hookLabel · slot 0x80082CB0 $slotLabel"
                ),
                bounds.left + dp(12f),
                y,
                bounds.width() - dp(24f),
                dp(11f),
                CYAN,
                4
            )
            y += dp(48f)
            if (probe.travelSummary.isNotBlank()) {
                drawWrapped(
                    canvas,
                    probe.travelSummary,
                    bounds.left + dp(12f),
                    y,
                    bounds.width() - dp(24f),
                    dp(10f),
                    WHITE,
                    4
                )
                y += dp(52f)
            }
            if (probe.setupSummary.isNotBlank()) {
                drawWrapped(
                    canvas,
                    tr("Encuentros: ${probe.setupSummary}", "Encounters: ${probe.setupSummary}"),
                    bounds.left + dp(12f),
                    y,
                    bounds.width() - dp(24f),
                    dp(11f),
                    WHITE,
                    3
                )
                y += dp(40f)
            }
            if (probe.changes.isNotEmpty()) {
                drawText(canvas, tr("CAMBIOS", "CHANGES"), bounds.left + dp(12f), y, dp(9f), GREEN, true)
                y += dp(14f)
                probe.changes.take(12).forEach { change ->
                    drawText(
                        canvas,
                        "0x${change.address.toString(16).uppercase()}  ${change.previous} → ${change.current}",
                        bounds.left + dp(12f),
                        y,
                        dp(9f),
                        WHITE,
                        false
                    )
                    y += dp(13f)
                }
                y += dp(6f)
            }
            if (probe.captures.isNotEmpty()) {
                drawText(canvas, tr("CAPTURAS", "CAPTURES"), bounds.left + dp(12f), y, dp(9f), GREEN, true)
                y += dp(14f)
                probe.captures.take(6).forEach { capture ->
                    val flags = buildString {
                        if (capture.hasScreenshot) append(" PNG")
                        if (capture.hasState) append(" STATE")
                    }
                    drawText(
                        canvas,
                        "${capture.stamp}$flags",
                        bounds.left + dp(12f),
                        y,
                        dp(9f),
                        WHITE,
                        false
                    )
                    y += dp(13f)
                }
                drawWrapped(
                    canvas,
                    tr(
                        "También en Descargas/DDW3. El debug solo escribe .txt para no frenar el 2×.",
                        "Also in Downloads/DDW3. Debug writes .txt only so 2× stays smoother."
                    ),
                    bounds.left + dp(12f),
                    y,
                    bounds.width() - dp(24f),
                    dp(9f),
                    MUTED,
                    3
                )
                y += dp(40f)
            }
            if (probe.travelHex.isNotBlank()) {
                drawText(canvas, tr("FLAWE / MAPA", "FLAWE / MAP"), bounds.left + dp(12f), y, dp(9f), CYAN, true)
                y += dp(14f)
                y = drawMonospaceBlock(canvas, probe.travelHex, bounds, y)
                y += dp(10f)
            }
            drawText(canvas, "0x80042B1C", bounds.left + dp(12f), y, dp(9f), CYAN, true)
            y += dp(14f)
            y = drawMonospaceBlock(canvas, probe.setupHex, bounds, y)
            y += dp(10f)
            drawText(canvas, "0x800A4460", bounds.left + dp(12f), y, dp(9f), CYAN, true)
            y += dp(14f)
            y = drawMonospaceBlock(canvas, probe.arenaHex, bounds, y)
            markBottom(y + dp(16f))
        }
    }

    private fun drawMonospaceBlock(canvas: Canvas, text: String, bounds: RectF, startY: Float): Float {
        var y = startY
        text.lineSequence().forEach { line ->
            drawText(canvas, line, bounds.left + dp(10f), y, dp(8f), MUTED, false)
            y += dp(11f)
        }
        return y
    }

    private fun drawFastTravelMenu(canvas: Canvas, bounds: RectF) {
        val close = RectF(bounds.right - dp(78f), bounds.top + dp(6f), bounds.right - dp(10f), bounds.top + dp(28f))
        val heading = tr("VIAJE RÁPIDO · DESTINOS VISITADOS", "FAST TRAVEL · VISITED DESTINATIONS")
        drawPanel(canvas, bounds, ellipsize(heading, close.left - bounds.left - dp(30f), dp(9f), true))
        drawDashboardButton(canvas, close, tr("CERRAR", "CLOSE")) {
            travelMenuOpen = false
            invalidate()
        }
        val openMap = RectF(bounds.left + dp(10f), bounds.top + dp(34f), bounds.right - dp(10f), bounds.top + dp(66f))
        if (snapshot.supportsFastTravel) {
            drawDashboardButton(canvas, openMap, tr("ABRIR PESTAÑA MAPA", "OPEN MAP TAB"), selected = true) {
                travelMenuOpen = false
                actions.onOpenGameMap()
                invalidate()
            }
        }
        val currentIcon = FastTravelCatalog.iconId(snapshot.publicMapId)
        val groups = FastTravelCatalog.groups(
            snapshot.storyStage,
            visitedMaps + snapshot.revealedMapIds,
            snapshot.publicMapId,
            snapshot.publicMapId
        )
        val destinationCount = groups.sumOf { it.destinations.size }
        if (destinationCount > 0) {
            drawText(
                canvas,
                tr("$destinationCount DESTINOS VISITADOS", "$destinationCount VISITED DESTINATIONS"),
                bounds.left + dp(12f),
                openMap.bottom + dp(14f),
                dp(8f),
                MUTED,
                true
            )
        }
        val listTop = openMap.bottom + if (destinationCount > 0) dp(20f) else dp(6f)
        if (!snapshot.supportsFastTravel) {
            drawWrapped(
                canvas,
                tr(
                    "El viaje rápido de Flawe no está disponible en Digimon World 3 USA.",
                    "Flawe fast travel is not available on Digimon World 3 USA."
                ),
                bounds.left + dp(16f),
                listTop + dp(4f),
                bounds.width() - dp(32f),
                dp(10f),
                AMBER,
                3
            )
        } else if (!snapshot.canFastTravel) {
            drawWrapped(
                canvas,
                tr(
                    "El viaje rápido no está disponible durante batallas o eventos.",
                    "Fast travel is unavailable during battles or events."
                ),
                bounds.left + dp(16f),
                listTop + dp(4f),
                bounds.width() - dp(32f),
                dp(10f),
                AMBER,
                3
            )
        } else if (groups.isEmpty()) {
            drawWrapped(
                canvas,
                tr(
                    "Todavía no hay destinos visitados. Explora el campo para añadir localidades, o abre el mapa del juego para el viaje de Flawe's Mod.",
                    "No visited destinations yet. Explore the field to add locations, or open the in-game map for Flawe's Mod travel."
                ),
                bounds.left + dp(16f),
                listTop + dp(4f),
                bounds.width() - dp(32f),
                dp(10f),
                MUTED,
                4
            )
        }
        if (groups.isEmpty()) return
        val destinationTop = if (snapshot.canFastTravel && snapshot.supportsFastTravel) listTop else listTop + dp(58f)
        val viewport = RectF(bounds.left + dp(10f), destinationTop, bounds.right - dp(10f), bounds.bottom - dp(8f))
        if (viewport.isEmpty) return
        val rowHeight = dp(24f)
        val rowGap = dp(4f)
        val groupHeight = dp(16f)
        val listBottom = viewport.top + groups.size * groupHeight + destinationCount * (rowHeight + rowGap) - rowGap
        withScrollablePage(canvas, viewport, listBottom, key = PAGE_FAST_TRAVEL) { _ ->
            var y = viewport.top
            val visibleTop = viewport.top + pageScroll
            val visibleBottom = viewport.bottom + pageScroll
            groups.forEach { group ->
                if (y + groupHeight > visibleTop && y < visibleBottom) {
                    drawText(
                        canvas,
                        "${displayCase(CompanionUiText.server(language, group.server))} · ${displayCase(CompanionUiText.sector(language, group.sector))}",
                        viewport.left + dp(2f),
                        y + dp(12f),
                        dp(8f),
                        CYAN,
                        true
                    )
                }
                y += groupHeight
                for (destination in group.destinations) {
                    val row = RectF(viewport.left, y, viewport.right, y + rowHeight)
                    y += rowHeight + rowGap
                    if (row.bottom <= visibleTop || row.top >= visibleBottom) continue
                    val current = destination.areaId == currentIcon
                    drawDashboardPlate(canvas, row, if (current) DASH_SELECTED else DASH_TILE, if (current) CYAN else DASH_BORDER)
                    val code = "0x${AreaCatalog.hex(destination.areaId)}"
                    val name = displayCase(CompanionUiText.area(language, destination.areaId))
                    val textWidth = row.width() - measureText(code, dp(8f), true) - dp(28f)
                    drawText(canvas, ellipsize(name, textWidth, dp(10f), true),
                        row.left + dp(10f), row.centerY() + dp(4f), dp(10f), WHITE, true)
                    drawText(canvas, code, row.right - dp(10f), row.centerY() + dp(4f), dp(8f), MUTED, true, Paint.Align.RIGHT)
                    if (snapshot.canFastTravel && destination.areaId != currentIcon) {
                        hitInPage(row) {
                            travelMenuOpen = false
                            actions.onFastTravel(destination.areaId)
                            invalidate()
                        }
                    }
                }
            }
        }
    }

    private fun drawMods(canvas: Canvas, bounds: RectF) {
        val cheats = CheatCatalog.all + customCheats
        val count = cheats.count { it.id in enabledCheats }
        val header = RectF(bounds.left, bounds.top, bounds.right, bounds.top + dp(36f))
        drawDashboardPlate(canvas, header, DASH_PANEL, DASH_BORDER)
        val add = RectF(header.right - min(dp(184f), header.width() * .51f), header.top + dp(4f),
            header.right - dp(5f), header.bottom - dp(4f))
        val title = tr("Mods y códigos PAL", "Mods and PAL codes")
        drawText(canvas, ellipsize(title, add.left - header.left - dp(16f), dp(11f), true),
            header.left + dp(9f), header.centerY() + dp(4f), dp(11f), WHITE, true)
        drawDashboardButton(canvas, add, tr("Añadir mod personalizado", "Add custom mod"), true) { actions.onAddCustomCheat() }

        val list = RectF(bounds.left, header.bottom + dp(7f), bounds.right, bounds.bottom)
        if (list.height() < dp(35f)) return
        val label = "${tr("MODS ACTIVOS", "ACTIVE MODS")} · $count"
        drawPanel(canvas, list, label)
        val viewport = RectF(list.left + dp(7f), list.top + dp(26f), list.right - dp(7f), list.bottom - dp(7f))
        val rowHeight = dp(48f)
        val stride = rowHeight + dp(5f)
        val listBottom = viewport.top + max(0f, (cheats.size - 1) * stride + rowHeight)
        withScrollablePage(canvas, viewport, listBottom) { _ ->
            cheats.forEachIndexed { index, cheat ->
                val y = viewport.top + index * stride
                val row = RectF(viewport.left + dp(1f), y + dp(1f), viewport.right - dp(7f), y + rowHeight)
                if (row.bottom <= viewport.top + pageScroll || row.top >= viewport.bottom + pageScroll) return@forEachIndexed
                val enabled = cheat.id in enabledCheats
                drawDashboardPlate(canvas, row, if (enabled) DASH_SELECTED else DASH_TILE, DASH_BORDER)
                val toggle = RectF(row.right - dp(63f), row.top + dp(11f), row.right - dp(8f), row.bottom - dp(10f))
                drawDashboardButton(canvas, toggle, if (enabled) "ON" else "OFF", enabled) {
                    actions.onCheatToggle(cheat.id, !enabled)
                }
                val custom = cheat.id.startsWith("custom_")
                val textRight = if (custom) {
                    val remove = RectF(toggle.left - dp(33f), toggle.top, toggle.left - dp(5f), toggle.bottom)
                    drawDashboardButton(canvas, remove, "✕") { actions.onRemoveCustomCheat(cheat.id) }
                    remove.left
                } else toggle.left
                val textLeft = row.left + dp(10f)
                val textWidth = textRight - textLeft - dp(6f)
                val detail = if (custom) cheat.code else CompanionUiText.cheatDetail(language, cheat)
                drawText(canvas, ellipsize(CompanionUiText.cheatLabel(language, cheat), textWidth, dp(11f), true),
                    textLeft, row.top + dp(19f), dp(11f), WHITE, true)
                drawText(canvas, ellipsize(detail, textWidth, dp(8f), false),
                    textLeft, row.top + dp(35f), dp(8f), MUTED)
            }
        }
    }

    private fun withScrollablePage(
        canvas: Canvas,
        viewport: RectF,
        knownBottom: Float? = null,
        key: String = selectedTab,
        draw: ((Float) -> Unit) -> Unit
    ) {
        if (pageScrollKey != key) {
            pageScroll = 0f
            pageScrollKey = key
        }
        pageViewport = viewport
        var contentBottom = knownBottom ?: viewport.top
        if (knownBottom != null) pageScroll = pageScroll.coerceIn(0f, max(0f, knownBottom - viewport.bottom))
        canvas.save()
        canvas.clipRect(viewport)
        canvas.translate(0f, -pageScroll)
        draw { bottom -> contentBottom = max(contentBottom, bottom) }
        canvas.restore()
        pageScrollMax = max(0f, contentBottom - viewport.bottom)
        pageScroll = pageScroll.coerceIn(0f, pageScrollMax)
        if (pageScrollMax > 0f) {
            drawScrollThumb(canvas, viewport)
        }
    }

    private fun hitContent(bounds: RectF, action: () -> Unit) {
        val localViewport = localHitViewport
        if (localViewport != null) {
            val screen = RectF(bounds.left, bounds.top - localHitOffset, bounds.right, bounds.bottom - localHitOffset)
            if (screen.bottom > localViewport.top && screen.top < localViewport.bottom) {
                hitTargets += RectF(screen.left, max(screen.top, localViewport.top), screen.right, min(screen.bottom, localViewport.bottom)) to action
            }
        } else if (pageViewport != null) {
            hitInPage(bounds, action)
        } else {
            hitTargets += bounds to action
        }
    }

    private fun hitInPage(bounds: RectF, action: () -> Unit) {
        val viewport = pageViewport ?: return
        val screen = RectF(bounds.left, bounds.top - pageScroll, bounds.right, bounds.bottom - pageScroll)
        if (screen.bottom <= viewport.top || screen.top >= viewport.bottom) return
        val clipped = RectF(
            screen.left,
            max(screen.top, viewport.top),
            screen.right,
            min(screen.bottom, viewport.bottom)
        )
        if (clipped.height() > 0f) {
            hitTargets += clipped to action
        }
    }

    private fun fittedBitmapRect(available: RectF, srcW: Float, srcH: Float): RectF {
        if (srcW <= 0f || srcH <= 0f) return available
        val scale = min(available.width() / srcW, available.height() / srcH)
        val width = srcW * scale
        val height = srcH * scale
        val left = available.centerX() - width / 2f
        val top = available.centerY() - height / 2f
        return RectF(left, top, left + width, top + height)
    }

    private fun drawScrollThumb(canvas: Canvas, viewport: RectF, offset: Float = pageScroll, maximum: Float = pageScrollMax) {
        val trackHeight = viewport.height()
        val thumbHeight = max(dp(24f), trackHeight * trackHeight / (trackHeight + maximum))
        val travel = trackHeight - thumbHeight
        val thumbTop = viewport.top + if (maximum > 0f) travel * (offset / maximum) else 0f
        paint.color = Color.argb(170, 31, 213, 242)
        canvas.drawRoundRect(
            RectF(viewport.right - dp(4f), thumbTop, viewport.right - dp(1f), thumbTop + thumbHeight),
            dp(2f),
            dp(2f),
            paint
        )
    }

    private fun bitmap(resourceId: Int): Bitmap = BitmapFactory.decodeResource(resources, resourceId)

    private fun transparentSprite(resourceId: Int): Bitmap = PartnerSprites.transparentSprite(resources, resourceId)

    private fun drawPanel(canvas: Canvas, bounds: RectF, title: String, titleAlign: Paint.Align = Paint.Align.LEFT) {
        if (selectedTab in styledTabs) {
            drawDashboardPlate(canvas, bounds, DASH_PANEL, DASH_BORDER)
            if (title.isNotBlank() && bounds.height() >= dp(22f)) {
                val label = ellipsize(title, bounds.width() - dp(20f), dp(9f), true)
                val right = min(bounds.right - dp(5f), bounds.left + measureText(label, dp(9f), true) + dp(30f))
                paint.color = DASH_BANNER
                dashboardOutline.rewind()
                dashboardOutline.moveTo(bounds.left + dp(6f), bounds.top + dp(3f))
                dashboardOutline.lineTo(right, bounds.top + dp(3f))
                dashboardOutline.lineTo(right - dp(8f), bounds.top + dp(21f))
                dashboardOutline.lineTo(bounds.left + dp(6f), bounds.top + dp(21f))
                dashboardOutline.close()
                canvas.drawPath(dashboardOutline, paint)
                drawText(canvas, label, bounds.left + dp(10f), bounds.top + dp(16f), dp(9f), CYAN, true)
            }
            return
        }
        paint.style = Paint.Style.FILL
        paint.color = PANEL
        canvas.drawRoundRect(bounds, dp(7f), dp(7f), paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1f)
        paint.color = CYAN_DARK
        canvas.drawRoundRect(bounds, dp(7f), dp(7f), paint)
        paint.style = Paint.Style.FILL
        val titleX = when (titleAlign) {
            Paint.Align.CENTER -> bounds.centerX()
            Paint.Align.RIGHT -> bounds.right - dp(10f)
            else -> bounds.left + dp(10f)
        }
        val titleSize = fitTextSize(title, dp(9f), bounds.width() - dp(20f))
        drawText(canvas, title, titleX, bounds.top + dp(19f), titleSize, CYAN, true, titleAlign)
    }

    private fun drawBar(canvas: Canvas, x: Float, y: Float, width: Float, height: Float, fraction: Float, color: Int) {
        paint.color = Color.rgb(10, 31, 39)
        canvas.drawRoundRect(RectF(x, y, x + width, y + height), height / 2, height / 2, paint)
        paint.color = color
        canvas.drawRoundRect(RectF(x, y, x + width * fraction.coerceIn(0f, 1f), y + height), height / 2, height / 2, paint)
    }

    private fun drawDashboardPlate(canvas: Canvas, bounds: RectF, fill: Int, border: Int) {
        if (bounds.isEmpty) return
        val cut = min(dp(5f), min(bounds.width(), bounds.height()) / 3f)
        dashboardOutline.rewind()
        dashboardOutline.moveTo(bounds.left + cut, bounds.top)
        dashboardOutline.lineTo(bounds.right - cut, bounds.top)
        dashboardOutline.lineTo(bounds.right, bounds.top + cut)
        dashboardOutline.lineTo(bounds.right, bounds.bottom - cut)
        dashboardOutline.lineTo(bounds.right - cut, bounds.bottom)
        dashboardOutline.lineTo(bounds.left + cut, bounds.bottom)
        dashboardOutline.lineTo(bounds.left, bounds.bottom - cut)
        dashboardOutline.lineTo(bounds.left, bounds.top + cut)
        dashboardOutline.close()
        paint.style = Paint.Style.FILL
        paint.color = fill
        canvas.drawPath(dashboardOutline, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1f)
        paint.color = border
        canvas.drawPath(dashboardOutline, paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawDashboardButton(canvas: Canvas, bounds: RectF, label: String, selected: Boolean = false, onClick: () -> Unit) {
        if (bounds.isEmpty) return
        drawDashboardPlate(canvas, bounds, if (selected) CYAN else DASH_TILE, if (selected) CYAN else DASH_BORDER)
        val text = ellipsize(label, bounds.width() - dp(6f), dp(9f), true)
        drawText(canvas, text, bounds.centerX(), bounds.centerY() + dp(3f), dp(9f),
            if (selected) BACKGROUND else WHITE, true, Paint.Align.CENTER)
        hitContent(bounds, onClick)
    }

    private fun drawPixelBitmap(canvas: Canvas, bitmap: Bitmap, bounds: RectF, maxSize: Float) {
        val scale = min(min(bounds.width() / bitmap.width, bounds.height() / bitmap.height), maxSize / max(bitmap.width, bitmap.height))
        val drawWidth = bitmap.width * scale
        val drawHeight = bitmap.height * scale
        val destination = RectF(
            bounds.centerX() - drawWidth / 2f,
            bounds.centerY() - drawHeight / 2f,
            bounds.centerX() + drawWidth / 2f,
            bounds.centerY() + drawHeight / 2f
        )
        paint.isFilterBitmap = false
        canvas.drawBitmap(bitmap, null, destination, paint)
        paint.isFilterBitmap = true
    }

    private fun formatNumber(value: Long): String = numberFormat.format(value)

    private fun drawGrid(canvas: Canvas) {
        paint.color = Color.rgb(4, 27, 36)
        paint.strokeWidth = dp(.7f)
        val step = dp(34f)
        var x = 0f
        while (x < width) { canvas.drawLine(x, 0f, x, height.toFloat(), paint); x += step }
        var y = 0f
        while (y < height) { canvas.drawLine(0f, y, width.toFloat(), y, paint); y += step }
    }

    private fun displayCase(text: String): String =
        text.uppercase(language.locale)

    private fun prepareTextPaint(size: Float, color: Int, bold: Boolean, align: Paint.Align) {
        paint.style = Paint.Style.FILL
        paint.strokeWidth = 0f
        paint.isAntiAlias = true
        paint.isSubpixelText = true
        paint.color = color
        paint.textSize = size
        paint.textAlign = align
        paint.textLocale = language.locale
        paint.typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun measureText(text: String, size: Float, bold: Boolean): Float {
        prepareTextPaint(size, Color.WHITE, bold, Paint.Align.LEFT)
        return paint.measureText(text)
    }

    private fun ellipsize(text: String, maxWidth: Float, size: Float, bold: Boolean): String {
        if (measureText(text, size, bold) <= maxWidth) return text
        val ellipsis = "…"
        var end = text.length
        while (end > 0 && measureText(text.substring(0, end) + ellipsis, size, bold) > maxWidth) {
            end--
        }
        return if (end <= 0) ellipsis else text.substring(0, end) + ellipsis
    }

    private fun fitTextSize(text: String, size: Float, maxWidth: Float): Float {
        val measured = measureText(text, size, true)
        return if (measured > maxWidth && maxWidth > 0f) size * maxWidth / measured else size
    }

    private fun drawText(canvas: Canvas, text: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT) {
        prepareTextPaint(size, color, bold, align)
        canvas.drawText(text, x, y, paint)
    }

    private fun drawWrapped(canvas: Canvas, text: String, x: Float, y: Float, maxWidth: Float, size: Float, color: Int, maxLines: Int) {
        wrappedLines(text, maxWidth, size).take(maxLines).forEachIndexed { index, line ->
            drawText(canvas, line, x, y + index * size * 1.35f, size, color)
        }
    }

    private fun wrappedLines(text: String, maxWidth: Float, size: Float): List<String> {
        if (language == CompanionLanguage.CHINESE) {
            prepareTextPaint(size, Color.WHITE, false, Paint.Align.LEFT)
            val iterator = java.text.BreakIterator.getLineInstance(language.locale)
            val lines = mutableListOf<String>()
            for (paragraph in text.lineSequence()) {
                iterator.setText(paragraph)
                var start = iterator.first()
                var end = start
                var next = iterator.next()
                while (next != java.text.BreakIterator.DONE) {
                    if (end > start && paint.measureText(paragraph, start, next) > maxWidth) {
                        lines += paragraph.substring(start, end).trim()
                        start = end
                    }
                    end = next
                    next = iterator.next()
                }
                if (end > start) lines += paragraph.substring(start, end).trim()
            }
            return lines
        }
        val words = text.replace('\n', ' ').split(Regex("\\s+")).filter(String::isNotBlank)
        val lines = mutableListOf<String>()
        var current = ""
        prepareTextPaint(size, Color.WHITE, false, Paint.Align.LEFT)
        for (word in words) {
            val proposed = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(proposed) <= maxWidth) current = proposed else {
                if (current.isNotEmpty()) lines += current
                current = word
            }
        }
        if (current.isNotEmpty()) lines += current
        return lines
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                gestureDragging = false
                draggingRouteDetail = routeDetailViewport?.contains(event.x, event.y) == true
                gestureStartY = event.y
                lastTouchY = event.y
                activeBattleScroll = when {
                    selectedTab == GameMode.BATTLE.name && battleTeamViewport?.contains(event.x, event.y) == true -> 1
                    selectedTab == GameMode.BATTLE.name && battleEnemyViewport?.contains(event.x, event.y) == true -> 2
                    else -> 0
                }
                noteCompanionActivity()
            }
            MotionEvent.ACTION_MOVE -> {
                val slop = ViewConfiguration.get(context).scaledTouchSlop
                if (abs(event.y - gestureStartY) > slop) {
                    gestureDragging = true
                }
                val delta = lastTouchY - event.y
                lastTouchY = event.y
                if (gestureDragging && applyScroll(delta)) {
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                if (!gestureDragging) {
                    hitTargets.lastOrNull { it.first.contains(event.x, event.y) }?.second?.invoke()
                    performClick()
                }
                gestureDragging = false
            }
            MotionEvent.ACTION_CANCEL -> gestureDragging = false
        }
        return true
    }

    private fun applyScroll(delta: Float): Boolean {
        if (delta == 0f) return false
        return when {
            draggingRouteDetail -> {
                val next = (routeDetailScroll + delta).coerceIn(0f, routeDetailScrollMax)
                if (next == routeDetailScroll) false else {
                    routeDetailScroll = next
                    true
                }
            }
            activeBattleScroll == 1 -> {
                val next = (battleTeamScroll + delta).coerceIn(0f, battleTeamScrollMax)
                if (next == battleTeamScroll) false else {
                    battleTeamScroll = next
                    true
                }
            }
            activeBattleScroll == 2 -> {
                val next = (battleEnemyScroll + delta).coerceIn(0f, battleEnemyScrollMax)
                if (next == battleEnemyScroll) false else {
                    battleEnemyScroll = next
                    true
                }
            }
            pageViewport != null && pageScrollMax > 0f -> {
                val next = (pageScroll + delta).coerceIn(0f, pageScrollMax)
                if (next == pageScroll) false else {
                    pageScroll = next
                    true
                }
            }
            else -> false
        }
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun dp(value: Float) = value * resources.displayMetrics.density

    private enum class RouteSection { REQUIREMENTS, TECHNIQUES }

    companion object {
        private val BACKGROUND = Color.rgb(2, 10, 16)
        private val PANEL = Color.rgb(4, 24, 33)
        private val PANEL_INNER = Color.rgb(6, 35, 46)
        private val CYAN = Color.rgb(31, 213, 242)
        private val CYAN_DARK = Color.rgb(10, 91, 112)
        private val WHITE = Color.rgb(228, 246, 250)
        private val MUTED = Color.rgb(111, 158, 175)
        private val GREEN = Color.rgb(86, 220, 118)
        private val BLUE = Color.rgb(38, 155, 241)
        private val RED = Color.rgb(232, 88, 88)
        private val AMBER = Color.rgb(244, 181, 61)
        private const val TAB_MODS = "MODS"
        private const val TAB_RAM = "RAM"
        private const val TAB_ROUTES = "ROUTES"
        private const val PAGE_FAST_TRAVEL = "FAST_TRAVEL"
        private const val PAGE_DETAIL = "DETAIL"
        private const val PANE_TEAM = "TEAM"
        private const val PANE_ENEMIES = "ENEMIES"
        private val styledTabs = setOf(GameMode.EXPLORATION.name, GameMode.BATTLE.name, GameMode.MANAGEMENT.name, TAB_ROUTES, TAB_MODS)
        private val DASH_PANEL = Color.rgb(19, 37, 58)
        private val DASH_TILE = Color.rgb(22, 47, 68)
        private val DASH_BORDER = Color.rgb(85, 124, 158)
        private val DASH_BANNER = Color.rgb(35, 63, 87)
        private val DASH_SELECTED = Color.rgb(19, 58, 77)
        private val DASH_ACTIVE = Color.rgb(21, 69, 128)
    }
}
