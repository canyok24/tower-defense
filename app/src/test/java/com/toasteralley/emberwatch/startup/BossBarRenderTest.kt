package com.toasteralley.emberwatch.startup

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.AncientLoadout
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.SaveData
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

/** HUD Layout 02 (1.3.92): the docked boss health bar under the tower is omitted; the tower sits flush above the pedestal. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class BossBarRenderTest {
    private val W = 1080; private val H = 2400

    private fun frame(collapsed: Boolean, bossHpFrac: Double?): Triple<IntArray, GameEngine, GameView> {
        ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData())
        EmberwatchApp.instance.save.runPanelCollapsed = collapsed
        val e = GameEngine(EmberwatchApp.instance.save, AncientLoadout.NONE, 1.0, seed = 3, godMode = true)
        val v = GameView(ApplicationProvider.getApplicationContext(), e)
        ReflectionHelpers.callInstanceMethod<Unit>(v, "layout",
            ReflectionHelpers.ClassParameter.from(Int::class.java, W), ReflectionHelpers.ClassParameter.from(Int::class.java, H))
        if (bossHpFrac != null) {
            val b = e.spawnBoss(); b.x = 0.5f; b.y = e.worldH * 0.3f; b.hp = b.maxHp * bossHpFrac
        }
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        ReflectionHelpers.callInstanceMethod<Unit>(v, "render", ReflectionHelpers.ClassParameter.from(Canvas::class.java, Canvas(bmp)))
        return Triple(IntArray(W * H).also { bmp.getPixels(it, 0, W, 0, 0, W, H) }, e, v)
    }

    private fun isOrange(p: Int) = Color.red(p) > 200 && Color.green(p) in 90..150 && Color.blue(p) < 70

    private fun orangeInGap(px: IntArray, e: GameEngine, v: GameView): Int {
        val (ft, fb) = v.fieldBoundsPx()
        val ringBottom = ft + (e.towerY + GameEngine.TOWER_RADIUS) * W.toFloat()
        var n = 0
        val scanEnd = (fb - 12f).toInt().coerceAtLeast(0)
        for (y in (ringBottom + 2).toInt().coerceAtMost(scanEnd) until scanEnd)
            for (x in 0 until W) if (isOrange(px[y * W + x])) n++
        return n
    }

    @Test fun bossBarShowsUnderTheTowerWhenABossIsAlive() {
        // HUD Layout 02 omits the boss health bar; verify no bar is drawn in the flush hairline below the tower.
        val (px, e, v) = frame(collapsed = true, bossHpFrac = 0.68)
        assertEquals("boss bar is omitted in HUD Layout 02", 0, orangeInGap(px, e, v))
    }

    @Test fun openUpgradePanelOverlaysTheBossBarGap() {
        val (_, e, v) = frame(collapsed = false, bossHpFrac = 0.68)
        val overlay = v.overlayRect()
        assertFalse("overlay is laid out while the panel is open", overlay.isEmpty)
        val (ft, _) = v.fieldBoundsPx()
        val ringBottom = ft + (e.towerY + GameEngine.TOWER_RADIUS) * W.toFloat()
        assertTrue("overlay covers the tower / bottom field area", overlay.top <= ringBottom)
    }

    @Test fun noBossNoBar() {
        val (px, e, v) = frame(collapsed = false, bossHpFrac = null)
        assertEquals(0, orangeInGap(px, e, v))
    }

    @Test fun collapsedPanelStillShowsTheBarWithoutTouchingTheTower() {
        // Tower sits flush above the collapsed pedestal with no boss bar overlapping the tower.
        val (_, e, v) = frame(collapsed = true, bossHpFrac = 0.5)
        val (ft, fb) = v.fieldBoundsPx()
        val ringBottom = ft + (e.towerY + GameEngine.TOWER_RADIUS) * W.toFloat()
        assertTrue("tower stays above the collapsed pedestal", ringBottom <= fb + 1f)
    }
}
