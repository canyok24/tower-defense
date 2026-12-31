package com.toasteralley.emberwatch.ui

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.toasteralley.emberwatch.BuildConfig
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.AutoRestart
import com.toasteralley.emberwatch.core.BulkPanel
import com.toasteralley.emberwatch.core.Clock
import com.toasteralley.emberwatch.core.SystemClock
import com.toasteralley.emberwatch.core.DebugGate
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.RunRewards
import com.toasteralley.emberwatch.core.GameAchievement
import com.toasteralley.emberwatch.core.GameEvent
import com.toasteralley.emberwatch.core.GameEvents
import com.toasteralley.emberwatch.core.Ancient
import com.toasteralley.emberwatch.core.HeadlessRunner
import com.toasteralley.emberwatch.core.LiveStatsPolicy
import com.toasteralley.emberwatch.core.RunRecord
import com.toasteralley.emberwatch.core.StatsPanelState
import com.toasteralley.emberwatch.core.StatsRecovery
import com.toasteralley.emberwatch.core.StatsReport
import com.toasteralley.emberwatch.core.StatsSession
import com.toasteralley.emberwatch.core.BackgroundTally
import com.toasteralley.emberwatch.core.BackgroundPlay
import com.toasteralley.emberwatch.core.BackgroundRunHost
import com.toasteralley.emberwatch.core.RunRegistry
import com.toasteralley.emberwatch.core.RunSettlement
import com.toasteralley.emberwatch.service.BackgroundPlayService
import com.toasteralley.emberwatch.core.addRunEndEmber
import com.toasteralley.emberwatch.debug.DebugTools
import com.toasteralley.emberwatch.debug.InGameDebug
import com.toasteralley.emberwatch.game.GameView

/** One run. Ember is banked into the save every few seconds and on exit. */
class GameActivity : AppCompatActivity(), GameView.Listener, StatsPanelView.Host {
    private val app get() = EmberwatchApp.instance
    private val save get() = app.save
    private lateinit var engine: GameEngine
    private lateinit var view: GameView
    private lateinit var pausePanel: LinearLayout
    private lateinit var rootFrame: FrameLayout
    private lateinit var progressionPanel: ProgressionPanel
    private lateinit var autoPanel: LinearLayout
    private lateinit var autoText: android.widget.TextView
    /** Pending Auto Restart after the tower fell; null when locked, switched off, cancelled or already restarted. */
    private var countdown: AutoRestart.Countdown? = null
    /** Clock for the restart countdown (tests inject a fake one). */
    internal var restartClock: Clock = SystemClock
    private var isStopped = true
    private val autoTicker = object : Runnable {
        override fun run() { pollAutoRestart(); if (countdown != null) handler.postDelayed(this, 250) }
    }
    private val handler = Handler(Looper.getMainLooper())
    private var finished = false
    private var lastReward: com.toasteralley.emberwatch.core.StageReward? = null
    private val banker = object : Runnable {
        override fun run() {
            bank()
            // A finished Research Bay level (e.g. an Overdrive line) applies to the live run immediately.
            if (app.tickResearch()) synchronized(engine) { engine.refreshFromSave(app.emberMultiplier()) }
            handler.postDelayed(this, 5000)
        }
    }

