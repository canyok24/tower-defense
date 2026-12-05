package com.toasteralley.emberwatch.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.toasteralley.emberwatch.BuildConfig
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.R
import com.toasteralley.emberwatch.core.DebugGate
import com.toasteralley.emberwatch.core.NumberFormat
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.core.SecretGesture
import com.toasteralley.emberwatch.core.StageDefinitions
import com.toasteralley.emberwatch.core.StageMithril
import com.toasteralley.emberwatch.core.Stages
import com.toasteralley.emberwatch.debug.DebugTools
import kotlinx.coroutines.launch

/**
 * Hub: title, an always-visible single-stage selector (up/down arrows; only the
 * selected stage is shown, with its reward multiplier, best wave and a Milestones link), and a single Battle button
 * that starts the selected unlocked stage immediately.
 * The gear opens Settings as a pop-up panel on this screen. A Research Bay button under Battle
 * opens the Research Bay pop-up. A bottom bar (always visible) has five tabs, left to right:
 * ASSAULT, SHIELD, LEDGER, ULTIMATES, ENHANCEMENTS; each opens its panel as a pop-up with a bulk-buy selector.
 *
 * Hidden management override (debug builds only): hold the gear icon for 2 s, then tap
 * the EMBERWATCH title 5 times within 3 s.
 */
