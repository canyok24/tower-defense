package com.toasteralley.emberwatch.core

/**
 * Builds the Stats panel text lazily (only when the panel is open). Pure Kotlin so tests can
 * check that every section and stat is present. The UI renders [StatSection]s as collapsible cards.
 */
/** [header] rows label a sub-group inside a section (e.g. Economy > Efficiency). */
data class StatRow(val label: String, val value: String, val header: Boolean = false)
data class StatSection(val title: String, val rows: List<StatRow>)

/** Things the report needs that live outside the stats objects. */
data class StatsContext(
    val wave: Int = 1,
    val cash: Double = 0.0,
    val currentDps: Double = 0.0,
    val inProgress: Boolean = false,
    val ownedPacks: Int = 0,
    val packMultiplier: Double = 1.0,
    val mithrilBalance: Long = 0,
    val uwUnlocked: Int = 0,
    val uwPlus: Int = 0,
    val enhancementLevel: Int = 0,
    val bestWave: Int = 0,
    val liveStats: Boolean = true,
    /** Milestones claimed per stage (index 0 = stage 1). */
    val milestones: List<Int> = emptyList(),
    /** Best finished run in history to compare the current run against. */
    val bestRun: RunRecord? = null,
)

object StatsReport {
    const val RECORDS = "Records"
    const val COMBAT = "Combat"
    const val ENEMIES = "Enemies"
    const val SURVIVAL = "Survival"
    const val ECONOMY = "Economy"
    const val BUILD = "Build Insight"
    const val TRENDS = "Trends"
    const val STAGES = "Stage Comparison"
    const val HABITS = "Habits"
    const val CODEX = "Enemy Codex"
    const val STORE = "Store & Ancients"
    val SECTIONS = listOf(RECORDS, COMBAT, ENEMIES, SURVIVAL, ECONOMY, BUILD, TRENDS, STAGES, HABITS, CODEX, STORE)

    // ------------------------------------------------------------------ formatting
    fun n(v: Double) = NumberFormat.compact(v)
    fun n(v: Long) = NumberFormat.compact(v.toDouble())
    fun pct(v: Double) = if (!v.isFinite()) "—" else "%.1f%%".format(v * 100)
    fun dur(ms: Long) = if (ms <= 0) "—" else NumberFormat.duration(ms)
    fun gsec(s: Double) = if (!s.isFinite() || s <= 0) "—" else if (s < 60) "%.1fs".format(s) else NumberFormat.duration((s * 1000).toLong())
    fun shapeName(s: MobShape) = s.label
    /** Start Date in local time, e.g. "3:42 PM, December 27, 2026"; "—" when not stamped. */
    fun startDate(ms: Long): String =
        if (ms <= 0L) "—" else java.text.SimpleDateFormat("h:mm a, MMMM d, yyyy", java.util.Locale.US).format(java.util.Date(ms))
    private fun share(part: Double, total: Double) = if (total <= 0) "" else " (${pct(part / total)})"
    private class B { val rows = ArrayList<StatRow>(); fun add(l: String, v: String) { rows += StatRow(l, v) }; fun group(title: String) { rows += StatRow(title, "", header = true) } }
    private fun sec(title: String, f: B.() -> Unit) = StatSection(title, B().apply(f).rows)

    // ------------------------------------------------------------------ core five
    fun coreRun(r: RunStats) = listOf(
        StatRow("Damage", n(r.damageDealt)), StatRow("Kills", n(r.kills)), StatRow("Ember", n(r.emberEarned)),
        StatRow("Diamonds", n(r.diamondsEarned)), StatRow("Mithril", n(r.mithrilEarned)),
    )
    fun coreLifetime(l: LifetimeStats) = listOf(
        StatRow("Damage", n(l.damageDealt)), StatRow("Kills", n(l.kills)), StatRow("Ember", n(l.emberEarned)),
        StatRow("Diamonds", n(l.diamondsEarned)), StatRow("Mithril", n(l.mithrilEarned)),
    )

    // ------------------------------------------------------------------ This Run
    fun run(r: RunStats, life: LifetimeStats, ctx: StatsContext): List<StatSection> =
        extend(runBase(r, life, ctx), Round4Report.run(r, life, ctx))

