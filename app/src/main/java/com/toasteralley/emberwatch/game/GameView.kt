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
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowInsets
import com.toasteralley.emberwatch.core.Fx
import com.toasteralley.emberwatch.core.FxKind
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.BulkTier
import com.toasteralley.emberwatch.core.BellowsDraw
import com.toasteralley.emberwatch.core.HoldRepeater
import com.toasteralley.emberwatch.core.HoldStep
import com.toasteralley.emberwatch.core.RunShop
import com.toasteralley.emberwatch.core.MobShape
import com.toasteralley.emberwatch.core.NumberFormat
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.ui.HubTileStyle
import com.toasteralley.emberwatch.ui.TileKit
import com.toasteralley.emberwatch.ui.TileTone
import com.toasteralley.emberwatch.ui.Fonts
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.WorkshopTab
import com.toasteralley.emberwatch.core.SecretGesture
import com.toasteralley.emberwatch.core.Ultimate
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
        /** A Chrono Leap rift just jumped [waves] waves. */
        fun onRiftLeap(waves: Int) {}
        /** Debug builds only: a 3-second hold on the speed button just unlocked all game speeds; the host persists and confirms. */
        fun onDebugSpeedsUnlocked() {}
    }

    companion object {
        /** Fallback column count before the first layout; the live count comes from WorkshopGridColumns. */
        const val COLS = 2
        /** Debug builds only: holding the in-run speed button this long unlocks all game speeds. */
        const val SPEED_HOLD_UNLOCK_MS = 3_000L
        /** Mob outline core stroke (1.3.44: 1.6 dp, was 1.9 dp, so the smaller compact mobs keep crisp hollow outlines). */
        const val MOB_STROKE_DP = 1.6f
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
        /** Instant Ember orb: share of the tower-to-target path where it first appears, and the wake length as a share of the path. */
        const val ORB_START = 0.45f
        const val ORB_WAKE = 0.15f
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
            var leap = 0
            synchronized(engine) {
                engine.advance(dt, STEP_BUDGET_NS)
                over = engine.gameOver
                leap = engine.takeRiftLeap()
            }
            if (leap > 0) post { listener?.onRiftLeap(leap) }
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
        val ow = w * 0.6f; val oh = 56 * density
        overlayBtn.set((w - ow) / 2, h * 0.58f, (w + ow) / 2, h * 0.58f + oh)
        overlayBtn2.set((w - ow) / 2, overlayBtn.bottom + 14 * density, (w + ow) / 2, overlayBtn.bottom + 14 * density + oh)
    }

    private fun sx(x: Float) = x * scale
    private fun sy(y: Float) = fieldTop + y * scale

    // ---------------------------------------------------------------- render
    private fun render(c: Canvas) {
        c.drawColor(Palette.BG)
        val e = engine
        c.save(); c.clipRect(0f, fieldTop, w, fieldBottom)
        // Plain black battlefield: no grid, no lane or path line.
        c.drawColor(Palette.FIELD)
        drawUltimatesUnder(c)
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
        // mobs
        for (m in e.mobs) {
            if (!m.alive) continue
            val frac = (m.hp / m.maxHp).toFloat().coerceIn(0f, 1f)
            val heading = ShapeRenderer.headingTo(m.x, m.y, e.towerX, e.towerY)
            if (m.isBoss) shapes.drawBoss(c, sx(m.x), sy(m.y), m.radius * scale, heading)
            else shapes.draw(c, m.look, sx(m.x), sy(m.y), m.radius * scale, heading, m.hitFlash > 0)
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
        // shots
        fill.alpha = 255
        for (s in e.shots) {
            fill.color = when (s.crit) { 2 -> Palette.TEXT; 1 -> Palette.GOLD; else -> Palette.EMBER }
            c.drawCircle(sx(s.x), sy(s.y), 3.2f * density, fill)
        }
        fill.color = Palette.EMBER_FILL
        for (s in e.enemyShots) c.drawCircle(sx(s.x), sy(s.y), 4f * density, fill)
        drawUltimatesOver(c)
        drawHive(c)
        drawFx(c)
        drawTower(c)
        drawStream(c)
        drawBossBar(c)
        if (e.requisitionTimer > 0f) {
            // Requisition active: burnished-gold siphon ring + ember outer ring around the tower, pulsing.
            val pulse = 0.5f + 0.5f * sin(e.time * 4f)
            stroke.color = Palette.GOLD; stroke.alpha = (170 + 80 * pulse).toInt(); stroke.strokeWidth = 3.5f * density
            c.drawCircle(sx(e.towerX), sy(e.towerY), GameEngine.TOWER_RADIUS * scale * (1.9f + 0.15f * pulse), stroke)
            stroke.color = Palette.EMBER; stroke.alpha = (110 + 90 * (1f - pulse)).toInt(); stroke.strokeWidth = 2f * density
            c.drawCircle(sx(e.towerX), sy(e.towerY), GameEngine.TOWER_RADIUS * scale * (2.35f + 0.2f * pulse), stroke)
            stroke.strokeWidth = 2f * density; stroke.alpha = 255
        }
        if (e.goldenTimer > 0f) {   // Ember Boost: gold ring around the tower
            stroke.color = Palette.GOLD; stroke.alpha = 220; stroke.strokeWidth = 3f * density
            c.drawCircle(sx(e.towerX), sy(e.towerY), GameEngine.TOWER_RADIUS * scale * 1.5f, stroke)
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

    /** Minigun mode (> 60 shots/s): a continuous jittering tracer from the tower to the current target plus a muzzle flash. */
    private fun drawStream(c: Canvas) {
        val e = engine
        if (e.streamTimer <= 0f) return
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
        fill.alpha = 255; stroke.alpha = 255; stroke.strokeWidth = 2f * density
    }

    /** The tower is a hollow Warm Cream ring, with no fill. */
    private fun drawTower(c: Canvas) {
        val e = engine
        val cx = sx(e.towerX); val cy = sy(e.towerY)
        val width = 2.5f * density
        stroke.color = Palette.TEXT; stroke.alpha = 255; stroke.strokeWidth = width
        // Inset by half the stroke so the outer edge stays at TOWER_RADIUS (gameplay size).
        val r = (GameEngine.TOWER_RADIUS * scale - width / 2f).coerceAtLeast(width)
        c.drawCircle(cx, cy, r, stroke)
        stroke.strokeWidth = 2f * density
    }

    /**
     * Instant Ember: a round glowing orb that flies into view from about halfway along the tower-to-target path
     * (progress 0.45 at launch, 1.0 on impact), with a short tapered wake (15% of the path) behind it. Never a full line.
     */
    private fun drawEmberOrb(c: Canvas, f: Fx, a: Float) {
        val p = ORB_START + (1f - ORB_START) * (1f - a)
        val dx = f.x2 - f.x; val dy = f.y2 - f.y
        val hx = sx(f.x + dx * p); val hy = sy(f.y + dy * p)
        val wx = sx(dx) * ORB_WAKE; val wy = dy * scale * ORB_WAKE
        val body = when (f.color) { 2 -> Palette.TEXT; 1 -> Palette.GOLD; else -> Palette.EMBER }
        val r = 6f * density
        val steps = 12
        for (i in 0 until steps) {
            val t0 = i / steps.toFloat(); val t1 = (i + 1) / steps.toFloat()   // 0 = wake tip, 1 = at the orb
            stroke.color = body; stroke.alpha = (230 * t1 * t1).toInt()
            stroke.strokeWidth = 0.6f * density + (r * 1.3f - 0.6f * density) * t1
            c.drawLine(hx - wx * (1 - t0), hy - wy * (1 - t0), hx - wx * (1 - t1), hy - wy * (1 - t1), stroke)
        }
        fill.color = body; fill.alpha = 38; c.drawCircle(hx, hy, r * 2.3f, fill)
        fill.alpha = 78; c.drawCircle(hx, hy, r * 1.6f, fill)
        fill.alpha = 255; c.drawCircle(hx, hy, r, fill)
        fill.color = Palette.TEXT; c.drawCircle(hx, hy, r * 0.5f, fill)
        stroke.strokeWidth = 2f * density; stroke.alpha = 255; fill.alpha = 255
    }

    /**
     * Boss health bar, docked in the gap between the tower ring and the top edge of the upgrade panel (expanded or
     * collapsed). It never sits on the boss itself: BOSS label, a slim Ember Orange bar and the "current / max (pct)" readout.
     */
    private fun drawBossBar(c: Canvas) {
        val e = engine
        var hp = 0.0; var max = 0.0
        for (m in e.mobs) if (m.alive && m.isBoss) { hp += m.hp.coerceAtLeast(0.0); max += m.maxHp }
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
        val pips = Ultimate.active.count { e.has(it) }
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
                FxKind.BEAM -> drawEmberOrb(c, f, a)
                FxKind.CHAIN -> { stroke.color = Palette.LINE; stroke.alpha = (255 * a).toInt(); c.drawLine(sx(f.x), sy(f.y), sx(f.x2), sy(f.y2), stroke) }
                FxKind.FIRECHAIN -> drawFirechainLink(c, f, a)
                FxKind.NOVA -> { stroke.color = Palette.EMBER; stroke.alpha = (255 * a).toInt(); c.drawCircle(sx(f.x), sy(f.y), f.x2 * scale * (1 - a * 0.7f), stroke) }
                FxKind.POP -> { stroke.color = f.color; stroke.alpha = (200 * a).toInt(); c.drawCircle(sx(f.x), sy(f.y), f.x2 * scale * (2 - a), stroke) }
                FxKind.SIPHON -> {
                    // Requisition: burnished-gold siphon beam from the dying mob to the tower, with ember pulses travelling along it.
                    val burst = f.color == 1
                    stroke.color = Palette.GOLD; stroke.alpha = ((if (burst) 255 else 200) * a).toInt().coerceIn(0, 255)
                    stroke.strokeWidth = (if (burst) 4f else 2.5f) * density
                    c.drawLine(sx(f.x), sy(f.y), sx(f.x2), sy(f.y2), stroke)
                    stroke.strokeWidth = 2f * density
                    val prog = 1f - a
                    for (k in 0 until 3) {
                        val t = ((prog + k / 3f) % 1f)
                        val px = f.x + (f.x2 - f.x) * t; val py = f.y + (f.y2 - f.y) * t
                        fill.color = if (k == 1) Palette.EMBER else Palette.GOLD; fill.alpha = (255 * a).toInt()
                        c.drawCircle(sx(px), sy(py), (if (burst) 6f else 4.5f) * density * (1f - 0.5f * t), fill)
                    }
                    stroke.color = Palette.GOLD; stroke.alpha = (230 * a).toInt()
                    c.drawCircle(sx(f.x), sy(f.y), (10f + 26f * prog) * density * (if (burst) 1.5f else 1f), stroke)
                    fill.alpha = 255; stroke.alpha = 255
                }
                FxKind.CONVERT -> {
                    // Hive conversion flash: warm cream ring blooming out of the converted mob.
                    stroke.color = Palette.TEXT; stroke.alpha = (240 * a).toInt(); stroke.strokeWidth = 3f * density
                    c.drawCircle(sx(f.x), sy(f.y), f.x2 * scale * (1f + 1.6f * (1f - a)), stroke)
                    stroke.strokeWidth = 2f * density; stroke.alpha = 255
                }
                FxKind.GOLDEN -> { stroke.color = Palette.GOLD; stroke.alpha = (255 * a).toInt(); c.drawCircle(sx(f.x), sy(f.y), GameEngine.TOWER_RADIUS * scale * (3 - 1.5f * a), stroke) }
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

    private fun drawHud(c: Canvas) {
        val e = engine
        fill.color = HubTileStyle.BG; fill.alpha = 255
        c.drawRect(0f, 0f, w, hud.bottom, fill)
        text.color = Palette.TEXT; text.textSize = 18 * density; Fonts.applyRun(text, bold = true)
        c.drawText("WAVE ${e.wave}  S${e.stage}", waveLabel.left, hud.top + 24 * density, text)
        text.textSize = 12 * density; text.color = Palette.TEXT_DIM; Fonts.applyRun(text)
        c.drawText("Ember ${NumberFormat.compact(e.runEmber)}  Cash ${NumberFormat.compact(e.cash)}", waveLabel.left, hud.top + 44 * density, text)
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
        // ultimate cooldown pips just above the bar (cooldown-based UWs; Watchfire / Firechain are always on)
        var x = 8 * density
        val cy = bar.top - 14 * density
        val pipCount = Ultimate.active.count { e.has(it) }
        val step = pipStep(pipCount)
        val k = (step / (46f * density)).coerceAtMost(1f)
        for (uw in Ultimate.active) {
            if (!e.has(uw)) continue
            val full = e.cooldownOf(uw)
            val cd = if (full == null || full <= 0f) 0f else ((e.uwCooldown[uw] ?: 0f).coerceAtLeast(0f) / full).coerceIn(0f, 1f)
            val pr = 7 * density * k
            stroke.color = Palette.LINE_SOFT; c.drawCircle(x + pr, cy, pr, stroke)
            val activeNow = (uw == Ultimate.REQUISITION && e.requisitionTimer > 0f) || (uw == Ultimate.HIVE && e.hiveTimer > 0f)
            fill.color = if (uw == Ultimate.GOLDEN_TOWER || uw == Ultimate.REQUISITION) Palette.GOLD else Palette.EMBER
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

    /** Horizontal pitch of the Ultimate cooldown pips: 46 dp, squeezed so up to nine pips fit the screen width. */
    private fun pipStep(pips: Int): Float =
        if (pips <= 0) 46f * density else minOf(46f * density, (w - 16f * density) / pips)

    private fun uwShort(u: Ultimate) = when (u) {
        Ultimate.GOLDEN_TOWER -> "Boost"; Ultimate.BLACK_HOLE -> "Vortex"; Ultimate.DEATH_WAVE -> "Ring"
        Ultimate.LIGHTHOUSE -> "Watch"; Ultimate.CHRONO_FIELD -> "Ash"; Ultimate.CHAIN_LIGHTNING -> "Fchain"
        Ultimate.SMART_MISSILES -> "Seek"; Ultimate.INNER_LAND_MINES -> "Traps"; Ultimate.POISON_SWAMP -> "Pool"
        Ultimate.REQUISITION -> "Req"; Ultimate.HIVE -> "Hive"
    }

    /**
     * Magma Pool: a clean molten lava blanket across the full width, from the tower line up over [GameEngine.magmaCoverage]
     * of the field. Dark molten red-orange base with a few slowly drifting glowing veins and bubbles.
     */
    private fun drawMagmaBlanket(c: Canvas, e: GameEngine) {
        val top = sy(e.magmaBandTop)
        val bottom = sy(e.towerY)
        if (bottom <= top) return
        fill.color = Palette.LAVA_DEEP; fill.alpha = 70
        c.drawRect(0f, top, w, bottom, fill)
        fill.color = Palette.LAVA; fill.alpha = 28
        c.drawRect(0f, top, w, bottom, fill)
        val hgt = bottom - top
        val t = e.time
        // A few glowing lava veins drifting slowly sideways.
        stroke.color = Palette.EMBER; stroke.strokeWidth = 2f * density
        for (k in 0 until 4) {
            val y = top + hgt * (0.18f + 0.21f * k) + sin(t * 0.6f + k) * 3f * density
            val drift = ((t * 12f * density + k * 97f * density) % (w + 160f * density)) - 80f * density
            stroke.alpha = 70 + (30 * (0.5f + 0.5f * sin(t * 1.3f + k * 1.7f))).toInt()
            c.drawLine(drift - 60f * density, y, drift + 50f * density, y + sin(t + k) * 4f * density, stroke)
        }
        // Subtle bubbles pulsing in place.
        stroke.strokeWidth = 1.5f * density
        for (k in 0 until 5) {
            val bx = w * (0.12f + 0.19f * k)
            val by = top + hgt * (0.3f + 0.12f * ((k * 3) % 5))
            val pulse = 0.5f + 0.5f * sin(t * 2.1f + k * 1.3f)
            stroke.color = Palette.EMBER; stroke.alpha = (40 + 50 * pulse).toInt()
            c.drawCircle(bx, by, (2.5f + 2f * pulse) * density, stroke)
        }
        // Glowing top edge of the lava.
        stroke.color = Palette.EMBER; stroke.alpha = 150; stroke.strokeWidth = 2f * density
        c.drawLine(0f, top, w, top, stroke)
        stroke.strokeWidth = 2f * density; stroke.alpha = 255; fill.alpha = 255
    }

    /**
     * Ashfall: an ultra-simple ash-wind blanket over the covered band (from the tower line up over
     * [GameEngine.ashfallCoverage] of the field): a faint warm tint, a soft top edge, and a few subtle drifting wind streaks.
     */
    private fun drawAshfallBlanket(c: Canvas, e: GameEngine) {
        val top = sy(e.ashfallBandTop)
        val bottom = sy(e.towerY)
        if (bottom <= top) return
        fill.color = Palette.TEXT; fill.alpha = 18
        c.drawRect(0f, top, w, bottom, fill)
        fill.alpha = 255
        stroke.color = Palette.TEXT; stroke.alpha = 60; stroke.strokeWidth = 1.5f * density
        c.drawLine(0f, top, w, top, stroke)
        val hgt = bottom - top
        val t = e.time
        stroke.color = Palette.TEXT_SOFT; stroke.strokeWidth = 1.5f * density
        for (k in 0 until 5) {
            val y = top + hgt * (0.15f + 0.17f * k)
            val len = (46f + 14f * (k % 3)) * density
            val span = w + len * 2
            val x = ((t * (28f + 6f * (k % 2)) * density + k * 173f * density) % span) - len
            stroke.alpha = 55 + 25 * (k % 2)
            c.drawLine(x, y, x + len, y + 2f * density, stroke)
        }
        stroke.strokeWidth = 2f * density; stroke.alpha = 255
    }

    /** Firechain link: a fiery jagged arc from one chained enemy to the next, ember-orange outer stroke with a warm cream core. */
    private fun drawFirechainLink(c: Canvas, f: Fx, a: Float) {
        val x1 = sx(f.x); val y1 = sy(f.y); val x2 = sx(f.x2); val y2 = sy(f.y2)
        val dx = x2 - x1; val dy = y2 - y1
        val len = hypot(dx, dy).coerceAtLeast(1f)
        val nx = -dy / len; val ny = dx / len
        val segs = 6
        val jag = (7f * density).coerceAtMost(len * 0.18f)
        val seed = (f.x * 131f + f.y * 57f + f.x2 * 17f)
        firechainPath.rewind()
        firechainPath.moveTo(x1, y1)
        for (k in 1 until segs) {
            val fr = k.toFloat() / segs
            val side = if (k % 2 == 0) 1f else -1f
            val amp = jag * side * (0.65f + 0.35f * sin(seed + k * 2.3f + (1f - a) * 9f))
            firechainPath.lineTo(x1 + dx * fr + nx * amp, y1 + dy * fr + ny * amp)
        }
        firechainPath.lineTo(x2, y2)
        val fade = (a * 1.6f).coerceAtMost(1f)
        stroke.strokeJoin = Paint.Join.ROUND
        stroke.color = Palette.EMBER; stroke.alpha = (235 * fade).toInt(); stroke.strokeWidth = 5f * density
        c.drawPath(firechainPath, stroke)
        stroke.color = Palette.TEXT; stroke.alpha = (255 * fade).toInt(); stroke.strokeWidth = 2f * density
        c.drawPath(firechainPath, stroke)
        stroke.strokeWidth = 2f * density; stroke.alpha = 255
    }
    private val firechainPath = android.graphics.Path()

    /** Field-level UW effects drawn under the mobs: Ashfall, Magma Pool, Ember Vortex, Watchfire cones. */
    private fun drawUltimatesUnder(c: Canvas) {
        val e = engine
        if (e.swampTimer > 0f) drawMagmaBlanket(c, e)
        if (e.chronoTimer > 0f) drawAshfallBlanket(c, e)
        val n = e.watchfireLights
        if (n > 0) {
            val ang = e.watchfireAngleDeg.toFloat()
            val r = 3f * scale
            tmp.set(sx(e.towerX) - r, sy(e.towerY) - r, sx(e.towerX) + r, sy(e.towerY) + r)
            val add = PorterDuffXfermode(PorterDuff.Mode.ADD)
            fill.color = Palette.GOLD
            fill.xfermode = add
            if (ang >= 360f) {
                // Full-field glow; additive so 4 lights visibly stack brighter.
                fill.alpha = 28
                repeat(n) { c.drawRect(0f, fieldTop, w, fieldBottom, fill) }
            } else {
                for (i in 0 until n) {
                    fill.alpha = 46
                    // light direction: 0 rad = up; Canvas angles: 0 deg = +x, clockwise
                    val dirDeg = Math.toDegrees(e.lightDirection(i).toDouble()).toFloat() - 90f
                    c.drawArc(tmp, dirDeg - ang / 2, ang, true, fill)
                }
            }
            fill.xfermode = null
            fill.alpha = 255
        }
        if (e.blackHoleTimer > 0f) {
            val r = e.ultimates.v(Ultimate.BLACK_HOLE, 0).toFloat() * scale
            fill.color = Palette.VOID; fill.alpha = 200; c.drawCircle(sx(e.blackHoleX), sy(e.blackHoleY), r * 0.25f, fill)
            stroke.color = Palette.LINE_SOFT; stroke.alpha = 120; c.drawCircle(sx(e.blackHoleX), sy(e.blackHoleY), r, stroke)
            fill.alpha = 255; stroke.alpha = 255
        }
    }

    /** Hive: amber/cream stationary drones, their conversion bolts, and warm-gold friendly units. */
    private fun drawHive(c: Canvas) {
        val e = engine
        for (d in e.hiveDrones) {
            val x = sx(d.x); val y = sy(d.y)
            val pulse = 0.5f + 0.5f * sin(e.time * 3f + d.phase)
            val r = 11f * density
            fill.color = Palette.EMBER; fill.alpha = (40 + 40 * pulse).toInt()
            c.drawCircle(x, y, r * (1.6f + 0.2f * pulse), fill)
            // hex body
            hiveHex.reset()
            for (k in 0 until 6) {
                val ang = (Math.PI / 3 * k - Math.PI / 6).toFloat()
                val hx = x + r * cos(ang); val hy = y + r * sin(ang)
                if (k == 0) hiveHex.moveTo(hx, hy) else hiveHex.lineTo(hx, hy)
            }
            hiveHex.close()
            fill.color = Palette.GOLD; fill.alpha = 90; c.drawPath(hiveHex, fill)
            stroke.color = Palette.GOLD; stroke.alpha = 255; stroke.strokeWidth = 2.5f * density; c.drawPath(hiveHex, stroke)
            fill.color = Palette.TEXT; fill.alpha = 255; c.drawCircle(x, y, r * 0.38f, fill)
            stroke.strokeWidth = 2f * density
        }
        for (b in e.hiveBolts) {
            if (!b.alive) continue
            fill.color = Palette.TEXT; fill.alpha = 255
            c.drawCircle(sx(b.x), sy(b.y), 4f * density, fill)
            stroke.color = Palette.GOLD; stroke.alpha = 150
            c.drawCircle(sx(b.x), sy(b.y), 6.5f * density, stroke)
            stroke.alpha = 255
        }
        for (a in e.hiveAllies) {
            if (!a.alive) continue
            val t = a.target?.takeIf { it.alive }
            val heading = if (t != null) ShapeRenderer.headingTo(a.x, a.y, t.x, t.y) else 0f
            shapes.draw(c, a.look, sx(a.x), sy(a.y), a.radius * scale, heading, false)
            // warm-gold friendly ring marks a converted unit
            stroke.color = Palette.GOLD; stroke.alpha = 255; stroke.strokeWidth = 3f * density
            c.drawCircle(sx(a.x), sy(a.y), a.radius * scale * 1.55f, stroke)
            fill.color = Palette.GOLD; fill.alpha = 60
            c.drawCircle(sx(a.x), sy(a.y), a.radius * scale * 1.55f, fill)
            fill.alpha = 255; stroke.strokeWidth = 2f * density
        }
    }
    private val hiveHex = android.graphics.Path()

    /** Projectile-like UW effects drawn over the mobs: Inferno Ring. */
    private fun drawUltimatesOver(c: Canvas) {
        val e = engine
        stroke.color = Palette.EMBER; stroke.alpha = 200; stroke.strokeWidth = 4f * density
        for (dw in e.deathWaves) c.drawCircle(sx(e.towerX), sy(e.towerY), dw.r * scale, stroke)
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
            "Gems +${e.runGems}")
        lines.forEachIndexed { i, s -> c.drawText(s, w / 2, h * 0.40f + i * 26 * density, text) }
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
