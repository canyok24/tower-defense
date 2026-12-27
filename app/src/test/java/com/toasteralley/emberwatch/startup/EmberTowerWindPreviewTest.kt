package com.toasteralley.emberwatch.startup

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.Ancient
import com.toasteralley.emberwatch.core.AncientLoadout
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.game.GameView
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import java.io.File

/** Preview of the active Ember Tower: faint full-screen yellowish wash plus subtle wind-stream curves. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class EmberTowerWindPreviewTest {
    private val W = 1080; private val H = 2400

    private fun frame(active: Boolean, seconds: Float): Bitmap {
        ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData())
        EmberwatchApp.instance.save.runPanelCollapsed = true
        val e = GameEngine(EmberwatchApp.instance.save, AncientLoadout.NONE, 1.0, seed = 3, godMode = true)
        if (active) {
            assertTrue(e.debugTrigger(Ancient.EMBER_TOWER, forceUnlock = true))
            var t = 0f
            while (t < seconds) { e.advance(1f / 30f); t += 1f / 30f }
        } else {
            var t = 0f
            while (t < seconds) { e.advance(1f / 30f); t += 1f / 30f }
        }
        val v = GameView(ApplicationProvider.getApplicationContext(), e)
        ReflectionHelpers.callInstanceMethod<Unit>(v, "layout",
            ReflectionHelpers.ClassParameter.from(Int::class.java, W), ReflectionHelpers.ClassParameter.from(Int::class.java, H))
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        ReflectionHelpers.callInstanceMethod<Unit>(v, "render", ReflectionHelpers.ClassParameter.from(Canvas::class.java, Canvas(bmp)))
        return bmp
    }

    @Test fun renderEmberTowerWindPreview() {
        val idle = frame(false, 1.5f)
        val a = frame(true, 1.5f)
        val b = frame(true, 2.6f)
        // Side by side, scaled to half size: idle | active t=1.5 | active t=2.6 (to show the wind rotating).
        val sw = W / 2; val sh = H / 2
        val sheet = Bitmap.createBitmap(sw * 3, sh, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        listOf(idle, a, b).forEachIndexed { i, bmp ->
            c.drawBitmap(Bitmap.createScaledBitmap(bmp, sw, sh, true), (i * sw).toFloat(), 0f, null)
        }
        val out = File("/workspace/emberwatch-notes/ember-tower-wind-preview.png")
        out.outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(out.length() > 1000)

        // Subtle: the battlefield brightens only a little, and stays warm (no blue/purple).
        val px = IntArray(W * H).also { a.getPixels(it, 0, W, 0, 0, W, H) }
        val base = IntArray(W * H).also { idle.getPixels(it, 0, W, 0, 0, W, H) }
        var blueish = 0
        for (p in px) if (Color.blue(p) > Color.green(p) + 12 && Color.blue(p) > 40) blueish++
        // Mob colours can include blue roster hues; compare against idle frame instead.
        var idleBlue = 0
        for (p in base) if (Color.blue(p) > Color.green(p) + 12 && Color.blue(p) > 40) idleBlue++
        assertTrue("Ember Tower adds no blue/purple pixels ($idleBlue -> $blueish)", blueish <= idleBlue)
    }
}