    private fun runBase(r: RunStats, life: LifetimeStats, ctx: StatsContext): List<StatSection> {
        val total = r.damageDealt
        return listOf(
            sec(RECORDS) {
                add("Highest single hit", n(r.highestHit))
                add("Peak DPS (5 s window)", n(maxOf(r.peakDps, r.dps.peak)))
                add("Most damage in one wave", n(maxOf(r.bestWaveDamage, r.waveDamage)))
                add("Most kills in one wave", n(maxOf(r.bestWaveKills, r.waveKills)))
                add("Best kill streak (no health lost)", n(r.bestKillStreak))
                add("Fastest boss kill", gsec(r.fastestBossSec))
                add("Time to wave 100 (real / game)", if (r.timeToWave100Ms > 0) "${dur(r.timeToWave100Ms)} / ${gsec(r.timeToWave100Game)}" else "—")
                add("Time to wave 1,000 (real / game)", if (r.timeToWave1000Ms > 0) "${dur(r.timeToWave1000Ms)} / ${gsec(r.timeToWave1000Game)}" else "—")
                add("Closest enemy approach", if (r.closestApproach.isFinite()) "%.3f".format(r.closestApproach) else "—")
                add("Lowest health", "${n(if (r.lowestHealth.isFinite()) r.lowestHealth else 0.0)} (${pct(r.lowestHealthPct)})")
                add("Personal best (this stage)", "wave ${life.stages.getOrNull(r.stage - 1)?.bestWave ?: 0}")
            },
            sec(COMBAT) {
                add("Total damage", n(total))
                add("Average DPS (game time)", n(r.avgDps()))
                add("Current DPS", n(ctx.currentDps))
                for (k in DamageKind.entries) { val v = r.damageByKind[k.ordinal]; if (v > 0) add("  ${k.label}", n(v) + share(v, total)) }
                add("Crits / super crits", "${n(r.crits)} / ${n(r.superCrits)}")
                add("Crit damage", n(r.critDamage) + share(r.critDamage, total))
                add("Super crit damage", n(r.superCritDamage) + share(r.superCritDamage, total))
                add("Crit rate (per hit)", pct(r.critRate()))
                add("True damage (bypasses shields)", n(r.trueDamage))
                add("Overkill (wasted damage)", n(r.overkill))
                add("Shots fired", n(r.shotsFired))
                add("Projectiles (incl. Chain Barrage)", n(r.shotsAttempted))
                add("Shots that hit", n(r.shotsHit))
                add("Hit rate", pct(r.hitRate()))
                add("Armor shredded", n(r.armorShredded))
                add("Burn ticks", n(r.burnTicks))
                add("Splash hits", n(r.splashHits))
                add("Ricochet hops", n(r.ricochetHops))
            },
            sec(ENEMIES) {
                add("Kills", n(r.kills))
                add("Bosses killed", n(r.bossesKilled))
                add("Split children killed", n(r.childrenKilled))
                add("Elites killed", n(r.elitesKilled))
                add("Average kills per wave", "%.1f".format(r.avgKillsPerWave()))
                add("Enemies that reached the wall", n(r.enemiesReached))
                add("Enemies slowed (Chrono / Swamp)", n(r.enemiesSlowed))
                add("Enemies held (Ember Vortex)", n(r.enemiesStunned))
                add("Enemies degraded", n(r.enemiesDegraded))
                topShape(r.killsByShape.map { it.toDouble() })?.let { add("Most killed shape", "${shapeName(it.first)} (${n(it.second)})") }
                topShape(r.damageToPlayerByShape.toList())?.let { add("Deadliest shape", "${shapeName(it.first)} (${n(it.second)} dmg)") }
                add("Last enemy to hit the tower", r.endEnemy.ifEmpty { "—" }.lowercase().replace('_', ' '))
            },
            sec(SURVIVAL) {
                add("Damage taken", n(r.damageTaken))
                add("Damage blocked (barrier, plating, wall)", n(r.damageBlocked))
                add("Healed: Heal", n(r.healRegen))
                add("Healed: Drain", n(r.healDrain))
                add("Healed: bonus heals", "${n(r.healParcels)} (${n(r.parcels)} bonus heals)")
                add("Heal / damage ratio", if (r.healRatio().isInfinite()) "∞" else "%.2f".format(r.healRatio()))
                add("Last Stand / Death Defy saves", n(r.lastStandSaves))
                add("Near-misses (survived under 10% health)", n(r.nearMisses))
                add("Waves cleared", n(r.wavesCleared.toLong()))
                add("Rift leaps", n(r.riftLeaps.toLong()))
                add("Waves leapt", n(r.wavesLeapt.toLong()))
                add("Largest leap", n(r.largestLeap.toLong()))
                add("Current / end wave", "${if (ctx.inProgress) ctx.wave else r.endWave}")
                add("Status", if (ctx.inProgress) "in progress" else if (r.died) "destroyed" else "quit")
            },
            sec(ECONOMY) {
                add("Ember earned", n(r.emberEarned))
                add("Ember per hour (active)", n(r.emberPerHour()))
                add("Ember per wave", n(r.emberPerWave()))
                add("Diamonds earned / per wave", "${n(r.diamondsEarned)} / ${"%.2f".format(r.diamondsPerWave())}")
                add("Mithril earned / per wave", "${n(r.mithrilEarned)} / ${"%.3f".format(r.mithrilPerWave())}")
                add("Cash earned", n(r.cashEarned))
                add("Cash spent", n(r.cashSpent))
                add("Interest earned", n(r.interestEarned))
                add("Cash on hand", n(if (ctx.inProgress) ctx.cash else r.cashAtEnd))
                add("Free upgrades", n(r.freeUpgrades))
                for (t in WorkshopTab.entries) add("  ${t.label} upgrades bought", n(r.boughtByTab[t.ordinal]))
            },
            sec(BUILD) {
                topKind(r.damageByKind)?.let { add("Top damage source", "${it.first.label}${share(it.second, total)}") }
                add("Most bought upgrade", r.mostBoughtUpgrade()?.let { "${it.label} (${r.boughtByUpgrade[it.ordinal]})" } ?: "—")
                add("Damage per shot fired", if (r.shotsFired > 0) n(r.damageByKind[DamageKind.TOWER.ordinal] / r.shotsFired) else "—")
                add("Damage per Ember earned", if (r.emberEarned > 0) n(total / r.emberEarned) else "—")
                for ((u, k) in Stats.UPGRADE_DAMAGE) { val d = r.damageByKind[k.ordinal]; if (d > 0) add("  ${u.label} damage share", "${n(d)}${share(d, total)}") }
                for (u in Ancient.active) if (r.uwActivations[u.ordinal] > 0) add("  ${u.label} damage / activation", n(r.damagePerActivation(u)))
                add("The Forge level", "${ctx.enhancementLevel} (x${"%.2f".format(Enhancement.multiplier(ctx.enhancementLevel))})")
            },
            sec(TRENDS) { seriesTrend(r.series, this); vsBest(r, ctx.bestRun, this) },
            sec(STAGES) {
                val b = life.stages.getOrNull(r.stage - 1)
                add("Stage", "${r.stage}")
                if (ctx.milestones.isNotEmpty()) add("Milestones claimed per stage", ctx.milestones.joinToString(" · ") { "$it/${StageDefinitions.MILESTONES_PER_STAGE}" })
                add("This run waves", n(r.wavesCleared.toLong()))
                add("Stage best wave", "${b?.bestWave ?: 0}")
                if (b != null && b.runs > 0) {
                    add("Stage average kills / run", n(b.kills.toDouble() / b.runs))
                    add("Stage average Ember / run", n(b.ember / b.runs))
                    add("This run vs average Ember", pct(if (b.ember <= 0) 0.0 else r.emberEarned / (b.ember / b.runs)))
                } else add("Stage history", "first run on this stage")
            },
            sec(HABITS) {
                add("Started at wave", "${r.startWave}")
                add("Real time", dur(System.currentTimeMillis() - r.startMs).takeIf { ctx.inProgress } ?: dur(r.realMs))
                add("Active (unpaused) time", dur(r.activeRealMs))
                add("Paused time", dur(r.pausedMs))
                add("Game time", gsec(r.gameSec))
                for (i in r.timeAtSpeedMs.indices) if (r.timeAtSpeedMs[i] > 0) add("  Time at ${i + 1}x", dur(r.timeAtSpeedMs[i]))
                add("Live stats", if (ctx.liveStats) "on" else "off")
            },
            sec(CODEX) {
                for (s in MobShape.entries) {
                    val k = r.killsByShape[s.ordinal]; val d = r.damageToPlayerByShape[s.ordinal]
                    if (k > 0 || d > 0) add(shapeName(s), "${n(k)} killed · ${n(d)} dmg to you")
                }
                if (rows.isEmpty()) add("No enemies yet", "—")
            },
            sec(STORE) {
                add("Ancients unlocked / Plus", "${ctx.uwUnlocked} / ${ctx.uwPlus}")
                for (u in Ancient.active) {
                    val a = r.uwActivations[u.ordinal]; val d = r.damageByKind[DamageKind.ofAncient(u).ordinal]
                    if (a > 0 || d > 0) add(u.label, "${n(a)} uses · ${n(d)} dmg")
                }
                add("Mithril balance", n(ctx.mithrilBalance))
                add("Ember packs owned", "${ctx.ownedPacks} (x${"%.1f".format(ctx.packMultiplier)})")
            },
        )
    }

