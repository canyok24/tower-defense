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
import com.toasteralley.emberwatch.core.AncientLoadout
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
 * instead of shrinking it. The quantity / UPGRADES / HIDE control strip sits at the bottom while the panel is closed
 * and moves up to the top row of the open sheet (above the tabs and the upgrade list) when it opens.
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
    }

    @Before fun setUp() {
        ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData().apply { legacyUnlockedStage = 5; bestWave = 100_000; stageBestWave[5] = 20_000 })
        engine = GameEngine(EmberwatchApp.instance.save, AncientLoadout.NONE, 1.0, seed = 3, godMode = true)
        view = GameView(ApplicationProvider.getApplicationContext(), engine)
        engine.save.runPanelCollapsed = true
        layout()
        clock = SystemClock.uptimeMillis()
    }

    @Test fun towerAndGameViewStayPutWhenTheUpgradePanelOpensSwitchesTabsAndCloses() {
        val closed = snap()
        assertEquals("laid out at full screen height", H.toFloat(), closed.vh, 0f)
        assertEquals("playfield ends at the top of the bottom strip", closed.strip.top, closed.fieldBottom, 0f)
        // Tower sits just above the quantity strip: centre 0.072 world units (0.072 x width px) above the strip top.
        assertEquals(closed.strip.top - GameEngine.TOWER_Y_OFFSET * W, closed.towerPx, 0.01f)

        tapCollapse()   // UPGRADES
        assertTrue("panel opened", !engine.save.runPanelCollapsed)
        val opened = snap()
        assertSame("open", closed, opened)
        assertEquals("panel is still half the screen", H * 0.5f, view.panelRect().height(), 1.5f)
        assertTrue("overlay starts below the HUD", view.overlayRect().top > opened.fieldTop)
        assertEquals("sheet ends at the bottom edge", H.toFloat(), view.overlayRect().bottom, 0.5f)
        assertEquals("open: control strip is the top row of the sheet", view.overlayRect().top, opened.strip.top, 0f)

        for (t in WorkshopTab.entries) {
            tapTab(t)
            assertSame("tab $t", closed, snap())
        }

        tapCollapse()   // HIDE
        assertTrue("panel closed", engine.save.runPanelCollapsed)
        assertSame("closed again", closed, snap())
    }


    private fun tabs() = ReflectionHelpers.getField<List<RectF>>(view, "tabBtns")
    private fun bulk() = ReflectionHelpers.getField<Array<RectF>>(view, "bulkBtns")
    private fun collapse() = ReflectionHelpers.getField<RectF>(view, "collapseBtn")

    @Test fun controlStripSitsAtTheBottomWhenClosedAndMovesUpToTheTopOfTheOpenSheet() {
        val closed = snap()
        val density = view.resources.displayMetrics.density
        val closedStrip = view.stripRect()
        // Closed: only the control strip (x1 ... Max + UPGRADES) sits at the bottom of the screen.
        assertEquals("closed: strip bottom at the bottom edge", H.toFloat(), closedStrip.bottom, 0.5f)
        assertEquals("closed: strip is the whole panel", closedStrip, view.panelRect())
        assertTrue("closed: strip is short", closedStrip.height() < H * 0.1f)
        assertTrue("closed: UPGRADES button inside the bottom strip", closedStrip.contains(collapse().centerX(), collapse().centerY()))
        for (b in bulk()) assertTrue("closed: bulk chip inside the bottom strip", closedStrip.contains(b.centerX(), b.centerY()))
        assertEquals("tower centre locked at 2226.24 px", 2226.24f, closed.towerPx, 0.01f)

        tapCollapse()   // UPGRADES
        val open = snap()
        val sheet = view.overlayRect()
        val openStrip = view.stripRect()
        // Tower Y is completely identical open vs closed.
        assertEquals("tower screen Y unchanged by opening", closed.towerPx, open.towerPx, 0f)
        assertEquals("tower world Y unchanged by opening", closed.towerY, open.towerY, 0f)
        assertEquals(2226.24f, open.towerPx, 0.01f)
        assertEquals("playfield bottom unchanged", closed.fieldBottom, open.fieldBottom, 0f)

        // Open: the same strip moved UP to the top of the open sheet.
        assertTrue("open: strip moved up (closed top " + closedStrip.top + ", open top " + openStrip.top + ")", openStrip.top < closedStrip.top)
        assertEquals("open: strip is the top row of the sheet", sheet.top, openStrip.top, 0f)
        assertEquals("open: sheet is still half the screen", H * 0.5f, sheet.height(), 1.5f)
        assertEquals("open: sheet ends at the bottom edge", H.toFloat(), sheet.bottom, 0.5f)
        assertTrue("open: strip no longer at the bottom", openStrip.bottom < H - closedStrip.height())
        assertEquals("open: strip height unchanged", closedStrip.height(), openStrip.height(), 0f)
        assertTrue("open: HIDE button inside the strip", openStrip.contains(collapse().centerX(), collapse().centerY()))
        for (b in bulk()) assertTrue("open: bulk chip inside the strip", openStrip.contains(b.centerX(), b.centerY()))
        // Strictly above the tabs and the upgrade list.
        for (r in tabs()) {
            assertTrue("open: tab below the strip", r.top >= openStrip.bottom)
            assertTrue("open: tab inside the sheet", r.bottom <= sheet.bottom)
        }
        val g = view.gridViewRect()
        assertTrue("open: upgrade list below the tabs", g.top >= tabs()[0].bottom)
        assertTrue("open: upgrade list inside the sheet, above the bottom edge", g.bottom <= sheet.bottom && g.bottom > openStrip.bottom)
        assertTrue("padding kept", tabs()[0].top - openStrip.bottom >= 3f * density - 0.5f)

        // The HIDE button is tapped where it now is, at the top of the sheet, and closes the panel.
        tapCollapse()   // HIDE
        assertTrue("panel closed", engine.save.runPanelCollapsed)
        val again = snap()
        assertEquals("tower screen Y unchanged by closing", closed.towerPx, again.towerPx, 0f)
        assertEquals("closed again: strip back at the bottom", closedStrip, view.stripRect())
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
        // Just below the control strip, which is now the opaque top row of the open sheet.
        val bx = 4; val by = (view.stripRect().bottom + 2f).toInt()
        assertTrue(by < tabs()[0].top)
        val before = closedPx[by * W + bx]; val after = openPx[by * W + bx]
        assertTrue("backdrop pixel stays dark", Color.red(after) < 40 && Color.green(after) < 40 && Color.blue(after) < 40)
        assertEquals(Color.red(before) * (255 - GameView.PANEL_BACKDROP_ALPHA) / 255.0, Color.red(after).toDouble(), 3.0)

        // The tower ring (Ember Orange, #FF7A1A) is still visible through the overlay: scan the whole ring band (the ring shows
        // through the gaps between upgrade cards and, dimmer, through the translucent cards themselves). Brightness is the
        // red channel of warm ring pixels (red clearly above blue), since the orange ring has a low blue channel.
        val r = (GameEngine.TOWER_RADIUS * W).toInt()
        fun ringBest(px: IntArray): Int {
            var best = 0
            for (y in (ty - r - 8).toInt()..(ty + r + 8).toInt()) for (x in (tx - r - 8).toInt()..(tx + r + 8).toInt()) {
                val d = Math.hypot((x - tx).toDouble(), (y - ty).toDouble())
                if (d < r - 8 || d > r + 8) continue
                val p = px[y * W + x]
                if (Color.red(p) > Color.blue(p) + 12) best = maxOf(best, Color.red(p))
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
