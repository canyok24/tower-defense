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
 * light gray (#C8CDD4) on black: a crisp core line plus a faint halo of the same gray. The outline encloses
 * black area (never filled), and every lit pixel is a blend of black and that one
 * gray, never another colour.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class GrayMobRenderTest {
    private val size = 240
    private val stroke = 1.9f * 3f          // the in-game mob stroke at xxhdpi
    private val gray = Palette.MOB_GRAY
    private val down = (Math.PI / 2).toFloat()   // heading "toward a tower straight below"

    private fun render(draw: (ShapeRenderer, Canvas) -> Unit): IntArray {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.drawColor(Color.BLACK)
        draw(ShapeRenderer(stroke), c)
        return IntArray(size * size).also { bmp.getPixels(it, 0, size, 0, 0, size, size) }
    }

    private fun isCore(p: Int) = Color.blue(p) > 110
    private fun count(px: IntArray, f: (Int) -> Boolean) = px.count(f)

    /**
     * Number of dark (non-core) pixels the outline fully encloses: flood the black from the bitmap corner, and
     * whatever dark area the flood cannot reach is the hollow inside of the shape (or of a nested outline).
     */
    private fun enclosedInside(px: IntArray): Int {
        val seen = BooleanArray(px.size); val stack = ArrayDeque<Int>()
        stack.add(0); seen[0] = true
        var outside = 0
        while (stack.isNotEmpty()) {
            val i = stack.removeLast(); outside++
            val x = i % size; val y = i / size
            if (x > 0 && !seen[i - 1] && !isCore(px[i - 1])) { seen[i - 1] = true; stack.add(i - 1) }
            if (x < size - 1 && !seen[i + 1] && !isCore(px[i + 1])) { seen[i + 1] = true; stack.add(i + 1) }
            if (y > 0 && !seen[i - size] && !isCore(px[i - size])) { seen[i - size] = true; stack.add(i - size) }
            if (y < size - 1 && !seen[i + size] && !isCore(px[i + size])) { seen[i + size] = true; stack.add(i + size) }
        }
        return px.count { !isCore(it) } - outside
    }

    private fun assertHollowGray(name: String, px: IntArray) {
        var full = 0; var peak = 0
        for (p in px) {
            val r = Color.red(p); val g = Color.green(p); val b = Color.blue(p)
            if (r + g + b == 0) continue
            peak = maxOf(peak, b)
            // a blend k of black and C8CDD4 keeps r : g : b = 200 : 205 : 212
            val k = b / Color.blue(gray).toFloat()
            assertTrue(name + ": off-gray pixel " + Integer.toHexString(p),
                abs(r - k * Color.red(gray)) <= 4 && abs(g - k * Color.green(gray)) <= 4)
            if (p == gray) full++
        }
        assertTrue(name + ": has a crisp core line", full > 150)
        assertEquals(name + ": fully-lit pixels are exactly light gray", Color.blue(gray), peak)
        assertTrue(name + ": hollow, the outline encloses empty black area", enclosedInside(px) > 400)
        assertTrue(name + ": most of the box is empty", count(px, ::isCore) < size * size * 0.30)
    }

    @Test fun everyMobShapeIsAHollowGrayOutline() {
        for (s in MobShape.entries) {
            val px = render { r, c -> r.draw(c, MobLook(s), size / 2f, size / 2f, 80f, down, false) }
            assertHollowGray(s.label, px)
        }
    }

    @Test fun facingTheTowerFromAnyDirectionStaysHollow() {
        for (s in MobShape.SPAWNABLE) for (heading in listOf(0.4f, 2.2f, -1.1f, 3.0f)) {
            val px = render { r, c -> r.draw(c, MobLook(s), size / 2f, size / 2f, 80f, heading, false) }
            assertHollowGray(s.label + " heading " + heading, px)
        }
    }

    @Test fun haloIsFaintAndStaysGray() {
        val px = render { r, c -> r.draw(c, MobLook(MobShape.PENTAGON), size / 2f, size / 2f, 80f, down, false) }
        val halo = count(px) { Color.blue(it) in 8..40 }
        assertTrue("a soft halo around the line (" + halo + " px)", halo > 300)
        assertTrue("the halo never brighter than the core", px.all { Color.blue(it) <= Color.blue(gray) })
    }

    @Test fun bossIsAHeavierGrayOutline() {
        val normal = render { r, c -> r.draw(c, MobLook(MobShape.SPIRAL), size / 2f, size / 2f, 90f, down, false) }
        val boss = render { r, c -> r.drawBoss(c, size / 2f, size / 2f, 90f, down) }
        assertHollowGray("boss", boss)
        assertTrue("boss line is heavier than a normal mob's", count(boss, ::isCore) > count(normal, ::isCore))
    }

    @Test fun hitFlashBrightensTheOutlineButStaysHollow() {
        val px = render { r, c -> r.draw(c, MobLook(MobShape.PENTAGON), size / 2f, size / 2f, 80f, down, true) }
        assertTrue(enclosedInside(px) > 400)
        assertTrue(px.any { it == Palette.TEXT })
    }
}