    // ------------------------------------------------------------------ Lifetime
    fun lifetime(l: LifetimeStats, ctx: StatsContext): List<StatSection> =
        extend(lifetimeBase(l, ctx), Round4Report.lifetime(l))

    /** Appends round-4 sub-groups to the end of the named existing sections (no new top-level sections). */
    private fun extend(base: List<StatSection>, extra: Map<String, List<StatRow>>) =
        base.map { s -> extra[s.title]?.let { StatSection(s.title, s.rows + it) } ?: s }

    private fun lifetimeBase(l: LifetimeStats, ctx: StatsContext): List<StatSection> {
        val total = l.damageDealt
        return listOf(
            sec(RECORDS) {
                add("Best wave (any stage)", "${ctx.bestWave}")
                add("Most Ember in one run", n(l.mostEmberOneRun))
                add("Longest run", dur(l.longestRunMs))
                add("Most kills in one wave", n(l.mostKillsOneWave))
                add("Most damage in one wave", n(l.highestDamageOneWave))
                add("Highest single hit", n(l.highestHit))
                add("Peak DPS", n(l.peakDps))
                add("Best kill streak", n(l.bestKillStreak))
                add("Fastest boss kill", gsec(l.fastestBossSec))
                add("Fastest to wave 100 (real / game)", if (l.fastestTo100Ms > 0) "${dur(l.fastestTo100Ms)} / ${gsec(l.fastestTo100Game)}" else "—")
                add("Fastest to wave 1,000 (real / game)", if (l.fastestTo1000Ms > 0) "${dur(l.fastestTo1000Ms)} / ${gsec(l.fastestTo1000Game)}" else "—")
                add("Closest enemy approach", if (l.closestApproach.isFinite()) "%.3f".format(l.closestApproach) else "—")
                add("Lowest health survived", "${n(if (l.lowestHealth.isFinite()) l.lowestHealth else 0.0)} (${pct(l.lowestHealthPct)})")
                for (i in l.highestWaveAtSpeed.indices) if (l.highestWaveAtSpeed[i] > 0) add("  Highest wave at ${i + 1}x", "${l.highestWaveAtSpeed[i]}")
                for (pb in l.personalBests.takeLast(5).reversed()) add("  PB ${pb.date}", "stage ${pb.stage} · wave ${pb.wave}")
            },
            sec(COMBAT) {
                add("Total damage", n(total))
                add("Average DPS (game time)", n(l.avgDps()))
                for (k in DamageKind.entries) { val v = l.damageByKind[k.ordinal]; if (v > 0) add("  ${k.label}", n(v) + share(v, total)) }
                add("Crits / super crits", "${n(l.crits)} / ${n(l.superCrits)}")
                add("Crit damage", n(l.critDamage) + share(l.critDamage, total))
                add("Super crit damage", n(l.superCritDamage) + share(l.superCritDamage, total))
                add("Crit rate (per hit)", pct(l.critRate()))
                add("True damage", n(l.trueDamage))
                add("Overkill", n(l.overkill))
                add("Shots fired", n(l.shotsFired))
                add("Projectiles (incl. Chain Barrage)", n(l.shotsAttempted))
                add("Shots that hit / hit rate", "${n(l.shotsHit)} / ${pct(l.hitRate())}")
                add("Armor shredded", n(l.armorShredded))
                add("Burn ticks", n(l.burnTicks))
                add("Splash hits", n(l.splashHits))
                add("Ricochet hops", n(l.ricochetHops))
            },
            sec(ENEMIES) {
                add("Kills", n(l.kills))
                add("Bosses killed", n(l.bossesKilled))
                add("Split children killed", n(l.childrenKilled))
                add("Elites killed", n(l.elitesKilled))
                add("Average kills per wave", if (l.wavesCleared > 0) "%.1f".format(l.kills.toDouble() / l.wavesCleared) else "—")
                add("Enemies that reached the wall", n(l.enemiesReached))
                add("Enemies slowed (Chrono / Swamp)", n(l.enemiesSlowed))
                add("Enemies held (Ember Vortex)", n(l.enemiesStunned))
                add("Enemies degraded", n(l.enemiesDegraded))
                topShape(l.killsByShape.map { it.toDouble() })?.let { add("Most killed shape", "${shapeName(it.first)} (${n(it.second)})") }
                topShape(l.damageToPlayerByShape.toList())?.let { add("Deadliest shape", "${shapeName(it.first)} (${n(it.second)} dmg)") }
            },
            sec(SURVIVAL) {
                add("Damage taken", n(l.damageTaken))
                add("Damage blocked", n(l.damageBlocked))
                add("Healed: Heal", n(l.healRegen))
                add("Healed: Drain", n(l.healDrain))
                add("Healed: bonus heals", "${n(l.healParcels)} (${n(l.parcels)} bonus heals)")
                add("Heal / damage ratio", "%.2f".format(l.healRatio()))
                add("Last Stand / Death Defy saves", n(l.lastStandSaves))
                add("Near-misses (survived under 10% health)", n(l.nearMisses))
                add("Waves cleared", n(l.wavesCleared))
                add("Rift leaps", n(l.riftLeaps))
                add("Waves leapt", n(l.wavesLeapt))
                add("Largest leap", n(l.largestLeap.toLong()))
                add("Runs destroyed / quit", "${n(l.deaths)} / ${n(l.quits)}")
            },
            sec(ECONOMY) {
                add("Ember earned", n(l.emberEarned))
                add("Ember per hour (active)", n(l.emberPerHour()))
                add("Diamonds earned", n(l.diamondsEarned))
                add("Mithril earned", n(l.mithrilEarned))
                add("  of which stage milestones", n(l.stageMithrilEarned))
                add("Cash earned / spent", "${n(l.cashEarned)} / ${n(l.cashSpent)}")
                add("Interest earned", n(l.interestEarned))
                add("Free upgrades", n(l.freeUpgrades))
                for (k in EmberSpend.entries) add("  Ember spent: ${k.label}", n(l.emberSpent[k.ordinal]))
                add("Diamonds spent: rush / slots / perks", "${n(l.diamondsSpentRush)} / ${n(l.diamondsSpentSlots)} / ${n(l.diamondsSpentPerks)}")
                add("Mithril spent on Ancients", n(l.mithrilSpentAncients))
                add("Research levels completed", n(l.researchLevels))
                add("Research time completed", dur(l.researchTimeMs))
                add("Rush time saved", dur(l.rushTimeSavedMs))
                add("Auto-research queued", n(l.autoQueued))
                add("Mastery levels completed", n(l.masteryLevels))
                add("The Forge levels bought", n(l.enhancementLevelsBought))
                for (t in WorkshopTab.entries) add("  Workshop ${t.label} levels bought", n(l.workshopLevelsBought[t.ordinal]))
                for (t in WorkshopTab.entries) add("  In-run ${t.label} upgrades", n(l.boughtByTab[t.ordinal]))
            },
            sec(BUILD) {
                topKind(l.damageByKind)?.let { add("Top damage source", "${it.first.label}${share(it.second, total)}") }
                add("Damage per Workshop Ember", if (l.damagePerEmber() > 0) n(l.damagePerEmber()) else "—")
                for ((u, k) in Stats.UPGRADE_DAMAGE) {
                    val d = l.damageByKind[k.ordinal]; val sp = l.emberSpentByUpgrade[u.ordinal]
                    if (d > 0 || sp > 0) add("  ${u.label}", "${n(d)} dmg${share(d, total)} · ${n(sp)} Ember spent" + if (sp > 0) " · ${n(d / sp)} dmg/Ember" else "")
                }
                add("Best-return upgrade", l.bestReturnUpgrade()?.let { "${it.first.label} (${n(it.second)} dmg / Ember)" } ?: "—")
                for (u in Ancient.entries) if (l.uwActivations[u.ordinal] > 0) add("  ${u.label} damage / activation", n(l.damagePerActivation(u)))
                add("The Forge level", "${ctx.enhancementLevel} (x${"%.2f".format(Enhancement.multiplier(ctx.enhancementLevel))})")
            },
            sec(TRENDS) {
                val h = l.history
                if (h.isEmpty()) add("No finished runs yet", "—") else {
                    add("Waves, last ${h.size} runs", h.joinToString(" → ") { "${it.waves}" })
                    add("Ember, last ${h.size} runs", h.joinToString(" → ") { n(it.ember) })
                    val half = h.size / 2
                    if (half >= 1) {
                        val older = h.take(half).map { it.waves }.average(); val newer = h.takeLast(half).map { it.waves }.average()
                        add("Recent vs older runs (waves)", "%.1f vs %.1f (%s)".format(newer, older, if (newer >= older) "up" else "down"))
                    }
                    add("Ember per hour, last ${h.size} runs", h.joinToString(" → ") { if (it.realMs > 0) n(it.ember / (it.realMs / 3_600_000.0)) else "—" })
                    add("Average wave per run", "%.1f".format(l.avgWave()))
                }
            },
            sec(STAGES) {
                for ((i, b) in l.stages.withIndex()) {
                    if (b.runs == 0L && b.bestWave == 0) continue
                    add("Stage ${i + 1}", "${n(b.runs)} runs · best ${b.bestWave} · ${n(b.kills)} kills · ${n(b.ember)} Ember · ${n(b.diamonds)} Diamonds · ${n(b.mithril)} Mithril")
                }
                if (rows.isEmpty()) add("No stage runs yet", "—")
                if (ctx.milestones.isNotEmpty()) add("Milestones claimed per stage", ctx.milestones.joinToString(" · ") { "$it/${StageDefinitions.MILESTONES_PER_STAGE}" })
            },
            sec(HABITS) {
                add("Runs played", n(l.runsPlayed))
                add("Days played", "${l.daysPlayed}")
                add("Current / best daily streak", "${l.streak} / ${l.bestStreak}")
                add("Runs per day", "%.1f".format(l.runsPerDay()))
                add("Average run length", dur(l.avgRunMs().toLong()))
                add("Total real time", dur(l.realMs))
                add("Active / paused time", "${dur(l.activeRealMs)} / ${dur(l.pausedMs)}")
                add("Total game time", gsec(l.gameSec))
                add("Most used speed", "${l.mostUsedSpeed()}x")
                for (i in l.timeAtSpeedMs.indices) if (l.timeAtSpeedMs[i] > 0) add("  Time at ${i + 1}x", dur(l.timeAtSpeedMs[i]))
                add("Last played", l.lastPlayed.ifEmpty { "—" })
                add("Stats since", l.statsSince.ifEmpty { "—" })
                add("Start Date", startDate(l.gameStartedAtMs))
            },
            sec(CODEX) {
                for (s in MobShape.entries) {
                    val e = l.codex[s.ordinal]
                    if (e.killed == 0L && e.damageToPlayer <= 0) { add(shapeName(s), "not met yet"); continue }
                    add(shapeName(s), "first ${e.firstDate.ifEmpty { "—" }} (wave ${e.firstWave}) · ${n(e.killed)} killed · ${n(e.damageToPlayer)} dmg to you · hardest wave ${e.hardestWave}")
                }
            },
            sec(STORE) {
                add("Store purchases (Mithril packs)", n(l.storePurchases))
                add("Mithril bought", n(l.mithrilBought))
                add("Diamonds bought", n(l.diamondsBought))
                add("Ember packs owned", "${ctx.ownedPacks} (x${"%.1f".format(ctx.packMultiplier)})")
                add("Ancients unlocked / Plus", "${ctx.uwUnlocked} / ${ctx.uwPlus}")
                add("Unlocks / stat upgrades / Plus bought", "${n(l.uwUnlocks)} / ${n(l.uwStatUpgrades)} / ${n(l.uwPlusBought)}")
                for (u in Ancient.active) {
                    val a = l.uwActivations[u.ordinal]; val d = l.uwDamage[u.ordinal]; val m = l.mithrilSpentByUw[u.ordinal]
                    if (a > 0 || d > 0 || m > 0) add(u.label, "${n(a)} uses · ${n(d)} dmg · ${n(m)} Mithril spent")
                }
                for (e in l.uwLevelHistory.takeLast(5).reversed()) {
                    val name = runCatching { Ancient.valueOf(e.uw) }.getOrNull()
                    add("  ${e.date}", "${name?.label ?: e.uw} ${name?.stats?.getOrNull(e.stat)?.label ?: "stat ${e.stat}"} → Lv ${e.level}")
                }
                add("Mithril balance", n(ctx.mithrilBalance))
            },
        )
    }

