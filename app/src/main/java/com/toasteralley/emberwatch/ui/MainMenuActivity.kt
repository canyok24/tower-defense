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
import androidx.lifecycle.lifecycleScope
import com.toasteralley.emberwatch.BuildConfig
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.R
import com.toasteralley.emberwatch.core.DebugGate
import com.toasteralley.emberwatch.core.NumberFormat
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.core.SecretGesture
import com.toasteralley.emberwatch.core.StageDefinitions
import com.toasteralley.emberwatch.core.Stages
import com.toasteralley.emberwatch.debug.DebugTools
import kotlinx.coroutines.launch

/**
 * Hub: title, balances, an always-visible stage selector (Stage 1-5 chips with best wave and a
 * Milestones link), and a single Battle button that starts the selected stage immediately.
 * The gear opens Settings as a pop-up panel on this screen. A Workshop button under Battle
 * opens the ASSAULT / SHIELD / LEDGER pop-up.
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
    private lateinit var workshopPanel: WorkshopPanel
    /** Small note under the chips (unlock condition after tapping a locked stage). */
    private var stageNote: String? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundResource(R.drawable.menu_background)
            setPadding(dp(20), dp(8), dp(20), dp(4))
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
        root.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val frame = FrameLayout(this)
        frame.addView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        settingsPanel = SettingsPanel(this) { build() }
        frame.addView(settingsPanel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        workshopPanel = WorkshopPanel(this) { build() }
        frame.addView(workshopPanel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(frame)
        edgeToEdge(root)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (settingsPanel.isOpen) { settingsPanel.close(); return }
                if (workshopPanel.isOpen) { workshopPanel.close(); return }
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
            gravity = Gravity.CENTER; letterSpacing = 0.12f; setPadding(0, dp(24), 0, 0)
            tag = "title"
            setOnClickListener {
                if (DebugGate.canOpen(BuildConfig.DEBUG && DebugTools.AVAILABLE, gesture.onTitleTap())) DebugTools.openMenu(this@MainMenuActivity)
            }
        }
        content.addView(title)
        content.addView(label(getString(R.string.menu_subtitle), 15f, Palette.STEEL_LIGHT).apply { gravity = Gravity.CENTER })
        val now = System.currentTimeMillis()
        content.addView(label("Best wave ${save.bestWave} · Ember ${NumberFormat.compact(save.ember)} · Gems ${save.gems} · Mithril ${save.mithril}\n" +
            "Ember multiplier x${NumberFormat.compact(app.displayEmberMultiplier(now))}",
            13f, Palette.TEXT_DIM).apply { gravity = Gravity.CENTER; setPadding(0, dp(12), 0, dp(16)) })
        addStageSelector()
        content.addView(emberButton(getString(R.string.battle)) { battle() }.apply {
            textSize = 20f; tag = "battle"
            background = roundedBg(Palette.CORAL_DIM, Palette.CORAL, dp(12).toFloat())
        }, LinearLayout.LayoutParams(dp(280), dp(60)).apply { topMargin = dp(16) })
        // Secondary, outline-only: keeps Battle and the stage chips as the focus.
        content.addView(label("Workshop", 15f, Palette.STEEL_LIGHT, bold = true).apply {
            gravity = Gravity.CENTER; tag = "workshop"; contentDescription = "Open Workshop"
            background = roundedBg(0x00000000, Palette.STEEL, dp(10).toFloat())
            setOnClickListener { workshopPanel.open() }
        }, LinearLayout.LayoutParams(dp(180), dp(44)).apply { topMargin = dp(12) })
    }

    /** Battle starts the selected stage at once: no dialog, no stage or wave sheet. */
    private fun battle() {
        save.selectedStage = save.selectedStage.coerceIn(1, Stages.highestUnlocked(save, app.bypassGates))
        app.persist()
        startActivity(Intent(this, GameActivity::class.java))
    }

    /** Stage 1-5 chips (outline style) above Battle; locked ones are dimmed and explain their unlock. */
    private fun addStageSelector() {
        val max = Stages.highestUnlocked(save, app.bypassGates)
        if (save.selectedStage !in 1..max) { save.selectedStage = save.selectedStage.coerceIn(1, max); app.persist() }
        content.addView(label("STAGE", 11f, Palette.STEEL_LIGHT, bold = true).apply { gravity = Gravity.CENTER; letterSpacing = 0.2f })
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; tag = "stageChips" }
        for (n in 1..StageDefinitions.STAGE_COUNT) {
            val unlocked = Stages.isUnlocked(save, n, app.bypassGates)
            val selected = n == save.selectedStage
            chips.addView(label("$n", 17f, if (selected) Palette.TEXT else if (unlocked) Palette.STEEL_LIGHT else Palette.TEXT_DIM, bold = selected).apply {
                gravity = Gravity.CENTER; tag = "stage:$n"
                contentDescription = "Stage $n" + (if (!unlocked) ", locked" else "") + (if (selected) ", selected" else "")
                isSelected = selected
                alpha = if (unlocked) 1f else 0.4f
                background = roundedBg(if (selected) Palette.CORAL_DIM else 0x00000000, if (selected) Palette.CORAL else Palette.STEEL, dp(10).toFloat())
                setOnClickListener {
                    if (unlocked) { save.selectedStage = n; stageNote = null; app.persist() }
                    else stageNote = "Stage $n unlocks at wave ${StageDefinitions.get(n).unlockWave} on Stage ${n - 1} (best ${Stages.best(save, n - 1)})"
                    build()
                }
            }, LinearLayout.LayoutParams(dp(48), dp(44)).apply { marginStart = dp(4); marginEnd = dp(4) })
        }
        content.addView(chips, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        val s = save.selectedStage
        val def = StageDefinitions.get(s)
        val next = (s + 1).takeIf { it <= StageDefinitions.STAGE_COUNT && !Stages.isUnlocked(save, it, app.bypassGates) }
        val info = buildString {
            append("Stage $s · best wave ${Stages.best(save, s)} / ${def.fullRewardWave} · HP x${NumberFormat.compact(def.hpMult)}, Ember x${NumberFormat.compact(def.bountyMult)}")
            if (next != null) append("\nStage $next unlocks at wave ${StageDefinitions.get(next).unlockWave} here")
        }
        content.addView(label(stageNote ?: info, 12f, if (stageNote != null) Palette.CORAL else Palette.TEXT_DIM).apply {
            gravity = Gravity.CENTER; tag = "stageInfo"; setPadding(0, dp(6), 0, 0)
        })
        content.addView(label("Milestones ›", 13f, Palette.STEEL_LIGHT, bold = true).apply {
            gravity = Gravity.CENTER; tag = "milestones"; contentDescription = "Stage $s milestones"
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setOnClickListener { showStageMilestones(save.selectedStage) }
        })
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
