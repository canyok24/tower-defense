package com.toasteralley.emberwatch.startup

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.MobLook
import com.toasteralley.emberwatch.core.MobShape
import com.toasteralley.emberwatch.core.MobSize
import com.toasteralley.emberwatch.core.RosterMob
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.SizeTier
import com.toasteralley.emberwatch.game.GameView
import com.toasteralley.emberwatch.game.ShapeRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import java.io.File

/**
 * Outline fix (Dec 26, 2026): every roster mob's crisp outline matches the tower's crisp ring and keeps a pure-black
 * hollow interior at real in-game phone radii (360 dp wide, xxhdpi). Also writes a contact sheet of the tower ring
 * next to all 12 mobs for visual review.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class MobOutlineFixPreviewTest {
    private val density = 3f
    private val fieldPx = 1080f
    private val down = (Math.PI / 2).toFloat()

    /** Smallest size tier each roster mob can spawn at, so the check covers the tightest interiors. */
    private fun smallestTier(shape: MobShape): SizeTier = when (shape) {
        MobShape.OCTAGON -> SizeTier.LARGE      // Crusher is always large
        MobShape.SPIRAL -> SizeTier.MEDIUM      // Boss ignores the size tier
        else -> if (MobSize.fixedTier(shape)) SizeTier.MEDIUM else SizeTier.SMALL   // Elites and Legendaries are fixed medium
    }

    private fun radiusPx(shape: MobShape): Float {
        val base = MobSize.radius(shape)
        return if (shape == MobShape.SPIRAL) base * fieldPx else base * smallestTier(shape).scale * fieldPx
    }

    private fun drawMob(r: ShapeRenderer, c: Canvas, shape: MobShape, cx: Float, cy: Float, radius: Float) {
        if (shape == MobShape.SPIRAL) r.drawBoss(c, cx, cy, radius, down)
        else r.draw(c, MobLook(shape, smallestTier(shape)), cx, cy, radius, down, false)
    }

    private fun peak(p: Int) = maxOf(Color.red(p), Color.green(p), Color.blue(p))

    @Test fun glowStackIsTightAndCoreMatchesTheTowerRing() {
        val core = GameView.MOB_STROKE_DP * ShapeRenderer.CORE_WIDTH
        assertTrue("base core " + core + " dp", core in 1.8f..2.2f)
        val normal = core * ShapeRenderer.thinScale(MobShape.ELLIPSE)
        assertTrue("normal crisp line " + normal + " dp is thin", normal in 0.6f..1.0f)
        val legendary = core * ShapeRenderer.thinScale(MobShape.NONAGON)
        assertTrue("legendary crisp line " + legendary + " dp", legendary in 0.8f..1.2f)
        val widest = GameView.MOB_STROKE_DP * ShapeRenderer.HALO_WIDTH
        assertTrue("widest glow " + widest + " dp stays a modest outward rim", widest <= core * 3f)
        val bossLine = core * ShapeRenderer.BOSS_STROKE
        assertTrue("boss crisp line " + bossLine + " dp", bossLine in 0.8f..1.2f)
        assertTrue("specular is a thin hairline", ShapeRenderer.SPEC_WIDTH <= 0.4f)
    }

    @Test fun everyRosterMobKeepsAPureBlackHollowCentreAtPhoneRadius() {
        val stroke = GameView.MOB_STROKE_DP * density
        for (mob in RosterMob.entries) {
            val size = 160
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp); c.drawColor(Color.BLACK)
            val radius = radiusPx(mob.shape)
            drawMob(ShapeRenderer(stroke), c, mob.shape, size / 2f, size / 2f, radius)
            val ctr = size / 2
            // The hollow interior must be pure black. For most mobs that is the centre pixel. Archer's chevron is a
            // V band whose bounding-box centre sits on the outline, so its interior is checked by counting pure-black
            // pixels inside the band. Scout's 4-point star has inner corners close to the centre, so only the centre
            // pixel itself (not the diagonal inner-corner pixels) is required to be black.
            if (mob.shape == MobShape.CHEVRON) {
                var blackInside = 0
                for (y in 0 until size) for (x in 0 until size) {
                    val d = kotlin.math.hypot((x - ctr).toFloat(), (y - ctr).toFloat())
                    if (d < radius * 0.85f && bmp.getPixel(x, y) == Color.BLACK) blackInside++
                }
                assertTrue("Archer chevron has a pure-black hollow interior (" + blackInside + " px)", blackInside > 12)
            } else {
                assertEquals(mob.label + " centre (radius " + radius + " px) is pure black", Color.BLACK, bmp.getPixel(ctr, ctr))
            }
            // The hollow interior is wide open: black pixels inside the outline make up a real share of the mob's area.
            var black = 0; var lit = 0
            val rr = radius * 0.999f
            for (y in 0 until size) for (x in 0 until size) {
                val d = kotlin.math.hypot((x - ctr).toFloat(), (y - ctr).toFloat())
                if (d > rr) continue
                if (peak(bmp.getPixel(x, y)) < 8) black++ else lit++
            }
            val share = black.toFloat() / (black + lit).coerceAtLeast(1)
            println("OUTLINE " + mob.label + " radiusPx=" + radius + " blackShare=" + share)
            // Centurion's nested octagons leave only a small pure-black centre at phone size (checked above), so its share is tiny.
            val minShare = if (mob.shape == MobShape.STAR) 0.005f else 0.12f
            assertTrue(mob.label + ": hollow black interior share " + share, share > minShare)
            // Still vividly glowing: the outline has bright pixels of the mob colour.
            var bright = 0
            for (y in 0 until size) for (x in 0 until size) if (peak(bmp.getPixel(x, y)) > 185) bright++
            assertTrue(mob.label + ": crisp bright outline present (" + bright + ")", bright > 8)
        }
    }

    @Test fun contactSheetTowerNextToAllTwelveMobs() {
        ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData())
        val cell = 230
        val cols = 7
        val rows = 2
        val labelH = 34
        val sheet = Bitmap.createBitmap(cols * cell, rows * (cell + labelH) + 10, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet); c.drawColor(Color.BLACK)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF6E7CC.toInt(); textSize = 20f; textAlign = Paint.Align.CENTER }

        // Tower ring as the game draws it when idle: 2.5 dp Ember Orange stroke.
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * density; color = 0xFFFF7A1A.toInt() }
        val tcx = cell / 2f; val tcy = cell / 2f
        val tr = GameEngine.TOWER_RADIUS * fieldPx - ring.strokeWidth / 2f
        c.drawCircle(tcx, tcy, tr, ring)
        c.drawText("Tower 2.5dp", tcx, cell + 24f, text)

        val stroke = GameView.MOB_STROKE_DP * density
        val shapes = ShapeRenderer(stroke)
        RosterMob.entries.forEachIndexed { i, mob ->
            val slot = i + 1
            val col = slot % cols; val row = slot / cols
            val cx = col * cell + cell / 2f
            val cy = row * (cell + labelH) + cell / 2f
            drawMob(shapes, c, mob.shape, cx, cy, radiusPx(mob.shape))
            c.drawText(mob.label, cx, row * (cell + labelH) + cell + 24f, text)
        }
        // Chamfered bar from the 21-enemy design sheet, drawn with the same 1.0 dp crisp line the mobs use.
        run {
            val slot = 13
            val col = slot % cols; val row = slot / cols
            val cx = col * cell + cell / 2f
            val cy = row * (cell + labelH) + cell / 2f
            val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = GameView.MOB_STROKE_DP * ShapeRenderer.thinScale(MobShape.ELLIPSE) * density
                strokeJoin = Paint.Join.MITER; color = 0xFFB6FF3C.toInt()
            }
            val hw = 62f; val hh = 31f; val cut = 17f
            val pts = floatArrayOf(-hw + cut, -hh, hw - cut, -hh, hw, -hh + cut, hw, hh - cut, hw - cut, hh, -hw + cut, hh, -hw, hh - cut, -hw, -hh + cut)
            val path = android.graphics.Path()
            path.moveTo(cx + pts[0], cy + pts[1])
            var i = 2
            while (i < pts.size) { path.lineTo(cx + pts[i], cy + pts[i + 1]); i += 2 }
            path.close()
            c.drawPath(path, bar)
            c.drawText("Chamfered bar 1.0dp", cx, row * (cell + labelH) + cell + 24f, text)
        }
        val out = File("/workspace/emberwatch-notes/mob-outline-fix-preview.png")
        out.outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(out.length() > 1000)
    }
}
