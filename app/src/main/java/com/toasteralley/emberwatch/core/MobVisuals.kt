package com.toasteralley.emberwatch.core

/**
 * Mob visual vocabulary. Every mob is a hollow, light-gray outline: a stroked closed contour from
 * [MobOutlines], never filled. Extras (size tier and a slow spin) only change the canvas transform,
 * so the draw cost stays one or two drawPath calls per mob.
 *
 * Each constant is one of the 20 mob slots. The constant name is the stable save / stats key (stats
 * arrays are indexed by ordinal), so it never changes; the geometry and the player-facing name come
 * from [sheetNo] / [label], the numbered shape on the approved 50-shape reference sheet.
 * Shapes get more intricate with rank: plain rounded shapes for common mobs, polygons, shields and
 * arrows for dangerous ones, nested and starred outlines for boss-level mobs, the rarest elite a
 * ring around a square, and the boss an eight-point star.
 *
 * Deliberately excluded sheet shapes (they resemble another game): circle (1), square (4),
 * diamond (8) and the triangles (9, 10, 11).
 */
enum class MobShape(val tier: MobTier, val sheetNo: Int, val label: String) {
    // common
    ELLIPSE(MobTier.COMMON, 2, "Ellipse"),
    ROUNDED_RECT(MobTier.COMMON, 37, "Pill"),
    PARALLELOGRAM(MobTier.COMMON, 19, "Parallelogram"),
    // mid
    PENTAGON(MobTier.MID, 12, "Pentagon"),
    HEXAGON(MobTier.MID, 14, "Hexagon"),
    TRAPEZOID(MobTier.MID, 20, "Trapezoid"),
    RING(MobTier.MID, 39, "Double ring"),
    // dangerous
    HEPTAGON(MobTier.DANGEROUS, 15, "Heptagon"),
    OCTAGON(MobTier.DANGEROUS, 26, "Shield"),
    CHEVRON(MobTier.DANGEROUS, 25, "Chevron"),
    ARROWHEAD(MobTier.DANGEROUS, 23, "Dart"),
    CROSS(MobTier.DANGEROUS, 32, "Plus cross"),
    // boss-level (regular mobs that hit like mini-bosses)
    NONAGON(MobTier.BOSS_LEVEL, 17, "Nonagon"),
    DECAGON(MobTier.BOSS_LEVEL, 41, "Nested hexagons"),
    STAR(MobTier.BOSS_LEVEL, 28, "Five-point star"),
    CLOVER(MobTier.BOSS_LEVEL, 42, "Nested pentagons"),
    HEART(MobTier.BOSS_LEVEL, 44, "Heart"),
    // endgame
    YIN_YANG(MobTier.ENDGAME, 40, "Ring and square"),  // rare endgame elite
    SPIRAL(MobTier.ENDGAME, 31, "Eight-point star"),   // reserved for the Boss
    CRESCENT(MobTier.MID, 36, "Crescent");              // listed last to keep ordinal ids stable for saves

    companion object {
        /** Reference-sheet numbers no mob may use: circle, square, diamond, three triangles. */
        val FORBIDDEN_SHEET_NUMBERS = setOf(1, 4, 8, 9, 10, 11)
        /** Shapes regular (non-boss) waves may spawn. */
        val SPAWNABLE: List<MobShape> = entries.filter { it != SPIRAL }
        fun ofTier(t: MobTier) = SPAWNABLE.filter { it.tier == t }
        /** Sheet numbers by rank, simplest to most intricate: common, mid, dangerous, boss-level, elite, boss. */
        val RANKED: List<MobShape> =
            ofTier(MobTier.COMMON) + ofTier(MobTier.MID) + ofTier(MobTier.DANGEROUS) +
                ofTier(MobTier.BOSS_LEVEL) + ofTier(MobTier.ENDGAME) + SPIRAL
    }
}

enum class MobTier { COMMON, MID, DANGEROUS, BOSS_LEVEL, ENDGAME }

enum class SizeTier(val scale: Float) { SMALL(0.8f), MEDIUM(1f), LARGE(1.25f) }

