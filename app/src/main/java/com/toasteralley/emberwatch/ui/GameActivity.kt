package com.toasteralley.emberwatch.ui

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.toasteralley.emberwatch.BuildConfig
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.DebugGate
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.RunRewards
import com.toasteralley.emberwatch.core.GameAchievement
import com.toasteralley.emberwatch.core.GameEvent
import com.toasteralley.emberwatch.core.GameEvents
import com.toasteralley.emberwatch.core.Ultimate
import com.toasteralley.emberwatch.debug.DebugTools
import com.toasteralley.emberwatch.debug.InGameDebug
import com.toasteralley.emberwatch.game.GameView

/** One run. Ember is banked into the save every few seconds and on exit. */
class GameActivity : AppCompatActivity(), GameView.Listener {
    private val app get() = EmberwatchApp.instance
    private val save get() = app.save
    private lateinit var engine: GameEngine
    private lateinit var view: GameView
    private lateinit var pausePanel: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private var finished = false
    private var lastReward: com.toasteralley.emberwatch.core.StageReward? = null
    private val banker = object : Runnable {
        override fun run() { bank(); handler.postDelayed(this, 5000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.navigationBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        engine = GameEngine(
            save = save,
            ultimates = com.toasteralley.emberwatch.core.UltimateLoadout.from(save),
            emberMultiplier = app.emberMultiplier(),
            stage = save.selectedStage,
            enhancementLevel = save.enhancement,
            startWave = DebugGate.startWave(BuildConfig.DEBUG, save),
            godMode = DebugGate.godMode(BuildConfig.DEBUG, save),
            bypassGates = app.bypassGates,
        )
        view = GameView(this, engine).also { it.listener = this }
        pausePanel = buildPausePanel()
        val root = FrameLayout(this)
        root.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(pausePanel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                synchronized(engine) {
                    if (engine.gameOver) { onReturnToMenu(); return }
                    engine.paused = !engine.paused
                    syncPausePanel()
                }
            }
        })
    }

    /** In-run progression menu. The run stays paused while these screens are open and after returning. */
    private fun buildPausePanel(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setBackgroundColor(0xCC0B0E13.toInt())
        visibility = android.view.View.GONE
        tag = "pausePanel"
        val list = LinearLayout(this@GameActivity).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        list.addView(label("PAUSED", 28f, Palette.CORAL, bold = true).apply { gravity = Gravity.CENTER; setPadding(0, dp(24), 0, dp(16)) })
        fun item(title: String, cls: Class<*>?) {
            list.addView(emberButton(title) {
                if (cls == null) resumeRun()
                else startActivity(Intent(this@GameActivity, cls))
            }.apply { tag = title; textSize = 16f }, LinearLayout.LayoutParams(dp(280), ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        }
        item("Resume", null)
        item("Workshop", WorkshopActivity::class.java)
        item("Research Bay", ResearchActivity::class.java)
        item("Research", MasteryActivity::class.java)
        item("Ultimates", UltimatesActivity::class.java)
        item("Gem Perks", PerksActivity::class.java)
        item("Enhancement", EnhancementActivity::class.java)
        item("Store", StoreActivity::class.java)
        item("Settings", SettingsActivity::class.java)
        list.addView(emberButton("Abandon run") { onQuit() }.apply { tag = "Abandon run" },
            LinearLayout.LayoutParams(dp(280), ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(18) })
        addView(ScrollView(this@GameActivity).apply { addView(list) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun resumeRun() {
        synchronized(engine) { engine.paused = false }
        pausePanel.visibility = android.view.View.GONE
    }
    private fun syncPausePanel() {
        val show = synchronized(engine) { engine.paused && !engine.gameOver }
        pausePanel.visibility = if (show) android.view.View.VISIBLE else android.view.View.GONE
    }
    override fun onPausedChanged(paused: Boolean) { syncPausePanel() }

    override fun onResume() {
        super.onResume(); view.resume(); handler.postDelayed(banker, 5000)
        // Mid-run Enhancement / perk / research / workshop buys happen in screens
        // opened from the pause menu; re-resolve so the live run picks them up.
        synchronized(engine) { engine.refreshFromSave(app.emberMultiplier()) }
        syncPausePanel()
    }
    override fun onPause() { super.onPause(); view.pause(); handler.removeCallbacks(banker); bank() }

    private fun bank() {
        synchronized(engine) { save.ember += engine.takeUnbankedEmber() }
        drainStoneEvents()
        app.persist()
    }

    /** Applies Mithril events raised by the engine (boss kills) and shows a small "Mithril +N" toast. */
    private fun drainStoneEvents() {
        val events = synchronized(engine) { engine.stoneEvents.toList().also { engine.stoneEvents.clear() } }
        if (events.isEmpty()) return
        var n = GameEvents.handleAll(save, events)
        if (events.any { it is GameEvent.BossKill }) n += GameEvents.handle(save, GameEvent.Achievement(GameAchievement.FIRST_BOSS))
        if (n > 0) { app.persist(); android.widget.Toast.makeText(this, "Mithril +$n", android.widget.Toast.LENGTH_SHORT).show() }
    }

    private fun endRun() {
        if (finished) return
        finished = true
        synchronized(engine) {
            save.ember += engine.takeUnbankedEmber()
            save.gems += engine.runGems
            lastReward = RunRewards.applyRunEnd(save, engine.wave, engine.stage)
        }
        drainStoneEvents()
        lastReward?.stones?.takeIf { it > 0 }?.let { android.widget.Toast.makeText(this, "Mithril +$it", android.widget.Toast.LENGTH_SHORT).show() }
        app.persist()
    }

    override fun onRunEnded() { endRun() }

    override fun onReturnToMenu() {
        endRun()
        lastReward?.takeIf { it.diamonds > 0 || it.ember > 0 }?.let {
            android.widget.Toast.makeText(this, "Stage ${engine.stage} milestones: +${it.diamonds} ◆, +${it.ember} Ember" +
                (if (it.bountyBonus > 0) ", +${"%.1f".format(it.bountyBonus * 100)}% Ember forever" else ""), android.widget.Toast.LENGTH_LONG).show()
        }
        finish()
    }

    override fun onQuit() {
        synchronized(engine) { engine.paused = false }
        endRun(); finish()
    }

    override fun debugAvailable() = BuildConfig.DEBUG && DebugTools.AVAILABLE

    override fun onDebugGesture() {
        if (!DebugGate.canOpen(debugAvailable(), true)) return
        DebugTools.openInGame(this, object : InGameDebug {
            override fun skipWaves(n: Int) = synchronized(engine) { engine.debugSkipWaves(n) }
            override fun jumpToWave(n: Int) = synchronized(engine) { engine.debugJumpToWave(n) }
            override fun spawnBoss() { synchronized(engine) { engine.debugSpawnBoss() } }
            override fun godMode() = engine.godMode
            override fun setGodMode(on: Boolean) { engine.godMode = on; save.debugGodMode = on; app.persist() }
            override fun addCash(amount: Double) = synchronized(engine) { engine.debugAddCash(amount) }
            override fun heal() = synchronized(engine) { engine.debugHeal() }
            override fun resume() { resumeRun() }
            override fun ultimateNames() = Ultimate.entries.map { it.label }
            override fun triggerUltimate(index: Int) = synchronized(engine) { engine.debugTrigger(Ultimate.entries[index], forceUnlock = true) }
        })
    }
}
