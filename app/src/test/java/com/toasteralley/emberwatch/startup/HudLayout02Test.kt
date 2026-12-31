package com.toasteralley.emberwatch.startup

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.Ancient
import com.toasteralley.emberwatch.core.AncientLoadout
import com.toasteralley.emberwatch.core.BellowsDraw
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.MobShape
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.WorkshopTab
import org.robolectric.Robolectric
import com.toasteralley.emberwatch.ui.GameActivity
import com.toasteralley.emberwatch.game.GameView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class HudLayout02Test {
    private val W = 1080
    private val H = 2400
    private var clock = 100L

    private fun makeRichView(): Pair<GameEngine, GameView> {
        val save = SaveData().apply {
            selectedStage = 2
            diamonds = 1166
            ember = 88_700.0
            research[BellowsDraw.PROJECT.saveKey] = BellowsDraw.MAX_LEVEL
            for (u in Upgrade.entries) workshopEmberUnlocks += u.saveKey
            for (u in Ancient.active) {
                uwUnlockOrder += u.name
                uwStats["${u.name}.0"] = 6
            }
        }
        ReflectionHelpers.setField(EmberwatchApp.instance, "save", save)
        val loadout = AncientLoadout.from(save)
        val e = GameEngine(save, loadout, 1.0, stage = 2, startWave = 42, seed = 11, godMode = true)
        e.debugJumpToWave(42)
        ReflectionHelpers.setField(e, "cash", 148_200.0)
        val v = GameView(ApplicationProvider.getApplicationContext(), e)
        ReflectionHelpers.callInstanceMethod<Unit>(v, "layout",
            ReflectionHelpers.ClassParameter.from(Int::class.java, W),
            ReflectionHelpers.ClassParameter.from(Int::class.java, H))
        // Place a handful of mobs on the battlefield so translucency & combat clarity are visible
        val shapes = listOf(MobShape.ELLIPSE, MobShape.ROUNDED_RECT, MobShape.PENTAGON, MobShape.OCTAGON, MobShape.SPIRAL)
        shapes.forEachIndexed { idx, sh ->
            val m = e.spawnMob(sh)
            m.x = 0.18f + (idx % 3) * 0.30f
            m.y = e.worldH * (0.18f + idx * 0.13f)
        }
        return e to v
    }

    private fun renderBitmap(v: GameView): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        ReflectionHelpers.callInstanceMethod<Unit>(v, "render",
            ReflectionHelpers.ClassParameter.from(Canvas::class.java, Canvas(bmp)))
        return bmp
    }

    private fun tap(v: GameView, x: Float, y: Float) {
        clock += 20
        v.dispatchTouchEvent(MotionEvent.obtain(clock, clock, MotionEvent.ACTION_DOWN, x, y, 0))
        clock += 40
        v.dispatchTouchEvent(MotionEvent.obtain(clock, clock, MotionEvent.ACTION_UP, x, y, 0))
        ReflectionHelpers.callInstanceMethod<Unit>(v, "layout",
            ReflectionHelpers.ClassParameter.from(Int::class.java, W),
            ReflectionHelpers.ClassParameter.from(Int::class.java, H))
    }

    private fun assertZeroBlueOrPurpleInHud(bmp: Bitmap, hudTop: Int, label: String) {
        val px = IntArray(W * H)
        bmp.getPixels(px, 0, W, 0, 0, W, H)
        var bad = 0
        for (y in hudTop.coerceIn(0, H - 1) until H) {
            for (x in 0 until W) {
                val c = px[y * W + x]
                val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
                if (b > r + 10 || (b > g + 12 && b > 60)) bad++
            }
        }
        assertEquals("$label: zero blue/purple pixels in HUD", 0, bad)
    }

    @Test fun hudLayout02RendersAllStatesWithZeroBluePurpleAndCapturesScreenshots() {
        val (_, v) = makeRichView()
        val outDir = File("/workspace/emberwatch-notes/hud-layout02-build").apply { mkdirs() }

        val states = listOf(
            Triple("collapsed", WorkshopTab.ASSAULT, Pair(true, false)),
            Triple("assault", WorkshopTab.ASSAULT, Pair(false, false)),
            Triple("shield", WorkshopTab.SHIELD, Pair(false, false)),
            Triple("vault", WorkshopTab.LEDGER, Pair(false, false)),
            Triple("ancients", WorkshopTab.ASSAULT, Pair(false, true)),
        )

        for ((name, tab, flags) in states) {
            val (collapsed, ancients) = flags
            v.setTabForCapture(tab, collapsed = collapsed, ancients = ancients, dock = true)
            val bmp = renderBitmap(v)
            FileOutputStream(File(outDir, "hud-layout02-$name.png")).use {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            assertZeroBlueOrPurpleInHud(bmp, v.pedestalRect().top.toInt(), name)
            val tabs = ReflectionHelpers.getField<List<RectF>>(v, "tabBtns")
            assertEquals("4 permanent bottom tabs", 4, tabs.size)
            assertTrue("$name: bottom tabs visible", tabs.all { it.width() > 0f && it.height() > 0f })
            assertEquals("4-across upgrade/ancients grid", 4, v.gridColumns())
        }
        // Also capture collapsed dock pull-tab state
        v.setTabForCapture(WorkshopTab.ASSAULT, collapsed = true, ancients = false, dock = false)
        val collapsedDockBmp = renderBitmap(v)
        FileOutputStream(File(outDir, "hud-layout02-collapsed-dock-closed.png")).use {
            collapsedDockBmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun rightEdgeDockTogglesAndTriggersResumeHubAndEndRun() {
        val act = Robolectric.buildActivity(GameActivity::class.java).setup().get()
        val e = ReflectionHelpers.getField<GameEngine>(act, "engine")
        val v = ReflectionHelpers.getField<GameView>(act, "view")
        ReflectionHelpers.callInstanceMethod<Unit>(v, "layout",
            ReflectionHelpers.ClassParameter.from(Int::class.java, W),
            ReflectionHelpers.ClassParameter.from(Int::class.java, H))
        var hubTapped = false
        var quitTapped = false
        v.listener = object : GameView.Listener {
            override fun onRunEnded() {}
            override fun onReturnToMenu() {}
            override fun onQuit() { quitTapped = true }
            override fun onPausedChanged(paused: Boolean) {}
            override fun onPauseToHub() { hubTapped = true }
            override fun onDebugGesture() {}
            override fun debugAvailable() = false
        }
        assertFalse(v.isDockOpen())
        val toggle = v.rightDockToggleRect()
        tap(v, toggle.centerX(), toggle.centerY())
        assertTrue("dock opened on pull-tab tap", v.isDockOpen())
        assertTrue("opening dock pauses run", e.paused)

        val resumeBtn = ReflectionHelpers.getField<RectF>(v, "dockResumeBtn")
        tap(v, resumeBtn.centerX(), resumeBtn.centerY())
        assertFalse("Resume closes dock", v.isDockOpen())
        assertFalse("Resume unpauses run", e.paused)

        val toggle2 = v.rightDockToggleRect()
        tap(v, toggle2.centerX(), toggle2.centerY())
        val hubBtn = ReflectionHelpers.getField<RectF>(v, "dockHubBtn")
        tap(v, hubBtn.centerX(), hubBtn.centerY())
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue("Emberwatch pill calls onPauseToHub", hubTapped)

        val toggle3 = v.rightDockToggleRect()
        tap(v, toggle3.centerX(), toggle3.centerY())
        val endBtn = ReflectionHelpers.getField<RectF>(v, "dockEndBtn")
        tap(v, endBtn.centerX(), endBtn.centerY())
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue("End Run pill calls onQuit", quitTapped)
    }

    @Test fun bottomTabsToggleOpenSwitchAndCollapseWithoutMovingTower() {
        val (e, v) = makeRichView()
        v.setTabForCapture(WorkshopTab.ASSAULT, collapsed = true, ancients = false, dock = false)
        val towerY0 = v.towerScreenY()
        val tabs = ReflectionHelpers.getField<List<RectF>>(v, "tabBtns")

        // Tap ASSAULT -> opens Assault
        tap(v, tabs[0].centerX(), tabs[0].centerY())
        assertFalse(e.save.runPanelCollapsed)
        assertEquals(WorkshopTab.ASSAULT, v.currentTab())
        assertFalse(v.isAncientsTabOpen())
        assertEquals(towerY0, v.towerScreenY(), 0.01f)

        // Tap ANCIENTS -> switches to Ancients
        tap(v, tabs[3].centerX(), tabs[3].centerY())
        assertFalse(e.save.runPanelCollapsed)
        assertTrue(v.isAncientsTabOpen())
        assertEquals(towerY0, v.towerScreenY(), 0.01f)

        // Tap ANCIENTS again -> collapses
        tap(v, tabs[3].centerX(), tabs[3].centerY())
        assertTrue(e.save.runPanelCollapsed)
        assertEquals(towerY0, v.towerScreenY(), 0.01f)
    }
}
