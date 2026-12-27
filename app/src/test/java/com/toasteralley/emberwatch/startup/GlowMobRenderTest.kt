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
    private val stroke = 2.0f * 3f          // the in-game mob crisp stroke at xxhdpi (outline fix)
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
    /** Crisp line pixel in the mob colour: exact, or within antialiasing tolerance (thin Archer/Scout/Cleric lines at phone size rarely land on the exact value). */
    private fun nearColor(p: Int, color: Int) = abs(Color.red(p) - Color.red(color)) <= 24 && abs(Color.green(p) - Color.green(color)) <= 24 && abs(Color.blue(p) - Color.blue(color)) <= 24 && peak(p) > 185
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
        assertTrue(name + ": has a crisp core line in its own colour", px.count { nearColor(it, color) } > 15)
        // soft coloured glow around it, always a blend of black and the mob colour (same hue, only dimmer)
        val glow = px.filter(::isGlow)
        assertTrue(name + ": soft glow around the line (" + glow.size + " px)", glow.size > 150)
        val cr = Color.red(color); val cg = Color.green(color); val cb = Color.blue(color); val cmax = maxOf(cr, cg, cb)
        for (p in glow) {
            val k = peak(p) / cmax.toFloat()
            assertTrue(name + ": off-hue glow pixel " + Integer.toHexString(p),
                abs(Color.red(p) - k * cr) <= 40 && abs(Color.green(p) - k * cg) <= 40 && abs(Color.blue(p) - k * cb) <= 40)
        }
        // bright specular hairline down the middle of the outline
        assertTrue(name + ": specular hairline", px.count { Color.red(it) >= 170 && Color.green(it) >= 170 && Color.blue(it) >= 170 } > 8)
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
        assertTrue("outer glow " + dim, dim > 120); assertTrue("mid glow " + mid, mid > 120)
        assertEquals("no stray pixels in the far corner", 0, Color.red(px[0]) + Color.green(px[0]) + Color.blue(px[0]))
    }

    @Test fun bossIsAHeavierRedOutlineWithItsOwnGlow() {
        val normal = render { r, c -> r.draw(c, MobLook(MobShape.SPIRAL), size / 2f, size / 2f, 90f, down, false) }
        val boss = render { r, c -> r.drawBoss(c, size / 2f, size / 2f, 90f, down) }
        assertGlowingOutline("boss", MobPalette.of(MobShape.SPIRAL), boss)
        assertTrue("boss line matches the uniform thin mob line", boss.count(::isCore) in (normal.count(::isCore) * 8 / 10)..(normal.count(::isCore) * 12 / 10))
    }

    @Test fun bossDoubleOctagonHasABlackHollowCentreAndAllGlowPasses() {
        val color = MobPalette.of(MobShape.SPIRAL)
        val boss = render { r, c -> r.drawBoss(c, size / 2f, size / 2f, 90f, down) }
        val ctr = size / 2
        fun at(x: Int, y: Int) = boss[y * size + x]
        // The very centre is pure black: no fill; the inner octagon rim (78%) is far from the centre.
        for (dy in -3..3) for (dx in -3..3) assertEquals("centre " + dx + "," + dy, Color.BLACK, at(ctr + dx, ctr + dy))
        // Walking out from the centre along the downward axis we cross two strokes: the inner rim and the flat bottom edge (Boss is the double octagon).
        // Count the white-hot centres: the neon-tube glow between the close inner rim and outer edge stays bright,
        // so the two strokes are told apart by their near-white centres rather than by core brightness.
        // The thin 1.0 dp line keeps a pink-white hairline (green/blue about 170), so a stroke is a bright red-dominant core pixel.
        fun whiteHot(p: Int) = Color.red(p) >= 200 && Color.green(p) >= 90
        var runs = 0; var inRun = false
        for (y in ctr until size) {
            val core = whiteHot(at(ctr, y))
            if (core && !inRun) runs++
            inRun = core
        }
        assertEquals("inner rim and bottom edge crossed on the way out of the centre", 2, runs)
        // Four passes: wide dim outer glow, tighter mid glow, crisp core in the crimson colour, near-white hairline.
        assertTrue("outer glow", boss.count { peak(it) in 12..80 } > 120)
        assertTrue("mid glow", boss.count { peak(it) in 81..170 } > 120)
        assertTrue("crimson core", boss.count { nearColor(it, color) } > 15)
        val spec = MobPalette.specular(color)
        assertTrue("specular hairline", boss.count { abs(Color.red(it) - Color.red(spec)) <= 12 && abs(Color.green(it) - Color.green(spec)) <= 12 && abs(Color.blue(it) - Color.blue(spec)) <= 12 } > 30)
        assertTrue("hollow", enclosedInside(boss) > 400)
        // Regular octagon: core pixels lie in a narrow band between the edge midpoints (apothem about 0.92 r) and the
        // corners (r), so the outline is convex. A star's edges would cut much closer to the centre.
        var nearest = Double.MAX_VALUE; var farthest = 0.0
        for (y in 0 until size) for (x in 0 until size) if (isCore(at(x, y))) {
            val rr = kotlin.math.hypot((x - ctr).toDouble(), (y - ctr).toDouble())
            nearest = minOf(nearest, rr); farthest = maxOf(farthest, rr)
        }
        // Double octagon: the inner rim sits at 78% of the outer, so the nearest core pixel is the inner rim (around 0.6-0.78
        // of the farthest, allowing for stroke width), still far closer to the edge than a star's inward points.
        assertTrue("inner rim near 78% of the outer octagon (nearest " + nearest + ")", nearest > 0.55 * farthest && nearest < 0.80 * farthest)
        // 8 corners: walking around a circle just inside the corners, brightness peaks once per corner.
        val ring = 0.985 * farthest
        val bright = DoubleArray(720) { k ->
            val a = Math.toRadians(k * 0.5)
            val px = (ctr + ring * kotlin.math.cos(a)).toInt(); val py = (ctr + ring * kotlin.math.sin(a)).toInt()
            peak(at(px, py)).toDouble()
        }
        // 0.75 of the peak: above the ~150 plateau along each side (which flickers across a 0.6 threshold and
        // counted 16), below the bright corner peaks.
        // 0.80 of the peak: the thicker neon-tube core leaves a ~192 shoulder just before one corner that crossed the old
        // 0.75 threshold and counted that corner twice; the ~174 plateau along each side stays below 0.80.
        val thr = bright.max() * 0.80
        var corners = 0
        for (k in 0 until 720) if (bright[k] >= thr && bright[(k + 719) % 720] < thr) corners++
        assertEquals("eight corners", 8, corners)
    }

    @Test fun hitFlashGoesWhiteHotButStaysHollowAndKeepsItsGlow() {
        val px = render { r, c -> r.draw(c, MobLook(MobShape.PENTAGON), size / 2f, size / 2f, 80f, down, true) }
        assertTrue(enclosedInside(px) > 400)
        assertTrue(px.any { it == Color.WHITE })
        assertTrue(px.count(::isGlow) > 250)
    }
}
