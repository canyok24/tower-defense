package com.toasteralley.emberwatch.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.toasteralley.emberwatch.core.FestivalMission
import com.toasteralley.emberwatch.core.FestivalShopItem
import com.toasteralley.emberwatch.core.FestivalState
import com.toasteralley.emberwatch.core.HearthFestivals
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.core.Trophies
import com.toasteralley.emberwatch.core.Trophy
import com.toasteralley.emberwatch.core.TrophyRarity
import com.toasteralley.emberwatch.core.WarbandState

/**
 * Full-screen Hearth Festivals and Trophy Vault screen with three tabs:
 * Festival Missions, Festival Shop and Trophy Vault.
 * Obsidian black backdrop, Burnished Gold headings and rims, Ember Orange accents, Warm Cream text.
 *
 * The screen works on the [FestivalState] (and optional [WarbandState], to show Guild Crest balance)
 * passed in; [onChanged] fires after any claim or purchase so the host can persist.
 * Opened from the hub stage card.
 */
class FestivalsAndTrophiesScreen(
    context: Context,
    val festival: FestivalState,
    private val warband: WarbandState? = null,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val onChanged: () -> Unit = {},
    private val onClosed: () -> Unit = {},
) : FrameLayout(context) {

    enum class Tab(val label: String) { MISSIONS("Festival Missions"), SHOP("Festival Shop"), VAULT("Trophy Vault") }

    companion object {
        const val BLACK = 0xFF000000.toInt()
        const val GOLD = 0xFFE3C77A.toInt()
        const val GOLD_LIGHT = 0xFFF1DDA0.toInt()
        const val GOLD_DARK = 0xFF9C824A.toInt()
        const val EMBER = 0xFFFF7A1A.toInt()
        const val CREAM = 0xFFF6E7CC.toInt()
        val PALETTE = listOf(BLACK, GOLD, GOLD_LIGHT, GOLD_DARK, EMBER, CREAM)
    }

    private val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val tabs = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
    private val header = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    var tab: Tab = Tab.MISSIONS; private set
    var message: String = ""; private set

    val isOpen get() = visibility == View.VISIBLE

    init {
        tag = "festivalsScreen"
        visibility = View.GONE
        setBackgroundColor(BLACK)
        isClickable = true
        isFocusable = true
        val chrome = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BLACK)
        }
        chrome.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(8), dp(4))
            addView(context.label("HEARTH FESTIVALS", 20f, GOLD, bold = true).apply {
                tag = "festivalsTitle"
                typeface = Fonts.ui(bold = true)
                letterSpacing = 0.06f
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(context.label("✕", 22f, CREAM).apply {
                tag = "festivalsClose"
                contentDescription = "Close Hearth Festivals"
                gravity = Gravity.CENTER
                minWidth = dp(48); minHeight = dp(48)
                setOnClickListener { close() }
            })
        })
        chrome.addView(header.apply { setPadding(dp(16), 0, dp(16), dp(6)) })
        chrome.addView(tabs.apply { setPadding(dp(12), 0, dp(12), dp(6)) })
        chrome.addView(ScrollView(context).apply {
            tag = "festivalsScroll"
            addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        addView(chrome, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun dp(v: Number) = context.dp(v)

    fun applyEdgeInsets(left: Int, top: Int, right: Int, bottom: Int) = setPadding(left, top, right, bottom)

    fun open(startTab: Tab = tab) {
        tab = startTab
        message = ""
        HearthFestivals.syncSeason(festival, clock())
        HearthFestivals.grantMilestones(festival, clock())
        rebuild()
        visibility = View.VISIBLE
        bringToFront()
    }

    fun close() {
        if (!isOpen) return
        visibility = View.GONE
        onClosed()
    }

    fun selectTab(t: Tab) { tab = t; rebuild() }

    private fun rarityColor(r: TrophyRarity): Int = when (r) {
        TrophyRarity.IRON -> Palette.LINE
        TrophyRarity.GILDED -> GOLD
        TrophyRarity.VOLCANIC -> EMBER
        TrophyRarity.SOVEREIGN -> GOLD_LIGHT
    }

    private fun card(tone: TileTone = TileTone.TILE) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = TileKit.drawable(resources.displayMetrics.density, tone, cutDp = 10f)
        setPadding(dp(14), dp(10), dp(14), dp(10))
    }

    private fun section(title: String) = context.label(title.uppercase(), 12f, GOLD, bold = true).apply {
        typeface = Fonts.ui(bold = true)
        letterSpacing = 0.1f
        setPadding(0, dp(14), 0, dp(8))
    }

    private fun button(text: String, enabled: Boolean, tag: String, onClick: () -> Unit): TextView =
        context.label(text, 12f, if (enabled) HubTileStyle.INK else Palette.TEXT_DIM, bold = true).apply {
            this.tag = tag
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(7), dp(12), dp(7))
            background = if (enabled) TileKit.drawable(resources.displayMetrics.density, TileTone.BATTLE, cutDp = 8f) else roundedBg(BLACK, GOLD_DARK, dp(8).toFloat())
            isClickable = enabled
            isEnabled = enabled
            if (enabled) setOnClickListener { onClick() }
        }

    private fun rowLp(top: Int = 8) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(top)
    }

    private fun daysLeft(ms: Long): String {
        val days = ms / (24L * 60 * 60 * 1000)
        val hours = (ms / (60L * 60 * 1000)) % 24
        return if (days > 0) "${days}d ${hours}h left" else "${hours}h left"
    }

    fun rebuild() {
        val now = clock()
        HearthFestivals.syncSeason(festival, now)
        val season = HearthFestivals.seasonId(now)

        header.removeAllViews()
        header.addView(context.label(
            "Festival Season $season · ${HearthFestivals.seasonName(season)}", 15f, GOLD_LIGHT, bold = true,
        ).apply { tag = "festivalsSeason" })
        val crestText = warband?.let { "   ·   Guild Crests ${it.guildCrests}" } ?: ""
        header.addView(context.label(
            "Festival Medals ${festival.medals}   ·   Earned this season ${festival.medalsEarned}$crestText",
            13f, CREAM,
        ).apply { tag = "festivalsMedals"; setPadding(0, dp(2), 0, 0) })
        header.addView(context.label(daysLeft(HearthFestivals.seasonRemainingMs(now)), 12f, Palette.TEXT_SOFT).apply {
            tag = "festivalsTimer"; setPadding(0, dp(2), 0, 0)
        })
        if (message.isNotEmpty()) header.addView(context.label(message, 12f, EMBER, bold = true).apply {
            tag = "festivalsMessage"; setPadding(0, dp(2), 0, 0)
        })

        tabs.removeAllViews()
        for (t in Tab.entries) {
            val selected = t == tab
            tabs.addView(context.label(t.label, 12f, if (selected) HubTileStyle.INK else CREAM, bold = true).apply {
                tag = "festivalsTab:${t.name}"
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(8), dp(6), dp(8))
                background = if (selected) TileKit.drawable(resources.displayMetrics.density, TileTone.BATTLE, cutDp = 8f) else roundedBg(BLACK, GOLD_DARK, dp(8).toFloat())
                isClickable = true
                setOnClickListener { selectTab(t) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(3); rightMargin = dp(3) })
        }

        list.removeAllViews()
        list.setPadding(dp(16), dp(2), dp(16), dp(24))
        when (tab) {
            Tab.MISSIONS -> buildMissions(now, season)
            Tab.SHOP -> buildShop(now)
            Tab.VAULT -> buildVault(now)
        }
    }

    private fun buildMissions(now: Long, season: Int) {
        list.addView(section("Festival Milestone Track"))
        val track = card(TileTone.GOLD).apply { tag = "festivalsTrack" }
        for (ms in HearthFestivals.milestones(season)) {
            val trophy = Trophies.byId(ms.trophyId) ?: continue
            val reached = ms.medalsRequired in festival.claimedMilestones
            val owned = festival.trophies.isOwned(trophy.id)
            track.addView(context.label(
                "${ms.medalsRequired} Medals · ${trophy.name} (${trophy.rarity.label})", 14f, rarityColor(trophy.rarity), bold = true,
            ))
            track.addView(context.label(
                when {
                    reached || owned -> "Unlocked · ${trophy.statLabel}"
                    else -> "${festival.medalsEarned} / ${ms.medalsRequired} Medals · ${trophy.statLabel}"
                },
                12f, if (reached || owned) CREAM else Palette.TEXT_SOFT,
            ).apply { setPadding(0, 0, 0, dp(6)) })
        }
        list.addView(track, rowLp(0))

        val claimable = HearthFestivals.MISSIONS.count { HearthFestivals.canClaim(festival, it) }
        list.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(section("Festival Missions"), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(button(if (claimable > 0) "Claim All ($claimable)" else "Claim All", claimable > 0, "festivalsClaimAll") {
                val got = HearthFestivals.claimAllMissions(festival, clock())
                message = if (got > 0) "+$got Festival Medals" else ""
                onChanged(); rebuild()
            })
        })
        for (m in HearthFestivals.MISSIONS) list.addView(missionRow(m, now), rowLp(6))
    }

    private fun missionRow(m: FestivalMission, now: Long): View {
        val done = HearthFestivals.isComplete(festival, m)
        val claimed = HearthFestivals.isClaimed(festival, m)
        val row = card(if (done && !claimed) TileTone.LIT else TileTone.TILE).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            tag = "festivalMission:${m.id}"
        }
        val text = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        text.addView(context.label(m.title, 14f, CREAM, bold = true))
        text.addView(context.label(
            "${HearthFestivals.progress(festival, m)} / ${m.target} · +${m.medals} Medals", 12f, if (done) GOLD_LIGHT else Palette.TEXT_SOFT,
        ))
        row.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(
            when {
                claimed -> context.label("Claimed", 12f, Palette.TEXT_DIM, bold = true).apply { tag = "festivalClaimed:${m.id}" }
                else -> button("Claim", done, "festivalClaim:${m.id}") {
                    val got = HearthFestivals.claimMission(festival, m.id, clock())
                    message = if (got > 0) "+$got Festival Medals" else ""
                    onChanged(); rebuild()
                }
            }
        )
        return row
    }

    private fun buildShop(now: Long) {
        list.addView(section("Festival Shop · spend Festival Medals"))
        for (item in HearthFestivals.shopItems(now)) list.addView(shopRow(item), rowLp(6))
    }

    private fun shopRow(item: FestivalShopItem): View {
        val trophy: Trophy? = item.trophyId?.let { Trophies.byId(it) }
        val owned = trophy != null && festival.trophies.isOwned(trophy.id)
        val row = card(if (trophy != null) TileTone.GOLD else TileTone.TILE).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            tag = "festivalShop:${item.id}"
        }
        val text = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        text.addView(context.label(item.name, 14f, trophy?.let { rarityColor(it.rarity) } ?: CREAM, bold = true))
        val detail = if (trophy != null) "${trophy.rarity.label} Trophy · ${trophy.statLabel}"
        else "${item.amount} ${item.reward.label}"
        text.addView(context.label("$detail · ${item.costMedals} Medals", 12f, Palette.TEXT_SOFT))
        row.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val can = HearthFestivals.canBuy(festival, item)
        row.addView(
            if (owned) context.label("Owned", 12f, GOLD_LIGHT, bold = true)
            else button(if (HearthFestivals.purchasesLeft(festival, item) <= 0) "Sold out" else "Buy", can, "festivalBuy:${item.id}") {
                message = if (HearthFestivals.buy(festival, item.id, clock())) "Bought ${item.name}" else "Not enough Festival Medals"
                onChanged(); rebuild()
            }
        )
        return row
    }

    private fun buildVault(now: Long) {
        val owned = Trophies.ownedCount(festival.trophies)
        val summary = card(TileTone.GOLD).apply { tag = "trophyVaultSummary" }
        summary.addView(context.label("Trophies owned $owned / ${Trophies.CATALOG.size}", 15f, GOLD, bold = true).apply {
            tag = "trophyVaultCount"
        })
        summary.addView(context.label("Every owned Trophy is permanently active. Bonuses on the same stat stack.", 12f, Palette.TEXT_SOFT).apply {
            setPadding(0, dp(2), 0, dp(6))
        })
        val lines = Trophies.summaryLines(festival.trophies)
        if (lines.isEmpty()) summary.addView(context.label("No Trophy bonuses yet.", 13f, Palette.TEXT_DIM).apply { tag = "trophyVaultEmpty" })
        else lines.forEachIndexed { i, line ->
            summary.addView(context.label(line, 14f, CREAM, bold = true).apply { tag = "trophyVaultSummary:$i" })
        }
        list.addView(summary, rowLp(8))

        for (season in 1..Trophies.SEASON_COUNT) {
            val group = Trophies.forSeason(season)
            list.addView(section("Season $season · ${HearthFestivals.seasonName(season)}  ·  ${group.count { festival.trophies.isOwned(it.id) }} / ${group.size}"))
            var i = 0
            while (i < group.size) {
                val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                for (k in 0 until 2) {
                    val t = group.getOrNull(i + k)
                    val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                        if (k == 0) rightMargin = dp(4) else leftMargin = dp(4)
                    }
                    if (t == null) row.addView(View(context), lp) else row.addView(trophyTile(t, now), lp)
                }
                list.addView(row, rowLp(6))
                i += 2
            }
        }
    }

    private fun trophyTile(t: Trophy, now: Long): View {
        val owned = festival.trophies.isOwned(t.id)
        val legacy = HearthFestivals.isLegacy(festival, t, now)
        return card(if (owned) TileTone.GOLD else TileTone.DIM).apply {
            tag = "trophyTile:${t.id}"
            addView(context.label(t.name, 13f, if (owned) rarityColor(t.rarity) else Palette.TEXT_DIM, bold = true))
            addView(context.label("${t.rarity.label} · ${t.statLabel}", 12f, if (owned) CREAM else Palette.TEXT_DIM))
            val state = when {
                owned -> "Owned"
                legacy -> "Locked · returns in the Guild Shop"
                t.seasonId == HearthFestivals.seasonId(now) -> "Locked · this season's Festival"
                else -> "Locked · future Festival Season"
            }
            addView(context.label(state, 11f, if (owned) GOLD_LIGHT else Palette.TEXT_DIM).apply { setPadding(0, dp(2), 0, 0) })
        }
    }
}