    // ---- Stats panel / Live stats ----
    private lateinit var statsPanel: StatsPanelView
    private val panelState = StatsPanelState()
    private var headless: HeadlessRunner? = null
    private val bgTally = BackgroundTally()
    /** Polls at 10 Hz; [StatsPanelState.tryRefresh] throttles real rebuilds to ~2/s (Live ON only). */
    private val statsTicker = object : Runnable {
        override fun run() {
            if (!panelState.isOpen) return
            if (panelState.tryRefresh(save.liveStats, android.os.SystemClock.uptimeMillis())) statsPanel.refresh()
            if (save.liveStats) handler.postDelayed(this, 100)
        }
    }
    /** While backgrounded with Live stats ON: bank and re-snapshot every 5 s. */
    private val backgroundBanker = object : Runnable {
        override fun run() {
            if (headless?.isRunning != true) return
            bank(); snapshotRun(); persist()
            handler.postDelayed(this, 5000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.navigationBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        // A run parked with the Ghost Garrison host (we were destroyed while away) is picked up again.
        val parked = RunRegistry.reclaim()
        val adopt = parked?.takeIf { it.engine.stage == save.selectedStage }
        if (parked != null && adopt == null) abandonParked(parked)
        // Mid-run pause-to-hub: "RESUME RUN" on the Main Menu brings the paused run back (exact live engine in
        // the same process, or rebuilt from the saved JSON snapshot after a process restart).
        val resumedPaused = if (adopt == null && intent?.getBooleanExtra(EXTRA_RESUME_PAUSED, false) == true)
            com.toasteralley.emberwatch.core.PausedRunManager.takeForResume(save, { st -> app.newEngine(st) }, app.emberMultiplier()) else null
        engine = adopt?.engine ?: resumedPaused ?: newEngine(save.selectedStage)
        if (resumedPaused == null && adopt == null && com.toasteralley.emberwatch.core.PausedRunManager.hasPausedRun(save)) {
            // A fresh run started some other way replaces any stale paused run.
            com.toasteralley.emberwatch.core.PausedRunManager.clear(save)
        }
        RunRegistry.liveEngine = engine
        view = GameView(this, engine).also { it.listener = this }
        pausePanel = buildPausePanel()
        val root = FrameLayout(this)
        rootFrame = root
        root.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(pausePanel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        statsPanel = StatsPanelView(this, this).apply { visibility = android.view.View.GONE }
        root.addView(statsPanel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        progressionPanel = ProgressionPanel(this, onPurchase = { synchronized(engine) { engine.refreshFromSave(app.emberMultiplier()) } },
            persist = { persist() })
        root.addView(progressionPanel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        autoPanel = buildAutoPanel()
        root.addView(autoPanel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(48) })
        setContentView(root)
        // Blessings: top-edge "Blessing Ready" pill, Blessings button and choice modal.
        com.toasteralley.emberwatch.ui.BlessingsUi.attach(this, root, { engine }, { persist() })
        edgeToEdge(statsPanel)
        StatsSession.current = engine.runStats
        if (adopt != null) { applyHandoff(adopt); BackgroundPlayService.stop(this) } else save.lifetime.markPlayed()
        if (BackgroundPlay.isActive(save)) BackgroundPlayService.requestNotificationPermission(this)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (progressionPanel.isOpen) { progressionPanel.close(); return }
                if (panelState.isOpen) { closeStats(); return }
                synchronized(engine) {
                    if (engine.gameOver) { onReturnToMenu(); return }
                    engine.paused = !engine.paused
                    syncPausePanel()
                }
            }
        })
    }

    /**
     * In-run pause menu: only the "PAUSED" title, Resume and Abandon Run (1.3.60).
     * Translucent black scrim (~60% opacity) so the battlefield shows through; content sits
     * proportionally above center via weighted spacers (top 0.32 / bottom 0.68) so every
     * phone and tablet lands in the same relative spot without a fixed dp offset.
     */
    private fun buildPausePanel(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setBackgroundColor(0x99000000.toInt())   // ~60% opaque black — battlefield peeks through
        visibility = android.view.View.GONE
        tag = "pausePanel"
        // Proportional spacers: top weight 0.32, bottom 0.68 → content ~16% above vertical mid.
        addView(View(this@GameActivity).apply { tag = "pauseTopSpacer" },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.32f))
        val content = LinearLayout(this@GameActivity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            tag = "pauseContent"
            addView(label("PAUSED", 28f, Palette.EMBER, bold = true).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(16)) })
            addView(emberButton("Resume") { resumeRun() }.apply { tag = "Resume"; textSize = 16f },
                LinearLayout.LayoutParams(dp(280), ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
            // Mid-run pause-to-hub: pause and keep this run, go to the Main Menu (Workshop, Research Bay, ...).
            addView(emberButton("Emberwatch") { pauseToHub() }.apply { tag = "Emberwatch"; textSize = 16f },
                LinearLayout.LayoutParams(dp(280), ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(18) })
            addView(emberButton("Abandon Run") { onQuit() }.apply { tag = "Abandon Run"; textSize = 16f },
                LinearLayout.LayoutParams(dp(280), ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(18) })
        }
        addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(View(this@GameActivity).apply { tag = "pauseBottomSpacer" },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.68f))
    }

    private fun resumeRun() {
        synchronized(engine) { engine.paused = false }
        pausePanel.visibility = android.view.View.GONE
    }
    private fun syncPausePanel() {
        // A pause caused by the Stats panel (Live stats OFF) does not show the pause menu.
        val show = synchronized(engine) { engine.paused && !engine.gameOver } && !panelState.pausedByPanel
        pausePanel.visibility = if (show) android.view.View.VISIBLE else android.view.View.GONE
    }
    override fun onPausedChanged(paused: Boolean) { syncPausePanel() }
    override fun onPauseToHub() { pauseToHub() }

    override fun onResume() {
        super.onResume(); view.resume(); handler.postDelayed(banker, 5000)
        // Mid-run Enhancement / perk / research / workshop buys happen in screens
        // opened from the pause menu; re-resolve so the live run picks them up.
        synchronized(engine) { engine.refreshFromSave(app.emberMultiplier()) }
        syncPausePanel()
    }
    override fun onPause() {
        super.onPause()
        // Live stats ON: the run keeps going (headless after onStop). OFF: pause as before.
        view.pause(pauseEngine = BackgroundPlay.pauseWhenBackgrounded(save) || finished)
        handler.removeCallbacks(banker); bank()
    }

    override fun onStart() {
        super.onStart()
        isStopped = false
        stopHeadless()
        returnFromGarrison()
    }

    override fun onStop() {
        super.onStop()
        bank()
        if (!finished && !suspendedToHub) snapshotRun()
        persist()
        isStopped = true
        startHeadlessIfBackgrounded()
    }

    /** Live stats ON + app backgrounded + run in progress: step the run headless and tally what it earns. */
    private fun startHeadlessIfBackgrounded() {
        if (suspendedToHub) return   // parked with "Emberwatch": the run stays paused on the hub
        if (BackgroundPlay.isActive(save)) { parkInGarrison(); return }
        val over = synchronized(engine) { engine.gameOver }
        if (!finished && !over && !LiveStatsPolicy.pauseWhenBackgrounded(save.liveStats)) {
            synchronized(engine) { bgTally.begin(engine.runStats.wavesCleared, engine.runStats.emberEarned, System.currentTimeMillis()) }
            headless = HeadlessRunner(engine) { handler.post { if (!finished) endRun() } }.also { it.start() }
            handler.postDelayed(backgroundBanker, 5000)
        }
    }

    override fun onDestroy() {
        cancelAutoRestart()
        stopHeadless()
        handler.removeCallbacks(statsTicker)
        // A run parked with the Ghost Garrison host keeps its stats session; the host still owns the engine.
        if (!RunRegistry.isParked && StatsSession.current === engine.runStats) StatsSession.current = null
        if (RunRegistry.liveEngine === engine && (isFinishing || !RunRegistry.isParked)) RunRegistry.liveEngine = null
        super.onDestroy()
    }

    private fun stopHeadless() {
        handler.removeCallbacks(backgroundBanker)
        headless?.stop(); headless = null
        if (bgTally.isActive) synchronized(engine) {
            bgTally.end(engine.runStats.wavesCleared, engine.runStats.emberEarned, System.currentTimeMillis(), engine.runStats.r4)
        }
    }

    /** Saves the in-progress run as a lifetime snapshot so a killed process loses nothing. */
    private fun snapshotRun() {
        synchronized(engine) {
            StatsRecovery.snapshot(save, engine.runStats, System.currentTimeMillis(), engine.time, engine.cash, engine.wave)
        }
    }

    // ---- Ghost Garrison (background play) ----

    /**
     * The app is leaving the screen with Ghost Garrison active: hand the live run (or a pending Auto Restart
     * countdown) to a [BackgroundRunHost] that keeps stepping the same engine, and start the foreground service
     * that keeps the process alive. A run the player paused by hand stays paused.
     */
    private fun parkInGarrison() {
        val c = countdown
        val pending = finished && c != null && !c.cancelled
        val live = !finished && synchronized(engine) { !engine.paused }
        if (!live && !pending) return
        val limit = BackgroundPlay.limitMs(save) ?: return
        handler.removeCallbacks(autoTicker); countdown = null
        RunRegistry.park(BackgroundRunHost(
            save = save, engine = engine, engineFactory = { st -> app.newEngine(st) }, persist = { app.persist() },
            clock = restartClock, limitMs = limit, initialCountdown = if (pending) c else null,
            finished = finished, lastReward = lastReward))
        BackgroundPlayService.start(this)
    }

    /** Back on screen: take the run back from the host (it may be a brand-new Auto Restart run) and show it. */
    private fun returnFromGarrison() {
        val h = RunRegistry.reclaim() ?: return
        BackgroundPlayService.stop(this)
        applyHandoff(h)
    }

    private fun applyHandoff(h: BackgroundRunHost.Handoff) {
        finished = h.finished; lastReward = h.lastReward
        if (h.engine !== engine) {
            view.pause(pauseEngine = false)
            rootFrame.removeView(view)
            engine = h.engine
            RunRegistry.liveEngine = engine
            view = GameView(this, engine).also { it.listener = this }
            rootFrame.addView(view, 0, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            StatsSession.current = engine.runStats
        }
        val c = h.countdown
        if (finished && c != null && !c.cancelled && !c.fired) {
            countdown = c
            autoText.text = c.text()
            autoPanel.visibility = android.view.View.VISIBLE
            handler.removeCallbacks(autoTicker); handler.post(autoTicker)
        }
        syncPausePanel()
    }

    /** A parked run for a different stage than the player now picked: end it as an abandoned run. */
    private fun abandonParked(h: BackgroundRunHost.Handoff) {
        BackgroundPlayService.stop(this)
        synchronized(h.engine) { h.engine.paused = false }
        RunSettlement.settle(save, h.engine, System.currentTimeMillis())
        if (StatsSession.current === h.engine.runStats) StatsSession.current = null
        app.persist()
    }

    // ---- Stats panel ----
    fun openStats() {
        if (panelState.isOpen) return
        val live = save.liveStats
        synchronized(engine) {
            if (panelState.open(live, engine.paused)) engine.paused = true
        }
        syncPausePanel()
        statsPanel.tab = StatsPanelView.Tab.RUN
        statsPanel.visibility = android.view.View.VISIBLE
        panelState.tryRefresh(live, android.os.SystemClock.uptimeMillis())
        statsPanel.refresh()                  // OFF: this is the frozen snapshot
        handler.removeCallbacks(statsTicker)
        if (live) handler.postDelayed(statsTicker, 100)
    }

    fun closeStats() {
        if (!panelState.isOpen) return
        handler.removeCallbacks(statsTicker)
        val resume = panelState.close()
        if (resume) synchronized(engine) { if (!engine.gameOver) engine.paused = false }
        statsPanel.visibility = android.view.View.GONE
        syncPausePanel()
    }

    override fun onStatsRequested() { openStats() }
    override fun onMessage(msg: String) { android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show() }
    override fun onCloseRequested() { closeStats() }
    override fun runPage(): StatsPage = synchronized(engine) {
        val r = engine.runStats
        val ctx = StatsUi.context(app, save.liveStats, engine.wave, engine.cash, r.dps.current(), inProgress = !engine.gameOver)
        StatsPage(StatsReport.coreRun(r), StatsReport.run(r, save.lifetime, ctx))
    }
    override fun lifetimePage(): StatsPage = synchronized(engine) {
        StatsUi.lifetimePage(save.lifetime, StatsUi.context(app, save.liveStats, engine.wave, engine.cash))
    }
    override fun history(): List<RunRecord> = synchronized(engine) { save.lifetime.history.toList() }
    override fun subtitle(): String {
        val (w, paused) = synchronized(engine) { engine.wave to engine.paused }
        return "Stage ${engine.stage} · Wave $w · " + when {
            finished -> "run over"
            save.liveStats && !paused -> "Live (updates 2×/s)"
            else -> "Paused snapshot"
        }
    }

    /** Serialises the save under the engine lock: the run mutates lifetime stats (Enemy Codex) as it steps. */
    private fun persist() = synchronized(engine) { app.persist() }

    private fun bank() {
        synchronized(engine) { save.ember += engine.takeUnbankedEmber() }
        drainStoneEvents()
        persist()
    }

    /** Applies Mithril events raised by the engine (boss kills) and shows a small "Mithril +N" toast. */
    private fun drainStoneEvents() {
        val n = RunSettlement.drainStones(save, engine, countInRun = !finished)
        if (n > 0) { persist(); android.widget.Toast.makeText(this, "Mithril +$n", android.widget.Toast.LENGTH_SHORT).show() }
    }

    /** True once this run was parked with the "Emberwatch" button; it must not be settled or snapshotted again. */
    private var suspendedToHub = false

    /**
     * "Emberwatch" in the pause menu: banks earnings, parks the live run (in memory + JSON fallback in the save)
     * and returns to the Main Menu WITHOUT ending or abandoning the run.
     */
    fun pauseToHub() {
        if (finished || suspendedToHub) return
        if (synchronized(engine) { engine.gameOver }) { onReturnToMenu(); return }
        cancelAutoRestart()
        stopHeadless()
        bank()
        com.toasteralley.emberwatch.core.PausedRunManager.pauseToHub(save, engine)
        suspendedToHub = true
        persist()
        finish()
    }

    private fun endRun() {
        if (finished) return
        // The run is over (fell or abandoned): any paused-run snapshot is stale.
        com.toasteralley.emberwatch.core.PausedRunManager.clear(save)
        drainStoneEvents()                    // in-run Mithril counts toward this run's stats
        finished = true
        stopHeadless()
        lastReward = RunSettlement.settle(save, engine, System.currentTimeMillis())
        lastReward?.stones?.takeIf { it > 0 }?.let { android.widget.Toast.makeText(this, "Mithril +$it", android.widget.Toast.LENGTH_SHORT).show() }
        persist()
        if (synchronized(engine) { engine.gameOver }) beginAutoRestart()
    }

    override fun onRunEnded() { endRun() }

    override fun onRiftLeap(toast: String) {
        if (toast.isNotEmpty()) android.widget.Toast.makeText(this, toast, android.widget.Toast.LENGTH_SHORT).show()
    }

    override fun onReturnToMenu() {
        cancelAutoRestart()
        endRun()
        lastReward?.takeIf { it.diamonds > 0 || it.ember > 0 }?.let {
            android.widget.Toast.makeText(this, "Stage ${engine.stage} milestones: +${it.diamonds} ◆, +${it.ember} Ember" +
                (if (it.bountyBonus > 0) ", +${"%.1f".format(it.bountyBonus * 100)}% Ember forever" else ""), android.widget.Toast.LENGTH_LONG).show()
        }
        finish()
    }

    override fun onQuit() {
        cancelAutoRestart()
        synchronized(engine) { engine.paused = false }
        endRun(); finish()
    }

    // ---- Auto Restart ----
    private fun newEngine(stage: Int) = app.newEngine(stage)

    private fun buildAutoPanel(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        tag = "autoRestartPanel"; visibility = android.view.View.GONE
        background = roundedBg(0xE6121212.toInt(), Palette.EMBER, dp(12).toFloat())
        setPadding(dp(14), dp(8), dp(14), dp(8))
        autoText = label("", 17f, Palette.TEXT, bold = true).apply { tag = "autoRestartText"; gravity = Gravity.CENTER }
        addView(autoText)
        addView(LinearLayout(this@GameActivity).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            addView(emberButton("Cancel") { cancelAutoRestart() }.apply { tag = "autoRestartCancel"; contentDescription = "Cancel auto restart"; minHeight = dp(48); minimumHeight = dp(48) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8) })
            addView(emberButton("Restart now") { restartNow() }.apply { tag = "autoRestartNow"; contentDescription = "Restart now"; minHeight = dp(48); minimumHeight = dp(48) })
        })
    }

    /** The tower fell: if Auto Restart is researched and on, show "Auto restart in m:ss" with Cancel / Restart now. */
    private fun beginAutoRestart() {
        countdown = AutoRestart.begin(save, restartClock)
        val c = countdown ?: return
        autoText.text = c.text()
        autoPanel.visibility = android.view.View.VISIBLE
        handler.removeCallbacks(autoTicker); handler.post(autoTicker)
    }

    fun cancelAutoRestart() {
        countdown?.cancel(); countdown = null
        handler.removeCallbacks(autoTicker)
        if (::autoPanel.isInitialized) autoPanel.visibility = android.view.View.GONE
    }

    /** Fires the restart when the countdown is due; otherwise refreshes the label. */
    fun pollAutoRestart() {
        val c = countdown ?: return
        if (c.poll()) restartRun() else autoText.text = c.text()
    }

    fun restartNow() { val c = countdown ?: return; if (c.fireNow()) restartRun() }

    /** Pending Auto Restart label ("Auto restart in 0:25"), or null when none is pending. */
    fun autoRestartText(): String? = countdown?.text()

    /**
     * Starts a fresh run on the SAME stage in this activity (works while the app is backgrounded, where a new
     * activity could not be launched). The old run was already recorded by [endRun]; the new one gets its own
     * [RunStats], so each auto-restarted run lands in History like any other.
     */
    private fun restartRun() {
        countdown = null
        handler.removeCallbacks(autoTicker)
        autoPanel.visibility = android.view.View.GONE
        if (panelState.isOpen) closeStats()
        stopHeadless()
        val stage = engine.stage
        view.pause(pauseEngine = false)
        rootFrame.removeView(view)
        if (StatsSession.current === engine.runStats) StatsSession.current = null
        engine = newEngine(stage)
        finished = false; lastReward = null
        view = GameView(this, engine).also { it.listener = this }
        rootFrame.addView(view, 0, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        StatsSession.current = engine.runStats
        save.lifetime.markPlayed()
        if (isStopped) {
            // Backgrounded: Live stats ON keeps stepping the new run headless; OFF holds it paused.
            if (LiveStatsPolicy.pauseWhenBackgrounded(save.liveStats)) synchronized(engine) { engine.paused = true }
            else startHeadlessIfBackgrounded()
        }
        syncPausePanel()
    }

    override fun debugAvailable() = BuildConfig.DEBUG && DebugTools.AVAILABLE

    override fun onDebugSpeedsUnlocked() {
        if (!DebugGate.speedHoldUnlock(BuildConfig.DEBUG, debugAvailable())) return
        persist()
        onMessage("All game speeds unlocked (debug)")
    }

    override fun onDebugGesture() {
        if (!DebugGate.canOpen(debugAvailable(), true)) return
        DebugTools.openInGame(this, object : InGameDebug {
            override fun skipWaves(n: Int) = synchronized(engine) { engine.debugSkipWaves(n) }
            override fun jumpToWave(n: Int) = synchronized(engine) { engine.debugJumpToWave(n) }
            override fun spawnBoss() { synchronized(engine) { engine.debugSpawnBoss() } }
            override fun godMode() = engine.godMode
            override fun setGodMode(on: Boolean) { engine.godMode = on; save.debugGodMode = on; persist() }
            override fun addCash(amount: Double) = synchronized(engine) { engine.debugAddCash(amount) }
            override fun heal() = synchronized(engine) { engine.debugHeal() }
            override fun resume() { resumeRun() }
            override fun openStats() { this@GameActivity.openStats() }
            override fun ancientNames() = Ancient.active.map { it.label }
            override fun triggerAncient(index: Int) = synchronized(engine) { engine.debugTrigger(Ancient.active[index], forceUnlock = true) }
        })
    }

    companion object {
        /** Intent extra set by the Main Menu "RESUME RUN" button. */
        const val EXTRA_RESUME_PAUSED = "resumePausedRun"
    }
}
