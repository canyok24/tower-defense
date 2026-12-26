package com.toasteralley.emberwatch.startup

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.Ultimate
import com.toasteralley.emberwatch.core.UltimateLoadout
import com.toasteralley.emberwatch.game.GameView
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import java.io.File

/** Real pixels: Ember Orange tower ring, and Ember Tower lighting up the whole battlefield in warm gold. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class EmberTowerRenderTest {
    private val W = 1080; private val H = 2400

    private class Frame(val px: IntArray, val e: GameEngine, val v: GameView)

    private fun frame(active: Boolean, seconds: Float = 1.5f): Frame {
        ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData())
        EmberwatchApp.instance.save.runPanelCollapsed = true
        val e = GameEngine(EmberwatchApp.instance.save, UltimateLoadout.NONE, 1.0, seed = 3, godMode = true)
        if (active) {
            assertTrue(e.debugTrigger(Ultimate.GOLDEN_TOWER, forceUnlock = true))
            var t = 0f
            while (t < seconds) { e.advance(1f / 30f); t += 1f / 30f }
            assertTrue("Ember Tower is active", e.goldenTimer > 0f)
        }
        val v = GameView(ApplicationProvider.getApplicationContext(), e)
        ReflectionHelpers.callInstanceMethod<Unit>(v, "layout",
            ReflectionHelpers.ClassParameter.from(Int::class.java, W), ReflectionHelpers.ClassParameter.from(Int::class.java, H))
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        ReflectionHelpers.callInstanceMethod<Unit>(v, "render", ReflectionHelpers.ClassParameter.from(Canvas::class.java, Canvas(bmp)))
        return Frame(IntArray(W * H).also { bmp.getPixels(it, 0, W, 0, 0, W, H) }, e, v)
    }

    private val fieldTop = 192
    private fun towerCx(e: GameEngine) = (e.towerX * W).toInt()
    private fun towerCy(e: GameEngine) = (fieldTop + e.towerY * W).toInt()
    private fun fieldBottom(e: GameEngine) = (fieldTop + e.worldH * W).toInt()

    private fun lum(p: Int) = Color.red(p) + Color.green(p) + Color.blue(p)

    /** Pixels on the tower ring: the horizontal span through the tower centre, within the ring band. */
    private fun ringPixels(f: Frame): List<Int> {
        val cx = towerCx(f.e); val cy = towerCy(f.e)
        val rOuter = (GameEngine.TOWER_RADIUS * W).toInt() + 2
        val out = mutableListOf<Int>()
        for (x in cx - rOuter..cx + rOuter) {
            if (kotlin.math.abs(x - cx) < rOuter - 14) continue
            for (y in cy - 1..cy + 1) out += f.px[y * W + x]
        }
        return out
    }

    private fun isEmberOrange(p: Int) = Color.red(p) > 200 && Color.green(p) in 80..160 && Color.blue(p) < 70
    private fun isCream(p: Int) = Color.red(p) > 200 && Color.green(p) > 190 && Color.blue(p) > 150
    private fun isMoltenGold(p: Int) = Color.red(p) > 220 && Color.green(p) > 170 && Color.blue(p) in 60..150

    @Test fun idleTowerRingIsEmberOrangeNotCream() {
        val f = frame(active = false)
        val ring = ringPixels(f)
        assertTrue("tower ring has Ember Orange pixels", ring.count { isEmberOrange(it) } >= 4)
        assertTrue("tower ring is no longer Warm Cream", ring.none { isCream(it) })
    }

    @Test fun activeEmberTowerRingTurnsMoltenGold() {
        val f = frame(active = true)
        val ring = ringPixels(f)
        assertTrue("active tower ring is molten gold", ring.count { isMoltenGold(it) } >= 4)
    }

    @Test fun emberTowerLightsUpTheWholeBattlefield() {
        val idle = frame(active = false)
        val lit = frame(active = true)
        val fb = fieldBottom(lit.e)
        val cx = towerCx(lit.e); val cy = towerCy(lit.e)
        // Sample points spread across the battlefield, all well away from the tower, mobs and the tower aura.
        val pts = listOf(
            30 to fieldTop + 30, W / 2 to fieldTop + 30, W - 30 to fieldTop + 30,
            30 to fieldTop + (fb - fieldTop) / 3, W - 30 to fieldTop + (fb - fieldTop) / 3,
            30 to fieldTop + (fb - fieldTop) / 2, W - 30 to fieldTop + (fb - fieldTop) / 2,
            40 to fb - 40, W - 40 to fb - 40,
        )
        for ((x, y) in pts) {
            val d = kotlin.math.hypot((x - cx).toFloat(), (y - cy).toFloat())
            assertTrue("sample ($x,$y) is away from the tower", d > GameEngine.TOWER_RADIUS * W * 2.2f)
            val before = lum(idle.px[y * W + x]); val after = lum(lit.px[y * W + x])
            assertTrue("battlefield at ($x,$y) brightens with Ember Tower: $before -> $after", after >= before + 30)
            val p = lit.px[y * W + x]
            assertTrue("warm glow at ($x,$y): no blue/purple", Color.blue(p) <= Color.green(p) && Color.green(p) <= Color.red(p))
        }
    }

    @Test fun emberTowerGlowFadesInRatherThanPopping() {
        val early = frame(active = true, seconds = 0.1f)
        val full = frame(active = true, seconds = 1.5f)
        val x = 30; val y = fieldTop + 30
        assertTrue("glow is still fading in at 0.1 s", lum(early.px[y * W + x]) < lum(full.px[y * W + x]))
    }

    @Test fun emberTowerDrawingUsesTheNewNames() {
        val src = listOf(File("src/main/java/com/toasteralley/emberwatch/game/GameView.kt"), File("app/src/main/java/com/toasteralley/emberwatch/game/GameView.kt")).first { it.isFile }.readText()
        assertTrue(src.contains("private fun drawEmberTowerField("))
        assertTrue(src.contains("drawEmberTowerField(c, e)"))
        assertTrue(src.contains("stroke.color = Palette.EMBER; stroke.alpha = 255; stroke.strokeWidth = width"))
        assertTrue(!src.contains("drawEmberBoostField"))
    }
}
