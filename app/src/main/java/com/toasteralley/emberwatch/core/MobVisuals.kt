package com.toasteralley.emberwatch.core

/**
 * Mob visual vocabulary. Every mob is a hollow, razor-sharp, glowing neon geometric outline in its own vivid
 * colour ([MobPalette]): a mitred closed polygon from [MobOutlines] with a two-pass coloured glow behind it
 * and a bright specular hairline down its centre, never filled. Every mob faces the tower (see
 * [ShapeRenderer]), so a wave reads as one disciplined formation; only the size tier varies.
 *
 * Each constant is one of the 20 mob slots. The constant name is the stable save / stats key (stats
 * arrays are indexed by ordinal), so it never changes; the geometry and the player-facing name come
 * from [label] and [MobOutlines]. Shapes get more complex with rank: minimal chamfered and faceted bars
 * for common mobs, regular polygons for mid, angular tactical shapes (chevrons, darts, stars, crosses) for
 * dangerous, nested concentric polygons for boss-level, a double-outline octagon for the rare elite, and a
 * hollow regular octagon outline centrepiece for the boss.
 *
 * Deliberately excluded (they resemble another game): circle, square, diamond and triangle. Nothing
 * organic (hearts, crescents, shields, pills) either: every outline is a straight-edged symmetrical polygon.
 */
enum class MobShape(val tier: MobTier, val label: String) {
    // common
    ELLIPSE(MobTier.COMMON, "Trooper"),
    ROUNDED_RECT(MobTier.COMMON, "Trapezoid"),
    PARALLELOGRAM(MobTier.COMMON, "Parallelogram"),
    // mid
    PENTAGON(MobTier.MID, "Pentagon"),
    HEXAGON(MobTier.MID, "Hexagon"),
    TRAPEZOID(MobTier.MID, "Suppressor"),
    RING(MobTier.MID, "Detonator"),
    // dangerous
    HEPTAGON(MobTier.DANGEROUS, "Scout"),
    OCTAGON(MobTier.DANGEROUS, "Crusher"),
    CHEVRON(MobTier.DANGEROUS, "Archer"),
    ARROWHEAD(MobTier.DANGEROUS, "Cleric"),
    CROSS(MobTier.DANGEROUS, "Chamfered cross"),
    // boss-level (regular mobs that hit like mini-bosses)
    NONAGON(MobTier.BOSS_LEVEL, "Shatterer"),
    DECAGON(MobTier.BOSS_LEVEL, "Sovereign Warlord"),
    STAR(MobTier.BOSS_LEVEL, "Centurion"),
    CLOVER(MobTier.BOSS_LEVEL, "Nested pentagons"),
    HEART(MobTier.BOSS_LEVEL, "Nested hexagons"),
    // endgame
    YIN_YANG(MobTier.ENDGAME, "Double octagon"),     // rare endgame elite
    SPIRAL(MobTier.ENDGAME, "Boss"),         // reserved for the Boss (1.3.45: hollow regular octagon)
    CRESCENT(MobTier.MID, "Sniper"),      // ordinal ids are stable for saves: new shapes go after this one
    HOLLOW_EYE(MobTier.ENDGAME, "Hollow Eye");       // Dec 22, 2026: hovers at range and fires a charged beam; never in the normal pool

    companion object {
        /** Words no mob label may contain: the basic shapes that resemble another game. */
        val FORBIDDEN_WORDS = listOf("circle", "square", "triangle", "diamond")
        /** Shapes regular (non-boss) waves may spawn. */
        val SPAWNABLE: List<MobShape> = entries.filter { it != SPIRAL && it != HOLLOW_EYE }
        fun ofTier(t: MobTier) = SPAWNABLE.filter { it.tier == t }
        /** Rank order: common, mid, dangerous, boss-level, elite, then the boss. */
        val RANKED: List<MobShape> =
            ofTier(MobTier.COMMON) + ofTier(MobTier.MID) + ofTier(MobTier.DANGEROUS) +
                ofTier(MobTier.BOSS_LEVEL) + ofTier(MobTier.ENDGAME) + HOLLOW_EYE + SPIRAL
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

}

/**
 * One vivid, fully saturated neon colour per mob shape (all 20 slots), so every shape reads as its own mob on the pure
 * black battlefield. Hues are grouped by rank so a wave also reads by danger: common = lime to spring green, mid = cyan to
 * indigo, dangerous = yellow to orange, boss-level = violet to hot pink, the rare elite = aqua-mint, the boss = crimson red.
 * Every colour is a full-brightness HSV (value 1, saturation at least 0.85), never muted, pastel or chalky.
 */
object MobPalette {
    /** Hue in degrees for each rank in [MobShape.RANKED] (common, mid, dangerous, boss-level, elite, boss). */
    private val HUES = intArrayOf(
        80, 105, 130,                    // common
        185, 203, 221, 239, 257,         // mid
        66, 54, 42, 30, 18,              // dangerous
        275, 291, 307, 323, 339,         // boss-level
        160,                             // elite
        145,                             // Hollow Eye (yellow-green, clear of the other hues)
        2,                               // boss
    )

