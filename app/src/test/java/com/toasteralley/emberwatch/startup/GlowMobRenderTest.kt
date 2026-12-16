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
    private val stroke = 1.6f * 3f          // the in-game mob stroke at xxhdpi (1.3.44)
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

    @Test fun bossOctagramHasABlackHollowCentreAndAllFourGlowPasses() {
        val color = MobPalette.of(MobShape.SPIRAL)
        val boss = render { r, c -> r.drawBoss(c, size / 2f, size / 2f, 90f, down) }
        val ctr = size / 2
        fun at(x: Int, y: Int) = boss[y * size + x]
        // The very centre is pure black: no fill and no inner octagon.
        for (dy in -3..3) for (dx in -3..3) assertEquals("centre " + dx + "," + dy, Color.BLACK, at(ctr + dx, ctr + dy))
        // Walking out from the centre along the downward axis we cross the octagram's strokes (the small central
        // octagon formed by the crossing lines, then the lower point's edges) and nothing else.
        var runs = 0; var inRun = false
        for (y in ctr until size) {
            val core = isCore(at(ctr, y))
            if (core && !inRun) runs++
            inRun = core
        }
        assertTrue("strokes crossed on the way out of the centre (" + runs + ")", runs >= 1)
        // Four passes: wide dim outer glow, tighter mid glow, crisp core in the crimson colour, near-white hairline.
        assertTrue("outer glow", boss.count { peak(it) in 12..80 } > 800)
        assertTrue("mid glow", boss.count { peak(it) in 81..170 } > 800)
        assertTrue("crimson core", boss.count { it == color } > 150)
        val spec = MobPalette.specular(color)
        assertTrue("specular hairline", boss.count { abs(Color.red(it) - Color.red(spec)) <= 12 && abs(Color.green(it) - Color.green(spec)) <= 12 && abs(Color.blue(it) - Color.blue(spec)) <= 12 } > 30)
        assertTrue("hollow", enclosedInside(boss) > 400)
        // Eight points: the outline touches its bounding circle at 8 evenly spaced tips. Count bright angular sectors
        // at the outer rim that contain a core pixel.
        val tips = BooleanArray(360)
        for (y in 0 until size) for (x in 0 until size) if (isCore(at(x, y))) {
            val rr = kotlin.math.hypot((x - ctr).toDouble(), (y - ctr).toDouble())
            if (rr > 84) {   // beyond the concave valleys of the star
                val a = ((Math.toDegrees(kotlin.math.atan2((y - ctr).toDouble(), (x - ctr).toDouble())) + 360.0) % 360.0).toInt() % 360
                tips[a] = true
            }
        }
        var groups = 0
        for (a in 0 until 360) if (tips[a] && !tips[(a + 359) % 360]) groups++
        assertEquals("eight tips", 8, groups)
    }

    @Test fun hitFlashGoesWhiteHotButStaysHollowAndKeepsItsGlow() {
        val px = render { r, c -> r.draw(c, MobLook(MobShape.PENTAGON), size / 2f, size / 2f, 80f, down, true) }
        assertTrue(enclosedInside(px) > 400)
        assertTrue(px.any { it == Color.WHITE })
        assertTrue(px.count(::isGlow) > 1500)
    }
}
