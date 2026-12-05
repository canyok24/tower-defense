package com.toasteralley.emberwatch.core

/**
 * The in-run upgrade bar (Cash-bought temporary levels for ASSAULT / SHIELD / LEDGER) as plain data, so the
 * canvas view and the tests share one definition. Buttons show only "Lv N / max" (or MAX): no cost, no "+N",
 * no preview of the next value. An unaffordable level stays tappable and just shows a "Not enough Cash" message.
 */
object RunShop {
    const val NOT_ENOUGH_CASH = "Not enough Cash"
    /** Hard bound on levels bought by one tap (Max tier). */
    private const val MAX_PER_TAP = 1000

    data class Cell(
        val title: String,
        /** Current value only, e.g. "13" or "0.8%". Never a "current → next" pair. */
        val value: String,
        /** "Lv N / max", "MAX", or "wave N" while gated. */
        val button: String,
        val open: Boolean,
        val maxed: Boolean,
        /** At least one more level is affordable right now. */
        val affordable: Boolean,
    ) {
        val tappable get() = open && !maxed
        /** Faded but still tappable. */
        val dim get() = tappable && !affordable
    }

    class Outcome(val bought: Int, val last: BuyResult) {
        /** Message to show (null when something was bought, or when a locked/maxed button is simply inert). */
        val message: String? get() = if (bought == 0 && last == BuyResult.NO_CASH) NOT_ENOUGH_CASH else null
    }

    fun cell(e: GameEngine, u: Upgrade): Cell {
        val open = e.isRunUpgradeOpen(u)
        val maxed = e.isRunUpgradeMaxed(u)
        val total = e.totalLevel(u)
        val cap = WorkshopLabs.effectiveMax(u, e.save)
        val button = when {
            !open -> "wave ${u.gateWave}"
            maxed -> "MAX"
            else -> "Lv $total / $cap"
        }
        return Cell(u.label, u.formatEnhanced(total, e.stats.enhancement, showBase = false), button, open, maxed,
            affordable = open && !maxed && e.cash >= e.runUpgradeCost(u))
    }

    /** Buys up to the selected bulk tier's worth of levels with Cash (stops when broke or maxed). */
    fun buy(e: GameEngine, u: Upgrade, tier: BulkTier): Outcome {
        var n = 0; var last = BuyResult.LOCKED
        val limit = minOf(tier.count, MAX_PER_TAP)
        while (n < limit) {
            last = e.buyRunUpgrade(u)
            if (last == BuyResult.BOUGHT || last == BuyResult.FREE) n++ else break
        }
        return Outcome(n, last)
    }

    /** One auto-repeat step for press-and-hold: buy at [tier] and say whether to keep going. */
    fun holdStep(e: GameEngine, u: Upgrade, tier: BulkTier): HoldStep {
        val o = buy(e, u, tier)
        return when {
            o.bought > 0 -> if (e.isRunUpgradeMaxed(u)) HoldStep.MAXED else HoldStep.CONTINUE
            o.last == BuyResult.NO_CASH -> HoldStep.BROKE
            o.last == BuyResult.MAXED -> HoldStep.MAXED
            else -> HoldStep.STOP
        }
    }

    fun panelOf(t: WorkshopTab) = when (t) {
        WorkshopTab.ASSAULT -> BulkPanel.ASSAULT; WorkshopTab.SHIELD -> BulkPanel.SHIELD; WorkshopTab.LEDGER -> BulkPanel.LEDGER
    }
}
