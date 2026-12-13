package com.toasteralley.emberwatch.startup

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.MobLook
import com.toasteralley.emberwatch.core.MobPalette
import com.toasteralley.emberwatch.core.MobShape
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
 * Real pixel checks (native graphics): every mob shape, normal and boss, is a hollow outline in its own vivid neon colour
 * on black: a soft wide outer glow, a tighter mid glow, a crisp saturated core line and a bright near-white specular
 * hairline down its middle. The outline encloses black area (never filled), and every glow pixel is a blend of black
 * and that shape's colour, never another hue.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class GlowMobRenderTest {
    private val size = 240
    private val stroke = 1.9f * 3f          // the in-game mob stroke at xxhdpi
    private val down = (Math.PI / 2).toFloat()   // heading "toward a tower straight below"

    private fun render(draw: (ShapeRenderer, Canvas) -> Unit): IntArray {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.drawColor(Color.BLACK)
        draw(ShapeRenderer(stroke), c)
        return IntArray(size * size).also { bmp.getPixels(it, 0, size, 0, 0, size, size) }
    }

    private fun peak(p: Int) = maxOf(Color.red(p), Color.green(p), Color.blue(p))
    /** Core line or specular pixel: far brighter than any glow blend (glows top out near 60% of the colour). */
    private fun isCore(p: Int) = peak(p) > 185
    private fun isGlow(p: Int) = peak(p) in 12..170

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

    private fun assertGlowingOutline(name: String, color: Int, px: IntArray) {
        // crisp saturated core line in exactly the mob's colour
        assertTrue(name + ": has a crisp core line in its own colour", px.count { it == color } > 150)
        // soft coloured glow around it, always a blend of black and the mob colour (same hue, only dimmer)
        val glow = px.filter(::isGlow)
        assertTrue(name + ": soft glow around the line (" + glow.size + " px)", glow.size > 1500)
        val cr = Color.red(color); val cg = Color.green(color); val cb = Color.blue(color); val cmax = maxOf(cr, cg, cb)
        for (p in glow) {
            val k = peak(p) / cmax.toFloat()
            assertTrue(name + ": off-hue glow pixel " + Integer.toHexString(p),
                abs(Color.red(p) - k * cr) <= 7 && abs(Color.green(p) - k * cg) <= 7 && abs(Color.blue(p) - k * cb) <= 7)
        }
        // bright specular hairline down the middle of the outline
        assertTrue(name + ": specular hairline", px.count { Color.red(it) >= 170 && Color.green(it) >= 170 && Color.blue(it) >= 170 } > 30)
        assertTrue(name + ": hollow, the outline encloses empty black area", enclosedInside(px) > 400)
        assertTrue(name + ": most of the box is empty", px.count(::isCore) < size * size * 0.30)
    }

    @Test fun everyMobShapeIsAHollowGlowingColouredOutline() {
        for (s in MobShape.entries) {
            val px = render { r, c -> r.draw(c, MobLook(s), size / 2f, size / 2f, 80f, down, false) }
            assertGlowingOutline(s.label, MobPalette.of(s), px)
        }
    }

    @Test fun facingTheTowerFromAnyDirectionStaysHollow() {
        for (s in MobShape.SPAWNABLE) for (heading in listOf(0.4f, 2.2f, -1.1f, 3.0f)) {
            val px = render { r, c -> r.draw(c, MobLook(s), size / 2f, size / 2f, 80f, heading, false) }
            assertGlowingOutline(s.label + " heading " + heading, MobPalette.of(s), px)
        }
    }

    @Test fun glowReachesFartherThanTheCoreAndFadesOut() {
        val px = render { r, c -> r.draw(c, MobLook(MobShape.PENTAGON), size / 2f, size / 2f, 80f, down, false) }
        val dim = px.count { peak(it) in 12..80 }      // wide outer glow only
        val mid = px.count { peak(it) in 81..170 }     // tighter, brighter mid glow
        assertTrue("outer glow " + dim, dim > 800); assertTrue("mid glow " + mid, mid > 800)
        assertEquals("no stray pixels in the far corner", 0, Color.red(px[0]) + Color.green(px[0]) + Color.blue(px[0]))
    }

    @Test fun bossIsAHeavierRedOutlineWithItsOwnGlow() {
        val normal = render { r, c -> r.draw(c, MobLook(MobShape.SPIRAL), size / 2f, size / 2f, 90f, down, false) }
        val boss = render { r, c -> r.drawBoss(c, size / 2f, size / 2f, 90f, down) }
        assertGlowingOutline("boss", MobPalette.of(MobShape.SPIRAL), boss)
        assertTrue("boss line is heavier than a normal mob's", boss.count(::isCore) > normal.count(::isCore))
    }

    @Test fun hitFlashGoesWhiteHotButStaysHollowAndKeepsItsGlow() {
        val px = render { r, c -> r.draw(c, MobLook(MobShape.PENTAGON), size / 2f, size / 2f, 80f, down, true) }
        assertTrue(enclosedInside(px) > 400)
        assertTrue(px.any { it == Color.WHITE })
        assertTrue(px.count(::isGlow) > 1500)
    }
}