class MainMenuActivity : AppCompatActivity() {
    private val app get() = EmberwatchApp.instance
    private val save get() = app.save
    private val gesture = SecretGesture()
    private lateinit var content: LinearLayout
    private var gearDownAt = 0L
    private lateinit var settingsPanel: SettingsPanel
    private lateinit var progressionBar: ProgressionBar
    private lateinit var progressionPanel: ProgressionPanel

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundResource(R.drawable.menu_background)
        }
        val top = FrameLayout(this)
        val gear = ImageButton(this).apply {
            setImageResource(R.drawable.ic_settings); background = null
            contentDescription = getString(R.string.settings)
            tag = "gear"
            setOnTouchListener { v, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> gearDownAt = System.currentTimeMillis()
                    MotionEvent.ACTION_UP -> {
                        val held = System.currentTimeMillis() - gearDownAt
                        if (held >= SecretGesture.LONG_PRESS_MS && DebugTools.AVAILABLE) gesture.onSettingsHeld(held)
                        else v.performClick()
                    }
                }
                true
            }
            setOnClickListener { settingsPanel.open() }
        }
        top.addView(gear, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.END))
        root.addView(top)
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        // The content scrolls on short phones; the bottom bar below it never does.
        val homeScroll = ScrollView(this).apply { isFillViewport = true; isVerticalScrollBarEnabled = false; tag = "homeScroll"; addView(content) }
        root.addView(homeScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        progressionBar = ProgressionBar(this) { progressionPanel.open(it.panel) }
        root.addView(progressionBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val frame = FrameLayout(this)
        frame.addView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        settingsPanel = SettingsPanel(this) { build() }
        frame.addView(settingsPanel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        progressionPanel = ProgressionPanel(this, onClosed = { build() })
        frame.addView(progressionPanel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(frame)
        // Do not edgeToEdge(root): that would inset the whole column and pinch the
        // bottom bar. Pad the gear row and the scrolling content; the bar stays
        // full-bleed and pads its own tab content for cutouts / gesture insets.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val i = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            top.setPadding(dp(20) + i.left, dp(8) + i.top, dp(20) + i.right, 0)
            homeScroll.setPadding(dp(20) + i.left, 0, dp(20) + i.right, 0)
            progressionBar.applyEdgeInsets(i.left, i.right, i.bottom)
            insets
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (settingsPanel.isOpen) { settingsPanel.close(); return }
                if (progressionPanel.isOpen) { progressionPanel.close(); return }
                isEnabled = false; onBackPressedDispatcher.onBackPressed(); isEnabled = true
            }
        })
        lifecycleScope.launch { app.billing.owned.collect { build() } }
    }

    override fun onResume() {
        super.onResume()
        app.tickResearch()
        app.billing.restorePurchasesAsync()
        build()
    }

    private fun build() {
        content.removeAllViews()
        val title = label(getString(R.string.menu_title), 40f, Palette.CORAL, bold = true).apply {
            gravity = Gravity.CENTER; letterSpacing = 0.12f; setPadding(0, dp(24), 0, dp(16))
            tag = "title"
            setOnClickListener {
                if (DebugGate.canOpen(BuildConfig.DEBUG && DebugTools.AVAILABLE, gesture.onTitleTap())) DebugTools.openMenu(this@MainMenuActivity)
            }
        }
        content.addView(title)
        addStageSelector()
        val unlocked = Stages.isUnlocked(save, save.selectedStage, app.bypassGates)
        content.addView(emberButton(if (unlocked) getString(R.string.battle) else "Locked", unlocked) { battle() }.apply {
            textSize = 20f; tag = "battle"
            contentDescription = if (unlocked) getString(R.string.battle) else "Battle, locked"
            background = roundedBg(
                if (unlocked) Palette.CORAL_DIM else Palette.BG_PANEL,
                if (unlocked) Palette.CORAL else Palette.STEEL,
                dp(12).toFloat(),
            )
        }, LinearLayout.LayoutParams(dp(280), dp(60)).apply { topMargin = dp(16) })
        // Research Bay: its own clearly visible button right under Battle (not a bar tab).
        val running = save.activeResearch.size
        content.addView(label("RESEARCH BAY" + if (running > 0) "  ·  $running running" else "", 16f, Palette.TEXT, bold = true).apply {
            gravity = Gravity.CENTER; tag = "research"; contentDescription = "Open Research Bay"
            letterSpacing = 0.06f
            isClickable = true; isFocusable = true
            background = roundedBg(0xFF22384A.toInt(), Palette.STEEL_LIGHT, dp(12).toFloat())
            setOnClickListener { progressionPanel.open(com.toasteralley.emberwatch.core.BulkPanel.RESEARCH) }
        }, LinearLayout.LayoutParams(dp(280), dp(52)).apply { topMargin = dp(12) })
    }

    /** Battle starts the selected unlocked stage at once: no dialog, no stage or wave sheet. */
    private fun battle() {
        val n = save.selectedStage.coerceIn(1, StageDefinitions.STAGE_COUNT)
        if (!Stages.isUnlocked(save, n, app.bypassGates)) return
        save.selectedStage = n
        app.persist()
        startActivity(Intent(this, GameActivity::class.java))
    }

    /**
     * A single-stage selector above Battle: only the current stage is shown, with up/down
     * arrows (no wrap). Locked stages can be stepped to; they are dimmed and Battle is disabled.
     */
    private fun addStageSelector() {
        val count = StageDefinitions.STAGE_COUNT
        if (save.selectedStage !in 1..count) { save.selectedStage = save.selectedStage.coerceIn(1, count); app.persist() }
        val s = save.selectedStage
        val unlocked = Stages.isUnlocked(save, s, app.bypassGates)
        val def = StageDefinitions.get(s)

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; tag = "stageSelector" }
        val title = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            addView(label("STAGE $s", 22f, if (unlocked) Palette.TEXT else Palette.TEXT_DIM, bold = true).apply {
                gravity = Gravity.CENTER; tag = "stageLabel"; letterSpacing = 0.08f
                contentDescription = "Stage $s" + if (unlocked) "" else ", locked"
                isSelected = true
                alpha = if (unlocked) 1f else 0.45f
            })
            addView(label(StageDefinitions.rewardMultiplierLabel(s), 13f, if (unlocked) Palette.STEEL_LIGHT else Palette.TEXT_DIM).apply {
                gravity = Gravity.CENTER; tag = "stageReward"
                alpha = if (unlocked) 1f else 0.45f
            })
        }
        row.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val arrows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        arrows.addView(stageArrow("▲", "stageUp", "Next stage", enabled = s < count) { selectStage(s + 1) })
        arrows.addView(stageArrow("▼", "stageDown", "Previous stage", enabled = s > 1) { selectStage(s - 1) })
        row.addView(arrows)
        content.addView(row, LinearLayout.LayoutParams(dp(260), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8); gravity = Gravity.CENTER_HORIZONTAL
        })

        val info = if (!unlocked) {
            "Stage $s unlocks at wave ${def.unlockWave} on Stage ${s - 1} (best ${Stages.best(save, s - 1)})"
        } else buildString {
            append("best wave ${Stages.best(save, s)} / ${def.fullRewardWave} · HP x${NumberFormat.compact(def.hpMult)}")
        }
        content.addView(label(info, 12f, if (unlocked) Palette.TEXT_DIM else Palette.CORAL).apply {
            gravity = Gravity.CENTER; tag = "stageInfo"; setPadding(0, dp(6), 0, 0)
        })
        content.addView(label("Milestones ›", 13f, Palette.STEEL_LIGHT, bold = true).apply {
            gravity = Gravity.CENTER; tag = "milestones"; contentDescription = "Stage $s milestones"
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setOnClickListener { showStageMilestones(save.selectedStage) }
        })
    }

    private fun selectStage(n: Int) {
        if (n !in 1..StageDefinitions.STAGE_COUNT) return
        save.selectedStage = n
        app.persist()
        build()
    }

    /** Outline arrow, at least 48 dp, dimmed when it would wrap past stage 1 or 5. */
    private fun stageArrow(glyph: String, tag: String, description: String, enabled: Boolean, onClick: () -> Unit) =
        label(glyph, 16f, if (enabled) Palette.TEXT else Palette.TEXT_DIM, bold = true).apply {
            gravity = android.view.Gravity.CENTER
            this.tag = tag
            contentDescription = description
            isEnabled = enabled
            isClickable = enabled
            isFocusable = enabled
            alpha = if (enabled) 1f else 0.35f
            minWidth = dp(48); minimumWidth = dp(48)
            minHeight = dp(48); minimumHeight = dp(48)
            background = roundedBg(0x00000000, if (enabled) Palette.STEEL_LIGHT else Palette.STEEL, dp(10).toFloat())
            if (enabled) setOnClickListener { onClick() }
        }

    /** Milestone table for [stage] (from the Milestones link). Read-only; Battle is on the main screen. */
    private fun showStageMilestones(stage: Int) {
        val def = StageDefinitions.get(stage)
        val best = Stages.best(save, stage)
        val body = buildString {
            append("Best cleared: $best / ${def.fullRewardWave}\n\n")
            append("GEMS, EMBER & BONUS\n")
            for (m in def.milestones) {
                val mark = if (best >= m.wave) "✓" else " "
                val bonus = if (m.reward.bountyBonus > 0) ", +${"%.0f".format(m.reward.bountyBonus * 100)}% Ember" else ""
                append("$mark  Wave ${m.wave}:  ${m.reward.diamonds} Gems,  ${m.reward.ember} Ember$bonus\n")
            }
            append("\nMITHRIL  (once each; ${StageMithril.total(stage)} if completed)\n")
            for ((w, amt) in StageMithril.entries(stage)) {
                val mark = if (StageMithril.isClaimed(save, stage, w) || best >= w) "✓" else " "
                append("$mark  Wave $w:  $amt Mithril\n")
            }
        }
        val view = ScrollView(this).apply {
            addView(TextView(this@MainMenuActivity).apply {
                text = body
                textSize = 14f
                setTextColor(Palette.TEXT)
                setPadding(dp(20), dp(8), dp(20), dp(8))
                setTextIsSelectable(true)
            })
        }
        AlertDialog.Builder(this)
            .setTitle("Stage $stage milestones")
            .setView(view)
            .setPositiveButton("Close", null)
            .show()
    }
}
