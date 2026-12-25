package com.toasteralley.emberwatch.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.CinderRune
import com.toasteralley.emberwatch.core.CinderRunes
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.core.RuneRarity

/**
 * Cinder Runes loadout screen (hub): Gem draws, the 32-rune collection, loadout slots, presets and Runic Tempering.
 * Tapping or long-pressing a rune shows its compact one-line effect for its current rank.
 * Runes are forged cards (rarity border, banner, sigil, rank stars, copy bar); Gem draws open the full-screen Rune Reveal.
 * Palette: pure black backdrop, Burnished Gold rims and labels (hub), Ember Orange rank pips, Warm Cream text.
 */
class CinderRunesActivity : AppCompatActivity() {
    private val app get() = EmberwatchApp.instance
    private val save get() = app.save
    private lateinit var content: LinearLayout
    private var selected: CinderRune? = null
    private lateinit var reveal: RuneRevealOverlay

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(BLACK)
            setPadding(dp(14), dp(8), dp(14), dp(8)); tag = "cinderRunesRoot"
        }
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(24)) }
        screen.addView(ScrollView(this).apply { addView(content); isVerticalScrollBarEnabled = false },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val root = FrameLayout(this).apply { setBackgroundColor(BLACK) }
        root.addView(screen, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        reveal = RuneRevealOverlay(this, onClosed = { build() }, onDrawAgain = { n -> draw(n) })
        root.addView(reveal, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)
        edgeToEdge(screen)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (reveal.onBack()) return
                isEnabled = false; onBackPressedDispatcher.onBackPressed(); isEnabled = true
            }
        })
    }

    override fun onResume() { super.onResume(); build() }
    override fun onPause() { super.onPause(); app.persist() }

    private fun gold(light: Boolean = false) = if (light) HubTileStyle.GOLD_RIM_LIGHT else HubTileStyle.GOLD_RIM_MID

    private fun box(stroke: Int, fill: Int = BLACK, radius: Float = 8f) = GradientDrawable().apply {
        setColor(fill); setStroke(dp(1).coerceAtLeast(1), stroke); cornerRadius = dp(radius.toInt()).toFloat()
    }

    private fun button(text: String, tag: String, enabled: Boolean = true, onClick: () -> Unit) = label(text, 13f, if (enabled) gold(true) else HubTileStyle.GOLD_RIM_DARK, bold = true).apply {
        this.tag = tag
        gravity = Gravity.CENTER
        background = box(if (enabled) gold() else HubTileStyle.GOLD_RIM_DARK, HubTileStyle.GOLD_FILL_BOTTOM)
        setPadding(dp(8), dp(9), dp(8), dp(9))
        isEnabled = enabled
        setOnClickListener { onClick(); app.persist(); build() }
    }

    private fun rowLp(weight: Float = 1f) = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight).apply {
        leftMargin = dp(3); rightMargin = dp(3); topMargin = dp(6)
    }

    private fun build() {
        content.removeAllViews()
        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(button("‹ Back", "runesBack") { finish() })
            addView(label("  CINDER RUNES", 22f, gold(true), bold = true).apply {
                gravity = Gravity.CENTER_VERTICAL; letterSpacing = 0.08f
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        content.addView(label("Gems " + "%,d".format(save.gems), 13f, gold()).apply { setPadding(0, dp(6), 0, 0); tag = "runesGems" })

        // Draws
        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(button("Draw · " + CinderRunes.DRAW_COST + " Gems", "runeDraw1", save.gems >= CinderRunes.DRAW_COST) { draw(1) }, rowLp())
            addView(button("Draw ×10 · " + CinderRunes.DRAW10_COST + " Gems", "runeDraw10", save.gems >= CinderRunes.DRAW10_COST) { draw(10) }, rowLp())
        })

        // Loadout
        val slots = CinderRunes.slotsUnlocked(save)
        val eq = CinderRunes.equipped(save)
        content.addView(section("LOADOUT · " + eq.size + "/" + slots + " slots"))
        val slotGrid = GridLayout(this).apply { columnCount = 4 }
        for (i in 0 until slots) {
            val r = eq.getOrNull(i)
            slotGrid.addView(tile(r, "runeSlot" + i, if (r != null) "Slot " + (i + 1) + ": " + r.runeName else "Empty slot " + (i + 1)), gridLp())
        }
        content.addView(slotGrid)
        if (slots < CinderRunes.MAX_SLOTS) {
            val cost = CinderRunes.slotCost(slots)
            content.addView(button("Unlock slot " + (slots + 1) + " · " + cost + " Gems", "runeBuySlot", save.gems >= cost) { CinderRunes.buySlot(save) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        }

        // Presets
        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            for (i in 0 until CinderRunes.PRESET_COUNT) {
                addView(button("Preset " + (i + 1), "runePreset" + i) { CinderRunes.applyPreset(save, i) }, rowLp())
                addView(button("Save " + (i + 1), "runePresetSave" + i) { CinderRunes.savePreset(save, i) }, rowLp())
            }
        })

        // One-line live description of the selected rune
        val sel = selected
        content.addView(label(
            if (sel == null) "Tap or hold a rune to see its effect." else sel.runeName + " · " + CinderRunes.describe(save, sel),
            14f, Palette.TEXT,
        ).apply {
            tag = "runeTooltip"; gravity = Gravity.CENTER; maxLines = 2
            background = box(gold(), BLACK); setPadding(dp(8), dp(8), dp(8), dp(8))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        if (sel != null) {
            val owned = CinderRunes.copies(save, sel) > 0
            val equipped = CinderRunes.isEquipped(save, sel)
            content.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(button(if (equipped) "Unequip" else "Equip", "runeEquipToggle", owned && (equipped || eq.size < slots)) {
                    CinderRunes.toggleEquip(save, sel)
                }, rowLp())
                val maxed = CinderRunes.isMaxed(save, sel)
                val tempered = CinderRunes.isTempered(save, sel)
                val temperText = when {
                    tempered -> "Tempered"
                    maxed -> "Runic Tempering · " + CinderRunes.TEMPER_COST + " Gems"
                    else -> "Runic Tempering at Rank 7"
                }
                addView(button(temperText, "runeTemper", CinderRunes.canTemper(save, sel) && save.gems >= CinderRunes.TEMPER_COST) {
                    CinderRunes.temper(save, sel)
                }, rowLp(1.6f))
            })
        }

        // Collection by rarity
        for (rarity in RuneRarity.entries) {
            content.addView(section(rarity.label.uppercase() + " RUNES"))
            val grid = GridLayout(this).apply { columnCount = 4 }
            for (r in CinderRune.entries.filter { it.rarity == rarity }) {
                grid.addView(tile(r, "rune:" + r.id, r.runeName), gridLp())
            }
            content.addView(grid)
        }
    }

    private fun section(text: String) = label(text, 12f, gold(), bold = true).apply {
        letterSpacing = 0.1f; setPadding(0, dp(14), 0, dp(4))
    }

    private fun gridLp() = GridLayout.LayoutParams().apply {
        width = 0; height = ViewGroup.LayoutParams.WRAP_CONTENT
        columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
        setMargins(dp(3), dp(3), dp(3), dp(3))
    }

    /** Forged card / tile for a loadout slot or a collection rune; tap or hold shows the one-line effect. */
    private fun tile(r: CinderRune?, tag: String, desc: String): View {
        if (r == null) {
            return RuneCardView(this).apply {
                this.tag = tag; contentDescription = desc
                bind(null)
            }
        }
        val copies = CinderRunes.copies(save, r)
        val rank = CinderRunes.rank(save, r)
        val equipped = CinderRunes.isEquipped(save, r)
        return RuneCardView(this).apply {
            this.tag = tag; contentDescription = desc
            bind(r, rank, copies, owned = copies > 0, equipped = equipped, selected = r == this@CinderRunesActivity.selected, tempered = CinderRunes.isTempered(save, r))
            setOnClickListener { this@CinderRunesActivity.selected = r; build() }
            setOnLongClickListener { this@CinderRunesActivity.selected = r; build(); true }
        }
    }

    private fun draw(count: Int) {
        val before = CinderRune.entries.associate { it.id to CinderRunes.copies(save, it) }
        when (val res = CinderRunes.draw(save, count)) {
            is CinderRunes.DrawResult.Ok -> {
                selected = res.drawn.lastOrNull() ?: selected
                app.persist()
                build()
                reveal.show(RuneRevealSession.classify(before, res.drawn), count)
            }
            is CinderRunes.DrawResult.Blocked -> Toast.makeText(this, res.reason, Toast.LENGTH_SHORT).show()
        }
    }

    companion object { const val BLACK = Color.BLACK }
}
