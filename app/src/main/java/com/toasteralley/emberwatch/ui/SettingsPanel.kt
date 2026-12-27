package com.toasteralley.emberwatch.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import com.toasteralley.emberwatch.BuildConfig
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.AutoRestart
import com.toasteralley.emberwatch.core.BackgroundPlay
import com.toasteralley.emberwatch.service.BackgroundPlayService
import com.toasteralley.emberwatch.core.LifetimeStats
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.core.SaveData

/** The Settings rows, shared by [SettingsActivity] and the main-menu pop-up [SettingsPanel]. */
object SettingsRows {
    interface Sink {
        fun row(title: String, desc: String, action: String, onClick: () -> Unit)
        fun note(text: String)
        fun rebuild()
    }

    fun build(a: Activity, s: Sink, onProgressReset: () -> Unit = {}) {
        val app = EmberwatchApp.instance
        val save = app.save
        s.row("Restore purchases", "Re-sync owned packs from Google Play", "Restore") { app.billing.restorePurchasesAsync(true) }
        s.row("Reset progress", "Wipes Ember, upgrades, research and waves. Purchases are never wiped.", "Reset") {
            AlertDialog.Builder(a).setTitle("Reset all progress?")
                .setMessage("Your store purchases stay owned.")
                .setPositiveButton("Reset") { _, _ -> resetProgress(save); app.persist()
                // A live / background run must not keep its cached Ember multiplier from before the reset.
                com.toasteralley.emberwatch.core.ProgressionReset.refreshLiveRuns(app.emberMultiplier())
                s.rebuild()
                // Host (main menu hub) refreshes right away, while the settings pop-up is still open.
                onProgressReset() }
                .setNegativeButton("Cancel", null).show().styleTileDialog()
        }
        s.row("Live stats: ${if (save.liveStats) "ON" else "OFF"}",
            if (save.liveStats) "The run keeps going while the Stats panel is open (updates 2×/s) and while the app is in the background."
            else "Opening Stats pauses the run and shows a snapshot. Leaving the app pauses the run.",
            if (save.liveStats) "Turn off" else "Turn on") {
            save.liveStats = !save.liveStats; app.persist(); s.rebuild()
        }
        if (AutoRestart.isUnlocked(save)) {
            s.row("Auto restart: ${if (save.autoRestart) "ON" else "OFF"}",
                "After the tower falls, the run restarts on the same stage in ${AutoRestart.delayText(AutoRestart.delayMs(save)!!)} (Cancel or Restart now on the results screen).",
                if (save.autoRestart) "Turn off" else "Turn on") { save.autoRestart = !save.autoRestart; app.persist(); s.rebuild() }
        } else s.note("Auto restart is locked: research AUTO RESTART in the Research Bay (MAIN tab).")
        if (BackgroundPlay.isUnlocked(save)) {
            s.row("Background play: ${if (save.backgroundPlay) "ON" else "OFF"}",
                "Ghost Garrison: when you leave the app the run keeps playing for up to ${BackgroundPlay.limitText(BackgroundPlay.limitMs(save)!!)} " +
                    "with a small \"Emberwatch is running\" notification (uses battery). Off: leaving the app pauses the run.",
                if (save.backgroundPlay) "Turn off" else "Turn on") {
                save.backgroundPlay = !save.backgroundPlay; app.persist()
                if (save.backgroundPlay) BackgroundPlayService.requestNotificationPermission(a)
                s.rebuild()
            }
        } else s.note("Background play is locked: research GHOST GARRISON in the Research Bay (MAIN tab).")
        s.row("Reset statistics", "Clears lifetime stats, history and the Enemy Codex. Progress is untouched.", "Reset") {
            AlertDialog.Builder(a).setTitle("Reset statistics?")
                .setMessage("Lifetime totals, records, run history and the Enemy Codex are cleared.")
                .setPositiveButton("Reset") { _, _ ->
                    // Start Date stays: it records when the player first started the game.
                    val started = save.lifetime.gameStartedAtMs
                    save.lifetime = LifetimeStats().also { if (started > 0L) it.gameStartedAtMs = started }; save.pendingLifetime = null
                    save.lifetime.markPlayed(); app.persist(); s.rebuild()
                }
                .setNegativeButton("Cancel", null).show().styleTileDialog()
        }
        s.note("Emberwatch ${BuildConfig.VERSION_NAME}")
    }

    fun resetProgress(save: SaveData) {
        val fresh = SaveData()
        save.ember = fresh.ember; save.diamonds = 0; save.bestWave = 0; save.totalRuns = 0
        save.selectedStage = 1; save.legacyUnlockedStage = 1
        save.stageBestWave.clear(); save.stageMilestonesClaimed.clear()
        save.workshop.clear(); save.workshopEmberUnlocks.clear(); save.perks.clear(); save.research.clear()
        save.masteries.clear(); save.activeMastery.clear()
        // Mithril, Ancients and Mithril event awards are kept: Mithril can be bought with real money.
        save.activeResearch.clear(); save.enhancement = 0
    }
}

/**
 * Settings as a pop-up panel over the main menu: dimmed scrim, outlined card, X in the corner.
 * Closes with the X, back (host calls [close]) or a tap outside the card.
 */
@SuppressLint("ViewConstructor")
class SettingsPanel(
    private val activity: Activity,
    private val onProgressReset: () -> Unit = {},
    private val onClosed: () -> Unit = {},
) : FrameLayout(activity) {
    private val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, activity.dp(8)) }
    private val card: LinearLayout
    val isOpen get() = visibility == View.VISIBLE

    init {
        tag = "settingsPanel"
        visibility = View.GONE
        setBackgroundColor(Palette.WS_SCRIM)
        isClickable = true
        setOnClickListener { close() }                                // tap outside the card
        card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            tag = "settingsCard"
            isClickable = true                                        // taps on the card don't close
            background = roundedBg(Palette.WS_CARD, Palette.ROW_BORDER, activity.dp(14).toFloat())
            setPadding(activity.dp(16), activity.dp(10), activity.dp(16), activity.dp(14))
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(activity.label("Settings", 20f, Palette.EMBER, bold = true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(activity.label("✕", 20f, Palette.TEXT).apply {
                    tag = "settingsClose"; contentDescription = "Close settings"
                    gravity = Gravity.CENTER; minWidth = activity.dp(44); minHeight = activity.dp(44)
                    setOnClickListener { close() }
                })
            })
            addView(ScrollView(activity).apply { addView(list) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        addView(card, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
            val m = activity.dp(20); setMargins(m, activity.dp(48), m, activity.dp(48))
        })
    }

    fun open() { rebuild(); visibility = View.VISIBLE }
    fun close() { if (!isOpen) return; visibility = View.GONE; onClosed() }

    fun rebuild() {
        list.removeAllViews()
        SettingsRows.build(activity, object : SettingsRows.Sink {
            override fun row(title: String, desc: String, action: String, onClick: () -> Unit) { list.addView(activity.row(title, desc, action, true, onClick = onClick)) }
            override fun note(text: String) { list.addView(activity.label(text, 13f, Palette.TEXT_DIM).apply { setPadding(0, activity.dp(8), 0, 0) }) }
            override fun rebuild() = this@SettingsPanel.rebuild()
        }, onProgressReset)
    }
}