    // ------------------------------------------------------------------ History
    fun historyTitle(r: RunRecord) = "${r.date} · Stage ${r.stage} · wave ${r.waves}"
    fun historySummary(r: RunRecord) =
        "${n(r.kills)} kills · ${n(r.ember)} Ember · ${n(r.damage)} dmg · ${dur(r.realMs)} · ${if (r.died) "destroyed" else "quit"}"

    fun historyDetail(r: RunRecord): List<StatSection> = listOf(
        sec("Run") {
            add("Date", r.date); add("Stage", "${r.stage}"); add("Waves cleared", "${r.waves}")
            add("Damage", n(r.damage)); add("Kills", n(r.kills)); add("Ember", n(r.ember))
            add("Diamonds", n(r.diamonds)); add("Mithril", n(r.mithril)); add("Damage taken", n(r.taken))
            add("Real time", dur(r.realMs)); add("Game time", gsec(r.gameSec)); add("Main speed", "${r.speed}x")
            add("Ended", if (r.died) "destroyed" else "quit")
        },
        sec(TRENDS) { seriesTrend(r.series, this) },
    )

    // ------------------------------------------------------------------ helpers
    private fun seriesTrend(s: WaveSeries, b: B) {
        if (s.points == 0) { b.add("No cleared waves yet", "—"); return }
        val per = if (s.points == 0) 1 else maxOf(1, s.wavesRepresented / s.points)
        b.add("Waves in chart", "${s.wavesRepresented} (${s.points} points, ${per} wave(s) each)")
        val k = minOf(10, s.points)
        val first = (0 until k).map { s.dealt[it] }.average()
        val last = (s.points - k until s.points).map { s.dealt[it] }.average()
        b.add("Damage per wave: first / last $k points", "${n(first)} / ${n(last)}")
        b.add("Damage growth", if (first > 0) "x${"%.2f".format(last / first)}" else "—")
        val takenLast = (s.points - k until s.points).map { s.taken[it] }.average()
        b.add("Damage taken per wave (recent)", n(takenLast))
        val killsLast = (s.points - k until s.points).map { s.kills[it].toDouble() }.average()
        b.add("Kills per wave (recent)", "%.1f".format(killsLast))
        b.add("Health at last wave", n(s.health[s.points - 1]))
        var lo = Double.MAX_VALUE; var hi = 0.0
        for (i in 0 until s.points) { lo = minOf(lo, s.health[i]); hi = maxOf(hi, s.health[i]) }
        b.add("Health over time (low / high at wave end)", "${n(lo)} / ${n(hi)}")
    }