    /** Neon colour of each shape, indexed by [MobShape.ordinal]. */
    val COLORS: IntArray = IntArray(MobShape.entries.size).also { out ->
        MobShape.RANKED.forEachIndexed { rank, s -> out[s.ordinal] = neon(HUES[rank]) }
    }

    /**
     * Locked roster colours (Dec 26, 2026): Trooper yellow, Cleric green, Sniper crimson; every other roster mob keeps
     * its own vivid neon hue, and all twelve are distinct.
     */
    private val ROSTER_COLORS: Map<MobShape, Int> = mapOf(
        MobShape.ELLIPSE to 0xFFFFEE00.toInt(),    // Trooper: yellow
        MobShape.HEPTAGON to 0xFFAAFF00.toInt(),    // Scout: lime
        MobShape.OCTAGON to 0xFFDDFF00.toInt(),    // Crusher: yellow-lime
        MobShape.CHEVRON to 0xFF006AFF.toInt(),    // Archer: azure
        MobShape.ARROWHEAD to 0xFF08FF00.toInt(),  // Cleric: green
        MobShape.SPIRAL to 0xFFFF0D00.toInt(),     // Boss: red
        MobShape.CRESCENT to 0xFFFF0026.toInt(),   // Sniper: crimson
        MobShape.TRAPEZOID to 0xFF77FF00.toInt(),  // Suppressor: spring green
        MobShape.RING to 0xFFFF9D00.toInt(),       // Detonator: vivid amber
        MobShape.NONAGON to 0xFF2453FF.toInt(),    // Shatterer: vivid blue
        MobShape.DECAGON to 0xFF00FFE1.toInt(),    // Sovereign Warlord: vivid teal
        MobShape.STAR to 0xFFBF00FF.toInt(),       // Centurion: vivid violet
    )

    init {
        for ((shape, c) in ROSTER_COLORS) COLORS[shape.ordinal] = c
    }

    fun of(shape: MobShape): Int = COLORS[shape.ordinal]

    /** Bright, near-white tint of [color] used for the specular hairline down the middle of the outline. */
    fun specular(color: Int): Int = mix(color, 0xFFFFFFFF.toInt(), 0.78f)

    fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int) = (((a shr shift) and 0xFF) * (1 - t) + ((b shr shift) and 0xFF) * t).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** Full-value HSV colour; deep blues are eased slightly toward white so they stay luminous on black. */
    private fun neon(hue: Int): Int {
        val s = if (hue in 225..265) 0.86f else 1f
        val h = hue / 60f; val i = h.toInt() % 6; val f = h - h.toInt()
        val p = 1 - s; val q = 1 - s * f; val t = 1 - s * (1 - f)
        val (r, g, b) = when (i) { 0 -> Triple(1f, t, p); 1 -> Triple(q, 1f, p); 2 -> Triple(p, 1f, t); 3 -> Triple(p, q, 1f); 4 -> Triple(t, p, 1f); else -> Triple(1f, p, q) }
        return (0xFF shl 24) or ((r * 255 + 0.5f).toInt() shl 16) or ((g * 255 + 0.5f).toInt() shl 8) or (b * 255 + 0.5f).toInt()
    }
}

/**
 * Compact visual identity: the shape plus a size tier. Fill, line style and spin are not per mob: every mob is a
 * hollow outline in its shape's [MobPalette] colour that faces the tower.
 */
data class MobLook(
    val shape: MobShape,
    val size: SizeTier = SizeTier.MEDIUM,
) {
    companion object {
        fun random(shape: MobShape, rng: kotlin.random.Random): MobLook {
            // The old colour / style / spin / pulse / inner-shape rolls are still drawn and discarded so every
            // seeded run keeps the exact same random sequence (spawn positions, waves) as before.
            rng.nextInt(20); rng.nextInt(5)
            val size = SizeTier.entries[rng.nextInt(SizeTier.entries.size)]
            if (rng.nextFloat() < 0.4f) rng.nextFloat()
            rng.nextFloat()
            if (rng.nextFloat() < 0.2f) rng.nextInt(MobShape.entries.size)
            return MobLook(shape = shape, size = size)
        }
    }
}
