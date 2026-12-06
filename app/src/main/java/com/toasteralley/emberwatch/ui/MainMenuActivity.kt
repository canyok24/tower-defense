package com.toasteralley.emberwatch.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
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
    private lateinit var homeScroll: android.widget.ScrollView
    private lateinit var homeBlock: LinearLayout
    private lateinit var stageCardHost: FrameLayout
    private var gearDownAt = 0L
    private lateinit var settingsPanel: SettingsPanel
    private lateinit var progressionBar: ProgressionBar
    private lateinit var progressionPanel: ProgressionPanel
    private lateinit var milestonesPanel: MilestonesPanel
    internal val saveForUi get() = save
    internal fun persistUi() { app.persist() }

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
        homeScroll = ScrollView(this).apply { isFillViewport = true; isVerticalScrollBarEnabled = false; tag = "homeScroll"; addView(content) }
        root.addView(homeScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        progressionBar = ProgressionBar(this) { progressionPanel.open(it.panel) }
        root.addView(progressionBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val frame = FrameLayout(this)
        frame.addView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        settingsPanel = SettingsPanel(this) { build() }
        frame.addView(settingsPanel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        progressionPanel = ProgressionPanel(this, onClosed = { build() })
        frame.addView(progressionPanel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        milestonesPanel = MilestonesPanel(this, onClosed = { build() })
        frame.addView(milestonesPanel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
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
            milestonesPanel.applyEdgeInsets(i.left, i.top, i.right, i.bottom)
            insets
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (milestonesPanel.isOpen) { milestonesPanel.close(); return }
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
        content.addView(View(this).apply { tag = "homeSpacer" },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0))
        homeBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            tag = "homeBlock"
        }
        content.addView(homeBlock, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val title = label(getString(R.string.menu_title), 40f, Palette.CORAL, bold = true).apply {
            gravity = Gravity.CENTER; letterSpacing = 0.12f; setPadding(0, 0, 0, dp(12))
            tag = "title"
            setOnClickListener {
                if (DebugGate.canOpen(BuildConfig.DEBUG && DebugTools.AVAILABLE, gesture.onTitleTap())) DebugTools.openMenu(this@MainMenuActivity)
            }
        }
        homeBlock.addView(title)
        addStageSelector()
        val unlocked = Stages.isUnlocked(save, save.selectedStage, app.bypassGates)
        homeBlock.addView(emberButton(if (unlocked) getString(R.string.battle) else "Locked", unlocked) { battle() }.apply {
            textSize = 20f; tag = "battle"
            contentDescription = if (unlocked) getString(R.string.battle) else "Battle, locked"
            background = roundedBg(
                if (unlocked) Palette.CORAL_DIM else Palette.BG_PANEL,
                if (unlocked) Palette.CORAL else Palette.STEEL,
                dp(12).toFloat(),
            )
        }, LinearLayout.LayoutParams(dp(280), dp(60)).apply { topMargin = dp(16) })
        val running = save.activeResearch.size
        homeBlock.addView(label("RESEARCH BAY" + if (running > 0) "  ·  $running running" else "", 16f, Palette.TEXT, bold = true).apply {
            gravity = Gravity.CENTER; tag = "research"; contentDescription = "Open Research Bay"
            letterSpacing = 0.06f
            isClickable = true; isFocusable = true
            background = roundedBg(0xFF22384A.toInt(), Palette.STEEL_LIGHT, dp(12).toFloat())
            setOnClickListener { progressionPanel.open(com.toasteralley.emberwatch.core.BulkPanel.RESEARCH) }
        }, LinearLayout.LayoutParams(dp(280), dp(52)).apply { topMargin = dp(12) })
        content.post { layoutHomeBlock() }
    }

    /**
     * Sit the whole home stack (title, stage card, battle, research) slightly
     * above vertical centre of the scroll area, never overlapping the bottom bar.
     * If the stack is taller than the viewport, no spacer is added and it scrolls.
     */
    private fun layoutHomeBlock() {
        val spacer = content.findViewWithTag<View>("homeSpacer") ?: return
        if (homeScroll.height <= 0 || !::homeBlock.isInitialized) { homeScroll.post { layoutHomeBlock() }; return }
        val slack = (homeScroll.height - homeBlock.height).coerceAtLeast(0)
        // 0.42 of leftover above the block puts it a little above true centre.
        val spacerH = (slack * 0.42f).toInt()
        if (spacer.layoutParams.height != spacerH) {
            spacer.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, spacerH)
            spacer.requestLayout()
        }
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
     * A single-stage card with left/right steppers. The whole card (art, name,
     * multiplier, best wave, milestones) slides horizontally when the stage changes.
     */
    private fun addStageSelector() {
        val count = StageDefinitions.STAGE_COUNT
        if (save.selectedStage !in 1..count) { save.selectedStage = save.selectedStage.coerceIn(1, count); app.persist() }
        val s = save.selectedStage
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; tag = "stageSelector" }
        row.addView(stageArrow("‹", "stageDown", "Previous stage", enabled = s > 1) { selectStage(s - 1) })
        stageCardHost = FrameLayout(this).apply {
            tag = "stageCardHost"
            clipChildren = true
            clipToPadding = true
        }
        stageCardHost.addView(makeStageCard(s), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        row.addView(stageCardHost, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(6); marginEnd = dp(6)
        })
        row.addView(stageArrow("›", "stageUp", "Next stage", enabled = s < count) { selectStage(s + 1) })
        homeBlock.addView(row, LinearLayout.LayoutParams(dp(320), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8); gravity = Gravity.CENTER_HORIZONTAL
        })
    }

    private fun makeStageCard(stage: Int): LinearLayout {
        val unlocked = Stages.isUnlocked(save, stage, app.bypassGates)
        val def = StageDefinitions.get(stage)
        val fade = if (unlocked) 1f else 0.45f
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            tag = "stageCard"
            background = roundedBg(Palette.BG_PANEL, if (unlocked) Palette.CORAL else Palette.STEEL, dp(16).toFloat())
            setPadding(dp(12), dp(12), dp(12), dp(10))
            alpha = if (unlocked) 1f else 0.92f
        }
        // Simple Emberwatch sigil: a hollow steel ring around the stage numeral (not stock game-UI art).
        val art = FrameLayout(this).apply {
            tag = "stageArt"
            background = roundedBg(if (unlocked) 0xFF1A1410.toInt() else Palette.BG, if (unlocked) Palette.CORAL else Palette.STEEL, dp(40).toFloat(), strokePx = dp(3))
            addView(label("%02d".format(stage), 26f, if (unlocked) Palette.CORAL else Palette.TEXT_DIM, bold = true).apply {
                gravity = Gravity.CENTER
                letterSpacing = 0.08f
            }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))
        }
        card.addView(art, LinearLayout.LayoutParams(dp(80), dp(80)).apply { bottomMargin = dp(8); gravity = Gravity.CENTER_HORIZONTAL })
        card.addView(label("STAGE $stage", 22f, if (unlocked) Palette.TEXT else Palette.TEXT_DIM, bold = true).apply {
            gravity = Gravity.CENTER; tag = "stageLabel"; letterSpacing = 0.08f
            contentDescription = "Stage $stage" + if (unlocked) "" else ", locked"
            isSelected = true
            alpha = fade
        })
        card.addView(label(StageDefinitions.rewardMultiplierLabel(stage), 13f, if (unlocked) Palette.STEEL_LIGHT else Palette.TEXT_DIM).apply {
            gravity = Gravity.CENTER; tag = "stageReward"
            alpha = fade
        })
        val info = if (!unlocked) {
            "Stage $stage unlocks at wave ${def.unlockWave} on Stage ${stage - 1} (best ${Stages.best(save, stage - 1)})"
        } else {
            "Best wave ${Stages.best(save, stage)}"
        }
        card.addView(label(info, 13f, if (unlocked) Palette.TEXT else Palette.CORAL).apply {
            gravity = Gravity.CENTER; tag = "stageInfo"; setPadding(0, dp(6), 0, 0)
        })
        card.addView(label("Milestones ›", 13f, Palette.STEEL_LIGHT, bold = true).apply {
            gravity = Gravity.CENTER; tag = "milestones"; contentDescription = "Stage $stage milestones"
            setPadding(dp(12), dp(8), dp(12), dp(4))
            setOnClickListener { milestonesPanel.open(save.selectedStage) }
        })
        return card
    }

    private fun selectStage(n: Int) {
        if (n !in 1..StageDefinitions.STAGE_COUNT) return
        val from = save.selectedStage
        if (n == from) return
        save.selectedStage = n
        app.persist()
        val forward = n > from
        val incoming = makeStageCard(n)
        val host = if (::stageCardHost.isInitialized) stageCardHost else return
        val width = host.width.toFloat().let { if (it > 0f) it else dp(200).toFloat() }
        // Drop tags on any outgoing card so lookups hit the incoming one immediately.
        for (i in 0 until host.childCount) clearStageTags(host.getChildAt(i))
        incoming.translationX = if (forward) width else -width
        host.addView(incoming, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val outgoing = (0 until host.childCount).map { host.getChildAt(it) }.filter { it !== incoming }
        val interp = AccelerateDecelerateInterpolator()
        incoming.animate().translationX(0f).setDuration(STAGE_SLIDE_MS).setInterpolator(interp).start()
        outgoing.forEach { old ->
            old.animate().translationX(if (forward) -width else width).setDuration(STAGE_SLIDE_MS)
                .setInterpolator(interp)
                .withEndAction { host.removeView(old) }
                .start()
        }
        refreshHomeChrome()
    }

    private fun clearStageTags(v: View) {
        if (v.tag == "stageLabel" || v.tag == "stageReward" || v.tag == "stageInfo" || v.tag == "milestones" || v.tag == "stageArt") v.tag = null
        if (v is ViewGroup) for (i in 0 until v.childCount) clearStageTags(v.getChildAt(i))
    }

    /** Keep the steppers and Battle button in sync without rebuilding the whole home stack. */
    private fun refreshHomeChrome() {
        val s = save.selectedStage
        val count = StageDefinitions.STAGE_COUNT
        fun arm(tag: String, enabled: Boolean) {
            val v = findViewById<View>(android.R.id.content).rootView.findViewWithTag<View>(tag) ?: return
            v.isEnabled = enabled; v.isClickable = enabled; v.isFocusable = enabled
            v.alpha = if (enabled) 1f else 0.35f
            if (enabled) v.setOnClickListener { selectStage(if (tag == "stageUp") s + 1 else s - 1) }
            else v.setOnClickListener(null)
        }
        arm("stageUp", s < count)
        arm("stageDown", s > 1)
        val unlocked = Stages.isUnlocked(save, s, app.bypassGates)
        (findViewById<View>(android.R.id.content).rootView.findViewWithTag<View>("battle") as? android.widget.Button)?.let { b ->
            b.isEnabled = unlocked
            b.text = if (unlocked) getString(R.string.battle) else "Locked"
            b.contentDescription = if (unlocked) getString(R.string.battle) else "Battle, locked"
            b.background = roundedBg(
                if (unlocked) Palette.CORAL_DIM else Palette.BG_PANEL,
                if (unlocked) Palette.CORAL else Palette.STEEL,
                dp(12).toFloat(),
            )
            b.setOnClickListener { battle() }
        }
    }

    /** Outline arrow, at least 48 dp, dimmed when it would wrap past stage 1 or 5. */
    private fun stageArrow(glyph: String, tag: String, description: String, enabled: Boolean, onClick: () -> Unit) =
        label(glyph, 22f, if (enabled) Palette.TEXT else Palette.TEXT_DIM, bold = true).apply {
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

    companion object {
        const val STAGE_SLIDE_MS = 250L
    }
}