object Palette {
    // Brand (1.3.34): neutral black base, Ember Orange accent, Warm Cream text. Values come from option 1
    // ("Ember Orange + Warm Cream") of the approved black + two-color sheet.
    const val BG = 0xFF070707.toInt()              // menus and run backdrop
    const val BG_TOP = 0xFF121212.toInt()          // top of the home gradient
    const val BG_PANEL = 0xFF121212.toInt()        // dark neutral surfaces (HUD, nav, stats cards)
    const val BORDER = 0xFF2C2C2C.toInt()          // neutral hairline on dark surfaces
    const val NAV_BAR = 0xFF0C0C0C.toInt()
    const val FIELD = 0xFF000000.toInt()           // battlefield
    const val EMBER = 0xFFFF7A1A.toInt()           // primary accent: titles, outlines, shots, health
    const val EMBER_FILL = 0xFF6B330B.toInt()      // solid dark ember (Battle button)
    const val TEXT = 0xFFF6E7CC.toInt()            // Warm Cream
    const val TEXT_DIM = 0xFF998F7E.toInt()
    const val TEXT_SOFT = 0xFFD8C9AC.toInt()       // secondary text on lit ember fills
    const val LINE = 0xFF877F70.toInt()            // tower ring, HUD button outlines, secondary labels
    const val LINE_SOFT = 0xFF5D584E.toInt()       // inactive outlines
    // Workshop / pop-up panels and the in-run upgrade bar: a tinted dark ember-brown
    const val WS_BG = 0xFF2F1B0C.toInt()
    const val WS_BG_TOP = 0xFF40230E.toInt()
    const val WS_CARD = 0xFF3A210F.toInt()
    const val WS_SCRIM = 0xD92F1B0C.toInt()        // see-through tint behind a pop-up card
    const val HUD_PANEL = 0xFF2D1B0D.toInt()       // in-run upgrade bar
    const val ROW_FILL = 0x59000000.toInt()        // translucent row card
    const val ROW_BORDER = 0xFF58412D.toInt()
    // Pressables: lit = affordable / pressable, active = selected chip or tab, dark = cannot afford
    const val LIT_FILL = 0x57FF7A1A.toInt()        // Ember Orange at 34%
    const val ACTIVE_FILL = 0x9EFF7A1A.toInt()     // Ember Orange at 62%
    const val DARK_FILL = 0x8C050505.toInt()       // near-black at 55%
    const val DARK_BORDER = 0xFF42413D.toInt()
    const val DARK_TEXT = 0xFF6F685C.toInt()
    const val SCRIM = 0xB3070707.toInt()
    // Ultimate Weapon accents (cheap primitives)
    const val GOLD = 0xFFE3C77A.toInt()
    const val LAVA = 0xFFE25A2A.toInt()
    const val LAVA_DEEP = 0xFF8B1E10.toInt()
    const val VOID = 0xFF050505.toInt()

    /** Every mob (boss included) is drawn in this one light gray (#C8CDD4). */
    const val MOB_GRAY = 0xFFC8CDD4.toInt()
}

/**
 * Compact visual identity: the shape plus a size tier and an optional slow spin. Colour, fill and
 * line style are no longer per mob: every mob is a hollow [Palette.MOB_GRAY] outline.
 */
data class MobLook(
    val shape: MobShape,
    val size: SizeTier = SizeTier.MEDIUM,
    val rotationSpeed: Float = 0f,  // rad/s, 0 = static
) {
    companion object {
        fun random(shape: MobShape, rng: kotlin.random.Random): MobLook {
            // The old colour / style / pulse / inner-shape rolls are still drawn and discarded so every
            // seeded run keeps the exact same random sequence (spawn positions, waves) as before.
            rng.nextInt(20); rng.nextInt(5)
            val size = SizeTier.entries[rng.nextInt(SizeTier.entries.size)]
            val spin = if (rng.nextFloat() < 0.4f) (rng.nextFloat() - 0.5f) * 3f else 0f
            rng.nextFloat()
            if (rng.nextFloat() < 0.2f) rng.nextInt(MobShape.entries.size)
            return MobLook(shape = shape, size = size, rotationSpeed = spin)
        }
    }
}
