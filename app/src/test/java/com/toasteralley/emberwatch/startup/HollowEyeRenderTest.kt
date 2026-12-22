package com.toasteralley.emberwatch.startup

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.HollowEye
import com.toasteralley.emberwatch.core.MobShape
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.UltimateLoadout
import com.toasteralley.emberwatch.game.GameView
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import androidx.test.core.app.ApplicationProvider
import java.io.File

/** Renders the Hollow Eye at three charge levels and mid-beam to /workspace/emberwatch-notes/hollow-eye/. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class HollowEyeRenderTest {
    private val W = 1080; private val H = 2400
    private val out = File("/workspace/emberwatch-notes/hollow-eye")

    private fun frame(charge: Float, beam: Boolean, name: String) {
        ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData())
        val e = GameEngine(EmberwatchApp.instance.save, UltimateLoadout.NONE, 1.0, startWave = 1000, seed = 3, godMode = true)
        val v = GameView(ApplicationProvider.getApplicationContext<Application>(), e)
        ReflectionHelpers.callInstanceMethod<Unit>(v, "layout",
            ReflectionHelpers.ClassParameter.from(Int::class.java, W), ReflectionHelpers.ClassParameter.from(Int::class.java, H))
        e.mobs.clear()
        val m = e.spawnMob(MobShape.HOLLOW_EYE, 0.5f, e.worldH * 0.28f)
        m.eyeCharge = charge
        if (beam) { m.eyeCharge = 1f; m.eyeBeam = HollowEye.BEAM_SECONDS }
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        ReflectionHelpers.callInstanceMethod<Unit>(v, "render", ReflectionHelpers.ClassParameter.from(Canvas::class.java, Canvas(bmp)))
        out.mkdirs()
        File(out, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // Crop around the eye for a close look.
        val scale = ReflectionHelpers.getField<Float>(v, "scale")
        val fieldTop = ReflectionHelpers.getField<Float>(v, "fieldTop")
        val cx = (m.x * scale).toInt(); val cy = (fieldTop + m.y * scale).toInt()
        val r = 260
        val crop = Bitmap.createBitmap(bmp, (cx - r).coerceAtLeast(0), (cy - r).coerceAtLeast(0), 2 * r, 2 * r)
        File(out, "close-" + name).outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val px = IntArray(W * H).also { bmp.getPixels(it, 0, W, 0, 0, W, H) }
        // No blue / purple: no lit pixel where blue is the strongest channel.
        var bad = 0
        for (p in px) if (Color.blue(p) > Color.red(p) + 12 && Color.blue(p) > Color.green(p) + 12) bad++
        assertTrue(name + " blue/purple pixels " + bad, bad == 0)
    }

    @Test fun renderChargeAndBeam() {
        frame(0f, false, "charge-0.png")
        frame(0.5f, false, "charge-50.png")
        frame(0.95f, false, "charge-95.png")
        frame(1f, true, "beam.png")
        assertTrue(File(out, "beam.png").length() > 0)
    }
}
