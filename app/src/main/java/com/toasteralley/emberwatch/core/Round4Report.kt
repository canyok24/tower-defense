package com.toasteralley.emberwatch.core

/**
 * Round-4 sub-groups, appended inside existing sections:
 * Economy > Efficiency, Economy > Ember sources, Enemies > Bosses, Survival > Defense,
 * Store & Ancients > Ancients, Habits > Sessions.
 */
object Round4Report {
    const val EFFICIENCY = "Efficiency"
    const val EMBER_SOURCES = "Ember sources"
    const val BOSSES = "Bosses"
    const val DEFENSE = "Defense"
    const val ANCIENTS = "Ancients"
    const val SESSIONS = "Research Bay / Sessions"

    private class G { val rows = ArrayList<StatRow>()
        fun group(t: String) { rows += StatRow(t, "", header = true) }
        fun add(l: String, v: String) { rows += StatRow(l, v) } }
    private fun n(v: Double) = StatsReport.n(v)
    private fun n(v: Long) = StatsReport.n(v)
    private fun pct(v: Double) = StatsReport.pct(v)
    private fun secs(v: Double) = if (v <= 0 || !v.isFinite()) "—" else "%.1f s".format(v)
    private fun ratio(a: Double, b: Double) = if (b <= 0 || !a.isFinite()) "—" else n(a / b)

    private fun efficiency(g: G, damage: Double, cashSpent: Double, shots: Long, kills: Long, x: ExtraStats) {
        g.group(EFFICIENCY)
        g.add("Damage per Cash spent", ratio(damage, cashSpent))
        g.add("Shots per kill", if (kills <= 0) "—" else "%.2f".format(shots.toDouble() / kills))
        g.add("Interest hit its cap", "${n(x.interestCapHits)} of ${n(x.interestWaves)} waves (${pct(x.interestCapPct())})")
    }

    private fun emberSources(g: G, total: Double, x: ExtraStats) {
        g.group(EMBER_SOURCES)
        for (s in EmberSource.entries) {
            val v = x.emberBySource[s.ordinal]
            g.add("From ${s.label.lowercase()}", n(v) + if (total > 0) " (${pct(v / total)})" else "")
        }
        g.add("Sources total / Ember earned", "${n(x.emberSourcesTotal())} / ${n(total)}")
    }

    private fun bossesCommon(g: G, x: ExtraStats) {
        g.add("Bosses spawned", n(x.bossesSpawned))
        g.add("Boss damage to you (total / avg per boss)", "${n(x.bossDamageToYou)} / ${n(x.avgBossDamage())}")
        g.add("Boss kill time (avg)", secs(x.avgBossKillSec()))
        g.add("Extra bosses (Boss Frequency)", n(x.extraBosses))
        g.add("Extra boss loot", "${n(x.extraBossEmber)} Ember · ${n(x.extraBossDiamonds)} Diamonds · ${n(x.extraBossCash)} Cash")
    }

    private fun defense(g: G, x: ExtraStats) {
        g.group(DEFENSE)
        g.add("Wall breaks / rebuilds", "${n(x.wallBreaks)} / ${n(x.wallRebuilds)}")
        g.add("Damage the wall absorbed", n(x.wallAbsorbed))
        g.add("Mines triggered", n(x.minesTriggered))
        g.add("Orb hits", n(x.orbHits))
        g.add("Knockbacks", n(x.knockbacks))
    }

    private fun uptime(g: G, x: ExtraStats, gameSec: Double) {
        var any = false
        for (u in Ancient.entries) {
            val s = x.uwActiveSec[u.ordinal]; if (s <= 0) continue
            any = true
            g.add("${u.label} active", StatsReport.gsec(s) + if (gameSec > 0) " (${pct((s / gameSec).coerceAtMost(1.0))})" else "")
        }
        if (!any) g.add("Ancient uptime", "no Ancient active yet")
    }

    private fun background(g: G, x: ExtraStats) {
        g.add("Waves cleared in background (Live stats)", n(x.bgWaves))
        g.add("Ember earned in background (Live stats)", n(x.bgEmber))
        g.add("Background time", StatsReport.dur(x.bgMs))
    }

    fun run(r: RunStats, life: LifetimeStats, ctx: StatsContext): Map<String, List<StatRow>> {
        val x = r.r4
        val eco = G().apply { efficiency(this, r.damageDealt, r.cashSpent, r.shotsFired, r.kills, x); emberSources(this, r.emberEarned, x) }
        val en = G().apply {
            group(BOSSES); bossesCommon(this, x)
            val si = (r.stage - 1).coerceIn(0, Stats.STAGE_COUNT - 1)
            add("Boss kill time on stage ${r.stage} (fastest, this run)", secs(x.stageBossFastest[si]))
            for (b in x.bosses.takeLast(10).reversed())
                add("  Boss wave ${b.wave}${if (b.extra) " (extra)" else ""}", "${n(b.damageToYou)} dmg to you · " + if (b.killSec >= 0) "killed in ${secs(b.killSec)}" else "not killed")
        }
        val sv = G().apply { defense(this, x) }
        val st = G().apply { group(ANCIENTS); uptime(this, x, r.gameSec) }
        val hb = G().apply {
            group(SESSIONS)
            add("Sessions (lifetime)", n(life.r4.sessions))
            add("Longest session (lifetime)", StatsReport.dur(life.r4.longestSessionMs))
            background(this, x)
        }
        return mapOf(StatsReport.ECONOMY to eco.rows, StatsReport.ENEMIES to en.rows, StatsReport.SURVIVAL to sv.rows,
            StatsReport.STORE to st.rows, StatsReport.HABITS to hb.rows)
    }

    fun lifetime(l: LifetimeStats): Map<String, List<StatRow>> {
        val x = l.r4
        val eco = G().apply { efficiency(this, l.damageDealt, l.cashSpent, l.shotsFired, l.kills, x); emberSources(this, l.emberEarned, x) }
        val en = G().apply {
            group(BOSSES); bossesCommon(this, x)
            for (i in 0 until Stats.STAGE_COUNT) {
                val k = x.stageBossKills[i]; if (k <= 0) continue
                add("  Stage ${i + 1} boss kill time (avg / fastest)", "${secs(x.stageBossKillSec[i] / k)} / ${secs(x.stageBossFastest[i])} · ${n(k)} kills")
            }
        }
        val sv = G().apply { defense(this, x) }
        val st = G().apply {
            group(ANCIENTS); uptime(this, x, l.gameSec)
            val days = l.rushTimeSavedMs / 86_400_000.0
            add("Diamonds spent per day saved by rushing", if (days > 0) "${n(l.diamondsSpentRush / days)} (${n(l.diamondsSpentRush)} Diamonds / ${"%.2f".format(days)} days)" else "—")
        }
        val hb = G().apply {
            group(SESSIONS)
            add("Session count", n(x.sessions))
            add("Longest session", StatsReport.dur(x.longestSessionMs))
            add("Average session", if (x.sessions > 0) StatsReport.dur(x.sessionMs / x.sessions) else "—")
            background(this, x)
        }
        return mapOf(StatsReport.ECONOMY to eco.rows, StatsReport.ENEMIES to en.rows, StatsReport.SURVIVAL to sv.rows,
            StatsReport.STORE to st.rows, StatsReport.HABITS to hb.rows)
    }
}
