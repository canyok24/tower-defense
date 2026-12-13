package com.toasteralley.emberwatch.startup

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.MobLook
import com.toasteralley.emberwatch.core.MobShape
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.game.ShapeRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * Real pixel checks (native graphics): every mob shape, normal and boss, is a hollow outline drawn only in
 * light gray (#C8CDD4) on black. Nothing inside the outline is filled, and every lit pixel is a blend of
 * black and that one gray (anti-aliasing), never another colour.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class GrayMobRenderTest {
    private val size = 200
    private val stroke = 3.7f * 3f          // the in-game mob stroke at xxhdpi
    private val gray = Palette.MOB_GRAY

    private fun render(draw: (ShapeRenderer, Canvas) -> Unit): IntArray {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.drawColor(Color.BLACK)
        draw(ShapeRenderer(stroke), c)
        return IntArray(size * size).also { bmp.getPixels(it, 0, size, 0, 0, size, size) }
    }

    private fun assertHollowGray(name: String, px: IntArray) {
        val center = px[(size / 2) * size + size / 2]
        assertEquals(name + ": centre is empty black", Color.BLACK, center)
        var lit = 0; var full = 0; var peak = 0
        for (p in px) {
            val r = Color.red(p); val g = Color.green(p); val b = Color.blue(p)
            if (r + g + b == 0) continue
            lit++
            peak = maxOf(peak, b)
            // a blend k of black and C8CDD4 keeps r : g : b = 200 : 205 : 212
            val k = b / Color.blue(gray).toFloat()
            assertTrue(name + ": off-gray pixel " + Integer.toHexString(p),
                abs(r - k * Color.red(gray)) <= 4 && abs(g - k * Color.green(gray)) <= 4)
            if (p == gray) full++
        }
        assertTrue(name + ": has a visible outline", lit > 400 && full > 100)
        assertEquals(name + ": fully-lit pixels are exactly light gray", Color.blue(gray), peak)
        assertTrue(name + ": hollow, most of the box is empty (" + lit + " lit)", lit < size * size * 0.35)
    }

    @Test fun everyMobShapeIsAHollowGrayOutline() {
        for (s in MobShape.entries) {
            val px = render { r, c -> r.draw(c, MobLook(s), size / 2f, size / 2f, 70f, 0f, false) }
            assertHollowGray(s.label, px)
        }
    }

    @Test fun rotatedShapesStayHollowToo() {
        for (s in MobShape.SPAWNABLE) {
            val px = render { r, c -> r.draw(c, MobLook(s, rotationSpeed = 1.3f), size / 2f, size / 2f, 70f, 1.7f, false) }
            assertHollowGray(s.label + " rotated", px)
        }
    }

    @Test fun bossIsAThickGrayStarOutline() {
        val normal = render { r, c -> r.draw(c, MobLook(MobShape.SPIRAL), size / 2f, size / 2f, 80f, 0f, false) }
        val boss = render { r, c -> r.drawBoss(c, size / 2f, size / 2f, 80f) }
        assertHollowGray("boss", boss)
        assertTrue("boss line is heavier than a normal mob's", boss.count { it != Color.BLACK } > normal.count { it != Color.BLACK })
    }

    @Test fun hitFlashBrightensTheOutlineButStaysHollow() {
        val px = render { r, c -> r.draw(c, MobLook(MobShape.PENTAGON), size / 2f, size / 2f, 70f, 0f, true) }
        assertEquals(Color.BLACK, px[(size / 2) * size + size / 2])
        assertTrue(px.any { it == Palette.TEXT })
    }
}
