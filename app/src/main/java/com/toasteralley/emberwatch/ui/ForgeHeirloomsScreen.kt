package com.toasteralley.emberwatch.ui

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.toasteralley.emberwatch.core.ForgeHeirloom
import com.toasteralley.emberwatch.core.ForgeHeirlooms
import com.toasteralley.emberwatch.core.HeirloomRarity
import com.toasteralley.emberwatch.core.Palette

/**
 * Full-screen Forge Heirlooms gallery opened from the Main Menu stage card ("Forge Heirlooms ›").
 * Pure black backdrop, Burnished Gold headings and rims, Ember Orange accents, Warm Cream text.
 * Every unlocked heirloom is permanently active; tapping a tile opens its detail sheet.
 */
class ForgeHeirloomsScreen(
    private val activity: MainMenuActivity,
    private val onClosed: () -> Unit = {},
) : FrameLayout(activity) {

    enum class StatusFilter(val label: String) { ALL("All"), UNLOCKED("Unlocked"), LOCKED("Locked") }

    private val black = 0xFF000000.toInt()
    private val gold = Palette.GOLD
    private val goldDim = HubTileStyle.GOLD_RIM_DARK
    private val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val detail = FrameLayout(activity).apply {
        tag = "heirloomsDetail"
        visibility = View.GONE
        setBackgroundColor(0xCC000000.toInt())
        isClickable = true
        setOnClickListener { closeDetail() }
    }
    var statusFilter: StatusFilter = StatusFilter.ALL; private set
    /** null = every rarity. */
    var rarityFilter: HeirloomRarity? = null; private set
    var inspectedId: String? = null; private set

    val isOpen get() = visibility == View.VISIBLE
    val isDetailOpen get() = detail.visibility == View.VISIBLE

    init {
        tag = "forgeHeirloomsScreen"
        visibility = View.GONE
        setBackgroundColor(black)
        isClickable = true
        isFocusable = true
        val chrome = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(black)
        }
        chrome.addView(LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(activity.dp(16), activity.dp(8), activity.dp(8), activity.dp(8))
            addView(activity.label("FORGE HEIRLOOMS", 20f, gold, bold = true).apply {
                tag = "heirloomsTitle"
                typeface = Fonts.ui(bold = true)
                letterSpacing = 0.06f
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(activity.label("✕", 22f, Palette.TEXT).apply {
                tag = "heirloomsClose"
                contentDescription = "Close Forge Heirlooms"
                gravity = Gravity.CENTER
                minWidth = activity.dp(48); minHeight = activity.dp(48)
                setOnClickListener { close() }
            })
        })
        chrome.addView(ScrollView(activity).apply {
            isVerticalScrollBarEnabled = true
            tag = "heirloomsScroll"
            addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        addView(chrome, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        addView(detail, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    fun applyEdgeInsets(left: Int, top: Int, right: Int, bottom: Int) {
        setPadding(left, top, right, bottom)
    }

    fun open() {
        val save = activity.saveForUi
        if (ForgeHeirlooms.evaluate(save).isNotEmpty()) activity.persistUi()
        rebuild()
        visibility = View.VISIBLE
        bringToFront()
    }

    fun close() {
        if (!isOpen) return
        closeDetail()
        visibility = View.GONE
        onClosed()
    }

    /** Back button: closes the detail sheet first, then the gallery. */
    fun onBack() {
        if (isDetailOpen) closeDetail() else close()
    }

    fun setStatusFilter(f: StatusFilter) { statusFilter = f; rebuild() }
    fun setRarityFilter(r: HeirloomRarity?) { rarityFilter = r; rebuild() }

    private fun rarityColor(r: HeirloomRarity): Int = when (r) {
        HeirloomRarity.IRON -> Palette.LINE
        HeirloomRarity.GILDED -> gold
        HeirloomRarity.VOLCANIC -> Palette.EMBER
        HeirloomRarity.MYTHIC -> HubTileStyle.GOLD_RIM_LIGHT
    }

    private fun section(title: String) = activity.label(title.uppercase(), 12f, gold, bold = true).apply {
        typeface = Fonts.ui(bold = true)
        letterSpacing = 0.1f
        setPadding(0, activity.dp(14), 0, activity.dp(8))
    }

    private fun chip(text: String, selected: Boolean, tag: String, onClick: () -> Unit): TextView =
        activity.label(text, 12f, if (selected) black else Palette.TEXT, bold = true).apply {
            this.tag = tag
            gravity = Gravity.CENTER
            setPadding(activity.dp(12), activity.dp(6), activity.dp(12), activity.dp(6))
            background = if (selected) roundedBg(gold, gold, activity.dp(10).toFloat())
            else roundedBg(black, goldDim, activity.dp(10).toFloat())
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun chipRow(chips: List<View>) = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        for (c in chips) addView(c, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            rightMargin = activity.dp(6)
        })
        setPadding(0, 0, 0, activity.dp(6))
    }

    fun rebuild() {
        val save = activity.saveForUi
        list.removeAllViews()
        list.setPadding(activity.dp(16), activity.dp(4), activity.dp(16), activity.dp(24))

        // Summary of every active passive bonus.
        val unlocked = ForgeHeirlooms.unlockedCount(save)
        val summary = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            tag = "heirloomsSummary"
            background = TileKit.drawable(activity.resources.displayMetrics.density, TileTone.GOLD, cutDp = 10f)
            setPadding(activity.dp(14), activity.dp(12), activity.dp(14), activity.dp(12))
        }
        summary.addView(activity.label("Unlocked $unlocked / ${ForgeHeirlooms.CATALOG.size}", 15f, gold, bold = true).apply {
            tag = "heirloomsCount"
        })
        summary.addView(activity.label("Every unlocked heirloom is always active. Bonuses on the same stat stack.", 12f, Palette.TEXT_SOFT).apply {
            setPadding(0, activity.dp(2), 0, activity.dp(6))
        })
        val lines = ForgeHeirlooms.summaryLines(save)
        if (lines.isEmpty()) {
            summary.addView(activity.label("No active bonuses yet. Clear milestones to forge your first heirloom.", 13f, Palette.TEXT_DIM).apply {
                tag = "heirloomsSummaryEmpty"
            })
        } else {
            lines.forEachIndexed { i, line ->
                summary.addView(activity.label(line, 14f, Palette.TEXT, bold = true).apply { tag = "heirloomsSummary:$i" })
            }
        }
        list.addView(summary, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        list.addView(section("Filter"))
        list.addView(chipRow(StatusFilter.entries.map { f ->
            chip(f.label, statusFilter == f, "heirloomsFilter:${f.name}") { setStatusFilter(f) }
        }))
        list.addView(android.widget.HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            addView(chipRow(listOf(chip("All tiers", rarityFilter == null, "heirloomsRarity:ALL") { setRarityFilter(null) }) +
                HeirloomRarity.entries.map { r ->
                    chip(r.label, rarityFilter == r, "heirloomsRarity:${r.name}") { setRarityFilter(r) }
                }))
        })

        val shown = ForgeHeirlooms.CATALOG.filter { h ->
            (rarityFilter == null || h.rarity == rarityFilter) && when (statusFilter) {
                StatusFilter.ALL -> true
                StatusFilter.UNLOCKED -> ForgeHeirlooms.isUnlocked(save, h)
                StatusFilter.LOCKED -> !ForgeHeirlooms.isUnlocked(save, h)
            }
        }
        for (rarity in HeirloomRarity.entries) {
            val group = shown.filter { it.rarity == rarity }
            if (group.isEmpty()) continue
            list.addView(section("${rarity.label}  ·  ${group.count { ForgeHeirlooms.isUnlocked(save, it) }} / ${group.size}"))
            var i = 0
            while (i < group.size) {
                val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                for (k in 0 until 2) {
                    val h = group.getOrNull(i + k)
                    val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                        if (k == 0) rightMargin = activity.dp(4) else leftMargin = activity.dp(4)
                        bottomMargin = activity.dp(8)
                    }
                    if (h != null) row.addView(tile(h), lp)
                    else row.addView(View(activity), lp)
                }
                list.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                i += 2
            }
        }
        if (shown.isEmpty()) {
            list.addView(activity.label("No heirlooms match this filter.", 13f, Palette.TEXT_DIM).apply {
                tag = "heirloomsEmpty"; setPadding(0, activity.dp(12), 0, 0)
            })
        }
    }

    private fun tile(h: ForgeHeirloom): View {
        val save = activity.saveForUi
        val unlocked = ForgeHeirlooms.isUnlocked(save, h)
        val tile = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            tag = "heirloom:${h.id}"
            background = if (unlocked) TileKit.drawable(activity.resources.displayMetrics.density, TileTone.GOLD, cutDp = 9f)
            else roundedBg(black, Palette.LINE_SOFT, activity.dp(10).toFloat())
            setPadding(activity.dp(12), activity.dp(10), activity.dp(12), activity.dp(10))
            alpha = if (unlocked) 1f else 0.7f
            isClickable = true
            contentDescription = "${h.name}, ${h.statLabel}, ${if (unlocked) "unlocked" else "locked"}"
            setOnClickListener { inspect(h.id) }
        }
        tile.addView(activity.label(h.rarity.label.uppercase(), 10f, rarityColor(h.rarity), bold = true).apply { letterSpacing = 0.12f })
        tile.addView(activity.label(h.name, 15f, if (unlocked) Palette.TEXT else Palette.TEXT_SOFT, bold = true).apply {
            setPadding(0, activity.dp(2), 0, 0)
        })
        tile.addView(activity.label(h.statLabel, 13f, if (unlocked) Palette.EMBER else Palette.TEXT_DIM, bold = true).apply {
            tag = "heirloom:${h.id}:stat"; setPadding(0, activity.dp(2), 0, 0)
        })
        tile.addView(activity.label(if (unlocked) "Unlocked · Active" else h.requirement, 11f, if (unlocked) gold else Palette.TEXT_DIM).apply {
            tag = "heirloom:${h.id}:state"; setPadding(0, activity.dp(4), 0, 0)
        })
        if (!unlocked) {
            tile.addView(activity.label(ForgeHeirlooms.progressText(save, h), 11f, Palette.TEXT_DIM).apply {
                tag = "heirloom:${h.id}:progress"
            })
            tile.addView(progressBar(ForgeHeirlooms.progressFraction(save, h)), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(4)).apply {
                topMargin = activity.dp(4)
            })
        }
        return tile
    }

    private fun progressBar(fraction: Double): View = FrameLayout(activity).apply {
        background = roundedBg(0xFF1A140C.toInt(), 0xFF1A140C.toInt(), activity.dp(2).toFloat(), strokePx = 0)
        addView(View(activity).apply { setBackgroundColor(Palette.EMBER) },
            LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT))
        // Width is set once laid out, as a share of the track.
        val fill = getChildAt(0)
        post {
            fill.layoutParams = (fill.layoutParams as LayoutParams).apply { width = (width * fraction.coerceIn(0.0, 1.0)).toInt() }
            fill.requestLayout()
        }
    }

    fun inspect(id: String) {
        val h = ForgeHeirlooms.byId(id) ?: return
        val save = activity.saveForUi
        val unlocked = ForgeHeirlooms.isUnlocked(save, h)
        inspectedId = id
        detail.removeAllViews()
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            tag = "heirloomsDetailCard"
            background = TileKit.drawable(activity.resources.displayMetrics.density, TileTone.GOLD, cutDp = 12f)
            setPadding(activity.dp(18), activity.dp(16), activity.dp(18), activity.dp(16))
            isClickable = true
        }
        card.addView(activity.label("${h.rarity.label.uppercase()} HEIRLOOM", 11f, rarityColor(h.rarity), bold = true).apply { letterSpacing = 0.12f })
        card.addView(activity.label(h.name, 20f, gold, bold = true).apply {
            tag = "heirloomsDetailName"; typeface = Fonts.ui(bold = true); setPadding(0, activity.dp(2), 0, 0)
        })
        card.addView(activity.label(h.statLabel, 16f, Palette.EMBER, bold = true).apply {
            tag = "heirloomsDetailStat"; setPadding(0, activity.dp(6), 0, 0)
        })
        card.addView(activity.label(
            if (unlocked) "Unlocked and permanently active." else "Locked",
            13f, if (unlocked) Palette.TEXT else Palette.TEXT_DIM, bold = true,
        ).apply { tag = "heirloomsDetailState"; setPadding(0, activity.dp(8), 0, 0) })
        card.addView(activity.label("Unlock: ${h.requirement}", 13f, Palette.TEXT).apply {
            tag = "heirloomsDetailRequirement"; setPadding(0, activity.dp(4), 0, 0)
        })
        if (!unlocked) {
            card.addView(activity.label("Progress: ${ForgeHeirlooms.progressText(save, h)}", 13f, Palette.TEXT_SOFT).apply {
                tag = "heirloomsDetailProgress"; setPadding(0, activity.dp(2), 0, 0)
            })
        }
        card.addView(activity.label(
            "Stacks with every other unlocked heirloom on ${h.stat.label}.", 12f, Palette.TEXT_DIM,
        ).apply { setPadding(0, activity.dp(6), 0, 0) })
        card.addView(activity.emberButton("Close", true) { closeDetail() }.apply {
            tag = "heirloomsDetailClose"
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = activity.dp(12); gravity = Gravity.END
        })
        detail.addView(card, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
            leftMargin = activity.dp(24); rightMargin = activity.dp(24)
        })
        detail.visibility = View.VISIBLE
        detail.bringToFront()
    }

    fun closeDetail() {
        detail.visibility = View.GONE
        inspectedId = null
    }
}
