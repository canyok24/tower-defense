package com.toasteralley.emberwatch.game

import android.annotation.SuppressLint
import com.toasteralley.emberwatch.BuildConfig
import com.toasteralley.emberwatch.core.DebugGate
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.widget.OverScroller
import kotlin.math.abs
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.LinearGradient
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.RectF
import android.graphics.Path
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowInsets
import com.toasteralley.emberwatch.core.Fx
import com.toasteralley.emberwatch.core.WaveRules
import com.toasteralley.emberwatch.core.FxKind
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.BulkTier
import com.toasteralley.emberwatch.core.BellowsDraw
import com.toasteralley.emberwatch.core.HoldRepeater
import com.toasteralley.emberwatch.core.HoldStep
import com.toasteralley.emberwatch.core.RunShop
import com.toasteralley.emberwatch.core.MobShape
import com.toasteralley.emberwatch.core.MobPalette
import com.toasteralley.emberwatch.core.RosterMob
import com.toasteralley.emberwatch.core.HollowEye
import com.toasteralley.emberwatch.core.NumberFormat
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.ui.HubTileStyle
import com.toasteralley.emberwatch.ui.TileKit
import com.toasteralley.emberwatch.ui.TileTone
import com.toasteralley.emberwatch.ui.Fonts
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.WorkshopTab
import com.toasteralley.emberwatch.core.SecretGesture
import com.toasteralley.emberwatch.core.Ancient
import com.toasteralley.emberwatch.core.Ancients
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.cos

/**
 * Portrait SurfaceView: HUD on top (below the status bar / cutout), playfield,
 * tower at the bottom centre, run-upgrade bar above the navigation inset.
 * Rendering runs on its own thread; the engine advances in fixed 1/60 s steps.
 */
@SuppressLint("ViewConstructor")
class GameView(context: Context, val engine: GameEngine) : SurfaceView(context), SurfaceHolder.Callback, Runnable {

    interface Listener {
        /** The tower fell (called once, automatically). Bank rewards here. */
        fun onRunEnded()
        /** Player tapped "Return to menu" on the game-over overlay. */
        fun onReturnToMenu()
        fun onQuit()
        /** The run was paused or resumed (gear / back). The host shows the Android pause menu. */
        fun onPausedChanged(paused: Boolean)
        /** Called when the hidden management-override gesture completes in game. */
        fun onDebugGesture()
        fun debugAvailable(): Boolean
        /** Player tapped the outlined chart icon next to pause. */
        fun onStatsRequested() {}
        /** A short message for the player. Unused for unaffordable in-run buys (those are silent). */
        fun onMessage(msg: String) {}
        /** A Chrono Leap rift just jumped waves; [toast] is the text to show. */
        fun onRiftLeap(toast: String) {}
        /** Debug builds only: a 3-second hold on the speed button just unlocked all game speeds; the host persists and confirms. */
        fun onDebugSpeedsUnlocked() {}
    }

    companion object {
        /** Fallback column count before the first layout; the live count comes from WorkshopGridColumns. */
        const val COLS = 2
        /** Debug builds only: holding the in-run speed button this long unlocks all game speeds. */
        const val SPEED_HOLD_UNLOCK_MS = 3_000L
        /** Mob outline crisp core stroke (outline fix: 2.0 dp, matching the tower's crisp 2.5 dp ring; was 1.6 dp under a ~11.5 dp glow stack). */
        const val MOB_STROKE_DP = 2.0f
        /** 1.3.55: the expanded in-run upgrade panel (ASSAULT / SHIELD / LEDGER) takes this share of the screen height. */
        const val PANEL_HEIGHT_FRACTION = 0.5f
        /**
         * Tower lock: the expanded upgrade panel overlays the battlefield instead of shrinking it, so the playfield,
         * worldH and the tower keep their collapsed-state position. Backdrop #D9 black (85%), cards ~88%.
         */
        const val PANEL_BACKDROP_ALPHA = 0xD9
        const val PANEL_CARD_ALPHA = 0xE0
        /** Tight spacing (1.3.55): outer padding and the gap between upgrade cells, in dp (was 6 dp). */
        const val PANEL_PAD_DP = 3f
        const val CELL_GAP_DP = 3f
        /** Upgrade cell height in dp; never below the 48 dp minimum touch target. */
        const val CELL_H_DP = 48f
        /** Bulk-chip / HIDE row and tab row heights in dp. */
        const val TOGGLE_H_DP = 26f
        const val TAB_H_DP = 34f
        /** Width of the slim scrollbar drawn on the right edge of the list. */
        const val SCROLLBAR_DP = 3f
        /** Max wall time one frame may spend stepping the simulation (see GameEngine.advance). */
        const val STEP_BUDGET_NS = 10_000_000L
        const val MIN_SLEEP_NS = 2_000_000L
        /**
         * Instant Ember shot phases, as shares of the effect progress (0 = fired, 1 = impact finished):
         * launch bolt leaves the muzzle until LAUNCH_END, nothing is drawn until REENTRY_START (vanished mid-flight),
         * then the bolt reappears and closes on the target, with the impact flare from IMPACT_START.
         */
        const val LAUNCH_END = 0.30f
        const val REENTRY_START = 0.56f
        const val IMPACT_START = 0.80f
        /** Batched mode: seconds per repeating Instant Ember shot cycle, and the golden-ratio phase offset per target. */
        const val EMBER_CYCLE_SECONDS = 0.34f
        const val EMBER_STAGGER = 0.618034f
        /** Luminous bright gold for Ember Tower / Firechain mid-bolt (zero blue/purple). */
        const val GOLD_BRIGHT = 0xFFFFD56B.toInt()
        /** Warm golden-amber of the Ember Tower battlefield wash (zero blue/purple). */
        const val EMBER_TOWER_AMBER = 0xFFFFB23A.toInt()
        /** Soft yellowish of the wispy Ember Tower wind-stream arcs (zero blue/purple). */
        const val EMBER_TOWER_WIND = 0xFFFFE08A.toInt()
        /** Vivid scarlet-orange for Inferno Ring shockwave (zero blue/purple). */
        const val CRIMSON_RING = 0xFFE84220.toInt()
        /** Molten red-orange base of the Magma Pool field (zero blue/purple). */
        const val MAGMA_BASE = 0xFFD9481C.toInt()
        /** Pale warm ash of the Ashfall haze (zero blue/purple). */
        const val ASH_HAZE = 0xFFE8DCC4.toInt()
    }

    var listener: Listener? = null
    private val gesture = SecretGesture()

    @Volatile private var running = false
    @Volatile private var surfaceReady = false
    private var thread: Thread? = null
    private var gameOverReported = false

    // insets (px)
    private var insetTop = 0; private var insetBottom = 0

    // layout
    private var w = 1f; private var h = 1f
    private var fieldTop = 0f; private var fieldBottom = 0f; private var scale = 1f
    private val hud = RectF(); private val waveLabel = RectF(); private val gearBtn = RectF(); private val speedBtn = RectF()
    /** Centered Ember / Cash strip, off the top-left wave corner. Recomputed in [layout]. */
    private val currencyStrip = RectF()
    /** Outlined chart icon next to pause: opens the full-screen Stats panel. */
    private val statsBtn = RectF()
    private val bar = RectF()
    /**
     * Control strip (bulk chips + UPGRADES / HIDE). Collapsed, it sits at the bottom of the screen; open, it moves up
     * to the top row of the expanded sheet, above the tabs and the upgrade list.
     */
    private val strip = RectF()
    /** Top of the collapsed control strip: the playfield bottom in every panel state (tower lock). */
    private var dockTop = 0f
    /** Expanded sheet (control strip on top, then tabs + upgrade grid), a translucent overlay on the battlefield. Empty while collapsed. */
    private val overlay = RectF()
    private val collapseBtn = RectF()
    private val bulkBtns = Array(BulkTier.entries.size) { RectF() }
    // in-run upgrade panel: 3 tabs + a vertically scrollable 3-column grid (collapsible; state on the save)
    private val tabBtns = WorkshopTab.entries.map { RectF() }
    private var tab = WorkshopTab.ASSAULT
    /**
     * Hidden-until-unlocked: the in-run grid shows only upgrades the run can buy (stage-locked and wave-locked cells
     * are left out, not drawn dimmed). Read live from the engine's save, so a newly opened upgrade appears at once.
     */
    private fun tabUpgrades() = Upgrade.ofTab(tab).filter { engine.isRunUpgradeOpen(it) }
    /** Visible window of the scrollable upgrade list; cells are clipped to it. Empty while the panel is collapsed. */
    private val gridView = RectF()
    /** Responsive columns of the in-run upgrade grid (2 on a ~360 dp phone, 3 on 540 dp+, 4 on 720 dp+). */
    private var cols = COLS
    private var cellW = 0f; private var cellH = 0f; private var cellGap = 0f
    private var scrollY = 0f
    private val scroller = OverScroller(context)
    private var velocity: VelocityTracker? = null
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    /** True from the moment a drag passes the touch slop until the finger lifts (then no tap or hold may fire). */
    private var dragging = false
    private var dragLastY = 0f
    /** The gesture started while the list was still flinging: that touch only stops the list. */
    private var stoppedFling = false
    private var downInGrid = false
    private fun rowCount() = (tabUpgrades().size + cols - 1) / cols
    /** Top inset of the first row inside [gridView] (keeps its border stroke off the clip edge). */
    private var gridInset = 0f
    private fun contentHeight() = gridInset + (rowCount() * cellH + (rowCount() - 1).coerceAtLeast(0) * cellGap) + gridInset
    private fun maxScroll() = (contentHeight() - gridView.height()).coerceAtLeast(0f)
    private fun clampScroll() { scrollY = scrollY.coerceIn(0f, maxScroll()) }
    private fun resetScroll() { scroller.forceFinished(true); scrollY = 0f; dragging = false }
    /** Screen rect of upgrade cell [i] of the current tab at the current scroll offset (may lie outside [gridView]). */
    private fun cellRect(i: Int, out: RectF): RectF {
        val col = i % cols; val row = i / cols
        val x = cellGap + col * (cellW + cellGap); val y = gridView.top + gridInset + row * (cellH + cellGap) - scrollY
        out.set(x, y, x + cellW, y + cellH); return out
    }
    /** Index of the upgrade cell under (x, y), or -1; taps outside the visible window never hit a cell. */
    private fun cellAt(x: Float, y: Float): Int {
        if (gridView.width() <= 0f || !gridView.contains(x, y)) return -1
        val r = RectF()
        for (i in tabUpgrades().indices) if (cellRect(i, r).contains(x, y)) return i
        return -1
    }
    /** Test hooks. */
    internal fun scrollOffsetPx() = scrollY
    internal fun maxScrollPx() = synchronized(engine) { maxScroll() }
    internal fun visibleCellRect(i: Int): RectF = RectF().also { synchronized(engine) { cellRect(i, it) } }
    internal fun gridColumns() = cols
    /** Test hook: the upgrades the current in-run tab shows (hidden-until-unlocked filtering applied). */
    internal fun visibleTabUpgrades(): List<Upgrade> = synchronized(engine) { tabUpgrades() }
    internal fun gridViewRect(): RectF = RectF(gridView)
    internal fun panelRect(): RectF = RectF(bar)
    /** Test hook: the control strip (bulk chips + UPGRADES / HIDE): bottom of the screen when collapsed, top of the sheet when open. */
    internal fun stripRect(): RectF = RectF(strip)
    /** Test hook: the translucent expanded sheet (control strip on top, then tabs + grid); empty while collapsed. */
    internal fun overlayRect(): RectF = RectF(overlay)
    /** Test hooks: laid-out GameView size, playfield bounds and the tower centre in screen pixels. */
    internal fun viewSizePx(): Pair<Float, Float> = synchronized(engine) { w to h }
    internal fun fieldBoundsPx(): Pair<Float, Float> = synchronized(engine) { fieldTop to fieldBottom }
    internal fun towerScreenY(): Float = synchronized(engine) { sy(engine.towerY) }
    internal fun towerScreenX(): Float = synchronized(engine) { sx(engine.towerX) }
    internal fun currentTab() = tab
    private val overlayBtn = RectF(); private val overlayBtn2 = RectF()

