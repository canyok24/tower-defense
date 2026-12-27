package com.toasteralley.emberwatch.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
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
 * Hub: title, an always-visible single-stage selector (up/down arrows in a centered row under the title,
 * then a centered hollow outlined card; only the selected stage is shown, with its reward multiplier, best wave and a Milestones link),
 * and a single Battle button that starts the selected unlocked stage immediately.
 * The gear opens Settings as a pop-up panel on this screen. A bottom bar (always visible) has six tabs,
 * left to right: ASSAULT, SHIELD, LEDGER, ANCIENTS, FORGE, RESEARCH; each opens its panel as a pop-up.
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
    private lateinit var heirloomsScreen: ForgeHeirloomsScreen
    /** Holds the Guilds or Festivals screen while one is open; built on open so it always uses the current save. */
    private lateinit var liveHost: FrameLayout
    private var guildsScreen: GuildsScreen? = null
    private var festivalsScreen: FestivalsAndTrophiesScreen? = null
    private var edgeInsets = androidx.core.graphics.Insets.NONE
    private lateinit var sidebar: HubSidebar
    private lateinit var noticePanel: HubNoticePanel
    private lateinit var bonusPanel: HubBonusPanel
    internal val sidebarForPreview get() = sidebar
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
            setImageResource(R.drawable.ic_settings)
            background = TileKit.menuDrawable(resources.displayMetrics.density, TileTone.TILE, cutDp = 8f)
            setPadding(dp(11), dp(11), dp(11), dp(11))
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
        // Currency readout lives under the EMBERWATCH title (see build()), not in this top row.
        // The row stays 48 dp tall so the gear and the right-edge sidebar keep their places.
        root.addView(top, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        // The content scrolls on short phones; the bottom bar below it never does.
        homeScroll = ScrollView(this).apply { isFillViewport = true; isVerticalScrollBarEnabled = false; tag = "homeScroll"; addView(content) }
        root.addView(homeScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        progressionBar = ProgressionBar(this, onStore = { startActivity(Intent(this, StoreActivity::class.java)) }, onWorkshop = { progressionPanel.open(progressionPanel.lastWorkshop) }) { progressionPanel.open(it.panel) }
        root.addView(progressionBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val frame = FrameLayout(this)
        frame.addView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        noticePanel = HubNoticePanel(this)
        sidebar = HubSidebar(this,
            onSettings = { settingsPanel.open() },
            onWorkshop = { progressionPanel.open(com.toasteralley.emberwatch.core.BulkPanel.RESEARCH) },
            onPlaceholder = { t, b -> noticePanel.open(t, b) },
            onGuild = { openGuilds() })
        frame.addView(sidebar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        settingsPanel = SettingsPanel(this, onProgressReset = { build() }) { build() }
        frame.addView(settingsPanel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        progressionPanel = ProgressionPanel(this, onClosed = { build() })
        // Hub pop-ups end at the top of the bottom bar so Workshop, Ancients, The Forge and Store stay visible.
        progressionPanel.bottomBarClearance = { progressionBar.height }
        frame.addView(progressionPanel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        // Hidden-until-unlocked: after a milestone claim, rebuild the Workshop / Research panel if it is open so a
        // newly unlocked tile shows right away; closing the milestones ledger rebuilds the hub as before.
        milestonesPanel = MilestonesPanel(this, onClosed = { build() }, onClaimed = { if (progressionPanel.isOpen) progressionPanel.rebuild() })
        frame.addView(milestonesPanel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        // Heirlooms gallery (permanent passive relic collection), opened from the stage card.
        heirloomsScreen = ForgeHeirloomsScreen(this, onClosed = { build() })
        frame.addView(heirloomsScreen, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        liveHost = FrameLayout(this)
        frame.addView(liveHost, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        frame.addView(noticePanel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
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
            sidebar.applyTopInset(i.top)
            milestonesPanel.applyEdgeInsets(i.left, i.top, i.right, i.bottom)
            heirloomsScreen.applyEdgeInsets(i.left, i.top, i.right, i.bottom)
            edgeInsets = i
            guildsScreen?.applyEdgeInsets(i.left, i.top, i.right, i.bottom)
            festivalsScreen?.applyEdgeInsets(i.left, i.top, i.right, i.bottom)
            insets
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (noticePanel.isOpen) { noticePanel.close(); return }
                if (sidebar.isOpen || sidebar.state.isShowing) { sidebar.close(); return }
                if (milestonesPanel.isOpen) { milestonesPanel.close(); return }
                guildsScreen?.let { it.close(); return }
                festivalsScreen?.let { it.close(); return }
                if (heirloomsScreen.isOpen) { heirloomsScreen.onBack(); return }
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

    /** Side menu Guild entry: the Guilds screen once unlocked, otherwise a notice that says when it unlocks. */
    private fun openGuilds() {
        // Lean v1.0 launch: Guilds are locked out.
        if (!com.toasteralley.emberwatch.core.LaunchConfig.guildsAvailable(app.bypassGates)) return
        if (!com.toasteralley.emberwatch.core.Guilds.isUnlocked(save, app.bypassGates)) {
            noticePanel.open("Guild", "Guilds: " + com.toasteralley.emberwatch.core.Guilds.unlockText() + ".")
            return
        }
        closeLiveScreens()
        val s = GuildsScreen(this, save.guildState, save.festivalState, save, debugBypass = { app.bypassGates },
            onChanged = { payLiveRewards() }, onClosed = { closeLiveScreens(); build() })
        guildsScreen = s
        showLive(s)
        s.applyEdgeInsets(edgeInsets.left, edgeInsets.top, edgeInsets.right, edgeInsets.bottom)
        s.open()
    }

    private fun openFestivals() {
        if (!com.toasteralley.emberwatch.core.LaunchConfig.hearthFestivalsAvailable(app.bypassGates)) return
        closeLiveScreens()
        val s = FestivalsAndTrophiesScreen(this, save.festivalState, save.guildState,
            onChanged = { payLiveRewards() }, onClosed = { closeLiveScreens(); build() })
        festivalsScreen = s
        showLive(s)
        s.applyEdgeInsets(edgeInsets.left, edgeInsets.top, edgeInsets.right, edgeInsets.bottom)
        s.open()
    }

    private fun showLive(v: View) = liveHost.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

    private fun closeLiveScreens() {
        guildsScreen = null; festivalsScreen = null
        liveHost.removeAllViews()
    }

    /** Pays shop purchases into the balances at once and saves. */
    private fun payLiveRewards() {
        com.toasteralley.emberwatch.core.LiveProgress.drainRewards(save)
        app.persist()
        refreshCurrency()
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
        val title = label(getString(R.string.menu_title), 40f, Palette.EMBER, bold = true).apply {
            gravity = Gravity.CENTER; letterSpacing = 0.12f; setPadding(0, 0, 0, dp(12))
            // Fits inside the permanently centred hub column, left of the right-edge pop-out tiles.
            textSize = HUB_TITLE_SP
            tag = "title"
            setOnClickListener {
                if (DebugGate.canOpen(BuildConfig.DEBUG && DebugTools.AVAILABLE, gesture.onTitleTap())) DebugTools.openMenu(this@MainMenuActivity)
            }
        }
        // Ember bonus readout sits above the title, away from the tier (stage) card below it.
        bonusPanel = HubBonusPanel(this)
        bonusPanel.bind(com.toasteralley.emberwatch.core.HubBonusBreakdown.sources(save, app.owned))
        homeBlock.addView(bonusPanel, LinearLayout.LayoutParams(homeContentWidth(dp(HUB_COLUMN_DP)), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(14)
        })
        homeBlock.addView(title)
        // Ember and Diamonds: one centered Burnished Gold chamfered strip directly under the EMBERWATCH title,
        // off the top header. Tags hubCurrency / hubEmber / hubDiamonds stay so existing finders still work.
        homeBlock.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            tag = "hubCurrency"
            background = TileKit.menuDrawable(resources.displayMetrics.density, TileTone.TILE, cutDp = 8f, allCorners = true)
            setPadding(dp(14), dp(6), dp(14), dp(6))
            addView(currencyReadout("hubEmber", Palette.EMBER))
            addView(currencyReadout("hubDiamonds", Palette.TEXT), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(16) })
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(2)
            bottomMargin = dp(8)
            gravity = Gravity.CENTER_HORIZONTAL
        })
        refreshCurrency()
        addStageSelector()
        val unlocked = Stages.isUnlocked(save, save.selectedStage, app.bypassGates)
        homeBlock.addView(emberButton(if (unlocked) getString(R.string.battle) else "Locked", unlocked) { battle() }.apply {
            textSize = 20f; tag = "battle"
            contentDescription = if (unlocked) getString(R.string.battle) else "Battle, locked"
            setTextColor(if (unlocked) HubTileStyle.INK else Palette.DARK_TEXT)
            background = battleTileBg(unlocked)
            applyPausedRunLook(this)
        }, LinearLayout.LayoutParams(homeContentWidth(dp(HUB_COLUMN_DP)), dp(60)).apply { topMargin = dp(16) })
        // Runes loadout (hub entry, Burnished Gold).
        // Mid-run pause-to-hub: a paused run can be abandoned on purpose from here.
        if (com.toasteralley.emberwatch.core.PausedRunManager.hasPausedRun(save)) {
            homeBlock.addView(label("Abandon Paused Run", 13f, Palette.TEXT_DIM, bold = true).apply {
                gravity = Gravity.CENTER; tag = "abandonPausedRun"; contentDescription = "Abandon Paused Run"
                setPadding(dp(12), dp(8), dp(12), dp(4))
                setOnClickListener { confirmAbandonPausedRun() }
            }, LinearLayout.LayoutParams(homeContentWidth(dp(HUB_COLUMN_DP)), ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
        }
        // Lean v1.0 launch: Runes (and Rune Proficiency) are hidden until a post-launch update.
        if (com.toasteralley.emberwatch.core.LaunchConfig.runesAvailable(app.bypassGates)) homeBlock.addView(label("RUNES ›", 14f, HubTileStyle.GOLD_RIM_MID, bold = true).apply {
            gravity = Gravity.CENTER; tag = "runes"; contentDescription = "Runes"
            letterSpacing = 0.08f
            setPadding(dp(12), dp(10), dp(12), dp(6))
            setOnClickListener { startActivity(Intent(this@MainMenuActivity, RunesActivity::class.java)) }
        }, LinearLayout.LayoutParams(homeContentWidth(dp(HUB_COLUMN_DP)), ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
        content.post { layoutHomeBlock() }
    }

    /**
     * Sit the whole home stack (title, arrows, stage card, battle) slightly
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

    private fun currencyReadout(tag: String, accent: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(View(this@MainMenuActivity).apply {
            background = roundedBg(accent, accent, dp(5).toFloat(), 0)
        }, LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(6) })
        addView(label("", 14f, Palette.TEXT, bold = true).apply { this.tag = tag })
    }

    private fun refreshCurrency() {
        val root = findViewById<View>(android.R.id.content) ?: return
        (root.findViewWithTag<TextView>("hubEmber"))?.text = "Ember " + NumberFormat.compact(save.ember)
        (root.findViewWithTag<TextView>("hubDiamonds"))?.text = "Diamonds " + (if (save.diamonds < 100_000) save.diamonds.toString() else NumberFormat.compact(save.diamonds.toDouble()))
    }

    /** While a run is paused with the in-run "Emberwatch" button, Battle reads "RESUME RUN" + "Stage X · Wave Y". */
    private fun applyPausedRunLook(b: android.widget.Button) {
        val info = com.toasteralley.emberwatch.core.PausedRunManager.pausedInfo(save) ?: return
        val title = "RESUME RUN"
        val sub = "Stage " + info.first + " · Wave " + NumberFormat.compact(info.second.toDouble())
        val text = android.text.SpannableString(title + "\n" + sub)
        text.setSpan(android.text.style.RelativeSizeSpan(0.62f), title.length + 1, text.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        b.text = text
        b.isEnabled = true
        b.contentDescription = title + ", " + sub
        b.setTextColor(HubTileStyle.INK)
        b.background = battleTileBg(true)
        b.setOnClickListener { resumePausedRun() }
    }

    private fun resumePausedRun() {
        if (!com.toasteralley.emberwatch.core.PausedRunManager.hasPausedRun(save)) { build(); return }
        startActivity(Intent(this, GameActivity::class.java).putExtra(GameActivity.EXTRA_RESUME_PAUSED, true))
    }

    /** "Abandon Paused Run": asks first, then settles the paused run as an abandoned run and clears it. */
    private fun confirmAbandonPausedRun() {
        val info = com.toasteralley.emberwatch.core.PausedRunManager.pausedInfo(save) ?: return
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Abandon Paused Run")
            .setMessage("End the paused run on Stage " + info.first + " · Wave " + info.second + "? Its rewards are kept.")
            .setNegativeButton("Keep", null)
            .setPositiveButton("Abandon") { _, _ -> abandonPausedRun(); build() }
            .show()
    }

    private fun abandonPausedRun() {
        val mgr = com.toasteralley.emberwatch.core.PausedRunManager
        if (!mgr.hasPausedRun(save)) return
        val live = mgr.liveEngine(save)
        val engine = live ?: run {
            val snap = com.toasteralley.emberwatch.core.PausedRunSnapshot.fromJson(save.pausedRunSnapshot) ?: return
            app.newEngine(snap.stage).also { it.restorePausedSnapshot(snap) }
        }
        com.toasteralley.emberwatch.core.RunSettlement.settle(save, engine, System.currentTimeMillis())
        mgr.clear(save)
        app.persist()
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
     * Centered under the title: a horizontal up/down stepper, then the hollow
     * outlined stage card. The whole card (art, name, multiplier, best wave,
     * milestones) slides vertically when the stage changes.
     */
    private fun addStageSelector() {
        val count = StageDefinitions.STAGE_COUNT
        if (save.selectedStage !in 1..count) { save.selectedStage = save.selectedStage.coerceIn(1, count); app.persist() }
        val s = save.selectedStage
        val selector = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            tag = "stageSelector"
        }
        val arrows = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            tag = "stageArrows"
        }
        arrows.addView(stageArrow(up = true, "stageUp", "Next stage", enabled = s < count) { selectStage(s + 1) })
        arrows.addView(stageArrow(up = false, "stageDown", "Previous stage", enabled = s > 1) { selectStage(s - 1) },
            LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(8) })
        selector.addView(arrows, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        stageCardHost = FrameLayout(this).apply {
            tag = "stageCardHost"
            clipChildren = true
            clipToPadding = true
        }
        stageCardHost.addView(makeStageCard(s), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        selector.addView(stageCardHost, LinearLayout.LayoutParams(homeStageCardWidth(), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(12)
        })
        homeBlock.addView(selector, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(4); gravity = Gravity.CENTER_HORIZONTAL
        })
    }

    /** Cap a centered block to [preferred] px so it stays on-screen on narrow phones. */
    private fun homeContentWidth(preferred: Int): Int {
        val available = resources.displayMetrics.widthPixels - dp(40)
        return minOf(preferred, available.coerceAtLeast(dp(200)))
    }

    /** Stage card is 8 dp in from each side of the Battle button, including on narrow phones. */
    private fun homeStageCardWidth(): Int = (homeContentWidth(dp(HUB_COLUMN_DP)) - dp(16)).coerceAtLeast(dp(160))

    private fun makeStageCard(stage: Int): LinearLayout {
        val unlocked = Stages.isUnlocked(save, stage, app.bypassGates)
        val def = StageDefinitions.get(stage)
        val fade = if (unlocked) 1f else 0.45f
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            tag = "stageCard"
            background = TileKit.menuDrawable(resources.displayMetrics.density, if (unlocked) TileTone.TILE else TileTone.DIM, cutDp = 14f)
            setPadding(dp(10), dp(10), dp(10), dp(8))
            alpha = if (unlocked) 1f else 0.92f
        }
        // Simple Emberwatch sigil: a hollow ring around the stage numeral (not stock game-UI art).
        val art = FrameLayout(this).apply {
            tag = "stageArt"
            background = circleBg(if (unlocked) Palette.EMBER else Palette.LINE_SOFT, dp(3))
            addView(label("%02d".format(stage), 26f, if (unlocked) Palette.EMBER else Palette.TEXT_DIM, bold = true).apply {
                gravity = Gravity.CENTER
                letterSpacing = 0.08f
            }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))
        }
        card.addView(art, LinearLayout.LayoutParams(dp(80), dp(80)).apply { bottomMargin = dp(8); gravity = Gravity.CENTER_HORIZONTAL })
        fun textLp() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        card.addView(label("STAGE $stage", 22f, if (unlocked) Palette.TEXT else Palette.TEXT_DIM, bold = true).apply {
            gravity = Gravity.CENTER; tag = "stageLabel"; letterSpacing = 0.08f
            contentDescription = "Stage $stage" + if (unlocked) "" else ", locked"
            isSelected = true
            alpha = fade
        }, textLp())
        card.addView(label(StageDefinitions.rewardMultiplierLabel(stage), 13f, if (unlocked) Palette.LINE else Palette.TEXT_DIM).apply {
            gravity = Gravity.CENTER; tag = "stageReward"
            alpha = fade
        }, textLp())
        val info = if (!unlocked) {
            "Stage $stage unlocks at wave ${def.unlockWave} on Stage ${stage - 1} (best ${Stages.best(save, stage - 1)})"
        } else {
            "Best wave ${Stages.best(save, stage)}"
        }
        card.addView(label(info, 13f, if (unlocked) Palette.TEXT else Palette.EMBER).apply {
            gravity = Gravity.CENTER; tag = "stageInfo"; setPadding(0, dp(6), 0, 0)
        }, textLp())
        card.addView(label("Milestones ›", 13f, Palette.LINE, bold = true).apply {
            gravity = Gravity.CENTER; tag = "milestones"; contentDescription = "Stage $stage milestones"
            setPadding(dp(12), dp(8), dp(12), dp(4))
            setOnClickListener { milestonesPanel.open(save.selectedStage) }
        }, textLp())
        if (com.toasteralley.emberwatch.core.LaunchConfig.heirloomsAvailable(app.bypassGates)) card.addView(label("Heirlooms ›", 13f, Palette.GOLD, bold = true).apply {
            gravity = Gravity.CENTER; tag = "forgeHeirlooms"; contentDescription = "Heirlooms"
            setPadding(dp(12), dp(4), dp(12), dp(4))
            setOnClickListener { heirloomsScreen.open() }
        }, textLp())
        if (com.toasteralley.emberwatch.core.LaunchConfig.hearthFestivalsAvailable(app.bypassGates)) card.addView(label("Festivals & Trophies ›", 13f, Palette.GOLD, bold = true).apply {
            gravity = Gravity.CENTER; tag = "festivals"; contentDescription = "Hearth Festivals and Trophies"
            setPadding(dp(12), dp(4), dp(12), dp(4))
            setOnClickListener { openFestivals() }
        }, textLp())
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
        val height = host.height.toFloat().let { if (it > 0f) it else dp(200).toFloat() }
        // Drop tags on any outgoing card so lookups hit the incoming one immediately.
        for (i in 0 until host.childCount) clearStageTags(host.getChildAt(i))
        // Next (forward): incoming drops in from above, outgoing slides down. Previous: the reverse.
        incoming.translationY = if (forward) -height else height
        host.addView(incoming, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val outgoing = (0 until host.childCount).map { host.getChildAt(it) }.filter { it !== incoming }
        val interp = AccelerateDecelerateInterpolator()
        incoming.animate().translationY(0f).setDuration(STAGE_SLIDE_MS).setInterpolator(interp).start()
        outgoing.forEach { old ->
            old.animate().translationY(if (forward) height else -height).setDuration(STAGE_SLIDE_MS)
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
        if (::bonusPanel.isInitialized) bonusPanel.bind(com.toasteralley.emberwatch.core.HubBonusBreakdown.sources(save, app.owned))
        val s = save.selectedStage
        val count = StageDefinitions.STAGE_COUNT
        fun arm(tag: String, enabled: Boolean) {
            val v = findViewById<View>(android.R.id.content).rootView.findViewWithTag<View>(tag) ?: return
            if (v is StageArrowView) v.arm(enabled)
            else {
                v.isEnabled = enabled; v.isClickable = enabled; v.isFocusable = enabled
                v.alpha = if (enabled) 1f else 0.35f
            }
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
            b.setTextColor(if (unlocked) HubTileStyle.INK else Palette.DARK_TEXT)
            b.background = battleTileBg(unlocked)
            b.setOnClickListener { battle() }
            applyPausedRunLook(b)
        }
    }

    /** 48 dp outlined chevron box, used in the horizontal stepper under the title. */
    @SuppressLint("ClickableViewAccessibility")
    private fun stageArrow(up: Boolean, tag: String, description: String, enabled: Boolean, onClick: () -> Unit) =
        StageArrowView(up, tag, description, enabled).apply {
            if (enabled) setOnClickListener { onClick() }
        }

    /**
     * Drawn chevron in a dedicated 48×48 dp hit box. On ACTION_DOWN it asks parent ScrollViews
     * not to intercept the vertical gesture so the tap registers.
     */
    @SuppressLint("ViewConstructor", "ClickableViewAccessibility")
    private inner class StageArrowView(
        private val up: Boolean,
        tag: String,
        description: String,
        enabled: Boolean,
    ) : FrameLayout(this@MainMenuActivity) {
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val chevron = Path()
        private val glyph = object : View(this@MainMenuActivity) {
            override fun onDraw(c: Canvas) {
                val w = width.toFloat(); val h = height.toFloat()
                if (w <= 0f || h <= 0f) return
                val cx = w / 2f; val cy = h / 2f
                val arm = minOf(w, h) * 0.22f
                stroke.strokeWidth = dp(3.5f).toFloat().coerceAtLeast(3f)
                stroke.color = if (isEnabled) Palette.TEXT else Palette.TEXT_DIM
                chevron.reset()
                if (up) {
                    chevron.moveTo(cx - arm, cy + arm * 0.55f)
                    chevron.lineTo(cx, cy - arm * 0.7f)
                    chevron.lineTo(cx + arm, cy + arm * 0.55f)
                } else {
                    chevron.moveTo(cx - arm, cy - arm * 0.55f)
                    chevron.lineTo(cx, cy + arm * 0.7f)
                    chevron.lineTo(cx + arm, cy - arm * 0.55f)
                }
                c.drawPath(chevron, stroke)
            }
        }
        init {
            this.tag = tag
            contentDescription = description
            minimumWidth = dp(48); minimumHeight = dp(48)
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
            addView(glyph, LayoutParams(dp(48), dp(48), Gravity.CENTER))
            setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                        var p: Any? = v.parent
                        while (p is ViewGroup) {
                            p.requestDisallowInterceptTouchEvent(true)
                            p = p.parent
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        var p: Any? = v.parent
                        while (p is ViewGroup) {
                            p.requestDisallowInterceptTouchEvent(false)
                            p = p.parent
                        }
                    }
                }
                false
            }
            arm(enabled)
        }
        fun arm(enabled: Boolean) {
            isEnabled = enabled
            isClickable = enabled
            isFocusable = enabled
            alpha = if (enabled) 1f else 0.35f
            background = TileKit.menuDrawable(resources.displayMetrics.density, if (enabled) TileTone.TILE else TileTone.DIM, cutDp = 8f)
            glyph.invalidate()
        }
    }

    /** Bright ember cut-corner BATTLE tile (#FF9D4E down to #FF7A1A); the dim tile when the stage is locked. */
    private fun battleTileBg(unlocked: Boolean) =
        TileKit.drawable(resources.displayMetrics.density, if (unlocked) TileTone.BATTLE else TileTone.DIM, cutDp = 13f)

    companion object {
        const val STAGE_SLIDE_MS = 250L
        /** Permanently centred hub column (Ember Bonus, Battle): symmetric side gutters leave room for the right-edge pop-out tiles. */
        const val HUB_COLUMN_DP = 244
        /** EMBERWATCH title size that fits inside the centred hub column. */
        const val HUB_TITLE_SP = 30f
    }
}