    /** Cumulative damage by the end of [wave], interpolated across the series' downsampled buckets. */
    fun cumulativeDamage(s: WaveSeries, wave: Int): Double {
        if (s.points == 0 || wave <= 0) return 0.0
        val per = maxOf(1.0, s.wavesRepresented.toDouble() / s.points)
        var sum = 0.0; var covered = 0.0
        for (i in 0 until s.points) {
            if (covered >= wave) break
            val take = minOf(per, wave - covered)
            sum += s.dealt[i] * (take / per); covered += take
        }
        return sum
    }

    /** "This run vs best run at the same wave": cumulative damage at the wave this run has reached. */
    private fun vsBest(r: RunStats, best: RunRecord?, b: B) {
        val w = r.wavesCleared
        if (best == null || w <= 0) { b.add("This run vs best run (same wave)", "no earlier run to compare"); return }
        val mine = cumulativeDamage(r.series, w); val theirs = cumulativeDamage(best.series, w)
        b.add("This run vs best run at wave $w", "${n(mine)} vs ${n(theirs)}" + if (theirs > 0) " (${pct(mine / theirs)})" else "")
    }

    private fun topShape(values: List<Double>): Pair<MobShape, Double>? {
        var bi = -1; var bv = 0.0
        for (i in values.indices) if (values[i] > bv) { bv = values[i]; bi = i }
        return if (bi < 0) null else MobShape.entries[bi] to bv
    }

    private fun topKind(values: DoubleArray): Pair<DamageKind, Double>? {
        var bi = -1; var bv = 0.0
        for (i in values.indices) if (values[i] > bv) { bv = values[i]; bi = i }
        return if (bi < 0) null else DamageKind.entries[bi] to bv
    }
}