    private val density = resources.displayMetrics.density
    private val shapes = ShapeRenderer(MOB_STROKE_DP * density)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f * density }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.TEXT; textSize = 14f * density; Fonts.applyRun(this) }
    private val tmp = RectF()

    // touch
    private var downAt = 0L; private var downX = 0f; private var downY = 0f

    init { holder.addCallback(this); isFocusable = true }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            insetTop = i.top; insetBottom = i.bottom
        } else {
            @Suppress("DEPRECATION")
            run { insetTop = insets.systemWindowInsetTop; insetBottom = insets.systemWindowInsetBottom }
        }
        synchronized(engine) { layout(width, height) }
        return insets
    }

    // ---------------------------------------------------------------- lifecycle
    fun resume() { if (surfaceReady && !running) start() }
    /**
     * Stops the render loop. With [pauseEngine] false (Live stats ON) the run itself keeps going:
     * the host steps it headless while backgrounded.
     */
    fun pause(pauseEngine: Boolean = true) {
        if (pauseEngine) synchronized(engine) { if (!engine.gameOver) engine.paused = true }
        stop()
    }

    override fun surfaceCreated(holder: SurfaceHolder) { surfaceReady = true; start() }
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) { synchronized(engine) { layout(width, height) } }
    override fun surfaceDestroyed(holder: SurfaceHolder) { surfaceReady = false; stop() }

    private fun start() { if (running) return; running = true; thread = Thread(this, "EmberLoop").also { it.start() } }
    private fun stop() {
        running = false
        thread?.let { if (it !== Thread.currentThread()) try { it.join(500) } catch (_: InterruptedException) {} }
        thread = null
    }

    override fun run() {
        var last = System.nanoTime()
        val frameNs = 1_000_000_000L / 60
        while (running) {
            val t0 = System.nanoTime()
            val dt = (t0 - last) / 1e9f; last = t0
            var over = false
            var leaps: List<String> = emptyList()
            synchronized(engine) {
                engine.advance(dt, STEP_BUDGET_NS)
                over = engine.gameOver
                leaps = engine.takeRiftLeapToasts()
            }
            if (leaps.isNotEmpty()) post { leaps.forEach { listener?.onRiftLeap(it) } }
            if (over && !gameOverReported) { gameOverReported = true; post { listener?.onRunEnded() } }
            draw()
            // Always sleep a little, even when the frame ran long: the engine monitor is unfair, and a thread that
            // re-takes it back-to-back can starve the UI thread's taps / back presses (which also need it).
            val sleep = maxOf(frameNs - (System.nanoTime() - t0), MIN_SLEEP_NS)
            if (sleep > 0) try { Thread.sleep(sleep / 1_000_000, (sleep % 1_000_000).toInt()) } catch (_: InterruptedException) {}
        }
    }

    private fun draw() {
        if (!surfaceReady) return
        val c: Canvas = try {
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) holder.lockHardwareCanvas() else holder.lockCanvas()) ?: return
        } catch (e: Exception) { Log.w("GameView", "lock failed", e); return }
        try { synchronized(engine) { render(c) } } finally {
            try { holder.unlockCanvasAndPost(c) } catch (e: Exception) { Log.w("GameView", "post failed", e) }
        }
    }

    // ---------------------------------------------------------------- layout
    private fun layout(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        w = width.toFloat(); h = height.toFloat()
        val hudH = 64f * density
        hud.set(0f, insetTop.toFloat(), w, insetTop + hudH)
        val bh = hudH * 0.62f; val by = hud.top + (hudH - bh) / 2
        gearBtn.set(w - bh - 10 * density, by, w - 10 * density, by + bh)
        statsBtn.set(gearBtn.left - bh - 8 * density, by, gearBtn.left - 8 * density, by + bh)
        speedBtn.set(statsBtn.left - bh * 1.4f - 8 * density, by, statsBtn.left - 8 * density, by + bh)
        waveLabel.set(10 * density, hud.top, w * 0.42f, hud.bottom)
        val pad = PANEL_PAD_DP * density
        val tabH = TAB_H_DP * density; val cellH0 = CELL_H_DP * density
        val toggleH = TOGGLE_H_DP * density
        val collapsed = engine.save.runPanelCollapsed
        // Tower lock: the playfield always ends at [dockTop], the top of the collapsed bulk / UPGRADES strip, in every
        // panel state, so opening, switching tabs in, or closing the upgrade panel never moves the battlefield, worldH
        // or the tower.
        val stripH = pad + toggleH + pad
        val sheetBottom = h - insetBottom.toFloat()
        dockTop = sheetBottom - stripH
        // 1.3.55: expanded, the whole panel is half the screen height; the grid window takes whatever is left below the
        // control strip and the tabs, so more rows show and the rest scrolls. Never shorter than one full row.
        val chrome = stripH + pad + tabH + pad + pad
        val gridH = (h * PANEL_HEIGHT_FRACTION - chrome).coerceAtLeast(cellH0 + 2 * CELL_GAP_DP * density)
        val belowStripH = chrome - stripH + gridH
        if (collapsed) {
            // Collapsed: only the control strip (x1 ... Max + UPGRADES) sits at the bottom of the screen.
            strip.set(0f, dockTop, w, sheetBottom)
            overlay.set(0f, 0f, 0f, 0f)
            bar.set(strip)
        } else {
            // Open: the whole menu moves up together as one bottom-anchored sheet. The control strip (x1 ... Max + HIDE)
            // is the top row of the sheet, with the tabs and the upgrade list below it, all floating over the tower.
            val sheetTop = dockTop - belowStripH
            strip.set(0f, sheetTop, w, sheetTop + stripH)
            overlay.set(0f, sheetTop, w, sheetBottom)
            bar.set(overlay)
        }
        val collapseW = 72f * density
        collapseBtn.set(w - pad - collapseW, strip.top + pad, w - pad, strip.top + pad + toggleH)
        val gap = 3f * density
        val avail = (collapseBtn.left - pad - pad).coerceAtLeast(0f)
        val bw = if (BulkTier.entries.isEmpty()) 0f else (avail - gap * (BulkTier.entries.size - 1)) / BulkTier.entries.size
        bulkBtns.forEachIndexed { i, r ->
            val x = pad + i * (bw + gap)
            r.set(x, strip.top + pad, x + bw, strip.top + pad + toggleH)
        }
        val tabsW = w - pad * 2
        val tw = (tabsW - pad * (tabBtns.size - 1)) / tabBtns.size
        val tabsTop = strip.bottom + pad
        tabBtns.forEachIndexed { i, r ->
            val x = pad + i * (tw + pad)
            if (collapsed) r.set(0f, 0f, 0f, 0f) else r.set(x, tabsTop, x + tw, tabsTop + tabH)
        }
        val gridTop = tabsTop + tabH + pad
        cols = com.toasteralley.emberwatch.ui.WorkshopGridColumns.columnsFor(w / density)
        cellW = (w - pad * (cols + 1)) / cols; cellH = cellH0; cellGap = CELL_GAP_DP * density
        gridInset = cellGap
        if (collapsed) { gridView.set(0f, 0f, 0f, 0f); resetScroll() } else gridView.set(0f, gridTop, w, gridTop + gridH)
        clampScroll()
        fieldTop = hud.bottom; fieldBottom = dockTop
        scale = w
        engine.worldH = (fieldBottom - fieldTop) / scale
        layoutCurrencyStrip()
        val ow = w * 0.6f; val oh = 56 * density
        overlayBtn.set((w - ow) / 2, h * 0.58f, (w + ow) / 2, h * 0.58f + oh)
        overlayBtn2.set((w - ow) / 2, overlayBtn.bottom + 14 * density, (w + ow) / 2, overlayBtn.bottom + 14 * density + oh)
    }

    /**
     * Ember / Cash readout: a centered slim strip, never in the top-left wave corner.
     * Collapsed: centered just above the tower ring, clear of the ring, the Ancient cooldown pips and the boss bar
     * (those sit in the gap under the tower).
     * Open: centered just above the expanded upgrade sheet and its cooldown pips, so the sheet never covers it.
     */
    private fun layoutCurrencyStrip() {
        val stripH = 22f * density
        val gap = 6f * density
        val collapsed = engine.save.runPanelCollapsed
        val bottom: Float
        if (collapsed) {
            val towerTop = sy(engine.towerY) - GameEngine.TOWER_RADIUS * scale
            bottom = towerTop - gap
        } else {
            // Pips sit at bar.top - 14 dp with radius up to about 7 dp, plus labels. Clear them.
            bottom = bar.top - 26f * density
        }
        var top = bottom - stripH
        val minTop = hud.bottom + gap
        if (top < minTop) top = minTop
        val placedBottom = top + stripH
        text.textSize = 12f * density
        Fonts.applyRun(text, bold = true)
        val label = currencyLabel()
        val textW = text.measureText(label)
        val stripW = (textW + 28f * density).coerceAtMost(w - 24f * density).coerceAtLeast(120f * density)
        val left = (w - stripW) / 2f
        currencyStrip.set(left, top, left + stripW, placedBottom)
    }

    private fun layoutCurrencyStripWidth() {
        if (currencyStrip.isEmpty) return
        text.textSize = 12f * density
        Fonts.applyRun(text, bold = true)
        val textW = text.measureText(currencyLabel())
        val stripW = (textW + 28f * density).coerceAtMost(w - 24f * density).coerceAtLeast(120f * density)
        val left = (w - stripW) / 2f
        currencyStrip.set(left, currencyStrip.top, left + stripW, currencyStrip.bottom)
    }

    private fun currencyLabel(): String {
        val e = engine
        return "Ember ${NumberFormat.compact(e.runEmber)}    Cash ${NumberFormat.compact(e.cash)}"
    }

    internal fun currencyStripRect(): RectF = synchronized(engine) { RectF(currencyStrip) }

    private fun sx(x: Float) = x * scale
    private fun sy(y: Float) = fieldTop + y * scale

    // ---------------------------------------------------------------- render
    private fun render(c: Canvas) {
        c.drawColor(Palette.BG)
        val e = engine
        c.save(); c.clipRect(0f, fieldTop, w, fieldBottom)
        // Plain black battlefield: no grid, no lane or path line.
        c.drawColor(Palette.FIELD)
        if (e.goldenTimer > 0f) drawEmberTowerField(c, e)
        drawAncientsUnder(c)
        // Fortification (Shield tab): a ring around the tower whose brightness tracks its HP
        if (e.stats.wallMaxHp > 0) {
            val frac = (e.wallHp / e.stats.wallMaxHp).toFloat().coerceIn(0f, 1f)
            if (e.wallUp) {
                stroke.color = Palette.LINE_SOFT; stroke.alpha = (70 + 150 * frac).toInt(); stroke.strokeWidth = 5f * density
                c.drawCircle(sx(e.towerX), sy(e.towerY), e.wallRadius * scale, stroke)
            } else {
                stroke.color = Palette.LINE_SOFT; stroke.alpha = 60; stroke.strokeWidth = 1f * density
                c.drawCircle(sx(e.towerX), sy(e.towerY), e.wallRadius * scale, stroke)
            }
            stroke.strokeWidth = 2f * density; stroke.alpha = 255
            fill.alpha = 255
        }
        // land mines: small ember crosses (tower-side, cheap)
        stroke.color = Palette.EMBER; stroke.alpha = 220
        for (m in e.mines) {
            val mx = sx(m.x); val my = sy(m.y); val r = GameEngine.MINE_RADIUS * scale
            c.drawLine(mx - r, my, mx + r, my, stroke); c.drawLine(mx, my - r, mx, my + r, stroke)
        }
        stroke.alpha = 255
        drawRosterAuras(c, e)
        // mobs
        for (m in e.mobs) {
            if (!m.alive) continue
            val frac = (m.hp / m.maxHp).toFloat().coerceIn(0f, 1f)
            val heading = ShapeRenderer.headingTo(m.x, m.y, e.towerX, e.towerY)
            if (m.isBoss) shapes.drawBoss(c, sx(m.x), sy(m.y), m.radius * scale, heading)
            else {
                // Detonator glows hotter as it nears the tower; Centurion's outer ring cracks off at 50% HP.
                val heat = if (m.roster == RosterMob.DETONATOR) e.detonatorHeat(m) else 0f
                val cracked = m.roster == RosterMob.CENTURION && !e.ccImmune(m)
                shapes.draw(c, m.look, sx(m.x), sy(m.y), m.radius * scale, heading, m.hitFlash > 0, heat, cracked)
            }
            if (!m.isBoss && frac < 1f) {
                val bw = m.radius * scale * 1.6f; val top = sy(m.y) - m.radius * scale - 8 * density
                fill.color = Palette.BG_PANEL; fill.alpha = 255; c.drawRect(sx(m.x) - bw / 2, top, sx(m.x) + bw / 2, top + 3 * density, fill)
                fill.color = Palette.LINE
                c.drawRect(sx(m.x) - bw / 2, top, sx(m.x) - bw / 2 + bw * frac, top + 3 * density, fill)
                if (m.shield > 0 && m.maxShield > 0) {
                    stroke.color = Palette.LINE; stroke.alpha = (60 + 140 * (m.shield / m.maxShield)).toInt()
                    c.drawCircle(sx(m.x), sy(m.y), m.radius * scale * 1.35f, stroke)
                }
            }
        }
        // Hollow Eye: a slit across its lens that opens as it charges (about 5 s), and its beam once it fires.
        stroke.strokeCap = Paint.Cap.ROUND
        for (m in e.mobs) {
            if (!m.alive || m.look.shape != MobShape.HOLLOW_EYE) continue
            val ex = sx(m.x); val ey = sy(m.y); val r = m.radius * scale
            val ang = ShapeRenderer.headingTo(m.x, m.y, e.towerX, e.towerY)
            val px = -kotlin.math.sin(ang).toFloat(); val py = kotlin.math.cos(ang).toFloat()   // across the lens
            val half = r * (0.15f + 0.55f * m.eyeCharge.coerceIn(0f, 1f))
            stroke.color = if (m.eyeBeam > 0f) Palette.GOLD else Palette.EMBER
            stroke.alpha = (90 + 165 * m.eyeCharge.coerceIn(0f, 1f)).toInt()
            stroke.strokeWidth = 2.2f * density
            c.drawLine(ex - px * half, ey - py * half, ex + px * half, ey + py * half, stroke)
            if (m.eyeBeam > 0f) {
                stroke.alpha = (255 * (m.eyeBeam / HollowEye.BEAM_SECONDS).coerceIn(0f, 1f)).toInt()
                stroke.strokeWidth = 3f * density
                c.drawLine(ex, ey, sx(e.towerX), sy(e.towerY), stroke)
            }
        }
        stroke.alpha = 255; stroke.strokeCap = Paint.Cap.BUTT
        drawRosterBeams(c, e)
        drawLegendaryShimmer(c, e)
        // shots
        fill.alpha = 255
        for (s in e.shots) {
            fill.color = when (s.crit) { 2 -> Palette.TEXT; 1 -> Palette.GOLD; else -> Palette.EMBER }
            c.drawCircle(sx(s.x), sy(s.y), 3.2f * density, fill)
        }
        fill.color = Palette.EMBER_FILL
        for (s in e.enemyShots) c.drawCircle(sx(s.x), sy(s.y), 4f * density, fill)
        drawAncientsOver(c)
        drawHive(c)
        drawFx(c)
        drawTower(c)
        drawInstantEmberShots(c)
        drawStream(c)
        drawBossBar(c)
        if (e.requisitionTimer > 0f) {
            // Requisition: sleek 4-segment rotating Burnished Gold collector ring tightly outside the Ember Tower ring.
            val full = e.longHaulDuration(Ancient.REQUISITION).coerceAtLeast(1f)
            val env = uwEnvelope(e.requisitionTimer, full, 0.35f)
            val rr = GameEngine.TOWER_RADIUS * scale * 1.36f
            val cx = sx(e.towerX); val cy = sy(e.towerY)
            val rot = (e.time * 38f) % 360f
            tmp.set(cx - rr, cy - rr, cx + rr, cy + rr)
            stroke.color = Palette.GOLD; stroke.alpha = (165 * env).toInt(); stroke.strokeWidth = 1.5f * density
            for (k in 0 until 4) c.drawArc(tmp, rot + k * 90f, 52f, false, stroke)
            stroke.strokeWidth = 2f * density; stroke.alpha = 255
        }
        // orbs
        fill.color = Palette.TEXT; fill.alpha = 255
        for (i in 0 until e.stats.orbs) {
            val (ox, oy) = e.orbPosition(i)
            c.drawCircle(sx(ox), sy(oy), GameEngine.ORB_RADIUS * scale, fill)
        }
        c.restore()
        drawHud(c)
        drawBar(c)
        // Pause UI is an Android panel hosted by GameActivity (so Workshop etc. are real buttons).
        if (e.gameOver) drawOverlay(c, "THE WALL FELL", "Return to menu", null)
    }

    /**
     * Minigun mode (> 60 shots/s). Without Instant Ember: a continuous jittering tracer from the tower to the current
     * target plus a muzzle flash. With Instant Ember: one Instant Ember shot per recorded stream target (primary +
     * every Chain Barrage extra), each phase-staggered so the volley stays alive instead of pulsing in lockstep.
     */
    private fun drawStream(c: Canvas) {
        val e = engine
        if (e.streamTimer <= 0f) return
        if (e.stats.lightSpeed) {
            val n = e.streamTargetCount
            if (n == 0) {
                drawInstantEmberShot(c, e.towerX, e.towerY, e.streamX, e.streamY, emberCycle(0), 0)
            } else {
                for (i in 0 until n) drawInstantEmberShot(c, e.towerX, e.towerY, e.streamTargetX[i], e.streamTargetY[i], emberCycle(i), 0)
            }
            resetPaints()
            return
        }
        val cx = sx(e.towerX); val cy = sy(e.towerY); val tx = sx(e.streamX); val ty = sy(e.streamY)
        val d = hypot(tx - cx, ty - cy).coerceAtLeast(1f)
        val ux = (tx - cx) / d; val uy = (ty - cy) / d
        val flick = 0.6f + 0.4f * sin(e.time * 90f)
        stroke.color = Palette.GOLD; stroke.alpha = (200 * flick).toInt(); stroke.strokeWidth = (2f + 2f * flick) * density
        c.drawLine(cx + ux * GameEngine.TOWER_RADIUS * scale, cy + uy * GameEngine.TOWER_RADIUS * scale, tx, ty, stroke)
        stroke.color = Palette.TEXT; stroke.alpha = (230 * flick).toInt(); stroke.strokeWidth = 1f * density
        c.drawLine(cx + ux * GameEngine.TOWER_RADIUS * scale, cy + uy * GameEngine.TOWER_RADIUS * scale, tx, ty, stroke)
        fill.color = Palette.GOLD; fill.alpha = (230 * flick).toInt()
        c.drawCircle(cx + ux * GameEngine.TOWER_RADIUS * scale * 1.25f, cy + uy * GameEngine.TOWER_RADIUS * scale * 1.25f, 5f * density * flick, fill)
        resetPaints()
    }

    private fun resetPaints() {
        fill.alpha = 255; stroke.alpha = 255; stroke.strokeWidth = 2f * density
    }

    /** Repeating 0..1 progress for batched Instant Ember shot [i], offset per target. */
    private fun emberCycle(i: Int): Float {
        val v = engine.time / EMBER_CYCLE_SECONDS + i * EMBER_STAGGER
        return v - kotlin.math.floor(v)
    }

    /** Standard mode (<= 60 shots/s): every Instant Ember effect, drawn above the tower so the muzzle launch stays visible. */
    private fun drawInstantEmberShots(c: Canvas) {
        for (f in engine.fx) {
            if (f.kind != FxKind.BEAM) continue
            val a = (f.life / f.maxLife).coerceIn(0f, 1f)
            drawInstantEmberShot(c, f.x, f.y, f.x2, f.y2, 1f - a, f.color)
        }
        resetPaints()
    }

    /**
     * Instant Ember shot from ([x1], [y1]) to ([x2], [y2]) at progress [p] (0..1):
     * a short tapered ember bolt fires out of the muzzle, vanishes for a split second mid-flight (nothing is drawn
     * between the tower and the target), then reappears near the target, materializing as it closes in, and lands
     * with a crisp impact flare. Never a straight line from tower to target. [crit]: 0 normal, 1 crit, 2 super crit.
     */
    private fun drawInstantEmberShot(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, p: Float, crit: Int) {
        val cx = sx(x1); val cy = sy(y1); val tx = sx(x2); val ty = sy(y2)
        val dx = tx - cx; val dy = ty - cy
        val d = hypot(dx, dy).coerceAtLeast(1f)
        val ux = dx / d; val uy = dy / d
        val body = when (crit) { 2 -> Palette.TEXT; 1 -> Palette.GOLD; else -> Palette.EMBER }
        val muzzle = (GameEngine.TOWER_RADIUS * scale).coerceAtMost(d * 0.3f)
        if (p < LAUNCH_END) {
            val q = (p / LAUNCH_END).coerceIn(0f, 1f)
            // Head travels from the muzzle out to about 30% of the path; the bolt shortens and dims as it leaves.
            val head = muzzle + (d * 0.30f - muzzle).coerceAtLeast(0f) * q
            val len = (d * 0.13f).coerceIn(7f * density, 34f * density) * (1f - 0.45f * q)
            val tail = (head - len).coerceAtLeast(muzzle * 0.6f)
            val alpha = (255 * (1f - 0.55f * q)).toInt()
            drawEmberBolt(c, cx, cy, ux, uy, tail, head, body, alpha)
            // Launch spark at the muzzle, brightest at the moment of firing.
            val spark = 1f - q
            fill.color = Palette.GOLD; fill.alpha = (200 * spark).toInt()
            c.drawCircle(cx + ux * muzzle, cy + uy * muzzle, (5.5f * spark + 1.5f) * density, fill)
            fill.color = Palette.TEXT; fill.alpha = (240 * spark).toInt()
            c.drawCircle(cx + ux * muzzle, cy + uy * muzzle, (2.6f * spark + 0.6f) * density, fill)
        } else if (p < REENTRY_START) {
            // Vanished mid-flight: a clean open gap, nothing drawn.
        } else {
            val q = ((p - REENTRY_START) / (1f - REENTRY_START)).coerceIn(0f, 1f)
            val appear = (q / 0.55f).coerceIn(0f, 1f)          // gradual materialization
            val ease = appear * appear
            if (q < 0.94f) {
                // Head closes from about 68% of the path onto the target.
                val head = d * (0.68f + 0.32f * q)
                val len = (d * 0.13f).coerceIn(7f * density, 34f * density) * (0.45f + 0.55f * appear)
                val tail = (head - len).coerceAtLeast(d * 0.5f)
                drawEmberBolt(c, cx, cy, ux, uy, tail, head, body, (255 * ease).toInt())
            }
            if (p >= IMPACT_START) {
                val f = ((p - IMPACT_START) / (1f - IMPACT_START)).coerceIn(0f, 1f)
                val fade = 1f - f
                // Impact flare: expanding Burnished Gold ring, Ember Orange halo and a Warm Cream hot core.
                stroke.color = Palette.GOLD; stroke.alpha = (235 * fade).toInt(); stroke.strokeWidth = (2.4f - 1.2f * f) * density
                c.drawCircle(tx, ty, (4f + 13f * f) * density, stroke)
                fill.color = Palette.EMBER; fill.alpha = (110 * fade).toInt()
                c.drawCircle(tx, ty, (7f + 6f * f) * density, fill)
                fill.color = Palette.TEXT; fill.alpha = (255 * fade).toInt()
                c.drawCircle(tx, ty, (4.2f * fade + 0.8f) * density, fill)
            }
        }
    }

    /** Short tapered bolt along the unit direction ([ux], [uy]) from [tail] to [head] (distances from the tower), fading toward the tail. */
    private fun drawEmberBolt(c: Canvas, cx: Float, cy: Float, ux: Float, uy: Float, tail: Float, head: Float, body: Int, alpha: Int) {
        if (alpha <= 0 || head <= tail) return
        val steps = 4
        for (i in 0 until steps) {
            val t0 = i / steps.toFloat(); val t1 = (i + 1) / steps.toFloat()
            val s0 = tail + (head - tail) * t0; val s1 = tail + (head - tail) * t1
            stroke.color = body; stroke.alpha = (alpha * t1 * t1).toInt()
            stroke.strokeWidth = (0.8f + 3.4f * t1) * density
            c.drawLine(cx + ux * s0, cy + uy * s0, cx + ux * s1, cy + uy * s1, stroke)
        }
        // Warm Cream hot tip.
        fill.color = Palette.TEXT; fill.alpha = alpha
        c.drawCircle(cx + ux * head, cy + uy * head, 1.9f * density, fill)
    }

    /** The tower is a hollow Ember Orange ring; Ember Tower shifts it to radiant molten gold with a pulsing halo and rotating rays. */
    private fun drawTower(c: Canvas) {
        val e = engine
        val cx = sx(e.towerX); val cy = sy(e.towerY)
        val width = 2.5f * density
        // Inset by half the stroke so the outer edge stays at TOWER_RADIUS (gameplay size).
        val r = (GameEngine.TOWER_RADIUS * scale - width / 2f).coerceAtLeast(width)
        if (e.goldenTimer > 0f) {
            val full = e.ancients.v(Ancient.EMBER_TOWER, 1).toFloat().coerceAtLeast(1f)
            val env = uwEnvelope(e.goldenTimer, full, 0.35f)
            // Molten gold tower ring, same crisp 2.5 dp stroke as the idle ring, with a faint warm hairline.
            stroke.color = GOLD_BRIGHT; stroke.alpha = 255; stroke.strokeWidth = width
            c.drawCircle(cx, cy, r, stroke)
            stroke.color = Palette.TEXT; stroke.alpha = (90 * env).toInt(); stroke.strokeWidth = 0.8f * density
            c.drawCircle(cx, cy, r, stroke)
        } else {
            // Ember Orange (#FF7A1A) tower ring to match Emberwatch's orange theme.
            stroke.color = Palette.EMBER; stroke.alpha = 255; stroke.strokeWidth = width
            c.drawCircle(cx, cy, r, stroke)
        }
        stroke.strokeWidth = 2f * density; stroke.alpha = 255
    }


    /**
     * Boss health bar, docked in the gap between the tower ring and the top edge of the upgrade panel (expanded or
     * collapsed). It never sits on the boss itself: BOSS label, a slim Ember Orange bar and the "current / max (pct)" readout.
     */
    private fun drawBossBar(c: Canvas) {
        val e = engine
        var hp = 0.0; var max = 0.0
        for (m in e.mobs) if (m.alive && m.isBoss) { hp = WaveRules.finiteSum(hp, m.hp.coerceAtLeast(0.0)); max = WaveRules.finiteSum(max, m.maxHp) }
        if (max <= 0.0) return
        val frac = (hp / max).toFloat().coerceIn(0f, 1f)
        val pct = if (hp > 0.0) Math.round(frac * 100f).coerceAtLeast(1) else 0
        val ringBottom = sy(e.towerY) + GameEngine.TOWER_RADIUS * scale
        val gap = (fieldBottom - ringBottom).coerceAtLeast(0f)
        val bh = minOf(14f * density, (gap - 3f * density).coerceAtLeast(6f * density))
        val top = ringBottom + (gap - bh) / 2f
        if (top + bh > fieldBottom) return
        val margin = 8f * density
        var x0 = margin
        // The cooldown pips sit at the left of the same strip; start the bar to their right.
        val pips = Ancient.active.count { e.has(it) }
        if (pips > 0) x0 = margin + pipStep(pips) * pips + 4f * density
        val x1 = w - margin
        val cy = top + bh / 2f
        text.textSize = bh * 0.72f; Fonts.applyRun(text, bold = true); text.textAlign = Paint.Align.LEFT
        val base = cy - (text.fontMetrics.ascent + text.fontMetrics.descent) / 2f
        val label = "BOSS"
        val labelW = text.measureText(label)
        var readout = "${NumberFormat.compact(hp)} / ${NumberFormat.compact(max)} ($pct%)"
        var readW = text.measureText(readout)
        val minTrack = 70f * density
        if (x1 - x0 - labelW - readW - 16f * density < minTrack) { readout = "$pct%"; readW = text.measureText(readout) }
        val tx0 = x0 + labelW + 6f * density; val tx1 = x1 - readW - 6f * density
        text.color = Palette.EMBER; text.alpha = 255; c.drawText(label, x0, base, text)
        text.color = Palette.TEXT; text.textAlign = Paint.Align.RIGHT; c.drawText(readout, x1, base, text)
        text.textAlign = Paint.Align.LEFT
        val bw = 1.5f * density
        tmp.set(tx0, top, tx1, top + bh)
        fill.color = Palette.HUD_PANEL; fill.alpha = 255; c.drawRoundRect(tmp, bh / 2, bh / 2, fill)
        val inset = bw + 1.5f * density
        val fx1 = tx0 + inset + (tx1 - tx0 - 2 * inset) * frac
        if (frac > 0f) {
            val ih = bh - 2 * inset
            tmp.set(tx0 + inset, top + inset, maxOf(fx1, tx0 + inset + ih), top + bh - inset)
            fill.color = Palette.EMBER; c.drawRoundRect(tmp, ih / 2, ih / 2, fill)
        }
        tmp.set(tx0, top, tx1, top + bh)
        stroke.color = Palette.EMBER; stroke.alpha = 255; stroke.strokeWidth = bw
        tmp.inset(bw / 2, bw / 2); c.drawRoundRect(tmp, bh / 2, bh / 2, stroke)
        stroke.strokeWidth = 2f * density; fill.alpha = 255
    }

    private fun drawFx(c: Canvas) {
        for (f in engine.fx) {
            val a = (f.life / f.maxLife).coerceIn(0f, 1f)
            when (f.kind) {
                FxKind.BEAM -> {}   // Instant Ember shots are drawn above the tower by drawInstantEmberShots
                FxKind.CHAIN -> { stroke.color = Palette.LINE; stroke.alpha = (255 * a).toInt(); c.drawLine(sx(f.x), sy(f.y), sx(f.x2), sy(f.y2), stroke) }
                FxKind.FIRECHAIN -> drawFirechainLink(c, f, a)
                FxKind.NOVA -> { stroke.color = Palette.EMBER; stroke.alpha = (255 * a).toInt(); c.drawCircle(sx(f.x), sy(f.y), f.x2 * scale * (1 - a * 0.7f), stroke) }
                FxKind.POP -> { stroke.color = f.color; stroke.alpha = (200 * a).toInt(); c.drawCircle(sx(f.x), sy(f.y), f.x2 * scale * (2 - a), stroke) }
                FxKind.SIPHON -> {
                    // Requisition: fine golden siphon filament from the kill point to the tower with swift shimmering motes.
                    val burst = f.color == 1
                    val prog = 1f - a
                    stroke.color = Palette.GOLD; stroke.alpha = ((if (burst) 180 else 125) * a).toInt().coerceIn(0, 255)
                    stroke.strokeWidth = (if (burst) 1.6f else 1.1f) * density
                    c.drawLine(sx(f.x), sy(f.y), sx(f.x2), sy(f.y2), stroke)
                    for (k in 0 until 3) {
                        val t = ((prog * 1.15f + k * 0.28f) % 1f)
                        val px = f.x + (f.x2 - f.x) * t; val py = f.y + (f.y2 - f.y) * t
                        fill.color = if (k == 0) Palette.TEXT else GOLD_BRIGHT
                        fill.alpha = (225 * a * (1f - 0.35f * t)).toInt().coerceIn(0, 255)
                        c.drawCircle(sx(px), sy(py), (if (burst) 3.0f else 2.1f) * density, fill)
                    }
                    stroke.color = if (burst) GOLD_BRIGHT else Palette.GOLD
                    stroke.alpha = (185 * a).toInt(); stroke.strokeWidth = 1.3f * density
                    val r0 = (7f + 18f * prog) * density * (if (burst) 1.35f else 1f)
                    c.drawCircle(sx(f.x), sy(f.y), r0, stroke)
                    if (burst) {
                        stroke.color = Palette.TEXT; stroke.alpha = (150 * a).toInt(); stroke.strokeWidth = 0.9f * density
                        c.drawCircle(sx(f.x), sy(f.y), r0 * 0.65f, stroke)
                    }
                    stroke.strokeWidth = 2f * density; fill.alpha = 255; stroke.alpha = 255
                }
                FxKind.CONVERT -> {
                    // Hive conversion flash: crisp thin gold-and-cream ring blooming out of the converted mob.
                    val prog = 1f - a
                    stroke.color = Palette.GOLD; stroke.alpha = (200 * a).toInt(); stroke.strokeWidth = 1.6f * density
                    c.drawCircle(sx(f.x), sy(f.y), f.x2 * scale * (1f + 1.35f * prog), stroke)
                    stroke.color = Palette.TEXT; stroke.alpha = (170 * a).toInt(); stroke.strokeWidth = 0.9f * density
                    c.drawCircle(sx(f.x), sy(f.y), f.x2 * scale * (1f + 0.85f * prog), stroke)
                    stroke.strokeWidth = 2f * density; stroke.alpha = 255
                }
                FxKind.GOLDEN -> {
                    // Activation corona pulse: expanding crisp gold ring + 8 short radial rays from the tower.
                    val prog = 1f - a
                    val cx = sx(f.x); val cy = sy(f.y)
                    val baseR = GameEngine.TOWER_RADIUS * scale
                    val ringR = baseR * (1.05f + 0.90f * prog)
                    stroke.color = GOLD_BRIGHT; stroke.alpha = (210 * a).toInt(); stroke.strokeWidth = 2.0f * density
                    c.drawCircle(cx, cy, ringR, stroke)
                    stroke.color = Palette.TEXT; stroke.alpha = (160 * a).toInt(); stroke.strokeWidth = 1.0f * density
                    val ray0 = baseR * (1.08f + 0.55f * prog); val ray1 = ray0 + baseR * 0.30f * a
                    for (k in 0 until 8) {
                        val ang = (Math.PI * 0.25 * k).toFloat()
                        c.drawLine(cx + cos(ang) * ray0, cy + sin(ang) * ray0, cx + cos(ang) * ray1, cy + sin(ang) * ray1, stroke)
                    }
                    stroke.strokeWidth = 2f * density; stroke.alpha = 255
                }
                FxKind.SHOCK -> { stroke.color = Palette.LINE; stroke.alpha = (200 * a).toInt(); c.drawCircle(sx(f.x), sy(f.y), f.x2 * scale * (1.1f - a * 0.6f), stroke) }
                FxKind.FREE, FxKind.LAST_STAND -> {
                    text.color = if (f.kind == FxKind.FREE) Palette.LINE else Palette.EMBER; text.alpha = (255 * a).toInt()
                    text.textSize = 16 * density; text.textAlign = Paint.Align.CENTER; Fonts.applyRun(text, bold = true)
                    c.drawText(if (f.kind == FxKind.FREE) "FREE UPGRADE" else "LAST STAND", sx(f.x), sy(f.y) - (1 - a) * 30 * density, text)
                    text.textAlign = Paint.Align.LEFT; text.alpha = 255
                }
                FxKind.WAVE_FREE -> {
                    // Wave-end free upgrade notice: Warm Cream text in an Ember Orange outlined pill.
                    text.textSize = 17 * density; text.textAlign = Paint.Align.CENTER; Fonts.applyRun(text, bold = true)
                    val cx = sx(f.x); val cy = sy(f.y) - (1 - a) * 18 * density
                    val tw = text.measureText(f.label)
                    val padX = 12 * density; val h = 28 * density
                    val fade = (a * 3f).coerceIn(0f, 1f)
                    tmp.set(cx - tw / 2 - padX, cy - h * 0.72f, cx + tw / 2 + padX, cy + h * 0.28f)
                    fill.color = Palette.FIELD; fill.alpha = (225 * fade).toInt(); c.drawRoundRect(tmp, h / 2, h / 2, fill)
                    stroke.color = Palette.EMBER; stroke.alpha = (255 * fade).toInt(); stroke.strokeWidth = 1.5f * density
                    c.drawRoundRect(tmp, h / 2, h / 2, stroke)
                    text.color = Palette.TEXT; text.alpha = (255 * fade).toInt()
                    c.drawText(f.label, cx, cy, text)
                    text.textAlign = Paint.Align.LEFT; text.alpha = 255; stroke.strokeWidth = 2f * density
                }
                FxKind.BOSS_WARN -> {
                    text.color = Palette.EMBER; text.alpha = (255 * a).toInt(); text.textSize = 22 * density; Fonts.applyRun(text, bold = true)
                    text.textAlign = Paint.Align.CENTER; c.drawText("BOSS", w / 2, fieldTop + 60 * density, text)
                    text.textAlign = Paint.Align.LEFT; text.alpha = 255
                }
            }
        }
        fill.alpha = 255; stroke.alpha = 255
    }


    // ---------------------------------------------------------------- locked 12-mob roster visuals (Dec 26, 2026)

    /** Cleric: static circular continuous-heal aura. Sovereign Warlord: Haste-Core continuous 2x speed field. */
    private fun drawRosterAuras(c: Canvas, e: GameEngine) {
        for (m in e.mobs) {
            if (!m.alive) continue
            val radius = when (m.roster) {
                RosterMob.CLERIC -> RosterMob.CLERIC_AURA_RADIUS
                RosterMob.SOVEREIGN_WARLORD -> RosterMob.HASTE_RADIUS
                else -> continue
            }
            val color = MobPalette.of(m.look.shape)
            val cx = sx(m.x); val cy = sy(m.y); val rr = radius * scale
            fill.color = color; fill.alpha = 16
            c.drawCircle(cx, cy, rr, fill)
            stroke.color = color; stroke.alpha = 70; stroke.strokeWidth = 1.4f * density
            c.drawCircle(cx, cy, rr, stroke)
        }
        fill.alpha = 255; stroke.alpha = 255; stroke.strokeWidth = 2f * density
    }

    /** Sniper: thin crimson laser sightline while charging (brighter as the charge fills) and a bright shot flash. Suppressor: continuous beam to the tower while engaged. */
    private fun drawRosterBeams(c: Canvas, e: GameEngine) {
        stroke.strokeCap = Paint.Cap.ROUND
        for (m in e.mobs) {
            if (!m.alive || !m.engaged) continue
            when (m.roster) {
                RosterMob.SNIPER -> {
                    val color = MobPalette.of(m.look.shape)
                    if (m.sniperBeam > 0f) {
                        stroke.color = MobPalette.mix(color, 0xFFFFFFFF.toInt(), 0.5f)
                        stroke.alpha = (255 * (m.sniperBeam / RosterMob.SNIPER_SHOT_VISIBLE).coerceIn(0f, 1f)).toInt()
                        stroke.strokeWidth = 3f * density
                    } else {
                        stroke.color = color
                        stroke.alpha = (40 + 150 * m.sniperCharge.coerceIn(0f, 1f)).toInt()
                        stroke.strokeWidth = 1f * density
                    }
                    c.drawLine(sx(m.x), sy(m.y), sx(e.towerX), sy(e.towerY), stroke)
                }
                RosterMob.SUPPRESSOR -> {
                    stroke.color = MobPalette.of(m.look.shape); stroke.alpha = 190
                    stroke.strokeWidth = 2.4f * density
                    c.drawLine(sx(m.x), sy(m.y), sx(e.towerX), sy(e.towerY), stroke)
                }
                else -> {}
            }
        }
        stroke.alpha = 255; stroke.strokeWidth = 2f * density; stroke.strokeCap = Paint.Cap.BUTT
    }

    /** Legendary arrival: faint Ember Orange shimmer along the top (entry) edge, fading in and out over 1.5 s. */
    private fun drawLegendaryShimmer(c: Canvas, e: GameEngine) {
        val left = e.legendaryCueLeft
        if (left <= 0f) return
        val t = (1f - left / RosterMob.LEGENDARY_CUE_SECONDS).coerceIn(0f, 1f)
        val a = (kotlin.math.sin(t * Math.PI).toFloat() * 70f).toInt().coerceIn(0, 90)
        val band = 26f * density
        val paint = legendaryShimmerPaint
        paint.shader = LinearGradient(0f, fieldTop, 0f, fieldTop + band, (a shl 24) or (Palette.EMBER and 0x00FFFFFF), 0x00000000, Shader.TileMode.CLAMP)
        c.drawRect(0f, fieldTop, w, fieldTop + band, paint)
        playLegendaryChime(e)
    }

    private val legendaryShimmerPaint = Paint()
    private var legendaryChimeSeq = 0
    private var legendaryTone: android.media.ToneGenerator? = null

    /** Soft low chime once per Legendary arrival, only when sound is on. */
    private fun playLegendaryChime(e: GameEngine) {
        if (e.legendaryCueSeq == legendaryChimeSeq) return
        legendaryChimeSeq = e.legendaryCueSeq
        if (!e.save.soundOn) return
        try {
            val tone = legendaryTone ?: android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 35).also { legendaryTone = it }
            tone.startTone(android.media.ToneGenerator.TONE_CDMA_LOW_L, 220)
        } catch (ex: Exception) {
            // Audio unavailable: the shimmer and label still show.
        }
    }

    /** Tiny fading Legendary name just under the wave counter. */
    private fun drawLegendaryLabel(c: Canvas, e: GameEngine) {
        val left = e.legendaryCueLeft
        if (left <= 0f || e.legendaryCueName.isEmpty()) return
        val t = (left / RosterMob.LEGENDARY_CUE_SECONDS).coerceIn(0f, 1f)
        val oldSize = text.textSize; val oldColor = text.color; val oldAlign = text.textAlign
        text.textSize = 9f * density; text.color = Palette.EMBER; text.alpha = (200 * t).toInt()
        text.textAlign = Paint.Align.LEFT
        c.drawText(e.legendaryCueName, waveLabel.left, hud.top + 35 * density, text)
        text.alpha = 255; text.textSize = oldSize; text.color = oldColor; text.textAlign = oldAlign
    }

    private fun drawHud(c: Canvas) {
        val e = engine
        fill.color = HubTileStyle.BG; fill.alpha = 255
        c.drawRect(0f, 0f, w, hud.bottom, fill)
        text.color = Palette.TEXT; text.textSize = 18 * density; Fonts.applyRun(text, bold = true)
        c.drawText("WAVE ${e.wave}  S${e.stage}", waveLabel.left, hud.top + 24 * density, text)
        drawLegendaryLabel(c, e)
        drawCurrencyStrip(c)
        // health bar
        val hbL = waveLabel.left; val hbR = speedBtn.left - 10 * density; val hbT = hud.bottom - 10 * density
        fill.color = Palette.BG; c.drawRect(hbL, hbT, hbR, hbT + 5 * density, fill)
        fill.color = if (e.godMode) Palette.LINE else Palette.EMBER
        c.drawRect(hbL, hbT, hbL + (hbR - hbL) * (e.health / e.maxHealth).toFloat().coerceIn(0f, 1f), hbT + 5 * density, fill)
        text.color = Palette.TEXT; text.textAlign = Paint.Align.RIGHT
        c.drawText("${NumberFormat.compact(max(0.0, e.health))} / ${NumberFormat.compact(e.maxHealth)}", hbR, hbT - 4 * density, text)
        text.textAlign = Paint.Align.LEFT
        button(c, speedBtn, com.toasteralley.emberwatch.core.GameSpeeds.label(e.speed) + if (e.rapidActive) "!" else "", BtnStyle.OUTLINE)
        button(c, gearBtn, "II", BtnStyle.OUTLINE)
        drawStatsIcon(c, statsBtn)
    }

    /** Slim centered Ember Orange chamfered strip holding the in-run Ember and Cash readout. */
    private fun drawCurrencyStrip(c: Canvas) {
        if (currencyStrip.isEmpty) return
        // Width follows the live Ember / Cash text; vertical placement stays where layout put it.
        layoutCurrencyStripWidth()
        val r = currencyStrip
        val cut = 7f * density
        val path = Path()
        path.moveTo(r.left + cut, r.top)
        path.lineTo(r.right - cut, r.top)
        path.lineTo(r.right, r.top + cut)
        path.lineTo(r.right, r.bottom - cut)
        path.lineTo(r.right - cut, r.bottom)
        path.lineTo(r.left + cut, r.bottom)
        path.lineTo(r.left, r.bottom - cut)
        path.lineTo(r.left, r.top + cut)
        path.close()
        fill.color = 0xFF000000.toInt(); fill.alpha = 230
        c.drawPath(path, fill)
        fill.alpha = 255
        stroke.color = Palette.EMBER; stroke.strokeWidth = 1.5f * density
        c.drawPath(path, stroke)
        stroke.strokeWidth = 2f * density
        val label = currencyLabel()
        text.textSize = 12f * density
        Fonts.applyRun(text, bold = true)
        text.textAlign = Paint.Align.CENTER
        val baseline = r.centerY() - (text.fontMetrics.ascent + text.fontMetrics.descent) / 2f
        val ember = "Ember ${NumberFormat.compact(engine.runEmber)}"
        val cash = "Cash ${NumberFormat.compact(engine.cash)}"
        val gap = text.measureText("    ")
        val emberW = text.measureText(ember)
        val cashW = text.measureText(cash)
        val total = emberW + gap + cashW
        var x = r.centerX() - total / 2f
        text.textAlign = Paint.Align.LEFT
        text.color = Palette.EMBER
        c.drawText(ember, x, baseline, text)
        x += emberW + gap
        text.color = Palette.TEXT
        c.drawText(cash, x, baseline, text)
        text.color = Palette.TEXT
    }

    /** Outline-only bar-chart glyph: baseline plus three bars of rising height (no fill, no glow). */
    private fun drawStatsIcon(c: Canvas, r: RectF) {
        button(c, r, "", BtnStyle.OUTLINE)
        val pad = r.width() * 0.26f
        val left = r.left + pad; val right = r.right - pad; val bottom = r.bottom - pad; val top = r.top + pad
        val bw = (right - left) / 5f
        val old = stroke.strokeWidth
        stroke.strokeWidth = 1.6f * density; stroke.color = Palette.TEXT
        c.drawLine(left - bw * 0.3f, bottom, right + bw * 0.3f, bottom, stroke)
        val heights = floatArrayOf(0.45f, 0.75f, 1f)
        for (i in 0 until 3) {
            val x0 = left + bw * (i * 2); val x1 = x0 + bw
            tmp.set(x0, bottom - (bottom - top) * heights[i], x1, bottom)
            c.drawRect(tmp, stroke)
        }
        stroke.strokeWidth = old
    }

    private fun drawBar(c: Canvas) {
        val e = engine
        val collapsed = e.save.runPanelCollapsed
        if (!collapsed) {
            // Tower lock: slightly transparent backdrop so the battlefield and the tower show through at their fixed spot.
            fill.color = 0x00000000; fill.alpha = PANEL_BACKDROP_ALPHA
            // The sheet runs to the bottom edge so the area under the navigation inset is covered as before.
            c.drawRect(overlay.left, overlay.top, overlay.right, h, fill)
            fill.alpha = 255
        }
        // The quantity / UPGRADES strip stays opaque: bottom of the screen when collapsed, top row of the sheet when open.
        fill.color = HubTileStyle.BG; fill.alpha = 255
        if (collapsed) c.drawRect(0f, strip.top, w, h, fill) else c.drawRect(strip, fill)
        // 1.3.50: in-run buy amounts above x1 are unlocked by Bellows Draw research; locked chips are dimmed with a lock glyph.
        val panel = RunShop.panelOf(tab)
        val selected = BellowsDraw.runTier(e.save, panel)
        BulkTier.entries.forEachIndexed { i, tier ->
            chip(c, bulkBtns[i], tier.label, tier == selected, locked = !BellowsDraw.isUnlocked(e.save, tier))
        }
        button(c, collapseBtn, if (collapsed) "UPGRADES" else "HIDE", BtnStyle.LIT)
        if (!collapsed) {
        tabBtns.forEachIndexed { i, r -> button(c, r, WorkshopTab.entries[i].label, if (WorkshopTab.entries[i] == tab) BtnStyle.ACTIVE else BtnStyle.LIT, PANEL_CARD_ALPHA) }
        drawUpgradeList(c)
        } // end if (!collapsed)
        // ancient cooldown pips just above the bar (cooldown-based Ancients; Watchfire / Firechain are always on)
        var x = 8 * density
        val cy = bar.top - 14 * density
        val pipCount = Ancient.active.count { e.has(it) }
        val step = pipStep(pipCount)
        val k = (step / (46f * density)).coerceAtMost(1f)
        for (uw in Ancient.active) {
            if (!e.has(uw)) continue
            val full = e.cooldownOf(uw)
            val cd = if (full == null || full <= 0f) 0f else ((e.uwCooldown[uw] ?: 0f).coerceAtLeast(0f) / full).coerceIn(0f, 1f)
            val pr = 7 * density * k
            stroke.color = Palette.LINE_SOFT; c.drawCircle(x + pr, cy, pr, stroke)
            val activeNow = (uw == Ancient.REQUISITION && e.requisitionTimer > 0f) || (uw == Ancient.HIVE && e.hiveTimer > 0f)
            fill.color = if (uw == Ancient.EMBER_TOWER || uw == Ancient.REQUISITION) Palette.GOLD else Palette.EMBER
            fill.alpha = if (cd <= 0f || activeNow) 255 else 90
            tmp.set(x, cy - pr, x + 2 * pr, cy + pr)
            c.drawArc(tmp, -90f, 360f * (1 - cd), true, fill); fill.alpha = 255
            if (activeNow) {   // uptime left: warm cream ring while Requisition / Hive is active
                stroke.color = Palette.TEXT; stroke.strokeWidth = 2f * density
                c.drawCircle(x + pr, cy, pr + 1.5f * density, stroke)
                stroke.strokeWidth = 2f * density
            }
            text.textSize = 9 * density * max(k, 0.8f); text.color = if (activeNow) Palette.GOLD else Palette.TEXT_DIM; Fonts.applyRun(text)
            c.drawText(uwShort(uw), x + 2 * pr + 2 * density, cy + 3 * density, text)
            x += step
        }
    }

    /** The scrollable upgrade grid: clipped to [gridView], plus a slim scrollbar on the right edge when it overflows. */
    private fun drawUpgradeList(c: Canvas) {
        val e = engine
        if (!scroller.isFinished && scroller.computeScrollOffset()) { scrollY = scroller.currY.toFloat(); clampScroll() }
        val ups = tabUpgrades()
        c.save(); c.clipRect(gridView)
        val r = RectF()
        for (i in ups.indices) {
            cellRect(i, r)
            if (r.bottom < gridView.top || r.top > gridView.bottom) continue
            val u = ups[i]
            val cell = RunShop.cell(e, u)
            // Unaffordable-but-open cells are faded, not disabled; locked and maxed ones are drawn inert.
            // lit = affordable: translucent ember fill, crisp ember border, cream text. Dark = cannot afford / locked / maxed.
            val lit = cell.tappable && !cell.dim
            button(c, r, "", if (lit) BtnStyle.LIT else BtnStyle.DARK, PANEL_CARD_ALPHA)
            val fade = 255
            text.textAlign = Paint.Align.CENTER; text.color = if (lit) Palette.TEXT else Palette.DARK_TEXT; text.alpha = fade; text.textSize = 11.5f * density; Fonts.applyRun(text, bold = true)
            c.drawText(cell.title, r.centerX(), r.top + r.height() * 0.32f, text)
            text.color = if (lit) Palette.TEXT_SOFT else Palette.DARK_TEXT; text.alpha = fade; text.textSize = 10.5f * density; Fonts.applyRun(text)
            c.drawText(cell.value, r.centerX(), r.top + r.height() * 0.58f, text)
            text.color = if (lit) Palette.TEXT else Palette.DARK_TEXT; text.alpha = fade
            c.drawText(cell.button, r.centerX(), r.top + r.height() * 0.86f, text)
            text.alpha = 255
            text.textAlign = Paint.Align.LEFT
        }
        val max = maxScroll()
        if (max > 0f) {
            val trackH = gridView.height()
            val thumbH = (trackH * trackH / (trackH + max)).coerceAtLeast(24 * density)
            val top = gridView.top + (trackH - thumbH) * (scrollY / max)
            val bw = SCROLLBAR_DP * density
            val active = dragging || !scroller.isFinished
            fill.color = Palette.LINE; fill.alpha = if (active) 230 else 120
            tmp.set(w - bw - 1.5f * density, top, w - 1.5f * density, top + thumbH)
            c.drawRoundRect(tmp, bw / 2, bw / 2, fill); fill.alpha = 255
        }
        c.restore()
    }

    /** Horizontal pitch of the Ancient cooldown pips: 46 dp, squeezed so up to nine pips fit the screen width. */
    private fun pipStep(pips: Int): Float =
        if (pips <= 0) 46f * density else minOf(46f * density, (w - 16f * density) / pips)

    private fun uwShort(u: Ancient) = when (u) {
        Ancient.EMBER_TOWER -> "Tower"; Ancient.EMBER_VORTEX -> "Vortex"; Ancient.INFERNO_RING -> "Ring"
        Ancient.LIGHTHOUSE -> "Watch"; Ancient.ASHFALL -> "Ash"; Ancient.FIRECHAIN -> "Fchain"
        Ancient.SMART_MISSILES -> "Seek"; Ancient.INNER_LAND_MINES -> "Traps"; Ancient.MAGMA_POOL -> "Pool"
        Ancient.REQUISITION -> "Req"; Ancient.HIVE -> "Hive"
    }

    /** Smooth 0..1 fade-in/fade-out envelope for timed ancient effects. */
    private fun uwEnvelope(remaining: Float, fullDuration: Float, ramp: Float = 0.35f): Float {
        if (remaining <= 0f) return 0f
        val fadeOut = (remaining / ramp).coerceIn(0f, 1f)
        val elapsed = (fullDuration - remaining).coerceAtLeast(0f)
        val fadeIn = if (fullDuration > ramp * 1.5f) (elapsed / ramp).coerceIn(0f, 1f) else 1f
        return minOf(fadeIn, fadeOut)
    }

    /**
     * Magma Pool (top-down): keeps the #000000 battlefield crisp and readable while clearly marking the active
     * coverage band with a gently undulating molten horizon line, a narrow edge glow, and localized bubbling
     * hollow-outline magma pools inside the zone.
     */
    /**
     * Magma Pool (top-down): a faint red-orange magma tint over the drawn band, still perceptible when looked for,
     * with barely-there drifting crust plates, ember veins and bubbles, and the molten horizon line from the
     * liked clean design. Kept extremely subtle so the battlefield stays almost all black even with every
     * ancient active. The drawn band follows the gameplay lava coverage (35% of the field at Damage L0, 85% at
     * L30) and reaches the whole battlefield only at Damage L30. Gameplay coverage is unchanged.
     */
    private fun drawMagmaBlanket(c: Canvas, e: GameEngine) {
        val cov = e.magmaCoverage
        val drawn = bandVisualCoverage(cov, Ancients.MAGMA_COVERAGE_MIN, Ancients.MAGMA_COVERAGE_MAX)
        val fullScreen = cov >= Ancients.MAGMA_COVERAGE_MAX - 1e-6
        val top = if (fullScreen) fieldTop else sy(e.bandTop(drawn))
        val bottom = if (fullScreen) fieldBottom else sy(e.towerY)
        if (bottom <= top) return
        val full = e.ancients.v(Ancient.MAGMA_POOL, 1).toFloat().coerceAtLeast(1f)
        val env = uwEnvelope(e.swampTimer, full, 0.4f)
        val hgt = bottom - top
        val t = e.time
        val breathe = 0.5f + 0.5f * sin(t * 1.1f)

        // Faint molten base: a tiny red-orange shift over #000000 (alpha about 5-6 of 255).
        fill.color = MAGMA_BASE; fill.alpha = ((5 + 1 * breathe) * env).toInt()
        c.drawRect(0f, top, w, bottom, fill)

        // Barely-there crust plates drifting slowly upward.
        fill.color = Palette.LAVA_DEEP
        val plates = 9
        for (k in 0 until plates) {
            val px = w * (((k * 0.6180339f + 0.07f) % 1f))
            val drift = ((t * 0.018f + k * 0.37f) % 1f)
            val py = bottom - hgt * drift
            val pr = (34f + 16f * (k % 3)) * density
            fill.alpha = ((6 + 3 * sin(t * 0.9f + k)) * env).toInt().coerceIn(0, 255)
            c.save(); c.rotate(k * 37f + t * 2f, px, py)
            tmp.set(px - pr * 1.4f, py - pr * 0.7f, px + pr * 1.4f, py + pr * 0.7f)
            c.drawOval(tmp, fill)
            c.restore()
        }

        // Faint ember veins running across the magma.
        val veins = (hgt / (70f * density)).toInt().coerceIn(2, 14)
        stroke.strokeWidth = 1.2f * density
        for (k in 0 until veins) {
            val y = top + hgt * (k + 0.5f) / veins
            magmaWavePath.rewind()
            val steps = 24
            for (i in 0..steps) {
                val px = w * i / steps
                val py = y + sin(t * 0.9f + i * 0.55f + k * 1.3f) * 5f * density
                if (i == 0) magmaWavePath.moveTo(px, py) else magmaWavePath.lineTo(px, py)
            }
            stroke.color = Palette.EMBER; stroke.alpha = ((14 + 5 * sin(t * 1.4f + k)) * env).toInt().coerceIn(0, 255)
            c.drawPath(magmaWavePath, stroke)
        }
        // Faint breathing bubbles.
        stroke.strokeWidth = 1.0f * density
        for (k in 0 until 12) {
            val bx = w * (((k * 0.381966f + 0.11f) % 1f))
            val by = top + hgt * (((k * 0.27f + 0.05f) % 1f))
            val pulse = 0.5f + 0.5f * sin(t * 2.0f + k * 1.3f)
            stroke.color = GOLD_BRIGHT; stroke.alpha = ((12 + 8 * pulse) * env).toInt()
            c.drawCircle(bx, by, (3f + 4f * pulse) * density, stroke)
        }

        // Molten horizon at the top edge of the lava (only while the lava does not reach the top of the field).
        if (!fullScreen) {
            magmaWavePath.rewind()
            val steps = 28
            for (i in 0..steps) {
                val px = w * i / steps
                val py = top + sin(t * 1.8f + i * 0.65f) * 1.8f * density
                if (i == 0) magmaWavePath.moveTo(px, py) else magmaWavePath.lineTo(px, py)
            }
            stroke.color = Palette.LAVA; stroke.alpha = (165 * env).toInt(); stroke.strokeWidth = 2.2f * density
            c.drawPath(magmaWavePath, stroke)
            stroke.color = Palette.EMBER; stroke.alpha = (185 * env).toInt(); stroke.strokeWidth = 0.9f * density
            c.drawPath(magmaWavePath, stroke)
        }
        stroke.strokeWidth = 2f * density; stroke.alpha = 255; fill.alpha = 255
    }

    /**
     * Drawn fraction of the field for a band whose gameplay coverage runs from [minCov] to [maxCov]: identical to
     * the gameplay coverage up to [maxCov], and exactly the whole field (1.0) when the coverage is maxed.
     */
    private fun bandVisualCoverage(cov: Double, minCov: Double, maxCov: Double): Double =
        if (cov >= maxCov - 1e-6) 1.0 else cov.coerceIn(0.0, 1.0)

    private val magmaWavePath = android.graphics.Path()
    private val edgeFadePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    /**
     * Ashfall (top-down): crisp slow-field horizon line with downward tick markers, a narrow edge fade,
     * and delicate drifting ash motes — no opaque full-screen grey tint.
     */
    /**
     * Ashfall (top-down): a faint pale ashen tint over the covered band, still perceptible when looked for, with
     * delicate drifting ash flakes and wisps, bounded by the hairline horizon from the liked clean design. Kept
     * extremely subtle so the battlefield stays almost all black even with every ancient active. The drawn band
     * follows the gameplay coverage (Coverage stat 20% at L0 .. 60% at L20, plus Ashfall Coverage Research up to
     * 85%) and reaches the whole battlefield only when coverage is maxed at 85%. Gameplay coverage is unchanged.
     */
    private fun drawAshfallBlanket(c: Canvas, e: GameEngine) {
        val cov = e.ashfallCoverage
        val fullScreen = cov >= Ancients.ASHFALL_MAX_COVERAGE - 1e-6
        val top = if (fullScreen) fieldTop else sy(e.ashfallBandTop)
        val bottom = if (fullScreen) fieldBottom else sy(e.towerY)
        if (bottom <= top) return
        val full = e.ancients.v(Ancient.ASHFALL, 0).toFloat().coerceAtLeast(1f)
        val env = uwEnvelope(e.chronoTimer, full, 0.35f)
        val hgt = bottom - top
        val t = e.time

        // Faint pale ash tint across the covered band (alpha about 4 of 255).
        fill.color = ASH_HAZE; fill.alpha = (4 * env).toInt()
        c.drawRect(0f, top, w, bottom, fill)
        // Slightly denser ash settling toward the tower line, kept to a whisper.
        edgeFadePaint.shader = LinearGradient(
            0f, top, 0f, bottom, 0x00000000,
            (ASH_HAZE and 0x00FFFFFF) or (((3 * env).toInt().coerceIn(0, 255)) shl 24),
            Shader.TileMode.CLAMP,
        )
        c.drawRect(0f, top, w, bottom, edgeFadePaint)
        edgeFadePaint.shader = null

        // Delicate drifting ash flakes falling slowly through the band.
        val flakes = (hgt / (26f * density)).toInt().coerceIn(8, 48)
        for (k in 0 until flakes) {
            val fall = ((k * 0.37f + t * (0.05f + 0.015f * (k % 3))) % 1f)
            val sway = sin(t * 0.8f + k * 1.7f) * 0.02f
            val xFrac = (((k * 0.6180339f + t * 0.012f * (if (k % 2 == 0) 1f else -0.7f) + sway) % 1f) + 1f) % 1f
            val px = w * xFrac
            val py = top + hgt * fall
            val edgeFade = minOf(fall * 8f, (1f - fall) * 8f, 1f)
            fill.color = if (k % 3 == 0) Palette.TEXT else ASH_HAZE
            fill.alpha = ((30 + 10 * (k % 2)) * edgeFade * env).toInt()
            c.drawCircle(px, py, (1.3f + (k % 3) * 0.5f) * density, fill)
        }
        // Faint wind wisps drifting sideways.
        stroke.strokeWidth = 1.0f * density
        val wisps = (hgt / (60f * density)).toInt().coerceIn(3, 16)
        for (k in 0 until wisps) {
            val y = top + hgt * (k + 0.5f) / wisps
            val len = (40f + 16f * (k % 3)) * density
            val span = w + len * 2
            val x = ((t * (26f + 6f * (k % 2)) * density + k * 173f * density) % span) - len
            stroke.color = ASH_HAZE; stroke.alpha = (18 * env).toInt()
            c.drawLine(x, y, x + len, y + 2f * density, stroke)
        }

        // Crisp hairline horizon at the top of the slowed band (only while it does not reach the top of the field).
        if (!fullScreen) {
            stroke.color = Palette.TEXT_SOFT; stroke.alpha = (135 * env).toInt(); stroke.strokeWidth = 1.3f * density
            c.drawLine(0f, top, w, top, stroke)
            stroke.color = Palette.TEXT_DIM; stroke.alpha = (80 * env).toInt(); stroke.strokeWidth = 1.0f * density
            val tickStep = 36f * density
            var tx = ((t * 14f * density) % tickStep)
            while (tx < w) { c.drawLine(tx, top, tx, top + 4.5f * density, stroke); tx += tickStep }
        }
        stroke.strokeWidth = 2f * density; stroke.alpha = 255; fill.alpha = 255
    }

    /**
     * Ember Tower (top-down, drawn under the mobs): whenever Ember Tower is active, the whole battlefield lights up
     * with a clearly visible, breathing warm golden-ember wash, a soft radial golden-ember illumination spreading out
     * from the tower, and a glowing golden shimmer along the battlefield perimeter. Ember Tower is duration-based,
     * not field-based, so the glow does not depend on any upgrade level. Everything fades in and out with uwEnvelope.
     * The glow is translucent so mobs, shots and the HUD stay crisp. The molten gold ring, halo and rays around the
     * tower are drawn separately in drawTower. Warm gold and ember colours only (zero blue/purple).
     */
    private fun drawEmberTowerField(c: Canvas, e: GameEngine) {
        val full = e.ancients.v(Ancient.EMBER_TOWER, 1).toFloat().coerceAtLeast(1f)
        val env = uwEnvelope(e.goldenTimer, full, 0.35f)
        if (env <= 0f) return
        val pulse = 0.5f + 0.5f * sin(e.time * 2.2f)
        val cx = sx(e.towerX); val cy = sy(e.towerY)
        // 1) Whole-battlefield warm golden-amber wash, barely visible and gently breathing (alpha about 5-7 of 255).
        fill.shader = null
        fill.color = EMBER_TOWER_AMBER; fill.alpha = ((5 + 2 * pulse) * env).toInt()
        c.drawRect(0f, fieldTop, w, fieldBottom, fill)
        fill.alpha = 255
        // 2) Very soft radial golden illumination from the tower, kept faint so mobs read effortlessly through it.
        val reach = maxOf(
            hypot(cx, cy - fieldTop), hypot(w - cx, cy - fieldTop),
            hypot(cx, fieldBottom - cy), hypot(w - cx, fieldBottom - cy),
        ).coerceAtLeast(1f)
        val core = ((26 + 8 * pulse) * env).toInt().coerceIn(0, 255)
        val mid = ((11 + 4 * pulse) * env).toInt().coerceIn(0, 255)
        val rim = ((3 + 2 * pulse) * env).toInt().coerceIn(0, 255)
        fill.shader = RadialGradient(
            cx, cy, reach,
            intArrayOf(withAlpha(GOLD_BRIGHT, core), withAlpha(EMBER_TOWER_AMBER, mid), withAlpha(Palette.EMBER, rim)),
            floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP,
        )
        c.drawRect(0f, fieldTop, w, fieldBottom, fill)
        fill.shader = null
        // 3) Faint golden edge shimmer along the battlefield perimeter.
        val edge = ((12 + 5 * pulse) * env).toInt().coerceIn(0, 255)
        val band = 34f * density
        val clear = GOLD_BRIGHT and 0x00FFFFFF
        val lit = withAlpha(GOLD_BRIGHT, edge)
        fill.shader = LinearGradient(0f, fieldTop, 0f, fieldTop + band, lit, clear, Shader.TileMode.CLAMP)
        c.drawRect(0f, fieldTop, w, fieldTop + band, fill)
        fill.shader = LinearGradient(0f, fieldBottom, 0f, fieldBottom - band, lit, clear, Shader.TileMode.CLAMP)
        c.drawRect(0f, fieldBottom - band, w, fieldBottom, fill)
        fill.shader = LinearGradient(0f, 0f, band, 0f, lit, clear, Shader.TileMode.CLAMP)
        c.drawRect(0f, fieldTop, band, fieldBottom, fill)
        fill.shader = LinearGradient(w, 0f, w - band, 0f, lit, clear, Shader.TileMode.CLAMP)
        c.drawRect(w - band, fieldTop, w, fieldBottom, fill)
        fill.shader = null
        fill.alpha = 255
        // 4) Gentle wind: subtle yellowish curved wind-stream lines swirling across the whole battlefield, slowly
        // spinning around the tower. Barely visible, so mobs and shots stay easy to read.
        drawEmberTowerWind(c, cx, cy, reach, e.time, env)
    }

    /**
     * Full-screen Ember Tower wind: curved wisps spaced from just outside the tower all the way to the battlefield
     * corners. Each wisp is a spiral arc that drifts outward as it sweeps, fading in at its tail and out at its tip.
     * The whole pattern rotates smoothly (about one turn every 9 s), reading as a gentle golden wind over the arena.
     */
    private fun drawEmberTowerWind(c: Canvas, cx: Float, cy: Float, reach: Float, time: Float, env: Float) {
        val spin = time * 40f   // degrees per second
        val count = 14
        val steps = 28
        val xs = FloatArray(steps + 1); val ys = FloatArray(steps + 1)
        stroke.style = Paint.Style.STROKE
        stroke.strokeCap = Paint.Cap.ROUND
        stroke.color = EMBER_TOWER_WIND
        stroke.strokeWidth = 1.2f * density
        val towerR = GameEngine.TOWER_RADIUS * scale
        for (k in 0 until count) {
            val band = (k + 0.5f) / count
            val r0 = towerR * 1.25f + (reach * 0.92f - towerR * 1.25f) * band
            val sweep = 95f - 40f * band
            val startDeg = spin + k * (360f / count) * 1.618f + (k % 3) * 17f
            for (i in 0..steps) {
                val f = i / steps.toFloat()
                val a = Math.toRadians((startDeg + sweep * f).toDouble())
                val rr = r0 * (1f + 0.22f * f + 0.025f * sin(f * 6.2832f + k))
                xs[i] = cx + cos(a).toFloat() * rr
                ys[i] = cy + sin(a).toFloat() * rr
            }
            for (i in 0 until steps) {
                val f = (i + 0.5f) / steps
                val fade = sin(Math.PI * f).toFloat().coerceIn(0f, 1f)
                stroke.alpha = (34f * env * fade).toInt().coerceIn(0, 255)
                c.drawLine(xs[i], ys[i], xs[i + 1], ys[i + 1], stroke)
            }
        }
        stroke.strokeCap = Paint.Cap.BUTT
        stroke.alpha = 255
        stroke.strokeWidth = 2f * density
    }

    private fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    /** Firechain link: razor-sharp crackling lightning arc with a subtle outer glow, bright gold mid-bolt, and cream core. */
    private fun drawFirechainLink(c: Canvas, f: Fx, a: Float) {
        val x1 = sx(f.x); val y1 = sy(f.y); val x2 = sx(f.x2); val y2 = sy(f.y2)
        val dx = x2 - x1; val dy = y2 - y1
        val len = hypot(dx, dy).coerceAtLeast(1f)
        val nx = -dy / len; val ny = dx / len
        val segs = 7
        val jag = (6.5f * density).coerceAtMost(len * 0.16f)
        val seed = (f.x * 131f + f.y * 57f + f.x2 * 17f)
        firechainPath.rewind()
        firechainPath.moveTo(x1, y1)
        var forkX = (x1 + x2) * 0.5f; var forkY = (y1 + y2) * 0.5f
        for (k in 1 until segs) {
            val fr = k.toFloat() / segs
            val side = if (k % 2 == 0) 1f else -1f
            val amp = jag * side * (0.55f + 0.45f * sin(seed + k * 2.7f + (1f - a) * 11f))
            val px = x1 + dx * fr + nx * amp
            val py = y1 + dy * fr + ny * amp
            firechainPath.lineTo(px, py)
            if (k == segs / 2) { forkX = px; forkY = py }
        }
        firechainPath.lineTo(x2, y2)
        val fade = (a * 1.6f).coerceAtMost(1f)
        stroke.strokeJoin = Paint.Join.ROUND
        // Tight translucent Ember outer glow
        stroke.color = Palette.EMBER; stroke.alpha = (115 * fade).toInt(); stroke.strokeWidth = 3.2f * density
        c.drawPath(firechainPath, stroke)
        // Crisp bright Gold mid-bolt
        stroke.color = GOLD_BRIGHT; stroke.alpha = (215 * fade).toInt(); stroke.strokeWidth = 1.5f * density
        c.drawPath(firechainPath, stroke)
        // Razor-sharp Warm Cream core hairline
        stroke.color = Palette.TEXT; stroke.alpha = (255 * fade).toInt(); stroke.strokeWidth = 0.85f * density
        c.drawPath(firechainPath, stroke)
        // Tiny crackle side-spark + crisp impact ring at target
        val forkLen = minOf(12f * density, len * 0.14f)
        val fSide = if (sin(seed) >= 0f) 1f else -1f
        stroke.color = GOLD_BRIGHT; stroke.alpha = (165 * fade).toInt(); stroke.strokeWidth = 1.0f * density
        c.drawLine(forkX, forkY, forkX + (dx / len * 0.55f + nx * 0.83f * fSide) * forkLen, forkY + (dy / len * 0.55f + ny * 0.83f * fSide) * forkLen, stroke)
        stroke.color = Palette.TEXT; stroke.alpha = (180 * fade).toInt(); stroke.strokeWidth = 1.1f * density
        c.drawCircle(x2, y2, (4f + 6f * (1f - a)) * density, stroke)
        stroke.strokeWidth = 2f * density; stroke.alpha = 255
    }
    private val firechainPath = android.graphics.Path()

    /** Field-level top-down Ancient effects drawn under the mobs: Magma Pool, Ashfall, Watchfire, Ember Vortex. */
    private fun drawAncientsUnder(c: Canvas) {
        val e = engine
        if (e.swampTimer > 0f) drawMagmaBlanket(c, e)
        if (e.chronoTimer > 0f) drawAshfallBlanket(c, e)
        drawWatchfire(c, e)
        if (e.blackHoleTimer > 0f) drawEmberVortex(c, e)
    }

    /**
     * Watchfire: whisper-light translucent searchlight beams with crisp
     * thin golden boundary rays so the #000000 battlefield stays pure black even with 4 lights active.
     */
    private fun drawWatchfire(c: Canvas, e: GameEngine) {
        val n = e.watchfireLights
        if (n <= 0) return
        val ang = e.watchfireAngleDeg.toFloat()
        val cx = sx(e.towerX); val cy = sy(e.towerY)
        val outerR = hypot(w, fieldBottom - fieldTop) * 1.15f
        val innerR = GameEngine.TOWER_RADIUS * scale * 1.15f
        if (ang >= 360f) {
            // Converged 360°: ultra-subtle sheen + thin perimeter glow frame and faint rotating compass rays.
            fill.color = Palette.GOLD; fill.alpha = 8
            c.drawRect(0f, fieldTop, w, fieldBottom, fill)
            stroke.color = Palette.GOLD; stroke.alpha = 52; stroke.strokeWidth = 1.2f * density
            c.drawRect(1f * density, fieldTop + 1f * density, w - 1f * density, fieldBottom - 1f * density, stroke)
            stroke.alpha = 26; stroke.strokeWidth = 1.0f * density
            for (i in 0 until n) {
                val rad = e.lightDirection(i) - (Math.PI * 0.5).toFloat()
                c.drawLine(cx + cos(rad) * innerR, cy + sin(rad) * innerR, cx + cos(rad) * outerR, cy + sin(rad) * outerR, stroke)
            }
        } else {
            tmp.set(cx - outerR, cy - outerR, cx + outerR, cy + outerR)
            val coneAlpha = (16 - (n - 1) * 2).coerceIn(10, 16)
            for (i in 0 until n) {
                val dirDeg = Math.toDegrees(e.lightDirection(i).toDouble()).toFloat() - 90f
                val startDeg = dirDeg - ang / 2f
                fill.color = Palette.GOLD; fill.alpha = coneAlpha
                c.drawArc(tmp, startDeg, ang, true, fill)
                // Crisp thin boundary rays framing each searchlight cone
                stroke.color = Palette.GOLD; stroke.alpha = 88; stroke.strokeWidth = 1.1f * density
                val a0 = Math.toRadians(startDeg.toDouble()).toFloat()
                val a1 = Math.toRadians((startDeg + ang).toDouble()).toFloat()
                c.drawLine(cx + cos(a0) * innerR, cy + sin(a0) * innerR, cx + cos(a0) * outerR, cy + sin(a0) * outerR, stroke)
                c.drawLine(cx + cos(a1) * innerR, cy + sin(a1) * innerR, cx + cos(a1) * outerR, cy + sin(a1) * outerR, stroke)
            }
        }
        fill.alpha = 255; stroke.alpha = 255; stroke.strokeWidth = 2f * density
    }

    /**
     * Ember Vortex: dark event-horizon core, luminous accretion ring,
     * 3 rotating inward-spiraling gravitational arms, and a clean outer pull-radius boundary ring.
     */
    private fun drawEmberVortex(c: Canvas, e: GameEngine) {
        val full = e.ancients.v(Ancient.EMBER_VORTEX, 1).toFloat().coerceAtLeast(1f)
        val env = uwEnvelope(e.blackHoleTimer, full, 0.35f)
        val scaleIn = 0.35f + 0.65f * env
        val cx = sx(e.blackHoleX); val cy = sy(e.blackHoleY)
        val r = e.ancients.v(Ancient.EMBER_VORTEX, 0).toFloat() * scale * scaleIn
        val coreR = r * 0.18f
        val t = e.time

        // Whisper-light dark gravitational well tint inside the pull radius
        fill.color = Palette.VOID; fill.alpha = (95 * env).toInt()
        c.drawCircle(cx, cy, r, fill)

        // Outer pull-radius boundary ring (thin, readable)
        stroke.color = Palette.EMBER; stroke.alpha = (95 * env).toInt(); stroke.strokeWidth = 1.2f * density
        c.drawCircle(cx, cy, r, stroke)
        // Mid orbital guide ring
        stroke.color = Palette.GOLD; stroke.alpha = (48 * env).toInt(); stroke.strokeWidth = 0.9f * density
        c.drawCircle(cx, cy, r * 0.62f, stroke)

        // 3 sleek rotating inward-spiraling accretion arms
        val arms = 3
        val segs = 14
        for (arm in 0 until arms) {
            vortexPath.rewind()
            val baseAng = t * 2.1f + arm * (Math.PI * 2.0 / arms).toFloat()
            for (s in 0..segs) {
                val u = s / segs.toFloat() // 0 = outer rim, 1 = event horizon
                val rad = r * (0.95f - 0.75f * u)
                val ang = baseAng + u * 3.15f
                val px = cx + cos(ang) * rad
                val py = cy + sin(ang) * rad
                if (s == 0) vortexPath.moveTo(px, py) else vortexPath.lineTo(px, py)
            }
            stroke.color = if (arm == 0) Palette.GOLD else Palette.EMBER
            stroke.alpha = ((95 + 40 * (if (arm == 0) 1 else 0)) * env).toInt()
            stroke.strokeWidth = 1.4f * density
            c.drawPath(vortexPath, stroke)
        }

        // Deep black event-horizon core + crisp luminous accretion rim
        fill.color = Palette.VOID; fill.alpha = (240 * env).toInt()
        c.drawCircle(cx, cy, coreR, fill)
        stroke.color = Palette.EMBER; stroke.alpha = (210 * env).toInt(); stroke.strokeWidth = 2.0f * density
        c.drawCircle(cx, cy, coreR, stroke)
        stroke.color = Palette.TEXT; stroke.alpha = (180 * env).toInt(); stroke.strokeWidth = 0.9f * density
        c.drawCircle(cx, cy, coreR * 1.06f, stroke)

        fill.alpha = 255; stroke.alpha = 255; stroke.strokeWidth = 2f * density
    }
    private val vortexPath = android.graphics.Path()

    /** Hive (top-down): compact hollow geometric gold hex drones, crisp conversion bolts, and clean friendly unit markers. */
    private fun drawHive(c: Canvas) {
        val e = engine
        val full = e.longHaulDuration(Ancient.HIVE).coerceAtLeast(1f)
        val env = if (e.hiveTimer > 0f) uwEnvelope(e.hiveTimer, full, 0.35f) else 1f
        for (d in e.hiveDrones) {
            val x = sx(d.x); val y = sy(d.y)
            val pulse = 0.5f + 0.5f * sin(e.time * 3.2f + d.phase)
            val r = 6.5f * density * (0.75f + 0.25f * env)
            // Subtle outer pulsing locator ring (no opaque muddy blob)
            stroke.color = Palette.GOLD; stroke.alpha = ((45 + 35 * pulse) * env).toInt(); stroke.strokeWidth = 1.0f * density
            c.drawCircle(x, y, r * (1.35f + 0.14f * pulse), stroke)
            // Crisp hollow geometric hex outline matching Emberwatch's neon-outline style
            hiveHex.reset()
            for (k in 0 until 6) {
                val ang = (Math.PI / 3 * k - Math.PI / 6).toFloat()
                val hx = x + r * cos(ang); val hy = y + r * sin(ang)
                if (k == 0) hiveHex.moveTo(hx, hy) else hiveHex.lineTo(hx, hy)
            }
            hiveHex.close()
            fill.color = Palette.VOID; fill.alpha = (180 * env).toInt(); c.drawPath(hiveHex, fill)
            stroke.color = Palette.GOLD; stroke.alpha = (235 * env).toInt(); stroke.strokeWidth = 1.6f * density; c.drawPath(hiveHex, stroke)
            fill.color = Palette.TEXT; fill.alpha = (240 * env).toInt(); c.drawCircle(x, y, 1.9f * density, fill)
        }
        for (b in e.hiveBolts) {
            if (!b.alive) continue
            stroke.color = Palette.GOLD; stroke.alpha = 145; stroke.strokeWidth = 1.2f * density
            c.drawCircle(sx(b.x), sy(b.y), 4.0f * density, stroke)
            fill.color = Palette.TEXT; fill.alpha = 255
            c.drawCircle(sx(b.x), sy(b.y), 2.1f * density, fill)
        }
        for (a in e.hiveAllies) {
            if (!a.alive) continue
            val t = a.target?.takeIf { it.alive }
            val heading = if (t != null) ShapeRenderer.headingTo(a.x, a.y, t.x, t.y) else 0f
            val ax = sx(a.x); val ay = sy(a.y); val ar = a.radius * scale
            shapes.draw(c, a.look, ax, ay, ar, heading, false)
            // Crisp thin Burnished Gold hollow marker ring + 4 cardinal ticks (keeps the unit shape readable)
            val mr = ar * 1.38f
            stroke.color = Palette.GOLD; stroke.alpha = 220; stroke.strokeWidth = 1.4f * density
            c.drawCircle(ax, ay, mr, stroke)
            val tick = 2.5f * density
            c.drawLine(ax - mr - tick, ay, ax - mr, ay, stroke)
            c.drawLine(ax + mr, ay, ax + mr + tick, ay, stroke)
            c.drawLine(ax, ay - mr - tick, ax, ay - mr, stroke)
            c.drawLine(ax, ay + mr, ax, ay + mr + tick, stroke)
        }
        fill.alpha = 255; stroke.alpha = 255; stroke.strokeWidth = 2f * density
    }
    private val hiveHex = android.graphics.Path()

    /**
     * Inferno Ring: sleek 3-layer expanding shockwave with a soft
     * crimson trailing wake, vivid scarlet-orange body, and razor-thin Warm Cream leading edge.
     */
    private fun drawAncientsOver(c: Canvas) {
        val e = engine
        val cx = sx(e.towerX); val cy = sy(e.towerY)
        val maxR = hypot(w, fieldBottom - fieldTop).coerceAtLeast(1f)
        for (dw in e.deathWaves) {
            val rr = dw.r * scale
            val edgeFade = (1f - (rr / maxR).coerceIn(0f, 1f) * 0.45f).coerceIn(0.35f, 1f)
            // Soft trailing wake just behind the leading edge
            val wakeR = (rr - 4f * density).coerceAtLeast(1f)
            stroke.color = Palette.LAVA; stroke.alpha = (55 * edgeFade).toInt(); stroke.strokeWidth = 6.5f * density
            c.drawCircle(cx, cy, wakeR, stroke)
            // Crisp primary shockwave ring
            stroke.color = CRIMSON_RING; stroke.alpha = (220 * edgeFade).toInt(); stroke.strokeWidth = 2.1f * density
            c.drawCircle(cx, cy, rr, stroke)
            // Razor-thin bright leading specular edge
            stroke.color = Palette.TEXT; stroke.alpha = (190 * edgeFade).toInt(); stroke.strokeWidth = 0.9f * density
            c.drawCircle(cx, cy, rr + 0.5f * density, stroke)
        }
        stroke.strokeWidth = 2f * density
        fill.alpha = 255; stroke.alpha = 255
    }

    /** How a canvas button is drawn: LIT (pressable), ACTIVE (selected tab / chip), DARK (cannot afford), OUTLINE (HUD controls). */
    private enum class BtnStyle { LIT, ACTIVE, DARK, OUTLINE }

    private fun styled(c: Canvas, r: RectF, radius: Float, style: BtnStyle, alpha: Int = 255) {
        val (fillColor, line, widthDp) = when (style) {
            BtnStyle.LIT -> Triple(Palette.LIT_FILL, Palette.EMBER, 2f)
            BtnStyle.ACTIVE -> Triple(Palette.ACTIVE_FILL, Palette.EMBER, 3.5f)
            BtnStyle.DARK -> Triple(Palette.DARK_FILL, Palette.DARK_BORDER, 1.5f)
            BtnStyle.OUTLINE -> Triple(0, Palette.LINE, 2f)
        }
        // 1.3.58: in-run buttons are the shared cut-corner tiles (top-left and bottom-right corners cut).
        val tone = when (style) {
            BtnStyle.LIT -> TileTone.LIT
            BtnStyle.ACTIVE -> TileTone.ACTIVE
            BtnStyle.DARK -> TileTone.DIM
            BtnStyle.OUTLINE -> TileTone.TILE
        }
        TileKit.drawTile(c, r, tone, density, fill, alpha = alpha)
    }

    private fun button(c: Canvas, r: RectF, label: String, style: BtnStyle, alpha: Int = 255) {
        styled(c, r, 10 * density, style, alpha)
        if (label.isNotEmpty()) {
            text.textAlign = Paint.Align.CENTER; text.color = if (style == BtnStyle.DARK) Palette.DARK_TEXT else Palette.TEXT
            text.textSize = 15 * density; Fonts.applyRun(text, bold = true)
            c.drawText(label, r.centerX(), r.centerY() + 5 * density, text); text.textAlign = Paint.Align.LEFT
        }
    }

    /** Compact bulk-tier chip for the in-run top bar (fits x1…Max next to HIDE). */
    private fun chip(c: Canvas, r: RectF, label: String, selected: Boolean, locked: Boolean = false) {
        if (r.width() <= 0f) return
        if (locked) {
            styled(c, r, 6 * density, BtnStyle.DARK)
            text.textAlign = Paint.Align.CENTER; text.color = Palette.DARK_TEXT
            text.textSize = 9f * density; Fonts.applyRun(text, bold = true)
            // label shifted left a little to leave room for the small lock in the chip's top-right corner
            c.drawText(label, r.centerX() - 2.5f * density, r.centerY() + 3.2f * density, text)
            text.textAlign = Paint.Align.LEFT
            drawSmallLock(c, r.right - 6.5f * density, r.top + 6.5f * density, 7f * density)
            return
        }
        styled(c, r, 6 * density, if (selected) BtnStyle.ACTIVE else BtnStyle.LIT)
        text.textAlign = Paint.Align.CENTER; text.color = Palette.TEXT
        text.textSize = 9f * density; Fonts.applyRun(text, bold = true)
        c.drawText(label, r.centerX(), r.centerY() + 3.2f * density, text)
        text.textAlign = Paint.Align.LEFT
    }

    /** Small padlock glyph centred on ([cx], [cy]), [size] dp-scaled tall: Warm Cream outline shackle over a filled body. */
    private fun drawSmallLock(c: Canvas, cx: Float, cy: Float, size: Float) {
        val bodyW = size * 0.9f; val bodyH = size * 0.55f
        val bodyTop = cy + size * 0.5f - bodyH
        val old = stroke.strokeWidth
        stroke.color = Palette.TEXT_DIM; stroke.strokeWidth = 1.1f * density
        tmp.set(cx - size * 0.27f, cy - size * 0.5f, cx + size * 0.27f, cy - size * 0.5f + size * 0.62f)
        c.drawArc(tmp, 180f, 180f, false, stroke)
        stroke.strokeWidth = old
        fill.color = Palette.TEXT_DIM
        tmp.set(cx - bodyW / 2, bodyTop, cx + bodyW / 2, bodyTop + bodyH)
        c.drawRoundRect(tmp, 1f * density, 1f * density, fill)
    }

    private fun drawOverlay(c: Canvas, title: String, b1: String, b2: String?) {
        val e = engine
        fill.color = Palette.BG; fill.alpha = 215; c.drawRect(0f, 0f, w, h, fill); fill.alpha = 255
        text.textAlign = Paint.Align.CENTER; text.color = Palette.EMBER; text.textSize = 30 * density; Fonts.applyRun(text, bold = true)
        c.drawText(title, w / 2, h * 0.32f, text)
        text.color = Palette.TEXT; text.textSize = 16 * density; Fonts.applyRun(text)
        val lines = listOf("Wave ${e.wave}   Kills ${e.kills}", "Ember +${NumberFormat.compact(e.runEmber)}",
            "Diamonds +${e.runDiamonds}")
        lines.forEachIndexed { i, s -> c.drawText(s, w / 2, h * 0.40f + i * 26 * density, text) }
        // Lean v1.0 launch: run summary shows the Ember Tokens dropped by mobs this run (Ember Orange).
        text.color = Palette.EMBER
        c.drawText("Ember Tokens +${e.runEmberTokens}", w / 2, h * 0.40f + lines.size * 26 * density, text)
        text.color = Palette.TEXT
        text.textAlign = Paint.Align.LEFT
        button(c, overlayBtn, b1, BtnStyle.LIT)
        if (b2 != null) button(c, overlayBtn2, b2, BtnStyle.LIT)
    }

    // ---------------------------------------------------------------- input
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downAt = System.currentTimeMillis(); downX = ev.x; downY = ev.y
                dragging = false; dragLastY = ev.y
                velocity?.recycle(); velocity = VelocityTracker.obtain().also { it.addMovement(ev) }
                startSpeedHold(ev.x, ev.y)
                synchronized(engine) {
                    downInGrid = gridView.width() > 0f && gridView.contains(ev.x, ev.y)
                    // Touching a list that is still flinging just catches it: no buy or hold from this touch.
                    stoppedFling = !scroller.isFinished
                    if (stoppedFling) scroller.forceFinished(true)
                }
                if (!stoppedFling) startHold(ev.x, ev.y)
            }
            MotionEvent.ACTION_MOVE -> {
                velocity?.addMovement(ev)
                if (downInGrid && !dragging && abs(ev.y - downY) > touchSlop) {
                    dragging = true; dragLastY = ev.y; endHold()
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (speedHoldArmed && !speedBtn.contains(ev.x, ev.y)) cancelSpeedHold()
                if (dragging) {
                    val dy = dragLastY - ev.y; dragLastY = ev.y
                    synchronized(engine) { scrollY += dy; clampScroll() }
                } else heldBtn?.let { if (!it.contains(ev.x, ev.y)) endHold() }
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelSpeedHold()
                endHold(); dragging = false
                velocity?.recycle(); velocity = null
            }
            MotionEvent.ACTION_UP -> {
                // A hold that already unlocked all speeds must not also count as a tap (no extra cycle).
                val speedUnlockedByHold = endSpeedHold()
                velocity?.addMovement(ev)
                if (dragging) {
                    val vt = velocity
                    vt?.computeCurrentVelocity(1000, ViewConfiguration.get(context).scaledMaximumFlingVelocity.toFloat())
                    val vy = vt?.yVelocity ?: 0f
                    dragging = false
                    synchronized(engine) {
                        if (abs(vy) > ViewConfiguration.get(context).scaledMinimumFlingVelocity)
                            scroller.fling(0, scrollY.toInt(), 0, (-vy).toInt(), 0, 0, 0, maxScroll().toInt())
                    }
                } else if (!stoppedFling) {
                    val held = System.currentTimeMillis() - downAt
                    val swallow = endHold()          // a hold that auto-repeated must not also count as a tap
                    if (!swallow && !speedUnlockedByHold) synchronized(engine) { tap(ev.x, ev.y, held) }
                } else endHold()
                velocity?.recycle(); velocity = null
            }
        }
        return true
    }

    // ---- debug builds only: hold the in-run speed button for 3 s to unlock all game speeds ----
    private var speedHoldArmed = false
    private var speedHoldFired = false
    private val speedHoldTick = Runnable {
        if (!speedHoldArmed) return@Runnable
        speedHoldArmed = false
        val e = engine
        if (e.gameOver || e.paused) return@Runnable
        val allowed = DebugGate.speedHoldUnlock(BuildConfig.DEBUG, listener?.debugAvailable() == true)
        val unlocked = synchronized(e) {
            com.toasteralley.emberwatch.core.GameSpeeds.debugHoldUnlockAll(allowed, e.save).also {
                if (it) e.speedIndex = com.toasteralley.emberwatch.core.GameSpeeds.clampIndex(e.save, e.speedIndex)
            }
        }
        if (unlocked) {
            speedHoldFired = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            post { listener?.onDebugSpeedsUnlocked() }
        }
    }

    private fun startSpeedHold(x: Float, y: Float) {
        cancelSpeedHold(); speedHoldFired = false
        if (!speedBtn.contains(x, y)) return
        if (!DebugGate.speedHoldUnlock(BuildConfig.DEBUG, listener?.debugAvailable() == true)) return
        if (engine.gameOver || engine.paused) return
        speedHoldArmed = true
        postDelayed(speedHoldTick, SPEED_HOLD_UNLOCK_MS)
    }

    private fun cancelSpeedHold() { speedHoldArmed = false; removeCallbacks(speedHoldTick) }

    /** Ends the speed-button hold; true when it already unlocked all speeds (the release is then not a tap). */
    private fun endSpeedHold(): Boolean {
        cancelSpeedHold()
        val fired = speedHoldFired
        speedHoldFired = false
        return fired
    }

    // ---- press-and-hold auto-repeat on the in-run upgrade bar (250 ms delay, then 60 buys/s) ----
    private var heldBtn: RectF? = null
    private var holdRepeater: HoldRepeater? = null
    private val holdTick = object : Runnable {
        override fun run() {
            val r = holdRepeater ?: return
            val before = r.count
            synchronized(engine) { r.advance(SystemClock.uptimeMillis()) }
            if (r.count > before && r.shouldHaptic()) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            if (r.active) postDelayed(this, r.intervalMs.toLong().coerceAtLeast(1L))
            else {
                heldBtn = null
            }
        }
    }

    private fun startHold(x: Float, y: Float) {
        val e = engine
        if (e.gameOver || e.paused) return
        val (u, rect) = synchronized(e) {
            val i = cellAt(x, y)
            if (i < 0) return
            tabUpgrades()[i] to cellRect(i, RectF())
        }
        heldBtn = rect
        holdRepeater = HoldRepeater(intervalMs = HoldRepeater.RUN_INTERVAL_MS) {
            RunShop.holdStep(e, u, BellowsDraw.runTier(e.save, RunShop.panelOf(u.tab)))
        }.also { it.press(SystemClock.uptimeMillis()) }
        removeCallbacks(holdTick); postDelayed(holdTick, HoldRepeater.INITIAL_DELAY_MS)
    }

    /** Stops any hold; true when it had already repeated (the release then is not a tap). */
    private fun endHold(): Boolean {
        val r = holdRepeater ?: return false
        removeCallbacks(holdTick)
        val swallow = r.release() || r.repeating
        holdRepeater = null; heldBtn = null
        return swallow
    }

    private fun tap(x: Float, y: Float, heldMs: Long) {
        val e = engine
        if (e.gameOver) { if (overlayBtn.contains(x, y)) post { listener?.onReturnToMenu() }; return }
        if (e.paused) return   // pause UI is the Android panel on GameActivity
        // Tap outside the open in-run Workshop sheet (the battle arena above it) closes the sheet.
        if (!e.save.runPanelCollapsed && overlay.height() > 0f && y < overlay.top &&
            !gearBtn.contains(x, y) && !statsBtn.contains(x, y) && !speedBtn.contains(x, y) && !waveLabel.contains(x, y)) {
            e.save.runPanelCollapsed = true
            layout(w.toInt(), h.toInt())
            invalidate()
            return
        }
        when {
            bulkBtns.any { it.contains(x, y) && it.width() > 0f } -> {
                val i = bulkBtns.indexOfFirst { it.contains(x, y) && it.width() > 0f }
                if (i >= 0) BellowsDraw.selectRunTier(e.save, RunShop.panelOf(tab), BulkTier.entries[i])   // locked tiers: tap does nothing
            }
            collapseBtn.contains(x, y) -> {
                e.save.runPanelCollapsed = !e.save.runPanelCollapsed
                layout(width, height)
            }
            gearBtn.contains(x, y) -> {
                // Long-press (>= 2 s) arms the management-override gesture (debug builds only).
                if (heldMs >= SecretGesture.LONG_PRESS_MS && listener?.debugAvailable() == true) gesture.onSettingsHeld(heldMs)
                else { e.paused = true; post { listener?.onPausedChanged(true) } }
            }
            statsBtn.contains(x, y) -> post { listener?.onStatsRequested() }
            speedBtn.contains(x, y) -> e.cycleSpeed()
            waveLabel.contains(x, y) -> if (listener?.debugAvailable() == true && gesture.onTitleTap()) {
                e.paused = true; post { listener?.onDebugGesture() }
            }
            else -> {
                tabBtns.forEachIndexed { i, r -> if (r.contains(x, y)) { tab = WorkshopTab.entries[i]; resetScroll() } }
                val i = cellAt(x, y)
                if (i >= 0) tabUpgrades().getOrNull(i)?.let { u ->
                    RunShop.buy(e, u, BellowsDraw.runTier(e.save, RunShop.panelOf(u.tab)))
                }
            }
        }
    }

}
