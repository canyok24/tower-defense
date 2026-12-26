package com.toasteralley.emberwatch.ui

import android.content.Context
import android.text.InputFilter
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.toasteralley.emberwatch.core.FestivalState
import com.toasteralley.emberwatch.core.GuildShopItem
import com.toasteralley.emberwatch.core.GuildShopReward
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.Trophies
import com.toasteralley.emberwatch.core.Trophy
import com.toasteralley.emberwatch.core.TrophyRarity
import com.toasteralley.emberwatch.core.GuildChest
import com.toasteralley.emberwatch.core.GuildContract
import com.toasteralley.emberwatch.core.GuildState
import com.toasteralley.emberwatch.core.Guilds
import com.toasteralley.emberwatch.core.WatchwardenCore

/**
 * Full-screen Guilds screen with three tabs: Guild Hall, Guild Shop and Watchwarden.
 * Obsidian black backdrop, Burnished Gold headings and rims, Ember Orange accents, Warm Cream text.
 *
 * Works on the [GuildState] and [FestivalState] passed in (Trophy ownership lives in the Festival
 * state). [onChanged] fires after any change so the host can pay
 * rewards and persist. Opened from the hub side menu.
 */
class GuildsScreen(
    context: Context,
    val guild: GuildState,
    val festival: FestivalState,
    private val save: SaveData,
    private val debugBypass: () -> Boolean = { false },
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val onChanged: () -> Unit = {},
    private val onClosed: () -> Unit = {},
) : FrameLayout(context) {

    enum class Tab(val label: String) { HALL("Guild Hall"), SHOP("Guild Shop"), WATCHWARDEN("Watchwarden") }

    companion object {
        const val BLACK = 0xFF000000.toInt()
        const val GOLD = 0xFFE3C77A.toInt()
        const val GOLD_LIGHT = 0xFFF1DDA0.toInt()
        const val GOLD_DARK = 0xFF9C824A.toInt()
        const val EMBER = 0xFFFF7A1A.toInt()
        const val CREAM = 0xFFF6E7CC.toInt()
        val PALETTE = listOf(BLACK, GOLD, GOLD_LIGHT, GOLD_DARK, EMBER, CREAM)

        /** Suggested names offered as chips, so a Guild can be founded without typing. */
        val NAME_SUGGESTIONS = listOf("Ember Guard", "Hearthbound", "Cinder Pact", "Forge Kin")
        val TAG_SUGGESTIONS = listOf("EMBR", "HRTH", "CNDR", "FRGE")
    }

    private val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val tabs = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
    private val header = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val nameInput = styledInput("Guild name", Guilds.NAME_MAX, "guildNameInput")
    private val tagInput = styledInput("Tag", Guilds.TAG_MAX, "guildTagInput")
    var tab: Tab = Tab.HALL; private set
    var message: String = ""; private set

    val isOpen get() = visibility == View.VISIBLE
    val isUnlocked get() = Guilds.isUnlocked(save, debugBypass())

    init {
        tag = "guildsScreen"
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
            addView(context.label("GUILDS", 20f, GOLD, bold = true).apply {
                tag = "guildsTitle"
                typeface = Fonts.ui(bold = true)
                letterSpacing = 0.06f
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(context.label("✕", 22f, CREAM).apply {
                tag = "guildsClose"
                contentDescription = "Close Guilds"
                gravity = Gravity.CENTER
                minWidth = dp(48); minHeight = dp(48)
                setOnClickListener { close() }
            })
        })
        chrome.addView(header.apply { setPadding(dp(16), 0, dp(16), dp(6)) })
        chrome.addView(tabs.apply { setPadding(dp(12), 0, dp(12), dp(6)) })
        chrome.addView(ScrollView(context).apply {
            tag = "guildsScroll"
            addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        addView(chrome, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun dp(v: Number) = context.dp(v)

    /** Warm-styled text field: obsidian fill, gold rim, cream text and a gold highlight (no system blue). */
    private fun styledInput(hint: String, maxLen: Int, tag: String) = EditText(context).apply {
        this.tag = tag
        this.hint = hint
        setHintTextColor(Palette.TEXT_DIM)
        setTextColor(CREAM)
        textSize = 14f
        isSingleLine = true
        filters = arrayOf(InputFilter.LengthFilter(maxLen))
        background = roundedBg(BLACK, GOLD_DARK, dp(8).toFloat())
        highlightColor = 0x66E3C77A
        setPadding(dp(10), dp(8), dp(10), dp(8))
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            textCursorDrawable = android.graphics.drawable.GradientDrawable().apply {
                setColor(GOLD)
                setSize(dp(2), dp(18))
            }
        }
    }

    fun applyEdgeInsets(left: Int, top: Int, right: Int, bottom: Int) = setPadding(left, top, right, bottom)

    fun open(startTab: Tab = tab) {
        tab = startTab
        message = ""
        Guilds.syncWeek(guild, clock())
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

    private fun chip(text: String, tag: String, onClick: () -> Unit): TextView =
        context.label(text, 12f, CREAM, bold = true).apply {
            this.tag = tag
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = roundedBg(BLACK, GOLD_DARK, dp(8).toFloat())
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun rowLp(top: Int = 8) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(top)
    }

    private fun detach(v: View) { (v.parent as? ViewGroup)?.removeView(v) }

    fun rebuild() {
        val now = clock()
        Guilds.syncWeek(guild, now)

        header.removeAllViews()
        if (guild.inGuild) {
            header.addView(context.label("[${guild.emblemTag}] ${guild.guildName}", 15f, GOLD_LIGHT, bold = true).apply {
                tag = "guildsName"
            })
        } else {
            header.addView(context.label(if (isUnlocked) "No Guild yet" else Guilds.unlockText(), 15f, GOLD_LIGHT, bold = true).apply {
                tag = "guildsName"
            })
        }
        header.addView(context.label(
            "Guild Crests ${guild.guildCrests}   ·   Watchwarden Bits ${guild.watchwardenBits}", 13f, CREAM,
        ).apply { tag = "guildsBalance"; setPadding(0, dp(2), 0, 0) })
        if (message.isNotEmpty()) header.addView(context.label(message, 12f, EMBER, bold = true).apply {
            tag = "guildsMessage"; setPadding(0, dp(2), 0, 0)
        })

        tabs.removeAllViews()
        for (t in Tab.entries) {
            val selected = t == tab
            tabs.addView(context.label(t.label, 12f, if (selected) HubTileStyle.INK else CREAM, bold = true).apply {
                tag = "guildsTab:${t.name}"
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(8), dp(6), dp(8))
                background = if (selected) TileKit.drawable(resources.displayMetrics.density, TileTone.BATTLE, cutDp = 8f) else roundedBg(BLACK, GOLD_DARK, dp(8).toFloat())
                isClickable = true
                setOnClickListener { selectTab(t) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(3); rightMargin = dp(3) })
        }

        list.removeAllViews()
        list.setPadding(dp(16), dp(2), dp(16), dp(24))
        if (!isUnlocked) {
            list.addView(card(TileTone.DIM).apply {
                tag = "guildsLocked"
                addView(context.label("Guilds are locked", 15f, GOLD, bold = true))
                addView(context.label("${Guilds.unlockText()} to found or join a Guild.", 13f, CREAM).apply { setPadding(0, dp(4), 0, 0) })
            }, rowLp())
            return
        }
        when (tab) {
            Tab.HALL -> buildHall(now)
            Tab.SHOP -> buildShop(now)
            Tab.WATCHWARDEN -> buildWatchwarden()
        }
    }

    // ------------------------------------------------------------------ Hall

    private fun buildHall(now: Long) {
        if (!guild.inGuild) {
            buildJoinOrCreate()
            return
        }
        val info = card(TileTone.GOLD).apply { tag = "guildInfo" }
        info.addView(context.label(if (guild.founded) "Your founded Guild" else "Starter Guild", 12f, Palette.TEXT_SOFT))
        info.addView(context.label("[${guild.emblemTag}] ${guild.guildName}", 17f, GOLD_LIGHT, bold = true))
        info.addView(context.label(
            "Weekly contribution ${Guilds.weeklyTotal(guild, now)}  (you ${guild.playerContribution} + mates ${Guilds.matesContribution(guild)})",
            13f, CREAM,
        ).apply { tag = "guildContribution"; setPadding(0, dp(4), 0, 0) })
        info.addView(context.label("Seasonal points ${guild.seasonalPoints}", 12f, Palette.TEXT_SOFT))
        list.addView(info, rowLp())

        list.addView(section("Guild Mates"))
        for (m in Guilds.mates(guild)) {
            list.addView(card().apply {
                orientation = LinearLayout.HORIZONTAL
                tag = "guildMate:${m.name}"
                addView(context.label(m.name, 13f, CREAM, bold = true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(context.label("${m.weeklyContribution} / week", 12f, GOLD_LIGHT))
            }, rowLp(4))
        }

        list.addView(section("Weekly Guild Contracts"))
        list.addView(context.label(
            "Shared weekly goals for the whole Guild. Your progress and your mates' progress count together.",
            12f, Palette.TEXT_SOFT,
        ).apply { tag = "guildContractsIntro"; setPadding(0, 0, 0, dp(4)) })
        for (c in Guilds.CONTRACTS) list.addView(contractRow(c, now), rowLp(6))

        list.addView(section("Weekly Guild Chests"))
        for (c in Guilds.CHESTS) list.addView(chestRow(c, now), rowLp(6))

        list.addView(button("Leave Guild", true, "guildLeave") {
            Guilds.leave(guild)
            message = "You left the Guild. Guild Crests, Bits and Cores are kept."
            onChanged(); rebuild()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16) })
    }

    private fun contractRow(c: GuildContract, now: Long): View {
        val progress = Guilds.contractProgress(guild, c, now)
        val complete = Guilds.contractComplete(guild, c, now)
        val claimed = Guilds.contractClaimed(guild, c)
        val row = card(if (complete && !claimed) TileTone.LIT else TileTone.TILE).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            tag = "guildContract:${c.id}"
        }
        val text = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        text.addView(context.label(c.title, 14f, CREAM, bold = true))
        text.addView(context.label(
            "${c.kind.label} · $progress / ${c.target}  (you ${Guilds.playerContractProgress(guild, c)} + mates ${Guilds.mateContractProgress(guild, c, now)})",
            12f, if (complete) GOLD_LIGHT else Palette.TEXT_SOFT,
        ))
        text.addView(context.label("Reward: ${c.guildCrests} Guild Crests · ${c.watchwardenBits} Bits", 12f, Palette.TEXT_SOFT))
        row.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(
            if (claimed) context.label("Claimed", 12f, Palette.TEXT_DIM, bold = true)
            else button("Claim", complete, "guildContractClaim:${c.id}") {
                val got = Guilds.claimContract(guild, c.id, clock())
                message = if (got != null) "+${got.guildCrests} Guild Crests, +${got.watchwardenBits} Watchwarden Bits" else ""
                onChanged(); rebuild()
            }
        )
        return row
    }

    private fun chestRow(c: GuildChest, now: Long): View {
        val unlocked = Guilds.chestUnlocked(guild, c, now)
        val claimed = Guilds.chestClaimed(guild, c)
        val row = card(if (unlocked && !claimed) TileTone.LIT else TileTone.TILE).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            tag = "guildChest:${c.id}"
        }
        val text = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        text.addView(context.label(c.name, 14f, CREAM, bold = true))
        text.addView(context.label(
            "${c.contributionRequired} contribution · ${c.guildCrests} Guild Crests · ${c.watchwardenBits} Bits", 12f, Palette.TEXT_SOFT,
        ))
        row.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(
            if (claimed) context.label("Claimed", 12f, Palette.TEXT_DIM, bold = true)
            else button("Claim", unlocked, "guildChestClaim:${c.id}") {
                val got = Guilds.claimChest(guild, c.id, clock())
                message = if (got != null) "+${got.guildCrests} Guild Crests, +${got.watchwardenBits} Watchwarden Bits" else ""
                onChanged(); rebuild()
            }
        )
        return row
    }

    private fun buildJoinOrCreate() {
        list.addView(section("Found a Guild"))
        val create = card(TileTone.GOLD).apply { tag = "guildCreateCard" }
        detach(nameInput); detach(tagInput)
        create.addView(nameInput, rowLp(0))
        create.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            for (n in NAME_SUGGESTIONS) addView(chip(n, "guildNameSuggestion:$n") { nameInput.setText(n) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) })
        }, rowLp(6))
        create.addView(tagInput, rowLp(8))
        create.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            for (t in TAG_SUGGESTIONS) addView(chip(t, "guildTagSuggestion:$t") { tagInput.setText(t) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) })
        }, rowLp(6))
        create.addView(button("Found Guild", true, "guildCreate") {
            val err = Guilds.create(guild, save, nameInput.text.toString(), tagInput.text.toString(), clock(), debugBypass())
            message = err ?: "Guild founded. Simulated mates join you right away."
            if (err == null) onChanged()
            rebuild()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        list.addView(create, rowLp(0))

        list.addView(section("Join a Starter Guild"))
        for (s in Guilds.STARTER_GUILDS) {
            val row = card().apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                tag = "starterGuild:${s.id}"
            }
            val text = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            text.addView(context.label("[${s.emblemTag}] ${s.name}", 14f, CREAM, bold = true))
            text.addView(context.label("${s.motto} · ${s.mates.size} mates", 12f, Palette.TEXT_SOFT))
            row.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(button("Join", true, "starterGuildJoin:${s.id}") {
                val err = Guilds.join(guild, save, s.id, clock(), debugBypass())
                message = err ?: "Joined ${s.name}"
                if (err == null) onChanged()
                rebuild()
            })
            list.addView(row, rowLp(6))
        }
    }

    // ------------------------------------------------------------------ Guild Shop

    private fun buildShop(now: Long) {
        if (!guild.inGuild) {
            list.addView(card(TileTone.DIM).apply {
                tag = "guildShopNoGuild"
                addView(context.label("Join or found a Guild to use the Guild Shop.", 13f, CREAM))
            }, rowLp())
            return
        }
        list.addView(section("Guild Shop · spend Guild Crests"))
        val items = Guilds.guildShopItems(festival, now)
        for (item in items.filter { it.reward != GuildShopReward.LEGACY_TROPHY }) list.addView(shopRow(item), rowLp(6))
        list.addView(section("Returning Legacy Trophies"))
        val legacy = items.filter { it.reward == GuildShopReward.LEGACY_TROPHY }
        if (legacy.isEmpty()) {
            list.addView(context.label(
                "No returning Trophies right now. Older Festival Trophies return here after their season ends.",
                12f, Palette.TEXT_DIM,
            ).apply { tag = "guildShopNoLegacy" })
        }
        for (item in legacy) list.addView(shopRow(item), rowLp(6))
    }

    private fun shopRow(item: GuildShopItem): View {
        val trophy: Trophy? = item.trophyId?.let { Trophies.byId(it) }
        val row = card(if (trophy != null) TileTone.GOLD else TileTone.TILE).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            tag = "guildShop:${item.id}"
        }
        val text = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        text.addView(context.label(item.name, 14f, trophy?.let { rarityColor(it.rarity) } ?: CREAM, bold = true))
        val detail = if (trophy != null) "${trophy.rarity.label} Trophy · ${trophy.seasonLabel} · ${trophy.statLabel}"
        else "${item.amount} ${item.reward.label}"
        text.addView(context.label("$detail · ${item.costCrests} Guild Crests", 12f, Palette.TEXT_SOFT))
        row.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val soldOut = Guilds.purchasesLeft(guild, item) <= 0
        row.addView(button(if (soldOut) "Sold out" else "Buy", Guilds.canBuy(guild, festival, item), "guildShopBuy:${item.id}") {
            message = if (Guilds.buy(guild, festival, item.id, clock())) "Bought ${item.name}" else "Not enough Guild Crests"
            onChanged(); rebuild()
        })
        return row
    }

    // ------------------------------------------------------------------ Watchwarden

    private fun buildWatchwarden() {
        val intro = card(TileTone.GOLD).apply { tag = "watchwardenIntro" }
        intro.addView(context.label("WATCHWARDEN", 16f, GOLD_LIGHT, bold = true))
        intro.addView(context.label(
            "Your Guild companion. Upgrade its four Cores with Watchwarden Bits for permanent passive bonuses.",
            12f, Palette.TEXT_SOFT,
        ).apply { setPadding(0, dp(2), 0, 0) })
        list.addView(intro, rowLp())
        for (core in WatchwardenCore.entries) list.addView(coreRow(core), rowLp(6))
    }

    private fun coreRow(core: WatchwardenCore): View {
        val level = guild.coreLevel(core)
        val maxed = level >= Guilds.CORE_MAX_LEVEL
        val row = card(if (level > 0) TileTone.LIT else TileTone.TILE).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            tag = "watchwardenCore:${core.name}"
        }
        val text = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        text.addView(context.label("${core.label}  ·  Level $level / ${Guilds.CORE_MAX_LEVEL}", 14f, CREAM, bold = true))
        val mult = Guilds.coreMultiplier(guild, core)
        text.addView(context.label("${core.description} +${Trophy.pct(mult - 1.0)}", 12f, GOLD_LIGHT))
        row.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val cost = Guilds.coreUpgradeCost(level)
        row.addView(
            if (maxed) context.label("Max", 12f, GOLD_LIGHT, bold = true)
            else button("Upgrade · $cost Bits", Guilds.canUpgradeCore(guild, core), "watchwardenUpgrade:${core.name}") {
                message = if (Guilds.upgradeCore(guild, core)) "${core.label} upgraded" else "Not enough Watchwarden Bits"
                onChanged(); rebuild()
            }
        )
        return row
    }
}
