package com.digitaladventure.dw2003.ui

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.view.Display
import android.view.WindowManager
import com.digitaladventure.dw2003.data.CheatSpec
import com.digitaladventure.dw2003.data.CompanionLanguage
import com.digitaladventure.dw2003.model.GameSnapshot

class CompanionPresentation(
    outerContext: Context,
    display: Display,
    actions: DashboardActions
) : Presentation(outerContext, display) {
    private val dashboard = DigiviceDashboardView(context, actions)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        setContentView(dashboard)
    }

    fun submitSnapshot(snapshot: GameSnapshot) = dashboard.submitSnapshot(snapshot)
    fun setIvySprites(idle: Bitmap?, fishing: Bitmap?) {
        dashboard.ivySprite = idle
        dashboard.ivyFishingSprite = fishing
    }
    fun setControlsVisible(visible: Boolean) { dashboard.controlsVisible = visible }
    fun setGameHudVisible(visible: Boolean) { dashboard.gameHudVisible = visible }
    fun setQuickBar(
        muted: Boolean,
        fastForward: Boolean,
        stateAvailable: Boolean,
        scale: BattleScale,
        filter: VideoFilter = VideoFilter.ANTIALIAS_PLUS
    ) {
        dashboard.quickMuted = muted
        dashboard.quickFastForward = fastForward
        dashboard.quickStateAvailable = stateAvailable
        dashboard.battleScale = scale
        dashboard.videoFilter = filter
    }
    fun setModsEnabled(enabled: Boolean) { dashboard.modsEnabled = enabled }
    fun setRamProbeEnabled(enabled: Boolean) { dashboard.ramProbeEnabled = enabled }
    fun setEnabledCheats(ids: Set<String>) { dashboard.enabledCheats = ids }
    fun setCustomCheats(items: List<CheatSpec>) { dashboard.customCheats = items }
    fun setVisitedMaps(ids: Set<Int>) { dashboard.visitedMaps = ids }
    fun setLanguage(value: CompanionLanguage) { dashboard.language = value }
    fun setIdleGuard(mode: CompanionIdleMode, delay: CompanionIdleDelay) {
        dashboard.idleMode = mode
        dashboard.idleDelay = delay
    }
}
