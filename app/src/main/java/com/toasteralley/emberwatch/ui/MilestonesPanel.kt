package com.toasteralley.emberwatch.ui

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.core.StageDefinitions
import com.toasteralley.emberwatch.core.StageMithril
import com.toasteralley.emberwatch.core.StageUnlocks
import com.toasteralley.emberwatch.core.Stages

/**
 * Full-screen milestone ledger for the selected stage. Emberwatch styling
 * (cold steel field, coral headings, rounded steel cards) — not a compact
 * dialog dump of the whole table.
 */
class MilestonesPanel(private val activity: MainMenuActivity, private val onClosed: () -> Unit = {}, private val onClaimed: () -> Unit = {}) : FrameLayout(activity) {
    private val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    val isOpen get() = visibility == View.VISIBLE

    init {
        tag = "milestonesPanel"
        visibility = View.GONE
        setBackgroundColor(Palette.BG)
        isClickable = true
        isFocusable = true
        val chrome = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.BG)
            tag = "milestonesCard"
        }
        chrome.addView(LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(activity.dp(16), activity.dp(8), activity.dp(8), activity.dp(8))
            setBackgroundColor(Palette.BG_PANEL)
            addView(activity.label("", 20f, Palette.EMBER, bold = true).apply {
                tag = "milestonesTitle"
                letterSpacing = 0.04f
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(activity.label("✕", 22f, Palette.TEXT).apply {
                tag = "milestonesClose"
                contentDescription = "Close milestones"
                gravity = Gravity.CENTER
                minWidth = activity.dp(48); minHeight = activity.dp(48)
                setOnClickListener { close() }
            })
        })
        chrome.addView(ScrollView(activity).apply {
            isVerticalScrollBarEnabled = true
            tag = "milestonesScroll"
            addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        addView(chrome, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    fun applyEdgeInsets(left: Int, top: Int, right: Int, bottom: Int) {
        setPadding(left, top, right, bottom)
    }

    fun open(stage: Int) {
        rebuild(stage)
        visibility = View.VISIBLE
        bringToFront()
    }

    fun close() {
        if (!isOpen) return
        visibility = View.GONE
        onClosed()
    }

    fun rebuild(stage: Int) {
        val def = StageDefinitions.get(stage)
        val save = activity.saveForUi
        val best = Stages.best(save, stage)
        findViewWithTag<TextView>("milestonesTitle")?.text = "Stage $stage milestones"
        list.removeAllViews()
        list.setPadding(activity.dp(16), activity.dp(12), activity.dp(16), activity.dp(24))

        list.addView(activity.label("Best wave $best", 14f, Palette.LINE, bold = true).apply {
            tag = "milestonesBest"
            setPadding(0, 0, 0, activity.dp(12))
        })

        list.addView(section("Ember, Diamonds & bonus"))
        val claimedIdx = Stages.claimed(save, stage)
        def.milestones.forEachIndexed { i, m ->
            val reached = best >= m.wave
            val claimed = i < claimedIdx
            val bonus = if (m.reward.bountyBonus > 0) " · +${"%.0f".format(m.reward.bountyBonus * 100)}% Ember" else ""
            val reward = "${m.reward.diamonds} Diamonds · ${m.reward.ember} Ember$bonus"
            val claimable = reached && !claimed
            list.addView(entryCard(
                title = "Wave ${m.wave}",
                reward = reward,
                // Milestone unlock curve: name the Workshop upgrade(s) this milestone unlocks.
                unlocks = StageUnlocks.unlockText(stage, m.wave),
                claimed = claimed,
                locked = !reached,
                claimable = claimable,
                tag = "milestone:${stage}:${m.wave}",
            ) {
                Stages.recordWave(save, stage, best)
                activity.persistUi()
                rebuild(stage)
                onClaimed()
            })
        }

        list.addView(section("Mithril  ·  ${StageMithril.total(stage)} if completed"))
        for ((w, amt) in StageMithril.entries(stage)) {
            val reached = best >= w
            val claimed = StageMithril.isClaimed(save, stage, w)
            val claimable = reached && !claimed
            list.addView(entryCard(
                title = "Wave $w",
                reward = "$amt Mithril",
                claimed = claimed,
                locked = !reached,
                claimable = claimable,
                tag = "mithrilMilestone:${stage}:$w",
            ) {
                StageMithril.grantReached(save, stage)
                activity.persistUi()
                rebuild(stage)
                onClaimed()
            })
        }
    }

    private fun section(title: String) = activity.label(title.uppercase(), 12f, Palette.EMBER, bold = true).apply {
        letterSpacing = 0.08f
        setPadding(0, activity.dp(16), 0, activity.dp(8))
    }

    private fun entryCard(
        title: String,
        reward: String,
        unlocks: String? = null,
        claimed: Boolean,
        locked: Boolean,
        claimable: Boolean,
        tag: String,
        onClaim: () -> Unit,
    ): View {
        val stroke = when {
            claimed -> Palette.LINE
            claimable -> Palette.EMBER
            else -> Palette.LINE_SOFT
        }
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            this.tag = tag
            background = roundedBg(Palette.BG_PANEL, stroke, activity.dp(12).toFloat())
            setPadding(activity.dp(14), activity.dp(12), activity.dp(12), activity.dp(12))
            alpha = if (locked && !claimable) 0.55f else 1f
        }
        val text = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        text.addView(activity.label(title, 16f, Palette.TEXT, bold = true))
        text.addView(activity.label(reward, 13f, Palette.LINE).apply { setPadding(0, activity.dp(2), 0, 0) })
        if (unlocks != null) {
            text.addView(activity.label(unlocks, 13f, Palette.EMBER, bold = true).apply {
                this.tag = "$tag:unlocks"
                setPadding(0, activity.dp(2), 0, 0)
            })
        }
        row.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val state = when {
            claimed -> activity.label("Claimed", 12f, Palette.LINE, bold = true)
            claimable -> activity.emberButton("Claim", true) { onClaim() }.apply {
                textSize = 13f
                this.tag = "$tag:claim"
                minHeight = activity.dp(36)
            }
            else -> activity.label("Locked", 12f, Palette.TEXT_DIM, bold = true)
        }
        state.gravity = Gravity.END
        row.addView(state)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = activity.dp(8)
        row.layoutParams = lp
        return row
    }
}
