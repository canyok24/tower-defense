package com.toasteralley.emberwatch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.MobShape
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.UltimateLoadout
import com.toasteralley.emberwatch.core.WorkshopTab
import com.toasteralley.emberwatch.game.GameView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

/**
 * Tower lock: the in-run tower keeps the same distance from the top no matter what the player does with the
 * in-run upgrade menu. The expanded Assault / Shield / Ledger panel overlays the battlefield (slightly transparent)
 * instead of shrinking it, and the quantity / UPGRADES strip stays anchored at the bottom.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class InRunTowerLockTest {
    private val W = 1080; private val H = 2400
    private lateinit var engine: GameEngine
    private lateinit var view: GameView
    private var clock = 0L

    private fun layout() = ReflectionHelpers.callInstanceMethod<Unit>(view, "layout",
        ReflectionHelpers.ClassParameter.from(Int::class.java, W), ReflectionHelpers.ClassParameter.from(Int::class.java, H))

    private fun render(): IntArray {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        ReflectionHelpers.callInstanceMethod<Unit>(view, "render", ReflectionHelpers.ClassParameter.from(Canvas::class.java, Canvas(bmp)))
        return IntArray(W * H).also { bmp.getPixels(it, 0, W, 0, 0, W, H) }
    }

    private fun tap(x: Float, y: Float) {
        clock += 10
        view.dispatchTouchEvent(MotionEvent.obtain(clock, clock, MotionEvent.ACTION_DOWN, x, y, 0))
        clock += 40
        view.dispatchTouchEvent(MotionEvent.obtain(clock, clock, MotionEvent.ACTION_UP, x, y, 0))
    }

    private fun tapCollapse() {
        val was = engine.save.runPanelCollapsed
        val r = ReflectionHelpers.getField<RectF>(view, "collapseBtn"); tap(r.centerX(), r.centerY())
        assertEquals("the UPGRADES / HIDE tap toggles the panel", !was, engine.save.runPanelCollapsed)
        // The tap re-lays out with the view's own size, which is 0 before the view is attached in Robolectric; lay out at 1080x2400.
        layout()
    }

    private fun tapTab(t: WorkshopTab) {
        val tabs = ReflectionHelpers.getField<List<RectF>>(view, "tabBtns")
        val r = tabs[WorkshopTab.entries.indexOf(t)]; tap(r.centerX(), r.centerY())
        assertEquals(t, view.currentTab())
    }

    private data class Snap(val vw: Float, val vh: Float, val fieldTop: Float, val fieldBottom: Float, val worldH: Float, val towerY: Float, val towerPx: Float, val strip: RectF)

    private fun snap(): Snap {
        val (vw, vh) = view.viewSizePx(); val (ft, fb) = view.fieldBoundsPx()
        return Snap(vw, vh, ft, fb, engine.worldH, engine.towerY, view.towerScreenY(), view.stripRect())
    }

    private fun assertSame(label: String, a: Snap, b: Snap) {
        assertEquals("$label: GameView width", a.vw, b.vw, 0f)
        assertEquals("$label: GameView height", a.vh, b.vh, 0f)
        assertEquals("$label: field top", a.fieldTop, b.fieldTop, 0f)
        assertEquals("$label: field bottom", a.fieldBottom, b.fieldBottom, 0f)
        assertEquals("$label: worldH", a.worldH, b.worldH, 0f)
        assertEquals("$label: towerY (world)", a.towerY, b.towerY, 0f)
        assertEquals("$label: tower screen Y", a.towerPx, b.towerPx, 0f)
        assertEquals("$label: bottom strip top", a.strip.top, b.strip.top, 0f)
    }

    @Before fun setUp() {
        ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData().apply { legacyUnlockedStage = 5; bestWave = 100_000; stageBestWave[5] = 20_000 })
        engine = GameEngine(EmberwatchApp.instance.save, UltimateLoadout.NONE, 1.0, seed = 3, godMode = true)
        view = GameView(ApplicationProvider.getApplicationContext(), engine)
        engine.save.runPanelCollapsed = true
        layout()
        clock = SystemClock.uptimeMillis()
    }

    @Test fun towerAndGameViewStayPutWhenTheUpgradePanelOpensSwitchesTabsAndCloses() {
        val closed = snap()
        assertEquals("laid out at full screen height", H.toFloat(), closed.vh, 0f)
        assertEquals("playfield ends at the top of the bottom strip", closed.strip.top, closed.fieldBottom, 0f)
        // Tower sits just above the quantity strip: centre 0.125 world units (0.125 x width px) above the strip top.
        assertEquals(closed.strip.top - GameEngine.TOWER_Y_OFFSET * W, closed.towerPx, 0.01f)

        tapCollapse()   // UPGRADES
        assertTrue("panel opened", !engine.save.runPanelCollapsed)
        val opened = snap()
        assertSame("open", closed, opened)
        assertEquals("panel is still half the screen", H * 0.5f, view.panelRect().height(), 1.5f)
        assertTrue("overlay starts below the HUD", view.overlayRect().top > opened.fieldTop)
        assertEquals("overlay ends at the strip", opened.strip.top, view.overlayRect().bottom, 0f)

        for (t in WorkshopTab.entries) {
            tapTab(t)
            assertSame("tab $t", closed, snap())
        }

        tapCollapse()   // HIDE
        assertTrue("panel closed", engine.save.runPanelCollapsed)
        assertSame("closed again", closed, snap())
    }

    @Test fun expandedOverlayIsSlightlyTransparentAndKeepsTheTowerVisible() {
        engine.paused = false
        val closedPx = render()
        tapCollapse()
        val openPx = render()
        val o = view.overlayRect()
        val tx = view.towerScreenX(); val ty = view.towerScreenY()
        assertTrue("tower is inside the overlay area", ty > o.top && ty < o.bottom)

        assertTrue(GameView.PANEL_BACKDROP_ALPHA in 181..254)
        assertTrue(GameView.PANEL_CARD_ALPHA in 181..254)

        // An empty battlefield pixel inside the overlay, in the gap between the tabs and the grid edge.
        val bx = 4; val by = (o.top + 2f).toInt()
        val before = closedPx[by * W + bx]; val after = openPx[by * W + bx]
        assertTrue("backdrop pixel stays dark", Color.red(after) < 40 && Color.green(after) < 40 && Color.blue(after) < 40)
        assertEquals(Color.red(before) * (255 - GameView.PANEL_BACKDROP_ALPHA) / 255.0, Color.red(after).toDouble(), 3.0)

        // The tower ring (Warm Cream) is still visible through the overlay: scan the whole ring band (the ring shows
        // through the gaps between upgrade cards and, dimmer, through the translucent cards themselves).
        val r = (GameEngine.TOWER_RADIUS * W).toInt()
        fun ringBest(px: IntArray): Int {
            var best = 0
            for (y in (ty - r - 8).toInt()..(ty + r + 8).toInt()) for (x in (tx - r - 8).toInt()..(tx + r + 8).toInt()) {
                val d = Math.hypot((x - tx).toDouble(), (y - ty).toDouble())
                if (d < r - 8 || d > r + 8) continue
                val p = px[y * W + x]; best = maxOf(best, minOf(Color.red(p), Color.green(p), Color.blue(p)))
            }
            return best
        }
        val bestClosed = ringBest(closedPx); val best = ringBest(openPx)
        assertTrue("tower ring visible when closed", bestClosed > 150)
        assertTrue("tower ring still visible through the open overlay (got $best of $bestClosed)", best > 20)
    }

    @Test fun noBlueOrPurplePixelsInRunWithThePanelOpenOrClosed() {
        engine.paused = false
        fun bad(px: IntArray): Int = px.count { p ->
            val rr = Color.red(p); val g = Color.green(p); val b = Color.blue(p)
            b > rr + 24 && b > g + 24
        }
        engine.save.runPanelCollapsed = true; layout()
        assertEquals(0, bad(render()))
        engine.save.runPanelCollapsed = false; layout()
        for (t in WorkshopTab.entries) { ReflectionHelpers.setField(view, "tab", t); layout(); assertEquals("tab $t", 0, bad(render())) }
    }

    @Test fun mobsStayAboveTheTowerWhenThePanelToggles() {
        val shapes = MobShape.entries
        repeat(12) { i -> engine.spawnMob(shapes[i % shapes.size]) }
        repeat(240) { engine.step() }
        val tyClosed = engine.towerY
        val before = snap()
        tapCollapse()
        assertSame("open with mobs", before, snap())
        fun checkMobs() { for (m in engine.mobs) if (m.alive) assertTrue("mob below the tower: y=${m.y} towerY=${engine.towerY}", m.y <= engine.towerY + m.radius + 0.001f) }
        repeat(600) { engine.step(); checkMobs() }
        for (t in WorkshopTab.entries) { tapTab(t); repeat(60) { engine.step(); checkMobs() } }
        tapCollapse()
        assertSame("closed with mobs", before, snap())
        assertEquals(tyClosed, engine.towerY, 0f)
        repeat(300) { engine.step(); checkMobs() }
    }
}
