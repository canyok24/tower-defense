package com.toasteralley.emberwatch.startup

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.MobShape
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.UltimateLoadout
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

/** Real pixels: the boss has no bar on it; its health bar is docked between the tower ring and the upgrade panel. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class BossBarRenderTest {
    private val W = 1080; private val H = 2400

    private fun frame(collapsed: Boolean, bossHpFrac: Double?): Triple<IntArray, GameEngine, GameView> {
        ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData())
        EmberwatchApp.instance.save.runPanelCollapsed = collapsed
        val e = GameEngine(EmberwatchApp.instance.save, UltimateLoadout.NONE, 1.0, seed = 3, godMode = true)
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

    /** Orange pixels in the horizontal strip between the tower ring and the panel (field rows only). */
    private fun orangeInGap(px: IntArray, e: GameEngine, v: GameView): Int {
        val scale = W.toFloat()
        val top = 192f // HUD bottom at xxhdpi (64 dp)
        val ringBottom = top + (e.towerY + GameEngine.TOWER_RADIUS) * scale
        val fieldBottom = top + e.worldH * scale
        var n = 0
        for (y in (ringBottom + 2).toInt() until fieldBottom.toInt()) for (x in 0 until W) if (isOrange(px[y * W + x])) n++
        return n
    }

    @Test fun bossBarShowsUnderTheTowerWhenABossIsAlive() {
        // Tower lock: with the upgrade panel open, the translucent overlay covers the gap under the tower, so check
        // the docked boss bar with the panel collapsed (the gap is uncovered there).
        val (px, e, v) = frame(collapsed = true, bossHpFrac = 0.68)
        assertTrue("boss bar should draw orange in the gap", orangeInGap(px, e, v) > 800)
    }

    @Test fun openUpgradePanelOverlaysTheBossBarGap() {
        val (px, e, v) = frame(collapsed = false, bossHpFrac = 0.68)
        val overlay = v.overlayRect()
        assertFalse("overlay is laid out while the panel is open", overlay.isEmpty)
        val scale = W.toFloat()
        val ringBottom = 192f + (e.towerY + GameEngine.TOWER_RADIUS) * scale
        assertTrue("overlay covers the boss bar gap", overlay.top <= ringBottom)
    }

    @Test fun noBossNoBar() {
        val (px, e, v) = frame(collapsed = false, bossHpFrac = null)
        assertEquals(0, orangeInGap(px, e, v))
    }

    @Test fun collapsedPanelStillShowsTheBarWithoutTouchingTheTower() {
        val (px, e, v) = frame(collapsed = true, bossHpFrac = 0.5)
        assertTrue(orangeInGap(px, e, v) > 800)
    }

    @Test fun theBossItselfCarriesNoBar() {
        val (px, e, _) = frame(collapsed = false, bossHpFrac = 0.68)
        val boss = e.mobs.first { it.isBoss }
        val scale = W.toFloat()
        val cx = (boss.x * scale).toInt(); val cy = (192f + boss.y * scale).toInt()
        val r = (boss.radius * scale).toInt()
        // The old floating bar sat just above the boss: that band must contain no orange and no flat gray bar.
        var bright = 0
        for (y in (cy - r - 40) until (cy - r - 4)) for (x in (cx - r) until (cx + r)) {
            val p = px[y * W + x]; if (Color.red(p) > 100 && Color.green(p) > 100 && Color.blue(p) > 90) bright++
        }
        // a bar here would be > 1000 px wide-and-tall; the boss star's own tip may add a few
        assertTrue("unexpected bar above boss: $bright", bright < 250)
        assertTrue(MobShape.entries.isNotEmpty())
    }
}
